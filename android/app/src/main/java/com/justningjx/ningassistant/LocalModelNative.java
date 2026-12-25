package com.justningjx.ningassistant;

/** llama.cpp 本地推理引擎 JNI 桥（libxiaobai_llama.so，arm64）。
 *  引擎随包只有几 MB；模型文件用户可选下载，不塞安装包。 */
public class LocalModelNative {
    private static boolean libOk = false;
    static {
        try { System.loadLibrary("xiaobai_llama"); libOk = true; }
        catch (Throwable t) { libOk = false; }
    }
    public static boolean available() { return libOk; }
    public native boolean load(String path);
    public native String generate(String prompt, int maxTokens);
    public native void cancel();
    public native void free();
}
