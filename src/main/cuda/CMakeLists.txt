cmake_minimum_required(VERSION 4.2)
project(zoom4seed LANGUAGES CUDA CXX)

set(CMAKE_CUDA_STANDARD 23)
set(CMAKE_CXX_STANDARD 23)

add_library(zoom4seed SHARED zoom4seed.cu)
# add_executable(zoom4seed zoom4seed.cu)

set_target_properties(zoom4seed PROPERTIES
        CUDA_SEPARABLE_COMPILATION ON
        POSITION_INDEPENDENT_CODE ON
)

if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif()

target_compile_options(zoom4seed PRIVATE
        # Host flags
        $<$<COMPILE_LANGUAGE:CXX>:-O3 -fPIC -fwrapv -Wall -Wextra>

        # CUDA flags
        $<$<COMPILE_LANGUAGE:CUDA>:-O3
        -Xcompiler=-fPIC
        -Xcompiler=-fwrapv
        -Xcompiler=-Wall
        -Xcompiler=-Wextra
        >
)
