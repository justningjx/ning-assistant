package com.justningjx.ningassistant;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.7.22 硅基流动全功能客户端（官方文档 docs.siliconflow.cn，国内基址）。
 * 用户在设置里填自己的 Key（新版 pk- / 旧版 sk- 都走 Bearer 鉴权）即可用；
 * Key 只存手机本地，绝不写进代码/APK/仓库/日志。默认免费模型；
 * 付费模型在花费上限为 0（默认）时直接拦截，不调用、不产生费用。
 * 能力：对话/视觉理解/生图/视频(异步)/TTS/ASR/embedding/rerank/OCR(视觉模型)/模型列表。
 */
public class SiliconFlow {
    public static final String BASE = "https://api.siliconflow.cn/v1";

    // 默认模型（免费优先；模型广场上下线以官方为准，可在工具参数里传 model 覆盖）
    public static final String M_CHAT = "Qwen/Qwen2.5-7B-Instruct";
    public static final String M_VISION = "Qwen/Qwen2-VL-7B-Instruct";
    public static final String M_IMAGE = "Kwai-Kolors/Kolors";
    public static final String M_VIDEO = "Wan-AI/Wan2.1-T2V-14B"; // 付费：上限0时拦截
    public static final String M_TTS = "FunAudioLLM/CosyVoice2-0.5B";
    public static final String M_ASR = "FunAudioLLM/SenseVoiceSmall";
    public static final String M_EMBED = "BAAI/bge-m3";
    public static final String M_RERANK = "BAAI/bge-reranker-v2-m3";

    /** 免费/已确认低成本白名单：不在名单里的模型视为付费，花费上限 0 时拦截。 */
    static final String[] FREE_MODELS = {
        "Qwen/Qwen2.5-7B-Instruct","Qwen/Qwen3-8B","THUDM/glm-4-9b-chat","THUDM/GLM-4-9B-0414",
        "THUDM/GLM-Z1-9B-0414","deepseek-ai/DeepSeek-R1-Distill-Qwen-7B",
        "deepseek-ai/DeepSeek-R1-0528-Qwen3-8B","Qwen/Qwen2.5-Coder-7B-Instruct",
        "internlm/internlm2_5-7b-chat","Qwen/Qwen2-VL-7B-Instruct",
        "Kwai-Kolors/Kolors","black-forest-labs/FLUX.1-schnell",
        "FunAudioLLM/SenseVoiceSmall","FunAudioLLM/CosyVoice2-0.5B",
        "BAAI/bge-m3","BAAI/bge-large-zh-v1.5","BAAI/bge-reranker-v2-m3",
        "netease-youdao/bce-embedding-base_v1","netease-youdao/bce-reranker-base_v1"
    };
    public static boolean isFreeModel(String model){
        if(model==null) return false;
        for(String m:FREE_MODELS) if(m.equals(model.trim())) return true;
        return false;
    }
    /** 零花费守卫：付费模型 + 花费上限 0 -> 抛错拦截，绝不发出请求。 */
    static void guardPaid(Store store,String model) throws Exception {
        if(!isFreeModel(model) && store.spendCapYuan()<=0)
            throw new Exception("模型 "+model+" 不在免费名单里，当前花费上限是 0 元，已拦截没有调用（零花费）。"
                +"想用付费模型，先在「小白管家 → 审批与安全」把花费上限改成大于 0，并确认硅基流动账户余额。");
    }
    public static String key(Store store) throws Exception {
        String k=store.apiKey("siliconflow");
        if(k.isEmpty()) throw new Exception("还没填硅基流动 Key。去「设置 → 模型配置」选硅基流动，"
            +"在 cloud.siliconflow.cn 免费申请 Key（新版 pk- 开头、旧版 sk- 开头都能用）粘贴保存。");
        return k;
    }
    public static boolean hasKey(Store store){ return !store.apiKey("siliconflow").isEmpty(); }

    static String postJson(String path,String json,String key,int readMs) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+path).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(readMs);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Authorization","Bearer "+key);
        OutputStream os=c.getOutputStream();
        os.write(json.getBytes(StandardCharsets.UTF_8)); os.close();
        int code=c.getResponseCode();
        InputStream in=code>=400?c.getErrorStream():c.getInputStream();
        String body=readAll(in);
        if(code>=400) throw new Exception("硅基流动 HTTP "+code+"："+body.substring(0,Math.min(220,body.length())));
        return body;
    }
    static String getJson(String path,String key) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+path).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(60000);
        c.setRequestProperty("Authorization","Bearer "+key);
        int code=c.getResponseCode();
        String body=readAll(code>=400?c.getErrorStream():c.getInputStream());
        if(code>=400) throw new Exception("硅基流动 HTTP "+code+"："+body.substring(0,Math.min(220,body.length())));
        return body;
    }
    static String readAll(InputStream in) throws Exception {
        if(in==null) return "";
        BufferedReader br=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
        StringBuilder sb=new StringBuilder(); String line;
        while((line=br.readLine())!=null) sb.append(line);
        br.close(); return sb.toString();
    }

    /** 对话（可带图片做视觉理解：imageUrl 支持 http 链接或 data:base64）。 */
    public static String chat(Store store,String model,String prompt,String imageUrl) throws Exception {
        String m=model==null||model.isEmpty()?(imageUrl==null||imageUrl.isEmpty()?M_CHAT:M_VISION):model;
        guardPaid(store,m);
        JSONObject user=new JSONObject().put("role","user");
        if(imageUrl!=null && !imageUrl.isEmpty()){
            JSONArray content=new JSONArray();
            content.put(new JSONObject().put("type","image_url")
                .put("image_url",new JSONObject().put("url",imageUrl)));
            content.put(new JSONObject().put("type","text").put("text",prompt));
            user.put("content",content);
        } else user.put("content",prompt);
        JSONObject body=new JSONObject().put("model",m)
            .put("messages",new JSONArray().put(user)).put("max_tokens",900);
        JSONObject r=new JSONObject(postJson("/chat/completions",body.toString(),key(store),120000));
        JSONArray choices=r.optJSONArray("choices");
        if(choices!=null && choices.length()>0){
            JSONObject msg=choices.getJSONObject(0).optJSONObject("message");
            if(msg!=null) return JsonText.str(msg,"content");
        }
        return "硅基流动没返回内容，稍后再试。";
    }
    /** OCR：视觉模型逐字提取图片文字（图片链接或 data:base64）。 */
    public static String ocr(Store store,String imageUrl) throws Exception {
        if(imageUrl==null||imageUrl.isEmpty())
            return "OCR 需要一张图片：把图片链接发给我，或在聊天里点 + 发图片并说「提取图中文字」。";
        return chat(store,M_VISION,"请逐字提取这张图片里的全部文字，保持原有换行和顺序，只输出文字本身，不要解释。",imageUrl);
    }
    /** 生图：返回 Markdown 图片（URL 有效期约 1 小时，聊天里立即显示）。 */
    public static String image(Store store,String model,String prompt) throws Exception {
        String m=model==null||model.isEmpty()?M_IMAGE:model;
        guardPaid(store,m);
        JSONObject body=new JSONObject().put("model",m).put("prompt",prompt)
            .put("image_size","1024x1024");
        JSONObject r=new JSONObject(postJson("/images/generations",body.toString(),key(store),180000));
        JSONArray imgs=r.optJSONArray("images");
        if(imgs!=null && imgs.length()>0){
            String url=JsonText.str(imgs.getJSONObject(0),"url");
            if(!url.isEmpty()) return "![硅基流动生成的图片]("+url+")\n生成好了（"+m+"）：「"+prompt+"」。图片链接约 1 小时有效，长按保存。";
        }
        JSONArray data=r.optJSONArray("data");
        if(data!=null && data.length()>0){
            String url=JsonText.str(data.getJSONObject(0),"url");
            if(!url.isEmpty()) return "![硅基流动生成的图片]("+url+")\n生成好了（"+m+"）：「"+prompt+"」。";
        }
        return "硅基流动生图没返回图片，换个描述再试。";
    }
    /** 视频：异步提交+轮询。硅基视频模型为付费，上限 0 时 guardPaid 直接拦截。 */
    public static String video(Context ctx,Store store,String model,String prompt) throws Exception {
        String m=model==null||model.isEmpty()?M_VIDEO:model;
        guardPaid(store,m); // 默认上限0：到这里就拦下，不产生任何费用
        JSONObject body=new JSONObject().put("model",m).put("prompt",prompt);
        JSONObject r=new JSONObject(postJson("/video/submit",body.toString(),key(store),60000));
        String requestId=JsonText.str(r,"requestId");
        if(requestId.isEmpty()) requestId=JsonText.str(r,"id");
        if(requestId.isEmpty()) return "硅基流动视频提交没拿到任务号："+r.toString().substring(0,Math.min(200,r.toString().length()));
        for(int i=0;i<60;i++){
            Thread.sleep(5000);
            JSONObject st=new JSONObject(postJson("/video/status",
                new JSONObject().put("requestId",requestId).toString(),key(store),60000));
            String status=JsonText.str(st,"status");
            if("Succeed".equalsIgnoreCase(status)||"SUCCESS".equalsIgnoreCase(status)){
                JSONObject results=st.optJSONObject("results");
                JSONArray videos=results==null?st.optJSONArray("videos"):results.optJSONArray("videos");
                if(videos!=null && videos.length()>0){
                    String url=JsonText.str(videos.getJSONObject(0),"url");
                    File dir=new File(ctx.getFilesDir(),"videos"); dir.mkdirs();
                    File out=new File(dir,"siliconflow_"+System.currentTimeMillis()+".mp4");
                    if(url.startsWith("http") && Tools.downloadTo(url,out) && out.length()>10000)
                        return "[[VIDEO:"+out.getAbsolutePath()+"]]\n硅基流动视频生成好了（"+m+"）：「"+prompt+"」。点视频可以暂停/继续。";
                    return "视频生成好了，链接约 1 小时有效："+url;
                }
                return "视频任务成功但没拿到链接，稍后在硅基流动控制台查看。";
            }
            if("Failed".equalsIgnoreCase(status)||"FAIL".equalsIgnoreCase(status))
                return "硅基流动视频生成失败（任务 "+requestId+"），换个描述再试；失败一般不扣费，以控制台账单为准。";
        }
        return "硅基流动视频还在生成中（任务 "+requestId+"），等几分钟再让我查状态。";
    }
    /** TTS：返回音频文件路径标记，聊天里可播放（与系统语音并存）。 */
    public static String tts(Context ctx,Store store,String model,String text,String voice) throws Exception {
        String m=model==null||model.isEmpty()?M_TTS:model;
        guardPaid(store,m);
        JSONObject body=new JSONObject().put("model",m).put("input",text)
            .put("voice",voice==null||voice.isEmpty()?m+":claire":voice)
            .put("response_format","mp3").put("speed",1.0);
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+"/audio/speech").openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(120000);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Authorization","Bearer "+key(store));
        OutputStream os=c.getOutputStream();
        os.write(body.toString().getBytes(StandardCharsets.UTF_8)); os.close();
        int code=c.getResponseCode();
        if(code>=400){ String err=readAll(c.getErrorStream());
            throw new Exception("硅基流动 TTS HTTP "+code+"："+err.substring(0,Math.min(200,err.length()))); }
        File dir=new File(ctx.getFilesDir(),"audio"); dir.mkdirs();
        File out=new File(dir,"tts_"+System.currentTimeMillis()+".mp3");
        InputStream in=c.getInputStream(); FileOutputStream fos=new FileOutputStream(out);
        byte[] buf=new byte[8192]; int n;
        while((n=in.read(buf))>0) fos.write(buf,0,n);
        fos.close(); in.close();
        if(out.length()<1000) throw new Exception("硅基流动 TTS 返回的音频太小，可能失败了。");
        return "[[AUDIO:"+out.getAbsolutePath()+"]]\n语音合成好了（"+m+"）：「"+text+"」";
    }
    /** ASR：上传本地音频文件转文字（multipart）。语音通话转写已走 SenseVoiceSmall。 */
    public static String asr(Store store,String model,File audio) throws Exception {
        String m=model==null||model.isEmpty()?M_ASR:model;
        guardPaid(store,m);
        if(audio==null||!audio.exists()) return "没找到要转写的音频文件。语音通话里说话会自动转写；也可以把音频文件路径发给我。";
        String boundary="----xiaobai"+System.currentTimeMillis();
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+"/audio/transcriptions").openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(120000);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary);
        c.setRequestProperty("Authorization","Bearer "+key(store));
        OutputStream os=c.getOutputStream();
        writePart(os,boundary,"model",m);
        os.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
            +audio.getName()+"\"\r\nContent-Type: application/octet-stream\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8));
        java.io.FileInputStream fis=new java.io.FileInputStream(audio);
        byte[] buf=new byte[8192]; int n;
        while((n=fis.read(buf))>0) os.write(buf,0,n);
        fis.close();
        os.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        os.close();
        int code=c.getResponseCode();
        String body=readAll(code>=400?c.getErrorStream():c.getInputStream());
        if(code>=400) throw new Exception("硅基流动 ASR HTTP "+code+"："+body.substring(0,Math.min(220,body.length())));
        String text=JsonText.str(new JSONObject(body),"text");
        return text.isEmpty()?"转写没返回文字："+body.substring(0,Math.min(200,body.length())):"转写结果："+text;
    }
    static void writePart(OutputStream os,String boundary,String name,String value) throws Exception {
        os.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\""+name+"\"\r\n\r\n"
            +value+"\r\n").getBytes(StandardCharsets.UTF_8));
    }
    /** Embedding：返回维度与前几维预览（完整向量不刷屏）。 */
    public static String embedding(Store store,String model,String text) throws Exception {
        String m=model==null||model.isEmpty()?M_EMBED:model;
        guardPaid(store,m);
        JSONObject body=new JSONObject().put("model",m).put("input",text)
            .put("encoding_format","float");
        JSONObject r=new JSONObject(postJson("/embeddings",body.toString(),key(store),60000));
        JSONArray data=r.optJSONArray("data");
        if(data!=null && data.length()>0){
            JSONArray vec=data.getJSONObject(0).optJSONArray("embedding");
            if(vec!=null){
                StringBuilder sb=new StringBuilder();
                sb.append("向量化完成（").append(m).append("）：维度 ").append(vec.length()).append("，前 5 维 [");
                for(int i=0;i<Math.min(5,vec.length());i++){
                    if(i>0) sb.append(", ");
                    sb.append(String.format(java.util.Locale.US,"%.4f",vec.optDouble(i)));
                }
                sb.append(" …]。完整向量用于记忆/文档语义检索时在内部使用，不刷屏。");
                return sb.toString();
            }
        }
        return "硅基流动 embedding 没返回向量，稍后再试。";
    }
    /** Rerank：query + 候选文档（换行分隔）-> 按相关性排序。 */
    public static String rerank(Store store,String model,String query,String docsText) throws Exception {
        String m=model==null||model.isEmpty()?M_RERANK:model;
        guardPaid(store,m);
        List<String> docs=new ArrayList<>();
        for(String line:(docsText==null?"":docsText).split("\\n"))
            if(!line.trim().isEmpty()) docs.add(line.trim());
        if(docs.isEmpty()) return "重排需要候选文档：每行一条发给我，并说明查询词。";
        JSONObject body=new JSONObject().put("model",m).put("query",query)
            .put("documents",new JSONArray(docs)).put("top_n",Math.min(5,docs.size()))
            .put("return_documents",false);
        JSONObject r=new JSONObject(postJson("/rerank",body.toString(),key(store),60000));
        JSONArray results=r.optJSONArray("results");
        if(results==null||results.length()==0) return "硅基流动 rerank 没返回结果，稍后再试。";
        StringBuilder sb=new StringBuilder("按与「"+query+"」的相关性排序（"+m+"）：");
        for(int i=0;i<results.length();i++){
            JSONObject item=results.getJSONObject(i);
            int idx=item.optInt("index",-1);
            sb.append("\n").append(i+1).append(". ")
              .append(idx>=0&&idx<docs.size()?docs.get(idx):"（第"+(idx+1)+"条）")
              .append("（相关分 ").append(String.format(java.util.Locale.US,"%.3f",item.optDouble("relevance_score"))).append("）");
        }
        return sb.toString();
    }
    /** 模型列表：查账户可用模型（只列前 30 个，标注免费名单内）。 */
    public static String models(Store store) throws Exception {
        JSONObject r=new JSONObject(getJson("/models",key(store)));
        JSONArray data=r.optJSONArray("data");
        if(data==null||data.length()==0) return "没查到模型列表，检查 Key 是否有效。";
        StringBuilder sb=new StringBuilder("硅基流动可用模型共 "+data.length()+" 个，前 30 个（★=小白免费名单内）：");
        for(int i=0;i<Math.min(30,data.length());i++){
            String id=JsonText.str(data.getJSONObject(i),"id");
            sb.append("\n· ").append(isFreeModel(id)?"★ ":"").append(id);
        }
        return sb.toString();
    }
    public static String capabilityText(Store store){
        return "硅基流动全功能（填你自己的 Key 就能用，新版 pk- / 旧版 sk- 都行，国内直连）：\n"
            +"· 对话：默认 "+M_CHAT+"（免费）\n"
            +"· 视觉理解/OCR："+M_VISION+"，发图片链接说「提取图中文字」或「看看这张图」\n"
            +"· 生图："+M_IMAGE+" / FLUX.1-schnell，说「生成一张…」\n"
            +"· 视频："+M_VIDEO+" 等为付费模型，花费上限 0 时自动拦截不调用；没 Key 时小白本机合成视频兜底\n"
            +"· 语音合成 TTS："+M_TTS+"，说「用硅基语音读：…」\n"
            +"· 语音转写 ASR："+M_ASR+"，语音通话已自动使用\n"
            +"· 向量 embedding："+M_EMBED+"；重排 rerank："+M_RERANK+"\n"
            +"· 模型列表：说「看看硅基流动有哪些模型」\n"
            +(hasKey(store)?"当前状态：已填 Key，可以直接用。":"当前状态：还没填 Key，去「设置 → 模型配置」选硅基流动粘贴保存。")
            +"\n零花费守卫：不在免费名单的模型，花费上限为 0 时一律拦截不调用。";
    }
}
