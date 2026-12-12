#include "llm_engine.h"

#include "ggml-backend.h"
#include "llama.h"

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <mutex>
#include <unistd.h>

namespace llm {

// ---------------------------------------------------------------------------
// backend
// ---------------------------------------------------------------------------

void backend_init(const char * lib_dir) {
    static std::once_flag once;
    std::call_once(once, [lib_dir] {
        if (lib_dir != nullptr && lib_dir[0] != '\0') {
            ggml_backend_load_all_from_path(lib_dir);
        } else {
            ggml_backend_load_all();
        }
        llama_backend_init();
    });
}

std::string system_info() {
    std::string out;
    for (size_t i = 0; i < ggml_backend_reg_count(); ++i) {
        ggml_backend_reg_t reg = ggml_backend_reg_get(i);
        if (!out.empty()) {
            out += ", ";
        }
        out += ggml_backend_reg_name(reg);
    }
    out += "\n";
    out += llama_print_system_info();
    return out;
}

size_t utf8_complete_prefix(const std::string & s) {
    const size_t n = s.size();
    // Walk back over at most 4 bytes to find the start of the last sequence.
    for (size_t i = 1; i <= 4 && i <= n; ++i) {
        const auto c = static_cast<unsigned char>(s[n - i]);
        if ((c & 0xC0) == 0x80) {
            continue; // continuation byte
        }
        size_t need = 1;
        if      ((c & 0xE0) == 0xC0) need = 2;
        else if ((c & 0xF0) == 0xE0) need = 3;
        else if ((c & 0xF8) == 0xF0) need = 4;
        return need > i ? n - i : n;
    }
    return n;
}

// ---------------------------------------------------------------------------
// Model
// ---------------------------------------------------------------------------

namespace {

struct ProgressCtx {
    const ProgressFn * fn;
};

bool progress_trampoline(float progress, void * user_data) {
    auto * pc = static_cast<ProgressCtx *>(user_data);
    if (pc == nullptr || pc->fn == nullptr || !*pc->fn) {
        return true;
    }
    return (*pc->fn)(progress);
}

} // namespace

Model * Model::load_impl(const std::string & path, FILE * fp, bool use_mmap, const ProgressFn & progress) {
    llama_model_params params = llama_model_default_params();
    params.n_gpu_layers = 0; // CPU only
    params.load_mode    = use_mmap ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;

    ProgressCtx pc{&progress};
    if (progress) {
        params.progress_callback           = progress_trampoline;
        params.progress_callback_user_data = &pc;
    }

    llama_model * raw = nullptr;
    if (fp != nullptr) {
        raw = llama_model_load_from_file_ptr(fp, params);
    } else {
        raw = llama_model_load_from_file(path.c_str(), params);
    }
    if (raw == nullptr) {
        return nullptr;
    }
    auto * m  = new Model();
    m->model_ = raw;
    return m;
}

Model * Model::load_from_path(const std::string & path, bool use_mmap, const ProgressFn & progress) {
    Model * m = load_impl(path, nullptr, use_mmap, progress);
    if (m == nullptr && use_mmap) {
        // Some file systems do not support mmap - retry with plain reads.
        m = load_impl(path, nullptr, false, progress);
    }
    return m;
}

Model * Model::load_from_fd(int fd, int64_t offset, bool use_mmap, const ProgressFn & progress) {
    // An embedded GGUF can only be memory mapped if its data section ends up
    // aligned in the containing file; the data section itself is 32-byte
    // aligned inside the GGUF, so require the same for the start offset.
    const bool can_mmap = use_mmap && (offset % 32 == 0);

    for (int attempt = 0; attempt < 2; ++attempt) {
        const bool mmap_now = attempt == 0 ? can_mmap : false;
        if (attempt == 1 && !can_mmap) {
            break; // first attempt was already without mmap
        }
        const int dup_fd = dup(fd);
        if (dup_fd < 0) {
            return nullptr;
        }
        FILE * fp = fdopen(dup_fd, "rb");
        if (fp == nullptr) {
            close(dup_fd);
            return nullptr;
        }
        if (fseeko(fp, static_cast<off_t>(offset), SEEK_SET) != 0) {
            fclose(fp);
            return nullptr;
        }
        Model * m = load_impl(std::string(), fp, mmap_now, progress);
        if (m != nullptr) {
            m->fp_ = fp; // keep the file open for the lifetime of the model
            return m;
        }
        fclose(fp);
    }
    return nullptr;
}

Model::~Model() {
    if (model_ != nullptr) {
        llama_model_free(model_);
    }
    if (fp_ != nullptr) {
        fclose(fp_);
    }
}

const llama_vocab * Model::vocab() const {
    return llama_model_get_vocab(model_);
}

std::string Model::description() const {
    char buf[256];
    const int32_t n = llama_model_desc(model_, buf, sizeof(buf));
    return n > 0 ? std::string(buf) : std::string();
}

std::string Model::meta(const char * key) const {
    std::vector<char> buf(512);
    int32_t n = llama_model_meta_val_str(model_, key, buf.data(), buf.size());
    if (n >= (int32_t) buf.size()) {
        buf.resize(n + 1);
        n = llama_model_meta_val_str(model_, key, buf.data(), buf.size());
    }
    return n >= 0 ? std::string(buf.data(), n) : std::string();
}

int32_t  Model::n_ctx_train() const { return llama_model_n_ctx_train(model_); }
uint64_t Model::size_bytes()  const { return llama_model_size(model_); }
uint64_t Model::n_params()    const { return llama_model_n_params(model_); }

bool Model::format_chat(const std::vector<std::pair<std::string, std::string>> & messages,
                        bool add_assistant_prefix, std::string & out) const {
    std::vector<llama_chat_message> chat;
    chat.reserve(messages.size());
    size_t total = 0;
    for (const auto & m : messages) {
        chat.push_back({m.first.c_str(), m.second.c_str()});
        total += m.first.size() + m.second.size();
    }

    auto apply = [&](const char * tmpl) -> bool {
        std::vector<char> buf(total * 2 + 1024);
        int32_t n = llama_chat_apply_template(tmpl, chat.data(), chat.size(), add_assistant_prefix,
                                              buf.data(), (int32_t) buf.size());
        if (n > (int32_t) buf.size()) {
            buf.resize(n);
            n = llama_chat_apply_template(tmpl, chat.data(), chat.size(), add_assistant_prefix,
                                          buf.data(), (int32_t) buf.size());
        }
        if (n < 0) {
            return false;
        }
        out.assign(buf.data(), n);
        return true;
    };

    const char * tmpl = llama_model_chat_template(model_, /* name */ nullptr);
    if (tmpl != nullptr && apply(tmpl)) {
        return true;
    }
    return apply("chatml");
}

std::vector<int32_t> Model::tokenize(const std::string & text, bool add_special, bool parse_special) const {
    const llama_vocab * v = vocab();
    int32_t n = -llama_tokenize(v, text.data(), (int32_t) text.size(), nullptr, 0, add_special, parse_special);
    if (n <= 0) {
        return {};
    }
    std::vector<int32_t> tokens(n);
    n = llama_tokenize(v, text.data(), (int32_t) text.size(), tokens.data(), n, add_special, parse_special);
    if (n < 0) {
        return {};
    }
    tokens.resize(n);
    return tokens;
}

int32_t Model::count_tokens(const std::string & text) const {
    const int32_t n = -llama_tokenize(vocab(), text.data(), (int32_t) text.size(), nullptr, 0, true, true);
    return n < 0 ? 0 : n;
}

std::string Model::token_to_piece(int32_t token, bool special) const {
    char buf[256];
    int32_t n = llama_token_to_piece(vocab(), token, buf, sizeof(buf), 0, special);
    if (n >= 0) {
        return std::string(buf, n);
    }
    std::string big(-n, '\0');
    n = llama_token_to_piece(vocab(), token, big.data(), (int32_t) big.size(), 0, special);
    if (n < 0) {
        return std::string();
    }
    big.resize(n);
    return big;
}

// ---------------------------------------------------------------------------
// Session
// ---------------------------------------------------------------------------

namespace {

bool abort_trampoline(void * data) {
    return static_cast<std::atomic<bool> *>(data)->load();
}

} // namespace

Session * Session::create(Model * model, int32_t n_ctx, int32_t n_threads, int32_t n_batch) {
    if (model == nullptr) {
        return nullptr;
    }
    const int32_t n_train = model->n_ctx_train();
    if (n_ctx <= 0) {
        n_ctx = 4096;
    }
    if (n_train > 0 && n_ctx > n_train) {
        n_ctx = n_train;
    }
    n_batch   = std::max(32, std::min(n_batch, n_ctx));
    n_threads = std::max(1, n_threads);

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx           = (uint32_t) n_ctx;
    cp.n_batch         = (uint32_t) n_batch;
    cp.n_ubatch        = (uint32_t) n_batch;
    cp.n_seq_max       = 1;
    cp.n_threads       = n_threads;
    cp.n_threads_batch = n_threads;

    llama_context * ctx = llama_init_from_model(model->raw(), cp);
    if (ctx == nullptr) {
        return nullptr;
    }

    auto * s     = new Session();
    s->model_    = model;
    s->ctx_      = ctx;
    s->n_batch_  = n_batch;
    s->batch_    = llama_batch_ext_init(ctx);
    llama_set_abort_callback(ctx, abort_trampoline, &s->abort_);
    s->set_sampling(SamplingParams());
    return s;
}

Session::~Session() {
    if (smpl_ != nullptr) {
        llama_sampler_free(smpl_);
    }
    if (batch_ != nullptr) {
        llama_batch_ext_free(batch_);
    }
    if (ctx_ != nullptr) {
        llama_free(ctx_);
    }
}

int32_t Session::n_ctx() const {
    return (int32_t) llama_n_ctx(ctx_);
}

void Session::set_sampling(const SamplingParams & p) {
    if (smpl_ != nullptr) {
        llama_sampler_free(smpl_);
    }
    smpl_ = llama_sampler_chain_init(llama_sampler_chain_default_params());

    if (p.repeat_penalty > 0.0f && p.repeat_penalty != 1.0f && p.repeat_last_n != 0) {
        const int32_t n_vocab = llama_vocab_n_tokens(model_->vocab());
        llama_sampler_chain_add(smpl_, llama_sampler_init_penalties(n_vocab, p.repeat_last_n, p.repeat_penalty, 0.0f, 0.0f));
    }
    if (p.temperature <= 0.0f) {
        llama_sampler_chain_add(smpl_, llama_sampler_init_greedy());
        return;
    }
    if (p.top_k > 0) {
        llama_sampler_chain_add(smpl_, llama_sampler_init_top_k(p.top_k));
    }
    if (p.top_p > 0.0f && p.top_p < 1.0f) {
        llama_sampler_chain_add(smpl_, llama_sampler_init_top_p(p.top_p, 1));
    }
    if (p.min_p > 0.0f && p.min_p < 1.0f) {
        llama_sampler_chain_add(smpl_, llama_sampler_init_min_p(p.min_p, 1));
    }
    llama_sampler_chain_add(smpl_, llama_sampler_init_temp(p.temperature));
    llama_sampler_chain_add(smpl_, llama_sampler_init_dist(p.seed));
}

void Session::reset() {
    llama_memory_clear(llama_get_memory(ctx_), true);
    cache_.clear();
    pending_.clear();
}

int32_t Session::decode_range(const std::vector<int32_t> & tokens, size_t from, size_t to, bool logits_for_last) {
    for (size_t i = from; i < to; i += (size_t) n_batch_) {
        const size_t n = std::min((size_t) n_batch_, to - i);
        llama_batch_ext_clear(batch_);
        for (size_t j = 0; j < n; ++j) {
            const int32_t idx = llama_batch_ext_add_token(batch_, 0, tokens[i + j]);
            if (idx < 0) {
                return DECODE_FAILED;
            }
            const llama_pos pos = (llama_pos) (i + j);
            llama_batch_ext_set_pos(batch_, idx, &pos);
        }
        if (logits_for_last && i + n == to) {
            llama_batch_ext_set_output_logits(batch_, (int32_t) n - 1, true);
        }

        const int32_t ret = llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch_);
        if (ret != 0) {
            // Drop whatever part of this chunk may have been stored, so the
            // cache bookkeeping matches the KV cache again.
            if (!llama_memory_seq_rm(llama_get_memory(ctx_), 0, (llama_pos) i, -1)) {
                reset();
            } else {
                cache_.resize(i);
            }
            if (ret == 2) {
                return ABORTED;
            }
            return ret == 1 ? CONTEXT_FULL : DECODE_FAILED;
        }
        cache_.insert(cache_.end(), tokens.begin() + (long) i, tokens.begin() + (long) (i + n));
    }
    return OK;
}

int32_t Session::ingest(const std::string & prompt) {
    abort_.store(false);
    pending_.clear();
    n_reused_ = 0;
    llama_sampler_reset(smpl_);

    std::vector<int32_t> tokens = model_->tokenize(prompt, /* add_special */ true, /* parse_special */ true);
    if (tokens.empty()) {
        return TOKENIZE_FAILED;
    }
    // keep room for at least a few generated tokens
    if ((int32_t) tokens.size() + 4 > n_ctx()) {
        return PROMPT_TOO_LONG;
    }

    // Longest common prefix with what is already in the KV cache.
    size_t n_keep = 0;
    while (n_keep < cache_.size() && n_keep < tokens.size() && cache_[n_keep] == tokens[n_keep]) {
        ++n_keep;
    }
    // At least the last prompt token has to be evaluated to get fresh logits.
    if (n_keep == tokens.size()) {
        --n_keep;
    }
    if (n_keep < cache_.size()) {
        if (llama_memory_seq_rm(llama_get_memory(ctx_), 0, (llama_pos) n_keep, -1)) {
            cache_.resize(n_keep);
        } else {
            // e.g. recurrent models cannot drop a suffix: start over
            reset();
            n_keep = 0;
        }
    }

    n_reused_ = (int32_t) n_keep;
    const int32_t ret = decode_range(tokens, n_keep, tokens.size(), true);
    if (ret != OK) {
        return ret;
    }
    return (int32_t) tokens.size();
}

int32_t Session::next(std::string & piece) {
    piece.clear();
    if (abort_.load()) {
        return ABORTED;
    }
    if ((int32_t) cache_.size() >= n_ctx()) {
        return CONTEXT_FULL;
    }

    const llama_token tok = llama_sampler_sample(smpl_, ctx_, -1);
    if (llama_vocab_is_eog(model_->vocab(), tok)) {
        piece.swap(pending_); // flush whatever is left
        return END_OF_TURN;
    }

    // Evaluate the sampled token so the next call has logits.
    llama_batch_ext_clear(batch_);
    const int32_t idx = llama_batch_ext_add_token(batch_, 0, tok);
    const llama_pos pos = (llama_pos) cache_.size();
    llama_batch_ext_set_pos(batch_, idx, &pos);
    llama_batch_ext_set_output_logits(batch_, idx, true);
    const int32_t ret = llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch_);
    if (ret != 0) {
        llama_memory_seq_rm(llama_get_memory(ctx_), 0, pos, -1);
        if (ret == 2) {
            return ABORTED;
        }
        return ret == 1 ? CONTEXT_FULL : DECODE_FAILED;
    }
    cache_.push_back(tok);

    pending_ += model_->token_to_piece(tok, /* special */ false);
    const size_t complete = utf8_complete_prefix(pending_);
    piece.assign(pending_, 0, complete);
    pending_.erase(0, complete);
    return OK;
}

} // namespace llm
