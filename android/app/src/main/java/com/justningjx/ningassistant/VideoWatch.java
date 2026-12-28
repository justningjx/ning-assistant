package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** v0.7.45 看链接里的视频 / 用户发的视频文件：
 *  公开页面解析直链（og:video / 内嵌数据，不登录、不绕付费墙）→ 抽 4-6 帧喂免费视觉通道；
 *  声音尽量用硅基免费 SenseVoiceSmall 转写（需硅基 Key 且能抽到音轨），没有就只讲画面并明说。 */
public class VideoWatch {
    static final String UA="Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36";

    public static boolean isVideoLink(String text){
        if(text==null) return false;
        String t=text.toLowerCase(Locale.ROOT);
        if(!t.contains("http")) return false;
        String[] hosts={"douyin.com","iesdouyin.com","facebook.com","fb.watch","bilibili.com","b23.tv",
            "kuaishou.com","youtube.com","youtu.be","xiaohongshu.com","xhslink.com","weibo.com","v.douyin"};
        for(String h:hosts) if(t.contains(h)) return true;
        return t.matches("(?s).*https?://\\S+\\.(mp4|mov|webm)(\\?\\S*)?.*");
    }
    public static String firstUrl(String text){
        Matcher m=Pattern.compile("https?://[^\\s，。；、）)】]+").matcher(text==null?"":text);
        return m.find()?m.group():null;
    }

    /** 解析公开页面里的视频直链；解析不到返回 null。 */
    static String resolveDirect(String url) throws Exception {
        if(url.matches("(?i).*\\.(mp4|mov|webm)(\\?.*)?$")) return url;
        String html=fetchPage(url);
        if(html==null) return null;
        String[] pats={
            "(?i)property=[\"']og:video(?::url|:secure_url)?[\"'][^>]*content=[\"']([^\"']+)[\"']",
            "(?i)content=[\"']([^\"']+)[\"'][^>]*property=[\"']og:video",
            "\"playAddr\"\\s*:\\s*\"([^\"]+)\"",
            "\"play_addr\"\\s*:\\s*\\{[^}]*\"url_list\"\\s*:\\s*\\[\\s*\"([^\"]+)\"",
            "\"video_url\"\\s*:\\s*\"([^\"]+)\"",
            "\"mp4Url\"\\s*:\\s*\"([^\"]+)\"",
            "\"playUrl\"\\s*:\\s*\"([^\"]+)\"",
            "(https?://[^\"'\\\\ ]+\\.mp4[^\"'\\\\ ]*)",
        };
        for(String pat:pats){
            Matcher m=Pattern.compile(pat).matcher(html);
            if(m.find()){
                String u=unescape(m.group(1));
                if(u.startsWith("//")) u="https:"+u;
                if(u.startsWith("http")) return u;
            }
        }
        return null;
    }
    static String unescape(String s){
        return s.replace("\\u002F","/").replace("\\/","/").replace("&amp;","&")
                .replace("\\u0026","&");
    }
    static String fetchPage(String url) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent",UA);
        c.setRequestProperty("Accept-Language","zh-CN,zh;q=0.9");
        c.setInstanceFollowRedirects(true);
        int code=c.getResponseCode();
        if(code>=400) return null;
        InputStream in=c.getInputStream();
        ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] buf=new byte[8192]; int n;
        while((n=in.read(buf))>0){ o.write(buf,0,n); if(o.size()>3*1024*1024) break; }
        in.close();
        return new String(o.toByteArray(),StandardCharsets.UTF_8);
    }

    public static class Frames { public List<String> base64=new ArrayList<>(); public long durationMs; public String title=""; }

    /** 从本地文件或直链抽帧（MediaMetadataRetriever 支持 http 直链）。 */
    public static Frames extractFrames(String pathOrUrl,int count){
        Frames f=new Frames();
        MediaMetadataRetriever mmr=new MediaMetadataRetriever();
        try{
            if(pathOrUrl.startsWith("http")){
                Map<String,String> h=new HashMap<>(); h.put("User-Agent",UA);
                mmr.setDataSource(pathOrUrl,h);
            }else mmr.setDataSource(pathOrUrl);
            String d=mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            f.durationMs=d==null?0:Long.parseLong(d);
            String t=mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            if(t!=null) f.title=t;
            long dur=Math.max(1000,f.durationMs);
            for(int i=0;i<count;i++){
                long at=dur*(2*i+1)/(2*count);
                Bitmap bmp=mmr.getFrameAtTime(at*1000,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if(bmp==null) bmp=mmr.getFrameAtTime(at*1000);
                if(bmp==null) continue;
                int max=960; float sc=Math.min(1f,(float)max/Math.max(bmp.getWidth(),bmp.getHeight()));
                if(sc<1f) bmp=Bitmap.createScaledBitmap(bmp,
                    Math.max(1,(int)(bmp.getWidth()*sc)),Math.max(1,(int)(bmp.getHeight()*sc)),true);
                ByteArrayOutputStream baos=new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.JPEG,82,baos);
                f.base64.add(Base64.encodeToString(baos.toByteArray(),Base64.NO_WRAP));
            }
        }catch(Exception ignored){
        }finally{ try{mmr.release();}catch(Exception ignored){} }
        return f;
    }

    /** 声音转写：下载直链（限60MB）抽音轨太重，改为整文件交硅基免费 SenseVoiceSmall（支持 mp4 容器时）。
     *  失败返回 null，调用方只讲画面并明说。 */
    static String transcribe(Context ctx,Store store,String directUrl){
        try{
            String key=store.apiKey("siliconflow");
            if(key.isEmpty()) return null;
            File tmp=new File(ctx.getCacheDir(),"watch_"+System.currentTimeMillis()+".mp4");
            HttpURLConnection c=(HttpURLConnection)new URL(directUrl).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent",UA);
            InputStream in=c.getInputStream(); FileOutputStream fos=new FileOutputStream(tmp);
            byte[] buf=new byte[65536]; int n; long total=0;
            while((n=in.read(buf))>0){ total+=n; if(total>60L*1024*1024) break; fos.write(buf,0,n); }
            in.close(); fos.close();
            if(total>60L*1024*1024||tmp.length()<10000){ tmp.delete(); return null; }
            String text=SiliconFlow.asr(store,null,tmp);
            tmp.delete();
            return text==null||text.trim().isEmpty()?null:text.trim();
        }catch(Exception e){ return null; }
    }

    /** 主入口：看链接视频，返回给用户的人话回答。 */
    public static String watchLink(Context ctx,Store store,String url,String question){
        try{
            String direct=resolveDirect(url);
            if(direct==null)
                return "这个链接我没能打开里面的视频（平台没给公开直链，可能要登录才能看）。"
                    +"你把视频文件直接发给我，我就能抽帧看画面讲给你听。";
            Frames f=extractFrames(direct,6);
            if(f.base64.isEmpty())
                return "链接里的视频我拿到了地址，但抽不出画面。你把视频文件直接发给我试试，我抽帧看。";
            String transcript=transcribe(ctx,store,direct);
            return describe(store,f,transcript,question,"链接里的视频");
        }catch(Exception e){
            return "这个链接里的视频我这会儿没看成。你把视频文件直接发给我，我就能抽帧看画面。";
        }
    }
    /** 用户直接发的视频文件。 */
    public static String watchFile(Context ctx,Store store,String path,String question){
        Frames f=extractFrames(path,6);
        if(f.base64.isEmpty()) return "这个视频文件我抽不出画面，换个文件再发我试试？";
        String transcript=null;
        try{
            if(!store.apiKey("siliconflow").isEmpty()){
                File vf=new File(path);
                if(vf.length()<=60L*1024*1024){
                    String t=SiliconFlow.asr(store,null,vf);
                    if(t!=null&&!t.trim().isEmpty()) transcript=t.trim();
                }
            }
        }catch(Exception ignored){}
        return describe(store,f,transcript,question,"你发的视频");
    }
    static String describe(Store store,Frames f,String transcript,String question,String what){
        String dur=f.durationMs>0?("时长约"+Math.max(1,Math.round(f.durationMs/1000.0))+"秒"):"";
        String q=(question==null||question.trim().isEmpty())?"请看看这个视频，讲讲里面发生了什么。":question.trim();
        String prompt=q+"\n（下面是"+what+"按时间顺序抽的"+f.base64.size()+"帧画面"+(dur.isEmpty()?"":"，"+dur)+"。"
            +(transcript!=null?("视频声音转写如下：\n"+transcript+"\n"):"")
            +"请结合画面"+(transcript!=null?"和声音":"")+"讲清视频内容：谁在做什么、场景、关键台词或字幕、笑点或重点。"
            +(transcript==null?"这次没转写到声音，只讲画面，并在结尾自然说明一句没听到声音。":"")
            +"像朋友讲视频一样，不要提抽帧和模型。）";
        List<String[]> h=new ArrayList<>();
        h.add(new String[]{"user",prompt});
        try{
            String out=ChatClient.chatImages(store,h,f.base64,null);
            if(out!=null&&!out.trim().isEmpty()&&!ChatClient.looksCannotSee(out)) return out;
        }catch(Exception ignored){}
        return "视频画面我抽到了（"+f.base64.size()+"帧"+(dur.isEmpty()?"":"，"+dur)+"），但这会儿看图通道没接上，讲不准内容。"
            +"填一个智谱免费 Key（视觉模型免费）我就能看图讲视频；或者你先说说视频大概讲什么，我陪你聊。";
    }
}
