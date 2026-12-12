# Desktop build of the native inference layer, for quick testing without an
# Android device:
#
#   cmake -S tools/host-test -B build-host -DLLAMA_CPP_DIR=/path/to/llama.cpp
#   cmake --build build-host -j
#   ./build-host/engine_test /path/to/model.gguf
cmake_minimum_required(VERSION 3.22)
project(localllm_host_test LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(LLAMA_CPP_DIR "" CACHE PATH "llama.cpp source tree")
if (NOT LLAMA_CPP_DIR)
    message(FATAL_ERROR "Set -DLLAMA_CPP_DIR=/path/to/llama.cpp")
endif()

set(BUILD_SHARED_LIBS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP      OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL        OFF CACHE BOOL "" FORCE)
add_subdirectory(${LLAMA_CPP_DIR} llama.cpp)

set(APP_CPP ${CMAKE_CURRENT_LIST_DIR}/../../app/src/main/cpp)

add_executable(engine_test engine_test.cpp ${APP_CPP}/llm_engine.cpp)
target_include_directories(engine_test PRIVATE ${APP_CPP})
target_link_libraries(engine_test PRIVATE llama ggml Threads::Threads)
find_package(Threads REQUIRED)
target_compile_options(engine_test PRIVATE -Wall -Wextra -Wno-unused-parameter)

# Compile-only check of the JNI bridge against the JDK's jni.h and a stub
# <android/log.h>, so signature mistakes are caught without the NDK.
find_package(JNI QUIET)
if (JNI_FOUND)
    add_library(jni_compile_check OBJECT ${APP_CPP}/llm_jni.cpp)
    target_include_directories(jni_compile_check PRIVATE ${APP_CPP} ${JNI_INCLUDE_DIRS} ${CMAKE_CURRENT_LIST_DIR}/stubs)
    target_link_libraries(jni_compile_check PRIVATE llama ggml)
    target_compile_options(jni_compile_check PRIVATE -Wall -Wextra -Wno-unused-parameter)
endif()
