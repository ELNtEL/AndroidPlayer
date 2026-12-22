cmake_minimum_required(VERSION 3.22)
project(playereq CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
add_library(playereq SHARED dsp/engine.cpp dsp/params.cpp jni/eq_jni.cpp)
target_include_directories(playereq PRIVATE dsp)
# -O2 in debug builds too: unoptimised audio code could cause dropouts.
target_compile_options(playereq PRIVATE -Wall -Wextra -O2 -fvisibility=hidden)
target_link_options(playereq PRIVATE -Wl,--gc-sections)
