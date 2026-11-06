cmake_minimum_required(VERSION 4.2)
project(zoombrute LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 23)

find_package(OpenMP REQUIRED COMPONENTS CXX)

add_library(zoombrute SHARED zoombrute.cpp)

set_target_properties(zoombrute PROPERTIES
    POSITION_INDEPENDENT_CODE ON
)

if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif()

target_compile_options(zoombrute PRIVATE
    -O3 -fPIC -fwrapv -Wall -Wextra
)

target_link_libraries(zoombrute PRIVATE
    OpenMP::OpenMP_CXX
)
