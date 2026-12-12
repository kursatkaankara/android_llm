// Smoke test for llm_engine on a desktop machine. Any GGUF works; a tiny
// random model is enough to exercise the code paths (output is gibberish).
//
//   engine_test model.gguf
#include "llm_engine.h"

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <string>
#include <thread>
#include <unistd.h>
#include <vector>

#define CHECK(cond)                                                                 \
    do {                                                                            \
        if (!(cond)) {                                                              \
            std::fprintf(stderr, "CHECK failed at %s:%d: %s\n", __FILE__, __LINE__, #cond); \
            std::exit(1);                                                           \
        }                                                                           \
    } while (0)

using Messages = std::vector<std::pair<std::string, std::string>>;

static std::string generate(llm::Session & s, int max_tokens, int * out_status = nullptr) {
    std::string text, piece;
    int st = llm::OK;
    for (int i = 0; i < max_tokens; ++i) {
        st = s.next(piece);
        if (st != llm::OK) {
            break;
        }
        text += piece;
    }
    if (out_status) *out_status = st;
    return text;
}

static void test_utf8() {
    CHECK(llm::utf8_complete_prefix("abc") == 3);
    const std::string s = "\xC5\x9F";       // 'ş'
    CHECK(llm::utf8_complete_prefix(s) == 2);
    CHECK(llm::utf8_complete_prefix(s.substr(0, 1)) == 0);
    const std::string emoji = "a\xF0\x9F\x98\x80"; // a😀
    CHECK(llm::utf8_complete_prefix(emoji) == 5);
    CHECK(llm::utf8_complete_prefix(emoji.substr(0, 3)) == 1);
    CHECK(llm::utf8_complete_prefix(emoji.substr(0, 4)) == 1);
    std::printf("[ok] utf8\n");
}

int main(int argc, char ** argv) {
    if (argc < 2) {
        std::fprintf(stderr, "usage: %s model.gguf\n", argv[0]);
        return 2;
    }
    const std::string path = argv[1];
    test_utf8();

    llm::backend_init(nullptr);
    std::printf("%s\n", llm::system_info().c_str());

    float last_progress = -1.0f;
    llm::Model * model = llm::Model::load_from_path(path, true, [&](float p) { last_progress = p; return true; });
    CHECK(model != nullptr);
    CHECK(last_progress >= 0.99f);
    std::printf("[ok] load: %s | name=%s | n_ctx_train=%d | %.1f MiB\n", model->description().c_str(),
                model->meta("general.name").c_str(), model->n_ctx_train(), model->size_bytes() / 1048576.0);

    // --- chat formatting -----------------------------------------------------
    Messages msgs = {{"system", "Sen yardımsever bir asistansın."}, {"user", "Merhaba! Nasılsın? 😀"}};
    std::string prompt;
    CHECK(model->format_chat(msgs, true, prompt));
    std::printf("--- prompt ---\n%s\n--------------\n", prompt.c_str());
    CHECK(prompt.find("<|im_start|>assistant") != std::string::npos);
    const int n_prompt_tokens = model->count_tokens(prompt);
    CHECK(n_prompt_tokens > 10);

    // --- first turn ------------------------------------------------------------
    llm::Session * s = llm::Session::create(model, 1024, 4, 64);
    CHECK(s != nullptr);
    CHECK(s->n_ctx() == 1024);
    llm::SamplingParams greedy;
    greedy.temperature = 0.0f;
    greedy.repeat_penalty = 1.0f;
    s->set_sampling(greedy);

    int r = s->ingest(prompt);
    CHECK(r == n_prompt_tokens);
    CHECK(s->last_reused() == 0);
    CHECK(s->n_past() == n_prompt_tokens);
    const std::string reply1 = generate(*s, 24);
    std::printf("[ok] turn 1: %d prompt tokens -> %zu bytes reply, n_past=%d\n", r, reply1.size(), s->n_past());

    // --- second turn reuses the cached prefix -----------------------------------
    msgs.push_back({"assistant", reply1});
    msgs.push_back({"user", "İkinci soru: çok güzel, değil mi?"});
    CHECK(model->format_chat(msgs, true, prompt));
    r = s->ingest(prompt);
    CHECK(r > n_prompt_tokens);
    std::printf("[ok] turn 2: %d prompt tokens, %d reused from cache\n", r, s->last_reused());
    CHECK(s->last_reused() >= n_prompt_tokens);
    const std::string reply2 = generate(*s, 16);

    // --- determinism: a fresh session with the same prompt gives the same text --
    {
        llm::Session * s2 = llm::Session::create(model, 1024, 4, 512);
        s2->set_sampling(greedy);
        CHECK(s2->ingest(prompt) == r);
        const std::string again = generate(*s2, 16);
        CHECK(again == reply2);
        delete s2;
        std::printf("[ok] greedy output identical with a fresh cache (batch 512 vs 64)\n");
    }

    // --- regenerate: identical prompt must still produce logits -----------------
    r = s->ingest(prompt);
    CHECK(r > 0);
    CHECK(s->last_reused() == r - 1);
    CHECK(generate(*s, 16) == reply2);
    std::printf("[ok] regenerate with fully cached prompt\n");

    // --- edit history: diverging prefix --------------------------------------------
    Messages edited = {{"system", "Farklı bir sistem mesajı."}, {"user", "Selam"}};
    CHECK(model->format_chat(edited, true, prompt));
    r = s->ingest(prompt);
    CHECK(r > 0);
    CHECK(s->n_past() == r);
    std::printf("[ok] diverging prompt: reused %d of %d\n", s->last_reused(), r);

    // --- sampling with temperature ------------------------------------------------
    llm::SamplingParams sp;
    sp.seed = 42;
    s->set_sampling(sp);
    CHECK(s->ingest(prompt) > 0);
    const std::string sampled = generate(*s, 16);
    std::printf("[ok] sampled %zu bytes\n", sampled.size());

    // --- context full ---------------------------------------------------------------
    {
        llm::Session * small = llm::Session::create(model, 64, 2, 32);
        small->set_sampling(greedy);
        std::printf("     small context: requested 64, got %d\n", small->n_ctx());
        std::string long_text;
        for (int i = 0; i < small->n_ctx(); ++i) long_text += "kelime ";
        Messages m = {{"user", long_text}};
        CHECK(model->format_chat(m, true, prompt));
        CHECK(small->ingest(prompt) == llm::PROMPT_TOO_LONG);
        m = {{"user", "kısa"}};
        CHECK(model->format_chat(m, true, prompt));
        CHECK(small->ingest(prompt) > 0);
        int st = 0;
        generate(*small, 1000, &st);
        CHECK(st == llm::CONTEXT_FULL || st == llm::END_OF_TURN);
        std::printf("[ok] small context stops with status %d at n_past=%d\n", st, small->n_past());
        delete small;
    }

    // --- abort during prompt processing ----------------------------------------------
    {
        llm::Session * big = llm::Session::create(model, 2048, 1, 16);
        big->set_sampling(greedy);
        std::string long_text;
        for (int i = 0; i < 300; ++i) long_text += "bir iki üç dört ";
        Messages m = {{"user", long_text}};
        CHECK(model->format_chat(m, true, prompt));
        std::thread t([big] {
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
            big->abort();
        });
        const int ar = big->ingest(prompt);
        t.join();
        std::printf("[ok] abort: ingest returned %d, n_past=%d\n", ar, big->n_past());
        CHECK(ar == llm::ABORTED || ar > 0);
        // the session must remain usable afterwards
        m = {{"user", "devam"}};
        CHECK(model->format_chat(m, true, prompt));
        CHECK(big->ingest(prompt) > 0);
        CHECK(big->n_past() == model->count_tokens(prompt));
        delete big;
    }

    // --- loading an embedded GGUF from a file descriptor + offset ----------------------
    {
        const std::string packed = "/tmp/engine_test_packed.bin";
        FILE * in  = std::fopen(path.c_str(), "rb");
        FILE * out = std::fopen(packed.c_str(), "wb");
        CHECK(in && out);
        const size_t prefix = 4096 + 4; // deliberately not 32-byte aligned -> no mmap
        std::vector<char> pad(prefix, 'x');
        std::fwrite(pad.data(), 1, pad.size(), out);
        std::vector<char> buf(1 << 20);
        size_t n;
        while ((n = std::fread(buf.data(), 1, buf.size(), in)) > 0) std::fwrite(buf.data(), 1, n, out);
        std::fclose(in);
        std::fclose(out);

        // Rounds: unaligned offset (read path), page-aligned offset (mmap path) and an
        // offset that is 32-byte but not page aligned (mmap path, as inside an APK).
        for (int64_t aligned_offset : {(int64_t) 0, (int64_t) 4096, (int64_t) (4096 + 928)}) {
            const std::string packed2 = "/tmp/engine_test_packed2.bin";
            const int64_t offset = aligned_offset == 0 ? (int64_t) prefix : aligned_offset;
            const std::string & file = aligned_offset == 0 ? packed : packed2;
            if (aligned_offset != 0) {
                std::string cmd = "{ head -c " + std::to_string(aligned_offset) + " /dev/zero; cat '" + path + "'; } > " + packed2;
                CHECK(std::system(cmd.c_str()) == 0);
            }
            const int fd = open(file.c_str(), O_RDONLY);
            CHECK(fd >= 0);
            llm::Model * em = llm::Model::load_from_fd(fd, offset, true, {});
            close(fd); // the model must keep its own descriptor
            CHECK(em != nullptr);
            llm::Session * es = llm::Session::create(em, 1024, 4, 64);
            es->set_sampling(greedy);
            Messages m2 = msgs;
            CHECK(em->format_chat(m2, true, prompt));
            CHECK(es->ingest(prompt) > 0);
            CHECK(generate(*es, 16) == reply2);
            delete es;
            delete em;
            std::printf("[ok] embedded load at offset %lld\n", (long long) offset);
        }
        unlink(packed.c_str());
        unlink("/tmp/engine_test_packed2.bin");
    }

    delete s;
    delete model;
    std::printf("ALL OK\n");
    return 0;
}
