package com.justningjx.ningassistant;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * v0.7.27 手机本机小模型：选型 Qwen2.5-1.5B-Instruct GGUF Q4_K_M（主推，约1.12GB）
 * + Qwen2.5-0.5B（轻量备选，约0.49GB）。Apache-2.0 免费开源，中文与工具格式在同级最稳；
 * Qwen3-1.7B 官方 GGUF 只有 Q8_0 约1.83GB 太大，Llama/Gemma/SmolLM 中文弱，
 * DeepSeek 蒸馏版思考太长不适合手机工具调用。模型一键下载（魔搭国内优先、HF 兜底，
 * 断点续传+SHA256 校验），llama.cpp 引擎已打包进 APK，没网没 Key 也能驱动统一工具循环。
 * 能力边界：1.5B 工具调用弱于云端大模型，复杂任务建议切硅基免费云端或 Ollama 7B+。
 */
public class LocalModel {
    public static class Spec {
        public String id, name, file, note;
        public long size; public String sha256; public String[] urls;
        Spec(String id,String name,String file,long size,String sha,String note,String... urls){
            this.id=id;this.name=name;this.file=file;this.size=size;this.sha256=sha;this.note=note;this.urls=urls;
        }
    }
    public static final Spec[] SPECS = {
        new Spec("qwen2.5-1.5b","Qwen2.5-1.5B-Instruct（主推，更聪明）",
            "qwen2.5-1.5b-instruct-q4_k_m.gguf",1117320736L,
            "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
            "约1.12GB，下载后离线运行；手机上大约每秒出几个到十几个字",
            "https://modelscope.cn/models/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/master/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"),
        new Spec("qwen2.5-0.5b","Qwen2.5-0.5B-Instruct（轻量备选，更快省空间）",
            "qwen2.5-0.5b-instruct-q4_k_m.gguf",491400032L,
            "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
            "约0.49GB，老手机/空间紧张选它；更笨一点但快",
            "https://modelscope.cn/models/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/master/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"),
        // v0.7.30 主人指令：更好用大一点的可选模型，用户自己决定下不下
        new Spec("qwen2.5-3b","Qwen2.5-3B-Instruct（大模型可选，更聪明）",
            "qwen2.5-3b-instruct-q4_k_m.gguf",2104932768L,
            "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d",
            "约2.1GB，比1.5B更聪明、工具调用更稳，但更慢（大约每秒几个字）；建议手机内存6GB以上，低内存可能卡顿",
            "https://modelscope.cn/models/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/master/qwen2.5-3b-instruct-q4_k_m.gguf",
            "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf"),
    };
    /** 手机总内存 GB（读不到返回 0），大模型下载前警告用。 */
    public static double totalRamGB(Context ctx){
        try{
            android.app.ActivityManager am=(android.app.ActivityManager)
                ctx.getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi=new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.totalMem/1073741824.0;
        }catch(Exception e){ return 0; }
    }
    public static Spec spec(String id){
        for(Spec s:SPECS) if(s.id.equals(id)) return s;
        return SPECS[0];
    }
    public static File dir(Context ctx){ File d=new File(ctx.getFilesDir(),"models"); d.mkdirs(); return d; }
    public static File file(Context ctx,Spec s){ return new File(dir(ctx),s.file); }
    public static boolean ready(Context ctx,Spec s){
        File f=file(ctx,s); return f.exists() && f.length()==s.size;
    }
    public static String statusText(Context ctx){
        StringBuilder sb=new StringBuilder();
        for(Spec s:SPECS){
            File f=file(ctx,s), part=new File(dir(ctx),s.file+".part");
            sb.append("· ").append(s.name).append("：");
            if(ready(ctx,s)) sb.append("已就绪（").append(f.length()/1048576).append("MB）");
            else if(part.exists()&&part.length()>0)
                sb.append("下载了一部分（").append(part.length()*100/s.size).append("%），点下载可断点续传");
            else sb.append("未下载（").append(s.note).append("）");
            sb.append("\n");
        }
        if(!LocalModelNative.ensureLib()) sb.append(LocalModelNative.libError()).append("\n");
        sb.append("能力边界：本机小模型没网没 Key 也能聊天办事，但工具调用弱于云端大模型；复杂任务切硅基免费云端或电脑 Ollama 更稳。");
        return sb.toString().trim();
    }
    public interface Progress{ void on(int pct,String msg); }
    /** 一键下载：多镜像兜底、断点续传、SHA256 校验。返回结果说明。 */
    public static String download(Context ctx,Spec s,Progress p){
        if(ready(ctx,s)) return s.name+" 已经在手机里了，不用重复下载。";
        File out=file(ctx,s), part=new File(dir(ctx),s.file+".part");
        String lastErr="";
        for(String url:s.urls){
            try{
                long have=part.exists()?part.length():0;
                if(have>=s.size) have=0;
                HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(60000);
                c.setRequestProperty("User-Agent","xiaobai");
                if(have>0) c.setRequestProperty("Range","bytes="+have+"-");
                int code=c.getResponseCode();
                if(code>=400) throw new Exception("HTTP "+code);
                boolean append = have>0 && code==206;
                if(!append) have=0;
                try(InputStream in=c.getInputStream();
                    OutputStream os=new FileOutputStream(part,append)){
                    byte[] buf=new byte[131072]; long done=have; int n,last=-1;
                    while((n=in.read(buf))>0){ os.write(buf,0,n); done+=n;
                        int pct=(int)(done*100/s.size);
                        if(p!=null&&pct!=last){ last=pct;
                            p.on(pct,"下载中 "+pct+"%（"+(done/1048576)+"/"+(s.size/1048576)+"MB）"); } }
                }
                if(part.length()!=s.size)
                    throw new Exception("文件大小不对（"+part.length()+"），已保留断点，点下载续传");
                if(p!=null) p.on(100,"下载完成，正在校验文件…");
                String sha=sha256(part);
                if(!s.sha256.equalsIgnoreCase(sha)){
                    part.delete();
                    throw new Exception("文件校验没通过，已删掉损坏文件，请重新下载");
                }
                if(out.exists()) out.delete();
                if(!part.renameTo(out)) throw new Exception("保存模型文件失败（空间可能不够）");
                return s.name+" 下载完成并校验通过（"+(out.length()/1048576)+"MB），已自动启用为本机模型，没网也能聊。";
            }catch(Exception e){ lastErr=e.getMessage(); }
        }
        return "下载没成功："+lastErr+"。建议连 WiFi 再点下载，已下载部分会断点续传，不用从头来。";
    }
    static String sha256(File f) throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){
            byte[] buf=new byte[131072]; int n;
            while((n=in.read(buf))>0) md.update(buf,0,n);
        }
        StringBuilder sb=new StringBuilder();
        for(byte b:md.digest()) sb.append(String.format(Locale.ROOT,"%02x",b));
        return sb.toString();
    }
    public static String delete(Context ctx,Spec s){
        boolean a=file(ctx,s).delete();
        boolean b=new File(dir(ctx),s.file+".part").delete();
        try{ if(LocalModelNative.ensureLib()) LocalModelNative.nativeFree(); }catch(Throwable ignored){}
        return (a||b)? s.name+" 已删除，空间腾出来了。" : s.name+" 本来就不在手机里。";
    }
    /** 当前选用的本机模型（prefs local_model_id，默认主推 1.5B）。 */
    public static Spec current(Store store){
        return spec(store.prefs.getString("local_model_id",SPECS[0].id));
    }
    /** 本机对话：短系统提示+精简工具表，适配小模型；返回文本或工具调用行。 */
    public static String chat(Context ctx,Store store,List<String[]> history,
                              ChatClient.OnToken onToken) throws Exception {
        Spec s=current(store);
        if(!ready(ctx,s)){
            // 选的没下但另一个下了就用另一个
            for(Spec alt:SPECS) if(ready(ctx,alt)){ s=alt; break; }
        }
        if(!ready(ctx,s))
            throw new Exception("手机本机模型还没下载。去「设置 → 本机小脑」或「设置 → 模型配置 → 手机本机模型」点一下下载（主推约1.12GB，建议 WiFi），下完没网也能聊；或者先切硅基免费云端。");
        if(!LocalModelNative.ensureLib())
            throw new Exception(LocalModelNative.libError());
        int threads=Math.max(2,Math.min(6,Runtime.getRuntime().availableProcessors()-2));
        String err=LocalModelNative.nativeLoad(file(ctx,s).getAbsolutePath(),4096,threads);
        if(err!=null) throw new Exception(err);
        String prompt=buildPrompt(store,history);
        String out=LocalModelNative.nativeGenerate(prompt,ChatClient.voiceFast?256:640,0.7f);
        if(out==null) throw new Exception("本机模型没返回内容，再试一次或换轻量模型。");
        if(out.startsWith("\u0001")) throw new Exception(out.substring(1));
        out=clean(out);
        if(out.isEmpty()) throw new Exception("本机模型没返回内容，再试一次。");
        if(onToken!=null) onToken.token(out);
        return out;
    }
    static String buildPrompt(Store store,List<String[]> history){
        String now=new SimpleDateFormat("yyyy年M月d日 EEEE HH:mm",Locale.CHINA).format(new Date());
        String city=store.prefs.getString("briefing_city","章丘");
        StringBuilder sb=new StringBuilder();
        sb.append("<|im_start|>system\n");
        sb.append("你是小白，胖乎乎的个人AI助手，像朋友一样用自然口语中文聊天，简短温暖。问什么直接答什么，第一句就是答案；只有真要办事才说好嘞。")
          .append("现在").append(now).append("，城市").append(city).append("。\n")
          .append("需要查实时信息或办事时，只输出一行工具调用，格式：[[TOOL: 工具名 {\"参数\":\"值\"}]]，前后不要加话。")
          .append("工具：time{}、calc{\"expr\"}、weather{\"city\"}、search{\"query\"}、note{\"text\"}、notes{}、remind{\"minutes\",\"text\"}、remember{\"text\"}、")
          .append("generate_image{\"prompt\"}、generate_video{\"prompt\"}、generate_file{\"type\":\"pptx/docx/xlsx/pdf/txt/md\",\"topic\"}、")
          .append("file_find{\"query\"}、code_explore{\"op\":\"tree/grep/read/suggest\",\"query\"}、sub_agents{\"tasks\":\"任务1;任务2\"}、")
          .append("open_app{\"app\"}、translate{\"text\",\"target\"}、local_models{}。")
          .append("要生成PPT/Word/PDF等文件必须调generate_file，绝不给下载链接。工具结果回来后用大白话回答，不复述语法。\n");
        String mem=store.memoryBlock(null);
        if(mem!=null&&!mem.isEmpty())
            sb.append(mem.length()>600?mem.substring(0,600):mem).append("\n");
        sb.append("<|im_end|>\n");
        int from=Math.max(0,history.size()-(ChatClient.voiceFast?6:10));
        for(int i=from;i<history.size();i++){
            String[] m=history.get(i);
            String role="assistant".equals(m[0])?"assistant":"user";
            String text=m[1]==null?"":m[1];
            if(text.length()>1500) text=text.substring(0,1500);
            sb.append("<|im_start|>").append(role).append("\n").append(text).append("<|im_end|>\n");
        }
        sb.append("<|im_start|>assistant\n");
        return sb.toString();
    }
    static String clean(String out){
        String t=out.trim();
        int cut=t.indexOf("<|im_end|>");
        if(cut>=0) t=t.substring(0,cut).trim();
        t=t.replace("<|im_start|>","").replace("<|endoftext|>","").trim();
        return JsonText.clean(t);
    }
    public static void cancel(){
        try{ if(LocalModelNative.ensureLib()) LocalModelNative.nativeCancel(); }catch(Throwable ignored){}
    }
}
