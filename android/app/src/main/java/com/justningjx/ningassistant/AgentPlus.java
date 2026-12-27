package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Environment;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** v0.7.26 本地模型(Ollama)/子Agent并行/文件发现/代码探索/局域网互联/多形象绘制。零花费、本机优先。 */
public class AgentPlus {
    // ---------- Ollama ----------
    public static String ollamaRoot(String base){
        String b=(base==null?"":base.trim());
        if(b.isEmpty()) b="http://192.168.1.10:11434";
        if(!b.startsWith("http")) b="http://"+b;
        b=b.replaceAll("/+$","");
        if(b.endsWith("/v1")) b=b.substring(0,b.length()-3);
        return b;
    }
    public static String ollamaBaseV1(String base){ return ollamaRoot(base)+"/v1"; }
    public static List<String> ollamaModels(String base) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(ollamaRoot(base)+"/api/tags").openConnection();
        c.setConnectTimeout(6000); c.setReadTimeout(10000);
        if(c.getResponseCode()>=400) throw new Exception("Ollama 连不上（HTTP "+c.getResponseCode()+"），检查电脑 Ollama 是否运行、手机与电脑是否同一 WiFi、地址端口对不对。");
        String s=new String(readAll(c.getInputStream()),StandardCharsets.UTF_8);
        JSONArray arr=new JSONObject(s).optJSONArray("models");
        List<String> out=new ArrayList<>();
        if(arr!=null) for(int i=0;i<arr.length();i++){
            String n=JsonText.str(arr.getJSONObject(i),"name","");
            if(!n.isEmpty()) out.add(n);
        }
        return out;
    }
    // ---------- 本机小模型（v0.7.27 真集成，见 LocalModel） ----------
    public static String localModelsText(Context ctx){ return LocalModel.statusText(ctx); }
    // ---------- 文件发现 ----------
    static List<File> roots(Context ctx){
        List<File> r=new ArrayList<>(); r.add(ctx.getFilesDir());
        try{ File d=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if(d!=null) r.add(d); }catch(Exception ignored){}
        File ext=ctx.getExternalFilesDir(null); if(ext!=null) r.add(ext);
        return r;
    }
    public static String fileFind(Context ctx,String query){
        String q=(query==null?"":query.trim().toLowerCase(Locale.ROOT));
        List<String> hits=new ArrayList<>(); int[] scanned={0};
        for(File root:roots(ctx)) scan(root,q,hits,scanned,0);
        if(hits.isEmpty()) return "在小白工作区和下载目录里没找到含「"+query+"」的文件（扫了"+scanned[0]+"个）。换个关键词，或把文件放进下载目录再找。";
        StringBuilder sb=new StringBuilder("找到这些文件：");
        for(String h:hits) sb.append("\n· ").append(h);
        return sb.toString();
    }
    static void scan(File f,String q,List<String> hits,int[] scanned,int depth){
        if(f==null||depth>6||hits.size()>=30||scanned[0]>3000) return;
        File[] kids=f.listFiles(); if(kids==null) return;
        for(File k:kids){
            if(hits.size()>=30||scanned[0]>3000) return;
            if(k.isDirectory()){ scan(k,q,hits,scanned,depth+1); continue; }
            scanned[0]++;
            boolean hit=q.isEmpty()||k.getName().toLowerCase(Locale.ROOT).contains(q);
            if(!hit&&k.length()<512_000&&isText(k.getName())){
                try{ String t=new String(readAll(new FileInputStream(k)),StandardCharsets.UTF_8);
                    hit=t.toLowerCase(Locale.ROOT).contains(q); }catch(Exception ignored){}
            }
            if(hit) hits.add(k.getName()+"（"+Math.max(1,k.length()/1024)+"KB，"+k.getParentFile().getName()+"目录）");
        }
    }
    static boolean isText(String n){ n=n.toLowerCase(Locale.ROOT);
        return n.endsWith(".txt")||n.endsWith(".md")||n.endsWith(".java")||n.endsWith(".kt")
            ||n.endsWith(".py")||n.endsWith(".js")||n.endsWith(".json")||n.endsWith(".html")
            ||n.endsWith(".csv")||n.endsWith(".xml")||n.endsWith(".swift")||n.endsWith(".c")||n.endsWith(".cpp"); }
    // ---------- 代码探索 ----------
    public static String codeExplore(Context ctx,String op,String query){
        String o=(op==null?"tree":op.trim().toLowerCase(Locale.ROOT));
        if(o.equals("grep")||o.equals("search")) return fileFind(ctx,query);
        if(o.equals("read")){
            for(File root:roots(ctx)){ File f=findByName(root,query,0);
                if(f!=null){ try{ String t=new String(readAll(new FileInputStream(f)),StandardCharsets.UTF_8);
                    return f.getName()+" 内容（前3000字）：\n"+(t.length()>3000?t.substring(0,3000)+"…":t);
                }catch(Exception e){ return "读不了："+e.getMessage(); } } }
            return "没找到代码文件「"+query+"」。先把代码放进下载目录或小白工作区。";
        }
        if(o.equals("suggest")){
            try{ File out=new File(ctx.getFilesDir(),"代码修改建议.md");
                String body="# 代码修改建议\n\n主题："+query+"\n\n"+fileFind(ctx,query)
                    +"\n\n建议：先定位相关文件，再小步修改、逐项验证；改完跑一遍自检。\n";
                try(OutputStream os=new FileOutputStream(out)){ os.write(body.getBytes(StandardCharsets.UTF_8)); }
                return "修改建议已生成真文件："+out.getName()+"，在文件工作区里。";
            }catch(Exception e){ return "生成建议文件失败："+e.getMessage(); }
        }
        StringBuilder sb=new StringBuilder("工作区目录树：");
        for(File root:roots(ctx)){ sb.append("\n[").append(root.getName()).append("]"); tree(root,sb,1,new int[]{0}); }
        return sb.toString();
    }
    static File findByName(File f,String name,int depth){
        if(f==null||depth>6||name==null) return null;
        File[] kids=f.listFiles(); if(kids==null) return null;
        for(File k:kids){ if(k.isDirectory()){ File r=findByName(k,name,depth+1); if(r!=null) return r; }
            else if(k.getName().equalsIgnoreCase(name.trim())) return k; }
        return null;
    }
    static void tree(File f,StringBuilder sb,int depth,int[] count){
        if(depth>3||count[0]>120) return;
        File[] kids=f.listFiles(); if(kids==null) return;
        Arrays.sort(kids,(a,b)->a.getName().compareTo(b.getName()));
        for(File k:kids){ if(count[0]++>120) return;
            sb.append("\n"); for(int i=0;i<depth;i++) sb.append("  ");
            sb.append(k.isDirectory()?"📁 ":"· ").append(k.getName());
            if(k.isDirectory()) tree(k,sb,depth+1,count); }
    }
    // ---------- 子 Agent 并行 ----------
    public static String subAgents(final Context ctx,final Store store,String tasksText){
        List<String> tasks=new ArrayList<>();
        for(String s:(tasksText==null?"":tasksText).split("[;；\\n]+"))
            if(!s.trim().isEmpty()) tasks.add(s.trim());
        if(tasks.isEmpty()) return "没收到子任务。把几个子任务用分号隔开给我，我并行办。";
        if(tasks.size()>6) tasks=tasks.subList(0,6);
        ExecutorService pool=Executors.newFixedThreadPool(Math.min(4,tasks.size()));
        List<Future<String>> futs=new ArrayList<>();
        for(final String t:tasks) futs.add(pool.submit(new Callable<String>(){ public String call(){
            try{
                Tools.Call c=Tools.parseCall(t);
                if(c!=null) return Tools.execute(ctx,store,c);
                if(t.contains("找文件")||t.contains("文件发现")) return fileFind(ctx,t.replaceAll(".*(找文件|文件发现)[:：]?","").trim());
                if(t.contains("代码")) return codeExplore(ctx,"grep",t.replaceAll(".*代码[:：]?","").trim());
                Tools.Call sc=new Tools.Call(); sc.name="search";
                sc.args=new JSONObject().put("query",t);
                return Tools.execute(ctx,store,sc);
            }catch(Exception e){ return "子任务没办成："+e.getMessage(); }
        }}));
        StringBuilder sb=new StringBuilder("子 Agent 并行办完了（"+tasks.size()+"个同时跑）：");
        for(int i=0;i<tasks.size();i++){
            String r; try{ r=futs.get(i).get(90,TimeUnit.SECONDS); }
            catch(Exception e){ r="超时没等到结果"; }
            if(r!=null&&r.length()>600) r=r.substring(0,600)+"…";
            sb.append("\n\n【").append(tasks.get(i)).append("】\n").append(r);
        }
        pool.shutdownNow();
        return sb.toString();
    }
    // ---------- 局域网互联 ----------
    public static final int LAN_PORT=8765;
    static volatile ServerSocket server; static volatile boolean serving=false;
    public static String pairCode(Store store){
        String c=store.prefs.getString("lan_pair_code","");
        if(c.isEmpty()){ c=String.valueOf(100000+new Random().nextInt(900000));
            store.prefs.edit().putString("lan_pair_code",c).apply(); }
        return c;
    }
    public static String localIp(){
        try{ Enumeration<NetworkInterface> e=NetworkInterface.getNetworkInterfaces();
            while(e.hasMoreElements()){ NetworkInterface ni=e.nextElement();
                if(!ni.isUp()||ni.isLoopback()) continue;
                Enumeration<InetAddress> a=ni.getInetAddresses();
                while(a.hasMoreElements()){ InetAddress ia=a.nextElement();
                    if(ia instanceof Inet4Address&&ia.isSiteLocalAddress()) return ia.getHostAddress(); } }
        }catch(Exception ignored){}
        return "没连上局域网";
    }
    public static synchronized String startLan(final Context ctx,final Store store){
        if(serving) return "互联已开启：本机 "+localIp()+":"+LAN_PORT+"，配对码 "+pairCode(store);
        try{
            server=new ServerSocket(LAN_PORT); serving=true;
            Thread th=new Thread(new Runnable(){ public void run(){
                while(serving){ try{ final Socket s=server.accept();
                    Thread h=new Thread(new Runnable(){ public void run(){ handle(ctx,store,s); }});
                    h.setDaemon(true); h.start();
                }catch(Exception e){ if(!serving) break; } }
            }},"xiaobai-lan"); th.setDaemon(true); th.start();
            store.prefs.edit().putBoolean("lan_on",true).apply();
            return "互联已开启：本机 "+localIp()+":"+LAN_PORT+"，配对码 "+pairCode(store)+"。同一 WiFi 下另一台小白填这个地址和配对码就能发消息/传文件。跨互联网互联需要服务器中转，零花费先做局域网版。";
        }catch(Exception e){ serving=false; return "互联开启失败："+e.getMessage(); }
    }
    public static synchronized String stopLan(Store store){
        serving=false; try{ if(server!=null) server.close(); }catch(Exception ignored){}
        store.prefs.edit().putBoolean("lan_on",false).apply();
        return "互联已关闭。";
    }
    static void handle(Context ctx,Store store,Socket s){
        try{
            s.setSoTimeout(10000);
            BufferedReader br=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8));
            String line=br.readLine(); if(line==null){ s.close(); return; }
            String path=line.split(" ").length>1?line.split(" ")[1]:"/";
            int len=0; String h;
            while((h=br.readLine())!=null&&!h.isEmpty())
                if(h.toLowerCase(Locale.ROOT).startsWith("content-length:"))
                    len=Integer.parseInt(h.substring(15).trim());
            char[] buf=new char[Math.max(0,len)]; int read=0;
            while(read<len){ int n=br.read(buf,read,len-read); if(n<0) break; read+=n; }
            String body=new String(buf,0,read);
            String resp="{\"ok\":false}";
            if(path.startsWith("/ping")) resp="{\"ok\":true,\"app\":\"xiaobai\",\"name\":\"小白\"}";
            else{
                JSONObject o=body.isEmpty()?new JSONObject():new JSONObject(body);
                if(!pairCode(store).equals(JsonText.str(o,"code",""))) resp="{\"ok\":false,\"error\":\"配对码不对\"}";
                else if(path.startsWith("/msg")){
                    String text=JsonText.str(o,"text","");
                    String inbox=store.prefs.getString("lan_inbox","");
                    store.prefs.edit().putString("lan_inbox",(inbox+"\n"+text).trim()).apply();
                    store.addAudit("局域网互联","收到消息",text.length()>60?text.substring(0,60):text);
                    resp="{\"ok\":true}";
                }else if(path.startsWith("/file")){
                    String name=JsonText.str(o,"name","收到文件.bin").replaceAll("[\\\\/]","_");
                    byte[] data=Base64.decode(JsonText.str(o,"data",""),Base64.DEFAULT);
                    File dir=new File(ctx.getFilesDir(),"inbox"); dir.mkdirs();
                    File out=new File(dir,name);
                    try(OutputStream os=new FileOutputStream(out)){ os.write(data); }
                    store.addAudit("局域网互联","收到文件",name);
                    resp="{\"ok\":true,\"saved\":\""+name+"\"}";
                }else if(path.startsWith("/skill")){
                    // v0.7.34 局域网技能分享：配对码+签名信封+须是好友，只进待批准区
                    JSONObject env=o.optJSONObject("envelope");
                    if(env==null) resp="{\"ok\":false,\"error\":\"缺签名信封\"}";
                    else{
                        String from=JsonText.str(env,"from"),type=JsonText.str(env,"type"),
                               ebody=JsonText.str(env,"body"),sig=JsonText.str(env,"sig");
                        long ts=env.optLong("ts",0);
                        Identity.Friend fr=null;
                        for(Identity.Friend f:Identity.friends(store))
                            if(f.pub.equals(from)) fr=f;
                        if(!Identity.verify(from,from+"|"+type+"|"+ts+"|"+ebody,sig))
                            resp="{\"ok\":false,\"error\":\"签名验真失败\"}";
                        else if(fr==null)
                            resp="{\"ok\":false,\"error\":\"还不是好友，先扫码加好友\"}";
                        else if(!"skill_offer".equals(type)&&!"skill_request".equals(type))
                            resp="{\"ok\":false,\"error\":\"类型不对\"}";
                        else{
                            String entry=SkillShare.onReceive(store,from,fr.display(),type,ebody);
                            String inbox=store.prefs.getString("lan_inbox","");
                            store.prefs.edit().putString("lan_inbox",(inbox+"\n"+entry).trim()).apply();
                            store.addAudit("局域网技能分享",entry.length()>60?entry.substring(0,60):entry,"已验签，待批准");
                            resp="{\"ok\":true}";
                        }
                    }
                }else if(path.startsWith("/task")){
                    String text=JsonText.str(o,"text","");
                    String inbox=store.prefs.getString("lan_inbox","");
                    store.prefs.edit().putString("lan_inbox",(inbox+"\n[共享任务] "+text).trim()).apply();
                    resp="{\"ok\":true}";
                }
            }
            byte[] rb=resp.getBytes(StandardCharsets.UTF_8);
            OutputStream os=s.getOutputStream();
            os.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "+rb.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            os.write(rb); os.flush(); s.close();
        }catch(Exception ignored){ try{ s.close(); }catch(Exception e2){} }
    }
    public static String lanSend(String peer,String code,String text){
        try{
            String host=peer.trim().replaceAll("^https?://","").replaceAll("/.*$","");
            if(!host.contains(":")) host=host+":"+LAN_PORT;
            HttpURLConnection c=(HttpURLConnection)new URL("http://"+host+"/msg").openConnection();
            c.setConnectTimeout(6000); c.setReadTimeout(10000); c.setDoOutput(true);
            c.setRequestMethod("POST"); c.setRequestProperty("Content-Type","application/json");
            JSONObject o=new JSONObject().put("code",code).put("text",text);
            try(OutputStream os=c.getOutputStream()){ os.write(o.toString().getBytes(StandardCharsets.UTF_8)); }
            String r=new String(readAll(c.getInputStream()),StandardCharsets.UTF_8);
            return r.contains("\"ok\":true")?"已发到对方小白。":"对方没收下："+r+"（检查配对码）";
        }catch(Exception e){ return "发不出去："+e.getMessage()+"。确认两台在同一 WiFi、对方互联已开启。"; }
    }
    public static String lanDiscover(){
        String ip=localIp(); if(!ip.contains(".")) return "没连上局域网，先连 WiFi。";
        final String prefix=ip.substring(0,ip.lastIndexOf('.')+1);
        ExecutorService pool=Executors.newFixedThreadPool(32);
        final List<String> found=Collections.synchronizedList(new ArrayList<String>());
        List<Future<?>> fs=new ArrayList<>();
        for(int i=1;i<255;i++){ final String host=prefix+i;
            if(host.equals(ip)) continue;
            fs.add(pool.submit(new Runnable(){ public void run(){
                try{ HttpURLConnection c=(HttpURLConnection)new URL("http://"+host+":"+LAN_PORT+"/ping").openConnection();
                    c.setConnectTimeout(400); c.setReadTimeout(600);
                    String r=new String(readAll(c.getInputStream()),StandardCharsets.UTF_8);
                    if(r.contains("xiaobai")) found.add(host);
                }catch(Exception ignored){}
            }}));
        }
        for(Future<?> f:fs) try{ f.get(15,TimeUnit.SECONDS); }catch(Exception ignored){}
        pool.shutdownNow();
        return found.isEmpty()?"同一 WiFi 下没发现开着互联的小白。让对方在设置里开启互联再找。"
            :"发现小白设备："+found+"。发消息要对方配对码。";
    }
    public static String lanInbox(Store store){
        String in=store.prefs.getString("lan_inbox","");
        return in.isEmpty()?"互联收件箱是空的。":"互联收到的消息/共享任务：\n"+in;
    }
    // ---------- 多形象程序绘制（小狗/兔子/机器人，动作网格通用、圆圈背景不动） ----------
    public static Bitmap drawSkin(String kind){
        int S=512; Bitmap b=Bitmap.createBitmap(S,S,Bitmap.Config.ARGB_8888);
        Canvas cv=new Canvas(b); Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        if("robot".equals(kind)){
            p.setColor(0xFFDCE6F2); cv.drawRoundRect(new RectF(96,120,416,400),90,90,p);
            p.setColor(0xFF8FB6E8); cv.drawRoundRect(new RectF(96,120,416,190),90,90,p);
            p.setStrokeWidth(14); p.setColor(0xFF5B7FA6);
            cv.drawLine(256,120,256,58,p);
            p.setColor(0xFFFFC24B); cv.drawCircle(256,48,22,p);
            p.setColor(0xFF22304A); cv.drawCircle(190,262,26,p); cv.drawCircle(322,262,26,p);
            p.setColor(0xFFFFFFFF); cv.drawCircle(198,254,8,p); cv.drawCircle(330,254,8,p);
            p.setColor(0xFFFF9DB0); cv.drawCircle(140,322,24,p); cv.drawCircle(372,322,24,p);
            p.setColor(0xFF22304A); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(10);
            cv.drawArc(new RectF(216,300,296,356),15,150,false,p); p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFB9CFEA); cv.drawRoundRect(new RectF(176,400,336,478),40,40,p);
            p.setColor(0xFF5B7FA6); cv.drawCircle(256,438,16,p);
        }else if("rabbit".equals(kind)){
            p.setColor(0xFFFFFFFF);
            cv.drawOval(new RectF(150,16,218,196),p); cv.drawOval(new RectF(294,16,362,196),p);
            p.setColor(0xFFFFC7D6);
            cv.drawOval(new RectF(168,44,200,172),p); cv.drawOval(new RectF(312,44,344,172),p);
            p.setColor(0xFFFFFFFF); cv.drawOval(new RectF(96,150,416,440),p);
            p.setColor(0xFF2B2B2B); cv.drawCircle(196,292,17,p); cv.drawCircle(316,292,17,p);
            p.setColor(0xFFFFFFFF); cv.drawCircle(202,286,6,p); cv.drawCircle(322,286,6,p);
            p.setColor(0xFFFF8FA8); cv.drawOval(new RectF(240,322,272,344),p);
            p.setColor(0xFFFFC7D6); cv.drawCircle(150,340,26,p); cv.drawCircle(362,340,26,p);
            p.setColor(0xFFFFFFFF); cv.drawRoundRect(new RectF(238,348,274,382),8,8,p);
            p.setColor(0xFFDDDDDD); cv.drawLine(256,348,256,382,p);
            p.setColor(0xFFF2F2F2); cv.drawOval(new RectF(166,420,346,500),p);
        }else{ // dog 小狗
            p.setColor(0xFFC98A4B);
            cv.drawOval(new RectF(74,150,168,340),p); cv.drawOval(new RectF(344,150,438,340),p);
            p.setColor(0xFFFFF3E2); cv.drawOval(new RectF(92,120,420,450),p);
            p.setColor(0xFFF3D9B8); cv.drawOval(new RectF(92,120,256,300),p);
            p.setColor(0xFF2B2B2B); cv.drawCircle(190,272,18,p); cv.drawCircle(322,272,18,p);
            p.setColor(0xFFFFFFFF); cv.drawCircle(196,266,6,p); cv.drawCircle(328,266,6,p);
            p.setColor(0xFF3A2A20); cv.drawOval(new RectF(228,318,284,356),p);
            p.setStrokeWidth(8); p.setStyle(Paint.Style.STROKE);
            cv.drawArc(new RectF(206,340,256,392),0,110,false,p);
            cv.drawArc(new RectF(256,340,306,392),70,110,false,p); p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFF9DB0); cv.drawOval(new RectF(232,376,280,428),p);
            cv.drawCircle(146,336,24,p); cv.drawCircle(366,336,24,p);
            p.setColor(0xFFFFF3E2); cv.drawOval(new RectF(166,424,346,504),p);
        }
        return b;
    }
    static byte[] readAll(InputStream in) throws Exception {
        if(in==null) return new byte[0];
        ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] buf=new byte[8192]; int n;
        while((n=in.read(buf))>0) o.write(buf,0,n);
        in.close(); return o.toByteArray();
    }
}
