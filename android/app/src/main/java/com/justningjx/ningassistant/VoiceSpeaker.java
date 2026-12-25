package com.justningjx.ningassistant;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 小白的嘴巴：逐句朗读，云端语音优先、系统朗读兜底，永不静默失败。
 * - 有硅基流动 Key：CosyVoice 云端合成 mp3 播放（下一句提前合成，不卡顿）
 * - 云端失败/无 Key：退回手机系统中文朗读（若可用）
 * - 两条都不可用：回调 onError 说清原因，界面显示文字
 * stop() 可随时打断（点小白/挂断）。
 */
public class VoiceSpeaker {
    public interface Listener {
        void onSpeakingStart();
        void onSpeakingDone(boolean spokeSomething);
        void onError(String plainMessage);
    }

    private final Context ctx;
    private final Store store;
    private final ExecutorService io = Executors.newCachedThreadPool();
    private final AtomicInteger generation = new AtomicInteger(0);
    private volatile boolean speaking = false;
    private volatile MediaPlayer player;
    private TextToSpeech sysTts;
    private volatile boolean sysReady = false, sysChineseOk = false;
    private volatile CountDownLatch sysLatch;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;

    public VoiceSpeaker(Context ctx, Store store){
        this.ctx = ctx.getApplicationContext();
        this.store = store;
        audioManager = (AudioManager) this.ctx.getSystemService(Context.AUDIO_SERVICE);
        try{
            sysTts = new TextToSpeech(this.ctx, status -> {
                if(status == TextToSpeech.SUCCESS && sysTts != null){
                    sysReady = true;
                    int lang = sysTts.setLanguage(new Locale("zh", "CN"));
                    sysChineseOk = lang != TextToSpeech.LANG_MISSING_DATA
                        && lang != TextToSpeech.LANG_NOT_SUPPORTED;
                    sysTts.setPitch(1.15f);
                    sysTts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                        public void onStart(String id){}
                        public void onError(String id){ CountDownLatch l = sysLatch; if(l != null) l.countDown(); }
                        public void onDone(String id){ CountDownLatch l = sysLatch; if(l != null) l.countDown(); }
                    });
                }
            });
        }catch(Exception ignored){ sysTts = null; }
    }

    public boolean systemChineseOk(){ return sysReady && sysChineseOk; }
    public boolean isSpeaking(){ return speaking; }
    public String diagnostic(){ return TtsClient.diagnostic(store, systemChineseOk()); }

    /** 异步朗读整段文字（聊天朗读/点小白/试听）。 */
    public void speakAsync(final String text, final Listener listener){
        io.execute(() -> speakBlocking(text, listener));
    }

    /**
     * 同步朗读（语音通话循环里用：说完才恢复聆听）。在后台线程调用。
     * 返回是否真的出过声。
     */
    public boolean speakBlocking(String text, Listener listener){
        List<String> sentences = TtsClient.splitSentences(text);
        if(sentences.isEmpty()){
            if(listener != null) listener.onSpeakingDone(false);
            return false;
        }
        final int gen = generation.incrementAndGet();
        speaking = true;
        requestFocus();
        boolean spoke = false;
        String lastError = null;
        try{
            // 云端优先：提前合成下一句，播放不等待
            Future<byte[]> nextAudio = null;
            boolean useCloud = TtsClient.hasCloudKey(store);
            for(int i = 0; i < sentences.size(); i++){
                if(gen != generation.get()) break; // 被打断
                String sentence = sentences.get(i);
                byte[] audio = null;
                if(useCloud){
                    try{
                        if(nextAudio != null) audio = nextAudio.get(70, TimeUnit.SECONDS);
                        else audio = TtsClient.synthesize(store, sentence);
                    }catch(Exception e){
                        lastError = e.getMessage();
                        audio = null;
                    }
                    nextAudio = null;
                    if(audio != null && i + 1 < sentences.size()){
                        final String nxt = sentences.get(i + 1);
                        nextAudio = io.submit(() -> TtsClient.synthesize(store, nxt));
                    }
                }
                if(gen != generation.get()) break;
                if(audio != null){
                    if(!spoke && listener != null) listener.onSpeakingStart();
                    if(playMp3(audio, gen)) spoke = true;
                }else if(systemChineseOk()){
                    if(!spoke && listener != null) listener.onSpeakingStart();
                    if(speakSystem(sentence, gen)) spoke = true;
                }else{
                    if(lastError == null)
                        lastError = "这台手机没有可用的中文朗读，也还没填硅基流动 Key。"
                            + "去「设置 → 模型配置」填一个硅基流动免费 Key，小白就能开口说话了。";
                    break;
                }
            }
        }finally{
            if(gen == generation.get()){
                speaking = false;
                abandonFocus();
            }
        }
        if(!spoke && lastError != null && listener != null) listener.onError(lastError);
        if(listener != null) listener.onSpeakingDone(spoke);
        return spoke;
    }

    private boolean playMp3(byte[] audio, int gen){
        File f = null;
        try{
            f = File.createTempFile("xiaobai-tts", ".mp3", ctx.getCacheDir());
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(audio); fos.close();
            MediaPlayer mp = new MediaPlayer();
            player = mp;
            mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(f.getAbsolutePath());
            final CountDownLatch done = new CountDownLatch(1);
            mp.setOnCompletionListener(m -> done.countDown());
            mp.setOnErrorListener((m, what, extra) -> { done.countDown(); return true; });
            mp.prepare();
            if(gen != generation.get()){ mp.release(); return false; }
            mp.start();
            // 等播放结束（最长 60 秒防挂死），期间可被 stop 打断
            long deadline = System.currentTimeMillis() + 60000;
            while(done.getCount() > 0 && gen == generation.get()
                    && System.currentTimeMillis() < deadline){
                done.await(200, TimeUnit.MILLISECONDS);
            }
            try{ mp.stop(); }catch(Exception ignored){}
            mp.release();
            if(player == mp) player = null;
            return true;
        }catch(Exception e){
            return false;
        }finally{
            if(f != null) try{ f.delete(); }catch(Exception ignored){}
        }
    }

    private boolean speakSystem(String sentence, int gen){
        try{
            sysTts.setLanguage(new Locale("zh", "CN"));
            sysTts.setPitch(1.15f);
            sysTts.setSpeechRate(store.prefs.getFloat("tts_rate", 1.0f));
            sysLatch = new CountDownLatch(1);
            int r = sysTts.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "xiaobai-sys");
            if(r == TextToSpeech.ERROR) return false;
            long deadline = System.currentTimeMillis() + 60000;
            while(sysLatch.getCount() > 0 && gen == generation.get()
                    && System.currentTimeMillis() < deadline){
                sysLatch.await(200, TimeUnit.MILLISECONDS);
            }
            return true;
        }catch(Exception e){ return false; }
    }

    /** 打断朗读（点小白/挂断/新一轮说话）。 */
    public void stop(){
        generation.incrementAndGet();
        speaking = false;
        try{ if(player != null){ player.stop(); player.release(); player = null; } }catch(Exception ignored){}
        try{ if(sysTts != null) sysTts.stop(); }catch(Exception ignored){}
        CountDownLatch l = sysLatch; if(l != null) l.countDown();
        abandonFocus();
    }

    public void shutdown(){
        stop();
        try{ if(sysTts != null) sysTts.shutdown(); }catch(Exception ignored){}
    }

    private void requestFocus(){
        try{
            if(Build.VERSION.SDK_INT >= 26){
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .build();
                audioManager.requestAudioFocus(focusRequest);
            }else{
                audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            }
        }catch(Exception ignored){}
    }
    private void abandonFocus(){
        try{
            if(Build.VERSION.SDK_INT >= 26 && focusRequest != null)
                audioManager.abandonAudioFocusRequest(focusRequest);
            else audioManager.abandonAudioFocus(null);
        }catch(Exception ignored){}
    }
}
