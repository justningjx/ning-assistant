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
}
