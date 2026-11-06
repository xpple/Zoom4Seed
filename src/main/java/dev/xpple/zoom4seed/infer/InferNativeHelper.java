package dev.xpple.zoom4seed.infer;

import dev.xpple.zoom4seed.Zoom4Seed;

import java.io.IOException;
import java.lang.foreign.AddressLayout;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.GroupLayout;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

public final class InferNativeHelper {
    private InferNativeHelper() {
    }

    private static final String LIBRARY_PATH;

    static {
        String libraryName = System.mapLibraryName("zoombrute");
        Path tempFile;
        try {
            tempFile = Files.createTempFile(libraryName, "");
            Files.copy(Zoom4Seed.MOD_CONTAINER.findPath(libraryName).orElseThrow(), tempFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        LIBRARY_PATH = tempFile.toAbsolutePath().toString();
    }

    public static final class Constraint {
        private static final GroupLayout LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("x"),
            ValueLayout.JAVA_INT.withName("y"),
            ValueLayout.JAVA_INT.withName("z"),
            ValueLayout.JAVA_INT.withName("allowedCorners")
        );

        private static void x(MemorySegment seedList, int x) {
            seedList.set((ValueLayout.OfInt) LAYOUT.select(MemoryLayout.PathElement.groupElement("x")), LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("x")), x);
        }

        private static void y(MemorySegment seedList, int y) {
            seedList.set((ValueLayout.OfInt) LAYOUT.select(MemoryLayout.PathElement.groupElement("y")), LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("y")), y);
        }

        private static void z(MemorySegment seedList, int z) {
            seedList.set((ValueLayout.OfInt) LAYOUT.select(MemoryLayout.PathElement.groupElement("z")), LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("z")), z);
        }

        private static void allowedCorners(MemorySegment seedList, int allowedCorners) {
            seedList.set((ValueLayout.OfInt) LAYOUT.select(MemoryLayout.PathElement.groupElement("allowedCorners")), LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("allowedCorners")), allowedCorners);
        }
    }

    private static final class SeedList {
        private static final GroupLayout LAYOUT = MemoryLayout.structLayout(
            ValueLayout.ADDRESS.withName("owner"),
            ValueLayout.ADDRESS.withName("seeds"),
            ValueLayout.JAVA_INT.withName("count"),
            MemoryLayout.paddingLayout(4)
        );

        private static MemorySegment seeds(MemorySegment seedList) {
            return seedList.get((AddressLayout) LAYOUT.select(MemoryLayout.PathElement.groupElement("seeds")), LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("seeds")));
        }
        private static int count(MemorySegment seedList) {
            return seedList.get((ValueLayout.OfInt) LAYOUT.select(MemoryLayout.PathElement.groupElement("count")), LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("count")));
        }

    }

    private static final FunctionDescriptor crack$DESC = FunctionDescriptor.of(
        SeedList.LAYOUT,
        ValueLayout.JAVA_INT,
        ValueLayout.ADDRESS
    );

    private static final FunctionDescriptor freeSeedList$DESC = FunctionDescriptor.ofVoid(
        ValueLayout.ADDRESS
    );

    public static long[] crack(List<BiomeZoomSeedCracker.Constraint> constraints) {
        try (Arena arena = Arena.ofConfined()) {
            int n = constraints.size();
            MemorySegment constraintsNative = arena.allocate(Constraint.LAYOUT, n);
            for (int i = 0; i < n; i++) {
                BiomeZoomSeedCracker.Constraint constraint = constraints.get(i);
                MemorySegment constraintNative = constraintsNative.asSlice(i * Constraint.LAYOUT.byteSize());
                Constraint.x(constraintNative, constraint.x());
                Constraint.y(constraintNative, constraint.y());
                Constraint.z(constraintNative, constraint.z());
                Constraint.allowedCorners(constraintNative, constraint.allowedCorners());
            }

            SymbolLookup lookup = SymbolLookup.libraryLookup(LIBRARY_PATH, arena);

            MethodHandle crack$handle = Linker.nativeLinker().downcallHandle(lookup.findOrThrow("crack"), crack$DESC);
            MethodHandle freeSeedList$handle = Linker.nativeLinker().downcallHandle(lookup.findOrThrow("freeSeedList"), freeSeedList$DESC);

            MemorySegment seedList;
            try {
                seedList = (MemorySegment) crack$handle.invokeExact((SegmentAllocator) arena, n, constraintsNative);

                MemorySegment seeds = SeedList.seeds(seedList).reinterpret(SeedList.count(seedList) * ValueLayout.JAVA_LONG.byteSize());
                long[] result = seeds.toArray(ValueLayout.JAVA_LONG);
                freeSeedList$handle.invokeExact(seedList);

                return result;
            } catch (Throwable t) {
                throw new AssertionError(t);
            }
        }
    }
}
