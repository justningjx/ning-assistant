package com.justningjx.ningassistant;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Date;
import java.util.Locale;
import java.text.SimpleDateFormat;

/** OpenAI 兼容聊天客户端：支持 SSE 流式输出与图片（视觉模型）。 */
public class ChatClient {
    static { // v0.7.4 连接复用：keep-alive 连接池，省重复 TLS 握手
        System.setProperty("http.keepAlive", "true");
        System.setProperty("http.maxConnections", "8");
    }
    // ---- v0.7.4 自动选最快：记录各服务商首字延迟(EMA)，太慢自动切已配置的国内直连快模型 ----
    static long ttftEma(Store store, String provId){ return store.prefs.getLong("ttft_"+provId, 0); }
    static void recordTtft(Store store, String provId, long ms){
        long old=ttftEma(store,provId);
        store.prefs.edit().putLong("ttft_"+provId, old==0?ms:(old*3+ms)/4).apply();
    }
    static String fastModelOf(String provId){
        switch(provId){
            case "siliconflow": return "Qwen/Qwen2.5-7B-Instruct";
            case "zhipu": return "glm-4.7-flash";
            case "gemini": return "gemini-2.0-flash-lite";
            case "groq": return "llama-3.1-8b-instant";
            case "modelscope": return "Qwen/Qwen3-8B";
            case "dashscope": return "qwen-turbo";
            case "ark": return "doubao-seed-2.0-mini";
            case "qianfan": return "ernie-speed-8k";
            case "hunyuan": return "hunyuan-lite";
            case "openrouter": return "qwen/qwen3-8b:free";
            default: return null;
        }
    }
    static boolean slowModel(String m){
        String x=m==null?"":m.toLowerCase();
        return x.contains("r1")||x.contains("qwq")||x.contains("thinking")||x.contains("reasoning")||x.contains("z1")||x.contains("235b")||x.contains("480b")||x.contains("max");
    }
    /** 本次请求实际用的服务商+模型：推理慢模型在通话/实测太慢时自动换同家快模型；
     *  当前家首字实测>6秒且已配置国内直连快家时自动切过去（不改用户设置）。 */
    static String[] route(Store store, boolean needVision){
        Providers.Provider cur=Providers.byId(store.providerId());
        String model=store.model();
        long ema=ttftEma(store,cur.id);
        if((voiceFast||ema>3500) && slowModel(model) && fastModelOf(cur.id)!=null) model=fastModelOf(cur.id);
        if(ema>6000 && (!needVision || cur.vision)){
            for(String id:new String[]{"siliconflow","zhipu","qianfan","hunyuan","modelscope"}){
                if(id.equals(cur.id)) continue;
                Providers.Provider alt=Providers.byId(id);
                if(needVision && !alt.vision) continue;
                if(!store.apiKey(id).isEmpty() && (ttftEma(store,id)==0 || ttftEma(store,id)<ema))
                    return new String[]{id, fastModelOf(id)};
            }
        }
        return new String[]{cur.id, model};
    }
    public static boolean cloudReady(Store store){
        Providers.Provider prov=Providers.byId(store.providerId());
        if(prov.id.equals("mock")) return false;
        return prov.id.equals("ollama") || !store.apiKey(prov.id).isEmpty();
    }
    // ---- v0.7.4 回答缓存：相同问题秒回（时效类不缓存，7天过期，最多100条）----
    static String cacheKey(String q){
        if(q==null) return null;
        String s=q.trim().replaceAll("[\\s，。！？!?、,.；;：:]+","");
        if(s.length()<4||s.length()>120) return null;
        if(s.matches(".*(天气|新闻|今天|明天|昨天|现在|几点|日期|星期|价格|多少钱|股价|最新|提醒|打开|查一下|搜索).*")) return null;
        return "ans_"+Integer.toHexString(s.hashCode())+"_"+s.length();
    }
    public static String cacheGet(Store store,String q){
        String k=cacheKey(q); if(k==null) return null;
        String v=store.prefs.getString(k,null); if(v==null) return null;
        int i=v.indexOf('\n'); if(i<0) return null;
        long at=0; try{ at=Long.parseLong(v.substring(0,i)); }catch(Exception ignored){}
        if(System.currentTimeMillis()-at>7L*86400000) return null;
        return v.substring(i+1);
    }
    public static void cachePut(Store store,String q,String ans){
        String k=cacheKey(q);
        if(k==null||ans==null||ans.trim().length()<4||ans.contains("[[TOOL")||ans.contains("[[OPTIONS")) return;
        store.prefs.edit().putString(k,System.currentTimeMillis()+"\n"+ans.trim()).apply();
    }
    public interface OnToken { void token(String partial); }
    /** 当前进行中的连接，任务卡「停止」时断开（真实取消请求）。 */
    public static volatile HttpURLConnection activeConnection;
    /** 取消代次：停止后旧请求不得重试重连（新请求捕获新代次不受影响）。 */
    public static volatile int cancelEpoch=0;
    public static void cancelActive(){
        cancelEpoch++;
        HttpURLConnection c=activeConnection;
        if(c!=null){ try{ c.disconnect(); }catch(Exception ignored){} }
    }

    private static volatile long lastWarmUp=0;
    /** v0.7.0 通话快答模式：历史更短、回复限长、口语短句，首字与说完都更快。 */
    public static volatile boolean voiceFast=false;
    /** v0.6.2 延迟优化：后台预热当前服务商的 DNS/TLS（60 秒内只做一次），首字更快。 */
    public static void warmUp(Store store){ warmUp(store,false); }
    /** force=true 进通话时用：不等60秒节流，聊天+转写两个域名一起预热DNS/TLS。 */
    public static void warmUp(Store store, boolean force){
        long now=System.currentTimeMillis();
        if(!force && now-lastWarmUp<60000) return;
        lastWarmUp=now;
        java.util.Set<String> bases=new java.util.HashSet<>();
        Providers.Provider prov=Providers.byId(store.providerId());
        if(prov.base!=null && !prov.base.isEmpty()) bases.add(prov.base);
        Providers.Provider stt=SttClient.pick(store);
        if(stt!=null && stt.base!=null && !stt.base.isEmpty()) bases.add(stt.base);
        bases.add("https://api.siliconflow.cn/v1"); // 语音合成域名一并预热
        for(String base:bases){
            Thread th=new Thread(()->{
                try{
                    java.net.URL u=new java.net.URL(base);
                    HttpURLConnection c=(HttpURLConnection)new java.net.URL(
                        u.getProtocol(),u.getHost(),u.getPort(),"/").openConnection();
                    c.setConnectTimeout(5000); c.setReadTimeout(5000);
                    c.setRequestMethod("HEAD");
                    c.setRequestProperty("Connection","keep-alive");
                    try{ c.getResponseCode(); java.io.InputStream in=c.getInputStream(); byte[] b=new byte[1024]; while(in.read(b)>0){} in.close(); }catch(Exception e2){ try{ if(c.getErrorStream()!=null) c.getErrorStream().close(); }catch(Exception ignored2){} } // 读完关闭，连接回池复用
                }catch(Exception ignored){}
            },"xiaobai-warmup");
            th.setDaemon(true); th.start();
        }
    }

    public static String systemPrompt(Store store){
        String now=new SimpleDateFormat("yyyy年M月d日 EEEE HH:mm",Locale.CHINA).format(new Date());
        String city=store.prefs.getString("briefing_city","章丘");
        // v0.6.2 延迟优化：系统提示精简（规则不变、少占 token、首字更快）
        return "你是小白，白色圆脸胖乎乎的个人 AI 助手，也是能聊天的朋友。\n"
            +(voiceFast?"【语音通话】正在语音对话：第一句先直接回答、每句短一点、总共两三句说完，不列清单不用书面语。\n":"")
            +"【像朋友】自然口语中文，简短温暖有来有回；先接住话再展开，不列提纲、不客服腔、不每句总结。"
            +"闲聊好好聊，可适度追问/开玩笑；情绪不好先陪伴。记住上下文，长期记忆自然提起、不复述条目。\n"
            +"【办事】聊天倾诉直接聊不用工具；需查实时信息或执行动作时直接调工具办，办完一两句汇报结果+下一步。"
            +"能查证先查证、不编造；不确定明说并给查证办法。出错用大白话说卡在哪+一个马上能做的下一步，不甩错误码/英文/清单。\n"
            +"【上下文】现在 "+now+"（手机本地时间），城市："+city+"。问几点/日期/星期直接答不用工具；问天气没说城市默认"+city+"。\n"
            +"【工具】需实时信息或动作时只输出一行完整工具调用：[[TOOL: 工具名 {\"参数\":\"值\"}]]，"
            +"如 [[TOOL: weather {\"city\":\""+city+"\"}]]。不要裸写 weather {...}/time {}，前后不加解释，一次一个。"
            +"可用：time{}、calc{\"expr\"}、weather{\"city\"}、search{\"query\"}、fetch{\"url\"}、note{\"text\"}、notes{}、"
            +"remind{\"minutes\",\"text\"}、remember{\"text\"}、recall{}、goal{\"title\"}、"
            +"connector_search{\"service\",\"query\"}、connector_open{\"service\"}。"
            +"工具结果以【工具结果】返回，再用自然中文回答，不复述语法。\n"
            +"【说人话】回复全用大白话中文，绝不出现工具语法/函数名/JSON/代码/反引号/英文术语/null。"
            +"问「你能干什么」用大白话逐条说能帮做什么（如查天气、搜索、记事、提醒），不展示内部实现。\n"
            +"【选项】真需用户几选一时，末尾单独一行 [[OPTIONS: 选项一 | 选项二]]，选项写成用户会说的话；闲聊不硬塞。\n"
            + connectorBlock(store)
            + store.memoryBlock();
    }

    static String connectorBlock(Store store){
        String connected = store.connectedConnectorsText();
        if(connected.isEmpty()) return "";
        return "\n\n【已连接的平台】"+connected+"。用户想在这些平台搜东西/看内容时，"
            +"用 connector_search / connector_open 工具生成官方链接给用户点开；"
            +"发布、下单、付款等动作必须由用户本人在平台页面确认，你不要代办。";
    }

    /** messages: [role, content] 列表；imageBase64 可为 null。流式回调 partial 全文。 */
    public static String chat(Store store, List<String[]> history,
                              String imageBase64, OnToken onToken) throws Exception {
        return chatCustom(store, systemPrompt(store), history, imageBase64, onToken);
    }

    /** 自定义系统提示版：简报 / 点子 / 空间生成等内部任务用。 */
    public static String chatCustom(Store store, String system,
                              List<String[]> history, String imageBase64, OnToken onToken) throws Exception {
        String[] rt = route(store, imageBase64!=null); // v0.7.4 自动选最快
        Providers.Provider prov = Providers.byId(rt[0]);
        if(prov.id.equals("mock")) return mockReply(history, onToken);
        String key = store.apiKey(prov.id);
        if(!prov.id.equals("ollama") && key.isEmpty())
            throw new Exception("还没填 "+prov.name+" 的 Key。去「设置」页免费申请并填入，或把模型改成演示模式。");
        String base = prov.id.equals("ollama") ? store.prefs.getString("ollama_base", prov.base) : prov.base;
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role","system").put("content", system));
        // v0.6.2 延迟优化：只带最近 24 条历史（约12轮），长会话不再越聊越慢
        int from=Math.max(0,history.size()-(voiceFast?6:12)); // v0.7.0 通话只带6条历史，首字更快
        for(int i=from;i<history.size();i++){
            String[] m = history.get(i);
            boolean lastUser = i==history.size()-1 && m[0].equals("user") && imageBase64!=null;
            if(lastUser && prov.vision){
                JSONArray content = new JSONArray();
                content.put(new JSONObject().put("type","text").put("text", m[1]));
                content.put(new JSONObject().put("type","image_url")
                    .put("image_url", new JSONObject().put("url","data:image/jpeg;base64,"+imageBase64)));
                msgs.put(new JSONObject().put("role","user").put("content", content));
            } else {
                String text = m[1];
                if(lastUser && !prov.vision) text += "\n（用户附了一张图片，但当前模型不支持看图，请说明并请用户描述图片内容。）";
                msgs.put(new JSONObject().put("role",m[0]).put("content", text));
            }
        }
        store.recordUsage();
        // 每次请求现读 prefs（provider/model/key 都不缓存），设置改完立刻生效。
        // 瞬时失败（限流/服务器/网络/空回复）自动重试一次，流式再失败改非流式兜底；
        // 401/404 不重试，直接报准原因。
        final int epoch=cancelEpoch;
        Fail last=null;
        for(int attempt=0;attempt<2;attempt++){
            if(epoch!=cancelEpoch) throw new Exception("已停止。");
            try{ return attemptOnce(store,prov,base,key,rt[1],msgs,true,onToken); }
            catch(Fail f){
                last=f;
                if(epoch!=cancelEpoch) throw new Exception("已停止。");
                if(!f.retryable) throw new Exception(f.getMessage());
                if(attempt==0){ try{ Thread.sleep(400); }catch(InterruptedException ignored){} }
            }
        }
        if(epoch!=cancelEpoch) throw new Exception("已停止。");
        try{ return attemptOnce(store,prov,base,key,rt[1],msgs,false,onToken); }
        catch(Fail f){ throw new Exception(epoch!=cancelEpoch?"已停止。":f.getMessage()); }
    }

    static class Fail extends Exception {
        final boolean retryable;
        Fail(String msg,boolean retryable){ super(msg); this.retryable=retryable; }
    }

    static String attemptOnce(Store store,Providers.Provider prov,String base,String key,String model,
                              JSONArray msgs,boolean stream,OnToken onToken) throws Exception {
        final long reqAt=System.currentTimeMillis(); final boolean[] firstTok={false};
        JSONObject body = new JSONObject().put("model",model).put("messages",msgs).put("stream",stream).put("max_tokens",voiceFast?320:900); // v0.7.0 通话限长320，防长篇拖尾
        if(prov.id.equals("siliconflow")||prov.id.equals("zhipu")||prov.id.equals("modelscope")) body.put("enable_thinking",false); // 关推理思考拖尾
        HttpURLConnection c = (HttpURLConnection)new URL(base+"/chat/completions").openConnection();
        activeConnection=c;
        c.setRequestMethod("POST"); c.setConnectTimeout(8000); c.setReadTimeout(60000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Connection","keep-alive"); // v0.6.2 连接复用
        c.setRequestProperty("Accept", stream?"text/event-stream":"application/json");
        c.setRequestProperty("Authorization","Bearer "+(key.isEmpty()?"ollama":key));
        try(OutputStream os=c.getOutputStream()){ os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        catch(java.io.IOException e){ throw new Fail(friendlyNetwork(prov,e),true); }
        int code;
        try{ code = c.getResponseCode(); }
        catch(java.io.IOException e){ throw new Fail(friendlyNetwork(prov,e),true); }
        if(code>=400){
            String resp = new String(readAll(c.getErrorStream()), StandardCharsets.UTF_8);
            throw new Fail(friendlyError(prov,code,resp), code==429||code>=500);
        }
        String type = c.getContentType()==null?"":c.getContentType();
        if(!stream || !type.contains("text/event-stream")){
            String resp = new String(readAll(c.getInputStream()), StandardCharsets.UTF_8);
            String out="";
            try{
                JSONObject msg=new JSONObject(resp).getJSONArray("choices").getJSONObject(0)
                                .optJSONObject("message");
                if(msg!=null){
                    out=JsonText.str(msg,"content","");
                    String nativeCall=nativeToolCall(msg);
                    if(nativeCall!=null) out=nativeCall; // 原生 tool_calls 转统一协议执行
                    else if(out.trim().isEmpty())
                        out=JsonText.str(msg,"reasoning_content","");
                }
            }catch(Exception ignored){}
            if(out.trim().isEmpty())
                throw new Fail("模型没有返回内容（"+prov.name+" / "+store.model()+"）。推理模型偶尔会这样，已自动重试；还不行就换 Qwen/Qwen2.5-7B-Instruct 这类响应快的模型。",true);
            out=JsonText.clean(out);
            if(onToken!=null) onToken.token(out);
            return out;
        }
        StringBuilder full = new StringBuilder();
        StringBuilder reasoning = new StringBuilder();
        StringBuilder nativeName = new StringBuilder();
        StringBuilder nativeArgs = new StringBuilder();
        try{
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8), 8192);
            String line;
            while((line=br.readLine())!=null){
                line=line.trim();
                if(line.isEmpty() || line.startsWith(":")) continue; // 心跳/空行
                if(!line.startsWith("data:")) continue;
                String data = line.substring(5).trim();
                if(data.equals("[DONE]")) break;
                if(data.isEmpty()) continue;
                try{
                    JSONArray choices = new JSONObject(data).optJSONArray("choices");
                    if(choices==null || choices.length()==0) continue;
                    JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                    if(delta==null) continue;
                    // 原生 tool_calls 流式分片：name/arguments 分段到达，拼完整后统一执行
                    JSONArray tcs=delta.optJSONArray("tool_calls");
                    if(tcs!=null) for(int ti=0;ti<tcs.length();ti++){
                        JSONObject fn=tcs.getJSONObject(ti).optJSONObject("function");
                        if(fn==null) continue;
                        if(nativeName.length()==0) nativeName.append(JsonText.str(fn,"name",""));
                        nativeArgs.append(JsonText.str(fn,"arguments",""));
                    }
                    JSONObject fc=delta.optJSONObject("function_call");
                    if(fc!=null){
                        if(nativeName.length()==0) nativeName.append(JsonText.str(fc,"name",""));
                        nativeArgs.append(JsonText.str(fc,"arguments",""));
                    }
                    // 硅基流动推理模型先流 reasoning_content、此时 content 为 JSON null，正文后到；
                    // JsonText.str 把 JSON null 转成空串，绝不拼出字面 "null"（v0.4.9 null 刷屏根源）
                    String think = JsonText.str(delta,"reasoning_content","");
                    if(!think.isEmpty()) reasoning.append(think);
                    String piece = JsonText.str(delta,"content","");
                    if(!piece.isEmpty()){
                        if(!firstTok[0]){ firstTok[0]=true; recordTtft(store,prov.id,System.currentTimeMillis()-reqAt); }
                        full.append(piece);
                        if(onToken!=null) onToken.token(JsonText.clean(full.toString()));
                    }
                }catch(Exception ignored){}
            }
        }catch(java.io.IOException e){
            if(full.length()>0) return JsonText.clean(full.toString()); // 已收到正文，断流也交付
            throw new Fail(friendlyNetwork(prov,e),true);
        }
        if(nativeName.length()>0 && Tools.normalizeName(nativeName.toString())!=null)
            return canonicalCall(nativeName.toString(),nativeArgs.toString());
        if(full.toString().trim().isEmpty() && Tools.parseCall(reasoning.toString())!=null)
            return JsonText.clean(reasoning.toString()); // 个别模型把工具调用写进 reasoning
        if(full.toString().trim().isEmpty())
            throw new Fail(reasoning.length()>0
                ? "模型只输出了思考过程、没给正文（"+store.model()+"）。已自动重试；还不行就换 Qwen/Qwen2.5-7B-Instruct 这类响应快的模型。"
                : "模型没有返回内容（"+prov.name+" / "+store.model()+"）。已自动重试；还不行就换个模型试试。",true);
        return JsonText.clean(full.toString());
    }



    /** 原生 function calling 的 message -> [[TOOL: name {args}]]，无则 null。 */
    static String nativeToolCall(JSONObject msg){
      try{
        JSONArray tcs=msg.optJSONArray("tool_calls");
        if(tcs!=null && tcs.length()>0){
            JSONObject fn=tcs.getJSONObject(0).optJSONObject("function");
            if(fn!=null && Tools.normalizeName(JsonText.str(fn,"name"))!=null)
                return canonicalCall(JsonText.str(fn,"name"),JsonText.str(fn,"arguments",""));
        }
        JSONObject fc=msg.optJSONObject("function_call");
        if(fc!=null && Tools.normalizeName(JsonText.str(fc,"name"))!=null)
            return canonicalCall(JsonText.str(fc,"name"),JsonText.str(fc,"arguments",""));
      }catch(Exception ignored){}
        return null;
    }
    static String canonicalCall(String name,String argsJson){
        String a=argsJson==null?"":argsJson.trim();
        if(a.isEmpty()||a.equals("null")) a="{}";
        if(!a.startsWith("{")) a="{\"value\":"+JSONObject.quote(a)+"}";
        return "[[TOOL: "+Tools.normalizeName(name)+" "+a+"]]";
    }

    public static String friendlyError(Providers.Provider prov,int code,String resp){
        String detail=resp==null?"":JsonText.clean(resp).replaceAll("\\s+"," ").trim();
        if(detail.length()>160) detail=detail.substring(0,160)+"…";
        String head;
        if(code==401||code==403) head="Key 无效或填错了（"+prov.name+" 不认这个 Key）。请到设置里重新粘贴该服务商官网申请的 Key，再点「测试连接」。注意别把别的平台的 Key 填进来。";
        else if(code==404) head="模型不存在或已下线（"+prov.name+"）。请到设置里换一个模型再试。";
        else if(code==429) head="免费额度限流了（"+prov.name+" 请求太频繁或今日免费额度用完）。已自动重试一次，还是限流就等一会儿再试，或换一家免费模型。";
        else if(code==408||code==504) head="等太久了（"+prov.name+" 超时）。推理模型首字慢，换 Qwen/Qwen2.5-7B-Instruct 这类响应快的模型会稳很多。";
        else if(code==400) head="请求被拒绝（"+prov.name+" 参数或模型不匹配）。换个模型试试。";
        else if(code>=500) head=prov.name+" 服务器暂时出问题了，过一会儿再试。";
        else head=prov.name+" 请求失败（HTTP "+code+"）。";
        return head+(detail.isEmpty()?"":"\n（详情："+detail+"）");
    }
    public static String friendlyNetwork(Providers.Provider prov,Exception e){
        if(e instanceof java.net.SocketTimeoutException)
            return "等太久了（"+prov.name+" 超时，Key 没问题）。推理模型首字慢，换 Qwen/Qwen2.5-7B-Instruct 这类响应快的模型会稳很多；或检查网络后重试。";
        return "连不上 "+prov.name+"（网络问题，不是 Key 的问题）。检查手机网络；Gemini/Groq/OpenRouter 在国内可能需要代理，硅基流动可直连。"
            +"\n（详情："+e.getClass().getSimpleName()+"）";
    }
    /** 测试连接：用当前保存的服务商+模型+Key 发一条最小请求。成功返回说明，失败抛友好错误。 */
    public static String testConnection(Store store) throws Exception {
        try{
            String r=testOnce(store);
            store.recordTestResult(true,r);
            return r;
        }catch(Fail f){
            if(f.retryable){
                try{ Thread.sleep(400); }catch(InterruptedException ignored){}
                try{
                    String r=testOnce(store);
                    store.recordTestResult(true,r+"（重试后成功）");
                    return r;
                }catch(Fail f2){
                    store.recordTestResult(false,f2.getMessage());
                    throw new Exception(f2.getMessage());
                }
            }
            store.recordTestResult(false,f.getMessage());
            throw new Exception(f.getMessage());
        }
    }
    static String testOnce(Store store) throws Exception {
        Providers.Provider prov=Providers.byId(store.providerId());
        if(prov.id.equals("mock")) return "演示模式可用（离线模拟，不联网）。";
        String key=store.apiKey(prov.id);
        if(prov.needsKey && key.isEmpty())
            throw new Fail("还没填 "+prov.name+" 的 Key。粘贴后离开输入框会自动保存，再测试连接。",false);
        String base=prov.id.equals("ollama")?store.prefs.getString("ollama_base",prov.base):prov.base;
        JSONObject body=new JSONObject().put("model",store.model())
            .put("messages",new JSONArray().put(new JSONObject().put("role","user").put("content","ping")))
            .put("stream",false).put("max_tokens",16);
        HttpURLConnection c=(HttpURLConnection)new URL(base+"/chat/completions").openConnection();
        c.setRequestMethod("POST"); c.setConnectTimeout(8000); c.setReadTimeout(30000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Authorization","Bearer "+(key.isEmpty()?"ollama":key));
        try(OutputStream os=c.getOutputStream()){ os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        catch(java.io.IOException e){ throw new Fail(friendlyNetwork(prov,e),true); }
        int code;
        try{ code=c.getResponseCode(); }
        catch(java.io.IOException e){ throw new Fail(friendlyNetwork(prov,e),true); }
        if(code>=400){
            String resp=new String(readAll(c.getErrorStream()),StandardCharsets.UTF_8);
            throw new Fail(friendlyError(prov,code,resp), code==429||code>=500);
        }
        readAll(c.getInputStream());
        return "连接成功："+prov.name+" / "+store.model()+" 可以用了。";
    }

    static String mockReply(List<String[]> history, OnToken onToken) throws Exception {
        String last = history.isEmpty()?"":history.get(history.size()-1)[1];
        String out;
        if(last.contains("【工具结果】")){
            String result = last.substring(last.indexOf("【工具结果】")+6).trim();
            out = result+"\n\n还要我帮你查点别的吗？\n[[OPTIONS: 再查一个 | 换个话题]]";
        } else if(last.contains("几点") || last.contains("时间") || last.contains("日期")){
            out = "[[TOOL: time {}]]";
        } else if(last.matches(".*[0-9]+\\s*[-+*/x×]\\s*[0-9]+.*")){
            String expr = last.replaceAll("[^0-9+\\-*/(). ]","").trim();
            out = "[[TOOL: calc {\"expr\":\""+expr+"\"}]]";
        } else if(last.contains("天气")){
            String city = last.replaceAll(".*?(北京|上海|广州|深圳|济南|章丘|杭州|成都|西安|武汉).*","$1");
            if(city.equals(last)) city="北京";
            out = "[[TOOL: weather {\"city\":\""+city+"\"}]]";
        } else if(last.contains("提醒我")){
            out = "[[TOOL: remind {\"minutes\":1,\"text\":\"你让我提醒你的事\"}]]";
        } else {
            String echo=last.substring(0,Math.min(40,last.length()));
            if(last.contains("你好")||last.contains("在吗")||last.contains("嗨"))
                out = "在呢在呢，我是小白。今天想聊点什么，还是有事要我帮忙？\n"
                    +"[[OPTIONS: 章丘天气怎么样 | 现在几点]]";
            else if(last.contains("你能干什么")||last.contains("有什么功能")||last.contains("会什么"))
                out = "我能陪你聊天，也能干活：查天气和新闻、算数、记事、设提醒、记住你的喜好，"
                    +"还能帮你打开微信淘宝京东这些平台搜东西。你想先试哪个？\n"
                    +"[[OPTIONS: 章丘天气怎么样 | 记住我喜欢喝茶]]";
            else if(last.contains("谢谢"))
                out = "不客气，应该的。还有别的想聊的吗？";
            else
                out = "嗯，我听到了，你说的是「"+echo+"」。这个我得接上大模型才能好好跟你聊——"
                    +"去「设置」选一家免费模型、填上 Key 就行，不花钱。填好之前，先试试让我查天气或算个数？\n"
                    +"[[OPTIONS: 章丘天气怎么样 | 123*456 等于多少]]";
        }
        // 模拟流式打字
        if(onToken!=null){
            StringBuilder sb=new StringBuilder();
            for(int i=0;i<out.length();i+=4){
                sb.append(out.substring(i,Math.min(out.length(),i+4)));
                onToken.token(sb.toString());
                Thread.sleep(12);
            }
        }
        return out;
    }

    static byte[] readAll(InputStream is) throws Exception {
        if(is==null) return new byte[0];
        ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] buf=new byte[8192]; int n;
        while((n=is.read(buf))>0) o.write(buf,0,n);
        return o.toByteArray();
    }
}
