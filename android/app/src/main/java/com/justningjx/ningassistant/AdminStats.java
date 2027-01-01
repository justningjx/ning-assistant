package com.justningjx.ningassistant;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * v0.7.36 管理员数据（入口仅导入官方群发私钥后显示，见 MainActivity）：
 *
 * 1) 官网下载量 = GitHub Release 资产下载计数（公开接口免登录），
 *    按资产文件名分系统，汇总全部 Release。拉不到如实报错，不编造。
 *
 * 2) 小白用户数量 = 匿名报到估算（主人定：不加开关、不给用户展示任何
 *    按钮/入口，默认安装就报到）。每台机器首次启动自动向现有免费公共
 *    MQTT 中继匿名报到，本机生成并持久保存一个随机匿名机器标识，
 *    同一台机器只以这一个标识报到、只计一次避免重复计数；之后周期
 *    心跳（每天至多一次）用同一标识刷新活跃时间，管理员侧按标识去重。
 *    内容最小化：匿名机器标识哈希 + 系统类型 + 版本号（+时间戳供
 *    30 天活跃口径），不含姓名/手机号/位置/聊天等任何个人信息。
 *    重装/清数据会生成新标识（多计一台，见管理员页口径标注）。
 *    心跳格式（供 Windows/macOS/iOS 对齐）：
 *      主题 xiaobai/v1/stats-heartbeat
 *      JSON {"id_hash":"<哈希>","os":"android|ios|windows|macos",
 *            "ver":"0.7.36","ts":<毫秒时间戳>}
 *    另外同一条心跳以保留消息（retained）发到子主题
 *    xiaobai/v1/stats-heartbeat/<id_hash>，这样管理员不在线时中继也
 *    留着每台机器最后一条心跳（同标识覆盖，不重复计数），管理员页订阅
 *    xiaobai/v1/stats-heartbeat/# 即可收集近 30 天活跃的唯一标识数。
 *    边界：估算值——公共中继可能漏计/清掉保留消息，没打开过新版的
 *    机器不计（少计），重装/清数据生成新标识会多计，公共频道任何人
 *    都能发心跳也可能被刷高，仅供参考。
 *    管理员设备还会后台监听统计频道，把听到的心跳存本机（近 30 天），
 *    与刷新时现收集的合并去重。
 */
public class AdminStats {
    public static final String TOPIC = "xiaobai/v1/stats-heartbeat";
    static final long WINDOW_MS = 30L * 24 * 3600 * 1000;
    static final int MAX_SEEN = 50000;
    static volatile boolean collecting = false;
    static volatile Socket collectSock;

    static String timeText(long ts) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date(ts));
    }

    // ---------- 官网下载量（GitHub Release 资产下载计数） ----------
    public static class Downloads {
        public long total, android, ios, windows, macos, other;
        public int releases, assets;
        public long fetchedAt;
        public String text() {
            StringBuilder sb = new StringBuilder();
            sb.append("总量（安装包）：").append(total).append(" 次下载\n");
            sb.append("安卓 Android：").append(android).append("\n");
            sb.append("iOS：").append(ios).append("\n");
            sb.append("Windows：").append(windows).append("\n");
            sb.append("macOS：").append(macos);
            if (other > 0) sb.append("\n其他文件（不计入总量）：").append(other);
            sb.append("\n共 ").append(releases).append(" 个 Release、")
              .append(assets).append(" 个资产文件");
            sb.append("\n数据更新时间：").append(timeText(fetchedAt));
            sb.append("\n来源：GitHub Release 资产下载计数 API（公开数据）\n")
              .append("https://api.github.com/repos/justningjx/ning-assistant/releases");
            return sb.toString();
        }
    }

    /** 按资产文件名分系统：.apk=安卓 .ipa=iOS .exe=Windows .dmg/.app.zip=macOS。 */
    static String classify(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".apk")) return "android";
        if (n.endsWith(".ipa")) return "ios";
        if (n.endsWith(".exe")) return "windows";
        if (n.endsWith(".dmg") || n.endsWith(".app.zip")) return "macos";
        return "other";
    }

    /** v0.7.51 加固：无官方私钥直接拒绝，不拉取管理员数据。 */
    public static Downloads fetchDownloads(Store store) throws Exception {
        if (!Broadcast.hasKey(store))
            throw new Exception("这台小白没有导入官方群发私钥，没有管理员数据。");
        Downloads d = new Downloads();
        for (int page = 1; page <= 10; page++) {
            HttpURLConnection c = (HttpURLConnection) new URL(
                "https://api.github.com/repos/justningjx/ning-assistant/releases"
                + "?per_page=100&page=" + page).openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(20000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "xiaobai-android/" + Updater.CURRENT);
            int code = c.getResponseCode();
            if (code >= 400)
                throw new Exception("GitHub 接口返回 HTTP " + code
                    + (code == 403 ? "（可能触发未登录限流，稍后再刷新）" : "")
                    + "，这次没拉到下载量。");
            String body = new String(readAll(c.getInputStream(), 8 * 1024 * 1024),
                StandardCharsets.UTF_8);
            JSONArray rels = new JSONArray(body);
            for (int i = 0; i < rels.length(); i++) {
                JSONObject r = rels.getJSONObject(i);
                d.releases++;
                JSONArray assets = r.optJSONArray("assets");
                if (assets == null) continue;
                for (int j = 0; j < assets.length(); j++) {
                    JSONObject a = assets.getJSONObject(j);
                    long cnt = a.optLong("download_count", 0);
                    d.assets++;
                    String os = classify(JsonText.str(a, "name"));
                    if ("android".equals(os)) d.android += cnt;
                    else if ("ios".equals(os)) d.ios += cnt;
                    else if ("windows".equals(os)) d.windows += cnt;
                    else if ("macos".equals(os)) d.macos += cnt;
                    else d.other += cnt;
                }
            }
            if (rels.length() < 100) break;
        }
        d.total = d.android + d.ios + d.windows + d.macos;
        d.fetchedAt = System.currentTimeMillis();
        return d;
    }

    static byte[] readAll(InputStream in, int cap) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > cap) throw new Exception("返回数据过大，已停止读取。");
        }
        return out.toByteArray();
    }

    // ---------- 匿名报到（发送端：每台机器，无开关、无用户可见入口） ----------
    /**
     * 匿名机器标识的哈希：随机 ID 本机生成并持久保存（同一台机器终身
     * 同一标识、只计一次），只存本机、不进备份，发出的是哈希。
     * 重装/清数据后本地记录没了，会生成新标识（管理员页已标注此误差）。
     */
    static String machineHash(Store store) throws Exception {
        String id = store.prefs.getString("stats_install_id", "");
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString();
            store.prefs.edit().putString("stats_install_id", id).commit();
        }
        byte[] h = MessageDigest.getInstance("SHA-256")
            .digest(("xiaobai-stats-v1|" + id).getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 16; i++) sb.append(String.format("%02x", h[i] & 0xff));
        return sb.toString(); // 32 位十六进制（128 bit），足够区分设备
    }

    /**
     * 启动时调用（后台线程）：安装后首次启动自动匿名报到（无开关、
     * 无按钮），之后每天至多一次周期心跳，同一机器标识去重只计一次；
     * 失败 1 小时内不重试，下次启动再报。标识先生成持久保存再发送，
     * 没网也不会换标识重复计数。
     */
    public static void maybeHeartbeat(Store store) {
        try {
            long now = System.currentTimeMillis();
            if (now - store.prefs.getLong("stats_hb_last_ok", 0) < 24L * 3600 * 1000) return;
            if (now - store.prefs.getLong("stats_hb_last_try", 0) < 3600L * 1000) return;
            store.prefs.edit().putLong("stats_hb_last_try", now).apply();
            String hash = machineHash(store);
            JSONObject o = new JSONObject().put("id_hash", hash).put("os", "android")
                .put("ver", Updater.CURRENT).put("ts", now);
            byte[] payload = o.toString().getBytes(StandardCharsets.UTF_8);
            int ok = 0;
            for (String host : Identity.RELAYS) {
                try {
                    Socket s = Relay.connect(host,
                        "xiaobai-stats-" + System.currentTimeMillis() % 100000);
                    Relay.publish(s, TOPIC, payload);
                    Relay.publishRetained(s, TOPIC + "/" + hash, payload);
                    Thread.sleep(300);
                    try { Relay.packet(s.getOutputStream(), 0xE0, new byte[0]); }
                    catch (Exception ignored) {}
                    s.close(); ok++;
                } catch (Exception ignored) {}
            }
            if (ok > 0)
                store.prefs.edit().putLong("stats_hb_last_ok", now).apply();
        } catch (Exception ignored) {}
    }


    // ---------- 用户数量（收集端：仅管理员设备） ----------
    public static class Users {
        public long total, android, ios, windows, macos;
        public int relaysOk = -1, received = -1; // -1 = 本机已存数据，未现收集
        public long fetchedAt;
        public String text() {
            StringBuilder sb = new StringBuilder();
            if (total == 0) {
                sb.append("暂无数据：近 30 天还没有收到任何匿名报到。\n")
                  .append("新版刚发布、还没人打开过新版时就是这样，不是出错。\n");
            } else {
                sb.append("总量（近 30 天活跃，估算）：").append(total).append(" 台\n");
                sb.append("安卓 Android：").append(android).append("\n");
                sb.append("iOS：").append(ios).append("\n");
                sb.append("Windows：").append(windows).append("\n");
                sb.append("macOS：").append(macos).append("\n");
            }
            if (relaysOk >= 0)
                sb.append("本次收集：连通 ").append(relaysOk).append("/3 个公共中继，收到 ")
                  .append(received).append(" 条心跳（去重后统计）\n");
            sb.append("数据更新时间：").append(timeText(fetchedAt)).append("\n");
            sb.append("来源：匿名报到频道 ").append(TOPIC)
              .append("（匿名机器标识哈希+系统+版本，无个人信息）\n");
            sb.append("统计口径：每台机器首次启动自动匿名报到，同一机器标识只计一次，"
                + "周期心跳用同一标识去重；近 30 天有心跳算活跃。\n");
            sb.append("估算误差：重装/清数据会生成新标识、多计一台；没打开过新版、"
                + "公共中继漏计或清掉保留消息会少计；公共频道任何人可发心跳，也可能被刷高。仅供参考。");
            return sb.toString();
        }
    }

    static String normOs(String os) {
        String o = os == null ? "" : os.trim().toLowerCase(Locale.ROOT);
        if (o.equals("android")) return "android";
        if (o.equals("ios") || o.equals("iphone") || o.equals("ipad")) return "ios";
        if (o.equals("windows") || o.equals("win")) return "windows";
        if (o.equals("macos") || o.equals("mac") || o.equals("darwin")) return "macos";
        return "";
    }

    /** 记录一条心跳到本机（管理员设备）：校验格式与 30 天窗口，按哈希去重。 */
    static synchronized boolean record(Store store, String json) {
        if (!Broadcast.hasKey(store)) return false; // v0.7.51 无私钥不记录
        try {
            JSONObject o = new JSONObject(json);
            String hash = JsonText.str(o, "id_hash").trim().toLowerCase(Locale.ROOT);
            if (!hash.matches("[0-9a-f]{16,64}")) return false;
            String os = normOs(JsonText.str(o, "os"));
            if (os.isEmpty()) return false;
            long ts = o.optLong("ts", 0);
            if (ts > 0 && ts < 100000000000L) ts *= 1000; // 容错：秒级时间戳
            long now = System.currentTimeMillis();
            if (ts <= 0) ts = now;
            if (ts < now - WINDOW_MS || ts > now + 24L * 3600 * 1000) return false;
            String ver = JsonText.str(o, "ver");
            if (ver.length() > 32) ver = ver.substring(0, 32);
            JSONObject seen = seenMap(store);
            JSONObject old = seen.optJSONObject(hash);
            if (old == null || ts >= old.optLong("ts", 0))
                seen.put(hash, new JSONObject().put("os", os).put("ts", ts).put("ver", ver));
            prune(seen, now);
            store.prefs.edit().putString("stats_seen", seen.toString()).apply();
            return true;
        } catch (Exception e) { return false; }
    }

    static JSONObject seenMap(Store store) {
        try { return new JSONObject(store.prefs.getString("stats_seen", "{}")); }
        catch (Exception e) { return new JSONObject(); }
    }

    static void prune(JSONObject seen, long now) {
        List<String> drop = new ArrayList<>();
        Iterator<String> it = seen.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject v = seen.optJSONObject(k);
            if (v == null || v.optLong("ts", 0) < now - WINDOW_MS) drop.add(k);
        }
        for (String k : drop) seen.remove(k);
        // 防公共频道刷爆本机存储：超上限时丢最旧的
        while (seen.length() > MAX_SEEN) {
            String oldest = null; long oldestTs = Long.MAX_VALUE;
            Iterator<String> it2 = seen.keys();
            while (it2.hasNext()) {
                String k = it2.next();
                long ts = seen.optJSONObject(k).optLong("ts", 0);
                if (ts < oldestTs) { oldestTs = ts; oldest = k; }
            }
            if (oldest == null) break;
            seen.remove(oldest);
        }
    }

    /** 本机已存心跳的统计（打开管理员页先秒显，再现收集刷新）。 */
    public static synchronized Users localUsers(Store store) {
        Users u = new Users();
        long now = System.currentTimeMillis();
        // v0.7.51 加固：无官方私钥不读本机报到记录，返回空统计
        if (!Broadcast.hasKey(store)) { u.fetchedAt = now; return u; }
        JSONObject seen = seenMap(store);
        prune(seen, now);
        store.prefs.edit().putString("stats_seen", seen.toString()).apply();
        Iterator<String> it = seen.keys();
        while (it.hasNext()) {
            JSONObject v = seen.optJSONObject(it.next());
            if (v == null) continue;
            String os = normOs(JsonText.str(v, "os"));
            if ("android".equals(os)) u.android++;
            else if ("ios".equals(os)) u.ios++;
            else if ("windows".equals(os)) u.windows++;
            else if ("macos".equals(os)) u.macos++;
            else continue;
            u.total++;
        }
        u.fetchedAt = now;
        return u;
    }

    static void subscribeStats(Socket s) throws Exception {
        java.io.ByteArrayOutputStream p1 = new java.io.ByteArrayOutputStream();
        p1.write(0); p1.write(1); Relay.writeUtf(p1, TOPIC); p1.write(0);
        Relay.packet(s.getOutputStream(), 0x82, p1.toByteArray());
        java.io.ByteArrayOutputStream p2 = new java.io.ByteArrayOutputStream();
        p2.write(0); p2.write(2); Relay.writeUtf(p2, TOPIC + "/#"); p2.write(0);
        Relay.packet(s.getOutputStream(), 0x82, p2.toByteArray());
    }

    /** 解析一个 MQTT 发布包并记录心跳；不是心跳返回 false。 */
    static boolean handlePacket(Store store, byte[] payload) {
        try {
            if (payload.length < 2) return false;
            int tl = ((payload[0] & 0xff) << 8) | (payload[1] & 0xff);
            if (2 + tl > payload.length) return false;
            String topic = new String(payload, 2, tl, StandardCharsets.UTF_8);
            if (!topic.equals(TOPIC) && !topic.startsWith(TOPIC + "/")) return false;
            String json = new String(payload, 2 + tl, payload.length - 2 - tl,
                StandardCharsets.UTF_8);
            if (json.trim().isEmpty()) return false; // 清除保留消息的空包
            return record(store, json);
        } catch (Exception e) { return false; }
    }

    /** 向三个公共中继现收集约 9 秒（并行），与本机已存合并去重后统计。 */
    public static Users collectUsers(final Store store) {
        // v0.7.51 加固：无官方私钥不收集心跳，返回空统计
        if (!Broadcast.hasKey(store)) {
            Users empty = new Users();
            empty.relaysOk = 0; empty.received = 0;
            empty.fetchedAt = System.currentTimeMillis();
            return empty;
        }
        final AtomicInteger relaysOk = new AtomicInteger(0);
        final AtomicInteger received = new AtomicInteger(0);
        List<Thread> threads = new ArrayList<>();
        for (final String host : Identity.RELAYS) {
            Thread th = new Thread(new Runnable() { public void run() {
                try {
                    Socket s = Relay.connect(host,
                        "xiaobai-stats-collect-" + System.currentTimeMillis() % 100000);
                    relaysOk.incrementAndGet();
                    subscribeStats(s);
                    s.setSoTimeout(1200);
                    InputStream in = s.getInputStream();
                    long deadline = System.currentTimeMillis() + 9000;
                    while (System.currentTimeMillis() < deadline
                            && received.get() < 60000) {
                        int t;
                        try { t = in.read(); }
                        catch (SocketTimeoutException e) { continue; }
                        if (t < 0) break;
                        int len = Relay.readLen(in);
                        if (len < 0 || len > 65536) break;
                        byte[] payload = new byte[len];
                        Relay.readFully(in, payload);
                        if ((t & 0xF0) == 0x30 && handlePacket(store, payload))
                            received.incrementAndGet();
                    }
                    try { Relay.packet(s.getOutputStream(), 0xE0, new byte[0]); }
                    catch (Exception ignored) {}
                    s.close();
                } catch (Exception ignored) {}
            }});
            th.setDaemon(true); th.start(); threads.add(th);
        }
        for (Thread th : threads) {
            try { th.join(15000); } catch (Exception ignored) {}
        }
        Users u = localUsers(store);
        u.relaysOk = relaysOk.get();
        u.received = received.get();
        return u;
    }

    /** 管理员设备后台监听统计频道（应用打开期间），听到的心跳存本机。 */
    public static synchronized void startCollectListen(final Store store) {
        if (!Broadcast.hasKey(store) || collecting) return;
        collecting = true;
        Thread th = new Thread(new Runnable() { public void run() {
            int relayIdx = 0;
            while (collecting && Broadcast.hasKey(store)) {
                try {
                    Socket s = Relay.connect(
                        Identity.RELAYS[relayIdx % Identity.RELAYS.length],
                        "xiaobai-stats-listen-" + System.currentTimeMillis() % 100000);
                    collectSock = s; s.setSoTimeout(70000);
                    subscribeStats(s);
                    InputStream in = s.getInputStream();
                    long lastPing = System.currentTimeMillis();
                    while (collecting && Broadcast.hasKey(store)) {
                        if (in.available() == 0) {
                            if (System.currentTimeMillis() - lastPing > 50000) {
                                Relay.packet(s.getOutputStream(), 0xC0, new byte[0]);
                                lastPing = System.currentTimeMillis();
                            }
                            Thread.sleep(400); continue;
                        }
                        int t = in.read(); if (t < 0) break;
                        int len = Relay.readLen(in);
                        if (len < 0 || len > 65536) break;
                        byte[] payload = new byte[len];
                        Relay.readFully(in, payload);
                        if ((t & 0xF0) == 0x30) handlePacket(store, payload);
                    }
                    s.close();
                } catch (Exception e) {
                    if (!collecting) break;
                    relayIdx++;
                    try { Thread.sleep(8000); } catch (Exception ignored) {}
                }
            }
            collecting = false;
        }}, "xiaobai-stats-collect");
        th.setDaemon(true); th.start();
    }

    public static synchronized void stopCollectListen() {
        collecting = false;
        try { if (collectSock != null) collectSock.close(); } catch (Exception ignored) {}
    }
}
