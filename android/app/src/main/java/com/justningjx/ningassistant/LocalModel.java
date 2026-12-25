package com.justningjx.ningassistant;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 本地小模型 v0.7.2：让小白更聪明、本地更快（含实时通话），本地解决不了自动联网。
 * 选型：Qwen2.5-0.5B-Instruct Q4_K_M GGUF 约491MB（推荐，手机CPU可跑、中文可用）；
 *       Qwen2.5-1.5B-Instruct Q4_K_M 约1.12GB（更聪明，更占空间/发热）。
 * 模型不塞安装包（包体敏感）：设置→本机小脑可选下载，断点续传、可删除；
 * 推理引擎 llama.cpp 随包几MB。路由：本机小脑规则 → 本地小模型（简单开放问题）
 * → 云端大模型（复杂/需联网/需工具/本地失败自动兜底）。
 */
public class LocalModel {
    public static final String NAME_05 = "Qwen2.5-0.5B（推荐·约491MB）";
    public static final String NAME_15 = "Qwen2.5-1.5B（更聪明·约1.12GB）";
    private static final String FILE_05 = "qwen2.5-0.5b-instruct-q4_k_m.gguf";
    private static final String FILE_15 = "qwen2.5-1.5b-instruct-q4_k_m.gguf";
    private static final long SIZE_05 = 491400032L, SIZE_15 = 1117320736L;
    // 国内镜像优先，官方兜底
    private static String[] urls(String file) {
        return new String[]{
            "https://hf-mirror.com/Qwen/" + (file.contains("1.5b") ? "Qwen2.5-1.5B-Instruct-GGUF" : "Qwen2.5-0.5B-Instruct-GGUF") + "/resolve/main/" + file,
            "https://huggingface.co/Qwen/" + (file.contains("1.5b") ? "Qwen2.5-1.5B-Instruct-GGUF" : "Qwen2.5-0.5B-Instruct-GGUF") + "/resolve/main/" + file};
    }

    private static LocalModelNative engine;
    private static String loadedPath;
    public static volatile boolean downloading = false;
    public static volatile boolean cancelDownload = false;

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "models");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    /** 已下载完整的模型文件（优先1.5B更聪明），没有返回 null。 */
    public static File readyFile(Context c) {
        File f15 = new File(dir(c), FILE_15);
        if (f15.length() == SIZE_15) return f15;
        File f05 = new File(dir(c), FILE_05);
        if (f05.length() == SIZE_05) return f05;
        return null;
    }
    public static boolean ready(Context c) {
        return LocalModelNative.available() && readyFile(c) != null;
    }
    public static String status(Context c) {
        if (!LocalModelNative.available()) return "本地引擎不可用（此设备架构暂不支持），将自动用云端。";
        File f = readyFile(c);
        if (f != null) return "本地模型已就绪：" + (f.getName().contains("1.5b") ? NAME_15 : NAME_05) + "，简单问题本地答、不用联网。";
        File p05 = new File(dir(c), FILE_05 + ".part"), p15 = new File(dir(c), FILE_15 + ".part");
        long part = Math.max(p05.length(), p15.length());
        if (part > 0) return "已下载 " + (part / 1048576) + "MB，可断点续传。";
        return "还没下载本地模型。下载后简单问题在手机本地答，更快、没网也能聊；复杂问题自动联网请云端大模型。";
    }
    public interface Progress { void on(long done, long total, String msg); }

    /** 下载（断点续传）。big=true 下1.5B。阻塞调用，放后台线程。 */
    public static boolean download(Context c, boolean big, Progress cb) {
        String file = big ? FILE_15 : FILE_05;
        long total = big ? SIZE_15 : SIZE_05;
        File part = new File(dir(c), file + ".part");
        File dest = new File(dir(c), file);
        if (dest.length() == total) { cb.on(total, total, "已下载好"); return true; }
        downloading = true; cancelDownload = false;
        try {
            for (String u : urls(file)) {
                try {
                    long have = part.exists() ? part.length() : 0;
                    if (have > total) { part.delete(); have = 0; }
                    HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                    conn.setConnectTimeout(15000); conn.setReadTimeout(30000);
                    conn.setInstanceFollowRedirects(true);
                    if (have > 0) conn.setRequestProperty("Range", "bytes=" + have + "-");
                    int code = conn.getResponseCode();
                    if (code != 200 && code != 206) continue;
                    if (code == 200) have = 0; // 服务器不支持续传，从头来
                    try (InputStream in = conn.getInputStream();
                         FileOutputStream out = new FileOutputStream(part, have > 0)) {
                        byte[] buf = new byte[65536]; int n; long done = have; long lastCb = 0;
                        while ((n = in.read(buf)) > 0) {
                            if (cancelDownload) { cb.on(done, total, "已暂停，可续传"); return false; }
                            out.write(buf, 0, n); done += n;
                            if (done - lastCb > 1048576) { lastCb = done; cb.on(done, total, "下载中"); }
                        }
                    }
                    if (part.length() == total) {
                        if (dest.exists()) dest.delete();
                        boolean ok = part.renameTo(dest);
                        cb.on(total, total, ok ? "下载完成" : "保存失败");
                        return ok;
                    }
                } catch (Exception e) { /* 换下一个源 */ }
            }
            cb.on(part.exists() ? part.length() : 0, total, "下载失败，检查网络后可续传");
            return false;
        } finally { downloading = false; }
    }

    /** 预配置好、打开即用：首次打开自动后台下载0.5B并启用，用户不用任何配置。
     *  WiFi/不限流量网络立即下；移动流量先等WiFi（不花大哥流量钱），连上WiFi下次打开自动续传。
     *  下载期间聊天照常走云端，下好后自动切换本地优先。 */
    public static void autoEnsure(Context c) {
        if (readyFile(c) != null || downloading) return;
        new Thread(() -> {
            try {
                ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
                boolean unmetered = nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
                if (!unmetered) return; // 移动流量不自动下，避免流量费；WiFi时自动续
                download(c, false, (done, total, msg) -> {});
            } catch (Throwable ignored) {}
        }, "xiaobai-localmodel-auto").start();
    }

    /** v0.7.4 本地模型常驻：打开/预热时后台把引擎+模型加载进内存常驻，首答不用等加载。 */
    public static void preloadResident(Context c) {
        if (!ready(c)) return;
        new Thread(() -> { try { ensureLoaded(c); } catch (Throwable ignored) {} }, "xiaobai-local-resident").start();
    }
    static boolean ensureLoaded(Context c) {
        File f = readyFile(c);
        if (f == null || !LocalModelNative.available()) return false;
        synchronized (LocalModel.class) {
            if (engine == null) engine = new LocalModelNative();
            if (!f.getAbsolutePath().equals(loadedPath)) {
                if (!engine.load(f.getAbsolutePath())) return false;
                loadedPath = f.getAbsolutePath();
            }
            return true;
        }
    }
    public static void deleteAll(Context c) {
        cancelDownload = true;
        synchronized (LocalModel.class) {
            if (engine != null) { try { engine.free(); } catch (Throwable ignored) {} engine = null; loadedPath = null; }
        }
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    /** 这类问题适合本地小模型：简单开放问答；需联网/工具/复杂长任务走云端。 */
    public static boolean suitable(String text) {
        if (text == null) return false;
        String s = text.trim();
        if (s.length() < 2 || s.length() > 160) return false;
        String[] cloud = {"天气","新闻","最新","今天的","股价","价格","多少钱","搜索","查一下","查查","打开","淘宝","京东","美团","微信","抖音","小红书","下单","买","订","导航","路线","写代码","编程","论文","长文","翻译这段","分析一下","做个","生成图片","画一","视频","提醒我","闹钟","http"};
        for (String k : cloud) if (s.contains(k)) return false;
        return true;
    }

    /** 本地生成。失败/为空返回 null，调用方自动联网兜底。阻塞，放后台线程。 */
    public static String answer(Context c, java.util.List<String[]> history, String userText, boolean voice) {
        File f = readyFile(c);
        if (f == null || !LocalModelNative.available()) return null;
        try {
            if (!ensureLoaded(c)) return null; // 常驻已加载则零等待
            StringBuilder p = new StringBuilder();
            p.append("<|im_start|>system\n你是小白，白色毛茸茸的AI助手。说话像朋友，简短自然、说人话，")
             .append(voice ? "语音对话中，回答两三句以内，第一句直接回答。" : "一般三五句以内。")
             .append("不知道就直说不知道，不要编造。<|im_end|>\n");
            int from = Math.max(0, history.size() - 5);
            for (int i = from; i < history.size(); i++) {
                String[] m = history.get(i);
                if (m[1] == null || m[1].length() > 300) continue;
                p.append("<|im_start|>").append("user".equals(m[0]) ? "user" : "assistant")
                 .append("\n").append(m[1]).append("<|im_end|>\n");
            }
            p.append("<|im_start|>assistant\n");
            String out;
            synchronized (LocalModel.class) { out = engine.generate(p.toString(), voice ? 160 : 320); }
            if (out == null) return null;
            out = out.replace("<|im_end|>", "").replace("<|endoftext|>", "").trim();
            // 小模型偶尔复读/胡言：太短或含协议标记就放弃，联网兜底
            if (out.length() < 2 || out.contains("[[TOOL")) return null;
            return out;
        } catch (Throwable t) { return null; }
    }
    public static void cancelGenerate() {
        synchronized (LocalModel.class) { if (engine != null) try { engine.cancel(); } catch (Throwable ignored) {} }
    }
}
