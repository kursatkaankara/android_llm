// Minimal stand-in for the NDK's <android/log.h>, used only by the host-side
// compile check of llm_jni.cpp.
#pragma once
#include <cstdio>
enum { ANDROID_LOG_DEBUG = 3, ANDROID_LOG_INFO = 4, ANDROID_LOG_WARN = 5, ANDROID_LOG_ERROR = 6 };
#define __android_log_print(prio, tag, ...) (std::fprintf(stderr, __VA_ARGS__), std::fputc('\n', stderr))
#define __android_log_write(prio, tag, text) std::fputs(text, stderr)
