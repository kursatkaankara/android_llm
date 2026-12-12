// JNI bridge between Kotlin (io.github.kursatkaankara.localllm.llm.LlamaNative)
// and the llm_engine C++ layer.
//
// Strings are exchanged as UTF-8 byte arrays instead of jstring, because JNI's
// "modified UTF-8" cannot represent characters outside the BMP (emoji, ...).

#include "llm_engine.h"

#include "llama.h"

#include <android/log.h>
#include <jni.h>

#include <string>
#include <vector>

#define LOG_TAG "LocalLLM"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define JNI_FN(name) Java_io_github_kursatkaankara_localllm_llm_LlamaNative_##name

namespace {

struct JniSession {
    llm::Session * session     = nullptr;
    int32_t        last_status = llm::OK;
};

void log_callback(ggml_log_level level, const char * text, void * /*user_data*/) {
    int prio = ANDROID_LOG_DEBUG;
    switch (level) {
        case GGML_LOG_LEVEL_ERROR: prio = ANDROID_LOG_ERROR; break;
        case GGML_LOG_LEVEL_WARN:  prio = ANDROID_LOG_WARN;  break;
        case GGML_LOG_LEVEL_INFO:  prio = ANDROID_LOG_INFO;  break;
        default:                   prio = ANDROID_LOG_DEBUG; break;
    }
    if (prio >= ANDROID_LOG_INFO) {
        __android_log_write(prio, "llama.cpp", text);
    }
}

std::string to_string(JNIEnv * env, jbyteArray bytes) {
    if (bytes == nullptr) {
        return {};
    }
    const jsize n = env->GetArrayLength(bytes);
    std::string out((size_t) n, '\0');
    if (n > 0) {
        env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte *>(out.data()));
    }
    return out;
}

std::string to_string(JNIEnv * env, jstring str) {
    if (str == nullptr) {
        return {};
    }
    const char * chars = env->GetStringUTFChars(str, nullptr);
    std::string out(chars != nullptr ? chars : "");
    env->ReleaseStringUTFChars(str, chars);
    return out;
}

jbyteArray to_bytes(JNIEnv * env, const std::string & s) {
    jbyteArray arr = env->NewByteArray((jsize) s.size());
    if (arr != nullptr && !s.empty()) {
        env->SetByteArrayRegion(arr, 0, (jsize) s.size(), reinterpret_cast<const jbyte *>(s.data()));
    }
    return arr;
}

// Wraps an optional Kotlin LoadProgressListener into a ProgressFn.
llm::ProgressFn make_progress(JNIEnv * env, jobject listener) {
    if (listener == nullptr) {
        return {};
    }
    jclass cls = env->GetObjectClass(listener);
    jmethodID mid = env->GetMethodID(cls, "onProgress", "(F)Z");
    env->DeleteLocalRef(cls);
    if (mid == nullptr) {
        env->ExceptionClear();
        return {};
    }
    // Model loading runs synchronously on the calling thread, so env/listener stay valid.
    return [env, listener, mid](float p) -> bool {
        const jboolean keep_going = env->CallBooleanMethod(listener, mid, (jfloat) p);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            return false;
        }
        return keep_going == JNI_TRUE;
    };
}

llm::Model   * as_model(jlong h)   { return reinterpret_cast<llm::Model *>(h); }
JniSession   * as_session(jlong h) { return reinterpret_cast<JniSession *>(h); }

} // namespace

extern "C" {

JNIEXPORT void JNICALL
JNI_FN(backendInit)(JNIEnv * env, jclass, jstring jlib_dir) {
    llama_log_set(log_callback, nullptr);
    const std::string lib_dir = to_string(env, jlib_dir);
    LOGI("Loading ggml backends from %s", lib_dir.c_str());
    llm::backend_init(lib_dir.c_str());
}

JNIEXPORT jstring JNICALL
JNI_FN(systemInfo)(JNIEnv * env, jclass) {
    return env->NewStringUTF(llm::system_info().c_str());
}

JNIEXPORT jlong JNICALL
JNI_FN(loadModel)(JNIEnv * env, jclass, jstring jpath, jboolean use_mmap, jobject listener) {
    const std::string path = to_string(env, jpath);
    LOGI("Loading model %s", path.c_str());
    llm::Model * m = llm::Model::load_from_path(path, use_mmap == JNI_TRUE, make_progress(env, listener));
    if (m == nullptr) {
        LOGE("Failed to load model %s", path.c_str());
    }
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT jlong JNICALL
JNI_FN(loadModelFd)(JNIEnv * env, jclass, jint fd, jlong offset, jboolean use_mmap, jobject listener) {
    LOGI("Loading embedded model, fd=%d offset=%lld", (int) fd, (long long) offset);
    llm::Model * m = llm::Model::load_from_fd(fd, offset, use_mmap == JNI_TRUE, make_progress(env, listener));
    if (m == nullptr) {
        LOGE("Failed to load embedded model");
    }
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT void JNICALL
JNI_FN(freeModel)(JNIEnv *, jclass, jlong model) {
    delete as_model(model);
}

JNIEXPORT jobjectArray JNICALL
JNI_FN(modelInfo)(JNIEnv * env, jclass, jlong model) {
    llm::Model * m = as_model(model);
    const std::string values[] = {
        m->description(),
        m->meta("general.name"),
        std::to_string(m->n_ctx_train()),
        std::to_string(m->size_bytes()),
        std::to_string(m->n_params()),
        m->meta("general.architecture"),
    };
    const jsize n = (jsize) (sizeof(values) / sizeof(values[0]));
    jclass bytes_cls = env->FindClass("[B");
    jobjectArray arr = env->NewObjectArray(n, bytes_cls, nullptr);
    for (jsize i = 0; i < n; ++i) {
        jbyteArray b = to_bytes(env, values[i]);
        env->SetObjectArrayElement(arr, i, b);
        env->DeleteLocalRef(b);
    }
    return arr;
}

JNIEXPORT jbyteArray JNICALL
JNI_FN(formatChat)(JNIEnv * env, jclass, jlong model, jobjectArray jroles, jobjectArray jcontents, jboolean add_assistant) {
    const jsize n = env->GetArrayLength(jroles);
    std::vector<std::pair<std::string, std::string>> messages;
    messages.reserve((size_t) n);
    for (jsize i = 0; i < n; ++i) {
        auto * role    = (jstring)    env->GetObjectArrayElement(jroles, i);
        auto * content = (jbyteArray) env->GetObjectArrayElement(jcontents, i);
        messages.emplace_back(to_string(env, role), to_string(env, content));
        env->DeleteLocalRef(role);
        env->DeleteLocalRef(content);
    }
    std::string out;
    if (!as_model(model)->format_chat(messages, add_assistant == JNI_TRUE, out)) {
        return nullptr;
    }
    return to_bytes(env, out);
}

JNIEXPORT jint JNICALL
JNI_FN(countTokens)(JNIEnv * env, jclass, jlong model, jbyteArray text) {
    return as_model(model)->count_tokens(to_string(env, text));
}

JNIEXPORT jlong JNICALL
JNI_FN(createSession)(JNIEnv *, jclass, jlong model, jint n_ctx, jint n_threads, jint n_batch) {
    llm::Session * s = llm::Session::create(as_model(model), n_ctx, n_threads, n_batch);
    if (s == nullptr) {
        LOGE("Failed to create context (n_ctx=%d)", (int) n_ctx);
        return 0;
    }
    auto * js    = new JniSession();
    js->session  = s;
    return reinterpret_cast<jlong>(js);
}

JNIEXPORT void JNICALL
JNI_FN(freeSession)(JNIEnv *, jclass, jlong session) {
    JniSession * js = as_session(session);
    if (js != nullptr) {
        delete js->session;
        delete js;
    }
}

JNIEXPORT void JNICALL
JNI_FN(setSampling)(JNIEnv *, jclass, jlong session, jfloat temperature, jfloat top_p, jint top_k,
                    jfloat min_p, jfloat repeat_penalty, jint repeat_last_n, jint seed) {
    llm::SamplingParams p;
    p.temperature    = temperature;
    p.top_p          = top_p;
    p.top_k          = top_k;
    p.min_p          = min_p;
    p.repeat_penalty = repeat_penalty;
    p.repeat_last_n  = repeat_last_n;
    p.seed           = seed < 0 ? LLAMA_DEFAULT_SEED : (uint32_t) seed;
    as_session(session)->session->set_sampling(p);
}

JNIEXPORT jint JNICALL
JNI_FN(ingest)(JNIEnv * env, jclass, jlong session, jbyteArray prompt) {
    JniSession * js = as_session(session);
    const int32_t r = js->session->ingest(to_string(env, prompt));
    js->last_status = r > 0 ? llm::OK : r;
    return r;
}

JNIEXPORT jint JNICALL
JNI_FN(promptReused)(JNIEnv *, jclass, jlong session) {
    return as_session(session)->session->last_reused();
}

JNIEXPORT jbyteArray JNICALL
JNI_FN(next)(JNIEnv * env, jclass, jlong session) {
    JniSession * js = as_session(session);
    std::string piece;
    const int32_t r = js->session->next(piece);
    js->last_status = r;
    if (r == llm::OK) {
        return to_bytes(env, piece);
    }
    // Generation stopped; the reason is available through lastStatus().
    return nullptr;
}

JNIEXPORT jint JNICALL
JNI_FN(lastStatus)(JNIEnv *, jclass, jlong session) {
    return as_session(session)->last_status;
}

JNIEXPORT void JNICALL
JNI_FN(abort)(JNIEnv *, jclass, jlong session) {
    as_session(session)->session->abort();
}

JNIEXPORT void JNICALL
JNI_FN(resetSession)(JNIEnv *, jclass, jlong session) {
    as_session(session)->session->reset();
}

JNIEXPORT jint JNICALL
JNI_FN(contextSize)(JNIEnv *, jclass, jlong session) {
    return as_session(session)->session->n_ctx();
}

JNIEXPORT jint JNICALL
JNI_FN(contextUsed)(JNIEnv *, jclass, jlong session) {
    return as_session(session)->session->n_past();
}

} // extern "C"
