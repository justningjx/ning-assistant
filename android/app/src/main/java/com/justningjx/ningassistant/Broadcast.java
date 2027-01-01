package com.justningjx.ningassistant;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.7.35 官方群发（签名特权，防冒充是核心）：
 * 官方 Ed25519 公钥硬编码在所有安装版里，只认这把公钥验签；
 * 私钥只在作者手里（单独文件交付），绝不进 APK/仓库/官网/备份。
 * 只有导入了私钥的小白才出现群发入口；没私钥的人伪造的公告验签不过、直接丢弃。
 * 频道：免费公共 MQTT 中继的官方话题，发送用保留消息（retained），
 * 离线用户下次打开小白也能收到最后一条公告；同一条按消息 ID 去重只提醒一次。
 * 边界：公共中继无保障，可能延迟/丢消息，重要更新仍靠官网扫描提醒兜底；
 * 群发只发公告，不收集用户信息、不带跟踪。
 */
public class Broadcast {
    /** 官方群发公钥（可公开）。私钥在作者手里，泄露=特权被盗，换钥匙需发新版。 */
    public static final String OFFICIAL_PUB =
        "f9b8b7e1576f93039df91e574495b192e15b77de791f10434b797367c344f3dd";
    public static final String TOPIC = "xiaobai/v1/official-broadcast";
    static final String KEY_PREF = "broadcast_key_seed"; // 备份导出/导入必须排除此项
    static volatile boolean listening = false;
    static volatile Socket listenSock;

    public static class Notice {
        public String id, type, version, title, body; public long ts;
        public boolean isVersion(){ return "version".equals(type); }
        public String timeText(){
            return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(ts));
        }
    }

    static String canonical(String id,String type,String version,long ts,String title,String body){
        return "xiaobai-broadcast-v1|"+id+"|"+type+"|"+version+"|"+ts+"|"+title+"|"+body;
    }

    // ---------- 接收端（每个小白默认开启，可在设置里关） ----------
    public static boolean receiveOn(Store store){
        return store.prefs.getBoolean("broadcast_on", true);
    }
    public static synchronized String startListen(final Context ctx, final Store store){
        if(!receiveOn(store)) return "官方公告接收已关闭（设置 → 更新与自我进化里可打开）。";
        if(listening) return "官方公告接收已开启。";
        listening = true;
        Thread th = new Thread(new Runnable(){ public void run(){
            int relayIdx = 0;
            while(listening){
                try{
                    Socket s = Relay.connect(Identity.RELAYS[relayIdx % Identity.RELAYS.length],
                        "xiaobai-bcast-" + Identity.myId(store) + "-" + System.currentTimeMillis() % 100000);
                    listenSock = s; s.setSoTimeout(70000);
                    Relay.subscribe(s, TOPIC);
                    InputStream in = s.getInputStream();
                    long lastPing = System.currentTimeMillis();
                    while(listening){
                        if(in.available() == 0){
                            if(System.currentTimeMillis() - lastPing > 50000){
                                Relay.packet(s.getOutputStream(), 0xC0, new byte[0]);
                                lastPing = System.currentTimeMillis();
                            }
                            Thread.sleep(400); continue;
                        }
                        int t = in.read(); if(t < 0) break;
                        int len = Relay.readLen(in); byte[] payload = new byte[len];
                        Relay.readFully(in, payload);
                        if((t & 0xF0) == 0x30){
                            int tl = ((payload[0] & 0xff) << 8) | (payload[1] & 0xff);
                            String json = new String(payload, 2 + tl, payload.length - 2 - tl,
                                StandardCharsets.UTF_8);
                            handle(ctx, store, json);
                        }
                    }
                    s.close();
                }catch(Exception e){
                    if(!listening) break;
                    relayIdx++; // 换一个公共中继兜底
                    try{ Thread.sleep(8000); }catch(Exception ignored){}
                }
            }
        }}, "xiaobai-broadcast");
        th.setDaemon(true); th.start();
        return "官方公告接收已开启（默认开，设置里可关）。";
    }
    public static synchronized String stopListen(){
        listening = false;
        try{ if(listenSock != null) listenSock.close(); }catch(Exception ignored){}
        return "官方公告接收已关闭。";
    }

    /** 收到公告：先验签，验不过直接丢弃；验过按 ID 去重，只提醒一次。 */
    static void handle(Context ctx, Store store, String json){
        try{
            JSONObject o = new JSONObject(json);
            Notice n = new Notice();
            n.id = JsonText.str(o, "id"); n.type = JsonText.str(o, "type", "notice");
            n.version = JsonText.str(o, "version"); n.title = JsonText.str(o, "title");
            n.body = JsonText.str(o, "body"); n.ts = o.optLong("ts", 0);
            String sig = JsonText.str(o, "sig");
            if(n.id.isEmpty() || n.title.isEmpty()) return;
            boolean ok = Ed25519.verify(Ed25519.unhex(OFFICIAL_PUB),
                canonical(n.id, n.type, n.version, n.ts, n.title, n.body)
                    .getBytes(StandardCharsets.UTF_8),
                Ed25519.unhex(sig));
            if(!ok){
                store.addAudit("官方公告", "签名验真失败，已丢弃（疑似冒充）", n.title);
                return;
            }
            if(seen(store, n.id)) return; // 同一条只提醒一次（含保留消息重投）
            markSeen(store, n.id);
            saveHistory(store, n);
            String head = "📢 小白官方公告：" + n.title;
            String text = n.body + "\n（" + n.timeText() + "）"
                + (n.isVersion() && Updater.compare(n.version, Updater.CURRENT) > 0
                    ? "\n新版 v" + n.version + " 已发布，点下面的「去更新」就能更新。\n[[UPDATE:" + n.version + "]]"
                    : "");
            // v0.7.44 公告（含新版本介绍）直接进主聊天，不只写动态、不下方蹦字
            ReminderReceiver.remind(ctx, head, text, head + "\n" + text);
            store.addAudit("官方公告", n.title, "已验签并提醒");
        }catch(Exception ignored){}
    }
    static boolean seen(Store store, String id){
        try{
            JSONArray a = new JSONArray(store.prefs.getString("broadcast_seen", "[]"));
            for(int i = 0; i < a.length(); i++) if(id.equals(a.optString(i))) return true;
        }catch(Exception ignored){}
        return false;
    }
    static void markSeen(Store store, String id){
        try{
            JSONArray a = new JSONArray(store.prefs.getString("broadcast_seen", "[]"));
            a.put(id);
            while(a.length() > 100) a.remove(0);
            store.prefs.edit().putString("broadcast_seen", a.toString()).apply();
        }catch(Exception ignored){}
    }
    static void saveHistory(Store store, Notice n){
        try{
            JSONArray a = new JSONArray(store.prefs.getString("broadcast_history", "[]"));
            a.put(new JSONObject().put("id", n.id).put("type", n.type)
                .put("version", n.version).put("title", n.title).put("body", n.body)
                .put("ts", n.ts));
            while(a.length() > 50) a.remove(0);
            store.prefs.edit().putString("broadcast_history", a.toString()).apply();
        }catch(Exception ignored){}
    }
    /** 公告历史（新到旧）。 */
    public static List<Notice> history(Store store){
        List<Notice> out = new ArrayList<>();
        try{
            JSONArray a = new JSONArray(store.prefs.getString("broadcast_history", "[]"));
            for(int i = a.length() - 1; i >= 0; i--){
                JSONObject o = a.getJSONObject(i); Notice n = new Notice();
                n.id = JsonText.str(o, "id"); n.type = JsonText.str(o, "type", "notice");
                n.version = JsonText.str(o, "version"); n.title = JsonText.str(o, "title");
                n.body = JsonText.str(o, "body"); n.ts = o.optLong("ts", 0);
                out.add(n);
            }
        }catch(Exception ignored){}
        return out;
    }

    // ---------- 发送端（特权：导入私钥才解锁） ----------
    // v0.7.51 加固：hasKey 不能只验 64 位长度——伪造任意 64 位字符串
    // 就能解锁管理员/群发界面。必须由种子派生公钥且与官方公钥完全一致
    // 才算持有私钥。派生结果按种子字符串缓存，避免界面频繁调用时重复计算；
    // 种子一变（导入/移除/被篡改）缓存自动失效、重新派生校验。
    private static volatile String cachedSeed = null;
    private static volatile boolean cachedOk = false;
    public static boolean hasKey(Store store){
        if(store == null || store.prefs == null) return false;
        String seed = store.prefs.getString(KEY_PREF, "");
        if(seed == null || seed.length() != 64){
            cachedSeed = seed; cachedOk = false; return false;
        }
        if(seed.equals(cachedSeed)) return cachedOk;
        boolean ok = false;
        try{
            byte[] raw = Ed25519.unhex(seed.toLowerCase(Locale.ROOT));
            ok = raw != null && raw.length == 32
                && OFFICIAL_PUB.equals(Ed25519.hex(Ed25519.publicKey(raw)));
        }catch(Exception ignored){ ok = false; }
        cachedSeed = seed; cachedOk = ok;
        return ok;
    }
    /** 导入私钥：可粘贴整份私钥文件内容或只粘种子行；公钥对不上直接拒绝。 */
    public static String importKey(Store store, String text){
        if(text == null) return "先把私钥文件内容粘贴进来。";
        Matcher m = Pattern.compile("[0-9a-fA-F]{64}").matcher(text);
        while(m.find()){
            String cand = m.group().toLowerCase(Locale.ROOT);
            if(cand.equals(OFFICIAL_PUB)) continue; // 文件里也写了公钥，跳过
            try{
                String pub = Ed25519.hex(Ed25519.publicKey(Ed25519.unhex(cand)));
                if(pub.equals(OFFICIAL_PUB)){
                    store.prefs.edit().putString(KEY_PREF, cand).commit();
                    cachedSeed = cand; cachedOk = true;
                    store.addAudit("官方群发", "导入群发私钥，群发入口已解锁", "成功");
                    return "群发特权已解锁。现在可以在下面写公告群发给所有小白用户了。私钥只存在这台手机上，不进备份、不会上传。";
                }
            }catch(Exception ignored){}
        }
        return "没找到能对上官方公钥的私钥，没有导入。请确认粘贴的是 xiaobai-broadcast-key.txt 的内容。";
    }
    public static String removeKey(Store store){
        store.prefs.edit().remove(KEY_PREF).commit();
        cachedSeed = null; cachedOk = false;
        store.addAudit("官方群发", "移除本机群发私钥", "成功");
        return "已移除这台手机上的群发私钥，群发入口已关闭。私钥文件请继续保管好。";
    }
    /** 群发公告：私钥签名后发到三个公共中继的官方频道（保留消息，离线用户上线也能收到最后一条）。 */
    public static String send(Store store, String title, String body, boolean isVersion, String version){
        if(!hasKey(store)) return "这台小白没有导入官方群发私钥，不能群发。";
        title = title == null ? "" : title.trim();
        body = body == null ? "" : body.trim();
        version = version == null ? "" : version.trim().replaceFirst("^v", "");
        if(title.isEmpty() || body.isEmpty()) return "标题和正文都要写。";
        if(isVersion && version.isEmpty()) return "新版本介绍要填版本号，如 0.7.35。";
        try{
            String id = UUID.randomUUID().toString();
            long ts = System.currentTimeMillis();
            String type = isVersion ? "version" : "notice";
            byte[] seed = Ed25519.unhex(store.prefs.getString(KEY_PREF, ""));
            String sig = Ed25519.hex(Ed25519.sign(seed,
                canonical(id, type, version, ts, title, body).getBytes(StandardCharsets.UTF_8)));
            JSONObject o = new JSONObject().put("id", id).put("type", type)
                .put("version", version).put("title", title).put("body", body)
                .put("ts", ts).put("sig", sig);
            byte[] payload = o.toString().getBytes(StandardCharsets.UTF_8);
            int okCount = 0; String lastErr = "";
            for(String host : Identity.RELAYS){
                try{
                    Socket s = Relay.connect(host,
                        "xiaobai-bcast-send-" + System.currentTimeMillis() % 100000);
                    Relay.publishRetained(s, TOPIC, payload);
                    Thread.sleep(300);
                    try{ Relay.packet(s.getOutputStream(), 0xE0, new byte[0]); }catch(Exception ignored){}
                    s.close(); okCount++;
                }catch(Exception e){ lastErr = e.getMessage(); }
            }
            if(okCount == 0)
                return "没发出去：公共中继都连不上（" + lastErr + "）。检查网络后重试，公告内容还在输入框里。";
            // 自己也记一条历史并标已读，避免保留消息回投时给自己弹提醒
            Notice n = new Notice(); n.id = id; n.type = type; n.version = version;
            n.title = title; n.body = body; n.ts = ts;
            markSeen(store, id); saveHistory(store, n);
            store.addAudit("官方群发", title, "已签名发出（" + okCount + "/3 个中继）");
            return "公告已群发（签名发出，成功投递 " + okCount + "/3 个公共中继）。在线的小白马上收到，离线的下次打开小白会收到这一条。公共中继无保障，重要更新请同时发官网新版，官网扫描提醒会兜底。";
        }catch(Exception e){ return "群发失败：" + e.getMessage(); }
    }
}
