package com.justningjx.ningassistant;

/** v0.7.27 本机推理引擎 JNI 入口（llama.cpp，MIT，纯 CPU 离线）。
 *  加载失败（卓易通/架构不支持）抛 UnsatisfiedLinkError，调用方捕获降级不闪退。 */
public class LocalModelNative {
    private static volatile boolean libOk = false;
    private static volatile String libError = null;
    public static synchronized boolean ensureLib() {
        if (libOk) return true;
        if (libError != null) return false;
        try {
            System.loadLibrary("xiaobai_llama");
            libOk = true;
            return true;
        } catch (Throwable t) {
            libError = "本机推理引擎在这台设备上加载不了（" + t.getClass().getSimpleName()
                + "）。卓易通或 32 位系统可能不支持；不影响云端/Ollama 模型和本机直达能力。";
            return false;
        }
    }
    public static String libError() { return libError; }
    public static native String nativeLoad(String path, int nCtx, int nThreads);
    public static native boolean nativeLoaded();
    public static native String nativeGenerate(String prompt, int maxTokens, float temp);
    public static native void nativeCancel();
    public static native void nativeFree();
}
