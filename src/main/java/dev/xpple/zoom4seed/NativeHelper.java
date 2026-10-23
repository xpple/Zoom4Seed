package dev.xpple.zoom4seed;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class NativeHelper {
    private NativeHelper() {
    }

    private static final String LIBRARY_PATH;

    static {
        String libraryName = System.mapLibraryName("zoom4seed");
        Path tempFile;
        try {
            tempFile = Files.createTempFile(libraryName, "");
            Files.copy(Zoom4Seed.MOD_CONTAINER.findPath(libraryName).orElseThrow(), tempFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        LIBRARY_PATH = tempFile.toAbsolutePath().toString();
    }

    private static final FunctionDescriptor crack$DESC = FunctionDescriptor.of(
        ValueLayout.JAVA_INT,
        ValueLayout.JAVA_LONG,
        ValueLayout.ADDRESS,
        ValueLayout.ADDRESS
    );

    public static ResultCode crack(long biomeZoomSeed, Path path, long[] resultPtr) {
        try (Arena arena = Arena.ofConfined()) {
            SymbolLookup lookup = SymbolLookup.libraryLookup(LIBRARY_PATH, arena);
            MethodHandle crack$handle = Linker.nativeLinker().downcallHandle(lookup.findOrThrow("crack"), crack$DESC);

            MemorySegment name = arena.allocateFrom(path.toAbsolutePath().toString());

            MemorySegment result = arena.allocate(ValueLayout.JAVA_LONG);
            ResultCode resultCode;
            try {
                resultCode = ResultCode.values()[(int) crack$handle.invokeExact(biomeZoomSeed, name, result)];
            } catch (Throwable t) {
                throw new AssertionError(t);
            }
            if (resultCode == ResultCode.SUCCESS) {
                resultPtr[0] = result.getAtIndex(ValueLayout.JAVA_LONG, 0);
            }
            return resultCode;
        }
    }

    public enum ResultCode {
        SUCCESS,
        NO_MATCH,
        FILE_NOT_FOUND,
        INCORRECT_TABLE_SIZE,
        MMAP_ERROR,
        UNKNOWN_ERROR,
    }
}
