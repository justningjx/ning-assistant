package com.justningjx.ningassistant;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** 本地存储：伙伴 / 长期记忆 / 目标 / 笔记 / 设置，全部存在手机本地。 */
public class Store {
    public final SharedPreferences prefs;
    public Store(Context c){ prefs = c.getSharedPreferences("ning", Context.MODE_PRIVATE); }

    // ---- 伙伴 ----
    public List<Providers.Partner> loadPartners(){
        List<Providers.Partner> list = new ArrayList<>();
        String raw = prefs.getString("partners", null);
        if(raw != null){
            try{ JSONArray a=new JSONArray(raw);
                for(int i=0;i<a.length();i++) list.add(Providers.Partner.fromJson(a.getJSONObject(i)));
                if(!list.isEmpty()) return list;
            }catch(Exception ignored){}
        }
        list.addAll(Arrays.asList(
            new Providers.Partner("小宁","🌟","全能助手","温暖聪明，像朋友一样帮忙。先做事、后汇报；能自己查的先查，不把问题甩回给用户；回答简洁有用。","gemini","gemini-2.0-flash"),
            new Providers.Partner("策划师","🧭","任务规划","把大任务拆成清晰步骤，排出优先级，给出可执行计划。","groq","llama-3.3-70b-versatile"),
            new Providers.Partner("写手","✍️","文案写作","文笔好，擅长公众号、小红书、邮件和汇报，风格可盐可甜。","siliconflow","Qwen/Qwen2.5-7B-Instruct"),
            new Providers.Partner("审校","🔍","审查把关","挑错、查逻辑、给修改建议，建设性地不留情面。","openrouter","meta-llama/llama-3.3-70b-instruct:free"),
            new Providers.Partner("本地管家","🏠","离线助手","只用本地模型，注重隐私，回答稳重。","ollama","llama3.2")
        ));
        savePartners(list);
        return list;
    }
    public void savePartners(List<Providers.Partner> list){
        try{ JSONArray a=new JSONArray();
            for(Providers.Partner p:list) a.put(p.toJson());
            prefs.edit().putString("partners", a.toString()).apply();
        }catch(Exception ignored){}
    }
    public String apiKey(String providerId){ return prefs.getString("key_"+providerId,""); }
    public Providers.Partner defaultPartner(List<Providers.Partner> list){
        String id = prefs.getString("default_partner","");
        for(Providers.Partner p:list) if(p.id.equals(id)) return p;
        return list.isEmpty()?null:list.get(0);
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
                out.add(new MemoryItem(o.optString("id"),o.optString("text"),o.optLong("ts"))); }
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
        for(MemoryItem m:list) sb.append("- ").append(m.text).append("\n");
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
                out.add(new Goal(o.optString("id"),o.optString("title"),o.optString("notes"),o.optBoolean("done"),o.optLong("ts"))); }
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

    // ---- 笔记 ----
    public List<String> notes(){
        List<String> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("notes","[]"));
            for(int i=0;i<a.length();i++) out.add(a.optString(i));
        }catch(Exception ignored){}
        return out;
    }
    public void addNote(String text){
        List<String> list=notes(); list.add(text);
        prefs.edit().putString("notes",new JSONArray(list).toString()).apply();
    }

    // ---- 协作项目 ----
    public static class Contribution {
        public String partner, emoji, model, text;
        Contribution(String p,String e,String m,String t){partner=p;emoji=e;model=m;text=t;}
    }
    public static class Project {
        public String id, title, task, mode, status, finalText; public long ts;
        public List<String> partnerIds=new ArrayList<>();
        public List<Contribution> contributions=new ArrayList<>();
        Project(){ id=UUID.randomUUID().toString().substring(0,8); status="待开始"; finalText=""; ts=System.currentTimeMillis(); }
    }
    public List<Project> projects(){
        List<Project> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("projects","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i); Project pr=new Project();
                pr.id=o.optString("id",pr.id); pr.title=o.optString("title"); pr.task=o.optString("task");
                pr.mode=o.optString("mode","pipeline"); pr.status=o.optString("status","待开始");
                pr.finalText=o.optString("finalText"); pr.ts=o.optLong("ts");
                JSONArray ids=o.optJSONArray("partnerIds");
                if(ids!=null) for(int j=0;j<ids.length();j++) pr.partnerIds.add(ids.optString(j));
                JSONArray cs=o.optJSONArray("contributions");
                if(cs!=null) for(int j=0;j<cs.length();j++){ JSONObject c=cs.getJSONObject(j);
                    pr.contributions.add(new Contribution(c.optString("partner"),c.optString("emoji"),
                        c.optString("model"),c.optString("text"))); }
                out.add(pr); }
        }catch(Exception ignored){}
        return out;
    }
    public void saveProjects(List<Project> list){
        try{ JSONArray a=new JSONArray();
            for(Project pr:list){ JSONObject o=new JSONObject().put("id",pr.id).put("title",pr.title)
                .put("task",pr.task).put("mode",pr.mode).put("status",pr.status)
                .put("finalText",pr.finalText).put("ts",pr.ts)
                .put("partnerIds",new JSONArray(pr.partnerIds));
                JSONArray cs=new JSONArray();
                for(Contribution c:pr.contributions) cs.put(new JSONObject().put("partner",c.partner)
                    .put("emoji",c.emoji).put("model",c.model).put("text",c.text));
                o.put("contributions",cs); a.put(o); }
            prefs.edit().putString("projects",a.toString()).apply();
        }catch(Exception ignored){}
    }
    public void upsertProject(Project pr){
        List<Project> list=projects(); boolean found=false;
        for(int i=0;i<list.size();i++) if(list.get(i).id.equals(pr.id)){ list.set(i,pr); found=true; }
        if(!found) list.add(0,pr);
        saveProjects(list);
    }
    public void deleteProject(String id){
        List<Project> list=projects();
        for(int i=list.size()-1;i>=0;i--) if(list.get(i).id.equals(id)) list.remove(i);
        saveProjects(list);
    }

    // ---- 点子 ----
    public static class Idea {
        public String id, title, desc, status; public long ts;
        Idea(String t,String d){ id=UUID.randomUUID().toString().substring(0,8); title=t; desc=d;
            status="new"; ts=System.currentTimeMillis(); }
    }
    public List<Idea> ideas(){
        List<Idea> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("ideas","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                Idea it=new Idea(o.optString("title"),o.optString("desc"));
                it.id=o.optString("id",it.id); it.status=o.optString("status","new"); it.ts=o.optLong("ts");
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
            icon=i; title=t; body=b; ts=System.currentTimeMillis(); }
    }
    public List<FeedItem> feed(){
        List<FeedItem> out=new ArrayList<>();
        try{ JSONArray a=new JSONArray(prefs.getString("feed","[]"));
            for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i);
                FeedItem f=new FeedItem(o.optString("icon","📰"),o.optString("title"),o.optString("body"));
                f.id=o.optString("id",f.id); f.ts=o.optLong("ts"); out.add(f); }
        }catch(Exception ignored){}
        if(out.isEmpty()){
            out.add(new FeedItem("🌟","欢迎来到 Ning","这里是你的动态：晨间简报、协作项目完成、伙伴留言都会出现在这里。去「伙伴」页创建属于你的多个 Ning，让他们互相沟通、协作办公吧。"));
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

    // ---- 侧边栏排序 ----
    public List<String> sidebarOrder(){
        String raw=prefs.getString("sidebar_order","");
        List<String> out=new ArrayList<>();
        if(!raw.isEmpty()) for(String s:raw.split(",")) if(!s.isEmpty()) out.add(s);
        return out;
    }
    public void saveSidebarOrder(List<String> order){
        StringBuilder sb=new StringBuilder();
        for(String s:order){ if(sb.length()>0) sb.append(","); sb.append(s); }
        prefs.edit().putString("sidebar_order",sb.toString()).apply();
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
