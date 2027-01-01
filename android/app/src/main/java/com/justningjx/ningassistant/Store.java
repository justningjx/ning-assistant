package com.justningjx.ningassistant;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 本地存储：模型选择 / 长期记忆 / 目标 / 笔记 / 点子 / 动态 / 旁聊 / 空间 / 资源库 / 连接器，全部存在手机本地。 */
public class Store {
    public final SharedPreferences prefs;
    public final Context appContext;
    public Store(Context c){
        appContext=c.getApplicationContext();
        prefs = c.getSharedPreferences("ning", Context.MODE_PRIVATE);
        preserveModelConfigOnUpgrade();
    }
    /**
     * v0.7.39 开发规范（主人指令）：版本更新绝不破坏用户已配置好的模型。
     * 在线服务商/Key/模型名、离线本地模型选择、双模型开关升级后完整保留，
     * 不能每更新一次就让用户重新配置一回。规则：
     * 1) prefs 键名永久稳定：provider/model/online_provider/online_model/
     *    key_<服务商>/ollama_base/local_model_id/dual_model，不得改名或换文件；
     * 2) 默认值只在键不存在时补齐，绝不覆盖已有值；
     * 3) 本地模型文件放 getFilesDir()/models 持久目录（见 LocalModel.dir），
     *    不放 cache，升级/清缓存都不丢；
     * 4) 自动兜底/自动切换只影响当次请求，绝不回写覆盖用户保存的选择；
     * 5) 空值保存不覆盖已有 Key/地址（删 Key 走显式删除入口）。
     */
    void preserveModelConfigOnUpgrade(){
        android.content.SharedPreferences.Editor ed=prefs.edit();
        boolean changed=false;
        if(!prefs.contains("provider")){ ed.putString("provider","siliconflow"); changed=true; }
        if(!prefs.contains("model")){
            Providers.Provider prov=Providers.byId(prefs.getString("provider","siliconflow"));
            ed.putString("model",prov.models[0]); changed=true;
        }
        if(!prefs.contains("dual_model")){ ed.putBoolean("dual_model",true); changed=true; }
        if(!prefs.contains("local_model_id")){
            // 已选本机模型就沿用其 id；否则默认主推，已下载的其他模型运行时自动兜底
            String sel="local".equals(prefs.getString("provider",""))
                ? prefs.getString("model","") : "";
            boolean valid=false;
            for(LocalModel.Spec sp:LocalModel.SPECS) if(sp.id.equals(sel)) valid=true;
            ed.putString("local_model_id",valid?sel:LocalModel.SPECS[0].id); changed=true;
        }
        if(!prefs.contains("online_provider")){
            String cur=prefs.getString("provider","");
            if(!cur.isEmpty() && !"local".equals(cur) && !"mock".equals(cur)){
                ed.putString("online_provider",cur);
                ed.putString("online_model",prefs.getString("model",""));
                changed=true;
            }
        }
        if(changed) ed.commit();
    }

    // ---- 小白的模型（单助手，设置里选） ----
    public String providerId(){ return prefs.getString("provider","siliconflow"); }
    public String model(){
        String m = prefs.getString("model","");
        Providers.Provider prov=Providers.byId(providerId());
        boolean ok=false; for(String x:prov.models) if(x.equals(m)) ok=true;
        if(!ok) m = prov.models[0];
        return m;
    }
    public void setModel(String providerId,String model){
        android.content.SharedPreferences.Editor ed=prefs.edit()
            .putString("provider",providerId).putString("model",model);
        // v0.7.38 双模型：记住在线服务商，切到本机模型也不丢在线配置
        if(!"local".equals(providerId)&&!"mock".equals(providerId))
            ed.putString("online_provider",providerId).putString("online_model",model);
        if("local".equals(providerId)) ed.putString("local_model_id",model);
        ed.commit();
    }
    /** v0.7.38 双模型开关（默认开，两者都具备时生效）。 */
    public boolean dualModelOn(){ return prefs.getBoolean("dual_model",true); }
    /** 清洗粘贴的 Key：去首尾/内部空白换行、误带的 Bearer 前缀与引号。 */
    public static String cleanKey(String raw){
        if(raw==null) return "";
        String k=raw.trim();
        if(k.length()>=2 && ((k.startsWith("\"")&&k.endsWith("\""))||(k.startsWith("'")&&k.endsWith("'"))))
            k=k.substring(1,k.length()-1).trim();
        if(k.regionMatches(true,0,"Bearer ",0,7)) k=k.substring(7);
        return k.replaceAll("\\s+","");
    }
    public static String maskedKey(String raw){
        String k=cleanKey(raw);
        if(k.isEmpty()) return "未保存";
        return "已保存 ••••"+k.substring(Math.max(0,k.length()-4));
    }
    public String apiKey(String providerId){ return cleanKey(prefs.getString("key_"+providerId,"")); }
    /** v0.7.18 是否已配置可用模型：演示模式/没填 Key 都算没配置，小白走本机兜底+友好引导，不装死。 */
    public boolean hasUsableModel(){
        Providers.Provider p=Providers.byId(providerId());
        if(p.id.equals("mock")) return false;
        if(!p.needsKey) return true; // Ollama/本机模型（用户自选）
        // v0.7.38 双模型：在线没 Key 但本机模型已下载，也算可用（本地兜底）
        for(LocalModel.Spec sp:LocalModel.SPECS) if(LocalModel.ready(appContext,sp)) return true;
        if(!apiKey(p.id).isEmpty()) return true;
        return !apiKey("siliconflow").isEmpty(); // 填了硅基 Key 会自动切换（ChatClient 已有逻辑）
    }
    /** 单个 Key 立即保存（commit 同步落盘），输入框失焦时调用，不依赖保存按钮。 */
    public boolean saveKey(String providerId,String raw){
        String k=cleanKey(raw);
        // v0.7.39 空值不覆盖已保存 Key（输入框被清空/未加载时保存不能把配置冲掉）
        if(k.isEmpty() && !apiKey(providerId).isEmpty()) return true;
        return prefs.edit().putString("key_"+providerId,k).commit();
    }
    public boolean saveOllamaBase(String raw){
        String v=raw==null?"":raw.trim();
        if(v.isEmpty() && !prefs.getString("ollama_base","").isEmpty()) return true;
        return prefs.edit().putString("ollama_base",v).commit();
    }
    // ---- 连接诊断：上次测试结果（只存结论与时间，不存 Key） ----
    public void recordTestResult(boolean ok,String msg){
        String time=new java.text.SimpleDateFormat("MM-dd HH:mm",java.util.Locale.CHINA)
            .format(new java.util.Date());
        String first=msg==null?"":msg.split("\n")[0];
        prefs.edit().putString("last_test",(ok?"成功":"失败")+" · "+time+" · "+first).commit();
    }
    /** 服务商+模型+全部 Key 一次原子保存（commit 同步落盘），避免只存一半。 */
    public boolean saveModelAndKeys(String providerId,String model,java.util.Map<String,String> keys){
        android.content.SharedPreferences.Editor ed=prefs.edit();
        ed.putString("provider",providerId).putString("model",model);
        if(!"local".equals(providerId)&&!"mock".equals(providerId))
            ed.putString("online_provider",providerId).putString("online_model",model);
        if("local".equals(providerId)) ed.putString("local_model_id",model);
        for(java.util.Map.Entry<String,String> e:keys.entrySet()){
            // v0.7.39 空值不覆盖已保存 Key/地址，保存全部配置不能冲掉旧配置
            if(e.getKey().equals("ollama_base")){
                if(!e.getValue().trim().isEmpty()) ed.putString("ollama_base",e.getValue().trim());
            } else if(!cleanKey(e.getValue()).isEmpty()){
                ed.putString("key_"+e.getKey(),cleanKey(e.getValue()));
            }
        }
        return ed.commit();
    }

    // ---- 本机用量统计（免费模型请求次数） ----
    public void recordUsage(){
        String today=new java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.CHINA)
            .format(new java.util.Date());
        int todayCount=today.equals(prefs.getString("usage_date",""))
            ? prefs.getInt("usage_today",0) : 0;
        prefs.edit().putString("usage_date",today)
            .putInt("usage_today",todayCount+1)
            .putInt("usage_total",prefs.getInt("usage_total",0)+1).apply();
    }
    public int usageToday(){
        String today=new java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.CHINA)
            .format(new java.util.Date());
        return today.equals(prefs.getString("usage_date","")) ? prefs.getInt("usage_today",0) : 0;
    }
    public int usageTotal(){ return prefs.getInt("usage_total",0); }

    // ---- 长期记忆 ----
    public static class MemoryItem {
        public String id, text; public long ts;
        MemoryItem(String id,String text,long ts){this.id=id;this.text=text;this.ts=ts;}
    }
    public List<MemoryItem> memories(){
        List<MemoryItem> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("memories","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                out.add(new MemoryItem(JsonText.str(o,"id"),JsonText.str(o,"text"),o.optLong("ts"))); }
        }catch(Exception ignored){}
        return out;
    }
    public void addMemory(String text){
        if(text==null || text.trim().isEmpty()) return;
        List<MemoryItem> list=memories();
        for(MemoryItem m:list) if(m.text.equals(text.trim())) return;
        list.add(new MemoryItem(UUID.randomUUID().toString().substring(0,8), text.trim(), System.currentTimeMillis()));
        saveMemories(list);
    }
    public void deleteMemory(String id){
        List<MemoryItem> list=memories();
        for(int i=list.size()-1;i>=0;i--) if(list.get(i).id.equals(id)) list.remove(i);
        saveMemories(list);
    }
    private void saveMemories(List<MemoryItem> list){
        try{ JSONArray a=new JSONArray();
            for(MemoryItem m:list) a.put(new JSONObject().put("id",m.id).put("text",m.text).put("ts",m.ts));
            prefs.edit().putString("memories",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public String memoryBlock(){
        List<MemoryItem> list=memories();
        if(list.isEmpty()) return "";
        StringBuilder sb=new StringBuilder("\n\n【你记住的用户信息（长期记忆，自然地用上，不要逐条复述）】\n");
        int n=0; // v0.6.2 延迟优化：记忆最多带 20 条进提示
        for(MemoryItem m:list){ if(++n>10) break; sb.append("- ").append(m.text).append("\n"); }
        return sb.toString();
    }

    // ---- 目标 ----
    public static class Goal {
        public String id, title, notes; public boolean done; public long ts;
        Goal(String id,String t,String n,boolean d,long ts){this.id=id;title=t;notes=n;done=d;this.ts=ts;}
    }
    public List<Goal> goals(){
        List<Goal> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("goals","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                out.add(new Goal(JsonText.str(o,"id"),JsonText.str(o,"title"),JsonText.str(o,"notes"),o.optBoolean("done"),o.optLong("ts"))); }
        }catch(Exception ignored){}
        return out;
    }
    public void saveGoals(List<Goal> list){
        try{ JSONArray a=new JSONArray();
            for(Goal g:list) a.put(new JSONObject().put("id",g.id).put("title",g.title)
                .put("notes",g.notes).put("done",g.done).put("ts",g.ts));
            prefs.edit().putString("goals",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public Goal addGoal(String title){
        List<Goal> list=goals();
        Goal g=new Goal(UUID.randomUUID().toString().substring(0,8),title,"",false,System.currentTimeMillis());
        list.add(g); saveGoals(list); return g;
    }

    // ---- 笔记（资源库的一部分） ----
    public List<String> notes(){
        List<String> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("notes","[]"));
            for(int i=0;i<a.length();i++) out.add(JsonText.str(a,i));
        }catch(Exception ignored){}
        return out;
    }
    public void addNote(String text){
        List<String> list=notes(); list.add(text);
        prefs.edit().putString("notes",new JSONArray(list).toString()).apply();
        addResource("note","笔记",text);
    }
    public void deleteNote(int idx){
        List<String> list=notes();
        if(idx>=0 && idx<list.size()) list.remove(idx);
        prefs.edit().putString("notes",new JSONArray(list).toString()).apply();
    }

    // ---- 点子 ----
    public static class Idea {
        public String id, title, desc, status; public long ts;
        Idea(String t,String d){ id=UUID.randomUUID().toString().substring(0,8); title=JsonText.clean(t); desc=JsonText.clean(d);
            status="new"; ts=System.currentTimeMillis(); }
    }
    public List<Idea> ideas(){
        List<Idea> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("ideas","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                Idea it=new Idea(JsonText.str(o,"title"),JsonText.str(o,"desc"));
                it.id=JsonText.str(o,"id",it.id); it.status=JsonText.str(o,"status","new"); it.ts=o.optLong("ts");
                out.add(it); }
        }catch(Exception ignored){}
        return out;
    }
    public void saveIdeas(List<Idea> list){
        try{ JSONArray a=new JSONArray();
            for(Idea it:list) a.put(new JSONObject().put("id",it.id).put("title",it.title)
                .put("desc",it.desc).put("status",it.status).put("ts",it.ts));
            prefs.edit().putString("ideas",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public void addIdea(String title,String desc){
        List<Idea> list=ideas(); list.add(0,new Idea(title,desc)); saveIdeas(list);
    }

    // ---- 动态 Feed ----
    public static class FeedItem {
        public String id, icon, title, body; public long ts;
        FeedItem(String i,String t,String b){ id=UUID.randomUUID().toString().substring(0,8);
            icon=i; title=JsonText.clean(t); body=JsonText.clean(b); ts=System.currentTimeMillis(); }
    }
    public List<FeedItem> feed(){
        List<FeedItem> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("feed","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                FeedItem f=new FeedItem(JsonText.str(o,"icon",""),JsonText.str(o,"title"),JsonText.str(o,"body"));
                f.id=JsonText.str(o,"id",f.id); f.ts=o.optLong("ts"); out.add(f); }
        }catch(Exception ignored){}
        if(out.isEmpty()){
            out.add(new FeedItem("","欢迎来到小白","这里是你的动态：晨间简报、小白的留言、点子进展都会出现在这里。点左上角打开侧边栏，或直接和小白聊天吧。"));
            saveFeed(out);
        }
        return out;
    }
    public void saveFeed(List<FeedItem> list){
        try{ JSONArray a=new JSONArray();
            for(FeedItem f:list) a.put(new JSONObject().put("id",f.id).put("icon",f.icon)
                .put("title",f.title).put("body",f.body).put("ts",f.ts));
            prefs.edit().putString("feed",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public void addFeed(String icon,String title,String body){
        List<FeedItem> list=feed(); list.add(0,new FeedItem(icon,title,body));
        if(list.size()>100) list=new ArrayList<>(list.subList(0,100));
        saveFeed(list);
    }

    // ---- 会话（主聊天 + 旁聊） ----
    public static class Conversation {
        public String id, title; public long ts;
        public List<String[]> messages=new ArrayList<>(); // [role, text]
        Conversation(String id,String title){ this.id=id; this.title=title; ts=System.currentTimeMillis(); }
    }
    public List<Conversation> conversations(){
        List<Conversation> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("conversations","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                Conversation c=new Conversation(JsonText.str(o,"id"),JsonText.str(o,"title","旁聊"));
                c.ts=o.optLong("ts");
                JSONArray ms=o.optJSONArray("messages");
                if(ms!=null) for(int j=0;j<ms.length();j++){
                    JSONArray pair=ms.getJSONArray(j);
                    c.messages.add(new String[]{JsonText.str(pair,0),JsonText.clean(JsonText.str(pair,1))});
                }
                out.add(c); }
        }catch(Exception ignored){}
        return out;
    }
    public void saveConversations(List<Conversation> list){
        try{ JSONArray a=new JSONArray();
            for(Conversation c:list){
                JSONArray ms=new JSONArray();
                for(String[] m:c.messages) ms.put(new JSONArray().put(m[0]).put(m[1]));
                a.put(new JSONObject().put("id",c.id).put("title",c.title).put("ts",c.ts).put("messages",ms));
            }
            prefs.edit().putString("conversations",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public Conversation conversation(String id){
        for(Conversation c:conversations()) if(c.id.equals(id)) return c;
        Conversation c=new Conversation(id, id.equals("main")?"主聊天":"旁聊");
        List<Conversation> list=conversations(); list.add(c); saveConversations(list);
        return c;
    }
    private static final Object CONV_LOCK=new Object();
    /** v0.7.44 主人定版：所有提醒只进主聊天，以小白消息出现，不在下方蹦 Toast 文字。
     *  后台/关 App 时由系统通知栏兜底，点开落主聊天，消息已在此。 */
    public void addMainChatMessage(String text){
        if(text==null||text.trim().isEmpty()) return;
        synchronized(CONV_LOCK){
            List<Conversation> list=conversations(); Conversation main=null;
            for(Conversation c:list) if(c.id.equals("main")) main=c;
            if(main==null){ main=new Conversation("main","主聊天"); list.add(main); }
            main.messages.add(new String[]{"assistant",JsonText.clean(text.trim())});
            main.ts=System.currentTimeMillis();
            saveConversations(list);
        }
    }
    public Conversation newSideChat(){
        Conversation c=new Conversation("side_"+UUID.randomUUID().toString().substring(0,8),"旁聊");
        List<Conversation> list=conversations(); list.add(0,c); saveConversations(list);
        return c;
    }
    public void upsertConversation(Conversation c){ synchronized(CONV_LOCK){ upsertConversationLocked(c); } }
    private void upsertConversationLocked(Conversation c){
        c.ts=System.currentTimeMillis();
        if(!c.id.equals("main") && (c.title.equals("旁聊") || c.title.isEmpty())){
            for(String[] m:c.messages) if(m[0].equals("user") && !m[1].trim().isEmpty()){
                String t=m[1].trim();
                c.title=t.length()>16?t.substring(0,16)+"…":t;
                break;
            }
        }
        List<Conversation> list=conversations(); boolean found=false;
        for(int i=0;i<list.size();i++) if(list.get(i).id.equals(c.id)){ list.set(i,c); found=true; }
        if(!found) list.add(0,c);
        saveConversations(list);
    }
    /** v0.7.17 删除聊天记录：清空某会话 / 按关键词删 / 删最后几条。返回删除条数。 */
    public int clearConversationMessages(String id){
        List<Conversation> list=conversations(); int n=0;
        for(Conversation c:list) if(c.id.equals(id)){ n=c.messages.size(); c.messages.clear(); }
        saveConversations(list); return n;
    }
    public int deleteMessagesMatching(String id,String keyword){
        if(keyword==null||keyword.trim().isEmpty()) return 0;
        List<Conversation> list=conversations(); int n=0;
        for(Conversation c:list) if(c.id.equals(id))
            for(int i=c.messages.size()-1;i>=0;i--)
                if(c.messages.get(i)[1].contains(keyword.trim())){ c.messages.remove(i); n++; }
        saveConversations(list); return n;
    }
    public int deleteLastMessages(String id,int count){
        List<Conversation> list=conversations(); int n=0;
        for(Conversation c:list) if(c.id.equals(id))
            while(n<count && !c.messages.isEmpty()){ c.messages.remove(c.messages.size()-1); n++; }
        saveConversations(list); return n;
    }
    public void deleteConversation(String id){
        List<Conversation> list=conversations();
        for(int i=list.size()-1;i>=0;i--) if(list.get(i).id.equals(id)) list.remove(i);
        saveConversations(list);
    }
    public List<Conversation> sideChats(){
        List<Conversation> out=new ArrayList<>();
        for(Conversation c:conversations()) if(!c.id.equals("main")) out.add(c);
        return out;
    }

    // ---- 空间 Spaces ----
    public static class Space {
        public String id, title, desc, file; public long ts;
        Space(String t,String d,String f){ id=UUID.randomUUID().toString().substring(0,8);
            title=t; desc=d; file=f; ts=System.currentTimeMillis(); }
    }
    public List<Space> spaces(){
        List<Space> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("spaces","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                Space s=new Space(JsonText.str(o,"title"),JsonText.str(o,"desc"),JsonText.str(o,"file"));
                s.id=JsonText.str(o,"id",s.id); s.ts=o.optLong("ts"); out.add(s); }
        }catch(Exception ignored){}
        return out;
    }
    public void saveSpaces(List<Space> list){
        try{ JSONArray a=new JSONArray();
            for(Space s:list) a.put(new JSONObject().put("id",s.id).put("title",s.title)
                .put("desc",s.desc).put("file",s.file).put("ts",s.ts));
            prefs.edit().putString("spaces",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public Space addSpace(String title,String desc,String file){
        Space s=new Space(title,desc,file);
        List<Space> list=spaces(); list.add(0,s); saveSpaces(list); return s;
    }
    public void deleteSpace(String id){
        List<Space> list=spaces();
        for(int i=list.size()-1;i>=0;i--) if(list.get(i).id.equals(id)) list.remove(i);
        saveSpaces(list);
    }

    // ---- 资源库 ----
    public static class Resource {
        public String id, type, title, body; public long ts;
        Resource(String type,String title,String body){
            id=UUID.randomUUID().toString().substring(0,8);
            this.type=type; this.title=title; this.body=body; ts=System.currentTimeMillis(); }
    }
    public List<Resource> resources(){
        List<Resource> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("resources","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                Resource r=new Resource(JsonText.str(o,"type","note"),JsonText.str(o,"title"),JsonText.str(o,"body"));
                r.id=JsonText.str(o,"id",r.id); r.ts=o.optLong("ts"); out.add(r); }
        }catch(Exception ignored){}
        return out;
    }
    public void saveResources(List<Resource> list){
        try{ JSONArray a=new JSONArray();
            for(Resource r:list) a.put(new JSONObject().put("id",r.id).put("type",r.type)
                .put("title",r.title).put("body",r.body).put("ts",r.ts));
            prefs.edit().putString("resources",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public void addResource(String type,String title,String body){
        if(body==null) body="";
        String t=title==null||title.trim().isEmpty()
            ? body.trim().substring(0,Math.min(24,body.trim().length())) : title.trim();
        List<Resource> list=resources();
        for(Resource r:list) if(r.type.equals(type) && r.body.equals(body)) return;
        list.add(0,new Resource(type,t,body));
        if(list.size()>200) list=new ArrayList<>(list.subList(0,200));
        saveResources(list);
    }
    public void deleteResource(String id){
        List<Resource> list=resources();
        for(int i=list.size()-1;i>=0;i--) if(list.get(i).id.equals(id)) list.remove(i);
        saveResources(list);
    }

    // ---- 侧边栏排序 ----
    public List<String> sidebarOrder(){
        String raw=prefs.getString("sidebar_order_v4","");
        List<String> out=new ArrayList<>();
        if(!raw.isEmpty()) for(String s:raw.split(",")) if(!s.isEmpty()) out.add(s);
        return out;
    }
    public void saveSidebarOrder(List<String> order){
        StringBuilder sb=new StringBuilder();
        for(String s:order){ if(sb.length()>0) sb.append(","); sb.append(s); }
        prefs.edit().putString("sidebar_order_v4",sb.toString()).apply();
    }

    // ---- 连接器状态 ----
    public boolean connectorConnected(String id){
        return prefs.getBoolean("connector_"+id,false);
    }
    public void setConnectorConnected(String id,boolean connected){
        prefs.edit().putBoolean("connector_"+id,connected)
            .putLong("connector_"+id+"_ts",System.currentTimeMillis()).apply();
    }
    public String connectedConnectorsText(){
        StringBuilder sb=new StringBuilder();
        for(Connectors.Service svc:Connectors.ALL)
            if(connectorConnected(svc.id)){
                if(sb.length()>0) sb.append("、");
                sb.append(svc.name);
            }
        return sb.toString();
    }

    // ================= v0.7.18 小白管家：审批/黑名单/花费上限/审计/任务/例行/摘要 =================
    // 借鉴思路（不抄代码）：Rakazo Ask/Auto/Never+黑白名单+花费上限+审计+历史压缩；
    // nanoMuse 长记忆可查看编辑、后台持续工作、审批路由；OpenMuse 任务清单/持续任务卡/文件工作区。
    public String approvalMode(){ return prefs.getString("approval_mode","ask"); }
    public void setApprovalMode(String mode){
        prefs.edit().putString("approval_mode",mode).commit();
        addAudit("审批模式","改为 "+AgentGuard.modeLabel(mode),"已保存");
    }
    public String blacklistText(){ return prefs.getString("agent_blacklist",""); }
    public void setBlacklistText(String t){
        prefs.edit().putString("agent_blacklist",t==null?"":t.trim()).commit();
        addAudit("黑名单","更新为："+(t==null?"":t.trim()),"已保存");
    }
    public List<String> blacklistWords(){
        List<String> out=new ArrayList<>();
        for(String w:blacklistText().split("[,，、;；\\s]+")) if(!w.trim().isEmpty()) out.add(w.trim());
        return out;
    }
    /** 花费上限（元），默认 0 = 零花费铁律。 */
    public int spendCapYuan(){ return prefs.getInt("spend_cap_yuan",0); }
    public void setSpendCapYuan(int v){
        prefs.edit().putInt("spend_cap_yuan",Math.max(0,v)).commit();
        addAudit("花费上限","设为 "+Math.max(0,v)+" 元","已保存");
    }

    // ---- 操作审计日志（本机，最多保留 300 条） ----
    public static class AuditItem {
        public String action, detail, result; public long ts;
        AuditItem(String a,String d,String r,long t){action=a;detail=d;result=r;ts=t;}
    }
    public synchronized void addAudit(String action,String detail,String result){
        try{
            JSONArray a=new JSONArray(prefs.getString("audit_log","[]"));
            JSONObject o=new JSONObject().put("a",action==null?"":action)
                .put("d",detail==null?"":detail).put("r",result==null?"":result)
                .put("ts",System.currentTimeMillis());
            JSONArray out=new JSONArray(); out.put(o);
            for(int i=0;i<a.length() && out.length()<300;i++) out.put(a.get(i));
            prefs.edit().putString("audit_log",out.toString()).apply();
        }catch(Exception ignored){}
    }
    public List<AuditItem> auditLog(){
        List<AuditItem> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("audit_log","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                out.add(new AuditItem(JsonText.str(o,"a"),JsonText.str(o,"d"),JsonText.str(o,"r"),o.optLong("ts"))); }
        }catch(Exception ignored){}
        return out;
    }
    public void clearAuditLog(){ prefs.edit().remove("audit_log").commit(); }

    // ---- 任务清单 / 持续任务卡 ----
    public static class TaskItem {
        public String id, title, detail, status; public long ts; // status: todo/doing/done
        TaskItem(String id,String t,String d,String st,long ts){this.id=id;title=t;detail=d;status=st;this.ts=ts;}
    }
    public List<TaskItem> tasks(){
        List<TaskItem> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("agent_tasks","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                out.add(new TaskItem(JsonText.str(o,"id"),JsonText.str(o,"title"),JsonText.str(o,"detail"),
                    JsonText.str(o,"status","todo"),o.optLong("ts"))); }
        }catch(Exception ignored){}
        return out;
    }
    public void saveTasks(List<TaskItem> list){
        try{ JSONArray a=new JSONArray();
            for(TaskItem t:list) a.put(new JSONObject().put("id",t.id).put("title",t.title)
                .put("detail",t.detail).put("status",t.status).put("ts",t.ts));
            prefs.edit().putString("agent_tasks",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public TaskItem addTask(String title,String detail){
        List<TaskItem> list=tasks();
        TaskItem t=new TaskItem(UUID.randomUUID().toString().substring(0,8),
            title==null?"":title.trim(),detail==null?"":detail.trim(),"todo",System.currentTimeMillis());
        list.add(0,t); saveTasks(list); addAudit("新建任务",t.title,"成功"); return t;
    }
    public void setTaskStatus(String id,String status){
        List<TaskItem> list=tasks();
        for(TaskItem t:list) if(t.id.equals(id)){ t.status=status; addAudit("任务状态",t.title,"改为 "+status); }
        saveTasks(list);
    }
    public void deleteTask(String id){
        List<TaskItem> list=tasks();
        for(int i=list.size()-1;i>=0;i--) if(list.get(i).id.equals(id)) list.remove(i);
        saveTasks(list);
    }

    // ---- 例行任务 / 定时例行（AlarmManager 每天触发，见 RoutineReceiver） ----
    public static class Routine {
        public String id, title, action; public int hour, minute; public boolean enabled; public long ts;
        Routine(String id,String t,String a,int h,int m,boolean e,long ts){
            this.id=id;title=t;action=a;hour=h;minute=m;enabled=e;this.ts=ts;}
        public String timeText(){ return String.format(java.util.Locale.CHINA,"%02d:%02d",hour,minute); }
        public String actionLabel(){
            if("briefing".equals(action)) return "生成简报";
            if("checklist".equals(action)) return "看任务清单";
            return "提醒我";
        }
    }
    public List<Routine> routines(){
        List<Routine> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("agent_routines","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                out.add(new Routine(JsonText.str(o,"id"),JsonText.str(o,"title"),
                    JsonText.str(o,"action","remind"),o.optInt("hour",8),o.optInt("minute",0),
                    o.optBoolean("enabled",true),o.optLong("ts"))); }
        }catch(Exception ignored){}
        return out;
    }
    public void saveRoutines(List<Routine> list){
        try{ JSONArray a=new JSONArray();
            for(Routine r:list) a.put(new JSONObject().put("id",r.id).put("title",r.title)
                .put("action",r.action).put("hour",r.hour).put("minute",r.minute)
                .put("enabled",r.enabled).put("ts",r.ts));
            prefs.edit().putString("agent_routines",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public Routine addRoutine(String title,String action,int hour,int minute){
        List<Routine> list=routines();
        Routine r=new Routine(UUID.randomUUID().toString().substring(0,8),
            title==null||title.trim().isEmpty()?"例行提醒":title.trim(),
            action==null?"remind":action,Math.max(0,Math.min(23,hour)),Math.max(0,Math.min(59,minute)),
            true,System.currentTimeMillis());
        list.add(r); saveRoutines(list);
        addAudit("新建例行",r.title+" 每天 "+r.timeText(),"成功");
        return r;
    }
    public void deleteRoutine(String id){
        List<Routine> list=routines();
        for(int i=list.size()-1;i>=0;i--) if(list.get(i).id.equals(id)) list.remove(i);
        saveRoutines(list);
    }

    // ---- 记忆可编辑（查看/修改/删除入口在小白管家与目标页） ----
    public void updateMemory(String id,String text){
        if(text==null||text.trim().isEmpty()) return;
        List<MemoryItem> list=memories();
        for(MemoryItem m:list) if(m.id.equals(id)){ m.text=text.trim(); m.ts=System.currentTimeMillis(); }
        saveMemories(list); addAudit("编辑记忆",text.trim(),"已保存");
    }
    public void updateNote(int idx,String text){
        List<String> list=notes();
        if(idx>=0 && idx<list.size() && text!=null && !text.trim().isEmpty()){
            list.set(idx,text.trim());
            prefs.edit().putString("notes",new JSONArray(list).toString()).apply();
        }
    }
    /** v0.7.18 记忆检索：按与当前问题的相关性（中文二元组重叠+整词命中）挑最相关的几条，
     *  不再无脑带前 10 条；没相关时带最近的。借鉴 nanoMuse/Rakazo「相关记忆召回」思路，本机实现。 */
    public List<MemoryItem> relevantMemories(String query,int limit){
        List<MemoryItem> all=memories();
        if(all.size()<=limit || query==null || query.trim().isEmpty())
            return all.size()<=limit?all:new ArrayList<>(all.subList(all.size()-limit,all.size()));
        String q=query.trim();
        java.util.Set<String> grams=new java.util.HashSet<>();
        for(int i=0;i+1<q.length();i++) grams.add(q.substring(i,i+2));
        final java.util.Map<String,Integer> score=new java.util.HashMap<>();
        for(MemoryItem m:all){
            int sc=0;
            for(String g:grams) if(m.text.contains(g)) sc+=2;
            if(q.length()>=2 && m.text.contains(q)) sc+=10;
            score.put(m.id,sc);
        }
        List<MemoryItem> sorted=new ArrayList<>(all);
        java.util.Collections.sort(sorted,new java.util.Comparator<MemoryItem>(){
            public int compare(MemoryItem a,MemoryItem b){
                int d=score.get(b.id)-score.get(a.id);
                return d!=0?d:(b.ts>a.ts?1:-1);
            }});
        List<MemoryItem> out=new ArrayList<>();
        for(MemoryItem m:sorted){ if(out.size()>=limit) break; if(score.get(m.id)>0) out.add(m); }
        if(out.isEmpty()) out.addAll(all.subList(all.size()-limit,all.size()));
        return out;
    }
    public String memoryBlock(String query){
        List<MemoryItem> list=relevantMemories(query,8);
        if(list.isEmpty()) return "";
        StringBuilder sb=new StringBuilder("\n\n【你记住的用户信息（长期记忆，自然地用上，不要逐条复述）】\n");
        for(MemoryItem m:list) sb.append("- ").append(m.text).append("\n");
        return sb.toString();
    }

    // ---- 长对话摘要压缩（借鉴 Rakazo history compaction 思路，本机抽取式、零花费） ----
    public String conversationSummary(String convId){
        return prefs.getString("conv_summary_"+convId,"");
    }
    /** 把较早的消息压成摘要存好，只保留最近 keep 条原文。返回被压缩条数（0=没压）。 */
    public int compressConversation(Conversation c,int keep){
        if(c==null || c.messages.size()<=keep+10) return 0;
        int cut=c.messages.size()-keep;
        StringBuilder sb=new StringBuilder();
        String prev=conversationSummary(c.id);
        if(!prev.isEmpty()) sb.append(prev).append("\n");
        int added=0;
        for(int i=0;i<cut;i++){
            String[] m=c.messages.get(i);
            String text=m[1]==null?"":m[1].trim();
            if(text.isEmpty() || text.startsWith("【工具结果】") || text.startsWith("【系统】")) continue;
            if(text.length()>90) text=text.substring(0,90)+"…";
            sb.append("user".equals(m[0])?"主人：":"小白：").append(text).append("\n");
            if(++added>=40) break;
        }
        String summary=sb.toString().trim();
        if(summary.length()>2400) summary="…"+summary.substring(summary.length()-2400);
        prefs.edit().putString("conv_summary_"+c.id,summary).commit();
        c.messages=new ArrayList<>(c.messages.subList(cut,c.messages.size()));
        upsertConversation(c);
        addAudit("对话压缩","会话 "+c.id+" 压缩了 "+cut+" 条旧消息","摘要已保存，保留最近 "+keep+" 条");
        return cut;
    }
    public String summaryBlock(String convId){
        String s=conversationSummary(convId);
        if(s.isEmpty()) return "";
        return "\n\n【更早对话的摘要（压缩保存的上下文，自然衔接，不要复述）】\n"+s+"\n";
    }

    // ---- 通知监听记录（只存来源+标题，本机） ----
    public void addNotificationNote(String app,String title){
        try{
            JSONArray a=new JSONArray(prefs.getString("notif_notes","[]"));
            JSONArray out=new JSONArray();
            out.put(new JSONObject().put("app",app==null?"":app).put("title",title==null?"":title)
                .put("ts",System.currentTimeMillis()));
            for(int i=0;i<a.length() && out.length()<50;i++) out.put(a.get(i));
            prefs.edit().putString("notif_notes",out.toString()).apply();
        }catch(Exception ignored){}
    }
    public List<String> notificationNotes(){
        List<String> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("notif_notes","[]"));
            java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("MM-dd HH:mm",java.util.Locale.CHINA);
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                out.add(f.format(new java.util.Date(o.optLong("ts")))+" · "
                    +JsonText.str(o,"app")+"："+JsonText.str(o,"title")); }
        }catch(Exception ignored){}
        return out;
    }
}
