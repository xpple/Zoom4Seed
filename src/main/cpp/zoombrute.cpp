#include <cstdint>
#include <vector>

#include <omp.h>

#define STRUCT(S) typedef struct S S; struct S

STRUCT(Vec3) {
    double x, y, z;
};

extern "C"
STRUCT(Constraint) {
    int x, y, z;
    int allowedCorners;
};

extern "C"
STRUCT(SeedList) {
    void *owner;
    uint64_t *seeds;
    int count;
};

extern "C"
void freeSeedList(SeedList* list) {
    if (!list) {
        return;
    }

    delete static_cast<std::vector<uint64_t>*>(list->owner);
    *list = {nullptr, nullptr, 0};
}

static constexpr uint64_t lcg(uint64_t seed, uint64_t c) {
    return seed * (seed * 6364136223846793005ull + 1442695040888963407ull) + c;
}

static constexpr double fiddle1(uint64_t seed) {
    seed >>= 24;
    seed %= 1024;
    return (seed / 1024.0 - 0.5) * 0.9;
}

static constexpr Vec3 fiddle(uint64_t seed, int x, int y, int z) {
    uint64_t rval = lcg(lcg(lcg(lcg(lcg(lcg(seed, x), y), z), x), y), z);
    double fx = fiddle1(rval);
    rval = lcg(rval, seed);
    double fy = fiddle1(rval);
    rval = lcg(rval, seed);
    double fz = fiddle1(rval);
    return {fx, fy, fz};
}

static int getBiome(uint64_t seed, int x, int y, int z) {
    int absX = x - 2, absY = y - 2, absZ = z - 2;
    int parentX = absX >> 2, parentY = absY >> 2, parentZ = absZ >> 2;
    double fractX = (absX & 3) / 4.0;
    double fractY = (absY & 3) / 4.0;
    double fractZ = (absZ & 3) / 4.0;
    int minI = 0;
    double minFiddledDistance = 1e308;
    #pragma GCC unroll 8
    for (int i = 0; i < 8; i++) {
        bool xEven = (i & 4) == 0;
        bool yEven = (i & 2) == 0;
        bool zEven = (i & 1) == 0;
        int cx = xEven ? parentX : parentX + 1;
        int cy = yEven ? parentY : parentY + 1;
        int cz = zEven ? parentZ : parentZ + 1;
        double dx = xEven ? fractX : fractX - 1.0;
        double dy = yEven ? fractY : fractY - 1.0;
        double dz = zEven ? fractZ : fractZ - 1.0;
        auto[fx, fy, fz] = fiddle(seed, cx, cy, cz);
        double next = (dz+fz)*(dz+fz) + (dy+fy)*(dy+fy) + (dx+fx)*(dx+fx);
        if (minFiddledDistance > next) {
            minI = i;
            minFiddledDistance = next;
        }
    }
    return minI;
}

extern "C"
SeedList crack(const int n, const Constraint *constraints) {
    std::vector<uint64_t> valid;
    #pragma omp parallel for
    for (uint64_t lower34 = 0; lower34 < 1ULL << 34; ++lower34) {
        for (int i = 0; i < n; ++i) {
            Constraint constraint = constraints[i];

            int corner = getBiome(lower34, constraint.x, constraint.y, constraint.z);

            bool matches = (constraint.allowedCorners & (1u << corner)) != 0;
            if (!matches) {
                goto end;
            }
        }

        #pragma omp critical
        {
            valid.push_back(lower34);
        }

        end:
        (void)0;
    }

    omp_pause_resource_all(omp_pause_hard);

    auto* owner = new std::vector(std::move(valid));
    return SeedList {owner, owner->data(), static_cast<int>(owner->size())};
}
