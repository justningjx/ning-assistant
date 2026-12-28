package com.justningjx.ningassistant;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * v0.7.28 自主更新：查 GitHub Release 最新版（免费公开接口），下载 APK 后
 * 拉起系统安装界面。安卓系统限制：不能静默安装，必须主人点确认。
 * 自主开发边界：手机上不能自己重新编译 APK 改本体；技能层自进化即时生效，
 * 本体升级走这个更新通道。
 */
public class Updater {
    public static final String CURRENT="0.7.48";
    public static class Info{
        public String tag,notes,url,name; public long size; public boolean newer;
    }
    public static Info check() throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(
            "https://api.github.com/repos/justningjx/ning-assistant/releases/latest").openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestProperty("Accept","application/vnd.github+json");
        c.setRequestProperty("User-Agent","xiaobai");
        if(c.getResponseCode()>=400)
            throw new Exception("查更新失败（HTTP "+c.getResponseCode()+"），检查网络后重试。");
        String s=new String(readAll(c.getInputStream()),StandardCharsets.UTF_8);
        JSONObject o=new JSONObject(s);
        Info info=new Info();
        info.tag=JsonText.str(o,"tag_name").replaceFirst("^v","");
        info.notes=JsonText.str(o,"body");
        JSONArray assets=o.optJSONArray("assets");
        if(assets!=null) for(int i=0;i<assets.length();i++){
            JSONObject a=assets.getJSONObject(i);
            String n=JsonText.str(a,"name");
            if(n.endsWith(".apk")){
                info.name=n; info.url=JsonText.str(a,"browser_download_url");
                info.size=a.optLong("size",0);
            }
        }
        info.newer=compare(info.tag,CURRENT)>0 && info.url!=null && !info.url.isEmpty();
        return info;
    }

    // ===== v0.7.31 官网扫描：只抓官网 HTML 解析最新安装包，不下包、省流量 =====
    public static final String SITE_URL="https://justningjx.github.io/ning-assistant/";
    /** 抓官网页面并解析最新安卓安装包；解析不到返回 null（页面改版时静默不打扰）。 */
    public static Info scanSite() throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(SITE_URL).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent","xiaobai");
        if(c.getResponseCode()>=400) return null;
        // 只读前 512KB，够解析链接，省流量
        ByteArrayOutputStream o=new ByteArrayOutputStream();
        try(InputStream in=c.getInputStream()){
            byte[] buf=new byte[8192]; int n;
            while(o.size()<512*1024&&(n=in.read(buf))>0) o.write(buf,0,n);
        }
        return parseSite(new String(o.toByteArray(),StandardCharsets.UTF_8));
    }
    /**
     * 解析官网 HTML 里的安卓安装包链接，取版本号最高的一个。
     * 版本号从文件名（xiaobai-vX.Y.Z.apk）或 /download/vX.Y.Z/ 路径里取；
     * 页面上 iOS 的 .ipa、旧版本提及都不会误判。解析不到返回 null。
     */
    public static Info parseSite(String html){
        if(html==null||html.isEmpty()) return null;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "href\\s*=\\s*[\"'']([^\"'']+\\.apk(?:\\?[^\"'']*)?)[\"'']",
            java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html);
        Info best=null;
        while(m.find()){
            String url=m.group(1).replace("&amp;","&");
            String ver=null;
            java.util.regex.Matcher vm=java.util.regex.Pattern.compile(
                "v?(\\d+\\.\\d+\\.\\d+)\\.apk").matcher(url);
            if(vm.find()) ver=vm.group(1);
            else{
                vm=java.util.regex.Pattern.compile("/download/v(\\d+\\.\\d+\\.\\d+)/").matcher(url);
                if(vm.find()) ver=vm.group(1);
            }
            if(ver==null) continue;
            if(best==null||compare(ver,best.tag)>0){
                best=new Info(); best.tag=ver; best.url=url;
                String path=url.split("\\?")[0];
                best.name=path.substring(path.lastIndexOf('/')+1);
                best.size=0; best.notes=siteNotes(html,ver);
            }
        }
        if(best!=null) best.newer=compare(best.tag,CURRENT)>0;
        return best;
    }
    /** 从官网正文里摘一句该版本的更新说明（找不到就空着，不编造）。 */
    static String siteNotes(String html,String ver){
        try{
            String text=html.replaceAll("(?is)<script.*?</script>"," ")
                .replaceAll("(?is)<style.*?</style>"," ")
                .replaceAll("<[^>]+>"," ")
                .replaceAll("\\s+"," ").trim();
            int i=text.indexOf("v"+ver+" 更新");
            if(i<0) i=text.indexOf(ver+" 更新");
            if(i<0) return "";
            return text.substring(i,Math.min(text.length(),i+160)).trim();
        }catch(Exception e){ return ""; }
    }
    static int compare(String a,String b){
        String[] x=a.split("\\."), y=b.split("\\.");
        for(int i=0;i<Math.max(x.length,y.length);i++){
            int xi=i<x.length?parseInt(x[i]):0, yi=i<y.length?parseInt(y[i]):0;
            if(xi!=yi) return xi-yi;
        }
        return 0;
    }
    static int parseInt(String s){
        try{ return Integer.parseInt(s.replaceAll("[^0-9]","")); }catch(Exception e){ return 0; }
    }
    public interface Progress{ void on(int pct,String msg); }
    /** 下载新版 APK 到文件区，返回文件；校验大小并算 SHA256 给主人核对。 */
    public static File download(Context ctx,Info info,Progress p) throws Exception {
        File dir=new File(ctx.getFilesDir(),"files"); dir.mkdirs();
        File out=new File(dir,info.name), part=new File(dir,info.name+".part");
        HttpURLConnection c=(HttpURLConnection)new URL(info.url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent","xiaobai");
        long total=info.size>0?info.size:c.getContentLengthLong();
        try(InputStream in=c.getInputStream(); OutputStream os=new FileOutputStream(part)){
            byte[] buf=new byte[131072]; long done=0; int n,last=-1;
            while((n=in.read(buf))>0){ os.write(buf,0,n); done+=n;
                int pct=total>0?(int)(done*100/total):0;
                if(p!=null&&pct!=last){ last=pct; p.on(pct,"下载新版 "+pct+"%"); } }
        }
        if(info.size>0&&part.length()!=info.size)
            throw new Exception("下载文件大小不对（"+part.length()+"/"+info.size+"），已取消安装，请重试。");
        if(out.exists()) out.delete();
        if(!part.renameTo(out)) throw new Exception("保存安装包失败（空间可能不够）。");
        return out;
    }
    public static String sha256(File f){
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(f)){
                byte[] buf=new byte[131072]; int n;
                while((n=in.read(buf))>0) md.update(buf,0,n);
            }
            return Ed25519.hex(md.digest());
        }catch(Exception e){ return "算不出来"; }
    }

    /**
     * v0.7.29 覆盖安装预检：下载后、拉起安装界面前先查清能不能覆盖。
     * 返回 null=可以覆盖安装；否则返回给主人看的原因（不拉起安装界面撞墙）。
     * 查：包名一致、versionCode 更高、签名证书与已装版完全一致。
     */
    public static String precheck(Context ctx,File apk){
        try{
            PackageManager pm=ctx.getPackageManager();
            int flags=Build.VERSION.SDK_INT>=28
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
            PackageInfo next=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
            if(next==null) return "安装包读不出来（可能下载损坏），已取消安装，请重新下载。";
            PackageInfo cur=pm.getPackageInfo(ctx.getPackageName(),flags);
            if(!ctx.getPackageName().equals(next.packageName))
                return "这个安装包不是小白（包名 "+next.packageName+"），已取消安装。";
            long curVc=Build.VERSION.SDK_INT>=28?cur.getLongVersionCode():cur.versionCode;
            long nextVc=Build.VERSION.SDK_INT>=28?next.getLongVersionCode():next.versionCode;
            if(nextVc<=curVc)
                return "下载的版本不比现在新（新包 versionCode "+nextVc+"，当前 "+curVc
                    +"），覆盖安装会被系统拒绝，已取消。";
            Set<String> a=certDigests(cur), b=certDigests(next);
            if(a.isEmpty()||b.isEmpty()||!a.equals(b))
                return "新版安装包的签名和手机上已装的小白不一致，系统不允许覆盖安装"
                    +"（硬装只会报「签名不一致/无法安装」）。请先在下方导出备份"
                    +"（含模型 Key、记忆和身份私钥），再卸载旧版、安装新版、导入备份恢复。";
            return null;
        }catch(Exception e){
            return "覆盖安装预检没通过（"+e.getMessage()+"），已取消安装，避免装一半失败。";
        }
    }
    static Set<String> certDigests(PackageInfo pi){
        Set<String> out=new HashSet<>();
        try{
            Signature[] sigs=null;
            if(Build.VERSION.SDK_INT>=28&&pi.signingInfo!=null)
                sigs=pi.signingInfo.getApkContentsSigners();
            if((sigs==null||sigs.length==0)&&pi.signatures!=null) sigs=pi.signatures;
            if(sigs!=null) for(Signature sg:sigs){
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                out.add(Ed25519.hex(md.digest(sg.toByteArray())));
            }
        }catch(Exception ignored){}
        return out;
    }
    /** 拉起系统安装界面（主人点确认，系统不允许静默安装）。 */
    public static void install(Context ctx,File apk){
        Uri uri=FileShareProvider.uriFor(apk);
        Intent i=new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri,"application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }
    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] buf=new byte[8192]; int n;
        while((n=in.read(buf))>0) o.write(buf,0,n);
        in.close(); return o.toByteArray();
    }
}
