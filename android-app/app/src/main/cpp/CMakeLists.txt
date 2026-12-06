cmake_minimum_required(VERSION 3.22.1)
project("guitatuna_dsp" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    guitatuna_dsp
    SHARED
    guitatuna_dsp.cpp
)

target_compile_options(guitatuna_dsp PRIVATE -O3 -ffast-math)
target_link_options(guitatuna_dsp PRIVATE "-Wl,-z,max-page-size=16384")

find_library(log-lib log)

target_link_libraries(
    guitatuna_dsp
    ${log-lib}
)
