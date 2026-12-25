package com.justningjx.ningassistant;

import org.json.JSONObject;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 云端语音合成（小白开口说话）：
 * 华为等手机常没有可用的中文系统朗读引擎，旧版因此静默不出声。
 * 现在优先用硅基流动 CosyVoice2 云端合成（国内直连，用用户已填的免费 Key），
 * 失败再退回系统朗读。接口经官方文档核实：
 * POST https://api.siliconflow.cn/v1/audio/speech
 * {model:"FunAudioLLM/CosyVoice2-0.5B", input, voice:"FunAudioLLM/CosyVoice2-0.5B:claire",
 *  response_format:"mp3", speed} -> 返回 mp3 二进制。
 */
public class TtsClient {
    public static final String MODEL = "FunAudioLLM/CosyVoice2-0.5B";
    public static final String[] VOICES = {"claire","diana","anna","bella","alex","benjamin","charles","david"};
    public static final String DEFAULT_VOICE = "claire";

    public static boolean hasCloudKey(Store store){
        return store != null && !store.apiKey("siliconflow").isEmpty();
    }
    public static String voice(Store store){
        String v = store.prefs.getString("tts_voice", DEFAULT_VOICE);
        for(String x : VOICES) if(x.equals(v)) return v;
        return DEFAULT_VOICE;
    }
    /** 诊断一行：手机自带语音引擎优先，云端只在自带不可用时兜底。 */
    public static String diagnostic(Store store, boolean systemChineseOk, String engineName){
        if(systemChineseOk)
            return "小白的声音：手机自带语音引擎" + (engineName==null||engineName.isEmpty()?"":"（"+engineName+"）")
                 + "，中文语音可用。各品牌安卓与苹果都优先用系统声音。";
        if(hasCloudKey(store))
            return "小白的声音：这台手机没有可用的中文系统朗读，已自动改用云端语音（硅基流动 CosyVoice，音色 "
                 + voice(store) + "）兜底。也可以在系统设置里启用/安装中文语音包后改回系统声音。";
        return "小白暂时没声音：这台手机没有可用的中文系统朗读，也还没填硅基流动 Key。"
             + "先在系统设置里启用语音合成引擎并下载中文语音包；或者去「设置 → 模型配置」填硅基流动免费 Key 用云端声音兜底。";
    }

    /** 把回复切成适合逐句朗读的短句（过长再按逗号切），保证第一句尽快出声。 */
    public static List<String> splitSentences(String text){
        List<String> out = new ArrayList<>();
        String t = cleanForSpeech(text);
        if(t.isEmpty()) return out;
        StringBuilder cur = new StringBuilder();
        for(int i = 0; i < t.length(); i++){
            char ch = t.charAt(i);
            cur.append(ch);
            boolean end = "。！？!?；;\n".indexOf(ch) >= 0;
            boolean soft = "，,、：:".indexOf(ch) >= 0 && cur.length() >= 42;
            if(end || soft || cur.length() >= 90){
                String s = cur.toString().trim();
                if(!s.isEmpty()) out.add(s);
                cur.setLength(0);
            }
        }
        String s = cur.toString().trim();
        if(!s.isEmpty()) out.add(s);
        return out;
    }

    /** 朗读前清洗：去掉 Markdown/链接/表情符号等不该念出来的东西，只留人话。 */
    public static String cleanForSpeech(String text){
        if(text == null) return "";
        String t = JsonText.clean(text);
        t = t.replaceAll("https?://\\S+", "链接");
        t = t.replaceAll("[#>*`_~|\\\\\\[\\]{}]", "");
        t = t.replaceAll("[\\u2600-\\u27BF\\uFE0F]", "");
        t = t.replaceAll("[\\uD800-\\uDBFF][\\uDC00-\\uDFFF]", ""); // emoji 代理对
        t = t.replaceAll("\\s+", " ").trim();
        if("null".equals(t) || "undefined".equals(t)) return "";
        return t;
    }

    /** 合成一句话为 mp3 字节。失败抛带人话说明的异常。 */
    public static byte[] synthesize(Store store, String sentence) throws Exception {
        String key = store.apiKey("siliconflow");
        if(key.isEmpty()) throw new Exception("还没填硅基流动 Key，云端声音用不了。");
        float speed = store.prefs.getFloat("tts_rate", 1.0f);
        JSONObject body = new JSONObject()
            .put("model", MODEL)
            .put("input", sentence)
            .put("voice", MODEL + ":" + voice(store))
            .put("response_format", "mp3")
            .put("speed", Math.max(0.5, Math.min(2.0, speed)));
        HttpURLConnection c = (HttpURLConnection) new URL(
            "https://api.siliconflow.cn/v1/audio/speech").openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000); c.setReadTimeout(60000);
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + key);
        c.setRequestProperty("Content-Type", "application/json");
        try{
            OutputStream os = c.getOutputStream();
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            os.flush(); os.close();
        }catch(java.io.IOException e){
            throw new Exception("云端声音连不上，检查一下网络再试。");
        }
        int code;
        try{ code = c.getResponseCode(); }
        catch(java.io.IOException e){ throw new Exception("云端声音连不上，检查一下网络再试。"); }
        if(code >= 400){
            String resp = new String(ChatClient.readAll(c.getErrorStream()), StandardCharsets.UTF_8);
            if(code == 401 || code == 403)
                throw new Exception("硅基流动 Key 好像不对，去模型配置里重新粘贴保存再试。");
            if(code == 429)
                throw new Exception("云端声音太忙了（限流），稍等几秒再试。");
            throw new Exception("云端声音合成失败（" + code + "），稍后再试。");
        }
        byte[] audio = ChatClient.readAll(c.getInputStream());
        if(audio == null || audio.length < 512)
            throw new Exception("云端声音没返回音频，稍后再试。");
        store.recordUsage();
        return audio;
    }
}
