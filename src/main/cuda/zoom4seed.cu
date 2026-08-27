#include <cassert>
#include <cinttypes>
#include <csignal>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <ctime>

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

#define PANIC(...) do {           \
    fprintf(stderr, __VA_ARGS__); \
    abort();                      \
} while (0)

#define TRY_CUDA(expr) try_cuda(expr, __FILE__, __LINE__)

void try_cuda(cudaError_t error, const char *file, uint64_t line) {
    if (error == cudaSuccess) {
        return;
    }

    PANIC("CUDA error at %s:%" PRIu64 ": %s\n", file, line, cudaGetErrorString(error));
}

STRUCT(Pair) {
    uint64_t end, start;
};

__host__ static inline void write48Bits(FILE *f, uint64_t value) {
    uint8_t buf[6];
    for (int i = 0; i < 6; i++) {
        buf[i] = (value >> (8 * i)) & 0xff;
    }
    fwrite(buf, 1, 6, f);
}

__host__ static inline void read48Bits(FILE *f, uint64_t *value) {
    uint8_t buf[6];
    fread(buf, 1, 6, f);
    uint64_t u = 0;
    for (int i = 0; i < 6; i++) {
        u |= static_cast<uint64_t>(buf[i]) << (8 * i);
    }
    *value = u;
}

__host__ static inline Pair readPair(FILE *f, uint64_t idx) {
    Pair p = {};
    uint64_t offset = idx * (sizeof(uint64_t) + 6);

    fseek(f, offset, SEEK_SET);
    fread(&p.end, sizeof(uint64_t), 1, f);
    read48Bits(f, &p.start);
    return p;
}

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
    return (hash ^ (i * 0x9e3779b97f4a7c15ULL)) & MASK_48;
}

__global__ void computeChains(Pair *pairs) {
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

__global__ void resolveDuplicates(Pair *pairs, int *foundDuplicates) {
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

__device__ static int findInTable(const Pair * __restrict__ table, uint64_t target_end, Pair *out) {
    int64_t lo = 0, hi = NUM_CHAINS - 1;

    while (lo <= hi) {
        const int64_t mid = (lo + hi) >> 1;
        const Pair p = table[mid];

        if (p.end == target_end) {
            *out = p;
            return 1;
        }

        if (p.end < target_end) {
            lo = mid + 1;
        } else {
            hi = mid - 1;
        }
    }

    return 0;
}

__global__ void recoverSeed(const Pair * __restrict__ table, uint64_t target_hash, uint64_t *result, int *hasResult) {
    if (*hasResult) {
        return;
    }

    const uint32_t linear_id = blockIdx.x * blockDim.x + threadIdx.x;

    if (linear_id >= CHAIN_SIZE) {
        return;
    }

    const uint32_t t = CHAIN_SIZE - 1 - linear_id;

    uint64_t end = reduce(t, target_hash);

    for (uint32_t i = t + 1; i < CHAIN_SIZE; i++) {
        const uint64_t h = hash(end);
        end = reduce(i, h);
    }

    Pair match;
    if (!findInTable(table, end, &match)) {
        return;
    }

    uint64_t p = match.start;

    for (uint32_t i = 0; i < CHAIN_SIZE; ++i) {
        const uint64_t h = hash(p);

        if (h == target_hash) {
            atomicExch(hasResult, 1);
            atomicExch(reinterpret_cast<unsigned long long int*>(result), nextLong(p));
            return;
        }

        p = reduce(i, h);
    }
}

enum { R_SUCCESS = 0, R_NO_MATCH, R_FILE_NOT_FOUND, R_UNKNOWN_ERROR, };
extern "C"
__host__ int crack(uint64_t hash, const char *name, uint64_t *result) {
    Pair *pairsHost = static_cast<Pair*>(malloc(NUM_CHAINS * sizeof(Pair)));
    FILE *f = fopen(name, "rb");
    if (f == NULL) {
        if (errno == ENOENT) {
            return R_FILE_NOT_FOUND;
        }
        return R_UNKNOWN_ERROR;
    }
    for (uint64_t ci = 0; ci < NUM_CHAINS; ++ci) {
        pairsHost[ci] = readPair(f, ci);
    }
    fclose(f);
    Pair *pairsDevice;
    TRY_CUDA(cudaMalloc(&pairsDevice, NUM_CHAINS * sizeof(Pair)));
    TRY_CUDA(cudaMemcpy(pairsDevice, pairsHost, NUM_CHAINS * sizeof(Pair), cudaMemcpyHostToDevice));
    free(pairsHost);

    uint64_t *resultDevice;
    TRY_CUDA(cudaMalloc(&resultDevice, sizeof(uint64_t)));
    TRY_CUDA(cudaMemset(resultDevice, 0, sizeof(uint64_t)));

    int *hasResultDevice;
    TRY_CUDA(cudaMalloc(&hasResultDevice, sizeof(int)));
    TRY_CUDA(cudaMemset(hasResultDevice, 0, sizeof(int)));

    int blockSize = 0, minGridSize = 0;
    TRY_CUDA(cudaOccupancyMaxPotentialBlockSize(&minGridSize, &blockSize, recoverSeed));
    int gridSize = static_cast<int>((CHAIN_SIZE + blockSize - 1) / blockSize);
    // printf("CHAIN_SIZE: %" PRIu64 ", blockSize: %d, gridSize: %d\n", CHAIN_SIZE, blockSize, gridSize);

    recoverSeed<<<gridSize, blockSize>>>(pairsDevice, hash, resultDevice, hasResultDevice);

    TRY_CUDA(cudaGetLastError());
    TRY_CUDA(cudaDeviceSynchronize());

    TRY_CUDA(cudaFree(pairsDevice));

    int hasResult;

    TRY_CUDA(cudaMemcpy(&hasResult, hasResultDevice, sizeof(int), cudaMemcpyDeviceToHost));
    TRY_CUDA(cudaFree(hasResultDevice));

    if (hasResult) {
        TRY_CUDA(cudaMemcpy(result, resultDevice, sizeof(uint64_t), cudaMemcpyDeviceToHost));
        TRY_CUDA(cudaFree(resultDevice));
        return R_SUCCESS;
    }

    TRY_CUDA(cudaFree(resultDevice));

    return R_NO_MATCH;
}

int main() {
    if (0) {
        uint64_t ws = nextLong(8765453);
        uint64_t hws = sha256_64(ws);
        printf("seed: %" PRId64 ", hws: %" PRId64 "\n", ws, hws);
        uint64_t seed;
        if (crack(hws, "../resources/table_1777314912.bin", &seed) != R_SUCCESS) {
            printf("no seed found!\n");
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
    int len = snprintf(NULL, 0, "table_%" PRId64 ".bin", seconds);
    char name[len + 1];
    snprintf(name, sizeof(name), "table_%" PRId64 ".bin", seconds);
    FILE *f = fopen(name, "wb");
    if (f == NULL) {
        perror("fopen");
        free(pairsHost);
        return 0;
    }

    for (uint64_t ci = 0; ci < NUM_CHAINS; ++ci) {
        auto [end, start] = pairsHost[ci];
        // printf("%15" PRIu64 ", %20" PRIu64 "\n", start, end);
        fwrite(&end, sizeof(uint64_t), 1, f);
        write48Bits(f, start);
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
