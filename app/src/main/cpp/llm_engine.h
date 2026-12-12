// Thin, JNI-free C++ layer on top of the llama.cpp C API.
//
// It is deliberately independent of JNI so it can be compiled and tested on a
// desktop machine (see tools/host-test). The Android bridge lives in llm_jni.cpp.
#pragma once

#include <atomic>
#include <cstdint>
#include <cstdio>
#include <functional>
#include <string>
#include <utility>
#include <vector>

struct llama_model;
struct llama_context;
struct llama_sampler;
struct llama_batch_ext;
struct llama_vocab;

namespace llm {

// Status codes returned by Session::ingest() (negative) and Session::next().
enum Status : int32_t {
    OK              =  1,  // next(): a piece was produced (may be empty while a UTF-8 sequence is incomplete)
    END_OF_TURN     =  0,  // next(): the model produced an end-of-generation token
    CONTEXT_FULL    = -1,  // the context window is exhausted
    ABORTED         = -2,  // abort() was called while the model was busy
    DECODE_FAILED   = -3,  // llama_process() returned a fatal error
    TOKENIZE_FAILED = -4,  // tokenization failed / produced no tokens
    PROMPT_TOO_LONG = -5,  // the prompt does not fit into the context window
};

// Called during model loading with a value in [0, 1]. Return false to cancel.
using ProgressFn = std::function<bool(float)>;

// Load all compute backends (from `lib_dir` when backends are built as
// dynamic libraries, e.g. the per-CPU-feature variants on Android) and
// initialise llama.cpp. Safe to call more than once.
void backend_init(const char * lib_dir);

// Human readable list of the CPU features / backends that were selected.
std::string system_info();

class Model {
public:
    ~Model();

    // Load a GGUF file from a filesystem path.
    static Model * load_from_path(const std::string & path, bool use_mmap, const ProgressFn & progress);

    // Load a GGUF that is stored at `offset` inside an already opened file
    // descriptor (for example an uncompressed asset inside the APK).
    // The descriptor is duplicated; the caller keeps ownership of `fd`.
    static Model * load_from_fd(int fd, int64_t offset, bool use_mmap, const ProgressFn & progress);

    llama_model       * raw()   const { return model_; }
    const llama_vocab * vocab() const;

    // Short description ("qwen2 1.5B Q4_K - Medium") and some metadata.
    std::string description() const;
    std::string meta(const char * key) const;
    int32_t     n_ctx_train() const;
    uint64_t    size_bytes() const;
    uint64_t    n_params() const;

    // Format a conversation with the model's chat template. Unknown or
    // missing templates fall back to ChatML. Returns false on failure.
    bool format_chat(const std::vector<std::pair<std::string, std::string>> & messages,
                     bool add_assistant_prefix, std::string & out) const;

    // Number of tokens `text` tokenizes to (with BOS/special handling identical
    // to Session::ingest()).
    int32_t count_tokens(const std::string & text) const;

    std::vector<int32_t> tokenize(const std::string & text, bool add_special, bool parse_special) const;
    std::string token_to_piece(int32_t token, bool special) const;

private:
    Model() = default;
    static Model * load_impl(const std::string & path, FILE * fp, bool use_mmap, const ProgressFn & progress);

    llama_model * model_ = nullptr;
    FILE        * fp_    = nullptr; // owned, only for load_from_fd()
};

struct SamplingParams {
    float    temperature    = 0.7f;
    float    top_p          = 0.9f;
    int32_t  top_k          = 40;
    float    min_p          = 0.05f;
    float    repeat_penalty = 1.1f;
    int32_t  repeat_last_n  = 64;
    uint32_t seed           = 0xFFFFFFFF; // LLAMA_DEFAULT_SEED -> random
};

// One chat session: a llama_context plus the list of tokens that are
// currently stored in its KV cache. Prompts are re-submitted in full every
// turn; the longest common token prefix is reused, so only new text is
// evaluated.
class Session {
public:
    ~Session();

    static Session * create(Model * model, int32_t n_ctx, int32_t n_threads, int32_t n_batch);

    void set_sampling(const SamplingParams & params);

    // Evaluate `prompt` (already formatted with the chat template).
    // Returns the number of prompt tokens (>0) or a negative Status.
    int32_t ingest(const std::string & prompt);

    // Sample and evaluate the next token. On Status::OK `piece` receives the
    // newly completed UTF-8 text (possibly empty).
    int32_t next(std::string & piece);

    // Drop the whole KV cache.
    void reset();

    // Thread-safe: makes a running ingest()/next() return Status::ABORTED.
    void abort() { abort_.store(true); }

    int32_t n_ctx()  const;
    int32_t n_past() const { return (int32_t) cache_.size(); }

    // Number of prompt tokens the last ingest() could reuse from the KV cache.
    int32_t last_reused() const { return n_reused_; }

private:
    Session() = default;
    int32_t decode_range(const std::vector<int32_t> & tokens, size_t from, size_t to, bool logits_for_last);

    Model           * model_   = nullptr;
    llama_context   * ctx_     = nullptr;
    llama_sampler   * smpl_    = nullptr;
    llama_batch_ext * batch_   = nullptr;
    int32_t           n_batch_ = 512;
    int32_t           n_reused_ = 0;

    std::vector<int32_t> cache_;   // tokens in the KV cache, position == index
    std::string          pending_; // bytes of a not yet complete UTF-8 sequence
    std::atomic<bool>    abort_{false};
};

// Length of the longest prefix of `s` that does not end in the middle of a
// UTF-8 multi-byte sequence.
size_t utf8_complete_prefix(const std::string & s);

} // namespace llm
