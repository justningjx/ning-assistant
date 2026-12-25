package com.justningjx.ningassistant;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * JSON 字符串提取的唯一入口。
 *
 * 根源（v0.4.9 修复）：硅基流动 SiliconFlow（推理模型）等模型的流式 SSE 里有大量块的
 * delta.content / reasoning_content 是 JSON null（思考块、工具块、心跳块）。
 * JSONObject.optString() 遇到 JSONObject.NULL 时返回字面字符串 "null"，
 * 旧代码把几百个 "null" 拼进回复气泡，形成 null 刷屏。
 * 这里统一：缺失 / JSON null / 字面 "null" 一律返回空串（或兜底值），永不拼接 "null"。
 */
public class JsonText {
    public static String str(JSONObject o, String key){ return str(o, key, ""); }

    public static String str(JSONObject o, String key, String fallback){
        if(o==null || key==null) return fallback==null?"":fallback;
        Object v = o.opt(key);
        return value(v, fallback);
    }

    public static String str(JSONArray a, int i){ return str(a, i, ""); }

    public static String str(JSONArray a, int i, String fallback){
        if(a==null || i<0 || i>=a.length()) return fallback==null?"":fallback;
        return value(a.opt(i), fallback);
    }

    static String value(Object v, String fallback){
        if(v==null || v==JSONObject.NULL) return fallback==null?"":fallback;
        String s = String.valueOf(v);
        if(s.equals("null")) return fallback==null?"":fallback;
        return s;
    }

    /**
     * 清理已被 "null" 污染的文本（旧会话历史、流式半截、最终组装）：
     * - 连续重复的 null（nullnullnull…）整段去掉；
     * - 独占一行的 null / null 串去掉；
     * - 开头、结尾孤立的 null 词去掉（如 "…呢？null"、"null我是小白"）；
     * - 正文里单个合法的英文词 null（如讨论编程）保留。
     */
    public static String clean(String text){
        if(text==null) return "";
        String s = text;
        // 连续 2 个以上的 null（可带空白/换行间隔）整段删除
        s = s.replaceAll("(?i)(?:null[ \\t\\r\\n]*){2,}", "");
        // 独占一行的单个 null
        s = s.replaceAll("(?im)^[ \\t]*null[ \\t]*$", "");
        // 开头孤立 null（后跟中文/标点/空白）
        s = s.replaceAll("(?i)^[ \\t\\r\\n]*null(?=[\\s，。！？、：；「『（\\u4e00-\\u9fff])", "");
        // 结尾孤立 null（前为中文/标点/空白）
        s = s.replaceAll("(?i)(?<=[\\s，。！？、：；」』）\\u4e00-\\u9fff])null[ \\t\\r\\n]*$", "");
        // 全文只剩 null
        if(s.trim().equalsIgnoreCase("null")||s.trim().equalsIgnoreCase("undefined")) return "";
        return s.replaceAll("\\n{3,}", "\n\n");
    }
}
