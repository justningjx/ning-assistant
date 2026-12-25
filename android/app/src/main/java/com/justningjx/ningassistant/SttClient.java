package com.justningjx.ningassistant;

import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 云端语音转文字：手机没有系统语音识别（如华为无谷歌服务）时，
 * 录音后用用户已配置的免费服务商 Key 转写。
 * 硅基流动 FunAudioLLM/SenseVoiceSmall（免费、国内直连）、
 * Groq whisper-large-v3-turbo、Gemini 音频理解。录音只发给所选服务商。
 */
public class SttClient {
    static final String[] ORDER = {"siliconflow","groq","gemini"};

    /** 选一个能转写的服务商：优先当前聊天服务商，其次按硅基流动→Groq→Gemini 找已填 Key 的。 */
    public static Providers.Provider pick(Store store){
        String cur = store.providerId();
        for(String id : ORDER)
            if(id.equals(cur) && !store.apiKey(id).isEmpty()) return Providers.byId(id);
        for(String id : ORDER)
            if(!store.apiKey(id).isEmpty()) return Providers.byId(id);
        return null;
    }
    public static boolean hasUsableKey(Store store){ return pick(store)!=null; }
    public static String noKeyHint(Store store){
        Providers.Provider cur = Providers.byId(store.providerId());
        if(cur.id.equals("openrouter") || cur.id.equals("ollama") || cur.id.equals("mock"))
            return "当前模型（"+cur.name+"）不能转语音。去「设置 → 模型配置」填一个硅基流动或 Groq 的免费 Key，"
                 + "语音就能用了；也可以先打字。";
        return "还没填能转语音的 Key。去「设置 → 模型配置」填硅基流动（免费、国内直连）或 Groq 的 Key 并保存，再点麦克风说话。";
    }
    public static String sttModel(String providerId){
        switch(providerId){
            case "siliconflow": return "FunAudioLLM/SenseVoiceSmall";
            case "groq": return "whisper-large-v3-turbo";
            default: return "";
        }
    }
    public static String endpoint(Providers.Provider prov){
        return prov.base + "/audio/transcriptions";
    }

    public static String transcribe(Store store, File audio) throws Exception {
        if(audio==null || !audio.exists() || audio.length()<1024)
            throw new Exception("录音太短了，没听清。再点麦克风，说完整一句话再点「说完了」。");
        byte[] bytes = new byte[(int)audio.length()];
        FileInputStream fis = new FileInputStream(audio);
        int off=0, n;
        while((n=fis.read(bytes,off,bytes.length-off))>0) off+=n;
        fis.close();
        return transcribeBytes(store, bytes, "voice.m4a", "audio/mp4");
    }

    /** 实时语音 VAD 片段直接转写（WAV 字节）。 */
    public static String transcribeBytes(Store store, byte[] audio, String filename, String mime) throws Exception {
        Providers.Provider prov = pick(store);
        if(prov==null) throw new Exception(noKeyHint(store));
        if(audio==null || audio.length<2048)
            throw new Exception("没听清，再说一次。");
        String key = store.apiKey(prov.id);
        store.recordUsage();
        String text = prov.id.equals("gemini")
            ? transcribeGemini(store, prov, key, audio, mime)
            : transcribeMultipart(prov, key, audio, filename, mime);
        text = text==null ? "" : text.trim();
        if(text.isEmpty())
            throw new Exception("没听清这段话。再试一次，离手机近一点、说慢一点。");
        return text;
    }

    static String transcribeMultipart(Providers.Provider prov, String key, byte[] audio, String filename, String mime) throws Exception {
        String boundary = "----xiaobai" + System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection)new URL(endpoint(prov)).openConnection();
        c.setRequestMethod("POST"); c.setConnectTimeout(4000); c.setReadTimeout(15000); // v0.7.5 转写更快超时
        c.setDoOutput(true);
        c.setRequestProperty("Authorization","Bearer "+key);
        c.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary);
        c.setRequestProperty("Connection","keep-alive");
        try{
            OutputStream os = c.getOutputStream();
            writeField(os,boundary,"model",sttModel(prov.id));
            if(prov.id.equals("groq")){
                writeField(os,boundary,"language","zh");
                writeField(os,boundary,"response_format","json");
            }
            String head = "--"+boundary+"\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\""+filename+"\"\r\n"
                + "Content-Type: "+mime+"\r\n\r\n";
            os.write(head.getBytes(StandardCharsets.UTF_8));
            os.write(audio);
            os.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
            os.flush(); os.close();
        }catch(java.io.IOException e){ throw new Exception(ChatClient.friendlyNetwork(prov,e)); }
        int code;
        try{ code = c.getResponseCode(); }
        catch(java.io.IOException e){ throw new Exception(ChatClient.friendlyNetwork(prov,e)); }
        if(code>=400){
            String resp = new String(ChatClient.readAll(c.getErrorStream()), StandardCharsets.UTF_8);
            throw new Exception(ChatClient.friendlyError(prov,code,resp));
        }
        String resp = new String(ChatClient.readAll(c.getInputStream()), StandardCharsets.UTF_8);
        return JsonText.str(new JSONObject(resp),"text");
    }
    static void writeField(OutputStream os,String boundary,String name,String value) throws Exception {
        String s = "--"+boundary+"\r\nContent-Disposition: form-data; name=\""+name+"\"\r\n\r\n"+value+"\r\n";
        os.write(s.getBytes(StandardCharsets.UTF_8));
    }

    static String transcribeGemini(Store store, Providers.Provider prov, String key, byte[] bytes, String mime) throws Exception {
        String model = store.providerId().equals("gemini") ? store.model() : "gemini-2.0-flash";
        JSONObject part1 = new JSONObject().put("text",
            "把这段录音逐字转写成中文文本，只输出转写结果，不要解释、不要加引号。");
        JSONObject part2 = new JSONObject().put("inline_data", new JSONObject()
            .put("mime_type",mime)
            .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)));
        JSONObject body = new JSONObject().put("contents", new JSONArray().put(
            new JSONObject().put("parts", new JSONArray().put(part1).put(part2))));
        URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
            + model + ":generateContent");
        HttpURLConnection c = (HttpURLConnection)url.openConnection();
        c.setRequestMethod("POST"); c.setConnectTimeout(8000); c.setReadTimeout(30000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("x-goog-api-key", key);
        try(OutputStream os=c.getOutputStream()){ os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        catch(java.io.IOException e){ throw new Exception(ChatClient.friendlyNetwork(prov,e)); }
        int code;
        try{ code = c.getResponseCode(); }
        catch(java.io.IOException e){ throw new Exception(ChatClient.friendlyNetwork(prov,e)); }
        if(code>=400){
            String resp = new String(ChatClient.readAll(c.getErrorStream()), StandardCharsets.UTF_8);
            throw new Exception(ChatClient.friendlyError(prov,code,resp));
        }
        String resp = new String(ChatClient.readAll(c.getInputStream()), StandardCharsets.UTF_8);
        JSONArray cands = new JSONObject(resp).optJSONArray("candidates");
        if(cands==null || cands.length()==0) return "";
        JSONArray parts = cands.getJSONObject(0).optJSONObject("content")==null ? null
            : cands.getJSONObject(0).getJSONObject("content").optJSONArray("parts");
        if(parts==null) return "";
        StringBuilder sb = new StringBuilder();
        for(int i=0;i<parts.length();i++) sb.append(JsonText.str(parts.getJSONObject(i),"text"));
        return sb.toString();
    }
}
