cmake_minimum_required(VERSION 3.22.1)
project(gluko C CXX)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
add_library(gluko SHARED
    gluko_jni.cpp
    libre2/gen2/legacy.cpp
    libre2/gen2/protocol.c)
target_compile_options(gluko PRIVATE -O2 -fvisibility=hidden)
