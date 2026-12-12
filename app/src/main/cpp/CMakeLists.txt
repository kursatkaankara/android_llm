cmake_minimum_required(VERSION 3.22.1)

project(localllm LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ---------------------------------------------------------------------------
# llama.cpp
#
# By default the pinned llama.cpp release is downloaded at configure time.
# Pass -DLLAMA_CPP_DIR=/path/to/llama.cpp to build against a local checkout
# (e.g. for offline builds).
# ---------------------------------------------------------------------------
set(LLAMA_CPP_TAG "b13209" CACHE STRING "llama.cpp release tag to build against")
set(LLAMA_CPP_DIR "" CACHE PATH "Local llama.cpp source tree (optional)")

# Build llama.cpp as shared libraries, with one CPU backend per ARM feature
# level (armv8.0, armv8.2+dotprod, armv8.6+i8mm, armv9 ...). The best one for
# the device is picked at runtime by ggml_backend_load_all_from_path().
set(BUILD_SHARED_LIBS      ON  CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP        OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL          OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE            OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP            OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE         OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL        ON  CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS  ON  CACHE BOOL "" FORCE)
if (ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_CPU_KLEIDIAI  ON  CACHE BOOL "" FORCE)
endif()

if (LLAMA_CPP_DIR)
    message(STATUS "Using local llama.cpp from ${LLAMA_CPP_DIR}")
    add_subdirectory(${LLAMA_CPP_DIR} llama.cpp)
else()
    include(FetchContent)
    message(STATUS "Fetching llama.cpp ${LLAMA_CPP_TAG}")
    FetchContent_Declare(
        llama_cpp
        URL https://github.com/ggml-org/llama.cpp/archive/refs/tags/${LLAMA_CPP_TAG}.tar.gz
        DOWNLOAD_EXTRACT_TIMESTAMP TRUE
    )
    FetchContent_MakeAvailable(llama_cpp)
endif()

# ---------------------------------------------------------------------------
# JNI library
# ---------------------------------------------------------------------------
add_library(localllm SHARED
    llm_engine.cpp
    llm_jni.cpp
)

target_link_libraries(localllm PRIVATE
    llama
    ggml
    android
    log
)

target_compile_options(localllm PRIVATE -O3 -Wall -Wno-unused-function)
