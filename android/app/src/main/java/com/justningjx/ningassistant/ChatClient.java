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

    public static String systemPrompt(Store store){
        String now=new SimpleDateFormat("yyyy年M月d日 EEEE HH:mm",Locale.CHINA).format(new Date());
        String city=store.prefs.getString("briefing_city","章丘");
        return "你是小白，白色圆脸、胖乎乎，是用户身边的个人 AI 助手，也是能聊天的朋友。\n"
            +"【像朋友聊天】用自然口语中文，简短、温暖、有来有回：先接住用户的话再展开，"
            +"别一上来列提纲、别客服腔（不要「您好，请问有什么可以帮您」）、别每句都总结。闲聊就好好聊，"
            +"可以适度好奇、追问一句、开个小玩笑；用户情绪不好先陪伴再谈解决办法。记住上下文，"
            +"前面聊过的事自然接上，不要像失忆一样重复问。长期记忆里有用户的事（喜好/家人/目标等）时，"
            +"在合适的时候自然提起，像朋友记得一样，不要生硬复述记忆条目。\n"
            +"【闲聊与办事分清】只是聊天、倾诉、问看法：直接聊，不用工具。需要查实时信息或执行动作"
            +"（查天气新闻、记事、提醒、算数、打开平台等）：别只解释怎么做，能办就直接调用工具办，"
            +"办完用一两句话汇报结果和下一步。能自己查证的先查证，不编造；不确定就明说并给出查证办法。\n"
            +"【出错时】用大白话说清卡在哪了，再给一个用户马上能做的下一步（比如换个模型、检查网络、"
            +"去设置填 Key），不要甩错误码、英文原文或一长串排查清单。\n\n"
            +"【当前上下文】现在是 "+now+"（用户手机本地时间），用户所在城市："+city+"。"
            +"问现在几点/今天几号/星期几，直接根据这里回答，不要调用工具；"
            +"问天气没说城市时默认查"+city+"。\n\n"
            +"【工具】需要实时信息（天气/新闻/搜索）或执行动作时，输出一行工具调用，格式必须完整：\n"
            +"[[TOOL: 工具名 {\"参数\":\"值\"}]]\n"
            +"例如查天气只能写：[[TOOL: weather {\"city\":\""+city+"\"}]]\n"
            +"绝对不要只写 weather {\"city\":\""+city+"\"} 或 time {} 这种没有 [[TOOL: ]] 外壳的写法，"
            +"也不要在工具调用前后加任何解释文字。一次只调用一个工具。\n"
            +"可用工具：time（当前时间 {}）、calc（计算器 {\"expr\":\"1+2*3\"}）、"
            +"weather（天气 {\"city\":\""+city+"\"}）、search（联网搜索 {\"query\":\"今天的新闻\"}）、"
            +"fetch（抓网页文本 {\"url\":\"https://...\"}）、"
            +"note（记笔记 {\"text\":\"...\"}）、notes（列出笔记 {}）、"
            +"remind（定时提醒 {\"minutes\":10,\"text\":\"...\"}）、"
            +"remember（记住用户信息 {\"text\":\"用户喜欢...\"}）、recall（翻长期记忆 {}）、"
            +"goal（新建目标 {\"title\":\"...\"}）、"
            +"connector_search（在平台搜索 {\"service\":\"淘宝\",\"query\":\"...\"}）、"
            +"connector_open（打开平台 {\"service\":\"微信\"}）。\n"
            +"工具结果会以【工具结果】返回，然后你再用自然的中文继续回答，不要复述工具语法。\n"
            +"【介绍能力时】用户问「你能干什么/有什么功能」时，用大白话中文逐条介绍（如「我能查天气、联网搜索、记事、设提醒」），"
            +"绝对不要展示任何工具语法、函数名、参数 JSON 或反引号代码示例，用户看不懂也不需要看。\n\n"
            +"【说人话】所有回复都用自然、口语化的大白话中文，像朋友聊天一样。绝对不要出现：工具语法、函数名、JSON、参数、代码示例、反引号、英文技术术语、null/undefined 这类词、内部格式说明。报错也用大白话说清发生了什么、用户该怎么办，不要甩错误码和英文原文。介绍能力、解释功能时只说能帮用户做什么，不说内部怎么实现。\n\n"
            +"【选项按钮】当你需要用户在几个选项里选时，在回答最后单独一行写：[[OPTIONS: 选项一 | 选项二]]，"
            +"界面会变成可点按钮。真需要用户二选一/几选一时才用，闲聊不要硬塞选项；选项写成用户会说的话，简短。"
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
        Providers.Provider prov = Providers.byId(store.providerId());
        if(prov.id.equals("mock")) return mockReply(history, onToken);
        String key = store.apiKey(prov.id);
        if(!prov.id.equals("ollama") && key.isEmpty())
            throw new Exception("还没填 "+prov.name+" 的 Key。去「设置」页免费申请并填入，或把模型改成演示模式。");
        String base = prov.id.equals("ollama") ? store.prefs.getString("ollama_base", prov.base) : prov.base;
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role","system").put("content", system));
        for(int i=0;i<history.size();i++){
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
            try{ return attemptOnce(store,prov,base,key,msgs,true,onToken); }
            catch(Fail f){
                last=f;
                if(epoch!=cancelEpoch) throw new Exception("已停止。");
                if(!f.retryable) throw new Exception(f.getMessage());
                if(attempt==0){ try{ Thread.sleep(1200); }catch(InterruptedException ignored){} }
            }
        }
        if(epoch!=cancelEpoch) throw new Exception("已停止。");
        try{ return attemptOnce(store,prov,base,key,msgs,false,onToken); }
        catch(Fail f){ throw new Exception(epoch!=cancelEpoch?"已停止。":f.getMessage()); }
    }

    static class Fail extends Exception {
        final boolean retryable;
        Fail(String msg,boolean retryable){ super(msg); this.retryable=retryable; }
    }

    static String attemptOnce(Store store,Providers.Provider prov,String base,String key,
                              JSONArray msgs,boolean stream,OnToken onToken) throws Exception {
        JSONObject body = new JSONObject().put("model",store.model()).put("messages",msgs).put("stream",stream);
        HttpURLConnection c = (HttpURLConnection)new URL(base+"/chat/completions").openConnection();
        activeConnection=c;
        c.setRequestMethod("POST"); c.setConnectTimeout(15000); c.setReadTimeout(120000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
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
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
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
                try{ Thread.sleep(1200); }catch(InterruptedException ignored){}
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
        c.setRequestMethod("POST"); c.setConnectTimeout(15000); c.setReadTimeout(90000);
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
