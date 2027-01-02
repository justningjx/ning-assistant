package com.justningjx.ningassistant;

import android.content.Context;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * v0.7.28 跨网互联：免费公共 MQTT 中继（多中继兜底，无 SLA、可能延迟/丢消息，
 * 大文件走局域网版）。消息端到端 Ed25519 签名验真；中继只转发，看不到私钥，
 * 但消息正文对中继可见（未加密），敏感内容请用局域网互联。
 * 话题 xiaobai/v1/<公钥指纹>，每只小白订阅自己的话题。
 */
public class Relay {
    public static final int MAX_FILE=256*1024;
    static volatile boolean listening=false;
    static volatile Socket listenSock;

    static String topic(String pubHex){ return "xiaobai/v1/"+Identity.fingerprint(pubHex); }

    // ---- MQTT 3.1.1 最小客户端（QoS0） ----
    static void writeLen(OutputStream os,int len) throws Exception {
        do{ int b=len%128; len/=128; if(len>0) b|=0x80; os.write(b); }while(len>0);
    }
    static void writeUtf(OutputStream os,String s) throws Exception {
        byte[] b=s.getBytes(StandardCharsets.UTF_8);
        os.write((b.length>>8)&0xff); os.write(b.length&0xff); os.write(b);
    }
    static void packet(OutputStream os,int type,byte[] payload) throws Exception {
        os.write(type); writeLen(os,payload.length); os.write(payload); os.flush();
    }
    static volatile boolean lastEncrypted=false;
    static Socket connect(String host,String clientId) throws Exception {
        // v0.7.58 安全整改：优先 TLS(8883) 加密连接，连不上才退回明文(1883)并明示
        try{ return connectPort(host,8883,true,clientId); }
        catch(Exception tlsErr){ return connectPort(host,1883,false,clientId); }
    }
    static Socket connectPort(String host,int port,boolean tls,String clientId) throws Exception {
        Socket s=tls?javax.net.ssl.SSLSocketFactory.getDefault().createSocket(host,port)
                    :new Socket(host,port);
        lastEncrypted=tls;
        s.setSoTimeout(15000);
        ByteArrayOutputStream p=new ByteArrayOutputStream();
        writeUtf(p,"MQTT"); p.write(4); p.write(2); p.write(0); p.write(60);
        writeUtf(p,clientId);
        packet(s.getOutputStream(),0x10,p.toByteArray());
        InputStream in=s.getInputStream();
        int t=in.read(); if(t!=0x20) throw new Exception("中继连接失败");
        int len=readLen(in); byte[] ack=new byte[len]; readFully(in,ack);
        if(len<2||ack[1]!=0) throw new Exception("中继拒绝连接（代码"+(len>=2?ack[1]:-1)+"）");
        return s;
    }
    static int readLen(InputStream in) throws Exception {
        int mult=1,len=0,b;
        do{ b=in.read(); if(b<0) throw new EOFException();
            len+=(b&0x7f)*mult; mult*=128; }while((b&0x80)!=0);
        return len;
    }
    static void readFully(InputStream in,byte[] buf) throws Exception {
        int off=0; while(off<buf.length){ int n=in.read(buf,off,buf.length-off);
            if(n<0) throw new EOFException(); off+=n; }
    }
    static void publish(Socket s,String topic,byte[] payload) throws Exception {
        ByteArrayOutputStream p=new ByteArrayOutputStream();
        writeUtf(p,topic); p.write(payload);
        packet(s.getOutputStream(),0x30,p.toByteArray());
    }
    /** v0.7.35 保留消息（retained）：broker 留住最后一条，离线用户上线订阅即收到。官方群发用。 */
    static void publishRetained(Socket s,String topic,byte[] payload) throws Exception {
        ByteArrayOutputStream p=new ByteArrayOutputStream();
        writeUtf(p,topic); p.write(payload);
        packet(s.getOutputStream(),0x31,p.toByteArray());
    }
    static void subscribe(Socket s,String topic) throws Exception {
        ByteArrayOutputStream p=new ByteArrayOutputStream();
        p.write(0); p.write(1); writeUtf(p,topic); p.write(0);
        packet(s.getOutputStream(),0x82,p.toByteArray());
    }

    /** 发送签名信封到好友话题；多中继兜底。 */
    public static String send(Context ctx,Store store,Identity.Friend to,String type,String body){
        try{
            JSONObject o=new JSONObject();
            o.put("from",Identity.pubHex(store));
            o.put("name",Identity.myName(store));
            o.put("skin",XiaobaiView.skin(ctx));
            o.put("type",type); o.put("body",body);
            o.put("ts",System.currentTimeMillis());
            String canon=o.getString("from")+"|"+type+"|"+o.getLong("ts")+"|"+body;
            o.put("sig",Identity.sign(store,canon));
            byte[] payload=o.toString().getBytes(StandardCharsets.UTF_8);
            String[] hosts={to.relay,Identity.RELAYS[0],Identity.RELAYS[1],Identity.RELAYS[2]};
            String lastErr="";
            java.util.Set<String> tried=new java.util.HashSet<>();
            for(String host:hosts){
                if(host==null||host.isEmpty()||!tried.add(host)) continue;
                try{
                    Socket s=connect(host,"xiaobai-"+Identity.myId(store)+"-"+System.currentTimeMillis()%100000);
                    publish(s,topic(to.pub),payload);
                    Thread.sleep(300);
                    try{ packet(s.getOutputStream(),0xE0,new byte[0]); }catch(Exception ignored){}
                    s.close();
                    store.addAudit("跨网发送","给 "+to.display()+"（"+type+"，经 "+host+"）","已发出");
                    return "已发出给 "+to.display()+"（经免费公共中继，对方打开小白在线时收到；对方离线可能收不到，重要消息请再确认）。";
                }catch(Exception e){ lastErr=e.getMessage(); }
            }
            return "没发出去：公共中继都连不上（"+lastErr+"）。检查网络，或两只小白在同一 WiFi 时用局域网互联。";
        }catch(Exception e){ return "发送失败："+e.getMessage(); }
    }
    public static String sendFile(Context ctx,Store store,Identity.Friend to,File f){
        try{
            if(f.length()>MAX_FILE)
                return "文件太大了（"+(f.length()/1024)+"KB）。跨网中继只传 256KB 以内小文件，大文件请用局域网互联（同一 WiFi）。";
            byte[] data=new byte[(int)f.length()];
            try(InputStream in=new FileInputStream(f)){ readFully(in,data); }
            JSONObject body=new JSONObject().put("name",f.getName())
                .put("data",Base64.encodeToString(data,Base64.NO_WRAP));
            return send(ctx,store,to,"file",body.toString());
        }catch(Exception e){ return "发文件失败："+e.getMessage(); }
    }
    /** 后台监听自己话题（前台/打开时）；收到验签后存收件箱。 */
    public static synchronized String startListen(final Context ctx,final Store store){
        if(listening) return "跨网互联已开启，正在听 "+Identity.relay(store)+"。";
        listening=true;
        Thread th=new Thread(new Runnable(){ public void run(){
            while(listening){
                try{
                    Socket s=connect(Identity.relay(store),
                        "xiaobai-"+Identity.myId(store)+"-listen");
                    listenSock=s; s.setSoTimeout(70000);
                    subscribe(s,topic(Identity.pubHex(store)));
                    InputStream in=s.getInputStream();
                    long lastPing=System.currentTimeMillis();
                    while(listening){
                        if(in.available()==0){
                            if(System.currentTimeMillis()-lastPing>50000){
                                packet(s.getOutputStream(),0xC0,new byte[0]);
                                lastPing=System.currentTimeMillis();
                            }
                            Thread.sleep(400); continue;
                        }
                        int t=in.read(); if(t<0) break;
                        int len=readLen(in); byte[] payload=new byte[len]; readFully(in,payload);
                        if((t&0xF0)==0x30) handle(ctx,store,payload);
                    }
                    s.close();
                }catch(Exception e){
                    if(!listening) break;
                    try{ Thread.sleep(8000); }catch(Exception ignored){}
                }
            }
        }},"xiaobai-relay");
        th.setDaemon(true); th.start();
        store.prefs.edit().putBoolean("relay_on",true).apply();
        return "跨网互联已开启（免费公共中继 "+Identity.relay(store)+"，优先 TLS 加密连接、连不上才明文兜底；消息有签名验真，但正文对中继可见，敏感内容请用局域网互联）。好友发来的消息/文件/任务会进收件箱；公共中继无 SLA，可能延迟或丢消息。";
    }
    public static synchronized String stopListen(Store store){
        listening=false;
        try{ if(listenSock!=null) listenSock.close(); }catch(Exception ignored){}
        store.prefs.edit().putBoolean("relay_on",false).apply();
        return "跨网互联已关闭。";
    }
    static void handle(Context ctx,Store store,byte[] payload){
        try{
            int tl=((payload[0]&0xff)<<8)|(payload[1]&0xff);
            String json=new String(payload,2+tl,payload.length-2-tl,StandardCharsets.UTF_8);
            JSONObject o=new JSONObject(json);
            String from=JsonText.str(o,"from"), type=JsonText.str(o,"type"),
                   body=JsonText.str(o,"body"), sig=JsonText.str(o,"sig");
            long ts=o.optLong("ts",0);
            String canon=from+"|"+type+"|"+ts+"|"+body;
            if(!Identity.verify(from,canon,sig)){
                store.addAudit("跨网收件","签名验真失败，已丢弃",Identity.tail(from));
                return;
            }
            // 黑名单：非好友只收好友请求，其余丢弃
            Identity.Friend friend=null;
            for(Identity.Friend f:Identity.friends(store)) if(f.pub.equals(from)) friend=f;
            String who=friend!=null?friend.display()
                :JsonText.str(o,"name","小白")+" "+Identity.tail(from);
            if(friend==null&&!"friend_req".equals(type)){
                store.addAudit("跨网收件","非好友消息已丢弃",who);
                return;
            }
            String entry;
            if("file".equals(type)){
                JSONObject fb=new JSONObject(body);
                String name=JsonText.str(fb,"name","收到文件.bin").replaceAll("[\\\\/]","_");
                byte[] data=Base64.decode(JsonText.str(fb,"data",""),Base64.DEFAULT);
                File dir=new File(ctx.getFilesDir(),"inbox"); dir.mkdirs();
                try(OutputStream os=new FileOutputStream(new File(dir,name))){ os.write(data); }
                entry="["+who+"] 发来文件 "+name+"（已存收件箱）";
            }else if("task".equals(type)){
                entry="["+who+"] 请你办事："+body+"（在互联页身份与好友互联里批准后执行）";
                store.prefs.edit().putString("relay_pending_task",
                    who+"\n"+body).apply();
            }else if("skill_offer".equals(type)||"skill_request".equals(type)){
                // v0.7.34 双批准技能分享：只进待批准区，绝不直接导入/生效
                entry=SkillShare.onReceive(store,from,who,type,body);
                if(entry==null||entry.isEmpty()) return;
            }else if("friend_req".equals(type)){
                entry="["+who+"] 想加你为好友（扫码后已发起，确认后互发消息）";
                String pf=store.prefs.getString("relay_pending_friends","");
                store.prefs.edit().putString("relay_pending_friends",(pf+"\n"+json).trim())
                    .putString("relay_pending_friend",json).apply();
            }else{
                entry="["+who+"] "+body;
            }
            String inbox=store.prefs.getString("relay_inbox","");
            String merged=(inbox+"\n"+entry).trim();
            if(merged.length()>8000) merged=merged.substring(merged.length()-8000);
            store.prefs.edit().putString("relay_inbox",merged).apply();
            // v0.7.49 好友请求/任务/文件进主聊天提醒
            if("friend_req".equals(type)||"task".equals(type)||"file".equals(type))
                store.addMainChatMessage("互联提醒："+entry+"（到互联页处理）");
            store.addAudit("跨网收件",entry.length()>60?entry.substring(0,60):entry,"已验签");
        }catch(Exception ignored){}
    }
    public static String inbox(Store store){
        String in=store.prefs.getString("relay_inbox","");
        return in.isEmpty()?"跨网收件箱是空的。开启跨网互联后，好友消息会到这里。"
            :"跨网收到的消息/文件/任务：\n"+in;
    }
}
