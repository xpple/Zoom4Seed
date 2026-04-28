# Zoom4Seed

Use rainbow table to crack the world seed from the biome zoom seed. Since covering the full 2^64 range is not feasible, only the randomly generatable seeds are targeted. These seeds are exactly the seeds in the range of Java Random's `nextLong` function. As the internal state of Java's LCG is 48 bits, there are only 2^48 randomly generatable seeds. The set of all passwords is taken to be the set of all LCG states. For a world seed, the hashing function is the composition of first a nextLong call and then the SHA256 hash truncated to the first 64 bits (as per Guava's `HashCode#asLong` function).

A classical rainbow table stores all (password, hash) pairs, providing a (theoretical) constant lookup time. However, storing 2^48 of such pairs is not feasible. In order to save space, hash chains are used. Instead of storing all 2^48 (password, hash) pairs, we only store a subset in exchange for extra computation per lookup. In particular, we define a reduction function which in some way transforms hashes back into passwords. This function need not be an inverse function of the hashing function, rather a different function that has a swapped domain and codomain of the hashing function. Then, starting with a password, we repeatedly apply the hashing function and reduction function to obtain a hash chain. Of this chain, we only store the starting and the ending password, and none of the in between hashes or passwords. Given a hash, to obtain the password, one would apply the reduction and hashing function repeatedly until a match is found with one of the stored ending passwords. From there, we know how to reproduce the entire chain using the starting password, so that we can find the password preceding the observed hash.

Note that when an ending password is matched, the password is not always found. It can be the case that the computed chain at some point does produce a stored ending password, but the corresponding starting password produces a different chain, not containing the observed hash. This is due to the reduction function not being collision-resistant. To remedy this, different reduction functions will be used depending on the index in the chain. This way, when two chains collide, they must necessarily produce identical ending passwords. This can be easily detected, after which new chains are generated to fill out the table. For lookups, this does mean more chains need to be generated, as it is unknown which index of the chain the password occurs in. Furthermore, to faster look up ending passwords in the table, the table will be sorted by passwords. This then allows for the application of binary search.

## How to build

Build the shared library:

```shell
cd src/main/cuda
cmake -S . -B build
cmake --build build
cp build/libzoom4seed.so ../resources
cd ../../../
```

To build the rainbow table, inside `CMakeLists.txt` comment out `add_library(zoom4seed SHARED zoom4seed.cu)` and uncomment `add_executable(zoom4seed zoom4seed.cu)`. Then:

```shell
cd src/main/cuda
cmake -S . -B build
cmake --build build
./build/zoom4seed
cd ../../../
```

Note that this will take >= 3 full days of computation.

Build the mod:
```shell
./gradlew build
```
