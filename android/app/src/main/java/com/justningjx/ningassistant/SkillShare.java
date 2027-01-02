package com.justningjx.ningassistant;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.7.34 双向批准的技能分享（主人规则）：
 * A 主动分享、B 主动索取两条流程，双批准缺一不可——
 * A 分享后 B 预览批准才导入启用，B 不批准绝不生效；
 * B 索取后 A 选技能批准才发出，A 不批准 B 什么也拿不到，之后 B 还要再批准导入。
 * 技能包只含技能文本（名称/说明/正文），不含 Key/私钥/记忆/配置；
 * 正文里疑似密钥的行在打包时剔除。远程任务仍不能绕过批准直接进化。
 * 传输走跨网中继（Relay 签名信封）或局域网（配对码+签名信封），全程审计。
 */
public class SkillShare {
    static final String OFFERS="skill_pending_offers";
    static final String REQUESTS="skill_pending_requests";

    public static class Offer {
        public String id,fromPub,fromLabel,reqId; public long ts;
        public List<ClawHub.SkillItem> skills=new ArrayList<>();
    }
    public static class Request {
        public String id,fromPub,fromLabel,note; public long ts;
    }

    static String newId(){ return "sk"+System.currentTimeMillis()+"-"+(int)(Math.random()*100000); }

    /** 打包前清洗：只留技能文本，剔除疑似 Key/私钥/密码的行，截断防超大包。 */
    public static String cleanBody(String body){
        if(body==null) return "";
        StringBuilder sb=new StringBuilder();
        for(String line:body.split("\\n")){
            if(line.matches("(?i).*(identity_seed|api[_ ]?key|secret|password|passwd|私钥|密钥\\s*[:：]|\\bsk-[A-Za-z0-9]{8,}|\\bpk-[A-Za-z0-9]{8,}|\\brc-[A-Za-z0-9]{8,}|Bearer\\s+\\S+|token\\s*[:：]\\s*\\S+).*"))
                sb.append("[分享时已移除疑似敏感行]\n");
            else sb.append(line).append("\n");
        }
        String s=sb.toString().trim();
        return s.substring(0,Math.min(4000,s.length()));
    }
    /** 技能包 JSON：只含 name/desc/body，绝不带 Key/私钥/记忆/配置。 */
    public static String offerBody(List<ClawHub.SkillItem> skills,String reqId){
        try{
            JSONArray a=new JSONArray();
            for(ClawHub.SkillItem s:skills)
                a.put(new JSONObject().put("name",s.name).put("desc",s.desc)
                    .put("body",cleanBody(s.body)));
            JSONObject o=new JSONObject().put("id",newId()).put("skills",a);
            if(reqId!=null&&!reqId.isEmpty()) o.put("reqId",reqId);
            return o.toString();
        }catch(Exception e){ return "{}"; }
    }
    public static String requestBody(String note){
        try{
            return new JSONObject().put("id",newId())
                .put("note",note==null?"":note).toString();
        }catch(Exception e){ return "{}"; }
    }

    // ---------- 发送（A 分享 / A 批准索取后发出 / B 发起索取） ----------
    /** 跨网中继发送技能包；调用前 UI 已让发送者确认收件人（备注名+尾号）。 */
    public static String sendOffer(Context ctx,Store store,Identity.Friend to,
                                   List<ClawHub.SkillItem> skills,String reqId){
        if(skills==null||skills.isEmpty()) return "没有选要分享的技能。";
        String r=Relay.send(ctx,store,to,"skill_offer",offerBody(skills,reqId));
        store.addAudit("分享技能","给 "+to.display()+" 分享 "+skills.size()+" 个技能"
            +(reqId!=null&&!reqId.isEmpty()?"（回应对方索取）":""),"已发出，待对方批准");
        return r+"\n技能包已发给 "+to.display()+"，对方预览并批准后才会导入启用，不批准不生效。";
    }
    public static String sendRequest(Context ctx,Store store,Identity.Friend to){
        String r=Relay.send(ctx,store,to,"skill_request",
            requestBody("我想拥有你的小白的能力，能把你的技能分享给我吗？"));
        store.addAudit("索取技能","向 "+to.display()+" 请求分享技能","已发出，待对方批准");
        return r+"\n已向 "+to.display()+" 发出技能请求。对方批准并选好技能发来后，你还要在「待批准区」预览批准，才能导入启用。";
    }
    /** 局域网发送（同一 WiFi）：配对码 + 签名信封，对方验签且须是好友才进待批准区。 */
    public static String sendLan(Context ctx,Store store,Identity.Friend to,
                                 String peerIp,String code,String type,String body){
        try{
            JSONObject env=new JSONObject();
            env.put("from",Identity.pubHex(store));
            env.put("name",Identity.myName(store));
            env.put("skin",XiaobaiView.skin(ctx));
            env.put("type",type); env.put("body",body);
            env.put("ts",System.currentTimeMillis());
            String canon=env.getString("from")+"|"+type+"|"+env.getLong("ts")+"|"+body;
            env.put("sig",Identity.sign(store,canon));
            JSONObject o=new JSONObject().put("code",code).put("envelope",env);
            String host=peerIp.trim().replaceAll("^https?://","").replaceAll("/.*$","");
            if(!host.contains(":")) host=host+":"+AgentPlus.LAN_PORT;
            HttpURLConnection c=(HttpURLConnection)new URL("http://"+host+"/skill").openConnection();
            c.setConnectTimeout(6000); c.setReadTimeout(10000); c.setDoOutput(true);
            c.setRequestMethod("POST"); c.setRequestProperty("Content-Type","application/json");
            try(OutputStream os=c.getOutputStream()){
                os.write(o.toString().getBytes(StandardCharsets.UTF_8)); }
            String r=new String(AgentPlus.readAll(c.getInputStream()),StandardCharsets.UTF_8);
            if(r.contains("\"ok\":true")){
                store.addAudit("局域网技能分享","给 "+to.display()+"（"+type+"）","已送达待批准区");
                return "已通过局域网发给 "+to.display()+"，对方在「待批准区」批准后才生效。";
            }
            return "对方没收下："+r+"（检查配对码、对方局域网互联是否开启、双方是否已加好友）";
        }catch(Exception e){
            return "局域网发送失败："+e.getMessage()+"。确认同一 WiFi、对方互联已开启；也可以改走跨网中继。";
        }
    }

    // ---------- 接收（Relay/AgentPlus 验签且确认好友后调用，只进待批准区，绝不直接生效） ----------
    public static synchronized String onReceive(Store store,String fromPub,String who,
                                                String type,String body){
        try{
            JSONObject o=new JSONObject(body);
            String id=JsonText.str(o,"id",newId());
            if("skill_offer".equals(type)){
                JSONArray arr=load(store,OFFERS);
                for(int i=0;i<arr.length();i++)
                    if(id.equals(JsonText.str(arr.getJSONObject(i),"id"))) return "重复技能包，已忽略";
                JSONArray sk=o.optJSONArray("skills");
                if(sk==null||sk.length()==0) return "空技能包，已忽略";
                JSONArray clean=new JSONArray();
                for(int i=0;i<Math.min(sk.length(),20);i++){
                    JSONObject s=sk.getJSONObject(i);
                    String name=JsonText.str(s,"name").trim();
                    if(name.isEmpty()) continue;
                    clean.put(new JSONObject().put("name",name)
                        .put("desc",JsonText.str(s,"desc"))
                        .put("body",cleanBody(JsonText.str(s,"body"))));
                }
                if(clean.length()==0) return "技能包无有效技能，已忽略";
                arr.put(new JSONObject().put("id",id).put("fromPub",fromPub)
                    .put("fromLabel",who).put("reqId",JsonText.str(o,"reqId"))
                    .put("skills",clean).put("ts",System.currentTimeMillis()));
                save(store,OFFERS,arr);
                store.addAudit("收到技能分享",who+" 分享 "+clean.length()+" 个技能","待批准，未生效");
                return "["+who+"] 分享了 "+clean.length()+" 个技能给你"
                    +"（在互联页「待批准区」预览，批准后才导入启用，不批准不生效）";
            }
            if("skill_request".equals(type)){
                JSONArray arr=load(store,REQUESTS);
                for(int i=0;i<arr.length();i++)
                    if(id.equals(JsonText.str(arr.getJSONObject(i),"id"))) return "重复技能请求，已忽略";
                arr.put(new JSONObject().put("id",id).put("fromPub",fromPub)
                    .put("fromLabel",who).put("note",JsonText.str(o,"note"))
                    .put("ts",System.currentTimeMillis()));
                save(store,REQUESTS,arr);
                store.addAudit("收到技能请求",who+" 想拥有你的小白的能力","待批准，未分享");
                return "["+who+"] 想拥有你的小白的能力，请求你分享技能"
                    +"（在互联页「待批准区」选技能批准，或拒绝；不批准对方什么也拿不到）";
            }
        }catch(Exception e){ return "技能分享消息解析失败，已忽略"; }
        return "";
    }

    static JSONArray load(Store store,String key){
        try{ return new JSONArray(store.prefs.getString(key,"[]")); }
        catch(Exception e){ return new JSONArray(); }
    }
    static void save(Store store,String key,JSONArray a){
        store.prefs.edit().putString(key,a.toString()).commit();
    }
    public static List<Offer> offers(Store store){
        List<Offer> out=new ArrayList<>();
        JSONArray a=load(store,OFFERS);
        for(int i=0;i<a.length();i++){
            try{
                JSONObject o=a.getJSONObject(i); Offer of=new Offer();
                of.id=JsonText.str(o,"id"); of.fromPub=JsonText.str(o,"fromPub");
                of.fromLabel=JsonText.str(o,"fromLabel"); of.reqId=JsonText.str(o,"reqId");
                of.ts=o.optLong("ts",0);
                JSONArray sk=o.optJSONArray("skills");
                if(sk!=null) for(int j=0;j<sk.length();j++){
                    JSONObject s=sk.getJSONObject(j);
                    ClawHub.SkillItem si=new ClawHub.SkillItem(
                        JsonText.str(s,"name"),JsonText.str(s,"desc"),
                        JsonText.str(s,"body"),false,false);
                    si.origin="friend"; si.from=of.fromLabel;
                    of.skills.add(si);
                }
                out.add(of);
            }catch(Exception ignored){}
        }
        return out;
    }
    public static List<Request> requests(Store store){
        List<Request> out=new ArrayList<>();
        JSONArray a=load(store,REQUESTS);
        for(int i=0;i<a.length();i++){
            try{
                JSONObject o=a.getJSONObject(i); Request r=new Request();
                r.id=JsonText.str(o,"id"); r.fromPub=JsonText.str(o,"fromPub");
                r.fromLabel=JsonText.str(o,"fromLabel"); r.note=JsonText.str(o,"note");
                r.ts=o.optLong("ts",0);
                out.add(r);
            }catch(Exception ignored){}
        }
        return out;
    }
    static void remove(Store store,String key,String id){
        JSONArray a=load(store,key),out=new JSONArray();
        for(int i=0;i<a.length();i++){
            try{ if(!id.equals(JsonText.str(a.getJSONObject(i),"id"))) out.put(a.get(i)); }
            catch(Exception ignored){}
        }
        save(store,key,out);
    }
    /** B 批准导入：技能标注来源好友，导入并启用；之后可逐个停用删除。 */
    public static String approveOffer(Store store,String id){
        for(Offer of:offers(store)) if(of.id.equals(id)){
            int n=0;
            for(ClawHub.SkillItem s:of.skills){
                String content;
                if(s.body==null||s.body.trim().isEmpty())
                    content="---\nname: "+s.name+"\ndescription: "+s.desc+"\n---\n# "+s.name+"\n"+s.desc;
                else if(s.body.trim().startsWith("---")) content=s.body;
                else content="---\nname: "+s.name+"\ndescription: "+s.desc+"\n---\n"+s.body;
                ClawHub.importSkill(store,content,"friend",false,of.fromLabel); // v0.7.58 导入默认不启用
                n++;
            }
            remove(store,OFFERS,id);
            store.addAudit("批准技能分享","导入 "+of.fromLabel+" 分享的 "+n+" 个技能","默认未启用，逐个确认再开");
            return "已导入 "+n+" 个技能（来自好友 "+of.fromLabel+"），默认未启用。"
                +"在「更新与自我进化」技能清单里逐个确认后再启用，也可删除。";
        }
        return "这份技能分享不在待批准区了（可能已处理）。";
    }
    public static String rejectOffer(Store store,String id){
        for(Offer of:offers(store)) if(of.id.equals(id)){
            remove(store,OFFERS,id);
            store.addAudit("拒绝技能分享","拒绝 "+of.fromLabel+" 分享的 "+of.skills.size()+" 个技能","已丢弃，未生效");
            return "已拒绝并丢弃 "+of.fromLabel+" 分享的技能，你的小白没有变化。";
        }
        return "这份技能分享不在待批准区了。";
    }
    public static String rejectRequest(Store store,String id){
        for(Request r:requests(store)) if(r.id.equals(id)){
            remove(store,REQUESTS,id);
            store.addAudit("拒绝技能请求","拒绝 "+r.fromLabel+" 的技能请求","未分享");
            return "已拒绝 "+r.fromLabel+" 的技能请求，什么都没分享出去。";
        }
        return "这份技能请求不在待批准区了。";
    }
    /** A 批准索取：选好技能发出后移除请求；B 收到后仍须自己批准导入（双批准）。 */
    public static void consumeRequest(Store store,String id,String toLabel,int count){
        remove(store,REQUESTS,id);
        store.addAudit("批准技能请求","向 "+toLabel+" 分享 "+count+" 个技能","已发出，待对方批准导入");
    }
    public static int pendingCount(Store store){
        return offers(store).size()+requests(store).size();
    }
}
