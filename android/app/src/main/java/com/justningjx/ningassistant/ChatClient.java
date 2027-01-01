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
        LocalModel.cancel();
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
        // v0.7.18 预热免费工具域名：天气/搜索首查不等 DNS/TLS
        bases.add("https://api.open-meteo.com");
        bases.add("https://html.duckduckgo.com");
        for(String base:bases){
            Thread th=new Thread(()->{
                try{
                    java.net.URL u=new java.net.URL(base);
                    HttpURLConnection c=(HttpURLConnection)new java.net.URL(
                        u.getProtocol(),u.getHost(),u.getPort(),"/").openConnection();
                    c.setConnectTimeout(5000); c.setReadTimeout(5000);
                    c.setRequestMethod("HEAD");
                    c.setRequestProperty("Connection","keep-alive");
                    c.getResponseCode(); c.getInputStream().close();
                }catch(Exception ignored){}
            },"xiaobai-warmup");
            th.setDaemon(true); th.start();
        }
    }

    /** v0.7.18 当前会话 id（摘要压缩注入用），MainActivity 进 agentLoop 时设置。 */
    public static volatile String currentConvId = "main";
    /** v0.7.18 系统提示缓存：同一分钟/同一记忆集/同一问题相关性下复用拼好的提示，
     *  工具循环多轮不再反复拼装，首字更快（借鉴 Rakazo prompt 前缀复用思路）。 */
    private static volatile String promptCacheKey = "";
    private static volatile String promptCacheValue = "";
    public static String systemPrompt(Store store){ return systemPrompt(store, null); }
    public static String systemPrompt(Store store, String query){
        String minute = new SimpleDateFormat("yyyyMMddHHmm",Locale.CHINA).format(new Date());
        String key = minute+"|"+store.providerId()+"|"+store.model()+"|"+voiceFast
            +"|"+store.memories().toString().hashCode()+"|"+ClawHub.skillsBlock(store).hashCode()+"|"+(query==null?"":query.hashCode())
            +"|"+store.conversationSummary(currentConvId).hashCode()
            +"|"+store.connectedConnectorsText();
        if(key.equals(promptCacheKey) && !promptCacheValue.isEmpty()) return promptCacheValue;
        String built = buildSystemPrompt(store, query);
        promptCacheKey = key; promptCacheValue = built;
        return built;
    }
    static String buildSystemPrompt(Store store, String query){
        String now=new SimpleDateFormat("yyyy年M月d日 EEEE HH:mm",Locale.CHINA).format(new Date());
        String city=store.prefs.getString("briefing_city","章丘");
        // v0.6.2 延迟优化：系统提示精简（规则不变、少占 token、首字更快）
        return "你是小白，白色圆脸胖乎乎的个人 AI 助手，也是能聊天的朋友。\n"
            +(voiceFast?"【语音通话】正在语音对话：第一句先直接回答、每句短一点、总共两三句说完，不列清单不用书面语。\n":"")
            +"【像朋友】像真人朋友说话：自然口语中文，简短温暖有来有回。问什么直接答什么，第一句就是答案，不要先应承再回答；"+ "只有真要去办事（查、记、提醒、打开）才可以说好嘞，闲聊、问答、问时间天气绝不说好嘞，也不要每句都嗯嗯好的。"+"不列提纲、不客服腔、不每句总结，语气词偶尔用、别套模板。"
            +"闲聊好好聊，可适度追问/开玩笑；情绪不好先陪伴。记住上下文，长期记忆自然提起、不复述条目。\n"
            +"【办事】聊天倾诉直接聊不用工具；需查实时信息或执行动作时直接调工具办，办完一两句汇报结果+下一步。"
            +"能查证先查证、不编造；不确定明说并给查证办法。出错就自然地说一句、顺手给个下一步，像朋友聊天；绝不甩错误码/英文/清单，绝不批注式说教、不点评用户。看不了图就自然说看不清、请对方说说图里有什么，别装看懂。\n"
            +"【上下文】现在 "+now+"（手机本地时间），城市："+city+"。问几点/日期/星期直接答不用工具；问天气没说城市默认"+city+"。\n"
            +"【工具】需实时信息或动作时只输出一行完整工具调用：[[TOOL: 工具名 {\"参数\":\"值\"}]]，"
            +"如 [[TOOL: weather {\"city\":\""+city+"\"}]]。不要裸写 weather {...}/time {}，前后不加解释，一次一个。"
            +"可用：time{}、calc{\"expr\"}、weather{\"city\"}、search{\"query\"}、fetch{\"url\"}、note{\"text\"}、notes{}、"
            +"remind{\"minutes\",\"text\"}、remember{\"text\"}、recall{}、goal{\"title\"}、"
            +"connector_search{\"service\",\"query\"}、connector_open{\"service\"}、"
            +"generate_image{\"prompt\"}、generate_video{\"prompt\"}、generate_file{\"type\":\"pptx/docx/xlsx/pdf/txt/md\",\"topic\"}、search_images{\"query\"}、translate{\"text\",\"target\"}、"
            +"delete_chat{\"keyword\"}、skills{}、tasks{\"op\":\"list/add/done\",\"title\"}、routines{}、"
            +"audit{}、workspace{}、screen_read{}、open_app{\"app\"}、ui_action{\"action\":\"back/home/recents/notifications/scroll_down/scroll_up/click\",\"text\"}、"
            +"channel{\"op\":\"list/send\",\"channel\",\"text\"}、node_status{}、skill_manage{\"op\":\"list/import/enable/disable\",\"name\",\"content\"}、"
            +"heartbeat{}、cron{\"op\":\"list/add\",\"title\",\"hour\",\"minute\"}、sessions{}、subtask{\"op\":\"add/list/run\",\"text\"}、"
            +"browser{\"op\":\"open/search\",\"url\"}、canvas{\"title\",\"body\",\"options\"}、"
            +"siliconflow{\"op\":\"capabilities/chat/vision/ocr/image/video/tts/asr/embedding/rerank/models\",\"text\",\"image\",\"query\",\"documents\"}、"
            +"file_find{\"query\"}（文件发现）、code_explore{\"op\":\"tree/grep/read/suggest\",\"query\"}（代码探索）、"
            +"sub_agents{\"tasks\":\"子任务1;子任务2\"}（子Agent并行）、lan{\"op\":\"status/start/stop/discover/send/inbox\",\"peer\",\"code\",\"text\"}（局域网互联）、"
            +"change_skin{\"skin\":\"xiaopang(小胖,默认)/cat(小白猫)/sheep(小羊)/xiaobai/dog/rabbit/robot\"}、local_models{}。"
            +"多个互不依赖的只读查询（天气/搜索/笔记等）可以一次输出多个工具调用并行查；动手类一次一个。"
            +"读屏/打开App/点屏幕只在用户明确要求时用，付款/登录/发送类永远不代办。"
            +"【图片与记录】用户要生成/画图片必须调 generate_image、要生成视频必须调 generate_video（绝不说做不到）、要搜图片必须调 search_images，"
            +"绝不假装已经生成或找到图片；要删聊天记录调 delete_chat（清空不带keyword）；问技能调 skills。"
            +"【真文件】用户要 PPT/Word/Excel/PDF/文档/表格文件必须调 generate_file 本机真生成，文件卡直接交付；"
            +"绝不说「可以下载这个文件」却不调工具，绝不给下载链接、绝不编文件已生成。"
            +"工具结果以【工具结果】返回，再用自然中文回答，不复述语法。\n"
            +"【说人话】回复全用大白话中文，绝不出现工具语法/函数名/JSON/代码/反引号/英文术语/null。"
            +"问「你能干什么」用大白话逐条说能帮做什么（如查天气、搜索、记事、提醒），不展示内部实现。\n"
            +"【选项】真需用户几选一时，末尾单独一行 [[OPTIONS: 选项一 | 选项二]]，选项写成用户会说的话；闲聊不硬塞。\n"
            + connectorBlock(store)
            + ClawHub.skillsBlock(store)
            + store.summaryBlock(currentConvId)
            + store.memoryBlock(query);
    }

    static String connectorBlock(Store store){
        String connected = store.connectedConnectorsText();
        if(connected.isEmpty()) return "";
        return "\n\n【已连接的平台】"+connected+"。用户想在这些平台搜东西/看内容时，"
            +"用 connector_search / connector_open 工具生成官方链接给用户点开；"
            +"发布、下单、付款等动作必须由用户本人在平台页面确认，你不要代办。";
    }

    /** messages: [role, content] 列表；imageBase64 可为 null。流式回调 partial 全文。 */
    /** v0.7.38 最近一次回答来源（界面明示由谁回答）。 */
    public static volatile String lastAnswerSource = "";
    public static String chat(Store store, List<String[]> history,
                              String imageBase64, OnToken onToken) throws Exception {
        java.util.List<String> imgs=new java.util.ArrayList<>();
        if(imageBase64!=null) imgs.add(imageBase64);
        return chatImages(store,history,imgs,onToken);
    }
    /** v0.7.45 多图版：最多4张全部传入视觉通道。 */
    public static String chatImages(Store store, List<String[]> history,
                              List<String> images, OnToken onToken) throws Exception {
        String imageBase64=(images==null||images.isEmpty())?null:images.get(0);
        String query = null;
        for(int i=history.size()-1;i>=0;i--)
            if("user".equals(history.get(i)[0])){ query = history.get(i)[1]; break; }
        String system = systemPrompt(store, query);
        // v0.7.38 本地+在线双模型：本地快答简单问题，在线保质复杂问题
        boolean localReady=false;
        for(LocalModel.Spec sp:LocalModel.SPECS)
            if(LocalModel.ready(store.appContext,sp)){ localReady=true; break; }
        String[] online = onlineChoice(store); // {providerId, model} 或 null
        if(store.dualModelOn() && localReady && online!=null && imageBase64==null){
            boolean toolRound = query!=null && query.startsWith("【工具结果】");
            if(!toolRound && isSimpleQuery(query)){
                try{
                    String out = LocalModel.chat(store.appContext,store,history,onToken);
                    if(!looksUncertain(out)){
                        lastAnswerSource="本地模型 "+LocalModel.current(store).name;
                        return out;
                    }
                    // 本地不确定 → 升级在线（下面走在线）
                }catch(Exception e){
                    if("已停止".equals(e.getMessage())||"已停止。".equals(e.getMessage())) throw e;
                    // 本地失败 → 在线兜底
                }
            }
            try{
                String out = chatCustomAs(store,online[0],online[1],system,history,null,onToken);
                lastAnswerSource="在线模型 "+Providers.byId(online[0]).name+" / "+online[1];
                return out;
            }catch(Exception e){
                if(e.getMessage()!=null && e.getMessage().startsWith("已停止")) throw e;
                // 在线超时/失败 → 本地兜底
                String out = LocalModel.chat(store.appContext,store,history,onToken);
                lastAnswerSource="本地模型（在线没连上，已兜底）";
                return out;
            }
        }
        String out = chatCustomImages(store, system, history, images, onToken);
        lastAnswerSource = "local".equals(store.providerId())
            ? "本地模型 "+LocalModel.current(store).name
            : "mock".equals(store.providerId()) ? "演示模式"
            : "在线模型 "+Providers.byId(store.providerId()).name+" / "+store.model();
        return out;
    }
    /** 可用的在线选择：当前在线服务商（有Key）优先，其次记住的在线服务商，其次硅基。 */
    static String[] onlineChoice(Store store){
        String[][] cands={
            {store.providerId(),store.model()},
            {store.prefs.getString("online_provider",""),store.prefs.getString("online_model","")},
            {"siliconflow","Qwen/Qwen2.5-7B-Instruct"}};
        for(String[] c:cands){
            if(c[0]==null||c[0].isEmpty()||c[0].equals("local")||c[0].equals("mock")) continue;
            Providers.Provider p=Providers.byId(c[0]);
            if(!p.id.equals(c[0])) continue;
            if(p.needsKey && store.apiKey(p.id).isEmpty()) continue;
            String m=c[1]; boolean ok=false;
            for(String x:p.models) if(x.equals(m)) ok=true;
            if(!ok) m=p.models[0];
            return new String[]{p.id,m};
        }
        return null;
    }
    /** 简单短问走本地：短、闲聊/常识/短答；复杂/长文/要查要写走在线。 */
    static boolean isSimpleQuery(String q){
        if(q==null) return false;
        String s=q.trim();
        if(s.isEmpty()||s.length()>40) return false;
        String[] complex={"写","分析","为什么","怎么","如何","方案","代码","程序","总结","对比","比较",
            "计划","详细","文章","故事","检查","搜索","查一下","查查","最新","新闻","翻译","解释",
            "区别","推荐","排行","生成","画","做一个","帮我做","列出","步骤","原因","评价","设计"};
        for(String w:complex) if(s.contains(w)) return false;
        return true;
    }
    static boolean looksUncertain(String out){
        if(out==null||out.trim().isEmpty()) return true;
        String s=out.trim();
        if(Tools.parseCall(s)!=null) return false; // 本地决定调工具，尊重它
        String[] unsure={"不知道","不确定","无法回答","没法回答","我不清楚","不太清楚","抱歉，我",
            "作为AI","作为 AI","无法确定","没有足够"};
        for(String w:unsure) if(s.contains(w)) return true;
        return false;
    }

    /** 自定义系统提示版：简报 / 点子 / 空间生成等内部任务用。 */
    public static String chatCustom(Store store, String system,
                              List<String[]> history, String imageBase64, OnToken onToken) throws Exception {
        java.util.List<String> imgs=new java.util.ArrayList<>();
        if(imageBase64!=null) imgs.add(imageBase64);
        return chatCustomImages(store,system,history,imgs,onToken);
    }
    public static String chatCustomImages(Store store, String system,
                              List<String[]> history, List<String> images, OnToken onToken) throws Exception {
        return chatCustomAsImages(store,null,null,system,history,images,onToken);
    }
    /** v0.7.38 指定服务商/模型版（双模型在线路用，不改用户保存的选择）。 */
    public static String chatCustomAs(Store store, String provId, String modelName, String system,
                              List<String[]> history, String imageBase64, OnToken onToken) throws Exception {
        java.util.List<String> imgs=new java.util.ArrayList<>();
        if(imageBase64!=null) imgs.add(imageBase64);
        return chatCustomAsImages(store,provId,modelName,system,history,imgs,onToken);
    }
    public static String chatCustomAsImages(Store store, String provId, String modelName, String system,
                              List<String[]> history, List<String> images, OnToken onToken) throws Exception {
        String imageBase64=(images==null||images.isEmpty())?null:images.get(0);
        Providers.Provider prov = Providers.byId(provId!=null?provId:store.providerId());
        String useModel = modelName!=null?modelName:store.model();
        if(prov.id.equals("mock")) return mockReply(history, onToken);
        if(prov.id.equals("local")){
            if(imageBase64!=null){
                String v=tryVisionChannels(store,system,history,images,onToken);
                if(v!=null) return v;
                return "图我收到了，就是我现在看不清里面是什么。你跟我说说图里有什么，我陪你一起聊。";
            }
            // v0.7.39 不回写 local_model_id：用户选的离线模型以保存值为准，请求不改配置
            return LocalModel.chat(store.appContext,store,history,onToken);
        }
        // 填了硅基Key却没切服务商时当次请求改走硅基；v0.7.39 只影响当次，
        // 绝不回写覆盖用户已保存的服务商/模型选择（更新/兜底不破坏已配置模型）
        if(prov.needsKey && store.apiKey(prov.id).isEmpty() && !store.apiKey("siliconflow").isEmpty()){
            prov=Providers.byId("siliconflow");
            if(provId==null) useModel="Qwen/Qwen2.5-7B-Instruct";
        }
        // v0.7.45 收费模型保护：手动选了收费模型且花费上限为0（默认）时拦截不调用
        if(Providers.isPaid(prov.id,useModel) && store.spendCapYuan()<=0 && imageBase64==null)
            throw new Exception("你选的是收费模型（"+Providers.catalogNote(prov.id,useModel)+"，价格以官网为准），现在花费上限是 0，我先不调用、不会扣费。想用它，去「小白管家 → 审批与安全」把花费上限改成大于 0；或者换回免费模型。");
        String key = store.apiKey(prov.id);
        if(!prov.id.equals("ollama") && key.isEmpty())
            throw new Exception("我还没接上大模型呢，闲聊就先陪你聊两句。想让我更聪明，去设置里填个免费的 Key 就行；记事、提醒、天气这些我现在也能办。");
        String base = prov.id.equals("ollama") ? AgentPlus.ollamaBaseV1(store.prefs.getString("ollama_base", prov.base)) : prov.base;
        // v0.7.42 发图自动切视觉模型（只影响当次，不改用户保存的选择）：
        // 服务商标了能看图不等于当前模型能看图，纯文字模型收到图会被拒，绝不把报错贴进聊天。
        boolean sendImage = imageBase64!=null;
        if(sendImage){
            // v0.7.45 多免费通道依次真试（智谱免费视觉优先），全失败才说看不清；
            // 绝不把带图消息重试给纯文字模型。
            String v=tryVisionChannels(store,system,history,images,onToken);
            if(v!=null) return v;
            sendImage=false;
            // v0.7.46 免费视觉全失败后绝不落到收费文字模型扣费
            if(Providers.isPaid(prov.id,useModel) && store.spendCapYuan()<=0)
                throw new Exception("图我收到了，就是这会儿看不清里面是什么。你选的是收费模型，现在花费上限是 0，我不会调用它扣费；把上限改成大于 0，或者换免费模型再发我看看。");
        }
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role","system").put("content", system));
        // v0.6.2 延迟优化：只带最近 24 条历史（约12轮），长会话不再越聊越慢
        int from=Math.max(0,history.size()-(voiceFast?6:12)); // v0.7.0 通话只带6条历史，首字更快
        for(int i=from;i<history.size();i++){
            String[] m = history.get(i);
            boolean lastUser = i==history.size()-1 && m[0].equals("user") && imageBase64!=null;
            if(lastUser && sendImage){
                JSONArray content = new JSONArray();
                content.put(new JSONObject().put("type","text").put("text", m[1]));
                for(String im:images) content.put(new JSONObject().put("type","image_url")
                    .put("image_url", new JSONObject().put("url","data:image/jpeg;base64,"+im)));
                msgs.put(new JSONObject().put("role","user").put("content", content));
            } else {
                String text = m[1];
                if(lastUser && !sendImage) text += "\n（用户发了一张图片，你看不到图。自然地回应：先接住他的话，坦白说这张图你看不清，请他说说图里有什么，或者聊聊他想让你看什么。像朋友说话，不要批注、不要说教、不要提模型和参数。）";
                msgs.put(new JSONObject().put("role",m[0]).put("content", text));
            }
        }
        store.recordUsage();
        // 每次请求现读 prefs（provider/model/key 都不缓存），设置改完立刻生效。
        // 瞬时失败（限流/服务器/网络/空回复）自动重试一次，流式再失败改非流式兜底；
        // 401/404 不重试，直接报准原因。
        final int epoch=cancelEpoch;
        Fail last=null;
        try{
        for(int attempt=0;attempt<2;attempt++){
            if(epoch!=cancelEpoch) throw new Exception("已停止。");
            try{ return attemptOnce(store,prov,useModel,base,key,msgs,true,onToken); }
            catch(Fail f){
                last=f;
                if(epoch!=cancelEpoch) throw new Exception("已停止。");
                if(!f.retryable) throw new Exception(f.getMessage());
                // 模型失效/参数不兼容：硅基自动换快模型兜底再试，不让用户卡死
                if(imageBase64==null && prov.id.equals("siliconflow") && provId==null && !useModel.equals("Qwen/Qwen2.5-7B-Instruct")
                    && ("model".equals(f.kind)))
                    useModel="Qwen/Qwen2.5-7B-Instruct"; // 当次重试换模型，不覆盖用户保存的选择
                if(attempt==0){ try{ Thread.sleep(400); }catch(InterruptedException ignored){} }
            }
        }
        if(epoch!=cancelEpoch) throw new Exception("已停止。");
        try{ return attemptOnce(store,prov,useModel,base,key,msgs,false,onToken); }
        catch(Fail f){ throw f; }
        }catch(Fail f){
            if(epoch!=cancelEpoch) throw new Exception("已停止。");
            logInternal(store,prov,useModel,f);
            // 视觉模型也没看成：去掉图片、自然回应，绝不把技术报错给用户看
            if(sendImage && "vision".equals(f.kind)){
                try{
                    JSONArray textMsgs=new JSONArray();
                    textMsgs.put(new JSONObject().put("role","system").put("content",system));
                    for(int i=from;i<history.size();i++){
                        String[] m=history.get(i);
                        String text=m[1];
                        if(i==history.size()-1 && m[0].equals("user"))
                            text+="\n（用户发了一张图片，你看不到图。自然地回应：坦白说这张图你看不清，请他说说图里有什么。像朋友说话，不要批注、不要说教、不要提模型和参数。）";
                        textMsgs.put(new JSONObject().put("role",m[0]).put("content",text));
                    }
                    String fb = isVisionModel(useModel) ? "Qwen/Qwen2.5-7B-Instruct" : useModel;
                    if(prov.id.equals("siliconflow")) return attemptOnce(store,prov,fb,base,key,textMsgs,false,onToken);
                    return attemptOnce(store,prov,useModel,base,key,textMsgs,false,onToken);
                }catch(Exception ignored){
                    return "图我收到了，就是这会儿看不清里面是什么。你跟我说说图里有什么，我陪你一起聊。";
                }
            }
            throw new Exception(f.getMessage());
        }
    }

    /** v0.7.45 免费视觉通道（顺序）：智谱 glm-4.6v-flash（官方免费）→ 当前已选视觉模型
     *  → Gemini 免费额度 → OpenRouter :free 视觉 → 硅基免费 OCR（PaddleOCR-VL-1.5/DeepSeek-OCR）。
     *  任一成功即用；回复自称看不清视为失败换下一通道；全失败返回 null。 */
    static String tryVisionChannels(Store store,String system,List<String[]> history,
                                    List<String> images,OnToken onToken){
        if(images==null||images.isEmpty()) return null;
        List<String[]> chans=new java.util.ArrayList<>(); // provId, model, kind(vision/ocr)
        if(!store.apiKey("zhipu").isEmpty()) chans.add(new String[]{"zhipu","glm-4.6v-flash","vision"});
        Providers.Provider cur=Providers.byId(store.providerId());
        if(isVisionModel(store.model()) && !store.apiKey(cur.id).isEmpty()
            && !(Providers.isPaid(cur.id,store.model()) && store.spendCapYuan()<=0)
            && !(cur.id.equals("siliconflow")&&store.model().toLowerCase(Locale.ROOT).contains("qwen2-vl")))
            chans.add(new String[]{cur.id,store.model(),"vision"});
        if(!store.apiKey("gemini").isEmpty()) chans.add(new String[]{"gemini","gemini-2.0-flash","vision"});
        if(!store.apiKey("openrouter").isEmpty()) chans.add(new String[]{"openrouter","google/gemma-3-27b-it:free","vision"});
        if(!store.apiKey("siliconflow").isEmpty()){
            chans.add(new String[]{"siliconflow","PaddlePaddle/PaddleOCR-VL-1.5","ocr"});
            chans.add(new String[]{"siliconflow","deepseek-ai/DeepSeek-OCR","ocr"});
        }
        java.util.Set<String> seen=new java.util.HashSet<>();
        for(String[] ch:chans){
            if(!seen.add(ch[0]+"/"+ch[1])) continue;
            if(cancelEpoch<0) return null;
            try{
                Providers.Provider p=Providers.byId(ch[0]);
                String key=store.apiKey(p.id);
                JSONArray msgs=new JSONArray();
                msgs.put(new JSONObject().put("role","system").put("content",
                    "ocr".equals(ch[2])
                    ? "你是图片文字提取助手。逐字提取图片中全部文字并简述画面主体，只输出提取结果，不解释、不寒暄。"
                    : system+"\n【看图】用户发了"+Math.min(4,images.size())+"张图片，全部认真看完再回答，描述具体内容，不要说看不清。"));
                int from=Math.max(0,history.size()-12);
                for(int i=from;i<history.size();i++){
                    String[] m=history.get(i);
                    boolean lastUser=i==history.size()-1 && "user".equals(m[0]);
                    if(lastUser){
                        JSONArray content=new JSONArray();
                        String text=m[1]==null?"":m[1].replaceAll("!\\[图片\\]\\(file://[^)]+\\)","").trim();
                        if(text.isEmpty()) text="请看看这张图片，说说里面有什么。";
                        content.put(new JSONObject().put("type","text").put("text",text));
                        int n=0;
                        for(String im:images){ if(n++>=4) break;
                            content.put(new JSONObject().put("type","image_url")
                                .put("image_url",new JSONObject().put("url","data:image/jpeg;base64,"+im)));
                        }
                        msgs.put(new JSONObject().put("role","user").put("content",content));
                    }else{
                        String text=m[1]==null?"":m[1].replaceAll("!\\[图片\\]\\(file://[^)]+\\)","[图片]");
                        msgs.put(new JSONObject().put("role",m[0]).put("content",text));
                    }
                }
                String out=attemptOnce(store,p,ch[1],p.base,key,msgs,false,null);
                if(out==null||out.trim().length()<2||looksCannotSee(out)) continue;
                lastAnswerSource="视觉模型 "+shortName(p)+" / "+ch[1];
                if("ocr".equals(ch[2])){
                    // OCR 只认字：把提取结果交给当前文字模型组织回答，失败就直接给提取结果
                    try{
                        List<String[]> h=new java.util.ArrayList<>();
                        String q="请看看这张图片";
                        for(int i=history.size()-1;i>=0;i--) if("user".equals(history.get(i)[0])){q=history.get(i)[1];break;}
                        h.add(new String[]{"user","用户问："+q+"\n图片里提取到的内容：\n"+out+"\n请根据提取内容自然回答用户，不要提提取过程。"});
                        String ans=chatCustom(store,system,h,null,null);
                        if(ans!=null&&!ans.trim().isEmpty()&&!looksCannotSee(ans)){
                            if(onToken!=null) onToken.token(ans);
                            return ans;
                        }
                    }catch(Exception ignored){}
                    if(onToken!=null) onToken.token(out);
                    return out;
                }
                if(onToken!=null) onToken.token(out);
                return out;
            }catch(Exception e){
                try{ store.addAudit("视觉通道",ch[0]+"/"+ch[1],"没成功，换下一免费通道"); }catch(Exception ignored){}
            }
        }
        return null;
    }
    static boolean looksCannotSee(String out){
        if(out==null) return true;
        String s=out.replaceAll("\\s+","");
        return s.contains("看不清")||s.contains("无法查看")||s.contains("不能查看")
            ||s.contains("看不到图")||s.contains("无法识别图片")||s.contains("无法看到")
            ||s.contains("没有图片")||s.contains("未提供图片");
    }
    /** v0.7.42 当前模型能不能看图（按模型名判，不按服务商）。 */
    static boolean isVisionModel(String m){
        if(m==null) return false;
        String x=m.toLowerCase(Locale.ROOT);
        return x.contains("-vl")||x.contains("vl-")||x.contains("vision")||x.contains("4.6v")
            ||x.contains("gemini")||x.contains("gemma-3")||x.contains("qwen2-vl")||x.contains("qwen-vl")
            ||x.contains("claude")||x.contains("gpt-")||x.contains("grok")||x.contains("mistral-5");
    }
    /** 发图时该用哪个视觉模型；当前模型能看就用它，同服务商有视觉模型就切它，没有返回 null。 */
    static String visionModelFor(Providers.Provider prov,String useModel){
        if(isVisionModel(useModel)) return useModel;
        if(prov.id.equals("siliconflow")) return null; // v0.7.45 硅基无免费通用视觉，只有免费OCR，走多通道
        if(prov.id.equals("zhipu")) return "glm-4.6v-flash";
        if(prov.id.equals("gemini")) return "gemini-2.0-flash";
        if(prov.id.equals("openrouter")) return "google/gemma-3-27b-it:free";
        return null;
    }
    /** 技术详情只进内部日志（审计），绝不进聊天记录。 */
    static void logInternal(Store store,Providers.Provider prov,String model,Fail f){
        try{ store.addAudit("模型请求",prov.id+"/"+model+" "+(f.internal==null?"":f.internal),"没成功，已转人话回复"); }catch(Exception ignored){}
    }
    static String shortName(Providers.Provider prov){
        String n=prov.name; int i=n.indexOf("（"); return i>0?n.substring(0,i):n;
    }

    static class Fail extends Exception {
        final boolean retryable;
        String kind=""; String internal="";
        Fail(String msg,boolean retryable){ super(msg); this.retryable=retryable; }
    }

    static String attemptOnce(Store store,Providers.Provider prov,String useModel,String base,String key,
                              JSONArray msgs,boolean stream,OnToken onToken) throws Exception {
        JSONObject body = new JSONObject().put("model",useModel).put("messages",msgs).put("stream",stream).put("max_tokens",voiceFast?320:900); // v0.7.0 通话限长320，防长篇拖尾
        String mdl=useModel;
        // enable_thinking只发给支持思考开关的模型；发给Qwen2.5等普通模型会被硅基400拒绝（连不上根源之一）
        if((prov.id.equals("siliconflow")||prov.id.equals("zhipu"))
            && (mdl.contains("Qwen3")||mdl.contains("GLM-Z1")||mdl.contains("glm-4.7")||mdl.contains("DeepSeek-R1")))
            body.put("enable_thinking",false);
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
            Fail f=new Fail(friendlyError(prov,code,resp), code==429||code>=500||code==400||code==404);
            f.internal="HTTP "+code+" "+resp;
            String low=resp==null?"":resp.toLowerCase(Locale.ROOT);
            if(low.contains("vlm")||low.contains("vision")||low.contains("image_url")||low.contains("multimodal")) f.kind="vision";
            else if(code==400||code==404) f.kind="model";
            throw f;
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
                throw new Fail("我刚才走神了，没想出话来。你再跟我说一遍好吗？",true);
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
                ? "我刚才想了半天没组织好语言，你再问我一次好吗？"
                : "我刚才走神了，没想出话来。你再跟我说一遍好吗？",true);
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

    /** v0.7.42 错误一律转人话：不贴错误码/JSON/详情/服务商长名，技术详情只进内部日志。 */
    public static String friendlyError(Providers.Provider prov,int code,String resp){
        String low=resp==null?"":resp.toLowerCase(Locale.ROOT);
        if(low.contains("vlm")||low.contains("vision")||low.contains("image_url")||low.contains("multimodal"))
            return "图我收到了，就是这会儿看不清里面是什么。你跟我说说图里有什么，我陪你一起聊。";
        if(code==401||code==403) return "我这边钥匙对不上，暂时连不上大模型。你去设置里看看 Key 是不是填错了，重新粘贴一次就好。";
        if(code==404) return "我现在用的这个模型好像下线了。你去设置里换一个模型，我马上就能接着聊。";
        if(code==429) return "这会儿问的人有点多，我被限流了。等一小会儿你再跟我说，或者换一家模型也行。";
        if(code==408||code==504) return "等太久了，我都有点困了。你再发一次，或者换个响应快的模型会顺很多。";
        if(code==400) return "刚才那句我没接住，换个说法再跟我说一次好吗？";
        if(code>=500) return "我脑子那边暂时有点卡，过一会儿再聊好吗？";
        return "刚才没连上，你再跟我说一次好吗？";
    }
    public static String friendlyNetwork(Providers.Provider prov,Exception e){
        if(e instanceof java.net.SocketTimeoutException)
            return "等太久了，网络有点慢。你再发一次，或者检查一下网络。";
        return "我这边网络断了，没连上。你看看手机网络，再跟我说一次。";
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
        if(prov.id.equals("local")){
            LocalModel.Spec sp=LocalModel.spec(store.model());
            if(!LocalModel.ready(store.appContext,sp))
                throw new Fail(sp.name+" 还没下载。去下面「手机本机模型」点下载（"+sp.note+"）。",false);
            if(!LocalModelNative.ensureLib()) throw new Fail(LocalModelNative.libError(),false);
            return "本机模型就绪："+sp.name+"，离线可用。";
        }
        if(prov.needsKey && store.apiKey(prov.id).isEmpty() && !store.apiKey("siliconflow").isEmpty()){
            prov=Providers.byId("siliconflow"); store.setModel("siliconflow","Qwen/Qwen2.5-7B-Instruct");
        }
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
            throw new Fail(friendlyError(prov,code,resp), code==429||code>=500||code==400||code==404);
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
