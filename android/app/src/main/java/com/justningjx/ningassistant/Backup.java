package com.justningjx.ningassistant;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import android.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;

/**
 * v0.7.29 备份/恢复：覆盖安装失败需卸载时，模型 Key、记忆、身份私钥不能丢。
 * 导出=把全部本地设置（SharedPreferences）写成一个 JSON 真文件交付主人保管；
 * 含 Key 与身份私钥，导出前必须主人确认并警告。导入=粘贴备份内容或读备份文件恢复。
 */
public class Backup {
    public static File exportFile(Context ctx,Store store) throws Exception {
        JSONObject root=new JSONObject();
        root.put("xiaobai_backup",1);
        root.put("version",Updater.CURRENT);
        root.put("exported_at",new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.CHINA).format(new Date()));
        // v0.7.33 隔离标记：备份含本机进化技能，仅供自己恢复；导入他人备份时技能默认不启用
        root.put("owner_pub",Identity.pubHex(store));
        root.put("custom_skills_count",ClawHub.customSkillCount(store));
        root.put("note","仅供自己恢复，含 Key/身份私钥/仅本机技能，不要发给别人");
        JSONObject prefs=new JSONObject();
        for(Map.Entry<String,?> e:store.prefs.getAll().entrySet()){
            // v0.7.35 官方群发私钥绝不进备份（备份可能被转发，私钥泄露=群发特权被盗）
            if(Broadcast.KEY_PREF.equals(e.getKey())) continue;
            // v0.7.36 匿名机器标识与管理员本机报到记录不进备份（换机应算新机器）
            if("stats_install_id".equals(e.getKey())||"stats_seen".equals(e.getKey())) continue;
            Object v=e.getValue();
            JSONObject item=new JSONObject();
            if(v instanceof String){ item.put("t","s"); item.put("v",v); }
            else if(v instanceof Boolean){ item.put("t","b"); item.put("v",v); }
            else if(v instanceof Integer){ item.put("t","i"); item.put("v",v); }
            else if(v instanceof Long){ item.put("t","l"); item.put("v",v); }
            else if(v instanceof Float){ item.put("t","f"); item.put("v",((Float)v).doubleValue()); }
            else if(v instanceof Set){
                item.put("t","set");
                org.json.JSONArray a=new org.json.JSONArray();
                for(Object o:(Set<?>)v) a.put(String.valueOf(o));
                item.put("v",a);
            } else continue;
            prefs.put(e.getKey(),item);
        }
        root.put("prefs",prefs);
        return writeBackup(ctx,root.toString(2),null);
    }
    static File writeBackup(Context ctx,String plain,String password) throws Exception {
        File dir=new File(ctx.getFilesDir(),"files"); dir.mkdirs();
        String name="xiaobai-backup-"
            +new SimpleDateFormat("yyyyMMdd-HHmm",Locale.CHINA).format(new Date())+".json";
        File out=new File(dir,name);
        String content=(password==null||password.isEmpty())?plain:encrypt(plain,password);
        try(OutputStream os=new FileOutputStream(out)){
            os.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return out;
    }
    /** v0.7.58 备份加密导出：AES-256-GCM + PBKDF2，密码只在用户手里。 */
    public static File exportEncrypted(Context ctx,Store store,String password) throws Exception {
        // 先生成明文再加密写出（复用 exportFile 的收集逻辑，临时明文文件随即删除）
        File plain=exportFile(ctx,store);
        String text=new String(java.nio.file.Files.readAllBytes(plain.toPath()),StandardCharsets.UTF_8);
        plain.delete();
        return writeBackup(ctx,text,password);
    }
    static javax.crypto.SecretKey key(String password,byte[] salt) throws Exception {
        PBEKeySpec spec=new PBEKeySpec(password.toCharArray(),salt,120000,256);
        byte[] k=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        return new SecretKeySpec(k,"AES");
    }
    static String encrypt(String plain,String password) throws Exception {
        byte[] salt=new byte[16],iv=new byte[12];
        SecureRandom r=new SecureRandom(); r.nextBytes(salt); r.nextBytes(iv);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));
        byte[] ct=c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        JSONObject o=new JSONObject();
        o.put("xiaobai_backup_encrypted",1); o.put("version",Updater.CURRENT);
        o.put("kdf","PBKDF2WithHmacSHA256/120000"); o.put("cipher","AES-256-GCM");
        o.put("salt",Base64.encodeToString(salt,Base64.NO_WRAP));
        o.put("iv",Base64.encodeToString(iv,Base64.NO_WRAP));
        o.put("data",Base64.encodeToString(ct,Base64.NO_WRAP));
        o.put("note","加密备份，导入时输入导出时设的密码；密码丢了谁也解不开");
        return o.toString(2);
    }
    public static boolean isEncrypted(String text){
        try{ return new JSONObject(text.trim()).optInt("xiaobai_backup_encrypted",0)==1; }
        catch(Exception e){ return false; }
    }
    /** 加密备份解密成明文 JSON；非加密原样返回。密码错抛异常明说。 */
    public static String decryptIfNeeded(String text,String password) throws Exception {
        if(!isEncrypted(text)) return text;
        if(password==null||password.isEmpty()) throw new Exception("这是加密备份，先在备份密码框输入导出时设的密码。");
        JSONObject o=new JSONObject(text.trim());
        byte[] salt=Base64.decode(o.getString("salt"),Base64.DEFAULT);
        byte[] iv=Base64.decode(o.getString("iv"),Base64.DEFAULT);
        byte[] ct=Base64.decode(o.getString("data"),Base64.DEFAULT);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));
        try{ return new String(c.doFinal(ct),StandardCharsets.UTF_8); }
        catch(Exception e){ throw new Exception("备份密码不对，解不开。"); }
    }
    /** 这份备份是不是别人的：owner_pub 与本机身份不同，或旧备份的 identity_seed 与本机不同。 */
    public static boolean isForeign(Store store,String text){
        try{
            JSONObject root=new JSONObject(text.trim());
            String owner=root.optString("owner_pub","");
            if(!owner.isEmpty()) return !owner.equals(Identity.pubHex(store));
            JSONObject prefs=root.optJSONObject("prefs");
            if(prefs!=null){
                JSONObject seed=prefs.optJSONObject("identity_seed");
                if(seed!=null){
                    String theirs=seed.optString("v","");
                    String mine=store.prefs.getString("identity_seed","");
                    if(!theirs.isEmpty()&&!mine.isEmpty()) return !theirs.equals(mine);
                }
            }
        }catch(Exception ignored){}
        return false;
    }
    public static int skillsInBackup(String text){
        try{ return new JSONObject(text.trim()).optInt("custom_skills_count",0); }
        catch(Exception e){ return 0; }
    }
    /** 导入备份 JSON 文本，返回恢复的条目数；格式不对抛异常明说。 */
    public static int importText(Store store,String text) throws Exception {
        JSONObject root=new JSONObject(text.trim());
        if(root.optInt("xiaobai_backup",0)!=1)
            throw new Exception("这不是小白的备份文件（缺 xiaobai_backup 标记），没有导入。");
        JSONObject prefs=root.getJSONObject("prefs");
        SharedPreferences.Editor ed=store.prefs.edit();
        int n=0;
        Iterator<String> keys=prefs.keys();
        while(keys.hasNext()){
            String k=keys.next();
            // v0.7.35 导入备份也不接受群发私钥（防借备份转移特权；私钥只能从私钥文件导入）
            if(Broadcast.KEY_PREF.equals(k)) continue;
            if("stats_install_id".equals(k)||"stats_seen".equals(k)) continue;
            JSONObject item=prefs.getJSONObject(k);
            String t=item.optString("t","s");
            if("s".equals(t)) ed.putString(k,item.optString("v",""));
            else if("b".equals(t)) ed.putBoolean(k,item.optBoolean("v",false));
            else if("i".equals(t)) ed.putInt(k,item.optInt("v",0));
            else if("l".equals(t)) ed.putLong(k,item.optLong("v",0));
            else if("f".equals(t)) ed.putFloat(k,(float)item.optDouble("v",0));
            else if("set".equals(t)){
                Set<String> set=new HashSet<>();
                org.json.JSONArray a=item.optJSONArray("v");
                if(a!=null) for(int i=0;i<a.length();i++) set.add(a.optString(i));
                ed.putStringSet(k,set);
            } else continue;
            n++;
        }
        if(!ed.commit()) throw new Exception("备份写入失败，存储可能满了。");
        return n;
    }
}
