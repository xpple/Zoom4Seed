// code assumes little endian byte order

#include <cassert>
#include <cinttypes>
#include <csignal>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <ctime>

#include <sys/mman.h>
#include <sys/stat.h>

#include <cuda_runtime.h>
#include <thrust/sort.h>

#include "sha256_64.cuh"

// #define DOCKER_ENV

#define STRUCT(S) typedef struct S S; struct S

#define LOG_NUM_SEEDS 48
#define NUM_SEEDS (UINT64_C(1) << LOG_NUM_SEEDS)
#define LOG_CHAIN_SIZE 20
#define CHAIN_SIZE (UINT64_C(1) << LOG_CHAIN_SIZE)
#define NUM_CHAINS (UINT64_C(1) << (LOG_NUM_SEEDS - LOG_CHAIN_SIZE))

#define MASK_48 ((UINT64_C(1) << 48) - 1)

#define RECOVER_BATCH_SIZE 65536

// increment to create independent tables
#define TABLE_INDEX 0

#define PANIC(...) do {           \
    fprintf(stderr, __VA_ARGS__); \
    abort();                      \
} while (0)

#define TRY_CUDA(expr) try_cuda(expr, __FILE__, __LINE__)

static void try_cuda(cudaError_t error, const char *file, uint64_t line) {
    if (error == cudaSuccess) {
        return;
    }

    PANIC("CUDA error at %s:%" PRIu64 ": %s\n", file, line, cudaGetErrorString(error));
}

STRUCT(Pair) {
    uint64_t end, start;
};

struct cmp_pair {
    __device__ bool operator()(const Pair& a, const Pair& b) const {
        return a.end < b.end;
    }
};

// optimised version of nextLong; no initial scramble and no initial next()
// compiler can probably optimise away the casts
__host__ __device__ __forceinline__ static uint64_t nextLong(uint64_t seed) {
    const uint64_t u = static_cast<uint64_t>(static_cast<int>(static_cast<int64_t>(seed) >> (48 - 32))) << 32;
    seed = (seed * 0x5deece66dULL + 0xbULL) & MASK_48;
    const uint64_t l = static_cast<int>(static_cast<int64_t>(seed) >> (48 - 32));
    return u + l;
}

__host__ __device__ __forceinline__ static uint64_t hash(uint64_t pass) {
    return sha256_64(nextLong(pass));
}

__host__ __device__ __forceinline__ static uint64_t reduce(uint32_t i, uint64_t hash) {
    constexpr uint64_t tableSalt = static_cast<uint64_t>(TABLE_INDEX) * 0xd1b54a32d192ed03ULL;
    return (hash ^ (i * 0x9e3779b97f4a7c15ULL) ^ tableSalt) & MASK_48;
}

__global__ static void computeChains(Pair *pairs) {
    const uint64_t idx = blockIdx.x * blockDim.x + threadIdx.x;
    const uint64_t stride = blockDim.x * gridDim.x;

    for (uint64_t ci = idx; ci < NUM_CHAINS; ci += stride) {
        const uint64_t start = ci * CHAIN_SIZE;
        uint64_t p = start;

        for (uint32_t i = 0; i < CHAIN_SIZE; ++i) {
            const uint64_t h = hash(p);
            p = reduce(i, h);
        }

        pairs[ci] = {p, start};
    }
}

__global__ static void resolveDuplicates(Pair *pairs, int *foundDuplicates) {
    const uint64_t idx = blockIdx.x * blockDim.x + threadIdx.x;
    const uint64_t stride = blockDim.x * gridDim.x;

    for (uint64_t ci = idx; ci < NUM_CHAINS - 1; ci += stride) {
        if (pairs[ci].end == pairs[ci + 1].end) {
            atomicAdd(foundDuplicates, 1);

            // offset start by 1 for different chain
            const uint64_t start = (pairs[ci].start + 1) & MASK_48;
            uint64_t p = start;

            for (uint32_t i = 0; i < CHAIN_SIZE; ++i) {
                const uint64_t h = hash(p);
                p = reduce(i, h);
            }

            pairs[ci] = {p, start};
        }
    }
}

__device__ static int64_t findInTable(const uint64_t * __restrict__ ends, uint64_t target_end) {
    int64_t lo = 0, hi = NUM_CHAINS - 1;

    while (lo <= hi) {
        const int64_t mid = (lo + hi) >> 1;
        const uint64_t end = ends[mid];

        if (end == target_end) {
            return mid;
        }

        if (end < target_end) {
            lo = mid + 1;
        } else {
            hi = mid - 1;
        }
    }

    return -1;
}

__global__ static void recoverSeed(const uint64_t * __restrict__ ends, uint64_t target_hash, int64_t *matches, uint32_t first, uint32_t count) {
    const uint32_t linear_id = blockIdx.x * blockDim.x + threadIdx.x;

    if (linear_id >= count) {
        return;
    }

    const uint32_t t = CHAIN_SIZE - 1 - (first + linear_id);

    uint64_t end = reduce(t, target_hash);

    for (uint32_t i = t + 1; i < CHAIN_SIZE; i++) {
        const uint64_t h = hash(end);
        end = reduce(i, h);
    }

    // each thread writes the found index or -1
    matches[linear_id] = findInTable(ends, end);
}

__global__ static void verifySeeds(const int64_t * __restrict__ starts, uint64_t target_hash, uint32_t first, uint32_t count, uint64_t *result, int *hasResult) {
    const uint32_t linear_id = blockIdx.x * blockDim.x + threadIdx.x;
    if (linear_id >= count || starts[linear_id] < 0) {
        return;
    }

    const uint32_t t = CHAIN_SIZE - 1 - (first + linear_id);
    auto p = static_cast<uint64_t>(starts[linear_id]);
    for (uint32_t i = 0; i <= t; ++i) {
        // check only periodically
        if ((i & 255u) == 0 && atomicAdd(hasResult, 0)) {
            return;
        }

        const uint64_t h = hash(p);
        if (h == target_hash) {
            if (atomicCAS(hasResult, 0, 1) == 0) {
                *result = nextLong(p);
            }
            return;
        }

        p = reduce(i, h);
    }
}

enum { R_SUCCESS = 0, R_NO_MATCH, R_FILE_NOT_FOUND, R_INCORRECT_TABLE_SIZE, R_MMAP_ERROR, R_UNKNOWN_ERROR, };
extern "C"
__host__ int crack(uint64_t hash, const char *name, uint64_t *result) {
    constexpr size_t endsBytes = NUM_CHAINS * sizeof(uint64_t);
    constexpr size_t tableBytes = 2 * endsBytes;
    constexpr uint32_t batchSize = CHAIN_SIZE < RECOVER_BATCH_SIZE ? CHAIN_SIZE : RECOVER_BATCH_SIZE;
    constexpr size_t matchesBytes = batchSize * sizeof(int64_t);
    const int fd = open(name, O_RDONLY);
    if (fd == -1) {
        return errno == ENOENT ? R_FILE_NOT_FOUND : R_UNKNOWN_ERROR;
    }

    struct stat st{};
    if (fstat(fd, &st) == -1) {
        close(fd);
        return R_UNKNOWN_ERROR;
    }
    if (st.st_size != static_cast<off_t>(tableBytes)) {
        close(fd);
        return R_INCORRECT_TABLE_SIZE;
    }

    void *mapping = mmap(NULL, tableBytes, PROT_READ, MAP_PRIVATE, fd, 0);
    close(fd);
    if (mapping == MAP_FAILED) {
        return R_MMAP_ERROR;
    }
    const auto *ends = static_cast<const uint64_t*>(mapping);
    const uint64_t *starts = ends + NUM_CHAINS;

    uint64_t *endsDevice;
    TRY_CUDA(cudaMalloc(&endsDevice, endsBytes));
    TRY_CUDA(cudaMemcpy(endsDevice, ends, endsBytes, cudaMemcpyHostToDevice));

    int64_t *matchesDevice;
    TRY_CUDA(cudaMalloc(&matchesDevice, matchesBytes));

    uint64_t *resultDevice;
    TRY_CUDA(cudaMalloc(&resultDevice, sizeof(uint64_t)));
    int *hasResultDevice;
    TRY_CUDA(cudaMalloc(&hasResultDevice, sizeof(int)));
    TRY_CUDA(cudaMemset(hasResultDevice, 0, sizeof(int)));

    int blockSize = 0, minGridSize = 0;
    TRY_CUDA(cudaOccupancyMaxPotentialBlockSize(&minGridSize, &blockSize, recoverSeed));
    int verifyBlockSize = 0, verifyMinGridSize = 0;
    TRY_CUDA(cudaOccupancyMaxPotentialBlockSize(&verifyMinGridSize, &verifyBlockSize, verifySeeds));
    std::vector<int64_t> matches(batchSize);
    int hasResult = 0;
    for (uint64_t first = 0; first < CHAIN_SIZE && !hasResult; first += batchSize) {
        const uint32_t count = CHAIN_SIZE - first < batchSize ? CHAIN_SIZE - first : batchSize;
        int gridSize = static_cast<int>((static_cast<uint64_t>(count) + blockSize - 1) / blockSize);

        recoverSeed<<<gridSize, blockSize>>>(endsDevice, hash, matchesDevice, static_cast<uint32_t>(first), count);
        TRY_CUDA(cudaGetLastError());
        TRY_CUDA(cudaDeviceSynchronize());
        TRY_CUDA(cudaMemcpy(matches.data(), matchesDevice, count * sizeof(int64_t), cudaMemcpyDeviceToHost));

        bool hasMatches = false;
        for (uint32_t m = 0; m < count; ++m) {
            if (const int64_t match = matches[m]; match >= 0) {
                matches[m] = static_cast<int64_t>(starts[match]);
                hasMatches = true;
            }
        }
        if (!hasMatches) {
            continue;
        }

        TRY_CUDA(cudaMemcpy(matchesDevice, matches.data(), count * sizeof(int64_t), cudaMemcpyHostToDevice));
        int verifyGridSize = static_cast<int>((static_cast<uint64_t>(count) + verifyBlockSize - 1) / verifyBlockSize);
        verifySeeds<<<verifyGridSize, verifyBlockSize>>>(matchesDevice, hash, static_cast<uint32_t>(first), count, resultDevice, hasResultDevice);
        TRY_CUDA(cudaGetLastError());
        TRY_CUDA(cudaMemcpy(&hasResult, hasResultDevice, sizeof(int), cudaMemcpyDeviceToHost));
    }

    if (hasResult) {
        TRY_CUDA(cudaMemcpy(result, resultDevice, sizeof(uint64_t), cudaMemcpyDeviceToHost));
    }
    TRY_CUDA(cudaFree(hasResultDevice));
    TRY_CUDA(cudaFree(resultDevice));
    TRY_CUDA(cudaFree(matchesDevice));
    TRY_CUDA(cudaFree(endsDevice));
    munmap(mapping, tableBytes);
    return hasResult ? R_SUCCESS : R_NO_MATCH;
}

int main() {
    if (1) {
        uint64_t ws = nextLong(8765453);
        uint64_t hws = sha256_64(ws);
        printf("seed: %" PRId64 ", hws: %" PRId64 "\n", ws, hws);
        uint64_t seed;
        auto tableName = "./table_1777314912_0.bin";
        if (crack(hws, tableName, &seed) != R_SUCCESS) {
            printf("no match found in table!\n");
            return 0;
        }
        printf("found seed: %" PRId64 "\n", seed);
        return 0;
    }

    Pair *pairsDevice;
    TRY_CUDA(cudaMalloc(&pairsDevice, NUM_CHAINS * sizeof(Pair)));
    TRY_CUDA(cudaMemset(pairsDevice, 0, NUM_CHAINS * sizeof(Pair)));

    int minGridSize = 0, blockSize = 0;
    TRY_CUDA(cudaOccupancyMaxPotentialBlockSize(&minGridSize, &blockSize, computeChains));
    int gridSize = static_cast<int>((NUM_CHAINS + blockSize - 1) / blockSize);
    printf("minGridSize, blockSize, gridSize: %d, %d, %d\n", minGridSize, blockSize, gridSize);

    computeChains<<<gridSize, blockSize>>>(pairsDevice);

    TRY_CUDA(cudaGetLastError());
    TRY_CUDA(cudaDeviceSynchronize());

    printf("Sorting...\n");

    thrust::sort(thrust::device, pairsDevice, pairsDevice + NUM_CHAINS, cmp_pair());
    TRY_CUDA(cudaGetLastError());
    TRY_CUDA(cudaDeviceSynchronize());

    blockSize = 0, minGridSize = 0;
    TRY_CUDA(cudaOccupancyMaxPotentialBlockSize(&minGridSize, &blockSize, resolveDuplicates));
    gridSize = static_cast<int>((NUM_CHAINS + blockSize - 1) / blockSize);
    printf("minGridSize, blockSize, gridSize: %d, %d, %d\n", minGridSize, blockSize, gridSize);

    int *foundDuplicatesDevice;
    TRY_CUDA(cudaMalloc(&foundDuplicatesDevice, sizeof(int)));

    while (1) {
        TRY_CUDA(cudaMemset(foundDuplicatesDevice, 0, sizeof(int)));

        resolveDuplicates<<<gridSize, blockSize>>>(pairsDevice, foundDuplicatesDevice);
        TRY_CUDA(cudaGetLastError());
        TRY_CUDA(cudaDeviceSynchronize());

        int foundDuplicates;
        TRY_CUDA(cudaMemcpy(&foundDuplicates, foundDuplicatesDevice, sizeof(int), cudaMemcpyDeviceToHost));
        if (foundDuplicates == 0) {
            break;
        }

        printf("Found %d duplicates\n", foundDuplicates);

        thrust::sort(thrust::device, pairsDevice, pairsDevice + NUM_CHAINS, cmp_pair());
        TRY_CUDA(cudaGetLastError());
        TRY_CUDA(cudaDeviceSynchronize());
    }

    TRY_CUDA(cudaFree(foundDuplicatesDevice));

    Pair *pairsHost = static_cast<Pair*>(malloc(NUM_CHAINS * sizeof(Pair)));
    TRY_CUDA(cudaMemcpy(pairsHost, pairsDevice, NUM_CHAINS * sizeof(Pair), cudaMemcpyDeviceToHost));
    TRY_CUDA(cudaFree(pairsDevice));

    int64_t seconds = time(NULL);
    int len = snprintf(NULL, 0, "table_%" PRId64 "_%" PRIu64 ".bin", seconds, static_cast<uint64_t>(TABLE_INDEX));
    char name[len + 1];
    snprintf(name, sizeof(name), "table_%" PRId64 "_%" PRIu64 ".bin", seconds, static_cast<uint64_t>(TABLE_INDEX));
    FILE *f = fopen(name, "wb");
    if (f == NULL) {
        perror("fopen");
        free(pairsHost);
        return 0;
    }

    for (uint64_t ci = 0; ci < NUM_CHAINS; ++ci) {
        fwrite(&pairsHost[ci].end, sizeof(uint64_t), 1, f);
    }
    for (uint64_t ci = 0; ci < NUM_CHAINS; ++ci) {
        fwrite(&pairsHost[ci].start, sizeof(uint64_t), 1, f);
    }

    fclose(f);
    free(pairsHost);
    #ifdef DOCKER_ENV
    if (kill(1, SIGHUP) != 0) {
        perror("kill failed");
    }
    #endif
    return 0;
}
