package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * v0.7.21 本机视频合成：图片 Ken Burns 推拉摇移 + 字幕 + 系统 TTS 配音，
 * MediaCodec H.264 + AAC 编码、MediaMuxer 封装 MP4，全部在手机端完成，
 * 不依赖电脑/服务器、不依赖 GMS（华为卓易通可用系统编解码器）。
 * 诚实标注：这是图片动效视频，不是 AI 生成的真视频画面。
 */
public class VideoMaker {
    static final int W = 540, H = 960, FPS = 24, SECONDS = 6;

    /** 把一张图做成 6 秒竖屏 MP4（540x960）。caption 同时做字幕和配音文案。 */
    public static File makeLocal(Context ctx, Bitmap src, String caption, File out) throws Exception {
        if (src == null) throw new Exception("没有可用图片");
        if (caption == null || caption.trim().isEmpty()) caption = "小白为你生成";
        caption = caption.trim();
        if (caption.length() > 60) caption = caption.substring(0, 60);
        out.getParentFile().mkdirs();
        // 1) TTS 配音（失败就用静音轨，视频照样出）
        Pcm pcm = synthesize(ctx, caption);
        if (pcm == null) pcm = Pcm.silence(22050, SECONDS);
        // 2) 编码封装
        encode(src, caption, pcm, out);
        return out;
    }

    static class Pcm {
        byte[] data; int sampleRate; int channels;
        static Pcm silence(int rate, int sec) {
            Pcm p = new Pcm(); p.sampleRate = rate; p.channels = 1;
            p.data = new byte[rate * sec * 2]; return p;
        }
    }

    static Pcm synthesize(Context ctx, final String text) {
        try {
            final File wav = new File(ctx.getCacheDir(), "xiaobai_tts_" + System.currentTimeMillis() + ".wav");
            final CountDownLatch ready = new CountDownLatch(1);
            final CountDownLatch done = new CountDownLatch(1);
            final TextToSpeech[] holder = new TextToSpeech[1];
            TextToSpeech tts = new TextToSpeech(ctx.getApplicationContext(), status -> ready.countDown());
            holder[0] = tts;
            if (!ready.await(8, TimeUnit.SECONDS)) { tts.shutdown(); return null; }
            try { tts.setLanguage(Locale.CHINA); } catch (Exception ignored) {}
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                public void onStart(String id) {}
                public void onDone(String id) { done.countDown(); }
                public void onError(String id) { done.countDown(); }
            });
            Bundle params = new Bundle();
            int r = tts.synthesizeToFile(text, params, wav, "xiaobai-video");
            if (r != TextToSpeech.SUCCESS) { tts.shutdown(); return null; }
            done.await(20, TimeUnit.SECONDS);
            tts.shutdown();
            if (!wav.exists() || wav.length() < 100) return null;
            Pcm p = parseWav(wav);
            wav.delete();
            return p;
        } catch (Exception e) { return null; }
    }

    /** 解析 PCM16 WAV（系统 TTS 输出），跳过非 data 块。 */
    static Pcm parseWav(File f) throws Exception {
        byte[] all = new byte[(int) f.length()];
        FileInputStream in = new FileInputStream(f);
        int off = 0, n;
        while ((n = in.read(all, off, all.length - off)) > 0) off += n;
        in.close();
        if (all.length < 44 || all[0] != 'R' || all[1] != 'I') return null;
        Pcm p = new Pcm(); p.channels = 1; p.sampleRate = 22050;
        int pos = 12;
        while (pos + 8 <= all.length) {
            String id = new String(all, pos, 4, "ASCII");
            int size = le32(all, pos + 4);
            if ("fmt ".equals(id) && pos + 8 + 16 <= all.length) {
                p.channels = le16(all, pos + 10);
                p.sampleRate = le32(all, pos + 12);
            } else if ("data".equals(id)) {
                int len = Math.min(size, all.length - (pos + 8));
                p.data = new byte[len];
                System.arraycopy(all, pos + 8, p.data, 0, len);
                if (p.channels < 1 || p.channels > 2) p.channels = 1;
                if (p.sampleRate < 8000 || p.sampleRate > 48000) p.sampleRate = 22050;
                return p;
            }
            pos += 8 + size + (size % 2);
        }
        return null;
    }
    static int le16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }
    static int le32(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | ((b[o + 3] & 0xff) << 24);
    }

    static void encode(Bitmap src, String caption, Pcm pcm, File out) throws Exception {
        MediaFormat vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H);
        vf.setInteger(MediaFormat.KEY_COLOR_FORMAT,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        vf.setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000);
        vf.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        vf.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
        MediaCodec venc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        venc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);

        MediaFormat af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,
            pcm.sampleRate, pcm.channels);
        af.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        af.setInteger(MediaFormat.KEY_BIT_RATE, 64_000);
        af.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
        MediaCodec aenc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        aenc.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);

        MediaMuxer muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        venc.start(); aenc.start();
        int vTrack = -1, aTrack = -1;
        boolean muxStarted = false;
        int totalFrames = FPS * SECONDS;
        int frameIdx = 0, audioOff = 0;
        boolean vInputDone = false, aInputDone = false, vDone = false, aDone = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        Bitmap frame = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[W * H];
        long deadline = System.currentTimeMillis() + 180_000;
        try {
            while ((!vDone || !aDone) && System.currentTimeMillis() < deadline) {
                // 喂视频帧
                if (!vInputDone) {
                    int idx = venc.dequeueInputBuffer(10_000);
                    if (idx >= 0) {
                        if (frameIdx < totalFrames) {
                            drawFrame(src, caption, frame, (float) frameIdx / (totalFrames - 1));
                            Image img = venc.getInputImage(idx);
                            if (img != null) {
                                frame.getPixels(pixels, 0, W, 0, 0, W, H);
                                fillYuv(img, pixels);
                            }
                            venc.queueInputBuffer(idx, 0, W * H * 3 / 2,
                                frameIdx * 1_000_000L / FPS, 0);
                            frameIdx++;
                        } else {
                            venc.queueInputBuffer(idx, 0, 0,
                                totalFrames * 1_000_000L / FPS, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            vInputDone = true;
                        }
                    }
                }
                // 喂音频
                if (!aInputDone) {
                    int idx = aenc.dequeueInputBuffer(10_000);
                    if (idx >= 0) {
                        ByteBuffer buf = aenc.getInputBuffer(idx);
                        buf.clear();
                        int chunk = Math.min(buf.capacity(), pcm.data.length - audioOff);
                        if (chunk > 0) {
                            buf.put(pcm.data, audioOff, chunk);
                            long pts = (long) audioOff / (pcm.channels * 2) * 1_000_000L / pcm.sampleRate;
                            aenc.queueInputBuffer(idx, 0, chunk, pts, 0);
                            audioOff += chunk;
                        } else {
                            long pts = (long) audioOff / (pcm.channels * 2) * 1_000_000L / pcm.sampleRate;
                            aenc.queueInputBuffer(idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            aInputDone = true;
                        }
                    }
                }
                // 收视频
                int o = venc.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    vTrack = muxer.addTrack(venc.getOutputFormat());
                    if (aTrack >= 0 && !muxStarted) { muxer.start(); muxStarted = true; }
                } else if (o >= 0) {
                    ByteBuffer buf = venc.getOutputBuffer(o);
                    if (muxStarted && info.size > 0
                        && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size);
                        muxer.writeSampleData(vTrack, buf, info);
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) vDone = true;
                    venc.releaseOutputBuffer(o, false);
                }
                // 收音频
                o = aenc.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    aTrack = muxer.addTrack(aenc.getOutputFormat());
                    if (vTrack >= 0 && !muxStarted) { muxer.start(); muxStarted = true; }
                } else if (o >= 0) {
                    ByteBuffer buf = aenc.getOutputBuffer(o);
                    if (muxStarted && info.size > 0
                        && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size);
                        muxer.writeSampleData(aTrack, buf, info);
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) aDone = true;
                    aenc.releaseOutputBuffer(o, false);
                }
            }
        } finally {
            try { venc.stop(); } catch (Exception ignored) {}
            try { aenc.stop(); } catch (Exception ignored) {}
            venc.release(); aenc.release();
            if (muxStarted) { try { muxer.stop(); } catch (Exception ignored) {} }
            muxer.release();
            frame.recycle();
        }
        if (!muxStarted || out.length() < 10_000) throw new Exception("本机编码失败");
    }

    /** Ken Burns：缓慢推近 + 轻微横移，底部渐变 + 字幕。t=0..1 */
    static void drawFrame(Bitmap src, String caption, Bitmap frame, float t) {
        Canvas c = new Canvas(frame);
        c.drawColor(Color.BLACK);
        float scale = Math.max((float) W / src.getWidth(), (float) H / src.getHeight())
            * (1.06f + 0.16f * t);
        float dw = src.getWidth() * scale, dh = src.getHeight() * scale;
        float dx = (W - dw) / 2f + (t - 0.5f) * W * 0.06f;
        float dy = (H - dh) / 2f - t * H * 0.03f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, null, new RectF(dx, dy, dx + dw, dy + dh), p);
        // 底部渐变压暗，字幕看得清
        Paint g = new Paint();
        g.setShader(new LinearGradient(0, H * 0.62f, 0, H,
            Color.TRANSPARENT, 0xB3000000, Shader.TileMode.CLAMP));
        c.drawRect(0, H * 0.62f, W, H, g);
        // 字幕（自动换行，最多3行）
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.WHITE); tp.setTextSize(40f);
        tp.setShadowLayer(6f, 0, 2f, 0xAA000000);
        java.util.List<String> lines = wrap(caption, tp, W - 64);
        float y = H - 56 - (lines.size() - 1) * 52;
        for (String line : lines) {
            float x = (W - tp.measureText(line)) / 2f;
            c.drawText(line, x, y, tp);
            y += 52;
        }
        // 小水印
        Paint wp = new Paint(Paint.ANTI_ALIAS_FLAG);
        wp.setColor(0xCCFFFFFF); wp.setTextSize(26f);
        wp.setShadowLayer(4f, 0, 1f, 0x88000000);
        c.drawText("小白生成", 28, 52, wp);
    }

    static java.util.List<String> wrap(String s, Paint p, float maxW) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        String cur = "";
        for (int i = 0; i < s.length(); i++) {
            String ch = s.substring(i, i + 1);
            if (p.measureText(cur + ch) > maxW && !cur.isEmpty()) {
                lines.add(cur); cur = ch;
                if (lines.size() >= 3) break;
            } else cur += ch;
        }
        if (!cur.isEmpty() && lines.size() < 3) lines.add(cur);
        if (lines.isEmpty()) lines.add(s);
        return lines;
    }

    /** ARGB -> YUV420（BT.601 limited），按 Image 平面 stride 写入。 */
    static void fillYuv(Image img, int[] px) {
        Image.Plane[] planes = img.getPlanes();
        ByteBuffer yBuf = planes[0].getBuffer();
        int yStride = planes[0].getRowStride();
        for (int row = 0; row < H; row++) {
            int base = row * W, out = row * yStride;
            for (int col = 0; col < W; col++) {
                int c = px[base + col];
                int r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, b = c & 0xff;
                int y = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
                yBuf.put(out + col, (byte) clamp(y));
            }
        }
        for (int pi = 1; pi <= 2; pi++) {
            ByteBuffer buf = planes[pi].getBuffer();
            int rowStride = planes[pi].getRowStride();
            int pixStride = planes[pi].getPixelStride();
            for (int row = 0; row < H / 2; row++) {
                for (int col = 0; col < W / 2; col++) {
                    int c = px[(row * 2) * W + col * 2];
                    int r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, b = c & 0xff;
                    int v = pi == 1
                        ? ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128
                        : ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                    buf.put(row * rowStride + col * pixStride, (byte) clamp(v));
                }
            }
        }
    }
    static int clamp(int v) { return v < 0 ? 0 : Math.min(v, 255); }
}
