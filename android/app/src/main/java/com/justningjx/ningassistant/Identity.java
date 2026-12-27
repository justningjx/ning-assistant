package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v0.7.28 唯一身份与好友：Ed25519 公私钥，私钥种子只存本机永不上传，
 * 公钥指纹=唯一 ID。加好友只用扫码（二维码只含公钥+昵称+形象+中继地址），
 * 不绑手机号/微信号。好友区分：备注名+对方形象头像+专属色圈+ID 尾号（改名不变）。
 */
public class Identity {
    public static final String[] RELAYS={"broker.emqx.io","test.mosquitto.org","broker.hivemq.com"};
    public static final int[] RING_COLORS={0xFFFF8FA8,0xFF5B9BD5,0xFF70C98A,0xFFFFB84D,
        0xFFB388E8,0xFF4DC9C0,0xFFF2789F,0xFF8AA8E8};

    public static synchronized byte[] seed(Store store){
        String h=store.prefs.getString("identity_seed","");
        if(h.length()!=64){
            byte[] s=Ed25519.newSeed();
            store.prefs.edit().putString("identity_seed",Ed25519.hex(s)).commit();
            store.addAudit("生成身份","Ed25519 密钥对（私钥只存本机）","成功");
            return s;
        }
        return Ed25519.unhex(h);
    }
    public static String pubHex(Store store){ return Ed25519.hex(Ed25519.publicKey(seed(store))); }
    public static String fingerprint(String pubHex){
        try{
            byte[] d=MessageDigest.getInstance("SHA-256")
                .digest(Ed25519.unhex(pubHex));
            return Ed25519.hex(d).toUpperCase(Locale.ROOT);
        }catch(Exception e){ return pubHex.toUpperCase(Locale.ROOT); }
    }
    /** 唯一 ID，如 XB-3F9A2C41；尾号 #2C41 用于好友区分。 */
    public static String myId(Store store){ return "XB-"+fingerprint(pubHex(store)).substring(0,8); }
    public static String tail(String pubHex){ return "#"+fingerprint(pubHex).substring(4,8); }
    public static String myName(Store store){
        String n=store.prefs.getString("identity_name","").trim();
        return n.isEmpty()?"小白":n;
    }
    public static void setMyName(Store store,String name){
        store.prefs.edit().putString("identity_name",name==null?"":name.trim()).commit();
        store.addAudit("改名","自己的小白改名为「"+myName(store)+"」","成功");
    }
    public static String relay(Store store){
        String r=store.prefs.getString("relay_host",RELAYS[0]).trim();
        return r.isEmpty()?RELAYS[0]:r;
    }
    /** 二维码名片内容：只含公钥+昵称+形象+中继地址。 */
    public static String cardPayload(Context ctx,Store store){
        try{
            return "xiaobai://friend?v=1&pub="+pubHex(store)
                +"&name="+URLEncoder.encode(myName(store),"UTF-8")
                +"&skin="+XiaobaiView.skin(ctx)
                +"&relay="+URLEncoder.encode(relay(store),"UTF-8");
        }catch(Exception e){ return "xiaobai://friend?v=1&pub="+pubHex(store); }
    }
    public static class Friend{
        public String pub,name,remark,skin,relay; public int color;
        public String label(){ return (remark==null||remark.isEmpty()?name:remark); }
        public String display(){ return label()+" "+tail(pub); }
    }
    public static List<Friend> friends(Store store){
        List<Friend> out=new ArrayList<>();
        try{
            JSONArray a=new JSONArray(store.prefs.getString("friends","[]"));
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i); Friend f=new Friend();
                f.pub=JsonText.str(o,"pub"); f.name=JsonText.str(o,"name","小白");
                f.remark=JsonText.str(o,"remark"); f.skin=JsonText.str(o,"skin","cat");
                f.relay=JsonText.str(o,"relay",RELAYS[0]); f.color=o.optInt("color",0);
                if(f.pub.length()==64) out.add(f);
            }
        }catch(Exception ignored){}
        return out;
    }
    static void saveFriends(Store store,List<Friend> list){
        try{
            JSONArray a=new JSONArray();
            for(Friend f:list) a.put(new JSONObject().put("pub",f.pub).put("name",f.name)
                .put("remark",f.remark).put("skin",f.skin).put("relay",f.relay).put("color",f.color));
            store.prefs.edit().putString("friends",a.toString()).commit();
        }catch(Exception ignored){}
    }
    /** 解析扫到的名片；成功返回 Friend（未保存），失败返回 null。 */
    public static Friend parseCard(String payload){
        try{
            if(payload==null||!payload.startsWith("xiaobai://friend")) return null;
            Friend f=new Friend(); f.name="小白"; f.skin="cat"; f.relay=RELAYS[0]; f.remark="";
            String q=payload.substring(payload.indexOf('?')+1);
            for(String kv:q.split("&")){
                int eq=kv.indexOf('='); if(eq<0) continue;
                String k=kv.substring(0,eq), v=URLDecoder.decode(kv.substring(eq+1),"UTF-8");
                if(k.equals("pub")) f.pub=v.trim().toLowerCase(Locale.ROOT);
                else if(k.equals("name")) f.name=v;
                else if(k.equals("skin")) f.skin=v;
                else if(k.equals("relay")) f.relay=v;
            }
            if(f.pub==null||f.pub.length()!=64||Ed25519.unhex(f.pub)==null) return null;
            f.color=RING_COLORS[Math.abs(fingerprint(f.pub).hashCode())%RING_COLORS.length];
            return f;
        }catch(Exception e){ return null; }
    }
    /** 保存好友；同名（备注/昵称重名）返回提示让主人改备注。 */
    public static String addFriend(Store store,Friend f,String remark){
        if(f.pub.equals(pubHex(store))) return "这是你自己的名片，不用加自己。";
        List<Friend> list=friends(store);
        String useRemark=remark==null?"":remark.trim();
        for(Friend x:list) if(x.pub.equals(f.pub)){
            if(!useRemark.isEmpty()){ x.remark=useRemark; saveFriends(store,list); }
            return "已经是好友啦："+x.display()+"。";
        }
        boolean dup=false;
        String label=useRemark.isEmpty()?f.name:useRemark;
        for(Friend x:list) if(x.label().equals(label)) dup=true;
        f.remark=useRemark;
        list.add(f); saveFriends(store,list);
        store.addAudit("加好友",f.display()+"（扫码）","成功");
        return "好友加好啦："+f.display()+"（"+XiaobaiView.skinLabel(f.skin)+"形象）。"
            +(dup?"注意：已经有同名的好友了，建议给它改个备注名区分，点好友就能改。":"");
    }
    public static void setRemark(Store store,String pub,String remark){
        List<Friend> list=friends(store);
        for(Friend f:list) if(f.pub.equals(pub)) f.remark=remark==null?"":remark.trim();
        saveFriends(store,list);
        store.addAudit("好友备注",tail(pub)+" 改为「"+remark+"」","成功");
    }
    public static void removeFriend(Store store,String pub){
        List<Friend> list=friends(store);
        Friend hit=null;
        for(Friend f:list) if(f.pub.equals(pub)) hit=f;
        if(hit!=null){ list.remove(hit); saveFriends(store,list);
            store.addAudit("删除好友",hit.display(),"成功"); }
    }
    /** 按备注名/昵称匹配好友（语音发消息/文件用）。 */
    public static List<Friend> match(Store store,String who){
        List<Friend> out=new ArrayList<>();
        if(who==null) return out;
        String w=who.trim();
        for(Friend f:friends(store))
            if(f.label().equals(w)||f.name.equals(w)||f.display().equals(w)) out.add(f);
        if(out.isEmpty())
            for(Friend f:friends(store))
                if(f.label().contains(w)||w.contains(f.label())) out.add(f);
        return out;
    }
    public static String friendsText(Store store){
        List<Friend> list=friends(store);
        if(list.isEmpty()) return "还没有好友。在底部「互联 → 身份与好友互联」出示你的二维码让对方扫，或扫对方的码加好友。";
        StringBuilder sb=new StringBuilder("好友（备注名 + ID尾号，尾号改名不变、冒充不了）：");
        for(Friend f:list) sb.append("\n· ").append(f.display())
            .append("（").append(XiaobaiView.skinLabel(f.skin)).append("形象");
        return sb.toString();
    }
    /** 好友头像：对方形象 + 专属色圈，一眼区分。 */
    public static Bitmap friendAvatar(Context ctx,Friend f,int size){
        Bitmap base;
        try{
            if("dog".equals(f.skin)||"rabbit".equals(f.skin)||"robot".equals(f.skin))
                base=AgentPlus.drawSkin(f.skin);
            else{
                String asset="xiaobai".equals(f.skin)?"xiaobai_avatar.png"
                    :"cat".equals(f.skin)?"xiaocat.png":"xiaopang.png";
                base=android.graphics.BitmapFactory.decodeStream(ctx.getAssets().open(asset));
                if(base==null) base=AgentPlus.drawSkin("dog");
            }
        }catch(Exception e){ base=AgentPlus.drawSkin("dog"); }
        Bitmap out=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas cv=new Canvas(out);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFF4F6FA); cv.drawCircle(size/2f,size/2f,size/2f,p);
        int pad=size/10;
        cv.drawBitmap(base,null,new android.graphics.RectF(pad,pad,size-pad,size-pad),p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(4,size/18f));
        p.setColor(f.color==0?RING_COLORS[0]:f.color);
        cv.drawCircle(size/2f,size/2f,size/2f-p.getStrokeWidth()/2,p);
        return out;
    }
    /** 签名信封：跨网消息端到端签名验真。 */
    public static String sign(Store store,String canonical){
        return Ed25519.hex(Ed25519.sign(seed(store),canonical.getBytes(StandardCharsets.UTF_8)));
    }
    public static boolean verify(String pubHex,String canonical,String sigHex){
        try{
            return Ed25519.verify(Ed25519.unhex(pubHex),
                canonical.getBytes(StandardCharsets.UTF_8),Ed25519.unhex(sigHex));
        }catch(Exception e){ return false; }
    }
}
