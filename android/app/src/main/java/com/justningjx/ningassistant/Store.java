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
    public Store(Context c){ prefs = c.getSharedPreferences("ning", Context.MODE_PRIVATE); }

    // ---- 小白的模型（单助手，设置里选） ----
    public String providerId(){ return prefs.getString("provider","gemini"); }
    public String model(){
        String m = prefs.getString("model","");
        Providers.Provider prov=Providers.byId(providerId());
        boolean ok=false; for(String x:prov.models) if(x.equals(m)) ok=true;
        if(!ok) m = prov.models[0];
        return m;
    }
    public void setModel(String providerId,String model){
        prefs.edit().putString("provider",providerId).putString("model",model).commit();
    }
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
    /** 单个 Key 立即保存（commit 同步落盘），输入框失焦时调用，不依赖保存按钮。 */
    public boolean saveKey(String providerId,String raw){
        return prefs.edit().putString("key_"+providerId,cleanKey(raw)).commit();
    }
    public boolean saveOllamaBase(String raw){
        return prefs.edit().putString("ollama_base",raw==null?"":raw.trim()).commit();
    }
    // ---- 连接诊断：上次测试结果（只存结论与时间，不存 Key） ----
    public void recordTestResult(boolean ok,String msg){
        String time=new java.text.SimpleDateFormat("MM-dd HH:mm",java.util.Locale.CHINA)
            .format(new java.util.Date());
        String first=msg==null?"":msg.split("\n")[0];
        prefs.edit().putString("last_test",(ok?"成功":"失败")+" · "+time+" · "+first).commit();
    }
    public String lastTestText(){ return prefs.getString("last_test","还没测试过"); }
    /** 连接诊断一行：全部现读 prefs，保证与实际请求用的配置一致。 */
    public String diagnosticsText(){
        Providers.Provider p=Providers.byId(providerId());
        String tail=p.needsKey?maskedKey(apiKey(p.id)):"无需 Key";
        return "连接诊断："+p.name+" / "+model()+" / "+tail+"\n上次测试："+lastTestText();
    }
    /** 服务商+模型+全部 Key 一次原子保存（commit 同步落盘），避免只存一半。 */
    public boolean saveModelAndKeys(String providerId,String model,java.util.Map<String,String> keys){
        android.content.SharedPreferences.Editor ed=prefs.edit();
        ed.putString("provider",providerId).putString("model",model);
        for(java.util.Map.Entry<String,String> e:keys.entrySet()){
            if(e.getKey().equals("ollama_base")) ed.putString("ollama_base",e.getValue().trim());
            else ed.putString("key_"+e.getKey(),cleanKey(e.getValue()));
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


    // ---- 活动记录（点小白头像看的活动页）：任务标题/当前步骤/时间/是否完成，只存本机 ----
    public static class ActivityItem {
        public String id, title, step; public long ts; public boolean done;
        ActivityItem(String id,String t,String st,long ts,boolean d){this.id=id;title=t;step=st;this.ts=ts;done=d;}
    }
    public List<ActivityItem> activities(){
        List<ActivityItem> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("activities","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                out.add(new ActivityItem(JsonText.str(o,"id"),JsonText.str(o,"title"),
                    JsonText.str(o,"step"),o.optLong("ts"),o.optBoolean("done"))); }
        }catch(Exception ignored){}
        return out;
    }
    private void saveActivities(List<ActivityItem> list){
        try{ JSONArray a=new JSONArray();
            for(ActivityItem m:list) a.put(new JSONObject().put("id",m.id).put("title",m.title)
                .put("step",m.step).put("ts",m.ts).put("done",m.done));
            prefs.edit().putString("activities",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public String addActivity(String title,String step){
        List<ActivityItem> list=activities();
        String id=UUID.randomUUID().toString().substring(0,8);
        list.add(0,new ActivityItem(id,title==null?"":title,step==null?"":step,System.currentTimeMillis(),false));
        if(list.size()>100) list=new ArrayList<>(list.subList(0,100));
        saveActivities(list); return id;
    }
    public void updateActivity(String id,String step,boolean done){
        if(id==null) return;
        List<ActivityItem> list=activities();
        for(ActivityItem m:list) if(m.id.equals(id)){ if(step!=null) m.step=step; m.done=done; }
        saveActivities(list);
    }

    // ---- 人生大事记（自传往事，只存本机） ----
    public static class LifeStory {
        public String id, topic, stage, text; public long ts;
        LifeStory(String id,String topic,String stage,String text,long ts){
            this.id=id;this.topic=topic;this.stage=stage;this.text=text;this.ts=ts; }
    }
    public List<LifeStory> lifeStories(){
        List<LifeStory> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("life_stories","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                out.add(new LifeStory(JsonText.str(o,"id"),JsonText.str(o,"topic"),
                    JsonText.str(o,"stage"),JsonText.str(o,"text"),o.optLong("ts"))); }
        }catch(Exception ignored){}
        return out;
    }
    private void saveLifeStories(List<LifeStory> list){
        try{ JSONArray a=new JSONArray();
            for(LifeStory s:list) a.put(new JSONObject().put("id",s.id).put("topic",s.topic)
                .put("stage",s.stage).put("text",s.text).put("ts",s.ts));
            prefs.edit().putString("life_stories",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public LifeStory addLifeStory(String topic,String stage,String text){
        if(text==null || text.trim().isEmpty()) return null;
        List<LifeStory> list=lifeStories();
        LifeStory s=new LifeStory(UUID.randomUUID().toString().substring(0,8),
            topic==null?"童年记忆":topic,stage==null?"":stage,text.trim(),System.currentTimeMillis());
        list.add(s); saveLifeStories(list); return s;
    }
    public void deleteLifeStory(String id){
        List<LifeStory> list=lifeStories();
        for(int i=list.size()-1;i>=0;i--) if(list.get(i).id.equals(id)) list.remove(i);
        saveLifeStories(list);
    }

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
    public Conversation newSideChat(){
        Conversation c=new Conversation("side_"+UUID.randomUUID().toString().substring(0,8),"旁聊");
        List<Conversation> list=conversations(); list.add(0,c); saveConversations(list);
        return c;
    }
    public void upsertConversation(Conversation c){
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
}
