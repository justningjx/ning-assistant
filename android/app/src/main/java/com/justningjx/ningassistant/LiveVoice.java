package com.justningjx.ningassistant;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.SSLSocketFactory;

/**
 * 实时语音：
 * 1) Gemini Live（WebSocket BidiGenerateContent）真·实时语音到语音，可打断；
 * 2) 无 Gemini Key 时 VAD 连续聆听：自动断句 -> 云端转写 -> 流式回复逐句朗读。
 * 零第三方依赖：WebSocket 客户端手写（握手/帧/分片/ping-pong）。
 */
public class LiveVoice {
    public interface Listener {
        void onState(String state);            // 聆听中/思考中/说话中/连接中
        void onUserText(String text, boolean isFinal);
        void onAssistantText(String text, boolean isFinal);
        void onSegment(byte[] wav);            // VAD 模式：一句话的 WAV
        void onLevel(float level);             // 0..1 音量
        void onError(String msg);
        default void onBargeIn(){} // v0.7.0 说话/思考时用户开口打断
    }

    // ================= 最小 WebSocket 客户端 =================
    static class Ws {
        interface Handler { void onText(String s); void onClose(String why); }
        private Socket socket; private OutputStream out; private volatile boolean open;
        private final Handler handler; private final SecureRandom rnd = new SecureRandom();
        Ws(Handler h){ handler = h; }

        void connect(String host, String path) throws Exception {
            socket = SSLSocketFactory.getDefault().createSocket(host, 443);
            socket.setSoTimeout(0);
            out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            byte[] kb = new byte[16]; rnd.nextBytes(kb);
            String key = Base64.encodeToString(kb, Base64.NO_WRAP);
            String req = "GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\n"
                + "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + key + "\r\nSec-WebSocket-Version: 13\r\n\r\n";
            out.write(req.getBytes(StandardCharsets.UTF_8)); out.flush();
            StringBuilder head = new StringBuilder();
            int matched = 0;
            while (matched < 4) {
                int b = in.read();
                if (b < 0) throw new IOException("连接被关闭");
                head.append((char) b);
                matched = (b == '\r' || b == '\n') ? matched + 1 : 0;
                if (head.length() > 8192) throw new IOException("握手响应异常");
            }
            if (!head.toString().contains("101"))
                throw new IOException("WebSocket 握手失败：" + head.toString().split("\r\n")[0]);
            open = true;
            Thread t = new Thread(() -> readLoop(in), "ws-read");
            t.setDaemon(true); t.start();
        }

        private void readLoop(InputStream in) {
            ByteArrayOutputStream frag = new ByteArrayOutputStream();
            try {
                DataInputStream din = new DataInputStream(in);
                while (open) {
                    int b0 = din.read(); if (b0 < 0) break;
                    int b1 = din.read(); if (b1 < 0) break;
                    boolean fin = (b0 & 0x80) != 0;
                    int op = b0 & 0x0F;
                    long len = b1 & 0x7F;
                    if (len == 126) len = din.readUnsignedShort();
                    else if (len == 127) len = din.readLong();
                    boolean masked = (b1 & 0x80) != 0;
                    byte[] mask = new byte[4];
                    if (masked) din.readFully(mask);
                    byte[] payload = new byte[(int) len];
                    din.readFully(payload);
                    if (masked) for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i % 4];
                    if (op == 9) { sendFrame(10, payload); continue; }        // ping->pong
                    if (op == 8) { break; }                                    // close
                    if (op == 1 || op == 2 || op == 0) {
                        frag.write(payload);
                        if (fin) {
                            handler.onText(new String(frag.toByteArray(), StandardCharsets.UTF_8));
                            frag.reset();
                        }
                    }
                }
            } catch (Exception ignored) {}
            boolean was = open; open = false;
            if (was) handler.onClose("连接已断开");
        }

        synchronized void sendText(String s) throws IOException { sendFrame(1, s.getBytes(StandardCharsets.UTF_8)); }

        private synchronized void sendFrame(int op, byte[] payload) throws IOException {
            if (!open) throw new IOException("未连接");
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(0x80 | op);
            int len = payload.length;
            if (len < 126) f.write(0x80 | len);
            else if (len < 65536) { f.write(0x80 | 126); f.write(len >> 8); f.write(len); }
            else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write((int) (len >> (8 * i)) & 0xFF); }
            byte[] mask = new byte[4]; rnd.nextBytes(mask);
            f.write(mask);
            for (int i = 0; i < len; i++) f.write(payload[i] ^ mask[i % 4]);
            out.write(f.toByteArray()); out.flush();
        }

        void close() {
            open = false;
            try { sendFrameRawClose(); } catch (Exception ignored) {}
            try { socket.close(); } catch (Exception ignored) {}
        }
        private void sendFrameRawClose() throws IOException {
            // open 已置 false 时 sendFrame 会拒绝，这里直接写 close 帧
            byte[] mask = new byte[4]; rnd.nextBytes(mask);
            out.write(new byte[]{(byte) 0x88, (byte) 0x80, mask[0], mask[1], mask[2], mask[3]});
            out.flush();
        }
        boolean isOpen(){ return open; }
    }

    // ================= Gemini Live =================
    public static class GeminiLive {
        private final Listener listener;
        private Ws ws; private AudioRecord mic; private AudioTrack speaker;
        private volatile boolean running = false, setupDone = false;
        private final ExecutorService io = Executors.newCachedThreadPool();
        private String model;
        private static final String[] MODELS = {
            "gemini-live-2.5-flash-native-audio", "gemini-4-live", "gemini-2.0-flash-live-001"};

        public GeminiLive(Listener l){ listener = l; }

        public void start(final String apiKey) {
            running = true;
            listener.onState("连接中");
            io.execute(() -> {
                Exception last = null;
                for (String m : MODELS) {
                    if (!running) return;
                    try { connectOnce(apiKey, m); return; }
                    catch (Exception e) { last = e; }
                }
                if (running) listener.onError("实时语音连不上（" +
                    (last == null ? "未知错误" : last.getMessage()) +
                    "）。Gemini 在国内通常需要代理；没有代理可以改用硅基流动 Key 走近实时模式。");
            });
        }

        private void connectOnce(final String apiKey, final String modelName) throws Exception {
            model = modelName; setupDone = false;
            final Object lock = new Object();
            final String[] fail = {null};
            ws = new Ws(new Ws.Handler() {
                public void onText(String s){ handleServer(s, lock, fail); }
                public void onClose(String why){
                    if (!setupDone) { synchronized (lock) { fail[0] = why; lock.notifyAll(); } }
                    else if (running) listener.onError("实时语音连接断开了，挂断重拨试试。");
                }
            });
            String path = "/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=" + apiKey;
            ws.connect("generativelanguage.googleapis.com", path);
            JSONObject setup = new JSONObject().put("setup", new JSONObject()
                .put("model", "models/" + modelName)
                .put("generationConfig", new JSONObject()
                    .put("responseModalities", new JSONArray().put("AUDIO"))
                    .put("speechConfig", new JSONObject().put("voiceConfig",
                        new JSONObject().put("prebuiltVoiceConfig",
                            new JSONObject().put("voiceName", "Kore")))))
                .put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text",
                        "你是小白，白色圆脸胖乎乎的个人 AI 助手。用中文像朋友一样简短自然地聊天，"
                        + "回答口语化、不要太长，用户打断时立刻停下来听。"))))
                .put("inputAudioTranscription", new JSONObject())
                .put("outputAudioTranscription", new JSONObject()));
            ws.sendText(setup.toString());
            synchronized (lock) { lock.wait(15000); }
            if (!setupDone) {
                try { ws.close(); } catch (Exception ignored) {}
                throw new IOException(fail[0] == null ? "模型 " + modelName + " 无响应" : fail[0]);
            }
            startMic();
            listener.onState("聆听中");
        }

        private void handleServer(String s, Object lock, String[] fail) {
            try {
                JSONObject o = new JSONObject(s);
                if (o.has("setupComplete")) {
                    setupDone = true;
                    synchronized (lock) { lock.notifyAll(); }
                    return;
                }
                if (o.has("error")) {
                    String msg = o.optJSONObject("error") == null ? "服务错误"
                        : JsonText.str(o.getJSONObject("error"),"message","服务错误");
                    if (!setupDone) { synchronized (lock) { fail[0] = msg; lock.notifyAll(); } }
                    else listener.onError("实时语音出错：" + msg);
                    return;
                }
                JSONObject sc = o.optJSONObject("serverContent");
                if (sc == null) return;
                if (sc.optBoolean("interrupted")) {
                    if (speaker != null) { try { speaker.pause(); speaker.flush(); speaker.play(); } catch (Exception ignored) {} }
                    listener.onState("聆听中");
                }
                JSONObject inT = sc.optJSONObject("inputTranscription");
                if (inT != null && !JsonText.str(inT,"text", "").isEmpty())
                    listener.onUserText(JsonText.str(inT,"text"), false);
                JSONObject outT = sc.optJSONObject("outputTranscription");
                if (outT != null && !JsonText.str(outT,"text", "").isEmpty()) {
                    listener.onAssistantText(JsonText.str(outT,"text"), false);
                    listener.onState("说话中");
                }
                JSONObject turn = sc.optJSONObject("modelTurn");
                if (turn != null) {
                    JSONArray parts = turn.optJSONArray("parts");
                    if (parts != null) for (int i = 0; i < parts.length(); i++) {
                        JSONObject inline = parts.getJSONObject(i).optJSONObject("inlineData");
                        if (inline != null && !JsonText.str(inline,"data", "").isEmpty()) {
                            byte[] pcm = Base64.decode(JsonText.str(inline,"data"), Base64.DEFAULT);
                            playPcm24k(pcm);
                            listener.onState("说话中");
                        }
                    }
                }
                if (sc.optBoolean("turnComplete")) {
                    listener.onAssistantText("", true);
                    listener.onState("聆听中");
                }
            } catch (Exception ignored) {}
        }

        private void startMic() {
            int rate = 16000;
            int buf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(buf, rate));
            mic.startRecording();
            Thread t = new Thread(() -> {
                byte[] chunk = new byte[3200]; // 100ms
                while (running && ws != null && ws.isOpen()) {
                    int n = mic.read(chunk, 0, chunk.length);
                    if (n <= 0) continue;
                    listener.onLevel(level(chunk, n));
                    try {
                        JSONObject msg = new JSONObject().put("realtimeInput",
                            new JSONObject().put("audio", new JSONObject()
                                .put("data", Base64.encodeToString(chunk, 0, n, Base64.NO_WRAP))
                                .put("mimeType", "audio/pcm;rate=16000")));
                        ws.sendText(msg.toString());
                    } catch (Exception e) { break; }
                }
            }, "live-mic");
            t.setDaemon(true); t.start();
        }

        private synchronized void playPcm24k(byte[] pcm) {
            if (speaker == null) {
                int rate = 24000;
                int buf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
                speaker = new AudioTrack(AudioManager.STREAM_MUSIC, rate,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(buf, rate), AudioTrack.MODE_STREAM);
                speaker.play();
            }
            speaker.write(pcm, 0, pcm.length);
        }

        public void stop() {
            running = false;
            try { if (mic != null) { mic.stop(); mic.release(); } } catch (Exception ignored) {}
            try { if (speaker != null) { speaker.stop(); speaker.release(); } } catch (Exception ignored) {}
            try { if (ws != null) ws.close(); } catch (Exception ignored) {}
            mic = null; speaker = null; ws = null;
        }
    }

    // ================= VAD 连续聆听（近实时兜底） =================
    public static class VadListener {
        private final Listener listener;
        private AudioRecord mic;
        private volatile boolean running = false, paused = false;
        private volatile boolean bargeIn = false; // 小白说话/思考时仍监听打断
        public void setBargeIn(boolean b){ bargeIn=b; }
        public VadListener(Listener l){ listener = l; }
        public void setPaused(boolean p){ paused = p; }

        public void start() {
            running = true;
            Thread t = new Thread(this::loop, "vad");
            t.setDaemon(true); t.start();
        }
        public void stop() {
            running = false;
            try { if (mic != null) { mic.stop(); mic.release(); } } catch (Exception ignored) {}
            mic = null;
        }

        private void loop() {
            int rate = 16000;
            int buf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(buf, rate * 2));
            if (mic.getState() != AudioRecord.STATE_INITIALIZED) {
                listener.onError("麦克风启动失败，检查录音权限。");
                return;
            }
            mic.startRecording();
            listener.onState("聆听中");
            byte[] chunk = new byte[640]; // v0.7.0 20ms细粒度，断句判定更快
            ByteArrayOutputStream seg = new ByteArrayOutputStream();
            ByteArrayOutputStream preRoll = new ByteArrayOutputStream();
            boolean inSpeech = false;
            long speechStart = 0, lastVoice = 0, bargeStart = 0;
            double noiseFloor = 300;
            while (running) {
                int n = mic.read(chunk, 0, chunk.length);
                if (n <= 0) continue;
                double rms = rms(chunk, n);
                listener.onLevel((float) Math.min(1, rms / 6000));
                long now0 = System.currentTimeMillis();
                if (paused) {
                    // v0.7.0 打断即停：小白说话/思考时，用户大声持续开口约200ms即判定打断，
                    // 并从打断处开始收音（预滚保留），不用等小白说完再重复。
                    // 阈值取高防扬声器回声误触发（VOICE_COMMUNICATION 自带回声消除）。
                    if (bargeIn && rms > Math.max(2200, noiseFloor * 5)) {
                        if (bargeStart == 0) bargeStart = now0;
                        preRoll.write(chunk, 0, n);
                        if (now0 - bargeStart >= 160) {
                            bargeStart = 0; paused = false; inSpeech = true;
                            speechStart = now0; lastVoice = now0;
                            seg.reset(); byte[] pre = preRoll.toByteArray();
                            seg.write(pre, 0, pre.length); preRoll.reset();
                            listener.onBargeIn();
                            listener.onState("聆听中");
                        }
                    } else { bargeStart = 0; inSpeech = false; seg.reset(); preRoll.reset(); }
                    continue;
                }
                long now = System.currentTimeMillis();
                double threshold = Math.max(550, noiseFloor * 2.6); // v0.6.2 更灵敏
                if (!inSpeech) {
                    noiseFloor = noiseFloor * 0.95 + Math.min(rms, 1200) * 0.05;
                    preRoll.write(chunk, 0, n);
                    if (preRoll.size() > rate * 2 / 2) { // 只留约 0.5s 预滚
                        byte[] all = preRoll.toByteArray();
                        preRoll.reset();
                        preRoll.write(all, all.length - rate, rate);
                    }
                    if (rms > threshold) {
                        inSpeech = true; speechStart = now; lastVoice = now;
                        seg.reset();
                        byte[] pre = preRoll.toByteArray();
                        seg.write(pre, 0, pre.length);
                        listener.onState("聆听中");
                    }
                } else {
                    seg.write(chunk, 0, n);
                    if (rms > threshold * 0.7) lastVoice = now;
                    long endpointMs = (now - speechStart < 1200) ? 220 : 260; // v0.7.5 自适应断句：短句220ms/长句260ms
                    boolean silenceEnd = now - lastVoice > endpointMs;
                    boolean tooLong = now - speechStart > 30000;
                    if (silenceEnd || tooLong) {
                        inSpeech = false;
                        long dur = now - speechStart;
                        byte[] pcm = seg.toByteArray();
                        seg.reset(); preRoll.reset();
                        if (dur >= 250 && pcm.length > rate / 2) {
                            listener.onState("思考中");
                            listener.onSegment(wav(trimSilence(pcm, rate), rate)); // 剪掉首尾静音，上传转写更快
                        } else listener.onState("聆听中");
                    }
                }
            }
        }

        /** 剪首尾静音（各留约80ms），减小上传体积、转写更快。 */
        static byte[] trimSilence(byte[] pcm, int rate) {
            int frame = rate / 50; // 20ms
            int first = -1, last = -1;
            for (int off = 0; off + frame * 2 <= pcm.length; off += frame * 2) {
                if (frameRms(pcm, off, frame * 2) > 500) {
                    if (first < 0) first = off;
                    last = off + frame * 2;
                }
            }
            if (first < 0) return pcm;
            int pad = rate * 2 * 40 / 1000; // v0.7.5 首尾只留40ms，上传更小
            int from = Math.max(0, first - pad), to = Math.min(pcm.length, last + pad);
            byte[] out = new byte[to - from];
            System.arraycopy(pcm, from, out, 0, out.length);
            return out;
        }
        static double frameRms(byte[] pcm, int off, int len) {
            long sum = 0; int count = len / 2;
            for (int i = off; i + 1 < off + len && i + 1 < pcm.length; i += 2) {
                int s = (pcm[i] & 0xFF) | (pcm[i + 1] << 8);
                sum += (long) s * s;
            }
            return count == 0 ? 0 : Math.sqrt((double) sum / count);
        }
        static byte[] wav(byte[] pcm, int rate) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try {
                o.write("RIFF".getBytes(StandardCharsets.UTF_8));
                writeIntLE(o, 36 + pcm.length);
                o.write("WAVEfmt ".getBytes(StandardCharsets.UTF_8));
                writeIntLE(o, 16); writeShortLE(o, 1); writeShortLE(o, 1);
                writeIntLE(o, rate); writeIntLE(o, rate * 2);
                writeShortLE(o, 2); writeShortLE(o, 16);
                o.write("data".getBytes(StandardCharsets.UTF_8));
                writeIntLE(o, pcm.length);
                o.write(pcm);
            } catch (IOException ignored) {}
            return o.toByteArray();
        }
        static void writeIntLE(ByteArrayOutputStream o, int v) {
            o.write(v & 0xFF); o.write((v >> 8) & 0xFF); o.write((v >> 16) & 0xFF); o.write((v >> 24) & 0xFF);
        }
        static void writeShortLE(ByteArrayOutputStream o, int v) {
            o.write(v & 0xFF); o.write((v >> 8) & 0xFF);
        }
    }

    static double rms(byte[] pcm, int n) {
        long sum = 0; int count = n / 2;
        for (int i = 0; i + 1 < n; i += 2) {
            int s = (pcm[i] & 0xFF) | (pcm[i + 1] << 8);
            sum += (long) s * s;
        }
        return count == 0 ? 0 : Math.sqrt((double) sum / count);
    }
    static float level(byte[] pcm, int n){ return (float) Math.min(1, rms(pcm, n) / 6000); }
}
