// 小白本地推理引擎 JNI 桥：llama.cpp 跑 Qwen2.5 GGUF，零花费开源。
#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <mutex>
#include "llama.h"

static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static std::atomic<bool> g_cancel{false};
static std::mutex g_mu;

extern "C" JNIEXPORT jboolean JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_load(JNIEnv * env, jobject, jstring jpath) {
    std::lock_guard<std::mutex> lk(g_mu);
    const char * path = env->GetStringUTFChars(jpath, nullptr);
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    llama_model * m = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!m) return JNI_FALSE;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 2048; cp.n_batch = 512; cp.n_threads = 4; cp.n_threads_batch = 4;
    llama_context * ctx = llama_init_from_model(m, cp);
    if (!ctx) { llama_model_free(m); return JNI_FALSE; }
    if (g_ctx) llama_free(g_ctx);
    if (g_model) llama_model_free(g_model);
    g_model = m; g_ctx = ctx;
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_generate(JNIEnv * env, jobject, jstring jprompt, jint maxTokens) {
    std::lock_guard<std::mutex> lk(g_mu);
    if (!g_model || !g_ctx) return nullptr;
    g_cancel = false;
    const char * prompt = env->GetStringUTFChars(jprompt, nullptr);
    std::string text(prompt);
    env->ReleaseStringUTFChars(jprompt, prompt);
    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    int n = llama_tokenize(vocab, text.c_str(), (int32_t)text.size(), nullptr, 0, false, true);
    if (n <= 0) return nullptr;
    std::vector<llama_token> toks(n);
    if (llama_tokenize(vocab, text.c_str(), (int32_t)text.size(), toks.data(), n, false, true) < 0) return nullptr;
    llama_memory_clear(llama_get_memory(g_ctx), true);
    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, 1.1f, 0.0f, 0.0f));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(42));
    std::string out;
    llama_batch batch = llama_batch_get_one(toks.data(), (int32_t)toks.size());
    for (int i = 0; i < maxTokens; i++) {
        if (g_cancel) break;
        if (llama_decode(g_ctx, batch) != 0) break;
        llama_token id = llama_sampler_sample(smpl, g_ctx, -1);
        llama_sampler_accept(smpl, id);
        if (llama_vocab_is_eog(vocab, id)) break;
        char buf[256];
        int len = llama_token_to_piece(vocab, id, buf, sizeof(buf), 0, true);
        if (len > 0) out.append(buf, len);
        batch = llama_batch_get_one(&id, 1);
    }
    llama_sampler_free(smpl);
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_cancel(JNIEnv *, jobject) { g_cancel = true; }

extern "C" JNIEXPORT void JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_free(JNIEnv *, jobject) {
    g_cancel = true;
    std::lock_guard<std::mutex> lk(g_mu);
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}
