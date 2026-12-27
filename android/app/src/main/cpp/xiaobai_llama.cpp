// 小白本机推理引擎：llama.cpp (MIT) JNI 封装。零花费、纯 CPU、离线运行。
// Java 侧 LocalModelNative 调用；卓易通等环境加载失败由 Java 捕获降级，不闪退。
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <mutex>
#include <string>
#include <vector>
#include "llama.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "xiaobai-llama", __VA_ARGS__)

static llama_model*   g_model = nullptr;
static llama_context* g_ctx   = nullptr;
static std::string    g_path;
static std::mutex     g_mu;
static std::atomic<bool> g_cancel{false};

static void free_all() {
    if (g_ctx)   { llama_free(g_ctx);        g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_path.clear();
}

extern "C" {

// 返回 null=成功，否则错误说明
JNIEXPORT jstring JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_nativeLoad(
        JNIEnv* env, jclass, jstring jpath, jint nCtx, jint nThreads) {
    const char* p = env->GetStringUTFChars(jpath, nullptr);
    std::string path = p ? p : "";
    if (p) env->ReleaseStringUTFChars(jpath, p);
    std::lock_guard<std::mutex> lk(g_mu);
    if (g_model && g_ctx && g_path == path) return nullptr;
    free_all();
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;              // 纯 CPU，卓易通兼容优先
    g_model = llama_model_load_from_file(path.c_str(), mp);
    if (!g_model) return env->NewStringUTF("模型文件加载失败（文件可能没下完整，删掉重新下载）");
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx > 0 ? (uint32_t)nCtx : 4096;
    cp.n_batch = 512;
    cp.n_threads = nThreads > 0 ? nThreads : 4;
    cp.n_threads_batch = cp.n_threads;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) { free_all(); return env->NewStringUTF("推理上下文创建失败（手机内存可能不够，试试轻量模型）"); }
    g_path = path;
    LOGI("loaded %s n_ctx=%u threads=%d", path.c_str(), cp.n_ctx, cp.n_threads);
    return nullptr;
}

JNIEXPORT jboolean JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_nativeLoaded(JNIEnv*, jclass) {
    return (g_model && g_ctx) ? JNI_TRUE : JNI_FALSE;
}

// prompt 为 Java 拼好的 ChatML 全文；返回生成文本，失败返回以 \x01 开头的错误说明
JNIEXPORT jstring JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_nativeGenerate(
        JNIEnv* env, jclass, jstring jprompt, jint maxTokens, jfloat temp) {
    const char* p = env->GetStringUTFChars(jprompt, nullptr);
    std::string prompt = p ? p : "";
    if (p) env->ReleaseStringUTFChars(jprompt, p);
    std::lock_guard<std::mutex> lk(g_mu);
    if (!g_model || !g_ctx) return env->NewStringUTF("\x01本机模型还没加载");
    g_cancel = false;
    const llama_vocab* vocab = llama_model_get_vocab(g_model);
    llama_memory_clear(llama_get_memory(g_ctx), true);

    int n = llama_tokenize(vocab, prompt.c_str(), (int32_t)prompt.size(),
                           nullptr, 0, false, true);
    if (n == INT32_MIN || n == 0) return env->NewStringUTF("\x01提示词处理失败");
    std::vector<llama_token> toks((size_t)std::abs(n));
    n = llama_tokenize(vocab, prompt.c_str(), (int32_t)prompt.size(),
                       toks.data(), (int32_t)toks.size(), false, true);
    if (n <= 0) return env->NewStringUTF("\x01提示词处理失败");
    toks.resize((size_t)n);
    uint32_t nCtx = llama_n_ctx(g_ctx);
    if ((uint32_t)n + 64 >= nCtx) {  // 超长截头保尾（保留系统提示开头太复杂，直接保尾）
        size_t keep = nCtx > 512 ? nCtx - 512 : nCtx / 2;
        toks.erase(toks.begin(), toks.end() - (ptrdiff_t)keep);
    }

    auto sparams = llama_sampler_chain_default_params();
    llama_sampler* smpl = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(20));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.8f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp > 0 ? temp : 0.7f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    std::string out;
    llama_batch batch = llama_batch_get_one(toks.data(), (int32_t)toks.size());
    int limit = maxTokens > 0 ? maxTokens : 512;
    for (int i = 0; i < limit; i++) {
        if (g_cancel) break;
        if (llama_decode(g_ctx, batch) != 0) {
            llama_sampler_free(smpl);
            if (out.empty()) return env->NewStringUTF("\x01本机推理失败（内存可能不够）");
            break;
        }
        llama_token tok = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        char buf[256];
        int len = llama_token_to_piece(vocab, tok, buf, sizeof(buf), 0, false);
        if (len > 0) out.append(buf, (size_t)len);
        batch = llama_batch_get_one(&tok, 1);
    }
    llama_sampler_free(smpl);
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_nativeCancel(JNIEnv*, jclass) {
    g_cancel = true;
}

JNIEXPORT void JNICALL
Java_com_justningjx_ningassistant_LocalModelNative_nativeFree(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lk(g_mu);
    free_all();
}

} // extern "C"
