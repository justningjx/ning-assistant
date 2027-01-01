package com.justningjx.ningassistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.view.Window;
import android.view.WindowManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.BitmapShader;
import android.graphics.Shader;
import android.graphics.Matrix;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 小白 v0.6.3 —— 单个助手，界面与 Muse App 一致：
 * 主聊天 / 动态 / 点子 / 目标 / 小白互联功能，更多：资源库 / 连接器 / 创建空间，旁聊。
 * 连接器直连微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/汽水音乐。
 * 体验与架构为原创高仿实现，大脑是用户自选的免费大模型。
 */
public class MainActivity extends Activity {
    int BG, CARD, CARD2, TEXT, SUB, ACCENT, MINE, PILL, PRIMARY, ON_PRIMARY, LINE, BTN;
    boolean dark;
    Store store;
    FrameLayout appRoot, content, callLayer, drawerLayer;
    String pageId = "chat";
    String chatDraft = "";
    boolean reorderMode = false;
    final ExecutorService io = Executors.newCachedThreadPool();
    VoiceSpeaker speaker; boolean ttsOn = false;
    MediaRecorder recorder; File recordFile; long recordStartMs; boolean recording=false;
    Button callMicBtn; Boolean pendingVoiceForCall=null;
    final Handler uiHandler=new Handler(Looper.getMainLooper());
    String pendingImageBase64 = null; Bitmap pendingBitmap = null;
    // v0.7.39 附件（相机/照片/视频/文件）：选中先预览，可逐个删除，发送后清空
    static class Attachment{
        String kind,name,path,mime,text,base64; Bitmap thumb;
        Attachment(String kind,String name,String path){this.kind=kind;this.name=name;this.path=path;}
    }
    final List<Attachment> pendingAttachments=new ArrayList<>();
    LinearLayout attachPreviewRow; HorizontalScrollView attachPreviewScroll;
    FrameLayout composerSendBtn; File cameraPhotoFile;
    // 当前会话（主聊天或旁聊）
    Store.Conversation conv;
    LinearLayout chatMsgs; ScrollView chatScroll; EditText chatInput;
    XiaobaiView chatMascot, headerMascot;
    TextView headerNamePill; TextView headerStatusPill; String headerBaseName="小白";
    Runnable statusAnim; int statusDots=0; // v0.7.24 顶栏「工作中」省略号动画
    View emptyHero; View emptyOptions; // v0.6.2 有消息后隐藏空状态
    boolean inSettingsSub=false, unlocked=false;
    // 语音通话（悬浮层，叠在聊天界面上方）
    volatile boolean callActive = false;
    volatile boolean callMuted=false, callExpanded=true, geminiSuspendedByMute=false;
    volatile int callEpoch=0;
    String callStateText="聆听中";
    TextView callStatus; XiaobaiView callMascot;
    LiveVoice.GeminiLive geminiLive; LiveVoice.VadListener vadListener;
    volatile boolean vadBusy=false, dictating=false;
    volatile java.util.function.Consumer<String> earlySpeakSink=null; // v0.6.2 通话逐句早播
    final StringBuilder liveUserBuf=new StringBuilder(), liveAsstBuf=new StringBuilder();
    final java.util.Set<Thread> callThreads=Collections.synchronizedSet(new java.util.HashSet<Thread>());
    // 小停止按钮 + 真实取消：状态只在顶栏胶囊显示，不再叠大任务卡（主人截图要求）
    Button stopTaskBtn;
    volatile int cancelEpoch=0;
    // v0.7.18 审批范围：本次聊天都允许的工具（借鉴 nanoMuse 审批作用域思路，本机内存，关 App 失效）
    final java.util.Set<String> sessionGrants=Collections.synchronizedSet(new java.util.HashSet<String>());
    int activeTasks=0, taskSeq=0;
    String taskTitleText="", taskStepText="";
    final java.util.Set<Thread> taskThreads=Collections.synchronizedSet(new java.util.HashSet<Thread>());
    // 声音设置卡：试听选择与当前启用分开
    String previewVoiceId=null, currentVoiceId=null;
    LinearLayout voiceOptionsBox; TextView voiceCardSub; Icons previewIcon;
    MediaPlayer previewPlayer; volatile boolean previewing=false;
    final Object previewLock=new Object();
    // v0.7.44 提醒只进主聊天：前台状态供 ReminderReceiver 判断是否需要系统通知栏兜底
    private static volatile boolean appForeground=false;
    private static java.lang.ref.WeakReference<MainActivity> currentRef;
    static boolean isAppForeground(){ return appForeground; }
    /** 提醒已写入主聊天：正在主聊天就即时刷新滚到底（生成中只追加气泡，不重建丢流式）。 */
    static void onReminderPosted(String chatText){
        MainActivity a=currentRef==null?null:currentRef.get();
        if(a==null) return;
        a.runOnUiThread(()->{
            if(!"chat".equals(a.pageId)||a.conv==null||!"main".equals(a.conv.id)) return;
            if(a.activeTasks>0||a.callActive){
                if(a.chatMsgs!=null) a.addBubble("小白",chatText,false);
                a.conv=a.store.conversation("main");
            }else{
                a.conv=a.store.conversation("main");
                a.showChat(); // showChat 末尾滚到底
            }
        });
    }
    @Override protected void onResume(){ super.onResume(); appForeground=true; currentRef=new java.lang.ref.WeakReference<>(this); }
    @Override protected void onPause(){ appForeground=false; super.onPause(); }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent); setIntent(intent);
        if(intent!=null&&intent.getBooleanExtra("open_main_chat",false)){
            conv=store.conversation("main"); showChat();
        }
    }

    static final String[][] MENU = {
        {"chat","chat","主聊天"},
        {"feed","feed","动态"},
        {"ideas","bulb","点子"},
        {"goals","goal","目标"},
        {"connect","connect","小白互联功能"},
    };
    static final String[][] MORE = {
        {"library","library","资源库"},
        {"connectors","plug","连接器"},
        {"spaces","space","创建空间"},
    };
    static final String[][] TABS = {
        {"chat","chat","主聊天"},
        {"feed","feed","动态"},
        {"ideas","bulb","点子"},
        {"goals","goal","目标"},
        {"connect","connect","互联"},
    };

    void applyTheme(){
        dark = store.prefs.getBoolean("dark_mode", false);
        if(dark){
            BG=0xFF0B1220; CARD=0xD91C2738; CARD2=0xCC26344A; TEXT=0xFFF5F5F7;
            SUB=0xFF9A9AA2; ACCENT=0xFF2DD4BF; MINE=0xFF26262E;
            PILL=0xFF26262E; BTN=0xFF26262E; PRIMARY=0xFFF5F5F7; ON_PRIMARY=0xFF111111; LINE=0xFF2A2A32;
        } else {
            BG=0xFFF2F7FF; CARD=0xE6FFFFFF; CARD2=0xD9EAF2FF; TEXT=0xFF111111;
            SUB=0xFF8A8A8E; ACCENT=0xFF0F766E; MINE=0xFFEDEEF0;
            PILL=0xD9EAF2FF; BTN=0xE6FFFFFF; PRIMARY=0xFF111111; ON_PRIMARY=0xFFFFFFFF; LINE=0xFFE8E8EA;
        }
    }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    GradientDrawable round(int color,int radius){
        GradientDrawable g=new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radius)); return g;
    }
    /** v0.7.50 鸿蒙沉浸光感：浅蓝渐变+三处柔光光晕，毛玻璃卡片透出光感。 */
    android.graphics.drawable.Drawable glowBg(){
        GradientDrawable base=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            dark?new int[]{0xFF0B1220,0xFF12233F,0xFF1B2A4A}
                :new int[]{0xFFE3F0FF,0xFFF7FAFF,0xFFFFF0F3});
        GradientDrawable g1=new GradientDrawable(); g1.setShape(GradientDrawable.OVAL);
        g1.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g1.setColors(dark?new int[]{0x553B82F6,0x003B82F6}:new int[]{0x668EC5FF,0x008EC5FF});
        GradientDrawable g2=new GradientDrawable(); g2.setShape(GradientDrawable.OVAL);
        g2.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g2.setColors(dark?new int[]{0x44A855F7,0x00A855F7}:new int[]{0x55FFC7D6,0x00FFC7D6});
        GradientDrawable g3=new GradientDrawable(); g3.setShape(GradientDrawable.OVAL);
        g3.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g3.setColors(dark?new int[]{0x332DD4BF,0x002DD4BF}:new int[]{0x44B8F1E4,0x00B8F1E4});
        android.graphics.drawable.LayerDrawable ld=new android.graphics.drawable.LayerDrawable(
            new android.graphics.drawable.Drawable[]{base,g1,g2,g3});
        ld.setLayerInset(1,-dp(120),-dp(160),dp(120),dp(420));
        ld.setLayerInset(2,dp(140),dp(240),-dp(140),dp(200));
        ld.setLayerInset(3,-dp(100),dp(520),dp(220),-dp(120));
        return ld;
    }
    GradientDrawable circle(int color){
        GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(color); return g;
    }
    TextView tv(String s,int size,int color,boolean bold){
        // 中央显示守卫：任何路径（聊天/惊喜/点子/动态/简报）的文本都不显示 null 刷屏
        TextView t=new TextView(this); t.setText(JsonText.clean(s)); t.setTextSize(size); t.setTextColor(color);
        if(bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    /** v0.7.44 全部按钮统一完整显示：去掉系统默认阴影动画（底部两角阴影残影/底边被裁），
     *  1dp 描边保证四边完整；所有 btn() 按钮（含返回/折叠/选项/通话外按钮）一致。 */
    GradientDrawable roundStroke(int color,int radius){
        GradientDrawable g=round(color,radius);
        g.setStroke(Math.max(1,dp(1)),color==PRIMARY?color:LINE);
        return g;
    }
    Button btn(String s,int bg,int fg){
        Button b=new Button(this); b.setText(s); b.setTextColor(fg); b.setTextSize(15);
        b.setBackground(roundStroke(bg,14)); b.setAllCaps(false);
        b.setStateListAnimator(null); b.setElevation(0); b.setTranslationZ(0);
        b.setPadding(dp(14),dp(10),dp(14),dp(10)); return b;
    }
    Button iconBtn(String s,int size){
        Button b=btn(s,BG,TEXT); b.setTextSize(size);
        GradientDrawable ic=circle(CARD); ic.setStroke(Math.max(1,dp(1)),LINE);
        b.setBackground(ic); b.setPadding(0,0,0,0);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(46),dp(46)));
        return b;
    }
    Icons icon(String name,int sizeDp,int color,boolean filled){
        Icons i=new Icons(this,name,color,filled);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp),dp(sizeDp)));
        return i;
    }
    /** 圆形线条图标按钮（汉堡/设置/新建等）。 */
    FrameLayout circleIconBtn(String name,int bg,int btnDp,int iconDp){
        FrameLayout f=new FrameLayout(this);
        GradientDrawable cb=circle(bg); cb.setStroke(Math.max(1,dp(1)),LINE);
        f.setBackground(cb); f.setElevation(0);
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(btnDp),dp(btnDp)));
        Icons i=icon(name,iconDp,TEXT,false);
        FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(iconDp),dp(iconDp));
        ip.gravity=Gravity.CENTER;
        f.addView(i,ip);
        f.setClickable(true); f.setFocusable(true);
        return f;
    }
    EditText input(String hint,boolean multi){
        EditText e=new EditText(this); e.setHint(hint); e.setHintTextColor(SUB); e.setTextColor(TEXT);
        e.setBackground(round(CARD,14)); e.setPadding(dp(14),dp(12),dp(14),dp(12)); e.setTextSize(15);
        if(multi){ e.setMinLines(2); e.setGravity(Gravity.TOP); }
        return e;
    }
    LinearLayout.LayoutParams lp(int w,int h,int top){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h); p.topMargin=dp(top); return p;
    }
    void toast(String s){ Toast.makeText(this,JsonText.clean(s),Toast.LENGTH_LONG).show(); }
    String fmtTime(long ts){
        return new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(ts));
    }
    ScrollView page(LinearLayout col){
        ScrollView s=new ScrollView(this); s.setBackground(glowBg());
        s.setClipToPadding(false); s.setClipChildren(false);
        col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(20),dp(10),dp(20),dp(28));
        s.addView(col); return s;
    }
    XiaobaiView makeMascot(int wDp,int hDp,boolean draggable){
        XiaobaiView m=new XiaobaiView(this);
        m.setAnimate(store.prefs.getBoolean("mascot_animate",true));
        m.setDraggable(draggable);
        m.setListener(new XiaobaiView.Listener(){
            public void onPoke(String phrase){ speakPhrase(phrase); }
            public void onLongPress(){ if(!callActive) showVoiceCall(); }
        });
        m.setLayoutParams(new LinearLayout.LayoutParams(dp(wDp),dp(hDp)));
        return m;
    }
    /** 点小白互动：不出字，直接语音说话（受「声音和虚拟形象」里开关控制）。 */
    void speakPhrase(String phrase){
        if(!store.prefs.getBoolean("mascot_voice",true)) return;
        if(speaker!=null) speaker.speakAsync(phrase,null); // 云端语音优先，华为机也能出声
    }
    /** 底部五页签（与截图一致）：主聊天 / 动态 / 点子 / 目标 / 互联。 */
    View bottomTabs(String active){
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackground(glowBg());
        View hair=new View(this); hair.setBackgroundColor(LINE);
        wrap.addView(hair,new LinearLayout.LayoutParams(-1,Math.max(1,dp(1))));
        LinearLayout bar=new LinearLayout(this);
        bar.setPadding(dp(18),dp(9),dp(18),dp(12));
        for(String[] t:TABS){
            LinearLayout item=new LinearLayout(this); item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            boolean sel=t[0].equals(active);
            item.addView(icon(t[1],30,sel?TEXT:SUB,sel));
            item.setContentDescription(t[2]);
            final String id=t[0];
            item.setOnClickListener(v->navigate(id));
            bar.addView(item,new LinearLayout.LayoutParams(0,-2,1));
        }
        wrap.addView(bar);
        return wrap;
    }
    /** 普通页面外壳：汉堡 + 标题 + 内容 + 底部页签。 */
    View shell(String title, View body, String tabId){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(glowBg());
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14),dp(12),dp(16),dp(4));
        FrameLayout burger=circleIconBtn("menu",BTN,46,22);
        burger.setOnClickListener(v->openDrawer());
        bar.addView(burger);
        TextView t=tv(title,19,TEXT,true);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1); tp.leftMargin=dp(12);
        bar.addView(t,tp);
        root.addView(bar);
        root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        if(tabId!=null) root.addView(bottomTabs(tabId));
        return root;
    }
    void setPage(String id, View v){
        pageId=id; content.removeAllViews(); content.addView(v); closeDrawer();
    }
    void navigate(String id){
        switch(id){
            case "chat": conv=store.conversation("main"); showChat(); break;
            case "feed": showFeed(); break;
            case "ideas": showIdeas(); break;
            case "goals": showGoals(); break;
            case "connect": showConnect(); break;
            case "library": showLibrary(); break;
            case "connectors": showConnectors(); break;
            case "spaces": showSpaces(); break;
            case "settings": showSettings(); break;
            case "search": showSearch(); break;
            case "gift": showGift(); break;
            case "agent": showAgentHub(); break;
            case "identity": showIdentityConnect(); break;
            default: conv=store.conversation("main"); showChat();
        }
    }

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        store = new Store(this);
        applyTheme();
        conv = store.conversation("main");
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        ttsOn = store.prefs.getBoolean("tts_on",false);
        Birthdays.check(this); Birthdays.scheduleDaily(this); ChatClient.warmUp(store); // 生日本机检查：当天问候/提前一天提醒
        RoutineReceiver.scheduleAll(this); // v0.7.18 例行任务续上（本机 AlarmManager，无服务器）
        proactiveCheck(); // v0.7.18 主动性：每天首次打开汇总未完成任务/例行到动态
        speaker = new VoiceSpeaker(this, store); // 云端 CosyVoice 优先，系统朗读兜底
        FrameLayout root=new FrameLayout(this); root.setBackground(glowBg());
        appRoot=root;
        content=new FrameLayout(this);
        root.addView(content,new FrameLayout.LayoutParams(-1,-1));
        // 语音通话悬浮层：叠在聊天上方，不整屏替换；本身不拦截触摸，只有头像/按钮可点
        callLayer=new FrameLayout(this); callLayer.setVisibility(View.GONE);
        root.addView(callLayer,new FrameLayout.LayoutParams(-1,-1));
        drawerLayer=new FrameLayout(this); drawerLayer.setVisibility(View.GONE);
        root.addView(drawerLayer,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);
        if(store.prefs.getBoolean("applock_enabled",false)
                && !store.prefs.getString("applock_pin","").isEmpty() && !unlocked)
            showLock();
        else showChat();
        // v0.7.28 启动自动检查更新（可关）+ 跨网互联恢复监听
        if(store.prefs.getBoolean("relay_on",false)) Relay.startListen(this,store);
        // v0.7.35 官方公告接收默认开启（验签通过才提醒，设置里可关）
        Broadcast.startListen(this,store);
        // v0.7.36 匿名报到：无开关、无用户可见按钮，首次启动自动报到，
        // 同一机器标识只计一次、周期心跳同标识去重；
        // 管理员设备（导入群发私钥）额外后台收集报到供管理员页统计
        AdminStats.startCollectListen(store);
        io.execute(()->AdminStats.maybeHeartbeat(store));
        // v0.7.31 官网扫描：启动时扫、每天至多一次（可关）；官网版本更高才提醒，
        // 相同/更低绝不提醒（防降级误报）；无网/解析不到静默跳过。
        io.execute(()->{
            boolean bannered=false;
            try{
                if(store.prefs.getBoolean("site_scan_on",true)
                    && System.currentTimeMillis()-store.prefs.getLong("site_scan_last",0)>24L*3600*1000){
                    Updater.Info site=Updater.scanSite();
                    store.prefs.edit().putLong("site_scan_last",System.currentTimeMillis())
                        .putString("site_latest",site==null?"":site.tag).apply();
                    if(site!=null&&site.newer
                        && !site.tag.equals(store.prefs.getString("site_ignored_version",""))
                        && !site.tag.equals(store.prefs.getString("site_reminded_version",""))
                        && System.currentTimeMillis()>store.prefs.getLong("site_snooze_until",0)){
                        bannered=true;
                        store.prefs.edit().putString("site_reminded_version",site.tag).apply();
                        // v0.7.44 更新提醒直接进主聊天带去更新按钮，不弹窗、不下方蹦字
                        ReminderReceiver.remind(this,"小白有新版 v"+site.tag,
                            "官网已更新到 v"+site.tag+"，点开小白在主聊天里更新。",
                            "主人，小白有新版 v"+site.tag+"（你装的是 v"+Updater.CURRENT+"）。"
                            +(site.notes==null||site.notes.isEmpty()?"":"\n\n"+site.notes)
                            +"\n\n点下面的「去更新」就能下载更新，下载后系统安装界面需要你点确认。\n[[UPDATE:"+site.tag+"]]");
                    }
                }
            }catch(Exception ignored){}
            try{
                if(!bannered&&store.prefs.getBoolean("auto_update_check",true)){
                    Updater.Info info=Updater.check();
                    if(info.newer&&!info.tag.equals(store.prefs.getString("auto_reminded_version",""))){
                        store.prefs.edit().putString("auto_reminded_version",info.tag).apply();
                        ReminderReceiver.remind(this,"小白有新版 v"+info.tag,
                            "点开小白在主聊天里更新。",
                            "主人，小白有新版 v"+info.tag+"（你装的是 v"+Updater.CURRENT+"）。点下面的「去更新」就能下载更新，下载后系统安装界面需要你点确认。\n[[UPDATE:"+info.tag+"]]");
                    }
                }
            }catch(Exception ignored){}
        });
    }
    @Override protected void onDestroy(){
        callActive=false; callEpoch++; cancelEpoch++;
        stopLiveVoice(); restoreMicMute(); stopPreview();
        if(speaker!=null) speaker.shutdown();
        super.onDestroy();
    }
    private float swipeStartX=-1, swipeStartY=-1;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e){
        switch(e.getActionMasked()){
            case android.view.MotionEvent.ACTION_DOWN:
                swipeStartX=e.getX(); swipeStartY=e.getY(); break;
            case android.view.MotionEvent.ACTION_UP:
                if(swipeStartX>=0){
                    float dx=e.getX()-swipeStartX, dy=Math.abs(e.getY()-swipeStartY);
                    if(dy<dp(60)){
                        if(drawerLayer.getVisibility()!=View.VISIBLE
                                && swipeStartX<dp(28) && dx>dp(70)) openDrawer();
                        else if(drawerLayer.getVisibility()==View.VISIBLE && dx<-dp(70)) closeDrawer();
                    }
                }
                swipeStartX=-1; break;
        }
        return super.dispatchTouchEvent(e);
    }
    @Override public void onBackPressed(){
        if(drawerLayer.getVisibility()==View.VISIBLE){ closeDrawer(); return; }
        if(callActive){ endCall(); return; }
        if(pageId.equals("settings") && inSettingsSub){ showSettings(); return; }
        if(pageId.equals("lock")){ return; }
        if(!pageId.equals("chat")){ navigate("chat"); return; }
        super.onBackPressed();
    }

    // ================= 左侧边栏（与截图一致） =================
    List<String[]> orderedMenu(){
        List<String> order=store.sidebarOrder();
        List<String[]> out=new ArrayList<>();
        for(String id:order) for(String[] m:MENU) if(m[0].equals(id) && !out.contains(m)) out.add(m);
        for(String[] m:MENU) if(!out.contains(m)) out.add(m);
        return out;
    }
    LinearLayout drawerRow(String icon,String label,boolean sel){
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        if(sel) row.setBackground(round(PILL,16));
        row.setPadding(dp(14),dp(12),dp(10),dp(12));
        row.addView(icon(icon,25,TEXT,sel));
        TextView lab=tv(label,20,TEXT,false);
        lab.setSingleLine(true); lab.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labLp=new LinearLayout.LayoutParams(0,-2,1); labLp.leftMargin=dp(15);
        row.addView(lab,labLp);
        return row;
    }
    View divider(){
        View v=new View(this); v.setBackgroundColor(LINE);
        v.setLayoutParams(lp(-1,Math.max(1,dp(1)),18));
        return v;
    }
    void openDrawer(){
        drawerLayer.removeAllViews();
        View scrim=new View(this); scrim.setBackgroundColor(0x66000000);
        scrim.setOnClickListener(v->closeDrawer());
        drawerLayer.addView(scrim,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout panelRoot=new LinearLayout(this); panelRoot.setOrientation(LinearLayout.VERTICAL);
        panelRoot.setBackground(glowBg());
        ScrollView panelScroll=new ScrollView(this); panelScroll.setClipToPadding(false); panelScroll.setClipChildren(false);
        LinearLayout panel=new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22),dp(40),dp(14),dp(16));
        LinearLayout header=new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(XiaobaiView.avatarView(this,56));
        TextView titleView=tv("小白",32,TEXT,true);
        LinearLayout.LayoutParams tvLp=new LinearLayout.LayoutParams(0,-2,1); tvLp.leftMargin=dp(10);
        header.addView(titleView,tvLp);
        panel.addView(header);
        panel.addView(tv("选项卡",15,SUB,false),lp(-1,-2,30));
        panel.addView(tv(reorderMode?"点 ↑ ↓ 调整顺序，点任意项完成":"你可以长按来重新排序",16,SUB,false),lp(-1,-2,10));
        List<String[]> menu=orderedMenu();
        for(int i=0;i<menu.size();i++){
            final String[] m=menu.get(i); final int idx=i;
            LinearLayout row=drawerRow(m[1],m[2],m[0].equals(pageId));
            if(reorderMode){
                Button up=btn("↑",CARD2,TEXT); up.setTextSize(16);
                up.setOnClickListener(v->moveMenu(idx,-1));
                Button down=btn("↓",CARD2,TEXT); down.setTextSize(16);
                down.setOnClickListener(v->moveMenu(idx,1));
                row.addView(up); row.addView(down);
            }
            row.setOnClickListener(v->{
                if(reorderMode){ reorderMode=false; openDrawer(); return; }
                navigate(m[0]);
            });
            row.setOnLongClickListener(v->{ reorderMode=true; openDrawer(); return true; });
            panel.addView(row,lp(-1,-2,6));
        }
        panel.addView(divider());
        panel.addView(tv("更多",15,SUB,false),lp(-1,-2,18));
        for(String[] m:MORE){
            LinearLayout row=drawerRow(m[1],m[2],m[0].equals(pageId));
            final String id=m[0];
            row.setOnClickListener(v->navigate(id));
            panel.addView(row,lp(-1,-2,6));
        }
        panel.addView(divider());
        panel.addView(tv("旁聊",15,SUB,false),lp(-1,-2,18));
        List<Store.Conversation> sides=store.sideChats();
        if(sides.isEmpty()){
            panel.addView(tv("你发起的旁聊会显示在这里。",16,SUB,false),lp(-1,-2,10));
        } else {
            for(Store.Conversation c:sides){
                LinearLayout row=drawerRow("sidechat",c.title,
                    conv!=null && conv.id.equals(c.id) && pageId.equals("chat"));
                row.setOnClickListener(v->{ conv=store.conversation(c.id); showChat(); });
                row.setOnLongClickListener(v->{
                    new AlertDialog.Builder(this).setTitle("删除旁聊「"+c.title+"」？")
                        .setPositiveButton("删除",(d,w)->{ store.deleteConversation(c.id);
                            if(conv!=null && conv.id.equals(c.id)) conv=store.conversation("main");
                            openDrawer(); })
                        .setNegativeButton("取消",null).show();
                    return true;
                });
                panel.addView(row,lp(-1,-2,6));
            }
        }
        panelScroll.addView(panel);
        panelRoot.addView(panelScroll,new LinearLayout.LayoutParams(-1,0,1));
        // 底部：设置 / 搜索 / 新旁聊
        LinearLayout bottom=new LinearLayout(this); bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(18),dp(12),dp(18),dp(24));
        FrameLayout gear=circleIconBtn("gear",BTN,60,26);
        gear.setOnClickListener(v->navigate("settings"));
        bottom.addView(gear);
        LinearLayout searchPill=new LinearLayout(this); searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setBackground(round(BTN,30)); searchPill.setPadding(dp(22),0,dp(16),0);
        searchPill.addView(icon("search",24,TEXT,false));
        TextView searchLab=tv("搜索",18,dark?SUB:0xFF6B6B70,false);
        LinearLayout.LayoutParams sll=new LinearLayout.LayoutParams(-2,-2); sll.leftMargin=dp(12);
        searchPill.addView(searchLab,sll);
        searchPill.setOnClickListener(v->navigate("search"));
        LinearLayout.LayoutParams spp=new LinearLayout.LayoutParams(0,dp(60),1);
        spp.leftMargin=dp(14); spp.rightMargin=dp(14);
        bottom.addView(searchPill,spp);
        FrameLayout compose=circleIconBtn("compose",BTN,60,26);
        compose.setOnClickListener(v->{ conv=store.newSideChat(); showChat(); toast("新旁聊开始了"); });
        bottom.addView(compose);
        panelRoot.addView(bottom);
        FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(
            (int)(getResources().getDisplayMetrics().widthPixels*0.86),-1);
        drawerLayer.addView(panelRoot,pp);
        drawerLayer.setVisibility(View.VISIBLE);
    }
    void moveMenu(int idx,int dir){
        List<String[]> menu=orderedMenu();
        int j=idx+dir;
        if(j<0||j>=menu.size()) return;
        Collections.swap(menu,idx,j);
        List<String> ids=new ArrayList<>();
        for(String[] m:menu) ids.add(m[0]);
        store.saveSidebarOrder(ids);
        openDrawer();
    }
    void closeDrawer(){ drawerLayer.setVisibility(View.GONE); reorderMode=false; }

    /**
     * 顶栏胶囊状态行。v0.7.24 主人要求：工作时不显示工具名/步骤等具体内容，
     * 只显示简短状态词——干活一律「工作中」（省略号动画），另保留需要批准/聆听中/说话中/朗读中。
     */
    void setWorkStatus(String activity){
        if(headerNamePill!=null) headerNamePill.setText(headerBaseName);
        if(statusAnim!=null){ uiHandler.removeCallbacks(statusAnim); statusAnim=null; }
        if(headerStatusPill==null) return;
        if(activity==null || activity.isEmpty() || activity.startsWith("这次由")){ headerStatusPill.setVisibility(View.GONE); return; } // v0.7.50 来源说明不是工作状态，任务结束必须清除
        final String label;
        if(activity.contains("批准")) label="需要批准";
        else if(activity.contains("聆听")) label="聆听中";
        else if(activity.contains("说话")) label="说话中";
        else if(activity.contains("朗读")) label="朗读中";
        else label="工作中";
        headerStatusPill.setTextColor("需要批准".equals(label)?0xFF0A66E8:SUB);
        headerStatusPill.setVisibility(View.VISIBLE);
        if("工作中".equals(label)){
            statusDots=0;
            statusAnim=new Runnable(){
                public void run(){
                    if(headerStatusPill==null || headerStatusPill.getVisibility()!=View.VISIBLE) return;
                    statusDots=(statusDots+1)%4;
                    StringBuilder dots=new StringBuilder("工作中");
                    for(int i=0;i<statusDots;i++) dots.append('·');
                    headerStatusPill.setText(dots.toString());
                    uiHandler.postDelayed(this,380);
                }
            };
            headerStatusPill.setText("工作中");
            uiHandler.postDelayed(statusAnim,380);
        } else {
            headerStatusPill.setText(label);
        }
    }
    /** 模型短名：deepseek-ai/DeepSeek-V3 -> DeepSeek-V3，不截断。 */
    static String shortModel(String m){
        if(m==null) return "";
        int i=m.lastIndexOf('/'); return i>=0?m.substring(i+1):m;
    }
    static String shortProvider(String n){
        if(n==null) return "";
        int i=n.indexOf('（'); return i>0?n.substring(0,i):n;
    }
    void hideEmptyState(){
        if(emptyHero!=null){ if(chatMsgs!=null) chatMsgs.removeView(emptyHero); emptyHero=null; }
        if(emptyOptions!=null){ if(chatMsgs!=null) chatMsgs.removeView(emptyOptions); emptyOptions=null; }
    }
    String activityForTool(Tools.Call call){
        String svc=JsonText.str(call.args,"service");
        switch(call.name){
            case "time": return "正在查时间";
            case "calc": return "正在计算";
            case "weather": return "正在查"+JsonText.str(call.args,"city","")+"天气";
            case "search": return "正在联网搜索";
            case "generate_image": return "正在生成图片";
            case "generate_video": return "正在生成视频（要等一会儿）";
            case "generate_file": return "正在生成文件";
            case "search_images": return "正在搜图片";
            case "delete_chat": return "正在删记录";
            case "skills": return "正在翻技能清单";
            case "recall": return "正在翻记忆";
            case "fetch": return "正在抓网页";
            case "note": return "正在记笔记";
            case "notes": return "正在翻笔记";
            case "remind": return "正在设定提醒";
            case "remember": return "正在整理记忆";
            case "goal": return "正在新建目标";
            case "connector_search": return "正在"+svc+"搜索";
            case "connector_open": return "正在打开"+svc;
            default: return "正在"+Tools.label(call.name);
        }
    }

    // ================= 小停止按钮（真实停止，状态只看顶栏） =================
    FrameLayout.LayoutParams stopBtnParams(){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2);
        p.gravity=Gravity.TOP|Gravity.END; p.rightMargin=dp(14); p.topMargin=dp(8);
        return p;
    }
    /** 右上角小「停止」胶囊：不再有下面那张重复的大提示框，状态统一显示在顶栏名字下方。 */
    Button buildStopButton(){
        Button stop=btn("■ 停止",dark?CARD2:0xFFECECEC,TEXT);
        stop.setTextSize(13);
        stop.setBackground(roundStroke(dark?CARD2:0xFFECECEC,18));
        stop.setElevation(0);
        stop.setPadding(dp(14),dp(7),dp(14),dp(7));
        stop.setMinWidth(0); stop.setMinimumWidth(0);
        stop.setMinHeight(0); stop.setMinimumHeight(0);
        stop.setContentDescription("停止当前任务");
        stop.setOnClickListener(v->stopCurrentTask());
        stop.setVisibility(View.GONE);
        stopTaskBtn=stop;
        return stop;
    }
    void refreshStopButton(){
        if(stopTaskBtn!=null) stopTaskBtn.setVisibility(activeTasks>0?View.VISIBLE:View.GONE);
    }
    /** 开始一个可停止任务（模型请求/工具/朗读），返回当时的取消代次。须在主线程调用。 */
    int beginTask(String title,String step){
        activeTasks++; taskSeq++;
        taskTitleText=title; taskStepText=step;
        setWorkStatus(step);
        refreshStopButton();
        return cancelEpoch;
    }
    void updateTask(int epoch,String title,String step){
        if(epoch!=cancelEpoch || activeTasks<=0) return;
        taskTitleText=title; taskStepText=step;
        setWorkStatus(step);
        refreshStopButton();
    }
    void endTask(int epoch){
        if(epoch!=cancelEpoch) return; // 已被「停止」统一复位
        if(activeTasks>0) activeTasks--;
        if(activeTasks==0){ taskTitleText=""; taskStepText=""; setWorkStatus(null); }
        refreshStopButton();
    }
    /**
     * 「停止」真实取消：失效旧结果 + 断开模型连接 + 中断工作线程 + 停 TTS/朗读，
     * 并恢复输入可用、状态复位。ChatClient 断开后可能自动重试重连，
     * 因此在没有新任务开始前，短时反复断开其新连接，直到旧线程退出。
     */
    void stopCurrentTask(){
        cancelEpoch++;
        final int seqAtStop=taskSeq;
        ChatClient.cancelActive();
        synchronized(taskThreads){
            for(Thread t:new ArrayList<>(taskThreads)) t.interrupt();
        }
        if(speaker!=null) speaker.stop();
        stopPreview();
        activeTasks=0; taskTitleText=""; taskStepText="";
        refreshStopButton();
        setWorkStatus(null);
        setMascotState(XiaobaiView.State.IDLE);
        if(chatInput!=null) chatInput.setEnabled(true);
        Thread watcher=new Thread(()->{
            for(int i=0;i<50;i++){
                if(taskSeq!=seqAtStop) return; // 用户已开始新任务，不误伤新连接
                if(taskThreads.isEmpty()) return;
                ChatClient.cancelActive();
                try{ Thread.sleep(150); }catch(InterruptedException e){ return; }
            }
        },"xiaobai-cancel-watch");
        watcher.setDaemon(true); watcher.start();
    }
    /** 朗读并挂小停止按钮（自动朗读/长按朗读），可真实打断；状态显示在顶栏。 */
    void speakWithTask(String text,String step){
        if(speaker==null || text==null || text.trim().isEmpty()) return;
        final int epoch=beginTask("语音朗读",step);
        final boolean[] ended={false};
        Runnable finish=()->runOnUiThread(()->{
            if(!ended[0]){ ended[0]=true; endTask(epoch); }
        });
        speaker.speakAsync(text,new VoiceSpeaker.Listener(){
            public void onSpeakingStart(){ runOnUiThread(()->updateTask(epoch,"语音朗读",step)); }
            public void onSpeakingDone(boolean spoke){ finish.run(); }
            public void onError(String msg){ finish.run(); }
        });
    }

    // ================= 主聊天（与截图一致的顶栏） =================
    void showChat(){
        ChatClient.warmUp(store); // v0.6.2 延迟优化：提前预热 DNS/TLS，首字更快
        if(conv==null) conv=store.conversation("main");
        boolean isMain=conv.id.equals("main");
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(glowBg());
        // 顶栏：左汉堡圆钮 / 中小圆头像+名字胶囊 / 右电话+礼物胶囊
        LinearLayout header=new LinearLayout(this); header.setGravity(Gravity.TOP);
        header.setPadding(dp(14),dp(10),dp(14),dp(2));
        FrameLayout burger=circleIconBtn("menu",BTN,46,22);
        burger.setOnClickListener(v->openDrawer());
        header.addView(burger);
        // v0.6.3 顶栏中央（按 Muse 参考图）：全身站立吉祥物（非圆圈裁切）+
        // 下方白色胶囊「小白」+状态行，上下叠放居中、胶囊轻压形象脚边
        LinearLayout center=new LinearLayout(this); center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        headerBaseName=isMain?"小白":conv.title;
        headerMascot=makeMascot(52,64,false); // 全身形象（默认小胖 xiaopang.png，可切换小白猫等），不做圆形裁切
        LinearLayout.LayoutParams hmp=new LinearLayout.LayoutParams(dp(52),dp(64));
        hmp.gravity=Gravity.CENTER_HORIZONTAL;
        center.addView(headerMascot,hmp);
        LinearLayout pill=new LinearLayout(this); pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        pill.setBackground(roundStroke(dark?CARD:0xFFFFFFFF,24));
        pill.setElevation(dp(2));
        pill.setPadding(dp(26),dp(5),dp(26),dp(7));
        TextView namePill=tv(headerBaseName,16,TEXT,true);
        headerNamePill=namePill;
        namePill.setGravity(Gravity.CENTER);
        namePill.setSingleLine(true);
        namePill.setEllipsize(android.text.TextUtils.TruncateAt.END);
        namePill.setMaxWidth(dp(160));
        pill.addView(namePill);
        TextView statusPill=tv("",12,SUB,false);
        headerStatusPill=statusPill;
        statusPill.setGravity(Gravity.CENTER);
        statusPill.setSingleLine(true);
        statusPill.setVisibility(View.GONE);
        pill.addView(statusPill,lp(-2,-2,1));
        LinearLayout.LayoutParams pillLp=new LinearLayout.LayoutParams(-2,-2);
        pillLp.gravity=Gravity.CENTER_HORIZONTAL; pillLp.topMargin=dp(-10);
        center.addView(pill,pillLp);
        header.addView(center,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout rightPill=new LinearLayout(this); rightPill.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable rpBg=round(BG,24);
        rpBg.setStroke(Math.max(1,dp(1)),LINE);
        rightPill.setBackground(rpBg); rightPill.setElevation(dp(2));
        rightPill.setPadding(dp(4),dp(2),dp(4),dp(2));
        FrameLayout phone=new FrameLayout(this);
        phone.setLayoutParams(new LinearLayout.LayoutParams(dp(40),dp(40)));
        Icons phoneIcon=icon("phone",21,TEXT,false);
        FrameLayout.LayoutParams pip=new FrameLayout.LayoutParams(dp(21),dp(21));
        pip.gravity=Gravity.CENTER; phone.addView(phoneIcon,pip);
        phone.setClickable(true);
        phone.setOnClickListener(v->showVoiceCall());
        FrameLayout gift=new FrameLayout(this);
        gift.setLayoutParams(new LinearLayout.LayoutParams(dp(40),dp(40)));
        Icons giftIcon=icon("gift",21,TEXT,false);
        FrameLayout.LayoutParams gip=new FrameLayout.LayoutParams(dp(21),dp(21));
        gip.gravity=Gravity.CENTER; gift.addView(giftIcon,gip);
        gift.setClickable(true);
        gift.setOnClickListener(v->navigate("gift"));
        rightPill.addView(phone); rightPill.addView(gift);
        header.addView(rightPill);
        root.addView(header);
        // 消息区
        chatScroll=new ScrollView(this); chatScroll.setClipToPadding(false); chatScroll.setClipChildren(false);
        chatMsgs=new LinearLayout(this); chatMsgs.setOrientation(LinearLayout.VERTICAL);
        chatMsgs.setPadding(dp(16),dp(6),dp(16),dp(10));
        chatScroll.addView(chatMsgs);
        FrameLayout chatFrame=new FrameLayout(this);
        chatFrame.addView(chatScroll,new FrameLayout.LayoutParams(-1,-1));
        chatFrame.addView(buildStopButton(),stopBtnParams());
        refreshStopButton();
        chatMascot=null; // 按用户要求去掉右下角悬浮小白
        root.addView(chatFrame,new LinearLayout.LayoutParams(-1,0,1));
        if(conv.messages.isEmpty()){
            LinearLayout hero=new LinearLayout(this); hero.setOrientation(LinearLayout.VERTICAL);
            hero.setGravity(Gravity.CENTER_HORIZONTAL);
            hero.setPadding(dp(24),dp(72),dp(24),dp(4)); // v0.6.2：无大头像，靠留白整洁
            TextView greet=tv(isMain?"你好，我是小白":"旁聊",22,TEXT,true);
            greet.setGravity(Gravity.CENTER);
            hero.addView(greet,lp(-1,-2,0));
            TextView sub=tv(isMain
                ? "有什么事交给我？"
                : "这是旁聊，聊点别的也不会打扰主聊天。想聊什么？",14,SUB,false);
            sub.setGravity(Gravity.CENTER);
            sub.setLineSpacing(dp(3),1f);
            hero.addView(sub,lp(-1,-2,8));
            if(isMain){
                TextView modelLab=tv(shortProvider(Providers.byId(store.providerId()).name)+" · "+shortModel(store.model()),11,SUB,false);
                modelLab.setGravity(Gravity.CENTER);
                hero.addView(modelLab,lp(-1,-2,10));
            }
            emptyHero=hero;
            chatMsgs.addView(hero,lp(-1,-2,2));
            if(isMain) emptyOptions=addOptions(new String[]{"现在几点","章丘天气怎么样","帮我列个今日计划"});
        } else {
            for(String[] m:conv.messages){
                if(m[1].startsWith("【工具结果】")||m[1].startsWith("【系统】")) continue; // 内部消息不显示
                if(m[0].equals("user")) addBubble("我",m[1],true);
                else { String d=Tools.stripProtocol(m[1]);
                    java.util.regex.Matcher um=java.util.regex.Pattern.compile("\\[\\[UPDATE:([^\\]]+)\\]\\]").matcher(m[1]);
                    if(um.find()) d=d+"\n[[UPDATE:"+um.group(1)+"]]";
                    if(!d.trim().isEmpty()) addBubble("小白",d,false); }
            }
            scrollChat();
        }
        // 输入栏（v0.7.39 按主人截图复刻）：浅灰大圆角框内，上方附件预览，
        // 下方左「+」、中间输入、右麦克风+浅蓝圆上箭头发送
        LinearLayout inputBar=new LinearLayout(this); inputBar.setOrientation(LinearLayout.VERTICAL);
        inputBar.setBackground(round(dark?CARD:0xFFECECEC,32));
        inputBar.setPadding(dp(10),dp(7),dp(10),dp(7));
        LinearLayout.LayoutParams ibLp=new LinearLayout.LayoutParams(-1,-2);
        ibLp.leftMargin=dp(14); ibLp.rightMargin=dp(14); ibLp.topMargin=dp(4); ibLp.bottomMargin=dp(6);
        attachPreviewScroll=new HorizontalScrollView(this);
        attachPreviewScroll.setHorizontalScrollBarEnabled(false);
        attachPreviewRow=new LinearLayout(this); attachPreviewRow.setOrientation(LinearLayout.HORIZONTAL);
        attachPreviewRow.setPadding(dp(6),dp(6),dp(6),dp(2));
        attachPreviewScroll.addView(attachPreviewRow);
        attachPreviewScroll.setVisibility(View.GONE);
        inputBar.addView(attachPreviewScroll);
        LinearLayout inputRow=new LinearLayout(this); inputRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout plus=new FrameLayout(this);
        plus.setLayoutParams(new LinearLayout.LayoutParams(dp(42),dp(42)));
        Icons plusIcon=icon("plus",25,TEXT,false);
        FrameLayout.LayoutParams plp=new FrameLayout.LayoutParams(dp(25),dp(25));
        plp.gravity=Gravity.CENTER; plus.addView(plusIcon,plp);
        plus.setClickable(true);
        plus.setContentDescription("添加附件");
        plus.setOnClickListener(v->showPlusMenu(v));
        inputRow.addView(plus);
        chatInput=new EditText(this);
        chatInput.setHint("消息"); chatInput.setHintTextColor(SUB);
        chatInput.setTextColor(TEXT); chatInput.setTextSize(16);
        chatInput.setBackgroundColor(0x00000000);
        chatInput.setPadding(dp(6),dp(12),dp(6),dp(12));
        chatInput.setMaxLines(4);
        if(!chatDraft.isEmpty()){ chatInput.setText(chatDraft); chatInput.setSelection(chatDraft.length()); }
        inputRow.addView(chatInput,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout micBtn=new FrameLayout(this);
        micBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(42),dp(42)));
        Icons micIcon=icon("mic",24,TEXT,false);
        FrameLayout.LayoutParams mip=new FrameLayout.LayoutParams(dp(26),dp(26));
        mip.gravity=Gravity.CENTER; micBtn.addView(micIcon,mip);
        micBtn.setClickable(true);
        micBtn.setContentDescription("语音输入");
        micBtn.setOnClickListener(v->startVoice(false));
        inputRow.addView(micBtn);
        composerSendBtn=new FrameLayout(this);
        composerSendBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(44),dp(44)));
        composerSendBtn.setBackground(circle(dark?0xFF2B5EA7:0xFFCFE6FB));
        Icons sendIcon=icon("arrowUp",23,TEXT,true);
        FrameLayout.LayoutParams sip=new FrameLayout.LayoutParams(dp(24),dp(24));
        sip.gravity=Gravity.CENTER; composerSendBtn.addView(sendIcon,sip);
        composerSendBtn.setClickable(true);
        composerSendBtn.setContentDescription("发送");
        composerSendBtn.setOnClickListener(v->{
            String text=chatInput.getText().toString().trim();
            if(text.isEmpty() && pendingAttachments.isEmpty()) return;
            chatInput.setText(""); chatDraft="";
            sendMessage(text.isEmpty()?defaultAttachmentPrompt():text,true);
        });
        inputRow.addView(composerSendBtn);
        inputBar.addView(inputRow);
        chatInput.setOnFocusChangeListener((v,has)->{ if(has) ChatClient.warmUp(store); });
        chatInput.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){
                chatDraft=s.toString(); refreshComposer();
            }
            public void afterTextChanged(Editable s){}
        });
        root.addView(inputBar,ibLp);
        refreshComposer();
        root.addView(bottomTabs("chat"));
        setPage("chat",root);
    }
    /** v0.7.39 附件菜单（主人截图）：点输入框左下「+」，其上方弹出白色大圆角菜单，
     *  竖排 相机 / 照片 / 视频 / 文件，线条图标+文字，无副标题。 */
    void showPlusMenu(View anchor){
        LinearLayout sheet=new LinearLayout(this); sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(round(dark?CARD:0xFFFFFFFF,28));
        sheet.setElevation(dp(10));
        sheet.setPadding(dp(8),dp(10),dp(8),dp(10));
        String[][] rows={
            {"camera","相机"},{"image","照片"},{"video","视频"},{"paperclip","文件"}
        };
        final android.widget.PopupWindow[] popHolder={null};
        for(int i=0;i<rows.length;i++){
            final int idx=i;
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16),dp(13),dp(16),dp(13));
            row.addView(icon(rows[i][0],28,TEXT,false));
            TextView lab=tv(rows[i][1],19,TEXT,false);
            LinearLayout.LayoutParams llp=new LinearLayout.LayoutParams(-2,-2);
            llp.leftMargin=dp(20);
            row.addView(lab,llp);
            row.setClickable(true);
            row.setOnClickListener(v->{
                if(popHolder[0]!=null) popHolder[0].dismiss();
                if(idx==0) takePhoto();
                else if(idx==1) pickAttachments("photo","image/*",10);
                else if(idx==2) pickAttachments("video","video/*",12);
                else pickAttachments("file","*/*",14);
            });
            sheet.addView(row);
        }
        android.widget.PopupWindow pop=new android.widget.PopupWindow(
            sheet,dp(212),ViewGroup.LayoutParams.WRAP_CONTENT,true);
        popHolder[0]=pop;
        pop.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
        pop.setOutsideTouchable(true);
        pop.setElevation(dp(10));
        sheet.measure(View.MeasureSpec.makeMeasureSpec(dp(212),View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        int[] loc=new int[2]; anchor.getLocationOnScreen(loc);
        int x=Math.max(dp(8),loc[0]-dp(4));
        int y=loc[1]-sheet.getMeasuredHeight()-dp(12); // 菜单在 + 号正上方
        pop.showAtLocation(anchor,Gravity.NO_GRAVITY,x,Math.max(dp(8),y));
    }
    String defaultAttachmentPrompt(){
        for(Attachment a:pendingAttachments)
            if(a.kind.equals("video")) return "请看看这个视频";
        for(Attachment a:pendingAttachments)
            if(a.kind.equals("file")) return "请看看这个文件";
        return "请看看这张图片";
    }
    /** 附件预览（主人截图）：输入框上方圆角缩略图，右上角深色圆×逐个删除。 */
    void refreshComposer(){
        if(composerSendBtn!=null){
            boolean has=(chatInput!=null && chatInput.getText().toString().trim().length()>0)
                || !pendingAttachments.isEmpty();
            composerSendBtn.setVisibility(has?View.VISIBLE:View.GONE);
        }
        if(attachPreviewRow==null || attachPreviewScroll==null) return;
        attachPreviewRow.removeAllViews();
        attachPreviewScroll.setVisibility(pendingAttachments.isEmpty()?View.GONE:View.VISIBLE);
        for(Attachment a:new ArrayList<>(pendingAttachments)){
            FrameLayout box=new FrameLayout(this);
            LinearLayout.LayoutParams blp=new LinearLayout.LayoutParams(dp(92),dp(92));
            blp.rightMargin=dp(10);
            box.setLayoutParams(blp);
            if(a.thumb!=null){
                ImageView iv=new ImageView(this);
                iv.setImageBitmap(a.thumb);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(round(CARD2,18));
                iv.setClipToOutline(true);
                iv.setOutlineProvider(new android.view.ViewOutlineProvider(){
                    public void getOutline(View v,android.graphics.Outline o){
                        o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(18));
                    }
                });
                box.addView(iv,new FrameLayout.LayoutParams(-1,-1));
                if(a.kind.equals("video")){
                    TextView play=tv("▶",22,0xFFFFFFFF,true);
                    play.setGravity(Gravity.CENTER);
                    play.setShadowLayer(dp(4),0,0,0x99000000);
                    FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(-2,-2);
                    pp.gravity=Gravity.CENTER; box.addView(play,pp);
                }
            }else{
                LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER);
                card.setBackground(round(dark?CARD2:0xFFFFFFFF,18));
                card.setPadding(dp(8),dp(8),dp(8),dp(8));
                card.addView(icon("paperclip",26,TEXT,false));
                TextView nm=tv(a.name,11,TEXT,false);
                nm.setGravity(Gravity.CENTER); nm.setMaxLines(2);
                nm.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                card.addView(nm,lp(-1,-2,4));
                box.addView(card,new FrameLayout.LayoutParams(-1,-1));
            }
            TextView del=tv("×",17,0xFFFFFFFF,false);
            del.setGravity(Gravity.CENTER);
            del.setBackground(circle(0xE62B2118));
            FrameLayout.LayoutParams dlp=new FrameLayout.LayoutParams(dp(28),dp(28));
            dlp.gravity=Gravity.TOP|Gravity.END;
            dlp.topMargin=dp(6); dlp.rightMargin=dp(6);
            del.setLayoutParams(dlp);
            del.setClickable(true);
            del.setContentDescription("删除附件 "+a.name);
            del.setOnClickListener(v->{ pendingAttachments.remove(a); refreshComposer(); });
            box.addView(del);
            attachPreviewRow.addView(box);
        }
    }
    void scrollChat(){ if(chatScroll!=null) chatScroll.post(()->chatScroll.fullScroll(View.FOCUS_DOWN)); }
    /** 一条正在生成的回复：先是三点打字气泡，首字到达后换成正式气泡。 */
    static class ReplyHolder{
        View typing; TextView bubble; boolean finished=false;
        final View[] dots=new View[3];
        Runnable anim;
    }
    /**
     * v0.7.24 工作中气泡（主人要求）：只显示「工作中」+ 两个动画特效，
     * 不显示工具名、步骤、链接、日志等任何具体工作内容，直到最终回复到达才换成回复气泡。
     * 特效一：三颗圆点依次跳动；特效二：底部流光条来回扫过（气泡同时轻微呼吸缩放）。
     */
    ReplyHolder addTypingBubble(){
        final ReplyHolder h=new ReplyHolder();
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bubble=new LinearLayout(this); bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setBackground(round(dark?CARD:0xFFECECEC,24));
        bubble.setPadding(dp(18),dp(13),dp(18),dp(13));
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label=tv("工作中",15,SUB,false);
        row.addView(label);
        for(int i=0;i<3;i++){
            View dot=new View(this);
            dot.setBackground(circle(dark?SUB:0xFF6B6B70));
            LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(dp(7),dp(7));
            dlp.leftMargin=dp(i==0?8:5);
            row.addView(dot,dlp);
            h.dots[i]=dot;
        }
        bubble.addView(row);
        // 流光条：浅色轨道 + 一段亮色光带左右扫
        FrameLayout track=new FrameLayout(this);
        track.setBackground(round(dark?CARD2:0xFFDCDCE0,3));
        View beam=new View(this);
        GradientDrawable beamBg=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0x000A66E8,0xFF0A66E8,0x000A66E8});
        beamBg.setCornerRadius(dp(3));
        beam.setBackground(beamBg);
        track.addView(beam,new FrameLayout.LayoutParams(dp(46),dp(4)));
        LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(dp(118),dp(4));
        tlp.topMargin=dp(9);
        bubble.addView(track,tlp);
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
        bp.gravity=Gravity.START; bp.rightMargin=dp(48);
        wrap.addView(bubble,bp);
        h.typing=wrap;
        chatMsgs.addView(wrap,lp(-1,-2,12));
        final long startMs=System.currentTimeMillis();
        h.anim=new Runnable(){
            public void run(){
                if(h.finished || h.typing==null || h.typing.getParent()==null) return;
                double t=(System.currentTimeMillis()-startMs)/1000.0;
                for(int i=0;i<3;i++){
                    double wave=Math.max(0,Math.sin(t*5.2-i*0.9));
                    h.dots[i].setTranslationY(-(float)(wave*dp(3)));
                    h.dots[i].setAlpha(0.45f+(float)(wave*0.55));
                }
                double sweep=(Math.sin(t*2.4)+1)/2; // 0..1 来回
                beam.setTranslationX((float)(sweep*dp(72)));
                float breathe=1f+(float)(Math.sin(t*2.4)*0.015);
                bubble.setScaleX(breathe); bubble.setScaleY(breathe);
                bubble.setAlpha(0.94f+(float)((Math.sin(t*2.4)+1)/2*0.06));
                uiHandler.postDelayed(this,50);
            }
        };
        uiHandler.post(h.anim);
        scrollChat();
        return h;
    }
    void removeTyping(ReplyHolder h){
        if(h==null) return;
        h.finished=true;
        if(h.anim!=null) uiHandler.removeCallbacks(h.anim);
        if(h.typing!=null && h.typing.getParent() instanceof ViewGroup)
            ((ViewGroup)h.typing.getParent()).removeView(h.typing);
        h.typing=null;
    }
    /**
     * 最终回复到达：去掉「工作中」气泡，整条重建回复气泡（图片/视频/音频在气泡内解析显示，
     * 长链接隐藏）。v0.7.24：流式半截内容不再上屏，避免 markdown 图片链接原文刷屏。
     */
    TextView ensureReplyBubble(ReplyHolder h,String text){
        removeTyping(h);
        if(h.bubble!=null && h.bubble.getParent() instanceof ViewGroup){
            ViewGroup wrap=(ViewGroup)h.bubble.getParent();
            if(wrap.getParent() instanceof ViewGroup)
                ((ViewGroup)wrap.getParent()).removeView(wrap);
        }
        h.bubble=addBubble("小白",text==null?"":text,false);
        return h.bubble;
    }
    TextView bubbleInto(LinearLayout container,String who,String text,boolean mine){
        // v0.6.0：用户浅蓝右对齐、小白浅灰左对齐，大圆角，无小头像
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        // v0.7.24 图片在聊天里直接显示：markdown 图片 ![说明](url) + 裸图片链接，
        // 链接原文（含签名参数）绝不显示给用户；加载失败给简短提示和重试。
        java.util.List<String> imgUrls=new java.util.ArrayList<>();
        java.util.regex.Matcher im=java.util.regex.Pattern
            .compile("!\\[[^\\]]*\\]\\(\\s*((?:https?://|file://|/)[^)\\s]+)(?:\\s+\"[^\"]*\")?\\s*\\)")
            .matcher(text);
        while(im.find()) imgUrls.add(im.group(1));
        java.util.regex.Matcher bm=java.util.regex.Pattern
            .compile("(?<![\\w(])https?://[^\\s)\\]<>]+?\\.(?:png|jpe?g|webp|gif)(?:\\?[^\\s)\\]<>]*)?",
                java.util.regex.Pattern.CASE_INSENSITIVE).matcher(text);
        while(bm.find()) if(!imgUrls.contains(bm.group())) imgUrls.add(bm.group());
        java.util.List<String> vidPaths=new java.util.ArrayList<>();
        java.util.regex.Matcher vm=java.util.regex.Pattern.compile("\\[\\[VIDEO:([^\\]]+)\\]\\]").matcher(text);
        while(vm.find()) vidPaths.add(vm.group(1));
        java.util.List<String> audPaths=new java.util.ArrayList<>();
        java.util.regex.Matcher am=java.util.regex.Pattern.compile("\\[\\[AUDIO:([^\\]]+)\\]\\]").matcher(text);
        while(am.find()) audPaths.add(am.group(1));
        // v0.7.25 真文件卡：[[FILE:path]] 转文件卡片，绝不显示路径/链接原文
        java.util.List<String> filePaths=new java.util.ArrayList<>();
        java.util.regex.Matcher fm2=java.util.regex.Pattern.compile("\\[\\[FILE:([^\\]]+)\\]\\]").matcher(text);
        while(fm2.find()) filePaths.add(fm2.group(1));
        String updateTag=null;
        java.util.regex.Matcher upd=java.util.regex.Pattern.compile("\\[\\[UPDATE:([^\\]]+)\\]\\]").matcher(text);
        if(upd.find()) updateTag=upd.group(1);
        String displayText=text
            .replaceAll("!\\[[^\\]]*\\]\\(\\s*(?:https?://|file://|/)[^)\\s]+(?:\\s+\"[^\"]*\")?\\s*\\)","")
            .replaceAll("(?i)https?://[^\\s)\\]<>]+?\\.(?:png|jpe?g|webp|gif)(?:\\?[^\\s)\\]<>]*)?","")
            .replaceAll("\\[\\[VIDEO:[^\\]]+\\]\\]","")
            .replaceAll("\\[\\[AUDIO:[^\\]]+\\]\\]","")
            .replaceAll("\\[\\[FILE:[^\\]]+\\]\\]","")
            .replaceAll("\\[\\[UPDATE:[^\\]]+\\]\\]","").trim();
        displayText=Markdown.sanitize(displayText).replace("[图片]","").trim();
        TextView bubble=tv("",16,TEXT,false);
        bubble.setText(Markdown.render(displayText));
        bubble.setMovementMethod(LinkMovementMethod.getInstance());
        int bubbleColor=mine?(dark?0xFF1D3A52:0xFFCFE6FB):(dark?CARD:0xFFECECEC);
        bubble.setBackground(round(bubbleColor,24));
        bubble.setPadding(dp(16),dp(12),dp(16),dp(12));
        bubble.setTextIsSelectable(true);
        bubble.setOnLongClickListener(v->{
            String[] actions={"复制","朗读","收藏到资源库","删除这条"};
            new AlertDialog.Builder(this).setItems(actions,(d,w)->{
                String plain=bubble.getText().toString();
                if(w==0){
                    android.content.ClipboardManager cm=(android.content.ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("小白",plain));
                    toast("已复制");
                } else if(w==1){
                    speakWithTask(plain,"正在朗读这条消息");
                } else if(w==2) {
                    store.addNote(plain);
                    toast("已收藏到资源库");
                } else {
                    // v0.7.17 长按删这条：从当前会话记录里删掉并移除气泡
                    Store.Conversation cc=conv;
                    for(int i=cc.messages.size()-1;i>=0;i--){
                        String mt=Tools.stripProtocol(cc.messages.get(i)[1])
                            .replaceAll("!\\[[^\\]]*\\]\\(https?://[^)\\s]+\\)","").trim();
                        if(mt.equals(plain.trim()) || cc.messages.get(i)[1].trim().equals(text.trim())){
                            cc.messages.remove(i); break;
                        }
                    }
                    store.upsertConversation(cc);
                    if(wrap.getParent() instanceof ViewGroup)
                        ((ViewGroup)wrap.getParent()).removeView(wrap);
                    toast("已删除这条");
                }
            }).show();
            return true;
        });
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
        bp.gravity=mine?Gravity.END:Gravity.START;
        bp.leftMargin=mine?dp(56):0; bp.rightMargin=mine?0:dp(48);
        if(!displayText.isEmpty() || (imgUrls.isEmpty()&&vidPaths.isEmpty()&&audPaths.isEmpty()&&filePaths.isEmpty())) wrap.addView(bubble,bp);
        for(String path:filePaths) wrap.addView(buildFileCard(path,mine));
        for(String url:imgUrls){
            FrameLayout imgBox=new FrameLayout(this);
            imgBox.setBackground(round(CARD2,18));
            ImageView iv=new ImageView(this);
            iv.setAdjustViewBounds(true); iv.setMaxHeight(dp(300));
            iv.setContentDescription("图片");
            imgBox.addView(iv,new FrameLayout.LayoutParams(-1,-1));
            TextView ph=tv("图片加载中…",13,SUB,false);
            ph.setGravity(Gravity.CENTER);
            imgBox.addView(ph,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(240),dp(180));
            ip.gravity=mine?Gravity.END:Gravity.START;
            ip.topMargin=dp(6);
            wrap.addView(imgBox,ip);
            loadChatImage(imgBox,iv,ph,url);
        }

        // v0.7.50 视频卡：先校验真文件，封面抽帧+播放按钮，点开播放；坏文件不发空白卡
        for(String path:vidPaths){
            java.io.File vf=new java.io.File(path);
            if(!Tools.validVideo(vf)){
                TextView bad=tv("这个视频文件没真生成出来（文件不存在或已损坏），我就不拿空白框糊弄你了。再说一次「生成视频」我重新真做。",14,SUB,false);
                bad.setBackground(round(dark?CARD:0xFFECECEC,18));
                bad.setPadding(dp(14),dp(10),dp(14),dp(10));
                LinearLayout.LayoutParams bp2=new LinearLayout.LayoutParams(dp(280),-2);
                bp2.gravity=mine?Gravity.END:Gravity.START; bp2.topMargin=dp(6);
                wrap.addView(bad,bp2);
                continue;
            }
            FrameLayout vbox=new FrameLayout(this);
            vbox.setBackground(round(CARD2,18));
            VideoView vv=new VideoView(this);
            vbox.addView(vv,new FrameLayout.LayoutParams(-1,-1));
            ImageView cover=new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            try{
                android.media.MediaMetadataRetriever mmr=new android.media.MediaMetadataRetriever();
                mmr.setDataSource(path);
                Bitmap fr=mmr.getFrameAtTime(500000,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if(fr==null) fr=mmr.getFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if(fr!=null) cover.setImageBitmap(fr);
                mmr.release();
            }catch(Exception ignored){}
            vbox.addView(cover,new FrameLayout.LayoutParams(-1,-1));
            TextView playBtn=tv("▶",30,0xFFFFFFFF,true);
            playBtn.setGravity(Gravity.CENTER);
            playBtn.setBackground(circle(0x99000000));
            FrameLayout.LayoutParams pp2=new FrameLayout.LayoutParams(dp(64),dp(64));
            pp2.gravity=Gravity.CENTER;
            vbox.addView(playBtn,pp2);
            LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(dp(240),dp(320));
            vp.gravity=mine?Gravity.END:Gravity.START; vp.topMargin=dp(6);
            wrap.addView(vbox,vp);
            try{
                vv.setVideoPath(path);
                vv.setOnPreparedListener(mp->{ mp.setLooping(true); });
                vv.setOnErrorListener((mp,w2,e2)->{ cover.setVisibility(View.VISIBLE); playBtn.setText("▶");
                    toast("这个视频播放不了，再让我重新生成一次吧"); return true; });
                vbox.setOnClickListener(v->{
                    if(vv.isPlaying()){ vv.pause(); playBtn.setVisibility(View.VISIBLE); }
                    else { cover.setVisibility(View.GONE); playBtn.setVisibility(View.GONE); vv.start(); }
                });
                vbox.setOnLongClickListener(v->{ toast("视频文件 "+vf.getName()+" · "+humanSize(vf.length())); return true; });
            }catch(Exception e){ toast("视频播放失败，再让我重新生成一次吧"); }
        }
        // v0.7.22 硅基 TTS 音频：点按钮播放/暂停
        for(String path:audPaths){
            Button play=btn("▶ 播放语音",PRIMARY,ON_PRIMARY); play.setTextSize(14);
            LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-2,-2);
            pp.gravity=mine?Gravity.END:Gravity.START; pp.topMargin=dp(6);
            final android.media.MediaPlayer[] mpHolder={null};
            play.setOnClickListener(v->{
                try{
                    if(mpHolder[0]!=null && mpHolder[0].isPlaying()){
                        mpHolder[0].pause(); play.setText("▶ 播放语音"); return;
                    }
                    if(mpHolder[0]==null){
                        mpHolder[0]=new android.media.MediaPlayer();
                        mpHolder[0].setDataSource(path); mpHolder[0].prepare();
                        mpHolder[0].setOnCompletionListener(mp->play.setText("▶ 播放语音"));
                    }
                    mpHolder[0].start(); play.setText("⏸ 暂停");
                }catch(Exception e){ toast("音频播放失败"); }
            });
            wrap.addView(play,pp);
        }
        if(updateTag!=null&&!mine){
            final String tag=updateTag;
            Button go=btn("去更新到 v"+tag,PRIMARY,ON_PRIMARY); go.setTextSize(15);
            LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-2,-2);
            gp.gravity=Gravity.START; gp.topMargin=dp(8);
            go.setOnClickListener(v->{
                go.setEnabled(false); go.setText("正在准备更新…");
                io.execute(()->{
                    Updater.Info info=null;
                    try{ info=Updater.scanSite(); }catch(Exception ignored){}
                    if(info==null||!info.newer){ try{ info=Updater.check(); }catch(Exception ignored){} }
                    final Updater.Info fi=info;
                    runOnUiThread(()->{
                        if(fi!=null&&fi.newer) startSiteUpdate(fi);
                        else { go.setEnabled(true); go.setText("去更新到 v"+tag);
                            store.addMainChatMessage("主人，这次没连上更新源，你稍后再点「去更新」，或去「设置 → 更新与自我进化」检查更新。");
                            conv=store.conversation("main"); showChat(); }
                    });
                });
            });
            wrap.addView(go,gp);
        }
        container.addView(wrap,lp(-1,-2,12));
        return bubble;
    }

    /** v0.7.25 文件卡片：文件名（带扩展名）+大小+类型图标；点按打开，长按分享/保存/删除。不显示路径链接。 */
    View buildFileCard(String path,boolean mine){
        final File file=new File(path);
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(round(dark?CARD:0xFFFFFFFF,18));
        card.setPadding(dp(14),dp(12),dp(14),dp(12));
        card.setElevation(dp(2));
        TextView icon=tv(FileMaker.iconOf(file.getName()),28,TEXT,false);
        card.addView(icon);
        LinearLayout texts=new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name=tv(file.getName(),15,TEXT,true);
        name.setSingleLine(false);
        texts.addView(name);
        String meta=file.exists()
            ? humanSize(file.length())+" · 点按打开 · 长按分享/保存"
            : "文件不在了，长按可重新生成";
        texts.addView(tv(meta,12,SUB,false));
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1f);
        tp.leftMargin=dp(12);
        card.addView(texts,tp);
        TextView arrow=tv("›",22,SUB,false);
        card.addView(arrow);
        int cardW=Math.min(dp(300),getResources().getDisplayMetrics().widthPixels-dp(72));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(cardW,-2);
        cp.gravity=mine?Gravity.END:Gravity.START;
        cp.topMargin=dp(6); cp.rightMargin=mine?0:dp(24);
        card.setLayoutParams(cp);
        card.setOnClickListener(v->{
            if(file.exists()) openGeneratedFile(file);
            else toast("这个文件已经不在手机里了，再让我生成一次吧");
        });
        card.setOnLongClickListener(v->{
            String[] actions=file.exists()
                ? new String[]{"打开","分享","保存到下载目录","删除文件"}
                : new String[]{"重新生成"};
            new AlertDialog.Builder(this).setTitle(file.getName())
                .setItems(actions,(d,w)->{
                    String a=actions[w];
                    if(a.equals("打开")) openGeneratedFile(file);
                    else if(a.equals("分享")) shareGeneratedFile(file);
                    else if(a.equals("保存到下载目录")) saveToDownloads(file);
                    else if(a.equals("删除文件")){
                        if(file.delete()) toast("已删除 "+file.getName());
                        showChat();
                    } else if(a.equals("重新生成")){
                        String base=file.getName();
                        int dot=base.lastIndexOf('.');
                        String type=dot>0?base.substring(dot+1):"pptx";
                        String topic=dot>0?base.substring(0,dot):base;
                        sendMessage("生成"+topic+"的"+FileMaker.typeLabel(type));
                    }
                }).show();
            return true;
        });
        return card;
    }
    static String humanSize(long bytes){
        if(bytes<1024) return bytes+" B";
        if(bytes<1024*1024) return String.format(Locale.CHINA,"%.1f KB",bytes/1024.0);
        return String.format(Locale.CHINA,"%.1f MB",bytes/1024.0/1024.0);
    }
    void openGeneratedFile(File file){
        try{
            Uri uri=FileShareProvider.uriFor(file);
            Intent intent=new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri,FileMaker.mimeOf(file.getName()));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent,"用哪个应用打开？"));
        }catch(Exception e){
            toast("手机里没装能打开它的应用，长按卡片分享到 WPS 或电脑试试");
        }
    }
    void shareGeneratedFile(File file){
        try{
            Uri uri=FileShareProvider.uriFor(file);
            Intent intent=new Intent(Intent.ACTION_SEND);
            intent.setType(FileMaker.mimeOf(file.getName()));
            intent.putExtra(Intent.EXTRA_STREAM,uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent,"分享文件"));
        }catch(Exception e){ toast("分享失败，再试一次"); }
    }
    void saveToDownloads(final File file){
        new Thread(()->{
            String msg;
            try{
                if(Build.VERSION.SDK_INT>=29){
                    android.content.ContentValues values=new android.content.ContentValues();
                    values.put(android.provider.MediaStore.Downloads.DISPLAY_NAME,file.getName());
                    values.put(android.provider.MediaStore.Downloads.MIME_TYPE,FileMaker.mimeOf(file.getName()));
                    values.put(android.provider.MediaStore.Downloads.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_DOWNLOADS);
                    Uri uri=getContentResolver().insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
                    if(uri==null) throw new Exception("insert null");
                    java.io.OutputStream out=getContentResolver().openOutputStream(uri);
                    java.io.FileInputStream in=new java.io.FileInputStream(file);
                    byte[] buf=new byte[8192]; int n;
                    while((n=in.read(buf))>0) out.write(buf,0,n);
                    in.close(); out.close();
                    msg="已保存到下载目录："+file.getName();
                } else {
                    File dir=getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS);
                    if(dir!=null && !dir.exists()) dir.mkdirs();
                    File dest=new File(dir,file.getName());
                    java.io.FileInputStream in=new java.io.FileInputStream(file);
                    FileOutputStream out=new FileOutputStream(dest);
                    byte[] buf=new byte[8192]; int n;
                    while((n=in.read(buf))>0) out.write(buf,0,n);
                    in.close(); out.close();
                    msg="已保存到小白下载目录："+file.getName();
                }
            }catch(Exception e){ msg="保存失败，点卡片打开后在应用里另存试试"; }
            final String m=msg;
            runOnUiThread(()->toast(m));
        },"xiaobai-save-file").start();
    }
    /**
     * v0.7.25 防假承诺后处理：模型回复声称「已生成/可下载文件」但没有 [[FILE:]] 真文件时，
     * 按用户原话（或回复里提到的类型）真生成一份交付；生成不了就如实纠正，绝不留空承诺/空白框。
     */
    String guardFilePromise(Store.Conversation c,String out){
        if(out==null) return out;
        // v0.7.50 防假交付扩展：[[VIDEO:]] 标记指向不存在/损坏文件 → 剥掉标记不发空白卡
        {
            java.util.regex.Matcher vm2=java.util.regex.Pattern.compile("\\[\\[VIDEO:([^\\]]+)\\]\\]").matcher(out);
            boolean anyValid=false, anyBad=false;
            while(vm2.find()){ if(Tools.validVideo(new File(vm2.group(1)))) anyValid=true; else anyBad=true; }
            if(anyBad && !anyValid){
                String cleaned=out.replaceAll("\\[\\[VIDEO:[^\\]]+\\]\\]","").trim();
                // 声称生成好了却无真文件：真调视频工具补做，补不了明说
                String lastU="";
                for(int i=c.messages.size()-1;i>=0;i--)
                    if("user".equals(c.messages.get(i)[0])){ lastU=c.messages.get(i)[1]; break; }
                String made=Tools.generateVideo(this,store,lastU.isEmpty()?"小白视频":lastU);
                return made.contains("[[VIDEO:") ? made
                    : "我刚才说视频好了，其实没真做出来，是我不对。"+made;
            }
            if(anyValid) return out;
        }
        String plain0=Tools.stripProtocol(out);
        // 声称视频/图片已生成但无真文件/真图 → 真调工具补做
        boolean claimVideo=plain0.matches("(?s).*(视频|短片).{0,20}(生成好了|做好了|做完了|已生成|生成完成).*")
            || plain0.matches("(?s).*(生成好了|做好了|已生成).{0,20}(视频|短片).*");
        if(claimVideo && !out.contains("[[VIDEO:")){
            String lastU="";
            for(int i=c.messages.size()-1;i>=0;i--)
                if("user".equals(c.messages.get(i)[0])){ lastU=c.messages.get(i)[1]; break; }
            StringBuilder ctxSb=new StringBuilder();
            int from=Math.max(0,c.messages.size()-6);
            for(int i=from;i<c.messages.size();i++) ctxSb.append(Tools.stripProtocol(c.messages.get(i)[1])).append(" ");
            String prompt=ctxSb.toString()+lastU;
            if(prompt.length()>500) prompt=prompt.substring(prompt.length()-500);
            String made=Tools.generateVideo(this,store,prompt);
            return made.contains("[[VIDEO:") ? made
                : "我刚才说视频好了，其实还没真做出来，是我不对。"+made;
        }
        boolean claimImg=plain0.matches("(?s).*(图片|照片|图).{0,20}(生成好了|做好了|已生成).*")
            && !out.matches("(?s).*(!\\[[^\\]]*\\]\\(https?://[^)]+\\).*");
        if(claimImg){
            String lastU="";
            for(int i=c.messages.size()-1;i>=0;i--)
                if("user".equals(c.messages.get(i)[0])){ lastU=c.messages.get(i)[1]; break; }
            String made=Tools.generateImage(store,lastU);
            return made.contains("![") ? made
                : "我刚才说图片好了，其实还没真做出来，是我不对。"+made;
        }
        // v0.7.50 [[FILE:]]/[[AUDIO:]] 坏路径不放行，与视频对齐
        {
            java.util.regex.Matcher fm=java.util.regex.Pattern.compile("\\[\\[(?:FILE|AUDIO):([^\\]]+)\\]\\]").matcher(out);
            boolean anyF=false,anyBadF=false;
            while(fm.find()){ File ff=new File(fm.group(1)); if(ff.exists()&&ff.length()>0) anyF=true; else anyBadF=true; }
            if(anyF&&!anyBadF) return out;
            if(anyBadF) out=out.replaceAll("\\[\\[(?:FILE|AUDIO):[^\\]]+\\]\\]","").trim();
        }
        String plain=plain0;
        boolean claim=plain.matches("(?s).*(已生成|生成好了|做好了|做完了|可以下载|下载这个|下载文件|文件已|附件).{0,30}(?i:ppt|word|excel|pdf|文档|表格|文件).*")
            || plain.matches("(?s).*(?i:ppt|word|excel|pdf|文档|表格|文件).{0,30}(已生成|生成好了|做好了|可以下载|下载).*");
        if(!claim) return out;
        String lastUser="";
        for(int i=c.messages.size()-1;i>=0;i--)
            if("user".equals(c.messages.get(i)[0])){ lastUser=c.messages.get(i)[1]; break; }
        FileMaker.Intent intent=FileMaker.parseIntent(lastUser);
        if(intent==null){
            String low=plain.toLowerCase(Locale.ROOT);
            String type=low.contains("ppt")?"pptx":low.contains("excel")?"xlsx"
                :low.contains("word")?"docx":low.contains("pdf")?"pdf":"pptx";
            intent=new FileMaker.Intent(type,FileMaker.extractTopic(lastUser,type));
        }
        String made=FileMaker.generate(this,store,intent.type,intent.topic,null);
        return made.contains("[[FILE:") ? made
            : "我刚才说文件好了，其实还没真做出来，是我不对。"+made;
    }

    /** 聊天图片加载：占位提示→显示图片；失败显示简短提示，点一下重试；成功点开大图。不贴链接。 */
    void loadChatImage(FrameLayout box,ImageView iv,TextView ph,String url){
        ph.setText("图片加载中…"); ph.setVisibility(View.VISIBLE);
        box.setOnClickListener(null);
        new Thread(()->{
            Bitmap bmp=null;
            try{
                byte[] data;
                if(url.startsWith("file://") || url.startsWith("/")){
                    java.io.File f=new java.io.File(url.startsWith("file://")?url.substring(7):url);
                    java.io.FileInputStream fis=new java.io.FileInputStream(f);
                    data=readAllLimited(fis,20*1024*1024); fis.close();
                } else {
                    java.net.HttpURLConnection conn=(java.net.HttpURLConnection)new java.net.URL(url).openConnection();
                    conn.setConnectTimeout(15000); conn.setReadTimeout(60000);
                    conn.setInstanceFollowRedirects(true);
                    conn.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android) xiaobai");
                    java.io.InputStream in=conn.getInputStream();
                    data=readAllLimited(in,20*1024*1024); in.close();
                }
                BitmapFactory.Options bounds=new BitmapFactory.Options();
                bounds.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(data,0,data.length,bounds);
                int sample=1;
                while(bounds.outWidth/sample>1280 || bounds.outHeight/sample>1280) sample*=2;
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inSampleSize=sample;
                bmp=BitmapFactory.decodeByteArray(data,0,data.length,opts);
            }catch(Exception ignored){}
            final Bitmap result=bmp;
            runOnUiThread(()->{
                if(result!=null){
                    iv.setImageBitmap(result);
                    ph.setVisibility(View.GONE);
                    LinearLayout.LayoutParams lp2=new LinearLayout.LayoutParams(dp(240),-2);
                    lp2.gravity=((LinearLayout.LayoutParams)box.getLayoutParams()).gravity;
                    lp2.topMargin=dp(6);
                    box.setLayoutParams(lp2);
                    box.setOnClickListener(v->showImageFull(result));
                    scrollChat();
                } else {
                    ph.setText("图片没加载出来\n点我重试");
                    ph.setVisibility(View.VISIBLE);
                    box.setOnClickListener(v->loadChatImage(box,iv,ph,url));
                }
            });
        },"xiaobai-img").start();
    }
    static byte[] readAllLimited(java.io.InputStream in,int max) throws Exception {
        ByteArrayOutputStream bos=new ByteArrayOutputStream();
        byte[] buf=new byte[8192]; int n;
        while((n=in.read(buf))>0){
            bos.write(buf,0,n);
            if(bos.size()>max) throw new Exception("too large");
        }
        return bos.toByteArray();
    }
    void showImageFull(Bitmap bmp){
        Dialog d=new Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        ImageView iv=new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackgroundColor(0xFF000000);
        iv.setOnClickListener(v->d.dismiss());
        d.setContentView(iv);
        d.show();
    }
    TextView addBubble(String who,String text,boolean mine){
        TextView b=bubbleInto(chatMsgs,who,text,mine); scrollChat(); return b;
    }
    void addToolNote(String text){
        TextView t=tv(text,12,SUB,false); t.setGravity(Gravity.CENTER);
        chatMsgs.addView(t,lp(-1,-2,6)); scrollChat();
    }
    View addOptions(String[] options){
        if(options==null || options.length==0) return null;
        LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.VERTICAL);
        for(String opt:options){
            if(opt.isEmpty()) continue;
            Button b=btn(opt,CARD,TEXT); b.setTextSize(14);
            b.setBackground(roundStroke(CARD,22)); b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            b.setPadding(dp(16),dp(11),dp(16),dp(11));
            b.setOnClickListener(v->{ chatMsgs.removeView(row); sendMessage(opt); });
            row.addView(b,lp(-1,-2,6));
        }
        chatMsgs.addView(row,lp(-1,-2,4)); scrollChat(); return row;
    }
    void setMascotState(XiaobaiView.State s){
        if(chatMascot!=null) chatMascot.setState(s);
        if(headerMascot!=null) headerMascot.setState(s);
        if(callMascot!=null) callMascot.setState(s);
    }

    /** v0.7.17 技能菜单：点一项就把示例填进输入框/直接发送。 */
    void showSkillsMenu(){
        String[][] skills={
            {"🎨 生成图片","帮我生成一张小白跳舞的照片"},
            {"🎬 生成视频","帮我生成一个小白跳舞的视频"},
            {"📄 生成文件","生成一个包含佛汝德数实验内容的PPT"},
            {"🖼️ 搜图片","搜一下白猫的图片"},
            {"🗑️ 清空聊天记录","清空聊天记录"},
            {"🌤️ 查天气","章丘天气怎么样"},
            {"🔎 联网搜索","搜一下今天的新闻"},
            {"📝 记笔记","记一下：明天买菜"},
            {"⏰ 提醒我","30分钟后提醒我喝水"},
            {"🌐 翻译","把 hello world 翻译成中文"},
            {"✍️ 写文案","帮我写一条小红书文案，主题是章丘的泉水"},
            {"🗓️ 做计划","帮我列个今日计划"},
            {"🧮 计算","算一下 128 乘 36"},
            {"🗂️ 任务清单","看看我的任务清单"},
            {"🔁 例行任务","看看我的例行任务"},
            {"🧾 操作审计","看看最近的操作记录"},
            {"👁️ 读屏幕","读一下当前屏幕"},
            {"🦞 通道接入","看看通道"},
            {"📡 节点状态","节点状态"},
            {"💓 心跳检查","心跳检查"},
            {"🧩 技能系统","看看技能系统"},
            {"⚡ 硅基流动","硅基流动有哪些功能"},
            {"🃏 Canvas卡片","做张卡片：今日计划|先喝水，再散步|好的,稍后"},
            {"🩺 本机能力自检","自检"},
            {"📱 打开应用","打开我的淘宝"},
            {"🔦 手电筒","打开手电筒"},
        };
        String[] labels=new String[skills.length];
        for(int i=0;i<skills.length;i++) labels[i]=skills[i][0];
        new AlertDialog.Builder(this).setTitle("小白的技能（点一下试试）")
            .setItems(labels,(d,w)->sendMessage(skills[w][1])).show();
    }
    /** v0.7.17 自然语言删记录。命中返回 true（已处理）。 */
    boolean handleDeleteIntent(String text){
        String t=text.trim();
        if(t.contains("记忆")||t.contains("笔记")||t.contains("目标")) return false;
        boolean del=t.matches(".*(删掉|删除|清空|清除).*");
        if(!del) return false;
        Store.Conversation c=conv;
        if(t.matches(".*(清空|清除|删掉|删除).*(聊天记录|对话记录|全部记录|所有记录|聊天|对话).*")
                || t.matches(".*把.*(聊天记录|对话记录).*(删了|删掉|清空).*")
                || t.equals("清空记录")){
            int n=store.clearConversationMessages(c.id);
            conv=store.conversation(c.id);
            showChat();
            String reply="聊天记录清空了，删了"+n+"条。记忆和目标都保留着。";
            conv.messages.add(new String[]{"assistant",reply});
            store.upsertConversation(conv);
            addBubble("小白",reply,false);
            return true;
        }
        if(t.matches(".*(删掉|删除).*(上一条|刚才那条|最后一条|这条).*")){
            int n=store.deleteLastMessages(c.id,2);
            conv=store.conversation(c.id);
            showChat();
            String reply=n>0?"删掉了刚才那条。":"没有可删的记录了。";
            conv.messages.add(new String[]{"assistant",reply});
            store.upsertConversation(conv);
            addBubble("小白",reply,false);
            return true;
        }
        java.util.regex.Matcher m=java.util.regex.Pattern
            .compile("(?:删掉|删除)(?:关于|包含)?(.+?)(?:的)?(?:聊天)?记录").matcher(t);
        if(m.find()){
            String kw=m.group(1).trim();
            if(!kw.isEmpty() && kw.length()<=20){
                int n=store.deleteMessagesMatching(c.id,kw);
                conv=store.conversation(c.id);
                showChat();
                String reply=n>0?"已删除包含「"+kw+"」的"+n+"条记录。":"没找到包含「"+kw+"」的记录。";
                conv.messages.add(new String[]{"assistant",reply});
                store.upsertConversation(conv);
                addBubble("小白",reply,false);
                return true;
            }
        }
        return false;
    }
    /** v0.7.42 聊天里绝不出现技术报错原文：带错误码/JSON/详情的一律转人话，详情只记内部日志。 */
    String humanChatError(Exception e){
        String m=e==null?null:e.getMessage();
        if(m==null||m.trim().isEmpty()) return "我刚才走神了，你再跟我说一次好吗？";
        String low=m.toLowerCase(java.util.Locale.ROOT);
        if(m.contains("详情")||m.contains("{")||low.contains("http")||low.contains("code")
                ||low.contains("exception")||low.contains("vlm")||low.contains("json")||m.contains("请求被拒绝")){
            try{ store.addAudit("聊天出错",m,"已转人话回复"); }catch(Exception ignored){}
            if(low.contains("vlm")||m.contains("图片")||m.contains("看图"))
                return "图我收到了，就是这会儿看不清里面是什么。你跟我说说图里有什么，我陪你一起聊。";
            return "刚才没接上，你再跟我说一次好吗？";
        }
        return m;
    }
    void sendMessage(String text){ sendMessage(text,false); }
    void sendMessage(String text,boolean consumeAttachments){
        if(text.trim().equals("去配置模型")||text.trim().equals("配置模型")){
            showModelConfig(); toast("选硅基流动或智谱，免费申请 Key 粘贴保存就行");
            return;
        }
        if(handleDeleteIntent(text)) return; // v0.7.17 删记录本机直办
        hideEmptyState(); // v0.6.2 发消息后空状态消失
        final Store.Conversation c=conv;
        // v0.7.39 附件随消息发出：聊天里真显示（图/视频/文件卡），发送后预览清空
        final List<Attachment> sentAttachments=consumeAttachments
            ? new ArrayList<>(pendingAttachments) : new ArrayList<Attachment>();
        if(consumeAttachments){ pendingAttachments.clear(); refreshComposer(); }
        String image=null;
        final List<String> sentImages=new ArrayList<>();
        String sentVideoPath=null;
        StringBuilder displaySb=new StringBuilder(text);
        StringBuilder attachContext=new StringBuilder();
        for(Attachment a:sentAttachments){
            if((a.kind.equals("photo")||a.kind.equals("camera")) && a.base64!=null){
                if(sentImages.size()<4) sentImages.add(a.base64); // v0.7.50 多图全传（至少4张）
                if(image==null){ image=a.base64; Tools.lastImageBase64=a.base64; Tools.lastImagePath=a.path; }
            }
            if(a.kind.equals("video") && sentVideoPath==null) sentVideoPath=a.path;
            if(a.kind.equals("photo")||a.kind.equals("camera"))
                displaySb.append("\n![图片](file://").append(a.path).append(")");
            else if(a.kind.equals("video")){
                displaySb.append("\n[[VIDEO:").append(a.path).append("]]");
                attachContext.append("用户附了视频文件「").append(a.name)
                    .append("」，已在聊天里显示，小白会抽帧看画面。\n");
            }else{
                displaySb.append("\n[[FILE:").append(a.path).append("]]");
                attachContext.append("用户附了文件「").append(a.name).append("」，已在聊天里以文件卡显示。");
                if(a.text!=null && !a.text.trim().isEmpty())
                    attachContext.append("文件文字内容摘录：\n").append(a.text).append("\n");
                else attachContext.append("该文件不是可直接读的文本，不要编造它的内容。\n");
            }
        }
        final String displayText=displaySb.toString();
        final String imageFinal=image;
        final String videoFinal=sentVideoPath;
        addBubble("我",displayText,true);
        String trimmed=text.trim();
        if(trimmed.startsWith("记住")){
            String fact=trimmed.substring(2).replaceFirst("^[：:，,\\s]+","");
            if(!fact.isEmpty()){
                store.addMemory(fact);
                c.messages.add(new String[]{"user",displayText});
                String reply="记住了："+fact+"\n以后聊天我会自然地用上。在「目标」页下方可以查看/删除记忆。";
                c.messages.add(new String[]{"assistant",reply});
                store.upsertConversation(c);
                addBubble("小白",reply,false);
                setMascotState(XiaobaiView.State.HAPPY);
                return;
            }
        }
        if(attachContext.length()>0)
            c.messages.add(new String[]{"user","【系统】"+attachContext.toString().trim()});
        c.messages.add(new String[]{"user",displayText});
        store.upsertConversation(c);
        setMascotState(XiaobaiView.State.THINKING);
        setWorkStatus("正在思考");
        final ReplyHolder holder=addTypingBubble();
        final int epoch=beginTask("小白","正在思考");
        Thread worker=new Thread(()->{
            try{
                String finalOut=agentLoop(c,sentImages,videoFinal,holder,()->epoch!=cancelEpoch,true,epoch);
                runOnUiThread(()->{
                    if(epoch!=cancelEpoch){ // 已停止：不交付、不朗读、不动新任务状态
                        String partial=holder.bubble==null?"":holder.bubble.getText().toString().trim();
                        if(partial.isEmpty()) ensureReplyBubble(holder,"已停止。");
                        else removeTyping(holder);
                        scrollChat();
                        return;
                    }
                    String display=Tools.stripProtocol(finalOut);
                    TextView bubble=ensureReplyBubble(holder,
                        display.isEmpty()?"我查了一下，但没整理出结果，你换个说法再问我一次好吗？":display);
                    addOptions(Tools.parseOptions(finalOut));
                    setMascotState(XiaobaiView.State.HAPPY);
                    endTask(epoch);
setWorkStatus(null); // v0.7.50 任务结束清除工作中（旧版把来源说明映射成工作中永不消失）
                    if(ttsOn && !display.isEmpty()) speakWithTask(
            Markdown.sanitize(display).replace("[图片]","图片").replace("[链接已隐藏]",""),"正在朗读回复");
                    scrollChat();
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    if(epoch!=cancelEpoch){
                        String partial=holder.bubble==null?"":holder.bubble.getText().toString().trim();
                        if(partial.isEmpty()) ensureReplyBubble(holder,"已停止。");
                        else removeTyping(holder);
                        scrollChat();
                        return;
                    }
                    ensureReplyBubble(holder,humanChatError(e));
                    setWorkStatus(null);
                    setMascotState(XiaobaiView.State.IDLE);
                    endTask(epoch);
                    scrollChat();
                });
            }finally{
                taskThreads.remove(Thread.currentThread());
            }
        },"xiaobai-chat");
        worker.setDaemon(true);
        taskThreads.add(worker);
        worker.start();
    }
    /** v0.7.17 生图/搜图/技能意图识别：直接调工具，绝不让模型假装生成好了。 */
    String imageOrSkillsIntent(String q){
        if(q==null) return null;
        String t=q.trim().replaceAll("(看看|吧|呀)+$","");
        try{
            // v0.7.36 双默认形象：小胖（默认）/小白猫（第二默认）随时切换，顺序注意「小白猫」含「小白」须先判
            if(t.matches(".*(变回小胖|变成小胖|换成小胖|换回小胖|小胖形象|变回自己的模样|变回自己).*")){
                XiaobaiView.setSkin(this,"xiaopang"); // v0.7.37 原地换形象，不整页重建防白屏
                return "换好啦，我现在是小胖形象，就是我现在的模样。想变小白猫就说「变回小白猫」。";
            }
            if(t.matches(".*(变回小白猫|变成小白猫|换成小白猫|换回小白猫|小白猫形象|换成小猫|变成小猫|小猫形象).*")){
                XiaobaiView.setSkin(this,"cat"); // v0.7.37 原地换形象，不整页重建防白屏
                return "喵，换好啦，我现在是小白猫形象。想变回小胖就说「变成小胖」。";
            }
            if(t.matches(".*(换回小白|变回小白|原小白形象|换成小白|变成小白).*")){
                XiaobaiView.setSkin(this,"xiaobai"); // v0.7.37 原地换形象，不整页重建防白屏
                return "换回原小白形象啦。想变小胖就说「变成小胖」，想变小白猫就说「变回小白猫」。";
            }
            if(t.matches(".*(换成|变成|换)(小羊|小狗|兔子|机器人).*")){
                String k=t.contains("小羊")?"sheep":t.contains("小狗")?"dog":t.contains("兔子")?"rabbit":"robot";
                XiaobaiView.setSkin(this,k); // v0.7.37 原地换形象，不整页重建防白屏
                return "换好啦，我现在是"+XiaobaiView.skinLabel(k)+"。还能换小胖、小白猫、小羊、原小白、小狗、兔子、机器人。";
            }
            if(t.matches(".*(声音高一点|音调高|声音尖一点).*")){
                float v=Math.min(1.8f,store.prefs.getFloat("tts_pitch",1.15f)+0.15f);
                store.prefs.edit().putFloat("tts_pitch",v).apply();
                if(speaker!=null){ speaker.applyVoicePrefs(); speaker.speakAsync("好啦，声音调高了，听听这样行不行。",null); }
                return "声音调高啦。说「声音低一点」可以调回去，设置→声音和虚拟形象里也能选系统音色、调语速试听。";
            }
            if(t.matches(".*(声音低一点|音调低|声音沉一点).*")){
                float v=Math.max(0.6f,store.prefs.getFloat("tts_pitch",1.15f)-0.15f);
                store.prefs.edit().putFloat("tts_pitch",v).apply();
                if(speaker!=null){ speaker.applyVoicePrefs(); speaker.speakAsync("好啦，声音调低了，听听这样行不行。",null); }
                return "声音调低啦。";
            }
            if(t.matches(".*(说话快一点|语速快).*")){
                float v=Math.min(1.8f,store.prefs.getFloat("tts_rate",1.0f)+0.2f);
                store.prefs.edit().putFloat("tts_rate",v).apply();
                if(speaker!=null) speaker.applyVoicePrefs();
                return "语速调快啦。";
            }
            if(t.matches(".*(说话慢一点|语速慢).*")){
                float v=Math.max(0.5f,store.prefs.getFloat("tts_rate",1.0f)-0.2f);
                store.prefs.edit().putFloat("tts_rate",v).apply();
                if(speaker!=null) speaker.applyVoicePrefs();
                return "语速调慢啦。";
            }
            if(t.matches(".*(下载本机模型|下载本地模型|装本机模型).*")){
                LocalModel.Spec sp=(t.contains("3b")||t.contains("3B")||t.contains("大模型"))?LocalModel.SPECS[2]:t.contains("轻量")||t.contains("0.5")?LocalModel.SPECS[1]:LocalModel.SPECS[0];
                String r=LocalModel.download(this,sp,null);
                if(LocalModel.ready(this,sp)){ store.setModel("local",sp.id);
                    store.prefs.edit().putString("local_model_id",sp.id).apply(); }
                return r;
            }
            if(t.matches(".*(用本机模型|切换到本机模型|本机模型聊天|离线模型).*")){
                LocalModel.Spec sp=t.contains("轻量")||t.contains("0.5")?LocalModel.SPECS[1]:LocalModel.current(store);
                if(!LocalModel.ready(this,sp))
                    return sp.name+" 还没下载（"+sp.note+"）。说「下载本机模型」我就开始下，建议连 WiFi；下完没网没 Key 也能聊。";
                store.setModel("local",sp.id);
                store.prefs.edit().putString("local_model_id",sp.id).apply();
                return "切到手机本机模型啦："+sp.name+"，离线运行，不花钱。工具调用比云端大模型弱一点，复杂任务随时说「切回云端」。";
            }
            if(t.matches(".*(切回云端|用云端模型).*")){
                store.setModel("siliconflow","Qwen/Qwen2.5-7B-Instruct");
                return "切回硅基免费云端啦（需要填过硅基 Key）。";
            }
            if(t.matches(".*(本机模型状态|本地模型状态|看看本机模型).*"))
                return LocalModel.statusText(this);
            if(t.startsWith("给自己加个技能")||t.startsWith("自我进化")){
                String want=t.replaceAll("^(给自己加个技能|自我进化)[:：]?","").trim();
                if(want.isEmpty()) return "想让我给自己加什么技能？比如「给自己加个技能：每天提醒我喝水」。技能即时生效，说「停用技能 名字」可回滚。";
                return evolveSkill(want);
            }
            if(t.matches(".*(检查官网更新|扫描官网|官网最新).*")&&t.length()<=16){
                Updater.Info site=Updater.scanSite();
                store.prefs.edit().putLong("site_scan_last",System.currentTimeMillis())
                    .putString("site_latest",site==null?"":site.tag).apply();
                if(site==null) return "官网这次没扫到安装包信息（可能没网或页面改版），没事，不影响使用。";
                if(!site.newer) return "扫过官网了，官网最新是 v"+site.tag+"，你装的是 v"+Updater.CURRENT+"，不用更新。";
                return "官网有新版 v"+site.tag+"（你装的是 v"+Updater.CURRENT
                    +"）。去「设置 → 更新与自我进化 → 扫描官网」点立即更新，下载后系统安装界面需要你点确认。";
            }
            if(t.matches(".*(检查更新|有没有新版|更新小白).*")&&t.length()<=16){
                Updater.Info info=Updater.check();
                if(!info.newer) return "已经是最新版 v"+Updater.CURRENT+"（线上最新 v"+info.tag+"）。";
                return "有新版 v"+info.tag+"（"+(info.size/1048576)+"MB）。去「设置 → 更新与自我进化 → 检查更新」下载，下载后系统安装界面需要你点确认，安卓不允许静默安装。";
            }
            if(t.matches(".*(我的身份|我的唯一ID|我的二维码|好友列表|看看好友).*")&&t.length()<=16)
                return "我是"+Identity.myName(store)+"，唯一ID "+Identity.myId(store)+" "+Identity.tail(Identity.pubHex(store))
                    +"。二维码名片在底部「互联 → 身份与好友互联」。\n"+Identity.friendsText(store);
            {
                // v0.7.34 B 主动索取技能：「我要老张的小白的技能」「我要拥有老张小白的能力」
                java.util.regex.Matcher rq=java.util.regex.Pattern.compile(
                    "^(?:我要|我想要|想要)(?:拥有)?(.+?)(?:的)?(?:技能|能力)$").matcher(t);
                java.util.regex.Matcher rq2=java.util.regex.Pattern.compile(
                    "^向(.+?)(?:请求|索取)(?:分享)?技能$").matcher(t);
                String who=null;
                if(rq.matches()) who=rq.group(1).trim();
                else if(rq2.matches()) who=rq2.group(1).trim();
                if(who!=null){
                    who=who.replaceAll("(的小白|小白)$","").trim();
                    java.util.List<Identity.Friend> hits=Identity.match(store,who);
                    if(hits.isEmpty()){
                        // 备注名本身带「小白」时再按原样匹配一次
                        hits=Identity.match(store,who+"的小白");
                    }
                    if(hits.isEmpty()) return "没找到叫「"+who+"」的好友。先扫码加好友，再向它请求技能。\n"
                        +Identity.friendsText(store);
                    if(hits.size()>1){
                        StringBuilder sb=new StringBuilder("有好几个匹配的，你指的是哪个？说清备注名或尾号：");
                        for(Identity.Friend f:hits) sb.append("\n· ").append(f.display());
                        return sb.toString();
                    }
                    Identity.Friend f=hits.get(0);
                    return "向："+f.display()+" 请求技能\n"+SkillShare.sendRequest(this,store,f);
                }
            }
            if(t.matches(".*(开启跨网互联|打开跨网互联).*")) return Relay.startListen(this,store);
            if(t.matches(".*(关闭跨网互联).*")) return Relay.stopListen(store);
            if(t.matches(".*(跨网收件箱).*")) return Relay.inbox(store);
            {
                java.util.regex.Matcher fm=java.util.regex.Pattern.compile(
                    "^(?:把)?(.+?)(?:发给|发送给)(.+)$").matcher(t);
                java.util.regex.Matcher mm=java.util.regex.Pattern.compile(
                    "^给(.+?)(?:发消息|说)[:：](.+)$").matcher(t);
                if(mm.matches()){
                    java.util.List<Identity.Friend> hits=Identity.match(store,mm.group(1).trim());
                    if(hits.isEmpty()) return "没找到叫「"+mm.group(1).trim()+"」的好友。\n"+Identity.friendsText(store);
                    if(hits.size()>1){
                        StringBuilder sb=new StringBuilder("有好几个匹配的，你指的是哪个？说清备注名或尾号：");
                        for(Identity.Friend f:hits) sb.append("\n· ").append(f.display());
                        return sb.toString();
                    }
                    Identity.Friend f=hits.get(0);
                    return "发给："+f.display()+"\n"+Relay.send(this,store,f,"msg",mm.group(2).trim());
                }
                if(fm.matches()&&(t.contains("文件")||fm.group(1).contains("."))){
                    java.util.List<Identity.Friend> hits=Identity.match(store,fm.group(2).trim());
                    if(hits.isEmpty()) return "没找到叫「"+fm.group(2).trim()+"」的好友。\n"+Identity.friendsText(store);
                    if(hits.size()>1){
                        StringBuilder sb=new StringBuilder("有好几个匹配的，你指的是哪个？说清备注名或尾号：");
                        for(Identity.Friend f:hits) sb.append("\n· ").append(f.display());
                        return sb.toString();
                    }
                    Identity.Friend f=hits.get(0);
                    File dir=new File(getFilesDir(),"files");
                    File[] fs=dir.listFiles(); File latest=null;
                    if(fs!=null) for(File x:fs) if(x.isFile()&&!x.getName().endsWith(".part")
                            &&!x.getName().startsWith("xiaobai-backup-")
                            &&(latest==null||x.lastModified()>latest.lastModified())) latest=x;
                    if(latest==null) return "还没有生成过文件，先让我生成一个再发。";
                    return "发给："+f.display()+"，文件 "+latest.getName()+"\n"
                        +Relay.sendFile(this,store,f,latest);
                }
            }
            if(t.matches(".*(开启互联|打开互联).*")) return AgentPlus.startLan(this,store);
            if(t.matches(".*(关闭互联|关掉互联).*")) return AgentPlus.stopLan(store);
            if(t.matches(".*(发现小白|找.*小白设备|互联.*发现).*")) return AgentPlus.lanDiscover();
            if(t.matches(".*(互联收件箱|互联.*消息).*")) return AgentPlus.lanInbox(store);
            if(t.startsWith("找文件")||t.startsWith("文件发现"))
                return AgentPlus.fileFind(this,t.replaceAll("^(找文件|文件发现)[:：]?","").trim());
            if(t.startsWith("代码探索")||t.startsWith("探索代码"))
                return AgentPlus.codeExplore(this,"tree",t);
            if(t.startsWith("子Agent")||t.startsWith("子agent")||t.startsWith("并行办"))
                return AgentPlus.subAgents(this,store,t.replaceAll("^(子Agent|子agent|并行办)[:：]?","").trim());
            if(t.matches(".*(你有哪些技能|你的技能|技能菜单).*"))
                return Tools.skillsText();
            if(t.matches(".*(你会什么|你能干什么|你能做什么|自检).*") && t.length()<=16)
                return LocalTools.selfCheck(this,store);

            // v0.7.25 生成文件直达工具：真文件交付，不给链接、不空口承诺
            if(t.matches(".*(可以|能|会不会|能不能).*(生成|做).*(?i:ppt|word|excel|pdf|文档|表格|文件).*") && t.length()<=22)
                return "能，我本机直接做成真文件发你，点卡片就能打开，不用下载链接。支持 PPT、Word、Excel、PDF、文本/Markdown。比如说「生成一个包含佛汝德数实验内容的PPT」。";
            FileMaker.Intent fileIntent=FileMaker.parseIntent(t);
            if(fileIntent!=null)
                return FileMaker.generate(this,store,fileIntent.type,fileIntent.topic,null);

            // v0.7.50 确定性直达：要看/生成某一段（没带「视频」二字也算）必须真调视频工具，
            // 绝不让硅基等文字模型纯文字声称「视频生成好了」。上下文取最近对话拼提示词。
            if(t.matches(".*(把)?第[一二三四五六七八九十0-9]+段.*(给我看|看看|发给我|生成|做出来|来一下).*")
                    || t.matches(".*(给我看|发给我|看看)(一下)?(这一段|那一段|第一段|刚才那段).*")
                    || t.matches(".*(视频|短片).*(给我看|发给我|看看).*")){
                StringBuilder ctxSb=new StringBuilder();
                if(conv!=null){
                    int from=Math.max(0,conv.messages.size()-8);
                    for(int i=from;i<conv.messages.size();i++){
                        String[] mm=conv.messages.get(i);
                        String tx=Tools.stripProtocol(mm[1]).trim();
                        if(tx.length()>300) tx=tx.substring(0,300);
                        if(!tx.isEmpty()) ctxSb.append(tx).append(" ");
                    }
                }
                String prompt=(ctxSb.length()>0?ctxSb.toString():"")+t;
                if(prompt.length()>500) prompt=prompt.substring(prompt.length()-500);
                return Tools.generateVideo(this,store,prompt);
            }
            // v0.7.21 生成视频直达工具，绝不让模型说做不到
            if(t.contains("视频")){
                if(t.matches(".*(可以|能|会不会|能不能).*(生成|做).*视频.*") && t.length()<=20)
                    return "能生成视频。填了智谱Key走免费云端真视频模型（约5秒）；没填Key我本机把图片做成6秒动效+字幕+配音视频。告诉我想生成什么，比如「生成一个小白跳舞的视频」。";
                boolean genV=t.matches(".*(生成|做|来|拍|给我|发我)(一个|一段|个|段)?.*视频.*")
                    || t.startsWith("生成视频") || t.startsWith("做视频");
                if(genV){
                    String prompt=t;
                    int colon=Math.max(t.indexOf('：'),t.indexOf(':'));
                    if(colon>=0 && colon<t.length()-1) prompt=t.substring(colon+1).trim();
                    else prompt=t.replaceAll("^(帮我|请|麻烦)?(生成|做|来|拍)(一个|一段|个|段)?","")
                                 .replaceAll("(的)?视频$","").trim();
                    if(prompt.isEmpty()) prompt=t;
                    if(prompt.contains("小白"))
                        prompt=prompt+(XiaobaiView.isXiaopangSkin(this)
                            ?"，小胖形象：胖胖的纯白绒毛玩偶、圆脸原样不变、黑眼睛粉色腮红，可爱治愈风"
                            :XiaobaiView.isCatSkin(this)
                            ?"，白色小白猫形象：粉耳朵粉鼻子黑眼睛蓬松大尾巴，可爱治愈风"
                            :"，白色圆脸胖乎乎毛茸茸的小白玩偶形象，可爱治愈风");
                    return Tools.generateVideo(this,store,prompt);
                }
            }
            java.util.regex.Matcher sm=java.util.regex.Pattern.compile(
                "(?:搜一下|搜索|搜|找一下|找)(?:一下)?(.+?)(?:的)?(?:图片|照片|图)$").matcher(t);
            if(t.contains("图片搜索")||t.startsWith("搜图片")||t.startsWith("搜图")){
                String kw=t.replaceAll("^(图片搜索|搜图片|搜图)[:：\\s]*","").trim();
                if(!kw.isEmpty()) return Tools.searchImages(kw);
            }
            if(sm.find() && (t.contains("图片")||t.contains("照片"))){
                String kw=sm.group(1).trim().replaceAll("^(一下|一张|几张)","").trim();
                if(!kw.isEmpty() && kw.length()<=40) return Tools.searchImages(kw);
            }
            boolean gen=t.matches(".*(生成|画|做|来)(一张|个|幅)?.*(图片|照片|图|画).*")
                || t.startsWith("生成图片") || t.startsWith("画一张") || t.startsWith("画个");
            if(gen){
                String prompt=t;
                int colon=Math.max(t.indexOf('：'),t.indexOf(':'));
                if(colon>=0 && colon<t.length()-1) prompt=t.substring(colon+1).trim();
                else prompt=t.replaceAll("^(帮我|请|麻烦)?(生成|画|做|来)(一张|一个|一幅|个)?","")
                             .replaceAll("(的)?(图片|照片|图|画)$","").trim();
                if(prompt.isEmpty()) prompt=t;
                if(prompt.contains("小白") && !prompt.toLowerCase().contains("plush"))
                    prompt=prompt+(XiaobaiView.isXiaopangSkin(this)
                        ?"，小胖形象：胖胖的纯白绒毛玩偶、圆脸原样不变、黑眼睛粉色腮红，可爱治愈风"
                        :XiaobaiView.isCatSkin(this)
                        ?"，白色小白猫形象：粉耳朵粉鼻子黑眼睛蓬松大尾巴，可爱治愈风"
                        :"，白色圆脸胖乎乎毛茸茸的小白玩偶形象，可爱治愈风");
                return Tools.generateImage(store,prompt);
            }
        }catch(Exception ignored){}
        return null;
    }
    /** v0.7.18 确定性直达意图（借鉴 PokeClaw 三层流水线：简单指令零模型往返）。
     *  任务/例行/审计/工作区/读屏/打开App/屏幕动作本机直办；返回 null 才走本机小脑/模型。 */
    String agentIntent(String q){
        if(q==null) return null;
        String t=q.trim();
        try{
            // v0.7.23 纯本机能力层：没配模型/没网也能干（电话短信手电筒导航自检等）
            String local=LocalTools.execute(this,store,t);
            if(local!=null) return local;
            if(t.matches(".*(任务清单|我的任务|看看任务|有哪些任务).*"))
                return Tools.execute(this,store,Tools.makeCall("tasks",new org.json.JSONObject()));
            java.util.regex.Matcher addM=java.util.regex.Pattern
                .compile("(?:记个任务|添加任务|新建任务|加个任务)[:：\\s]*(.+)").matcher(t);
            if(addM.find()){
                org.json.JSONObject a=new org.json.JSONObject().put("op","add").put("title",addM.group(1).trim());
                return Tools.execute(this,store,Tools.makeCall("tasks",a));
            }
            java.util.regex.Matcher doneM=java.util.regex.Pattern
                .compile("(?:完成任务|任务完成)[:：\\s]*(.+)").matcher(t);
            if(doneM.find()){
                org.json.JSONObject a=new org.json.JSONObject().put("op","done").put("title",doneM.group(1).trim());
                return Tools.execute(this,store,Tools.makeCall("tasks",a));
            }
            if(t.matches(".*(例行任务|我的例行|定时任务).*"))
                return Tools.execute(this,store,Tools.makeCall("routines",new org.json.JSONObject()));
            if(t.matches(".*(操作记录|审计日志|操作审计|你做过什么|最近的操作).*"))
                return Tools.execute(this,store,Tools.makeCall("audit",new org.json.JSONObject()));
            if(t.matches(".*(文件工作区|笔记工作区|我的文件|工作区里).*"))
                return Tools.execute(this,store,Tools.makeCall("workspace",new org.json.JSONObject()));
            if(t.matches(".*(读一下.*屏幕|读屏|屏幕上有什么|看看屏幕).*"))
                return Tools.execute(this,store,Tools.makeCall("screen_read",new org.json.JSONObject()));
            if(t.equals("返回上一页")||t.equals("帮我返回")||t.equals("返回"))
                return Tools.execute(this,store,Tools.makeCall("ui_action",
                    new org.json.JSONObject().put("action","back")));
            if(t.matches(".*(回主页|回到桌面|回桌面).*"))
                return Tools.execute(this,store,Tools.makeCall("ui_action",
                    new org.json.JSONObject().put("action","home")));
            // v0.7.22 OpenClaw 等价能力直达（本机/自备Token，零模型往返）
            if(t.matches(".*(看看通道|通道接入|多通道|有哪些通道).*"))
                return Tools.execute(this,store,Tools.makeCall("channel",new org.json.JSONObject()));
            java.util.regex.Matcher chM=java.util.regex.Pattern
                .compile("发到\\s*(Telegram|Discord|Slack|飞书|钉钉|WhatsApp|Webhook)[:：\\s]*(.+)",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(t);
            if(chM.find()){
                String ch=chM.group(1).toLowerCase(java.util.Locale.ROOT);
                if(ch.equals("飞书")) ch="feishu"; else if(ch.equals("钉钉")) ch="dingtalk";
                org.json.JSONObject a=new org.json.JSONObject().put("op","send").put("channel",ch).put("text",chM.group(2).trim());
                // 外发需主人确认（审批守卫同级）：这里已是主人亲口指令，直接执行并记审计
                return ClawHub.channelSend(store,ch,chM.group(2).trim());
            }
            if(t.matches(".*(节点状态|网关状态|设备能力|本机节点).*"))
                return Tools.execute(this,store,Tools.makeCall("node_status",new org.json.JSONObject()));
            if(t.matches(".*(心跳检查|心跳).*") && t.length()<=12)
                return Tools.execute(this,store,Tools.makeCall("heartbeat",new org.json.JSONObject()));
            if(t.matches(".*(定时任务|看看定时|cron).*"))
                return Tools.execute(this,store,Tools.makeCall("cron",new org.json.JSONObject()));
            if(t.matches(".*(会话列表|有哪些会话|多会话).*"))
                return Tools.execute(this,store,Tools.makeCall("sessions",new org.json.JSONObject()));
            if(t.matches(".*(技能系统|看看技能).*"))
                return Tools.execute(this,store,Tools.makeCall("skill_manage",new org.json.JSONObject()));
            java.util.regex.Matcher skDel=java.util.regex.Pattern.compile("删除技能[:：\\s]*(.+)").matcher(t);
            if(skDel.find()) return ClawHub.deleteSkill(store,skDel.group(1).trim());
            java.util.regex.Matcher skM=java.util.regex.Pattern.compile("(停用|启用)技能[:：\\s]*(.+)").matcher(t);
            if(skM.find())
                return ClawHub.setSkillEnabled(store,skM.group(2).trim(),"启用".equals(skM.group(1)));
            if(t.startsWith("导入技能")){
                String content=t.replaceFirst("^导入技能[:：\\s]*","");
                if(content.length()<20) return "把 SKILL.md 全文粘贴在「导入技能」后面发给我，或在「小白管家 → 通道与节点」里粘贴保存。";
                return ClawHub.importSkill(store,content);
            }
            java.util.regex.Matcher subM=java.util.regex.Pattern.compile("^子任务[:：\\s]*(.+)").matcher(t);
            if(subM.find())
                return ClawHub.subtask(store,"add",subM.group(1).trim());
            if(t.matches(".*(跑子任务|执行子任务).*"))
                return ClawHub.runSubtasks(this,store);
            if(t.matches(".*(看看子任务|子任务队列).*"))
                return ClawHub.subtask(store,"list","");
            java.util.regex.Matcher cvM=java.util.regex.Pattern.compile("^做张卡片[:：\\s]*(.+)").matcher(t);
            if(cvM.find()){
                String[] parts=cvM.group(1).split("\\|");
                return ClawHub.canvas(store,parts[0].trim(),
                    parts.length>1?parts[1].trim():"",parts.length>2?parts[2].trim():"");
            }
            if(t.matches(".*(硅基流动有哪些功能|硅基.*功能|硅基全功能).*"))
                return SiliconFlow.capabilityText(store);
            if(t.matches(".*(硅基.*有哪些模型|看看硅基.*模型).*"))
                return Tools.execute(this,store,Tools.makeCall("siliconflow",
                    new org.json.JSONObject().put("op","models")));
            java.util.regex.Matcher ttsM=java.util.regex.Pattern.compile("用硅基语音读[:：\\s]*(.+)").matcher(t);
            if(ttsM.find())
                return Tools.execute(this,store,Tools.makeCall("siliconflow",
                    new org.json.JSONObject().put("op","tts").put("text",ttsM.group(1).trim())));
            java.util.regex.Matcher ocrM=java.util.regex.Pattern.compile("(提取图中文字|OCR|识别图片文字)[:：\\s]*(https?://\\S+)").matcher(t);
            if(ocrM.find())
                return Tools.execute(this,store,Tools.makeCall("siliconflow",
                    new org.json.JSONObject().put("op","ocr").put("image",ocrM.group(2).trim())));
            java.util.regex.Matcher brM=java.util.regex.Pattern.compile("^(?:帮我|请|麻烦)?(?:打开网页|浏览器打开|打开一下|打开)[:：\\s]*(https?://\\S+)").matcher(t);
            if(brM.find())
                return Tools.execute(this,store,Tools.makeCall("browser",
                    new org.json.JSONObject().put("op","open").put("url",brM.group(1).trim())));
            java.util.regex.Matcher wakeM=java.util.regex.Pattern.compile("(开启|关闭)语音唤醒").matcher(t);
            if(wakeM.find()){
                boolean on="开启".equals(wakeM.group(1));
                store.prefs.edit().putBoolean("wake_enabled",on).apply();
                store.addAudit("语音唤醒",on?"开启":"关闭","已保存");
                return on?"语音唤醒已开：在通话页说「小白」就能连续语音对话。后台常驻唤醒受系统限制，我不做耗电挂机，打开 App 即可。"
                         :"语音唤醒已关。点通话按钮照样能连续语音对话。";
            }
            // v0.7.23 口语理解打开应用：「打开我的淘宝」→淘宝、「帮我打开一下美团吧」→美团、
            // 「我想用微信」→微信、「去抖音看看」→抖音；没装明说听懂了但没装+网页版下一步。
            String webApp=AppLauncher.parseOpenWeb(t);
            if(webApp!=null) return AppLauncher.openWeb(this,webApp);
            String openApp=AppLauncher.parseOpenApp(t);
            if(openApp!=null)
                return Tools.execute(this,store,Tools.makeCall("open_app",
                    new org.json.JSONObject().put("app",openApp)));
        }catch(Exception ignored){}
        return null;
    }
    /** v0.7.18 审批弹窗（工作线程阻塞等待主人点头，90 秒没答算拒绝并记审计）。 */
    boolean confirmTool(final Tools.Call call, final AgentGuard.Decision d){
        String grantKey=call.name+"|"+d.level;
        if(sessionGrants.contains(grantKey)) return true;
        final java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
        final boolean[] allowed={false};
        runOnUiThread(()->{
            setWorkStatus("需要批准");
            new AlertDialog.Builder(this)
                .setTitle("小白想做："+Tools.label(call.name)+"（"+AgentGuard.levelLabel(d.level)+"）")
                .setMessage(d.reason+"\n\n参数："+(call.args==null?"":call.args.toString())
                    +"\n\n付款/登录/发送类小白永远不代办。")
                .setPositiveButton("允许一次",(dlg,w)->{ allowed[0]=true; latch.countDown(); })
                .setNeutralButton("本次聊天都允许",(dlg,w)->{
                    allowed[0]=true; sessionGrants.add(grantKey); latch.countDown(); })
                .setNegativeButton("拒绝",(dlg,w)->latch.countDown())
                .setOnCancelListener(dlg->latch.countDown())
                .show();
        });
        try{ latch.await(90,java.util.concurrent.TimeUnit.SECONDS); }
        catch(Exception ignored){}
        store.addAudit("审批·"+Tools.label(call.name),
            call.args==null?"":call.args.toString(), allowed[0]?"主人允许":"主人拒绝/超时");
        return allowed[0];
    }
    /** v0.7.18 主动性：每天首次打开 App，把未完成任务+今日例行汇总进主聊天（本机，无服务器推送）。 */
    void proactiveCheck(){
        try{
            String today=new SimpleDateFormat("yyyy-MM-dd",Locale.CHINA).format(new Date());
            if(today.equals(store.prefs.getString("proactive_day",""))) return;
            store.prefs.edit().putString("proactive_day",today).apply();
            int open=0; StringBuilder sb=new StringBuilder();
            for(Store.TaskItem t:store.tasks()) if(!"done".equals(t.status)){
                open++; if(sb.length()<240) sb.append("\n· ").append(t.title);
            }
            StringBuilder rb=new StringBuilder();
            for(Store.Routine r:store.routines()) if(r.enabled)
                rb.append("\n· ").append(r.timeText()).append(" ").append(r.title);
            if(open==0 && rb.length()==0) return;
            String body=(open>0?"还有 "+open+" 件任务没做完："+sb+"\n":"任务清单清空啦。\n")
                +(rb.length()>0?"今天的例行："+rb:"");
            store.addMainChatMessage("主人，今天提醒你一下：\n"+body.trim());
            store.addAudit("主动提醒","今日汇总","已写入主聊天");
        }catch(Exception ignored){}
    }
    /**
     * 模型+工具循环。cancelled 为真时在每一步前后抛错放弃交付；
     * 模型连接由 ChatClient.cancelActive() 断开，工具结果返回后也会被丢弃。
     * holder 非空时流式更新聊天泡（首字前保持三点打字气泡）；
     * trackTask 时同步更新浮动任务卡步骤；通话中同步更新通话状态胶囊。
     */
    String agentLoop(Store.Conversation c,String image,ReplyHolder holder,
                     java.util.function.BooleanSupplier cancelled,
                     boolean trackTask,int epoch) throws Exception {
        List<String> imgs=new ArrayList<>(); if(image!=null) imgs.add(image);
        return agentLoop(c,imgs,null,holder,cancelled,trackTask,epoch);
    }
    String agentLoop(Store.Conversation c,List<String> images,String videoPath,ReplyHolder holder,
                     java.util.function.BooleanSupplier cancelled,
                     boolean trackTask,int epoch) throws Exception {
        ChatClient.currentConvId=c.id; // v0.7.18 摘要注入定位
        // v0.7.18 长对话自动摘要压缩：超过 60 条把旧消息压成摘要，只留最近 24 条原文
        if(c.messages.size()>60) store.compressConversation(c,24);
        // v0.6.4 延迟深挖：简单问题本地直答，不绕模型（省1-2轮模型往返约2-8秒）
        // v0.7.47 确定性直达：看链接视频 / 看视频文件 / 发图生成视频，不绕模型
        {
            String lastUser="";
            for(int i=c.messages.size()-1;i>=0;i--)
                if("user".equals(c.messages.get(i)[0])){ lastUser=c.messages.get(i)[1]; break; }
            String directMedia=null;
            if(videoPath!=null) directMedia=VideoWatch.watchFile(this,store,videoPath,lastUser);
            else if(VideoWatch.isVideoLink(lastUser))
                directMedia=VideoWatch.watchLink(this,store,VideoWatch.firstUrl(lastUser),lastUser);
            else if(images!=null&&!images.isEmpty()
                    && lastUser.matches("(?s).*(生成视频|图生视频|做成视频|动起来|让.*动|变成视频).*"))
                directMedia=Tools.generateVideo(this,store,lastUser,images.get(0),Tools.lastImagePath);
            if(directMedia!=null){
                ChatClient.lastAnswerSource="本机小脑";
                c.messages.add(new String[]{"assistant",directMedia});
                store.upsertConversation(c);
                if(holder!=null){ final String dm=directMedia;
                    runOnUiThread(()->ensureReplyBubble(holder,Tools.stripProtocol(dm))); }
                return directMedia;
            }
        }
        if((images==null||images.isEmpty()) && !c.messages.isEmpty()
                && !c.messages.get(c.messages.size()-1)[1].contains("[[FILE:")
                && !c.messages.get(c.messages.size()-1)[1].contains("[[VIDEO:")){
            String[] last=c.messages.get(c.messages.size()-1);
            if(last[0].equals("user")){
                String direct=imageOrSkillsIntent(last[1]); // v0.7.17 生图/搜图/技能直达工具，不绕模型瞎编
                if(direct==null) direct=agentIntent(last[1]); // v0.7.18 任务/例行/审计/读屏等确定性直达
                if(direct==null) direct=LocalBrain.answer(this,store,last[1]); // v0.6.9 本机小脑毫秒直答
                if(direct!=null){
                    ChatClient.lastAnswerSource="本机小脑";
                    final String directFinal=direct;
                    c.messages.add(new String[]{"assistant",direct});
                    store.upsertConversation(c);
                    java.util.function.Consumer<String> sink=earlySpeakSink;
                    if(sink!=null) sink.accept(direct);
                    if(holder!=null) runOnUiThread(()->ensureReplyBubble(holder,directFinal));
                    return direct;
                }
            }
        }
        // v0.7.18 没配置模型：本机小脑扩充兜底先办，办不了友好引导配置，不报错不装死
        if(!store.hasUsableModel()){
            String lastUser="";
            for(int i=c.messages.size()-1;i>=0;i--)
                if("user".equals(c.messages.get(i)[0])){ lastUser=c.messages.get(i)[1]; break; }
            String local=LocalBrain.answerFallback(this,store,lastUser);
            String reply=local!=null?local:LocalBrain.noModelGuide(store);
            c.messages.add(new String[]{"assistant",reply});
            store.upsertConversation(c);
            java.util.function.Consumer<String> sink2=earlySpeakSink;
            if(sink2!=null) sink2.accept(Tools.stripProtocol(reply));
            if(holder!=null){
                final String replyFinal=reply;
                runOnUiThread(()->ensureReplyBubble(holder,Tools.stripProtocol(replyFinal)));
            }
            return reply;
        }
        String out="";
        String lastToolSig=""; int repeatTool=0; // v0.7.18 卡死检测：同一工具同参数重复就收尾
        for(int step=0; step<4; step++){
            if(cancelled.getAsBoolean()) throw new Exception("已停止");
            final boolean first = step==0;
            final long[] lastUi={0};
            out=ChatClient.chatImages(store,new ArrayList<>(c.messages),first?images:null,partial->{
                // v0.6.2：通话逐句早播（不等全文）；聊天 UI 节流 60ms 防逐 token 卡顿，首字立即显示
                java.util.function.Consumer<String> sink=earlySpeakSink;
                if(sink!=null && !cancelled.getAsBoolean()) sink.accept(partial);
                long now=System.currentTimeMillis();
                if(lastUi[0]!=0 && now-lastUi[0]<60) return;
                lastUi[0]=now;
                runOnUiThread(()->{
                    if(cancelled.getAsBoolean()) return;
                    // v0.7.24 工作细节隐藏：流式半截文字/链接不上屏，只显示「工作中」特效，
                    // 最终回复整条到达后再显示（通话早播走 earlySpeakSink，不受影响）。
                    if(!Tools.stripProtocol(partial).isEmpty()){
                        setMascotState(XiaobaiView.State.WORKING);
                        setWorkStatus("工作中");
                        if(trackTask) updateTask(epoch,"小白","工作中");
                    }
                    scrollChat();
                });
            });
            if(cancelled.getAsBoolean()) throw new Exception("已停止");
            java.util.List<Tools.Call> calls=Tools.parseCalls(out);
            Tools.Call call=calls.isEmpty()?null:calls.get(0);
            if(call==null){
                if(Tools.looksLikeToolCall(out) && step<3){
                    // 像工具调用但解析不了：绝不把原始语法显示给用户，
                    // 让模型按正确格式重来或直接中文回答。
                    c.messages.add(new String[]{"assistant",out});
                    c.messages.add(new String[]{"user","【系统】你刚才输出的是工具调用语法，用户看不懂。"
                        +"需要查信息就严格按 [[TOOL: 工具名 {\"参数\":\"值\"}]] 一行输出；"
                        +"不需要工具就直接用自然的中文回答。不要再输出裸的工具名和 JSON。"});
                    store.upsertConversation(c);
                    runOnUiThread(()->{
                        if(cancelled.getAsBoolean()) return;
                        setWorkStatus("正在重新整理");
                        if(trackTask) updateTask(epoch,"小白","正在重新整理");
                    });
                    continue;
                }
                // v0.7.25 防假承诺：模型声称文件已生成/可下载却没有真文件 → 改走文件生成工具真交付
                String guarded=guardFilePromise(c,out);
                c.messages.add(new String[]{"assistant",guarded});
                store.upsertConversation(c);
                if(!guarded.equals(out) && holder!=null){
                    final String g=guarded;
                    runOnUiThread(()->ensureReplyBubble(holder,Tools.stripProtocol(g)));
                }
                return guarded;
            }
            // v0.7.18 卡死检测（借鉴 nanoMuse stuck detection）：同工具同参数连来两次，停下来汇报
            String sig=call.name+"|"+(call.args==null?"":call.args.toString());
            if(sig.equals(lastToolSig)) repeatTool++; else { lastToolSig=sig; repeatTool=0; }
            if(repeatTool>=1){
                String wrap="我试了两次「"+Tools.label(call.name)+"」都没推进，先停在这里，免得原地打转。你换个说法，或者告诉我下一步想怎么做。";
                c.messages.add(new String[]{"assistant",wrap});
                store.upsertConversation(c);
                store.addAudit("卡死检测",sig,"已停止重复调用并汇报");
                return wrap;
            }
            c.messages.add(new String[]{"assistant",out});
            final String activity=calls.size()>1?"正在并行查 "+calls.size()+" 件事":activityForTool(call);
            final String toolTitle=calls.size()>1?"并行工具":Tools.label(call.name);
            runOnUiThread(()->{
                if(cancelled.getAsBoolean()) return;
                // v0.7.24 不再往聊天里贴工具名小字，工作中只看特效气泡+顶栏
                setWorkStatus("工作中");
                setMascotState(XiaobaiView.State.WORKING); // v0.7.18 工具执行=工作帧（戴耳机抱电脑打字）
                if(trackTask) updateTask(epoch,toolTitle,activity);
                if(callActive) setCallState("正在办事");
            });
            // v0.7.18 审批路由：每个工具先过守卫，需问的弹窗等主人点头（拒绝就把原因喂回模型收尾）
            java.util.List<Tools.Call> approved=new java.util.ArrayList<>();
            String deniedNote="";
            for(Tools.Call one:calls){
                AgentGuard.Decision dec=AgentGuard.decide(store,one.name,
                    one.args==null?"":one.args.toString());
                if(dec.action==AgentGuard.ASK && !confirmTool(one,dec)){
                    deniedNote="主人没有批准「"+Tools.label(one.name)+"」，这个动作没做。";
                    continue;
                }
                approved.add(one);
            }
            String result=approved.isEmpty()?deniedNote
                :(deniedNote.isEmpty()?"":deniedNote+"\n")+Tools.executeAll(this,store,approved);
            if(cancelled.getAsBoolean()) throw new Exception("已停止");
            // v0.6.4：简单工具结果直接拼人话返回，不回模型二次生成（省一轮约1-4秒）
            if(calls.size()==1 && approved.size()==1
                    && (call.name.equals("weather")||call.name.equals("time")||call.name.equals("calc")
                    ||call.name.equals("generate_image")||call.name.equals("search_images")
                    ||call.name.equals("skills")||call.name.equals("delete_chat")
                    ||call.name.equals("translate")||call.name.equals("tasks")
                    ||call.name.equals("routines")||call.name.equals("audit")
                    ||call.name.equals("workspace")||call.name.equals("screen_read")
                    ||call.name.equals("open_app")||call.name.equals("ui_action")
                    ||call.name.equals("generate_file")||call.name.equals("generate_video"))){
                String direct=Tools.stripProtocol(result).trim();
                c.messages.add(new String[]{"assistant",direct});
                store.upsertConversation(c);
                java.util.function.Consumer<String> sink=earlySpeakSink;
                if(sink!=null) sink.accept(direct);
                if(holder!=null) runOnUiThread(()->ensureReplyBubble(holder,direct));
                return direct;
            }
            c.messages.add(new String[]{"user","【工具结果】"+result});
            store.upsertConversation(c);
            runOnUiThread(()->{
                if(cancelled.getAsBoolean()) return;
                setWorkStatus("正在思考");
                if(trackTask) updateTask(epoch,"小白","正在思考");
                if(callActive) setCallState("思考中");
            });
        }
        if(cancelled.getAsBoolean()) throw new Exception("已停止");
        String fallback="工具步骤用完了，这是目前查到的信息，见上方。";
        c.messages.add(new String[]{"assistant",fallback});
        store.upsertConversation(c);
        return fallback;
    }

    // ================= 语音通话悬浮层（叠在聊天上方） =================
    /** 通话状态胶囊只显示四种状态，不显示转写文字；其余信息走 toast。 */
    void setCallState(String st){
        String s;
        if(st==null) s="聆听中";
        else if(st.contains("说话")) s="说话中";
        else if(st.contains("办事") || st.contains("工作")) s="工作中";
        else if(st.contains("思考") || st.contains("连接") || st.contains("整理")) s="工作中";
        else if(st.startsWith("正在")) s="工作中";
        else s="聆听中";
        callStateText=s;
        if(callStatus!=null){ callStatus.setText(s); callStatus.setTextColor(s.contains("批准")?0xFF0A66E8:SUB); }
        if(callActive) setWorkStatus(s);
    }
    void showVoiceCall(){
        if(callActive){
            if(callLayer!=null) callLayer.setVisibility(View.VISIBLE);
            return;
        }
        if(!pageId.equals("chat")) showChat(); // 悬浮层叠在聊天界面上方
        callActive=true; callMuted=false; callExpanded=true;
        ChatClient.voiceFast=true; ChatClient.warmUp(store,true); // v0.7.0 进通话预热聊天+转写连接
        geminiSuspendedByMute=false;
        setCallState("思考中");
        buildCallOverlay();
        callLayer.setVisibility(View.VISIBLE);
        startRealTimeCall();
    }
    /** 顶部居中大圆形小白头像 + 白色名字/状态胶囊 + 右侧竖排白色胶囊按钮。 */
    void buildCallOverlay(){
        if(callLayer==null) return;
        callLayer.removeAllViews();
        // v0.6.2：展开时通话层用不透明背景盖住聊天内容，绝不与空状态/顶栏文字重叠；
        // 收起时透明，只留小头像+胶囊悬浮。展开层吃掉触摸，避免误点背景。
        callLayer.setBackgroundColor(callExpanded?0x1AFFFFFF:0x00000000); // v0.7.1 更透明，背景气泡可见不被盖死
        callLayer.setClickable(true); // v0.7.50 通话层吃触摸防穿透
        // v0.6.2 单头像：通话展开时隐藏顶栏小头像，只剩放大的同一个头像，不重叠
        if(headerMascot!=null) headerMascot.setVisibility(callExpanded?View.INVISIBLE:View.VISIBLE);
        if(headerNamePill!=null && headerNamePill.getParent() instanceof View)
            ((View)headerNamePill.getParent()).setVisibility(callExpanded?View.INVISIBLE:View.VISIBLE);
        // v0.6.3 通话参考图：中间大圆头像（白色圆底毛绒半身），只剩一个不重叠
        int screenDp=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);
        int mascotW=callExpanded?Math.min(184,Math.round(screenDp*0.46f)):72, mascotH=mascotW; // v0.7.1 头像缩小居中（约屏宽46%），不遮挡气泡
        LinearLayout center=new LinearLayout(this); center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        callMascot=makeMascot(mascotW,mascotH,false);
        callMascot.setCircleAvatar(true);
        callMascot.setCircleWhite(true);
        callMascot.setListener(new XiaobaiView.Listener(){
            public void onPoke(String phrase){ interruptCall(); } // 点小白打断
            public void onLongPress(){}
        });
        LinearLayout.LayoutParams cmp=new LinearLayout.LayoutParams(dp(mascotW),dp(mascotH));
        cmp.gravity=Gravity.CENTER_HORIZONTAL;
        center.addView(callMascot,cmp);
        // 单头像放大过渡：从顶栏小头像尺寸放大到大圆头像
        callMascot.setScaleX(callExpanded?0.31f:1f); callMascot.setScaleY(callExpanded?0.31f:1f);
        callMascot.setAlpha(0.6f);
        callMascot.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320).start();
        // 白色胶囊：「小白」+ 状态
        LinearLayout pill=new LinearLayout(this); pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        pill.setBackground(roundStroke(dark?CARD:0xFFFFFFFF,26));
        pill.setElevation(dp(2));
        pill.setPadding(dp(30),dp(9),dp(30),dp(11));
        TextView name=tv("小白",callExpanded?19:16,TEXT,true);
        name.setGravity(Gravity.CENTER);
        pill.addView(name);
        callStatus=tv(callStateText,13,SUB,false);
        callStatus.setGravity(Gravity.CENTER);
        pill.addView(callStatus,lp(-1,-2,2));
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-2,-2);
        pp.gravity=Gravity.CENTER_HORIZONTAL; pp.topMargin=dp(callExpanded?-24:6); // v0.6.4 胶囊与头像底部重叠相连
        pill.setTranslationZ(dp(8));
        center.addView(pill,pp);
        FrameLayout.LayoutParams centerLp=new FrameLayout.LayoutParams(-1,-2);
        centerLp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        centerLp.topMargin=dp(callExpanded?48:14);
        callLayer.addView(center,centerLp);
        // 右侧竖排白色胶囊：红色挂断 / 静音切换 / 展开收起
        LinearLayout side=new LinearLayout(this); side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(Gravity.CENTER_HORIZONTAL);
        side.setBackground(roundStroke(dark?CARD:0xFFFFFFFF,32));
        side.setElevation(dp(2));
        side.setPadding(dp(6),dp(14),dp(6),dp(14));
        side.addView(callSideButton("hangup",0xFFD92D20,true,"挂断",v->endCall()));
        side.addView(callSideButton(callMuted?"micOff":"mic",TEXT,false,
            callMuted?"取消静音":"静音",v->toggleCallMute()));
        side.addView(callSideButton(callExpanded?"collapse":"expand",TEXT,false,
            callExpanded?"收起":"展开",v->{
                callExpanded=!callExpanded;
                buildCallOverlay();
            }));
        FrameLayout.LayoutParams sideLp=new FrameLayout.LayoutParams(-2,-2);
        sideLp.gravity=Gravity.TOP|Gravity.END;
        sideLp.topMargin=dp(callExpanded?48:14); sideLp.rightMargin=dp(10);
        callLayer.addView(side,sideLp);
        setMascotState("说话中".equals(callStateText)?XiaobaiView.State.TALKING
            :("工作中".equals(callStateText))
                ?XiaobaiView.State.THINKING:XiaobaiView.State.LISTENING);
    }
    FrameLayout callSideButton(String iconName,int color,boolean filled,String desc,
                               View.OnClickListener click){
        FrameLayout f=new FrameLayout(this);
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(56),dp(64))); // v0.6.4 竖胶囊间距比例照参考图
        Icons i=icon(iconName,30,color,filled);
        FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(30),dp(30));
        ip.gravity=Gravity.CENTER;
        f.addView(i,ip);
        f.setClickable(true); f.setFocusable(true);
        f.setContentDescription(desc);
        f.setOnClickListener(click);
        return f;
    }
    /** 点小白打断：停朗读、取消当前通话轮次的模型请求，立刻恢复聆听。 */
    void interruptCall(){
        callEpoch++;
        ChatClient.cancelActive();
        synchronized(callThreads){
            for(Thread t:new ArrayList<>(callThreads)) t.interrupt();
        }
        if(speaker!=null) speaker.stop();
        vadBusy=false;
        if(vadListener!=null) vadListener.setPaused(callMuted);
        setMascotState(XiaobaiView.State.IDLE);
        if(geminiLive!=null){
            // Gemini 的播放音频在 LiveVoice 内部、无打断接口：重启会话才能真停声
            geminiLive.stop(); geminiLive=null;
            setCallState("思考中");
            startRealTimeCall();
        } else setCallState("聆听中");
    }
    /**
     * 真实静音切换：VAD 暂停收音；Gemini Live 先试系统麦克风静音，
     * 不可用（无 MODIFY_AUDIO_SETTINGS 权限）则断开实时会话，取消静音时重连。
     */
    void toggleCallMute(){
        callMuted=!callMuted;
        if(callMuted){
            if(vadListener!=null) vadListener.setPaused(true);
            if(recording) stopRecordingQuiet();
            if(geminiLive!=null && !systemMicMute(true)){
                geminiLive.stop(); geminiLive=null;
                geminiSuspendedByMute=true;
            }
            toast("已静音，小白听不到你说话");
        } else {
            systemMicMute(false);
            if(vadListener!=null && !vadBusy) vadListener.setPaused(false);
            if(geminiSuspendedByMute){
                geminiSuspendedByMute=false;
                setCallState("思考中");
                startRealTimeCall();
            }
            toast("已取消静音");
        }
        buildCallOverlay(); // 更新麦克风图标
    }
    boolean systemMicMute(boolean mute){
        try{
            AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
            if(am==null) return false;
            am.setMicrophoneMute(mute);
            return am.isMicrophoneMute()==mute;
        }catch(Exception e){ return false; }
    }
    void restoreMicMute(){
        if(callMuted || geminiSuspendedByMute) systemMicMute(false);
        callMuted=false; geminiSuspendedByMute=false;
    }
    void endCall(){
        callActive=false; callEpoch++; ChatClient.voiceFast=false; earlySpeakSink=null;
        synchronized(callThreads){
            for(Thread t:new ArrayList<>(callThreads)) t.interrupt();
        }
        stopRecordingQuiet(); stopLiveVoice(); restoreMicMute();
        if(speaker!=null) speaker.stop();
        vadBusy=false;
        if(callLayer!=null){ callLayer.setVisibility(View.GONE); callLayer.removeAllViews(); }
        callStatus=null; callMascot=null;
        if(headerMascot!=null) headerMascot.setVisibility(View.VISIBLE);
        if(headerNamePill!=null && headerNamePill.getParent() instanceof View)
            ((View)headerNamePill.getParent()).setVisibility(View.VISIBLE);
        setMascotState(XiaobaiView.State.IDLE);
        if(activeTasks==0) setWorkStatus(null);
        // 回到聊天并刷新通话记录；聊天任务进行中则不重建，避免丢流式气泡
        if(activeTasks==0 && conv!=null && conv.id.equals("main")) showChat();
    }
    void stopLiveVoice(){
        if(geminiLive!=null){ geminiLive.stop(); geminiLive=null; }
        if(vadListener!=null){ vadListener.stop(); vadListener=null; }
        vadBusy=false;
    }
    /** 实时通话：有 Gemini Key 走 Gemini Live 真实时；否则 VAD 连续聆听近实时。 */
    void startRealTimeCall(){
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED){
            pendingVoiceForCall=true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},2);
            toast("请先允许录音权限"); setCallState("聆听中");
            return;
        }
        String geminiKey=store.apiKey("gemini");
        if(!geminiKey.isEmpty()){
            setCallState("思考中");
            liveUserBuf.setLength(0); liveAsstBuf.setLength(0);
            geminiLive=new LiveVoice.GeminiLive(new LiveVoice.Listener(){
                public void onState(String st){ runOnUiThread(()->{
                    if(!callActive) return;
                    if(liveAsstBuf.length()==0) setCallState(st);
                    setMascotState(st.equals("说话中")?XiaobaiView.State.TALKING
                        :st.equals("思考中")?XiaobaiView.State.THINKING:XiaobaiView.State.IDLE);
                });}
                public void onUserText(String text,boolean fin){
                    liveUserBuf.append(text);
                }
                public void onAssistantText(String text,boolean fin){
                    if(!fin) liveAsstBuf.append(text);
                    runOnUiThread(()->{ if(callActive) setCallState("说话中"); });
                    if(fin) saveLiveTurn();
                }
                public void onSegment(byte[] wav){}
                public void onLevel(float lv){}
                public void onError(String msg){ runOnUiThread(()->{
                    if(!callActive) return;
                    // Gemini 连不上（多为国内网络）自动降级 VAD 近实时
                    if(geminiLive!=null){ geminiLive.stop(); geminiLive=null; }
                    if(SttClient.hasUsableKey(store)){
                        toast("实时直连没通，切换近实时模式，直接说话就行");
                        startVadCall();
                    } else { toast(msg); setCallState("聆听中"); }
                });}
            });
            geminiLive.start(geminiKey);
        } else if(SttClient.hasUsableKey(store)){
            startVadCall();
        } else {
            toast("还没填能语音的 Key。填 Gemini Key 可真·实时通话，填硅基流动 Key 可近实时通话（设置 → 模型配置）。");
            setCallState("聆听中");
        }
    }
    void saveLiveTurn(){
        String u=liveUserBuf.toString().trim(), a=liveAsstBuf.toString().trim();
        liveUserBuf.setLength(0); liveAsstBuf.setLength(0);
        if(u.isEmpty() && a.isEmpty()) return;
        Store.Conversation c=store.conversation("main");
        if(!u.isEmpty()) c.messages.add(new String[]{"user",u});
        if(!a.isEmpty()) c.messages.add(new String[]{"assistant",a});
        store.upsertConversation(c);
    }
    /** VAD 近实时：连续聆听自动断句，转写后流式回复逐句朗读，说完自动接着听。 */
    void startVadCall(){
        setCallState("聆听中");
        vadListener=new LiveVoice.VadListener(new LiveVoice.Listener(){
            public void onState(String st){ runOnUiThread(()->{
                if(callActive && !vadBusy) setCallState(st);
            });}
            public void onUserText(String text,boolean fin){}
            public void onAssistantText(String text,boolean fin){}
            public void onSegment(byte[] wav){ vadTurn(wav); }
            public void onLevel(float lv){}
            public void onError(String msg){ runOnUiThread(()->toast(msg)); }
            public void onBargeIn(){ // v0.7.0 打断即停：停朗读+取消模型，收音已自动续上
                callEpoch++; ChatClient.cancelActive(); earlySpeakSink=null;
                if(speaker!=null) speaker.stop();
                vadBusy=false;
                runOnUiThread(()->{ setMascotState(XiaobaiView.State.LISTENING); setCallState("聆听中"); });
            }
        });
        vadListener.setBargeIn(true);
        vadListener.start();
        // 进通话先开口打招呼，让用户确认小白能说话（系统语音优先，云端兜底）
        if(vadListener!=null) vadListener.setPaused(true);
        io.execute(()->{
            if(speaker!=null) speaker.speakBlocking("你好，直接说就行。",callSpeakListener());
            if(callActive && vadListener!=null){
                vadListener.setPaused(callMuted);
                runOnUiThread(()->setCallState("聆听中"));
            }
        });
    }
    VoiceSpeaker.Listener callSpeakListener(){
        return new VoiceSpeaker.Listener(){
            public void onSpeakingStart(){ runOnUiThread(()->{
                setMascotState(XiaobaiView.State.TALKING);
                setCallState("说话中");
            });}
            public void onSpeakingDone(boolean spoke){}
            public void onError(String msg){ runOnUiThread(()->toast("没出声："+msg)); }
        };
    }
    /** v0.6.2 通话逐句早播：流式回复一出完整句就排队朗读，不等全文生成完。 */
    class EarlySpeaker{
        final int epoch; final java.util.concurrent.BlockingQueue<String> q=
            new java.util.concurrent.LinkedBlockingQueue<>();
        final StringBuilder spoken=new StringBuilder(); volatile boolean done=false; Thread th;
        EarlySpeaker(int epoch){ this.epoch=epoch;
            th=new Thread(()->{ try{ while(true){ String s=q.take();
                if(s.isEmpty()) break;
                if(speaker!=null && callActive && epoch==callEpoch)
                    speaker.speakBlocking(s,callSpeakListener());
            } }catch(InterruptedException ignored){} },"xiaobai-early-tts");
            th.setDaemon(true); th.start(); }
        synchronized void accept(String partial){
            if(done) return;
            // v0.7.24 朗读也不念图片语法/长链接
            String d=Markdown.sanitize(Tools.stripProtocol(partial))
                .replace("[图片]","图片").replace("[链接已隐藏]","");
            if(d.length()<=spoken.length() || !d.startsWith(spoken.toString())) return;
            String rest=d.substring(spoken.length());
            int cut=-1;
            for(int i=0;i<rest.length();i++){ char ch=rest.charAt(i);
                if(ch=='。'||ch=='！'||ch=='？'||ch=='\n') cut=i; }
            // v0.7.0 首句优先：还没等到句号，先按逗号分句开口（首分句≥8字），
            // 不等整句生成完；攒够24字无标点也先说，避免长句憋着不出声。
            if(cut<0 && spoken.length()==0 && rest.length()>=12){
                for(int i=8;i<rest.length();i++){ char ch=rest.charAt(i);
                    if(ch=='，'||ch=='、'||ch=='；'||ch=='：') cut=i; }
            }
            if(cut<0 && rest.length()>=28) cut=27;
            if(cut<0) return;
            String sentence=rest.substring(0,cut+1).trim();
            spoken.append(rest.substring(0,cut+1));
            if(!sentence.isEmpty()){
                runOnUiThread(()->{ if(callActive && epoch==callEpoch) setCallState("说话中"); });
                q.offer(sentence);
            }
        }
        /** v0.7.1 本机预置回应语：听完先立即应一句（不走大模型），与工作并行播放，结果随后汇报。 */
        void ack(String s){ if(s!=null && !s.isEmpty()) q.offer(s); }
        void finish(String full0){
            done=true;
            String full=full0==null?null:Markdown.sanitize(full0)
                .replace("[图片]","图片").replace("[链接已隐藏]","");
            String rest=full!=null && full.startsWith(spoken.toString())
                ? full.substring(spoken.length()).trim() : (spoken.length()==0&&full!=null?full.trim():"");
            if(!rest.isEmpty()) q.offer(rest);
            q.offer("");
            try{ th.join(120000); }catch(InterruptedException ignored){}
        }
        void abandon(){ done=true; q.offer(""); }
    }
    /** v0.7.1 通话回应语本机预置分类（纯本地规则，不走大模型）：办事类先应一句；
     *  时间/计算/闲聊等本机秒答或直接回复的不加，避免拖慢。 */
    static String callAckFor(String text){
        if(text==null) return null;
        String s=text.trim();
        if(s.isEmpty()) return null;
        if(s.contains("天气")) return "我看看天气啊。";
        if(s.matches(".*(新闻|搜索|查一下|查查|查一查|搜一下|联网).*")) return "我查一下。";
        if(s.matches(".*(提醒|闹钟|记一下|记笔记|记住|目标|生日).*")) return "行，我记下了。";
        if(s.matches(".*(打开|淘宝|京东|微信|美团|支付宝|抖音|快手|小红书|微博).*")) return "我打开看看。";
        if(s.matches(".*(几点|时间|几号|星期|日期).*")) return null; // 本机秒答
        if(s.matches("[0-9+\\-*/().×÷= ]+") || s.matches(".*(算一下|计算|等于多少).*")) return null;
        if(s.length()<=8 && s.matches(".*(你好|谢谢|再见|拜拜|笑话|你是谁|在吗).*")) return null;
        if(s.length()>=10 || s.matches(".*(为什么|怎么|如何|帮我|写|做|分析|推荐|介绍).*"))
            return null; // 普通问答直接回答，不先应承、不说好嘞
        return null;
    }
    void vadTurn(byte[] wav){
        if(vadBusy || !callActive || callMuted) return;
        vadBusy=true;
        if(vadListener!=null) vadListener.setPaused(true);
        final int epoch=callEpoch;
        Thread worker=new Thread(()->{
            try{
                String heard=SttClient.transcribeBytes(store,wav,"voice.wav","audio/wav");
                final String text=heard;
                if(epoch!=callEpoch || !callActive) return;
                runOnUiThread(()->setCallState("思考中"));
                Store.Conversation c=store.conversation("main");
                c.messages.add(new String[]{"user",text});
                store.upsertConversation(c);
                runOnUiThread(()->setMascotState(XiaobaiView.State.THINKING));
                String display="";
                EarlySpeaker early=new EarlySpeaker(epoch);
                early.ack(callAckFor(text)); // 先应一句，再工作（并行播放不阻塞）
                try{
                    earlySpeakSink=early::accept;
                    String out=agentLoop(c,null,null,()->epoch!=callEpoch || !callActive,false,epoch);
                    display=Tools.stripProtocol(out);
                }catch(Exception e){
                    if(epoch!=callEpoch || !callActive) return; // 被点小白打断/挂断
                    display="我听到了，你说的是："+text+"。不过我这边刚才没连上模型，你再说一次试试。";
                }
                if(display==null || display.trim().isEmpty())
                    display="我听到了，你说的是："+text+"。";
                final String say=display;
                runOnUiThread(()->{ if(callActive && epoch==callEpoch) setCallState("说话中"); });
                // v0.6.2 逐句早播：流式中完整句子已先开口，这里只补说剩余部分并等队列说完
                earlySpeakSink=null;
                if(callActive && epoch==callEpoch) early.finish(say);
                else early.abandon();
            }catch(Exception e){
                if(epoch!=callEpoch || !callActive) return;
                final String msg=e.getMessage()==null?"没听清，再说一次。":e.getMessage();
                if(speaker!=null && callActive) speaker.speakBlocking(msg,callSpeakListener());
            }finally{
                callThreads.remove(Thread.currentThread());
                if(epoch==callEpoch){
                    vadBusy=false;
                    if(callActive && vadListener!=null){
                        vadListener.setPaused(callMuted);
                        runOnUiThread(()->{
                            setMascotState(XiaobaiView.State.IDLE);
                            setCallState("聆听中");
                        });
                    }
                }
            }
        },"xiaobai-vad-turn");
        worker.setDaemon(true);
        callThreads.add(worker);
        worker.start();
    }

    void callTurn(String text){
        setCallState("思考中");
        Store.Conversation c=store.conversation("main");
        c.messages.add(new String[]{"user",text});
        store.upsertConversation(c);
        setMascotState(XiaobaiView.State.THINKING);
        final int epoch=callEpoch;
        Thread worker=new Thread(()->{
            try{
                String display;
                EarlySpeaker early=new EarlySpeaker(epoch); // v0.7.0 系统识别通话也逐句早播
                early.ack(callAckFor(text)); // v0.7.1 先应一句再工作
                try{
                    earlySpeakSink=early::accept;
                    String out=agentLoop(c,null,null,()->epoch!=callEpoch || !callActive,false,epoch);
                    display=Tools.stripProtocol(out);
                }catch(Exception e){
                    if(epoch!=callEpoch || !callActive){ early.abandon(); return; }
                    display="我听到了，你说的是："+text+"。不过我这边刚才没连上模型，你再说一次试试。";
                }
                if(display==null || display.trim().isEmpty()) display="我听到了，你说的是："+text+"。";
                final String say=display;
                runOnUiThread(()->{ if(callActive && epoch==callEpoch) setCallState("说话中"); });
                earlySpeakSink=null;
                if(callActive && epoch==callEpoch) early.finish(say); else early.abandon();
                runOnUiThread(()->{
                    setMascotState(XiaobaiView.State.IDLE);
                    if(callActive && epoch==callEpoch) setCallState("聆听中");
                });
            }finally{
                callThreads.remove(Thread.currentThread());
            }
        },"xiaobai-call-turn");
        worker.setDaemon(true);
        callThreads.add(worker);
        worker.start();
    }

    // ================= 今日惊喜（顶栏礼物） =================
    void showGift(){
        LinearLayout col=new LinearLayout(this);
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER);
        head.addView(makeMascot(104,127,false));
        col.addView(head);
        col.addView(tv("今日惊喜",25,TEXT,true),lp(-1,-2,10));
        col.addView(tv("小白每天为你准备一个小点子。",14,SUB,false),lp(-1,-2,6));
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD,20)); card.setPadding(dp(18),dp(16),dp(18),dp(16));
        TextView body=tv("点下面的按钮拆开看看…",16,TEXT,false);
        body.setTextIsSelectable(true);
        card.addView(body);
        col.addView(card,lp(-1,-2,18));
        Button open=btn("拆开惊喜",PRIMARY,ON_PRIMARY);
        col.addView(open,lp(-1,-2,16));
        Button ideas=btn("去点子页看看更多",CARD,TEXT);
        ideas.setOnClickListener(v->navigate("ideas"));
        col.addView(ideas,lp(-1,-2,10));
        open.setOnClickListener(v->{
            open.setEnabled(false); open.setText("小白准备中…");
            setMascotState(XiaobaiView.State.THINKING);
            io.execute(()->{
                try{
                    String out=ChatClient.chatCustom(store,
                        "你是小白，温暖聪明的个人助手。给用户一个今日小惊喜：一个具体、温暖、能立刻做的小点子或小挑战，100字内，结合你记住的用户信息和目标。不要编造新闻。"+store.memoryBlock(),
                        Collections.singletonList(new String[]{"user","给我今天的惊喜。"}),null,null);
                    String text=Tools.stripProtocol(out);
                    store.addFeed("","今日惊喜",text);
                    runOnUiThread(()->{ body.setText(Markdown.render(text));
                        open.setEnabled(true); open.setText("再拆一个");
                        setMascotState(XiaobaiView.State.HAPPY); });
                }catch(Exception e){
                    runOnUiThread(()->{ body.setText("出错了："+e.getMessage());
                        open.setEnabled(true); open.setText("拆开惊喜"); });
                }
            });
        });
        setPage("gift",shell("今日惊喜",page(col),"chat"));
    }

    // ================= 动态（Feed） =================
    void showFeed(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("动态",25,TEXT,true));
        col.addView(tv("晨间简报、小白的留言、点子进展，都汇集在这里。",14,SUB,false),lp(-1,-2,6));
        LinearLayout row=new LinearLayout(this);
        Button gen=btn("生成晨间简报",PRIMARY,ON_PRIMARY); gen.setTextSize(14);
        Button note=btn("让小白写条动态",CARD,TEXT); note.setTextSize(14);
        row.addView(gen,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,-2,1); np.leftMargin=dp(8);
        row.addView(note,np);
        col.addView(row,lp(-1,-2,14));
        gen.setOnClickListener(v->{
            gen.setEnabled(false); gen.setText("生成中…");
            io.execute(()->{
                try{
                    String text=BriefingReceiver.generate(this);
                    store.prefs.edit().putString("last_briefing",text)
                        .putLong("last_briefing_ts",System.currentTimeMillis()).apply();
                    store.addFeed("","晨间简报",text);
                    runOnUiThread(()->{ toast("简报已生成"); showFeed(); });
                }catch(Exception e){
                    runOnUiThread(()->{ toast("出错了："+e.getMessage());
                        gen.setEnabled(true); gen.setText("生成晨间简报"); });
                }
            });
        });
        note.setOnClickListener(v->{
            note.setEnabled(false); note.setText("小白写作中…");
            io.execute(()->{
                try{
                    String out=ChatClient.chatCustom(store,
                        "你是小白，温暖聪明的个人助手。给用户写一条简短温暖的动态（100字内），结合你记住的用户信息和目标，给一点鼓励或小建议。不要编造新闻。"+store.memoryBlock(),
                        Collections.singletonList(new String[]{"user","写一条今天的动态。"}),null,null);
                    store.addFeed("","小白的动态",Tools.stripProtocol(out));
                    runOnUiThread(()->showFeed());
                }catch(Exception e){
                    runOnUiThread(()->{ toast("出错了："+e.getMessage());
                        note.setEnabled(true); note.setText("让小白写条动态"); });
                }
            });
        });
        for(Store.FeedItem f:store.feed()){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(f.title,17,TEXT,true));
            card.addView(tv(fmtTime(f.ts),12,SUB,false),lp(-1,-2,3));
            TextView body=tv("",15,TEXT,false);
            body.setText(Markdown.render(f.body)); body.setTextIsSelectable(true);
            card.addView(body,lp(-1,-2,8));
            col.addView(card,lp(-1,-2,14));
        }
        setPage("feed",shell("动态",page(col),"feed"));
    }

    // ================= 点子（Ideas） =================
    void showIdeas(){
        LinearLayout col=new LinearLayout(this);
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(makeMascot(52,64,false));
        TextView ht=tv("点子",25,TEXT,true);
        LinearLayout.LayoutParams htp=new LinearLayout.LayoutParams(-2,-2); htp.leftMargin=dp(8);
        head.addView(ht,htp);
        col.addView(head);
        col.addView(tv("小白结合你的目标和记忆想出的点子。点「运行」，小白就在主聊天里动手做。",14,SUB,false),lp(-1,-2,6));
        Button gen=btn("让小白想几个点子",PRIMARY,ON_PRIMARY);
        col.addView(gen,lp(-1,-2,14));
        gen.setOnClickListener(v->{
            gen.setEnabled(false); gen.setText("小白思考中…");
            io.execute(()->{
                try{
                    StringBuilder ctx=new StringBuilder();
                    ctx.append(store.memoryBlock());
                    List<Store.Goal> goals=store.goals();
                    if(!goals.isEmpty()){
                        ctx.append("\n用户目标：");
                        for(Store.Goal g:goals) if(!g.done) ctx.append(g.title).append("；");
                    }
                    String out=ChatClient.chatCustom(store,
                        "你是小白，温暖聪明的个人助手。你负责给用户出点子：具体、能落地、和用户目标相关。",
                        Collections.singletonList(new String[]{"user",
                            "结合我的情况，给我 4 个点子。每行一个，格式严格为：标题|一句话描述。不要编号，不要多余文字。"+ctx}),
                        null,null);
                    int added=0;
                    for(String line:Tools.stripProtocol(out).split("\n")){
                        String[] parts=line.split("\\|",2);
                        if(parts.length==2 && !parts[0].trim().isEmpty()){
                            store.addIdea(parts[0].trim(),parts[1].trim()); added++;
                        }
                    }
                    if(added==0) throw new Exception("点子格式没解析出来，再试一次");
                    runOnUiThread(()->{ toast("新点子来了"); showIdeas(); });
                }catch(Exception e){
                    runOnUiThread(()->{ toast("出错了："+e.getMessage());
                        gen.setEnabled(true); gen.setText("让小白想几个点子"); });
                }
            });
        });
        List<Store.Idea> ideas=store.ideas();
        boolean any=false;
        for(Store.Idea idea:ideas){
            if(idea.status.equals("dismissed")) continue;
            any=true;
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv((idea.status.equals("fav")?"已收藏 · ":"")+idea.title,17,TEXT,true));
            card.addView(tv(idea.desc,14,SUB,false),lp(-1,-2,5));
            LinearLayout row=new LinearLayout(this);
            Button run=btn("运行",PRIMARY,ON_PRIMARY); run.setTextSize(13);
            run.setOnClickListener(v->{
                store.addFeed("","点子运行中："+idea.title,idea.desc);
                conv=store.conversation("main"); showChat();
                sendMessage("帮我把这个点子做出来：「"+idea.title+"」"+idea.desc
                    +"。请直接动手，给出可直接使用的成果，必要时用工具查证。");
            });
            Button fav=btn(idea.status.equals("fav")?"取消收藏":"收藏",CARD2,TEXT); fav.setTextSize(13);
            fav.setOnClickListener(v->{
                List<Store.Idea> all=store.ideas();
                for(Store.Idea x:all) if(x.id.equals(idea.id))
                    x.status=x.status.equals("fav")?"new":"fav";
                store.saveIdeas(all); showIdeas();
            });
            Button dismiss=btn("忽略",CARD2,SUB); dismiss.setTextSize(13);
            dismiss.setOnClickListener(v->{
                List<Store.Idea> all=store.ideas();
                for(Store.Idea x:all) if(x.id.equals(idea.id)) x.status="dismissed";
                store.saveIdeas(all); showIdeas();
            });
            row.addView(run,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams f2=new LinearLayout.LayoutParams(0,-2,1); f2.leftMargin=dp(8);
            row.addView(fav,f2);
            LinearLayout.LayoutParams d2=new LinearLayout.LayoutParams(0,-2,1); d2.leftMargin=dp(8);
            row.addView(dismiss,d2);
            card.addView(row,lp(-1,-2,12));
            col.addView(card,lp(-1,-2,14));
        }
        if(!any) col.addView(tv("（还没有点子，点上面的按钮让小白想几个）",14,SUB,false),lp(-1,-2,16));
        setPage("ideas",shell("点子",page(col),"ideas"));
    }

    // ================= 目标（含记忆与简报设置） =================
    void showGoals(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("目标",25,TEXT,true));
        col.addView(tv("你定下的目标，小白会陪你推进。",14,SUB,false),lp(-1,-2,6));
        List<Store.Goal> goals=store.goals();
        if(goals.isEmpty()) col.addView(tv("还没有目标。定一个吧，小白会记住并帮你推进。",14,SUB,false),lp(-1,-2,16));
        for(Store.Goal g:goals){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv((g.done?"已完成 · ":"")+g.title,17,g.done?SUB:TEXT,true));
            if(g.notes!=null && !g.notes.isEmpty())
                card.addView(tv(g.notes,14,SUB,false),lp(-1,-2,5));
            LinearLayout row=new LinearLayout(this);
            Button noteB=btn("记进展",CARD2,TEXT); noteB.setTextSize(13);
            noteB.setOnClickListener(v->{
                EditText e=input("今天的进展…",true);
                new AlertDialog.Builder(this).setTitle("记录进展").setView(e)
                    .setPositiveButton("保存",(d,w)->{
                        String t=e.getText().toString().trim();
                        if(!t.isEmpty()){
                            List<Store.Goal> all=store.goals();
                            for(Store.Goal x:all) if(x.id.equals(g.id))
                                x.notes=(x.notes==null||x.notes.isEmpty()?"":x.notes+"\n")+"· "+t;
                            store.saveGoals(all); showGoals();
                        }
                    }).setNegativeButton("取消",null).show();
            });
            Button doneB=btn(g.done?"恢复":"完成",CARD2,ACCENT); doneB.setTextSize(13);
            doneB.setOnClickListener(v->{
                List<Store.Goal> all=store.goals();
                for(Store.Goal x:all) if(x.id.equals(g.id)) x.done=!x.done;
                store.saveGoals(all); showGoals();
            });
            Button delB=btn("删除",CARD2,SUB); delB.setTextSize(13);
            delB.setOnClickListener(v->{
                List<Store.Goal> all=store.goals();
                for(int i=all.size()-1;i>=0;i--) if(all.get(i).id.equals(g.id)) all.remove(i);
                store.saveGoals(all); showGoals();
            });
            row.addView(noteB,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams d2=new LinearLayout.LayoutParams(0,-2,1); d2.leftMargin=dp(8);
            row.addView(doneB,d2);
            LinearLayout.LayoutParams d3=new LinearLayout.LayoutParams(0,-2,1); d3.leftMargin=dp(8);
            row.addView(delB,d3);
            card.addView(row,lp(-1,-2,12));
            col.addView(card,lp(-1,-2,14));
        }
        LinearLayout goalRow=new LinearLayout(this);
        EditText goalInput=input("新目标，如：用手机拍好风景和城市",false);
        Button goalAdd=btn("添加目标",PRIMARY,ON_PRIMARY);
        goalAdd.setOnClickListener(v->{
            String t=goalInput.getText().toString().trim();
            if(!t.isEmpty()){ store.addGoal(t); showGoals(); }
        });
        goalRow.addView(goalInput,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-2,-2); gp.leftMargin=dp(8);
        goalRow.addView(goalAdd,gp);
        col.addView(goalRow,lp(-1,-2,14));

        col.addView(tv("长期记忆",21,TEXT,true),lp(-1,-2,30));
        col.addView(tv("小白记住的关于你的事，聊天时自然用上。说「记住…」也能添加。",14,SUB,false),lp(-1,-2,6));
        List<Store.MemoryItem> mems=store.memories();
        if(mems.isEmpty()) col.addView(tv("（还没有记忆）",14,SUB,false),lp(-1,-2,10));
        for(Store.MemoryItem m:mems){
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(round(CARD,14)); row.setPadding(dp(14),dp(10),dp(10),dp(10));
            row.addView(tv("• "+m.text,15,TEXT,false),new LinearLayout.LayoutParams(0,-2,1));
            Button edit=btn("编辑",CARD2,ACCENT); edit.setTextSize(12);
            edit.setOnClickListener(v->{
                EditText e=input("修改这条记忆",true); e.setText(m.text);
                new AlertDialog.Builder(this).setTitle("编辑记忆").setView(e)
                    .setPositiveButton("保存",(d,w)->{ store.updateMemory(m.id,e.getText().toString()); showGoals(); })
                    .setNegativeButton("取消",null).show();
            });
            row.addView(edit);
            Button del=btn("删除",CARD2,SUB); del.setTextSize(12);
            del.setOnClickListener(v->{ store.deleteMemory(m.id); showGoals(); });
            row.addView(del);
            col.addView(row,lp(-1,-2,8));
        }
        LinearLayout addRow=new LinearLayout(this);
        EditText memInput=input("添加一条记忆，如：我住在章丘",false);
        Button memAdd=btn("记住",PRIMARY,ON_PRIMARY);
        memAdd.setOnClickListener(v->{
            String t=memInput.getText().toString().trim();
            if(!t.isEmpty()){ store.addMemory(t); showGoals(); }
        });
        addRow.addView(memInput,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-2,-2); ap.leftMargin=dp(8);
        addRow.addView(memAdd,ap);
        col.addView(addRow,lp(-1,-2,12));

        col.addView(tv("晨间简报",21,TEXT,true),lp(-1,-2,30));
        col.addView(tv("每天定时由小白生成简报，推送到「动态」并通知你。",14,SUB,false),lp(-1,-2,6));
        CheckBox enable=new CheckBox(this);
        enable.setText("开启每日晨间简报"); enable.setTextColor(TEXT); enable.setTextSize(15);
        enable.setChecked(store.prefs.getBoolean("briefing_enabled",false));
        col.addView(enable,lp(-1,-2,10));
        LinearLayout timeRow=new LinearLayout(this); timeRow.setGravity(Gravity.CENTER_VERTICAL);
        timeRow.addView(tv("时间（时:分）",14,SUB,true));
        EditText hour=input("8",false); hour.setInputType(InputType.TYPE_CLASS_NUMBER);
        hour.setText(String.valueOf(store.prefs.getInt("briefing_hour",8)));
        EditText minute=input("0",false); minute.setInputType(InputType.TYPE_CLASS_NUMBER);
        minute.setText(String.valueOf(store.prefs.getInt("briefing_minute",0)));
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(70),-2); hp.leftMargin=dp(10);
        timeRow.addView(hour,hp); timeRow.addView(tv(" : ",16,TEXT,true));
        timeRow.addView(minute,new LinearLayout.LayoutParams(dp(70),-2));
        col.addView(timeRow,lp(-1,-2,10));
        EditText topics=input("关注领域",false);
        topics.setText(store.prefs.getString("briefing_topics","AI、世界政治、军事、经济、教育"));
        col.addView(tv("关注领域",14,SUB,true),lp(-1,-2,12)); col.addView(topics,lp(-1,-2,6));
        EditText city=input("城市（天气）",false);
        city.setText(store.prefs.getString("briefing_city","章丘"));
        col.addView(tv("城市",14,SUB,true),lp(-1,-2,12)); col.addView(city,lp(-1,-2,6));
        Button saveBrief=btn("保存简报设置",PRIMARY,ON_PRIMARY);
        saveBrief.setOnClickListener(v->{
            int h=8,m=0;
            try{ h=Integer.parseInt(hour.getText().toString().trim()); }catch(Exception ignored){}
            try{ m=Integer.parseInt(minute.getText().toString().trim()); }catch(Exception ignored){}
            h=Math.max(0,Math.min(23,h)); m=Math.max(0,Math.min(59,m));
            store.prefs.edit().putBoolean("briefing_enabled",enable.isChecked())
                .putInt("briefing_hour",h).putInt("briefing_minute",m)
                .putString("briefing_topics",topics.getText().toString().trim())
                .putString("briefing_city",city.getText().toString().trim()).apply();
            if(enable.isChecked()){ BriefingReceiver.scheduleNext(this); toast("简报已开启，每天 "+h+":"+String.format("%02d",m)); }
            else { BriefingReceiver.cancel(this); toast("简报已关闭"); }
        });
        col.addView(saveBrief,lp(-1,-2,16));
        setPage("goals",shell("目标",page(col),"goals"));
    }

    // ================= v0.7.18 小白管家（全本机：任务/例行/记忆/审批/审计/读屏/工作区） =================
    LinearLayout agentCard(LinearLayout col,String title,String desc){
        return agentCard(col,title,desc,false);
    }
    /** v0.7.38 管家卡片下拉折叠：只留标题，点开才展开说明和按钮组。 */
    LinearLayout agentCard(LinearLayout col,String title,String desc,boolean open){
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(10),dp(16),dp(10));
        Button head=btn((open?"▾ ":"▸ ")+title,CARD,TEXT);
        head.setGravity(Gravity.START|Gravity.CENTER_VERTICAL); head.setTextSize(17);
        card.addView(head);
        LinearLayout body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(open?View.VISIBLE:View.GONE);
        if(desc!=null && !desc.isEmpty()) body.addView(tv(desc,13,SUB,false),lp(-1,-2,5));
        head.setOnClickListener(v->{
            boolean show=body.getVisibility()!=View.VISIBLE;
            body.setVisibility(show?View.VISIBLE:View.GONE);
            head.setText((show?"▾ ":"▸ ")+title);
        });
        card.addView(body);
        col.addView(card,lp(-1,-2,10));
        return body;
    }
    void showAgentHub(){
        LinearLayout col=new LinearLayout(this);
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(makeMascot(64,78,false));
        LinearLayout ht=new LinearLayout(this); ht.setOrientation(LinearLayout.VERTICAL);
        ht.addView(tv("小白管家",25,TEXT,true));
        ht.addView(tv("手机独立运行，配好模型 Key 就能用；不依赖电脑/服务器，云端只走模型 API 和免费接口。",13,SUB,false),lp(-1,-2,4));
        LinearLayout.LayoutParams htp=new LinearLayout.LayoutParams(0,-2,1); htp.leftMargin=dp(10);
        head.addView(ht,htp);
        col.addView(head);

        // ---- 任务清单 / 持续任务卡 ----
        LinearLayout taskCard=agentCard(col,"任务清单","持续任务卡：待办/进行中/完成都在这台手机上，例行任务可每天提醒你看。聊天里说「记个任务：…」也能加。",true);
        List<Store.TaskItem> tasks=store.tasks();
        if(tasks.isEmpty()) taskCard.addView(tv("还没有任务。",14,SUB,false),lp(-1,-2,10));
        for(Store.TaskItem t:tasks){
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            String mark="done".equals(t.status)?"✅ ":"doing".equals(t.status)?"🔄 ":"⬜ ";
            row.addView(tv(mark+t.title,15,"done".equals(t.status)?SUB:TEXT,false),
                new LinearLayout.LayoutParams(0,-2,1));
            Button next=btn("done".equals(t.status)?"恢复":"doing".equals(t.status)?"完成":"开始",CARD2,ACCENT);
            next.setTextSize(12);
            next.setOnClickListener(v->{
                store.setTaskStatus(t.id,"done".equals(t.status)?"todo":"doing".equals(t.status)?"done":"doing");
                showAgentHub();
            });
            row.addView(next);
            Button del=btn("删除",CARD2,SUB); del.setTextSize(12);
            del.setOnClickListener(v->{ store.deleteTask(t.id); showAgentHub(); });
            LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-2,-2); dlp.leftMargin=dp(6);
            row.addView(del,dlp);
            taskCard.addView(row,lp(-1,-2,8));
        }
        LinearLayout addTaskRow=new LinearLayout(this);
        EditText taskInput=input("新任务，如：整理章丘照片",false);
        Button taskAdd=btn("添加",PRIMARY,ON_PRIMARY);
        taskAdd.setOnClickListener(v->{
            String t=taskInput.getText().toString().trim();
            if(!t.isEmpty()){ store.addTask(t,""); showAgentHub(); }
        });
        addTaskRow.addView(taskInput,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams tap=new LinearLayout.LayoutParams(-2,-2); tap.leftMargin=dp(8);
        addTaskRow.addView(taskAdd,tap);
        taskCard.addView(addTaskRow,lp(-1,-2,12));

        // ---- 例行任务 / 定时例行 ----
        LinearLayout routineCard=agentCard(col,"例行任务","每天定时在本机触发（AlarmManager，重启自动恢复）：发通知+写进动态。后台持续工作不靠服务器。");
        List<Store.Routine> routines=store.routines();
        if(routines.isEmpty()) routineCard.addView(tv("还没有例行。加一个吧，比如每天 8:00 简报、21:00 看任务清单。",14,SUB,false),lp(-1,-2,10));
        for(Store.Routine r:routines){
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(tv("每天 "+r.timeText()+" · "+r.title+"（"+r.actionLabel()+(r.enabled?"":"，已暂停")+"）",
                15,r.enabled?TEXT:SUB,false),new LinearLayout.LayoutParams(0,-2,1));
            Button toggle=btn(r.enabled?"暂停":"开启",CARD2,ACCENT); toggle.setTextSize(12);
            toggle.setOnClickListener(v->{
                List<Store.Routine> all=store.routines();
                for(Store.Routine x:all) if(x.id.equals(r.id)){
                    x.enabled=!x.enabled;
                    if(x.enabled) RoutineReceiver.schedule(this,x); else RoutineReceiver.cancel(this,x);
                }
                store.saveRoutines(all); showAgentHub();
            });
            row.addView(toggle);
            Button del=btn("删除",CARD2,SUB); del.setTextSize(12);
            del.setOnClickListener(v->{
                RoutineReceiver.cancel(this,r); store.deleteRoutine(r.id); showAgentHub();
            });
            LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-2,-2); dlp.leftMargin=dp(6);
            row.addView(del,dlp);
            routineCard.addView(row,lp(-1,-2,8));
        }
        Button addRoutine=btn("添加例行任务",PRIMARY,ON_PRIMARY);
        addRoutine.setOnClickListener(v->{
            LinearLayout form=new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
            form.setPadding(dp(20),dp(10),dp(20),dp(4));
            EditText title=input("例行名字，如：晨间简报",false); form.addView(title);
            LinearLayout timeRow=new LinearLayout(this); timeRow.setGravity(Gravity.CENTER_VERTICAL);
            EditText hour=input("8",false); hour.setInputType(InputType.TYPE_CLASS_NUMBER); hour.setText("8");
            EditText minute=input("0",false); minute.setInputType(InputType.TYPE_CLASS_NUMBER); minute.setText("0");
            timeRow.addView(tv("每天 ",14,TEXT,false));
            timeRow.addView(hour,new LinearLayout.LayoutParams(dp(64),-2));
            timeRow.addView(tv(" : ",14,TEXT,false));
            timeRow.addView(minute,new LinearLayout.LayoutParams(dp(64),-2));
            form.addView(timeRow,lp(-1,-2,10));
            final String[] actions={"remind","briefing","checklist"};
            final String[] labels={"提醒我","生成简报","看任务清单"};
            final int[] picked={0};
            android.widget.RadioGroup rg=new android.widget.RadioGroup(this);
            for(int i=0;i<labels.length;i++){
                android.widget.RadioButton rb=new android.widget.RadioButton(this);
                rb.setText(labels[i]); rb.setTextColor(TEXT); rb.setChecked(i==0);
                final int idx=i;
                rb.setOnCheckedChangeListener((b,checked)->{ if(checked) picked[0]=idx; });
                rg.addView(rb);
            }
            form.addView(rg,lp(-1,-2,8));
            new AlertDialog.Builder(this).setTitle("添加例行任务").setView(form)
                .setPositiveButton("保存",(d,w)->{
                    int h=8,m=0;
                    try{ h=Integer.parseInt(hour.getText().toString().trim()); }catch(Exception ignored){}
                    try{ m=Integer.parseInt(minute.getText().toString().trim()); }catch(Exception ignored){}
                    Store.Routine r=store.addRoutine(title.getText().toString(),actions[picked[0]],h,m);
                    RoutineReceiver.schedule(this,r);
                    toast("例行已开启：每天 "+r.timeText()+" "+r.title);
                    showAgentHub();
                }).setNegativeButton("取消",null).show();
        });
        routineCard.addView(addRoutine,lp(-1,-2,12));

        // ---- 长期记忆（可查看/编辑/删除） ----
        LinearLayout memCard=agentCard(col,"长期记忆","小白记住的关于你的事，只存在这台手机上；聊天时按相关性召回，不逐条复述。");
        List<Store.MemoryItem> mems=store.memories();
        if(mems.isEmpty()) memCard.addView(tv("还没有记忆。聊天里说「记住…」就能添加。",14,SUB,false),lp(-1,-2,10));
        for(Store.MemoryItem m:mems){
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(tv("• "+m.text,15,TEXT,false),new LinearLayout.LayoutParams(0,-2,1));
            Button edit=btn("编辑",CARD2,ACCENT); edit.setTextSize(12);
            edit.setOnClickListener(v->{
                EditText e=input("修改这条记忆",true); e.setText(m.text);
                new AlertDialog.Builder(this).setTitle("编辑记忆").setView(e)
                    .setPositiveButton("保存",(d,w)->{ store.updateMemory(m.id,e.getText().toString()); showAgentHub(); })
                    .setNegativeButton("取消",null).show();
            });
            row.addView(edit);
            Button del=btn("删除",CARD2,SUB); del.setTextSize(12);
            del.setOnClickListener(v->{ store.deleteMemory(m.id); showAgentHub(); });
            LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-2,-2); dlp.leftMargin=dp(6);
            row.addView(del,dlp);
            memCard.addView(row,lp(-1,-2,8));
        }
        LinearLayout addMemRow=new LinearLayout(this);
        EditText memInput=input("添加一条记忆，如：我住在章丘",false);
        Button memAdd=btn("记住",PRIMARY,ON_PRIMARY);
        memAdd.setOnClickListener(v->{
            String t=memInput.getText().toString().trim();
            if(!t.isEmpty()){ store.addMemory(t); showAgentHub(); }
        });
        addMemRow.addView(memInput,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams map=new LinearLayout.LayoutParams(-2,-2); map.leftMargin=dp(8);
        addMemRow.addView(memAdd,map);
        memCard.addView(addMemRow,lp(-1,-2,12));

        // ---- 审批与安全 ----
        String mode=store.approvalMode();
        LinearLayout guardCard=agentCard(col,"审批与安全",
            "当前模式："+AgentGuard.modeLabel(mode)+"。铁律任何模式都不破：付款/支付/转账/下单/充值、代登录/输密码/验证码，小白永远不代办。");
        String[][] modes={{"ask","问我","需谨慎和危险动作先弹窗问你"},
            {"auto_safe","自动安全","安全+需谨慎直接做，危险才问"},
            {"never_danger","禁止危险","危险动作一律不做"}};
        for(String[] md:modes){
            Button b=btn((mode.equals(md[0])?"● ":"○ ")+md[1]+"："+md[2],
                mode.equals(md[0])?PRIMARY:CARD2,mode.equals(md[0])?ON_PRIMARY:TEXT);
            b.setTextSize(14); b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            b.setOnClickListener(v->{ store.setApprovalMode(md[0]); showAgentHub(); });
            guardCard.addView(b,lp(-1,-2,8));
        }
        guardCard.addView(tv("黑名单（逗号分隔的词/App 名，命中的动手动作直接拦下）",14,TEXT,true),lp(-1,-2,14));
        EditText blacklist=input("如：淘宝, 某游戏",false);
        blacklist.setText(store.blacklistText());
        guardCard.addView(blacklist,lp(-1,-2,8));
        LinearLayout capRow=new LinearLayout(this); capRow.setGravity(Gravity.CENTER_VERTICAL);
        capRow.addView(tv("花费上限（元，默认 0）",14,TEXT,true));
        EditText cap=input("0",false); cap.setInputType(InputType.TYPE_CLASS_NUMBER);
        cap.setText(String.valueOf(store.spendCapYuan()));
        LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(dp(90),-2); clp.leftMargin=dp(10);
        capRow.addView(cap,clp);
        guardCard.addView(capRow,lp(-1,-2,12));
        Button saveGuard=btn("保存黑名单与花费上限",PRIMARY,ON_PRIMARY);
        saveGuard.setOnClickListener(v->{
            store.setBlacklistText(blacklist.getText().toString());
            int c=0; try{ c=Integer.parseInt(cap.getText().toString().trim()); }catch(Exception ignored){}
            store.setSpendCapYuan(c);
            toast("已保存。花费上限 "+store.spendCapYuan()+" 元");
            showAgentHub();
        });
        guardCard.addView(saveGuard,lp(-1,-2,12));
        if(!sessionGrants.isEmpty()){
            Button clearGrants=btn("撤销「本次聊天都允许」（"+sessionGrants.size()+" 项）",CARD2,0xFFE5484D);
            clearGrants.setOnClickListener(v->{ sessionGrants.clear(); toast("已撤销，之后会重新问你"); showAgentHub(); });
            guardCard.addView(clearGrants,lp(-1,-2,10));
        }

        // ---- 读屏与操作（无障碍 + 通知监听，均需主人手动授权） ----
        boolean accOn=XiaobaiAccessibilityService.isEnabled(this);
        boolean notifOn=XiaobaiNotificationListener.isEnabled(this);
        LinearLayout screenCard=agentCard(col,"读屏与操作",
            "无障碍服务："+(accOn?"已开启":"未开启")+"。开启后小白能读屏幕文字、打开 App、返回/主页/滑动、点普通按钮；"
            +"付款/登录/发送类文字永远不点。必须你亲自在系统设置里开启，小白不能自己开。"
            +XiaobaiAccessibilityService.environmentNote());
        Button accBtn=btn(accOn?"去系统设置管理无障碍":"去开启无障碍（手动授权）",PRIMARY,ON_PRIMARY);
        accBtn.setOnClickListener(v->{
            XiaobaiAccessibilityService.openSettings(this);
            toast("在系统设置里找到「小白」并开启，回来就能读屏了");
        });
        screenCard.addView(accBtn,lp(-1,-2,12));
        if(accOn){
            LinearLayout actRow=new LinearLayout(this);
            String[][] acts={{"读一下屏","read"},{"返回","back"},{"回主页","home"},{"下滑","scroll"}};
            for(String[] a:acts){
                Button b=btn(a[0],CARD2,TEXT); b.setTextSize(13);
                b.setOnClickListener(v->{
                    XiaobaiAccessibilityService svc=XiaobaiAccessibilityService.get();
                    if(svc==null){ toast("服务还没连上，稍等一下再试"); return; }
                    String r="read".equals(a[1])?svc.readScreenText()
                        :"scroll".equals(a[1])?svc.scroll(true):svc.globalAction(a[1]);
                    new AlertDialog.Builder(this).setTitle(a[0]).setMessage(r)
                        .setPositiveButton("知道了",null).show();
                });
                LinearLayout.LayoutParams alp=new LinearLayout.LayoutParams(0,-2,1); alp.leftMargin=dp(6);
                actRow.addView(b,alp);
            }
            screenCard.addView(actRow,lp(-1,-2,10));
        }
        screenCard.addView(tv("通知监听："+(notifOn?"已授权":"未授权")
            +"。授权后只在本机记下最近通知的来源和标题，不自动回复、不上传。",13,SUB,false),lp(-1,-2,14));
        Button notifBtn=btn(notifOn?"去系统设置管理通知使用权":"去授权通知使用权（手动）",CARD2,TEXT);
        notifBtn.setOnClickListener(v->XiaobaiNotificationListener.openSettings(this));
        screenCard.addView(notifBtn,lp(-1,-2,10));
        CheckBox notifToggle=new CheckBox(this);
        notifToggle.setText("记录最近通知（本机）");
        notifToggle.setTextColor(TEXT); notifToggle.setTextSize(14);
        notifToggle.setChecked(store.prefs.getBoolean("notif_listen_on",true));
        notifToggle.setOnCheckedChangeListener((v,checked)->
            store.prefs.edit().putBoolean("notif_listen_on",checked).apply());
        screenCard.addView(notifToggle,lp(-1,-2,8));
        List<String> notes=store.notificationNotes();
        if(!notes.isEmpty()){
            StringBuilder sb=new StringBuilder("最近通知：");
            for(int i=0;i<Math.min(8,notes.size());i++) sb.append("\n· ").append(notes.get(i));
            screenCard.addView(tv(sb.toString(),13,SUB,false),lp(-1,-2,8));
        }

        // ---- 文件/笔记工作区 ----
        LinearLayout wsCard=agentCard(col,"文件/笔记工作区",
            "笔记 "+store.notes().size()+" 条 · 资源库 "+store.resources().size()+" 项 · 空间 "+store.spaces().size()
            +" 个，都存在这台手机上。托管电脑/终端小白没有，不装。");
        List<String> wsNotes=store.notes();
        for(int i=0;i<Math.min(6,wsNotes.size());i++){
            final int idx=i;
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            String text=wsNotes.get(i);
            row.addView(tv("· "+(text.length()>36?text.substring(0,36)+"…":text),14,TEXT,false),
                new LinearLayout.LayoutParams(0,-2,1));
            Button edit=btn("编辑",CARD2,ACCENT); edit.setTextSize(12);
            edit.setOnClickListener(v->{
                EditText e=input("修改笔记",true); e.setText(text);
                new AlertDialog.Builder(this).setTitle("编辑笔记").setView(e)
                    .setPositiveButton("保存",(d,w)->{ store.updateNote(idx,e.getText().toString()); showAgentHub(); })
                    .setNegativeButton("取消",null).show();
            });
            row.addView(edit);
            Button del=btn("删除",CARD2,SUB); del.setTextSize(12);
            del.setOnClickListener(v->{ store.deleteNote(idx); showAgentHub(); });
            LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-2,-2); dlp.leftMargin=dp(6);
            row.addView(del,dlp);
            wsCard.addView(row,lp(-1,-2,8));
        }
        LinearLayout wsRow=new LinearLayout(this);
        Button toLibrary=btn("打开资源库",CARD2,TEXT); toLibrary.setTextSize(13);
        toLibrary.setOnClickListener(v->navigate("library"));
        Button toSpaces=btn("打开空间",CARD2,TEXT); toSpaces.setTextSize(13);
        toSpaces.setOnClickListener(v->navigate("spaces"));
        wsRow.addView(toLibrary,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams wsp=new LinearLayout.LayoutParams(0,-2,1); wsp.leftMargin=dp(8);
        wsRow.addView(toSpaces,wsp);
        wsCard.addView(wsRow,lp(-1,-2,12));

        // ---- 长对话摘要 ----
        String summary=store.conversationSummary(conv==null?"main":conv.id);
        LinearLayout sumCard=agentCard(col,"长对话摘要",
            "对话超过 60 条自动把旧消息压成摘要、只留最近 24 条原文，越聊越不慢。摘要只存本机。");
        sumCard.addView(tv(summary.isEmpty()?"当前会话还没有摘要（消息还不多）。":
            (summary.length()>400?summary.substring(0,400)+"…":summary),13,SUB,false),lp(-1,-2,10));
        Button compress=btn("立即压缩当前会话",CARD2,TEXT);
        compress.setOnClickListener(v->{
            int n=store.compressConversation(conv,24);
            toast(n>0?"已压缩 "+n+" 条旧消息成摘要":"消息还不多，不用压缩");
            showAgentHub();
        });
        sumCard.addView(compress,lp(-1,-2,10));

        // ---- v0.7.22 OpenClaw 等价：通道与节点 / 技能系统 / 硅基流动 ----
        LinearLayout clawCard=agentCard(col,"通道与节点（OpenClaw 式）",
            "多通道发送（你自备 Token/Webhook，零花费）、本机节点状态、SKILL.md 技能导入开关、心跳与子任务队列。"
            +"手机不能 24 小时挂机收微信/QQ 消息（系统限制+无个人 API），小白做主动发送+本机通知记录，不违规挂机。");
        clawCard.addView(tv(ClawHub.nodeStatus(this,store),13,SUB,false),lp(-1,-2,10));
        for(ClawHub.Channel ch:ClawHub.CHANNELS){
            boolean configured=!store.prefs.getString("claw_hook_"+ch.id,"").isEmpty()
                || !store.prefs.getString("claw_token_"+ch.id,"").isEmpty();
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(tv((configured?"✅ ":"⬜ ")+ch.name,15,TEXT,false),
                new LinearLayout.LayoutParams(0,-2,1));
            Button cfg=btn(configured?"改配置":"配置",CARD2,ACCENT); cfg.setTextSize(12);
            cfg.setOnClickListener(v->{
                LinearLayout form=new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
                form.setPadding(dp(20),dp(10),dp(20),dp(4));
                form.addView(tv(ch.how,13,SUB,false));
                EditText hook=input(ch.webhookKind?"Webhook 地址":"Bot Token / 永久 Token",false);
                hook.setText(ch.webhookKind?store.prefs.getString("claw_hook_"+ch.id,"")
                    :store.prefs.getString("claw_token_"+ch.id,""));
                form.addView(hook,lp(-1,-2,10));
                EditText target=input("telegram".equals(ch.id)?"chat_id"
                    :"whatsapp".equals(ch.id)?"phoneNumberId|接收号码":"目标（可空）",false);
                target.setText(store.prefs.getString("claw_target_"+ch.id,""));
                form.addView(target,lp(-1,-2,8));
                new AlertDialog.Builder(this).setTitle("配置 "+ch.name).setView(form)
                    .setPositiveButton("保存", (d,w)->{
                        android.content.SharedPreferences.Editor ed=store.prefs.edit();
                        if(ch.webhookKind) ed.putString("claw_hook_"+ch.id,hook.getText().toString().trim());
                        else ed.putString("claw_token_"+ch.id,hook.getText().toString().trim());
                        ed.putString("claw_target_"+ch.id,target.getText().toString().trim());
                        ed.commit();
                        store.addAudit("配置通道",ch.name,"已保存（密钥只存本机，不记录）");
                        toast(ch.name+" 配置已保存（只存这台手机）");
                        showAgentHub();
                    }).setNegativeButton("取消",null).show();
            });
            row.addView(cfg);
            clawCard.addView(row,lp(-1,-2,8));
        }
        Button importSkill=btn("导入技能（粘贴 SKILL.md）",PRIMARY,ON_PRIMARY);
        importSkill.setOnClickListener(v->{
            EditText e=input("把 SKILL.md 全文粘贴到这里",true);
            e.setMinLines(6);
            new AlertDialog.Builder(this).setTitle("导入技能").setView(e)
                .setPositiveButton("导入并启用",(d,w)->{
                    toast(ClawHub.importSkill(store,e.getText().toString()));
                    showAgentHub();
                }).setNegativeButton("取消",null).show();
        });
        clawCard.addView(importSkill,lp(-1,-2,12));
        clawCard.addView(tv(ClawHub.skillList(store),13,SUB,false),lp(-1,-2,10));
        for(final ClawHub.SkillItem si:ClawHub.skills(store)){
            if(si.builtin) continue;
            Button shareSk=btn("分享技能「"+si.name+"」给好友（对方批准才生效）",CARD2,TEXT);
            shareSk.setTextSize(13);
            shareSk.setOnClickListener(v->shareSkillDialog(si));
            clawCard.addView(shareSk,lp(-1,-2,8));
        }
        clawCard.addView(tv(SiliconFlow.capabilityText(store),13,SUB,false),lp(-1,-2,10));
        Button heartbeatBtn=btn("心跳检查",CARD2,TEXT); heartbeatBtn.setTextSize(13);
        heartbeatBtn.setOnClickListener(v->{
            store.addMainChatMessage(ClawHub.heartbeat(store));
            conv=store.conversation("main"); showChat();
        });
        clawCard.addView(heartbeatBtn,lp(-1,-2,10));

        // ---- 操作审计 ----
        LinearLayout auditCard=agentCard(col,"操作审计",
            "小白做过的工具、例行、审批和屏幕操作都记在这里（本机，最多 300 条）。");
        List<Store.AuditItem> log=store.auditLog();
        if(log.isEmpty()) auditCard.addView(tv("还没有记录。",14,SUB,false),lp(-1,-2,10));
        StringBuilder ab=new StringBuilder();
        for(int i=0;i<Math.min(30,log.size());i++){
            Store.AuditItem a=log.get(i);
            ab.append(fmtTime(a.ts)).append(" · ").append(a.action).append("：").append(a.result);
            if(a.detail!=null && !a.detail.isEmpty())
                ab.append("（").append(a.detail.length()>40?a.detail.substring(0,40)+"…":a.detail).append("）");
            ab.append("\n");
        }
        if(ab.length()>0){
            TextView auditText=tv(ab.toString().trim(),13,SUB,false);
            auditText.setTextIsSelectable(true);
            auditCard.addView(auditText,lp(-1,-2,10));
        }
        LinearLayout auditRow=new LinearLayout(this);
        Button exportAudit=btn("导出审计（分享）",CARD2,TEXT); exportAudit.setTextSize(13);
        exportAudit.setOnClickListener(v->{
            StringBuilder sb=new StringBuilder();
            for(Store.AuditItem a:store.auditLog())
                sb.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.CHINA).format(new Date(a.ts)))
                  .append(" ").append(a.action).append(" | ").append(a.detail)
                  .append(" | ").append(a.result).append("\n");
            Intent i=new Intent(Intent.ACTION_SEND); i.setType("text/plain");
            i.putExtra(Intent.EXTRA_SUBJECT,"小白操作审计");
            i.putExtra(Intent.EXTRA_TEXT,sb.toString());
            startActivity(Intent.createChooser(i,"导出审计日志"));
        });
        Button clearAudit=btn("清空审计",CARD2,0xFFE5484D); clearAudit.setTextSize(13);
        clearAudit.setOnClickListener(v->confirm("清空审计？","操作记录会被删掉。",()->{
            store.clearAuditLog(); showAgentHub();
        }));
        auditRow.addView(exportAudit,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams aup=new LinearLayout.LayoutParams(0,-2,1); aup.leftMargin=dp(8);
        auditRow.addView(clearAudit,aup);
        auditCard.addView(auditRow,lp(-1,-2,12));

        // ---- 本机优先与诚实边界 ----
        LinearLayout localCard=agentCard(col,"本机优先，诚实说明",
            "装上小白、配好一家免费模型的 Key 就能用，不需要电脑、不需要自建服务器；"
            +"云端只走你选的模型 API 和免费接口（天气/搜索/搜图）。简单问题本机小脑直答，没网也能答一部分。\n"
            +"当前模型："+Providers.byId(store.providerId()).name+" / "+store.model()+"（设置 → 模型配置可换多家）。\n"
            +"没做的也明说：2.6GB 端侧大模型不塞安装包，可选下载还没做；没有托管电脑/终端/浏览器工人；"
            +"多端同一 agent 需要服务器，本机版不做；飞书/钉钉/Discord/Slack 走你自备的 Webhook 发送；付款/登录/发帖永远主人自己确认。");
        Button toModel=btn("去模型配置",PRIMARY,ON_PRIMARY);
        toModel.setOnClickListener(v->showModelConfig());
        localCard.addView(toModel,lp(-1,-2,12));

        setPage("agent",shell("小白管家",page(col),"chat"));
    }

    // ================= 小白互联功能 =================
    void showConnect(){
        LinearLayout col=new LinearLayout(this);
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER);
        head.addView(makeMascot(96,117,false));
        col.addView(head);
        col.addView(tv("小白互联功能",25,TEXT,true),lp(-1,-2,8));
        String connected=store.connectedConnectorsText();
        col.addView(tv(connected.isEmpty()
            ? "小白之间靠公私钥身份扫码加好友跨网互联，也能和你常用的平台互联：连接后，我能帮你在这些平台搜东西、打开页面。"
            : "已互联："+connected+"。聊天时让我帮你搜，我会生成官方链接给你点开。",14,SUB,false),lp(-1,-2,6));
        String[][] cards={
            {"chat","身份与好友互联","唯一ID "+Identity.myId(store)+" "+Identity.tail(Identity.pubHex(store))+" · 扫码加好友/备注区分/跨网与局域网互联/备份","identity"},
            {"plug","连接器","微信 / 淘宝 / 京东 / 美团 / 支付宝 / 小红书 / 抖音 / 快手 / 微博 / 汽水音乐，直连管理","connectors"},
            {"phone","语音通话","和小白语音聊天，内容记在主聊天里","call"},
            {"gift","今日惊喜","小白为你准备的每日小点子","gift"},
            {"library","资源库","笔记、图片、文件和空间，都收在这里","library"},
            {"space","创建空间","描述一下，小白帮你生成一个小页面","spaces"},
            {"share","分享小白","把小白介绍给朋友","share"},
        };
        for(String[] c:cards){
            LinearLayout card=new LinearLayout(this); card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            FrameLayout iconBox=new FrameLayout(this);
            iconBox.setBackground(circle(CARD2));
            iconBox.setLayoutParams(new LinearLayout.LayoutParams(dp(44),dp(44)));
            Icons cic=icon(c[0],22,TEXT,false);
            FrameLayout.LayoutParams cicp=new FrameLayout.LayoutParams(dp(22),dp(22));
            cicp.gravity=Gravity.CENTER; iconBox.addView(cic,cicp);
            card.addView(iconBox);
            LinearLayout texts=new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(tv(c[1],17,TEXT,true));
            texts.addView(tv(c[2],13,SUB,false),lp(-1,-2,3));
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1); tp.leftMargin=dp(14);
            card.addView(texts,tp);
            card.addView(tv("›",22,SUB,false));
            final String id=c[3];
            card.setOnClickListener(v->{
                if(id.equals("identity")) showIdentityConnect();
                else if(id.equals("call")) showVoiceCall();
                else if(id.equals("share")){
                    Intent i=new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_TEXT,"我在用小白，一个白色圆脸的个人 AI 助手，能聊天、记目标、发简报，还能直连微信/淘宝/小红书等平台。源码：https://github.com/justningjx/ning-assistant");
                    startActivity(Intent.createChooser(i,"分享小白"));
                } else navigate(id);
            });
            col.addView(card,lp(-1,-2,12));
        }
        setPage("connect",shell("小白互联功能",page(col),"connect"));
    }

    // ================= 连接器（直连 10 平台） =================

    // 连接器真实 App 图标（assets/connectors/<id>.png，商标归各平台所有，仅作识别）
    final java.util.Map<String,Bitmap> connectorIconCache=new java.util.HashMap<>();
    ImageView connectorIconView(Connectors.Service svc,int sizeDp){
        ImageView iv=new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        iv.setContentDescription(svc.name);
        Bitmap bmp=connectorIconCache.get(svc.id);
        if(bmp==null){
            try{
                InputStream is=getAssets().open("connectors/"+svc.id+".png");
                Bitmap raw=BitmapFactory.decodeStream(is); is.close();
                if(raw!=null){
                    int sz=256; float r=sz*0.22f;
                    bmp=Bitmap.createBitmap(sz,sz,Bitmap.Config.ARGB_8888);
                    Canvas c=new Canvas(bmp); Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                    BitmapShader shader=new BitmapShader(raw,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                    Matrix m=new Matrix(); m.setScale((float)sz/raw.getWidth(),(float)sz/raw.getHeight());
                    shader.setLocalMatrix(m); paint.setShader(shader);
                    Path path=new Path(); path.addRoundRect(new RectF(0,0,sz,sz),r,r,Path.Direction.CW);
                    c.drawPath(path,paint);
                    connectorIconCache.put(svc.id,bmp);
                }
            }catch(Exception ignored){}
        }
        if(bmp!=null) iv.setImageBitmap(bmp);
        else iv.setBackground(circle(CARD2));
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp),dp(sizeDp)));
        return iv;
    }
    void showConnectors(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("连接器",25,TEXT,true));
        col.addView(tv("点平台展开，再连接或打开。",14,SUB,false),lp(-1,-2,6));
        for(Connectors.Service svc:Connectors.ALL){
            boolean connected=store.connectorConnected(svc.id);
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(connectorIconView(svc,44));
            TextView svcName=tv(svc.name,18,TEXT,true);
            LinearLayout.LayoutParams snp=new LinearLayout.LayoutParams(0,-2,1); snp.leftMargin=dp(12);
            head.addView(svcName,snp);
            head.addView(tv(connected?"● 已连接":"○ 未连接",13,connected?ACCENT:SUB,true));
            card.addView(head);
            LinearLayout svcMenu=new LinearLayout(this); svcMenu.setOrientation(LinearLayout.VERTICAL);
            svcMenu.setVisibility(View.GONE);
            svcMenu.addView(tv(svc.desc,14,SUB,false),lp(-1,-2,5));
            head.setClickable(true);
            head.setOnClickListener(v->svcMenu.setVisibility(
                svcMenu.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
            LinearLayout row=new LinearLayout(this);
            Button open=btn(connected?"打开":"连接",PRIMARY,ON_PRIMARY); open.setTextSize(13);
            open.setOnClickListener(v->showConnectorWeb(svc, connected?svc.homeUrl:svc.loginUrl));
            Button app=btn("打开 App",CARD2,TEXT); app.setTextSize(13);
            app.setOnClickListener(v->openNativeApp(svc));
            row.addView(open,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams a2=new LinearLayout.LayoutParams(0,-2,1); a2.leftMargin=dp(8);
            row.addView(app,a2);
            if(connected){
                Button disc=btn("断开",CARD2,SUB); disc.setTextSize(13);
                disc.setOnClickListener(v->new AlertDialog.Builder(this)
                    .setTitle("断开 "+svc.name+"？")
                    .setMessage("将清除本机保存的连接状态。平台网页会话 Cookie 仍在浏览器内核中，可在平台内退出登录。")
                    .setPositiveButton("断开",(d,w)->{ store.setConnectorConnected(svc.id,false); showConnectors(); })
                    .setNegativeButton("取消",null).show());
                LinearLayout.LayoutParams d2=new LinearLayout.LayoutParams(0,-2,1); d2.leftMargin=dp(8);
                row.addView(disc,d2);
            }
            svcMenu.addView(row,lp(-1,-2,12));
            LinearLayout searchRow=new LinearLayout(this);
            EditText q=input("在"+svc.name+"搜索…",false);
            Button go=btn("搜索",CARD2,TEXT); go.setTextSize(13);
            go.setOnClickListener(v->{
                String text=q.getText().toString().trim();
                if(text.isEmpty()){ toast("先输入要搜的内容"); return; }
                showConnectorWeb(svc, svc.searchLink(text));
            });
            searchRow.addView(q,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams g2=new LinearLayout.LayoutParams(-2,-2); g2.leftMargin=dp(8);
            searchRow.addView(go,g2);
            svcMenu.addView(searchRow,lp(-1,-2,10));
            col.addView(card,lp(-1,-2,14));
            card.addView(svcMenu);
        }foldSection(col,"说明",false).addView(tv("说明：这些平台的个人账号大多没有开放 API，直连方式是官方网页登录（你自己登录）+ App 跳转 + 官方搜索链接。"
            +"我不会收集密码、不会绕过验证码，也不会替你下单/付款/发布——那些动作都在平台自己的页面由你确认。"
            +"微博/淘宝/京东/支付宝的官方 API Key 可在「设置」里选填。",13,SUB,false),lp(-1,-2,16));
        setPage("connectors",shell("连接器",page(col),"connect"));
    }
    void openNativeApp(Connectors.Service svc){
        Intent launch=getPackageManager().getLaunchIntentForPackage(svc.pkg);
        if(launch!=null){ startActivity(launch); return; }
        toast("没检测到"+svc.name+" App，打开官方网页");
        showConnectorWeb(svc, svc.homeUrl);
    }
    void showConnectorWeb(Connectors.Service svc,String url){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(glowBg());
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10),dp(8),dp(10),dp(8));
        Button back=btn("← 连接器",CARD,TEXT); back.setTextSize(13);
        back.setOnClickListener(v->showConnectors());
        bar.addView(back);
        LinearLayout.LayoutParams cip=new LinearLayout.LayoutParams(dp(28),dp(28)); cip.leftMargin=dp(10);
        ImageView cicon=connectorIconView(svc,28); cicon.setLayoutParams(cip); bar.addView(cicon);
        TextView title=tv(svc.name,16,TEXT,true);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1); tp.leftMargin=dp(8);
        bar.addView(title,tp);
        Button app=btn("打开 App",CARD,TEXT); app.setTextSize(13);
        app.setOnClickListener(v->openNativeApp(svc));
        bar.addView(app);
        root.addView(bar);
        WebView web=new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setUserAgentString(
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,true);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bottom=new LinearLayout(this); bottom.setPadding(dp(12),dp(8),dp(12),dp(10));
        Button confirm=btn(store.connectorConnected(svc.id)?"已连接（点此刷新状态）":"我已登录，完成连接",PRIMARY,ON_PRIMARY);
        confirm.setOnClickListener(v->{
            CookieManager.getInstance().flush();
            store.setConnectorConnected(svc.id,true);
            store.addFeed("","已连接"+svc.name,"小白现在可以帮你在"+svc.name+"搜索和打开页面了。");
            toast(svc.name+" 已连接");
            showConnectors();
        });
        bottom.addView(confirm,new LinearLayout.LayoutParams(-1,-2));
        root.addView(bottom);
        setPage("connectors",root);
        web.loadUrl(url);
    }

    // ================= 资源库 =================
    String resourceIcon(String type){
        if(type.equals("image")) return "image";
        if(type.equals("file")) return "file";
        if(type.equals("space")) return "space";
        return "note";
    }
    void showLibrary(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("资源库",25,TEXT,true));
        col.addView(tv("小白帮你存下的笔记、图片、文件和空间，都在这里。",14,SUB,false),lp(-1,-2,6));
        LinearLayout row=new LinearLayout(this);
        Button addNote=btn("新笔记",PRIMARY,ON_PRIMARY); addNote.setTextSize(14);
        addNote.setOnClickListener(v->{
            EditText e=input("写点什么…",true);
            new AlertDialog.Builder(this).setTitle("新笔记").setView(e)
                .setPositiveButton("保存",(d,w)->{
                    String t=e.getText().toString().trim();
                    if(!t.isEmpty()){ store.addNote(t); showLibrary(); }
                }).setNegativeButton("取消",null).show();
        });
        Button addFile=btn("添加文件",CARD,TEXT); addFile.setTextSize(14);
        addFile.setOnClickListener(v->pickFile());
        row.addView(addNote,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams af=new LinearLayout.LayoutParams(0,-2,1); af.leftMargin=dp(8);
        row.addView(addFile,af);
        col.addView(row,lp(-1,-2,14));
        List<Store.Resource> resources=store.resources();
        List<Store.Space> spaces=store.spaces();
        if(resources.isEmpty() && spaces.isEmpty())
            col.addView(tv("资源库还是空的。聊天时让小白记笔记，或点上面添加。",14,SUB,false),lp(-1,-2,18));
        for(Store.Space s:spaces){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(s.title+"（空间）",17,TEXT,true));
            card.addView(tv(s.desc+" · "+fmtTime(s.ts),13,SUB,false),lp(-1,-2,4));
            card.setOnClickListener(v->openSpace(s));
            col.addView(card,lp(-1,-2,12));
        }
        for(Store.Resource r:resources){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(r.title,17,TEXT,true));
            card.addView(tv(fmtTime(r.ts),12,SUB,false),lp(-1,-2,3));
            if(r.type.equals("image")){
                Bitmap bmp=BitmapFactory.decodeFile(r.body);
                if(bmp!=null){
                    ImageView iv=new ImageView(this); iv.setImageBitmap(bmp);
                    iv.setAdjustViewBounds(true); iv.setMaxHeight(dp(260));
                    card.addView(iv,lp(-1,-2,10));
                }
            } else {
                TextView body=tv("",15,TEXT,false);
                String text=r.body.length()>600?r.body.substring(0,600)+"…":r.body;
                body.setText(Markdown.render(text)); body.setTextIsSelectable(true);
                card.addView(body,lp(-1,-2,8));
            }
            LinearLayout btnRow=new LinearLayout(this);
            Button ask=btn("问小白",CARD2,ACCENT); ask.setTextSize(13);
            ask.setOnClickListener(v->{
                conv=store.conversation("main"); showChat();
                sendMessage("看看资源库里的「"+r.title+"」，帮我总结一下要点。");
            });
            Button del=btn("删除",CARD2,SUB); del.setTextSize(13);
            del.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("删除这条资源？")
                .setPositiveButton("删除",(d,w)->{ store.deleteResource(r.id); showLibrary(); })
                .setNegativeButton("取消",null).show());
            btnRow.addView(ask,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(0,-2,1); dl.leftMargin=dp(8);
            btnRow.addView(del,dl);
            card.addView(btnRow,lp(-1,-2,12));
            col.addView(card,lp(-1,-2,12));
        }
        setPage("library",shell("资源库",page(col),"connect"));
    }

    // ================= 创建空间 =================
    void showSpaces(){
        LinearLayout col=new LinearLayout(this);
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(makeMascot(52,64,false));
        TextView ht=tv("创建空间",25,TEXT,true);
        LinearLayout.LayoutParams htp=new LinearLayout.LayoutParams(-2,-2); htp.leftMargin=dp(8);
        head.addView(ht,htp);
        col.addView(head);
        col.addView(tv("描述你想要的小页面（记账本、倒计时、清单、纪念日…），小白帮你生成，保存在手机里随时打开。",14,SUB,false),lp(-1,-2,6));
        EditText desc=input("如：一个喝水打卡页面，每天点一下记录杯数",true);
        col.addView(desc,lp(-1,-2,14));
        Button create=btn("让小白创建空间",PRIMARY,ON_PRIMARY);
        col.addView(create,lp(-1,-2,12));
        create.setOnClickListener(v->{
            String text=desc.getText().toString().trim();
            if(text.isEmpty()){ toast("先描述一下你想要的空间"); return; }
            create.setEnabled(false); create.setText("小白创建中…");
            io.execute(()->{
                try{
                    String html=generateSpaceHtml(text);
                    String title=text.length()>18?text.substring(0,18)+"…":text;
                    File f=new File(getFilesDir(),"space_"+System.currentTimeMillis()+".html");
                    FileOutputStream fos=new FileOutputStream(f);
                    fos.write(html.getBytes("UTF-8")); fos.close();
                    Store.Space s=store.addSpace(title,text,f.getAbsolutePath());
                    store.addFeed("","新空间："+title,text);
                    runOnUiThread(()->{ toast("空间创建好了"); openSpace(s); });
                }catch(Exception e){
                    runOnUiThread(()->{ toast("出错了："+e.getMessage());
                        create.setEnabled(true); create.setText("让小白创建空间"); });
                }
            });
        });
        col.addView(tv("我的空间",19,TEXT,true),lp(-1,-2,24));
        List<Store.Space> spaces=store.spaces();
        if(spaces.isEmpty())
            col.addView(tv("还没有空间，创建第一个吧。",14,SUB,false),lp(-1,-2,10));
        for(Store.Space s:spaces){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(s.title,17,TEXT,true));
            card.addView(tv(s.desc+" · "+fmtTime(s.ts),13,SUB,false),lp(-1,-2,4));
            LinearLayout row=new LinearLayout(this);
            Button open=btn("打开",PRIMARY,ON_PRIMARY); open.setTextSize(13);
            open.setOnClickListener(v->openSpace(s));
            Button del=btn("删除",CARD2,SUB); del.setTextSize(13);
            del.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("删除空间「"+s.title+"」？")
                .setPositiveButton("删除",(d,w)->{ store.deleteSpace(s.id); showSpaces(); })
                .setNegativeButton("取消",null).show());
            row.addView(open,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(0,-2,1); dl.leftMargin=dp(8);
            row.addView(del,dl);
            card.addView(row,lp(-1,-2,12));
            col.addView(card,lp(-1,-2,12));
        }
        setPage("spaces",shell("创建空间",page(col),"connect"));
    }
    String generateSpaceHtml(String desc) throws Exception {
        if(store.providerId().equals("mock")) return templateSpaceHtml(desc);
        String out=ChatClient.chatCustom(store,
            "你是小白，擅长做简洁大方的小网页。只输出一个完整的 HTML 文件，不要解释，不要 markdown 代码块标记。"
            +"要求：中文界面、白底黑字大留白、圆角卡片、手机友好、内嵌 CSS/JS、用 localStorage 保存数据、功能完整可用。",
            Collections.singletonList(new String[]{"user","帮我创建一个空间页面："+desc}),null,null);
        String html=out.trim();
        int start=html.indexOf("<!DOCTYPE");
        if(start<0) start=html.indexOf("<html");
        int end=html.lastIndexOf("</html>");
        if(start>=0 && end>start) html=html.substring(start,end+7);
        else html=templateSpaceHtml(desc);
        return html;
    }
    String templateSpaceHtml(String desc){
        String safe=desc.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
        return "<!DOCTYPE html><html lang=\"zh\"><head><meta charset=\"utf-8\">"
            +"<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            +"<title>"+safe+"</title><style>"
            +"body{font-family:sans-serif;background:#fff;color:#111;margin:0;padding:28px 20px}"
            +"h1{font-size:26px}.card{background:#f5f5f7;border-radius:18px;padding:18px;margin:14px 0}"
            +"button{background:#111;color:#fff;border:0;border-radius:14px;padding:12px 20px;font-size:16px}"
            +"input{width:100%;box-sizing:border-box;padding:12px;border:1px solid #e8e8ea;border-radius:12px;font-size:16px}"
            +"</style></head><body><h1>"+safe+"</h1>"
            +"<div class=\"card\"><p id=\"count\">已打卡 0 次</p>"
            +"<button onclick=\"hit()\">打卡一次</button></div>"
            +"<div class=\"card\"><input id=\"note\" placeholder=\"写点什么，自动保存…\">"
            +"<p id=\"saved\" style=\"color:#8a8a8e\"></p></div>"
            +"<script>let n=+localStorage.getItem('n')||0;"
            +"const c=document.getElementById('count');c.textContent='已打卡 '+n+' 次';"
            +"function hit(){n++;localStorage.setItem('n',n);c.textContent='已打卡 '+n+' 次';}"
            +"const note=document.getElementById('note');note.value=localStorage.getItem('note')||'';"
            +"note.oninput=()=>{localStorage.setItem('note',note.value);"
            +"document.getElementById('saved').textContent='已保存 ✓';};"
            +"</script></body></html>";
    }
    void openSpace(Store.Space s){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(glowBg());
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10),dp(8),dp(10),dp(8));
        Button back=btn("← 空间",CARD,TEXT); back.setTextSize(13);
        back.setOnClickListener(v->showSpaces());
        bar.addView(back);
        TextView title=tv(s.title,16,TEXT,true);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1); tp.leftMargin=dp(10);
        bar.addView(title,tp);
        root.addView(bar);
        WebView web=new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        setPage("spaces",root);
        web.loadUrl("file://"+s.file);
    }

    // ================= 搜索 =================
    void showSearch(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("搜索",25,TEXT,true));
        col.addView(tv("搜聊天记录、旁聊、记忆、笔记、资源库和空间。",14,SUB,false),lp(-1,-2,6));
        LinearLayout row=new LinearLayout(this);
        EditText q=input("输入关键词…",false);
        Button go=btn("搜索",PRIMARY,ON_PRIMARY);
        row.addView(q,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams gl=new LinearLayout.LayoutParams(-2,-2); gl.leftMargin=dp(8);
        row.addView(go,gl);
        col.addView(row,lp(-1,-2,14));
        LinearLayout results=new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL);
        col.addView(results,lp(-1,-2,6));
        go.setOnClickListener(v->{
            String kw=q.getText().toString().trim();
            results.removeAllViews();
            if(kw.isEmpty()){ toast("先输入关键词"); return; }
            int found=0;
            for(Store.Conversation c:store.conversations()){
                for(String[] m:c.messages){
                    if(m[1].contains(kw)){
                        found++;
                        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
                        card.setBackground(round(CARD,16)); card.setPadding(dp(14),dp(12),dp(14),dp(12));
                        card.addView(tv((c.id.equals("main")?"主聊天":c.title)
                            +" · "+(m[0].equals("user")?"我":"小白"),13,ACCENT,true));
                        String text=m[1].length()>160?m[1].substring(0,160)+"…":m[1];
                        card.addView(tv(text,15,TEXT,false),lp(-1,-2,4));
                        final String cid=c.id;
                        card.setOnClickListener(x->{ conv=store.conversation(cid); showChat(); });
                        results.addView(card,lp(-1,-2,10));
                    }
                }
            }
            for(Store.MemoryItem m:store.memories()){
                if(m.text.contains(kw)){
                    found++;
                    results.addView(searchCard("记忆",m.text,()->navigate("goals")),lp(-1,-2,10));
                }
            }
            for(Store.Resource r:store.resources()){
                if(r.title.contains(kw) || r.body.contains(kw)){
                    found++;
                    results.addView(searchCard("资源库 · "+r.title,
                        r.body.length()>160?r.body.substring(0,160)+"…":r.body,
                        ()->navigate("library")),lp(-1,-2,10));
                }
            }
            for(Store.Space s:store.spaces()){
                if(s.title.contains(kw) || s.desc.contains(kw)){
                    found++;
                    results.addView(searchCard("空间 · "+s.title,s.desc,()->openSpace(s)),lp(-1,-2,10));
                }
            }
            for(Store.Goal g:store.goals()){
                if(g.title.contains(kw) || (g.notes!=null && g.notes.contains(kw))){
                    found++;
                    results.addView(searchCard("目标",g.title,()->navigate("goals")),lp(-1,-2,10));
                }
            }
            if(found==0)
                results.addView(tv("没找到「"+kw+"」。换个词试试，或直接问小白。",14,SUB,false),lp(-1,-2,14));
            else
                results.addView(tv("共 "+found+" 条结果",13,SUB,false),0);
        });
        setPage("search",shell("搜索",page(col),"chat"));
    }
    View searchCard(String title,String body,Runnable onTap){
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD,16)); card.setPadding(dp(14),dp(12),dp(14),dp(12));
        card.addView(tv(title,13,ACCENT,true));
        card.addView(tv(body,15,TEXT,false),lp(-1,-2,4));
        card.setOnClickListener(v->onTap.run());
        return card;
    }

    // ================= 设置（分组卡片二级菜单，与 Muse 截图一致） =================
    int settingsBg(){ return BG; }
    int settingsCard(){ return CARD; } // 毛玻璃半透明白卡
    View settingsShell(String title, LinearLayout col, boolean hub){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(glowBg());
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16),dp(14),dp(16),dp(6));
        FrameLayout back=circleIconBtn("back",BTN,46,22);
        back.setOnClickListener(v->{ if(hub) navigate("chat"); else showSettings(); });
        bar.addView(back);
        TextView t=tv(title,19,TEXT,true); t.setGravity(Gravity.CENTER);
        bar.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        View spacer=new View(this); spacer.setLayoutParams(new LinearLayout.LayoutParams(dp(46),dp(46)));
        bar.addView(spacer);
        root.addView(bar);
        ScrollView s=new ScrollView(this); s.setBackground(glowBg());
        s.setClipToPadding(false); s.setClipChildren(false);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipToPadding(false); col.setClipChildren(false);
        col.setPadding(dp(16),dp(10),dp(16),dp(36));
        s.addView(col);
        root.addView(s,new LinearLayout.LayoutParams(-1,0,1));
        return root;
    }
    LinearLayout settingsGroup(LinearLayout col,String[][] rows){
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundStroke(settingsCard(),20)); card.setElevation(0);
        card.setPadding(dp(6),dp(4),dp(6),dp(4));
        for(int i=0;i<rows.length;i++){
            if(i>0){
                View div=new View(this); div.setBackgroundColor(LINE);
                LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)));
                dlp.leftMargin=dp(52);
                card.addView(div,dlp);
            }
            final String[] r=rows[i];
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12),dp(15),dp(8),dp(15));
            row.addView(icon(r[0],25,TEXT,false));
            LinearLayout texts=new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
            boolean danger=r[1].equals("退出");
            texts.addView(tv(r[1],17,danger?0xFFE5484D:TEXT,false));
            if(r.length>3 && !r[3].isEmpty()) texts.addView(tv(r[3],13,SUB,false),lp(-1,-2,2));
            LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(0,-2,1); tlp.leftMargin=dp(14);
            row.addView(texts,tlp);
            row.addView(icon("chevron",20,SUB,false));
            row.setClickable(true);
            row.setOnClickListener(v->settingsAction(r[2]));
            card.addView(row);
        }
        col.addView(card,lp(-1,-2,16));
        return card;
    }
    void settingsAction(String id){
        switch(id){
            case "model": showModelConfig(); break;
            case "connectors": showConnectors(); break;
            case "defaultAssistant": openDefaultAssistantSettings(); break;
            case "agent": showAgentHub(); break;
            case "identity": showIdentityConnect(); break;
            case "update": showUpdateEvolve(); break;
            case "announcement": showAnnouncement(); break;
            case "admin": showAdmin(); break;
            case "logout": confirmLogout(); break;
            default: showSettingsSub(id);
        }
    }
    void showSettings(){
        inSettingsSub=false;
        LinearLayout col=new LinearLayout(this);
        // 顶部：免费模型用量卡
        LinearLayout usage=new LinearLayout(this); usage.setOrientation(LinearLayout.VERTICAL);
        usage.setBackground(round(settingsCard(),20));
        usage.setPadding(dp(18),dp(16),dp(18),dp(16));
        LinearLayout uHead=new LinearLayout(this); uHead.setGravity(Gravity.CENTER_VERTICAL);
        uHead.addView(icon("star",24,TEXT,false));
        TextView uTitle=tv("免费模型",17,TEXT,true);
        LinearLayout.LayoutParams utp=new LinearLayout.LayoutParams(0,-2,1); utp.leftMargin=dp(12);
        uHead.addView(uTitle,utp);
        uHead.addView(tv(Providers.byId(store.providerId()).name,13,SUB,false));
        usage.addView(uHead);
        usage.addView(tv("当前模型："+store.model()+" · 今日已请求 "+store.usageToday()+" 次 · 累计 "+store.usageTotal()+" 次",14,SUB,false),lp(-1,-2,10));
        LinearLayout barBg=new LinearLayout(this);
        barBg.setBackground(round(CARD2,6));
        int pct=Math.min(100,store.usageToday()*2);
        View barFill=new View(this); barFill.setBackground(round(PRIMARY,6));
        barBg.addView(barFill,new LinearLayout.LayoutParams(0,dp(8),Math.max(1,pct)));
        View barRest=new View(this);
        barBg.addView(barRest,new LinearLayout.LayoutParams(0,dp(8),Math.max(1,100-pct)));
        usage.addView(barBg,lp(-1,-2,12));
        usage.addView(tv("用量为本机统计的请求次数；免费额度与限流以服务商为准。",12,SUB,false),lp(-1,-2,8));
        col.addView(usage,lp(-1,-2,4));
        settingsGroup(col,new String[][]{
            {"gear","模型配置","model","小白的大脑：服务商 / 模型 / Key / 测试连接"},
            {"star","本机小脑","localbrain","简单问题本机秒答；可选本机模型下载（离线运行）"},
            {"goal","小白管家","agent","任务/例行/记忆/审批与安全/审计/读屏（全本机）"},
            {"star","更新与自我进化","update","检查更新/自动更新/给自己加技能"},
        });
        LinearLayout foldConn=foldSection(col,"连接与安全",false);
        settingsGroup(foldConn,new String[][]{
            {"plug","连接器","connectors","微信、淘宝、京东、美团、支付宝等 10 个平台"},
            {"wallet","钱包","wallet","小白不代付款，付款都在平台内由你确认"},
            {"lock","安全凭证存储库","vault","已保存的 API Key（脱敏显示，可删除）"},
            {"shield","权限","permissions","麦克风、通知等权限状态"},
            {"chat","消息渠道","channels","连接器与通知渠道"},
            {"device","设备","device","这台手机的信息"},
        });
        LinearLayout foldLook=foldSection(col,"通知与外观",false);
        settingsGroup(foldLook,new String[][]{
            {"bell","通知","notifications","晨间简报与提醒"},
            {"sun","外观","appearance","小胖（默认）/小白猫双默认形象切换、深浅主题与动画"},
            {"globe","浏览器","browser","连接器网页缓存与 Cookie"},
            {"speaker","声音和虚拟形象","voice","朗读、语速与小白形象"},
            {"lock","应用锁","applock","PIN 码锁定小白"},
            {"star","设为默认助手","defaultAssistant","在系统设置里把小白设为默认助手"},
        });
        LinearLayout foldMore=foldSection(col,"更多",false);
        settingsGroup(foldMore,new String[][]{
            {"ticket","兑换推荐码","redeem","开源版无推荐码，可本地保存"},
        });
        settingsGroup(foldMore,new String[][]{
            {"library","数据控制","data","导出或清除你的数据"},
            {"note","报告问题","report","反馈到 GitHub Issues"},
            {"help","帮助与支持","help","常见问题与项目主页"},
            {"file","法律信息","legal","开源许可与隐私说明"},
        });
        LinearLayout acct=new LinearLayout(this); acct.setOrientation(LinearLayout.VERTICAL);
        acct.setBackground(round(settingsCard(),20));
        acct.setPadding(dp(18),dp(16),dp(18),dp(16));
        acct.addView(tv("我的账户",17,TEXT,true));
        acct.addView(tv("小白本地版 · 数据只存在这台手机上，没有云端账户。",14,SUB,false),lp(-1,-2,6));
        LinearLayout acctRows=new LinearLayout(this); acctRows.setOrientation(LinearLayout.VERTICAL);
        acct.addView(acctRows,lp(-1,-2,10));
        settingsGroup(acctRows,new String[][]{
            {"chat","官方公告","announcement","接收公告/官方群发（作者）"},
        });
        if(Broadcast.hasKey(store)) settingsGroup(acctRows,new String[][]{
            {"goal","管理员","admin","用户数量 / 官网下载量"},
        });
        col.addView(acct,lp(-1,-2,16));
        settingsGroup(col,new String[][]{
            {"logout","退出","logout","清除连接器会话与 Key，回到演示模式"},
        });
        col.addView(tv("小白 v0.7.51 · 小胖形象（默认，可换小白猫）· 手机独立运行，配好模型 Key 就能用，不依赖电脑/服务器",12,SUB,false),lp(-1,-2,10));
        setPage("settings",settingsShell("设置",col,true));
    }
    LinearLayout subCol(String desc){
        LinearLayout col=new LinearLayout(this);
        if(desc!=null && !desc.isEmpty()) col.addView(tv(desc,14,SUB,false),lp(-1,-2,2));
        return col;
    }
    LinearLayout subCard(LinearLayout col){
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundStroke(settingsCard(),20)); card.setElevation(0);
        card.setPadding(dp(16),dp(14),dp(16),dp(14));
        col.addView(card,lp(-1,-2,14));
        return card;
    }
    /** v0.7.50 折叠分组统一图一风格：白卡片、左侧图标、标题+灰色说明、右侧箭头、分隔线感。 */
    String foldIcon(String t){
        if(t.contains("连接")||t.contains("互联")||t.contains("渠道")) return "plug";
        if(t.contains("通知")) return "bell";
        if(t.contains("外观")||t.contains("形象")) return "sun";
        if(t.contains("安全")||t.contains("凭证")||t.contains("锁")) return "shield";
        if(t.contains("公告")) return "chat";
        if(t.contains("管理员")||t.contains("用户数量")) return "goal";
        if(t.contains("备份")||t.contains("数据")||t.contains("清除")) return "library";
        if(t.contains("声音")||t.contains("语音")) return "speaker";
        if(t.contains("模型")||t.contains("小脑")||t.contains("Key")) return "gear";
        if(t.contains("更新")||t.contains("进化")||t.contains("官网")) return "star";
        if(t.contains("帮助")||t.contains("问题")||t.contains("许可")||t.contains("说明")) return "help";
        if(t.contains("名片")||t.contains("账户")) return "device";
        return "star";
    }
    String foldDesc(String t){
        if(t.equals("连接与安全")) return "连接器/钱包/凭证库/权限/渠道/设备";
        if(t.equals("通知与外观")) return "通知/外观/浏览器/声音/应用锁/默认助手";
        if(t.equals("更多")) return "兑换推荐码/数据控制/报告问题/帮助/法律信息";
        if(t.contains("官方公告")) return "接收公告/官方群发（作者）";
        if(t.contains("管理员")) return "用户数量 / 官网下载量";
        return "点开查看";
    }
    LinearLayout foldSection(LinearLayout col,String title,boolean open){
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundStroke(settingsCard(),20)); card.setElevation(0);
        card.setPadding(dp(6),dp(4),dp(6),dp(4));
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12),dp(15),dp(8),dp(15));
        row.addView(icon(foldIcon(title),25,TEXT,false));
        LinearLayout texts=new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(tv(title,17,TEXT,false));
        texts.addView(tv(foldDesc(title),13,SUB,false),lp(-1,-2,2));
        LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(0,-2,1); tlp.leftMargin=dp(14);
        row.addView(texts,tlp);
        TextView arrow=tv(open?"⌄":"›",20,SUB,false);
        row.addView(arrow);
        LinearLayout body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12),dp(4),dp(12),dp(12));
        body.setVisibility(open?View.VISIBLE:View.GONE);
        View div=new View(this); div.setBackgroundColor(LINE);
        LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)));
        dlp.leftMargin=dp(52); div.setVisibility(open?View.VISIBLE:View.GONE);
        row.setClickable(true);
        row.setOnClickListener(v->{
            boolean show=body.getVisibility()!=View.VISIBLE;
            body.setVisibility(show?View.VISIBLE:View.GONE);
            div.setVisibility(show?View.VISIBLE:View.GONE);
            arrow.setText(show?"⌄":"›");
        });
        card.addView(row); card.addView(div,dlp); card.addView(body);
        col.addView(card,lp(-1,-2,16));
        return body;
    }
    void exportBackup(){
        io.execute(()->{
            try{
                File f=Backup.exportFile(this,store);
                store.addAudit("备份导出",f.getName(),"完成");
                runOnUiThread(()->{
                    toast("备份已生成："+f.getName());
                    Intent i=new Intent(Intent.ACTION_SEND);
                    i.setType("application/json");
                    i.putExtra(Intent.EXTRA_STREAM,FileShareProvider.uriFor(f));
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i,"保存小白备份（保管好，含私钥）"));
                });
            }catch(Exception e){
                runOnUiThread(()->toast("备份失败："+e.getMessage()));
            }
        });
    }
    void confirm(String title,String msg,Runnable ok){
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton("确定",(d,w)->ok.run())
            .setNegativeButton("取消",null).show();
    }
    void openDefaultAssistantSettings(){
        String[] actions={"android.settings.VOICE_INPUT_SETTINGS",
            "android.settings.MANAGE_DEFAULT_APPS_SETTINGS","android.settings.SETTINGS"};
        for(String a:actions){
            try{ startActivity(new Intent(a)); toast("在系统设置里选择默认助手/语音输入"); return; }
            catch(Exception ignored){}
        }
        toast("这台手机打不开默认助手设置");
    }
    void confirmLogout(){
        confirm("退出并清除？","将清除连接器连接状态、网页 Cookie 和全部已保存的 Key，并切回演示模式。聊天、记忆和目标保留。",()->{
            android.content.SharedPreferences.Editor ed=store.prefs.edit();
            for(Providers.Provider pr:Providers.ALL) ed.remove("key_"+pr.id);
            for(Connectors.Service svc:Connectors.ALL) ed.putBoolean("connector_"+svc.id,false);
            ed.putString("provider","mock").putString("model","demo").commit();
            try{ CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush(); }catch(Exception ignored){}
            toast("已退出，回到演示模式");
            showSettings();
        });
    }
    String pinHash(String pin){
        try{
            java.security.MessageDigest md=java.security.MessageDigest.getInstance("SHA-256");
            byte[] h=md.digest(("xiaobai:"+pin).getBytes("UTF-8"));
            StringBuilder sb=new StringBuilder();
            for(byte b:h) sb.append(String.format("%02x",b));
            return sb.toString();
        }catch(Exception e){ return pin; }
    }
    void showLock(){
        LinearLayout col=new LinearLayout(this); col.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER);
        head.addView(makeMascot(120,147,false));
        col.addView(head,lp(-1,-2,40));
        col.addView(tv("小白已锁定",22,TEXT,true),lp(-1,-2,16));
        EditText pin=input("输入 PIN 码",false);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setGravity(Gravity.CENTER);
        col.addView(pin,lp(-1,-2,18));
        Button unlock=btn("解锁",PRIMARY,ON_PRIMARY);
        unlock.setOnClickListener(v->{
            if(pinHash(pin.getText().toString().trim())
                    .equals(store.prefs.getString("applock_pin",""))){
                unlocked=true; showChat();
            } else toast("PIN 不对，再试一次");
        });
        col.addView(unlock,lp(-1,-2,14));
        setPage("lock",settingsShell("应用锁",col,true));
    }
    // ================= 声音设置卡（截图式：试听与启用分开） =================
    String voiceLabel(String id){
        if(id==null || id.equals("system")) return "系统音色";
        for(int i=0;i<TtsClient.VOICES.length;i++)
            if(TtsClient.VOICES[i].equals(id)) return "云端声音 "+(i+1)+" · "+id;
        return "云端声音 · "+id;
    }
    String savedVoiceId(){
        String mode=store.prefs.getString("voice_mode","");
        if("cloud".equals(mode)) return TtsClient.voice(store);
        if("system".equals(mode)) return "system";
        return (speaker!=null && speaker.systemChineseOk()) ? "system" : TtsClient.voice(store);
    }
    /** 浅灰大圆角卡：左侧大圆形播放试听 + 声音选项列表 + 整宽白色「使用这个声音」。 */
    View buildVoiceCard(){
        currentVoiceId=savedVoiceId();
        previewVoiceId=currentVoiceId;
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(dark?CARD:0xFFECECEC,28));
        card.setPadding(dp(18),dp(18),dp(18),dp(18));
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout playBtn=new FrameLayout(this);
        playBtn.setBackground(circle(dark?CARD2:0xFFFFFFFF));
        playBtn.setElevation(dp(3));
        playBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(72),dp(72)));
        previewIcon=icon("play",30,TEXT,true);
        FrameLayout.LayoutParams pip=new FrameLayout.LayoutParams(dp(30),dp(30));
        pip.gravity=Gravity.CENTER;
        playBtn.addView(previewIcon,pip);
        playBtn.setClickable(true); playBtn.setFocusable(true);
        playBtn.setContentDescription("试听所选声音");
        playBtn.setOnClickListener(v->previewSelectedVoice());
        top.addView(playBtn);
        LinearLayout titles=new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(tv("小白的声音",18,TEXT,true));
        voiceCardSub=tv("",13,SUB,false);
        titles.addView(voiceCardSub,lp(-1,-2,4));
        LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(0,-2,1);
        tlp.leftMargin=dp(16);
        top.addView(titles,tlp);
        card.addView(top);
        voiceOptionsBox=new LinearLayout(this); voiceOptionsBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(voiceOptionsBox,lp(-1,-2,14));
        Button use=btn("使用这个声音",dark?CARD2:0xFFFFFFFF,TEXT);
        use.setTypeface(Typeface.DEFAULT_BOLD);
        use.setTextSize(16);
        use.setBackground(round(dark?CARD2:0xFFFFFFFF,24));
        use.setPadding(dp(16),dp(14),dp(16),dp(14));
        use.setOnClickListener(v->applySelectedVoice());
        card.addView(use,lp(-1,-2,16));
        card.addView(tv("试听不会改变当前声音，点「使用这个声音」才保存。云端音色只在手机系统语音不可用时兜底使用；这里只能选现有音色，不能任意生成声音。",
            12,SUB,false),lp(-1,-2,10));
        refreshVoiceOptions();
        return card;
    }
    void refreshVoiceOptions(){
        if(voiceOptionsBox==null) return;
        if(voiceCardSub!=null)
            voiceCardSub.setText("已选："+voiceLabel(previewVoiceId)
                +(previewVoiceId!=null && previewVoiceId.equals(currentVoiceId)
                    ?"（正在使用）":"（尚未启用）")+"，点左侧播放试听");
        voiceOptionsBox.removeAllViews();
        java.util.List<String> ids=new ArrayList<>();
        ids.add("system");
        for(String v:TtsClient.VOICES) ids.add(v);
        for(String id:ids){
            final String vid=id;
            boolean selected=vid.equals(previewVoiceId);
            boolean current=vid.equals(currentVoiceId);
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            if(selected) row.setBackground(round(dark?CARD2:0xFFFFFFFF,18));
            row.setPadding(dp(14),dp(11),dp(14),dp(11));
            LinearLayout texts=new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(tv(voiceLabel(vid),15,TEXT,selected));
            texts.addView(tv(vid.equals("system")
                ?"手机自带语音引擎，优先使用"
                :"系统语音不可用时云端兜底（硅基流动 CosyVoice）",12,SUB,false),lp(-1,-2,2));
            row.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
            if(current){
                TextView tag=tv("使用中",12,SUB,true);
                tag.setBackground(round(dark?CARD:0xFFECECEC,12));
                tag.setPadding(dp(10),dp(4),dp(10),dp(4));
                row.addView(tag);
            }
            if(selected){
                Icons check=icon("check",20,TEXT,false);
                LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(dp(20),dp(20));
                clp.leftMargin=dp(8);
                row.addView(check,clp);
            }
            row.setClickable(true); row.setFocusable(true);
            row.setOnClickListener(v->{ previewVoiceId=vid; refreshVoiceOptions(); });
            voiceOptionsBox.addView(row,lp(-1,-2,4));
        }
    }
    void setPreviewing(boolean on){
        previewing=on;
        if(previewIcon!=null) previewIcon.setIcon(on?"stop":"play",TEXT,true);
    }
    void stopPreview(){
        try{ if(previewPlayer!=null){ previewPlayer.stop(); previewPlayer.release(); } }
        catch(Exception ignored){}
        previewPlayer=null;
        if(previewing) setPreviewing(false);
    }
    /** 试听所选声音：不保存、不改变当前声音。云端音色临时合成后立即恢复原偏好。 */
    void previewSelectedVoice(){
        if(previewing){
            stopPreview();
            if(speaker!=null) speaker.stop();
            return;
        }
        final String id=previewVoiceId==null?"system":previewVoiceId;
        final String sentence="你好呀，我是小白。以后语音聊天，我就用这个声音陪你说话。";
        if(speaker!=null) speaker.stop();
        stopPreview();
        if(id.equals("system")){
            if(speaker==null){ toast("小白的声音准备中…"); return; }
            setPreviewing(true);
            speaker.speakAsync(sentence,new VoiceSpeaker.Listener(){
                public void onSpeakingStart(){}
                public void onSpeakingDone(boolean spoke){
                    runOnUiThread(()->{
                        setPreviewing(false);
                        if(!spoke) toast("没出声，看看声音诊断。");
                    });
                }
                public void onError(String msg){
                    runOnUiThread(()->{ setPreviewing(false); toast(msg); });
                }
            });
            return;
        }
        if(!TtsClient.hasCloudKey(store)){
            toast("云端声音需要先填硅基流动 Key（设置 → 模型配置），试听没有改变当前声音。");
            return;
        }
        setPreviewing(true);
        toast("正在合成试听…");
        io.execute(()->{
            try{
                byte[] audio;
                synchronized(previewLock){
                    String old=store.prefs.getString("tts_voice",TtsClient.DEFAULT_VOICE);
                    store.prefs.edit().putString("tts_voice",id).commit();
                    try{ audio=TtsClient.synthesize(store,sentence); }
                    finally{ store.prefs.edit().putString("tts_voice",old).commit(); }
                }
                final byte[] data=audio;
                runOnUiThread(()->playPreviewAudio(data));
            }catch(Exception e){
                runOnUiThread(()->{
                    setPreviewing(false);
                    toast(e.getMessage()==null?"试听失败，稍后再试。":e.getMessage());
                });
            }
        });
    }
    void playPreviewAudio(byte[] audio){
        try{
            File f=File.createTempFile("xiaobai-preview",".mp3",getCacheDir());
            FileOutputStream fos=new FileOutputStream(f);
            fos.write(audio); fos.close();
            MediaPlayer mp=new MediaPlayer();
            previewPlayer=mp;
            mp.setDataSource(f.getAbsolutePath());
            mp.setOnCompletionListener(m->{ stopPreview(); try{ f.delete(); }catch(Exception ignored){} });
            mp.setOnErrorListener((m,what,extra)->{
                stopPreview(); try{ f.delete(); }catch(Exception ignored){}
                toast("试听播放失败，稍后再试。");
                return true;
            });
            mp.prepare(); mp.start();
        }catch(Exception e){
            stopPreview();
            toast("试听播放失败，稍后再试。");
        }
    }
    /** 点「使用这个声音」才真正保存启用。 */
    void applySelectedVoice(){
        String id=previewVoiceId==null?"system":previewVoiceId;
        if(id.equals("system")){
            store.prefs.edit().putString("voice_mode","system").apply();
            currentVoiceId="system";
            toast("已使用系统音色");
        } else {
            store.prefs.edit().putString("tts_voice",id).putString("voice_mode","cloud").apply();
            currentVoiceId=id;
            toast(TtsClient.hasCloudKey(store)
                ?"已使用这个声音（系统语音不可用时云端兜底）"
                :"已保存这个声音，填硅基流动 Key 后云端兜底生效");
        }
        refreshVoiceOptions();
    }
    // ================= v0.7.28 身份与互联 / 自主更新 / 自我进化 =================
    android.graphics.Bitmap qrBitmap(String payload,int size){
        try{
            com.google.zxing.common.BitMatrix m=new com.google.zxing.qrcode.QRCodeWriter()
                .encode(payload,com.google.zxing.BarcodeFormat.QR_CODE,size,size);
            android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(size,size,android.graphics.Bitmap.Config.ARGB_8888);
            for(int y=0;y<size;y++) for(int x=0;x<size;x++)
                b.setPixel(x,y,m.get(x,y)?0xFF111111:0xFFFFFFFF);
            return b;
        }catch(Exception e){ return null; }
    }
    // ===== v0.7.32 名片分享：生成名片图，分享给微信/QQ 好友或系统分享 =====
    Bitmap mySkinBitmap(){
        String skin=XiaobaiView.skin(this);
        try{
            if("dog".equals(skin)||"rabbit".equals(skin)||"robot".equals(skin))
                return AgentPlus.drawSkin(skin);
            String asset="xiaobai".equals(skin)?"xiaobai_avatar.png"
                :"cat".equals(skin)?"xiaocat.png":"xiaopang.png";
            Bitmap b=BitmapFactory.decodeStream(getAssets().open(asset));
            if(b!=null) return b;
        }catch(Exception ignored){}
        return AgentPlus.drawSkin("dog");
    }
    /** 名片图：形象+昵称+唯一ID尾号+二维码，可直接发微信/QQ。图里不含私钥。 */
    Bitmap cardImage(){
        int W=900,H=1330;
        Bitmap out=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas cv=new Canvas(out);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFF2F4F8); cv.drawRect(0,0,W,H,p);
        p.setColor(0xFFFFFFFF);
        cv.drawRoundRect(new RectF(36,36,W-36,H-36),48,48,p);
        // 形象（圆形底）
        p.setColor(0xFFF4F6FA); cv.drawCircle(W/2f,236,150,p);
        Bitmap skin=mySkinBitmap();
        if(skin!=null) cv.drawBitmap(skin,null,new RectF(W/2f-132,104,W/2f+132,368),p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xFF111111); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(64);
        cv.drawText(Identity.myName(store),W/2f,478,p);
        p.setTypeface(Typeface.DEFAULT); p.setTextSize(38); p.setColor(0xFF6B7280);
        cv.drawText("小白唯一 ID "+Identity.myId(store)+" "+Identity.tail(Identity.pubHex(store)),W/2f,540,p);
        Bitmap qr=qrBitmap(Identity.cardPayload(this,store),560);
        if(qr!=null) cv.drawBitmap(qr,(W-560)/2f,586,p);
        p.setColor(0xFF111111); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(42);
        cv.drawText("用小白扫一扫，加我为好友",W/2f,1206,p);
        p.setTypeface(Typeface.DEFAULT); p.setTextSize(30); p.setColor(0xFF9AA1AD);
        cv.drawText("小白 · 免费开源 AI 助手 · justningjx.github.io/ning-assistant",W/2f,1268,p);
        return out;
    }
    String cardShareText(){
        return "这是我的小白名片「"+Identity.myName(store)+"」（ID尾号 "
            +Identity.tail(Identity.pubHex(store))+"）。用小白扫图里的二维码就能加我为好友，"
            +"跨网互发消息和文件。还没装小白？官网免费下载：https://justningjx.github.io/ning-assistant/";
    }
    boolean appInstalled(String pkg){
        try{ getPackageManager().getPackageInfo(pkg,0); return true; }
        catch(Exception e){ return false; }
    }
    /** 分享名片：先预览，再选微信好友/QQ好友/更多分享。没装的明说，卓易通检测不到时走系统分享。 */
    void shareCardDialog(){
        final Bitmap img;
        final File file;
        try{
            img=cardImage();
            File dir=new File(getCacheDir(),"share"); dir.mkdirs();
            file=new File(dir,"xiaobai-card.png");
            FileOutputStream fos=new FileOutputStream(file);
            img.compress(Bitmap.CompressFormat.PNG,100,fos); fos.close();
        }catch(Exception e){ toast("名片生成失败，稍后再试"); return; }
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad=dp(18); box.setPadding(pad,pad,pad,pad);
        ImageView preview=new ImageView(this);
        preview.setImageBitmap(img);
        preview.setAdjustViewBounds(true);
        LinearLayout.LayoutParams plp=new LinearLayout.LayoutParams(dp(240),dp(355));
        plp.gravity=Gravity.CENTER_HORIZONTAL;
        box.addView(preview,plp);
        final AlertDialog[] holder=new AlertDialog[1];
        boolean hasWx=appInstalled("com.tencent.mm");
        boolean hasQq=appInstalled("com.tencent.mobileqq");
        if(hasWx){
            Button b=btn("分享给微信好友",PRIMARY,ON_PRIMARY);
            b.setOnClickListener(v->{ if(holder[0]!=null) holder[0].dismiss();
                shareCardTo(file,"com.tencent.mm","微信"); });
            box.addView(b,lp(-1,-2,14));
        }
        if(hasQq){
            Button b=btn("分享给 QQ 好友",PRIMARY,ON_PRIMARY);
            b.setOnClickListener(v->{ if(holder[0]!=null) holder[0].dismiss();
                shareCardTo(file,"com.tencent.mobileqq","QQ"); });
            box.addView(b,lp(-1,-2,10));
        }
        if(!hasWx&&!hasQq)
            box.addView(tv("这台手机没检测到微信和 QQ（卓易通里可能检测不到），用下面的「更多分享」一样能发。",13,SUB,false),lp(-1,-2,12));
        else if(!hasWx||!hasQq)
            box.addView(tv("没检测到"+(hasWx?" QQ":"微信")+"，装了的话也可用「更多分享」发。",13,SUB,false),lp(-1,-2,12));
        Button more=btn("更多分享",CARD,TEXT);
        more.setOnClickListener(v->{ if(holder[0]!=null) holder[0].dismiss();
            shareCardTo(file,null,null); });
        box.addView(more,lp(-1,-2,10));
        holder[0]=new AlertDialog.Builder(this).setTitle("分享我的小白名片")
            .setView(box).setNegativeButton("取消",null).show();
    }
    void shareCardTo(File file,String pkg,String label){
        try{
            Uri uri=FileShareProvider.uriFor(file);
            Intent i=new Intent(Intent.ACTION_SEND);
            i.setType("image/png");
            i.putExtra(Intent.EXTRA_STREAM,uri);
            i.putExtra(Intent.EXTRA_TEXT,cardShareText());
            i.putExtra(Intent.EXTRA_SUBJECT,"我的小白名片");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(pkg!=null){
                i.setPackage(pkg);
                try{ grantUriPermission(pkg,uri,Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch(Exception ignored){}
                startActivity(i);
            }else{
                startActivity(Intent.createChooser(i,"分享小白名片"));
            }
            store.addAudit("分享名片",label==null?"系统分享":"分享到"+label,"成功");
        }catch(android.content.ActivityNotFoundException e){
            toast((label==null?"没有可分享的应用":label+"打不开（可能没装或卓易通限制）")
                +"，试试「更多分享」");
        }catch(Exception e){
            toast("分享失败，稍后再试");
        }
    }
    // ===== v0.7.34 双向批准的技能分享 =====
    /** A 主动分享：选好友（备注名+尾号）→确认预览→跨网/局域网发出，B 批准才生效。 */
    void shareSkillDialog(final ClawHub.SkillItem si){
        java.util.List<Identity.Friend> friends=Identity.friends(store);
        if(friends.isEmpty()){
            toast("还没有好友。先在「互联 → 身份与好友互联」扫码加好友，再分享技能。");
            return;
        }
        String[] labels=new String[friends.size()];
        for(int i=0;i<friends.size();i++) labels[i]=friends.get(i).display();
        new AlertDialog.Builder(this)
            .setTitle("把技能「"+si.name+"」分享给谁？")
            .setItems(labels,(d,w)->{
                final Identity.Friend f=friends.get(w);
                LinearLayout form=new LinearLayout(this);
                form.setOrientation(LinearLayout.VERTICAL);
                form.setPadding(dp(20),dp(10),dp(20),dp(4));
                form.addView(tv("发给："+f.display()+"\n技能："+si.name+"（"+ClawHub.originLabel(si)+"）\n"
                    +si.desc+"\n\n技能包只含技能文本，不含 Key/私钥/记忆/配置；"
                    +"对方预览并批准后才会导入启用，不批准不生效。",14,TEXT,false));
                final EditText lanIp=input("同一 WiFi 局域网直发：对方地址（可空，空走跨网中继）",false);
                form.addView(lanIp,lp(-1,-2,10));
                final EditText lanCode=input("对方局域网配对码（局域网直发时填）",false);
                form.addView(lanCode,lp(-1,-2,8));
                new AlertDialog.Builder(this)
                    .setTitle("确认分享技能？")
                    .setView(form)
                    .setPositiveButton("确认发送",(d2,w2)->{
                        final String ip=lanIp.getText().toString().trim();
                        final String code=lanCode.getText().toString().trim();
                        io.execute(()->{
                            String r;
                            java.util.List<ClawHub.SkillItem> one=
                                java.util.Collections.singletonList(si);
                            if(!ip.isEmpty())
                                r=SkillShare.sendLan(this,store,f,ip,code,"skill_offer",
                                    SkillShare.offerBody(one,null));
                            else r=SkillShare.sendOffer(this,store,f,one,null);
                            final String fr=r;
                            runOnUiThread(()->toast(fr));
                        });
                    })
                    .setNegativeButton("取消",null).show();
            })
            .setNegativeButton("取消",null).show();
    }
    /** B 主动索取：请求发给 A，A 批准选技能发出后，B 还要再批准导入。 */
    void requestSkillDialog(final Identity.Friend f){
        confirm("向 "+f.display()+" 请求技能？",
            "会告诉对方：我想拥有你的小白的能力。对方批准并选好技能发来后，"
            +"你还要在「待批准区」预览批准，才能导入启用。对方不批准，你什么也拿不到。",
            ()->io.execute(()->{
                String r=SkillShare.sendRequest(this,store,f);
                runOnUiThread(()->toast(r));
            }));
    }
    /** A 收到索取：多选自己的本机技能批准分享，或拒绝。 */
    void approveRequestDialog(final SkillShare.Request req){
        java.util.List<ClawHub.SkillItem> mine=new java.util.ArrayList<>();
        for(ClawHub.SkillItem si:ClawHub.skills(store)) if(!si.builtin) mine.add(si);
        Identity.Friend target=null;
        for(Identity.Friend f:Identity.friends(store)) if(f.pub.equals(req.fromPub)) target=f;
        if(target==null){ toast("对方已不在好友列表里，先重新加好友。"); return; }
        final Identity.Friend to=target;
        if(mine.isEmpty()){
            toast("你还没有本机技能可分享。先在「设置 → 更新与自我进化」进化一个技能。");
            return;
        }
        String[] labels=new String[mine.size()];
        boolean[] checked=new boolean[mine.size()];
        for(int i=0;i<mine.size();i++){
            labels[i]=mine.get(i).name+"（"+ClawHub.originLabel(mine.get(i))+"）";
            checked[i]=true;
        }
        new AlertDialog.Builder(this)
            .setTitle("分享哪些技能给 "+to.display()+"？")
            .setMultiChoiceItems(labels,checked,(d,w,isChecked)->checked[w]=isChecked)
            .setPositiveButton("批准分享",(d,w)->{
                java.util.List<ClawHub.SkillItem> sel=new java.util.ArrayList<>();
                for(int i=0;i<mine.size();i++) if(checked[i]) sel.add(mine.get(i));
                if(sel.isEmpty()){ toast("至少选一个技能，或点拒绝。"); return; }
                confirm("确认分享给 "+to.display()+"？",
                    "分享 "+sel.size()+" 个技能（只含技能文本，不含 Key/私钥/记忆/配置）。"
                    +"对方预览批准后才导入启用。",
                    ()->io.execute(()->{
                        String r=SkillShare.sendOffer(this,store,to,sel,req.id);
                        SkillShare.consumeRequest(store,req.id,to.display(),sel.size());
                        runOnUiThread(()->{ toast(r); showIdentityConnect(); });
                    }));
            })
            .setNegativeButton("拒绝",(d,w)->{
                toast(SkillShare.rejectRequest(store,req.id));
                showIdentityConnect();
            }).show();
    }
    /** 待批准区：收到的技能分享（预览+批准/拒绝）与技能请求（选技能批准/拒绝）。 */
    void skillPendingSection(LinearLayout col){
        java.util.List<SkillShare.Offer> offers=SkillShare.offers(store);
        java.util.List<SkillShare.Request> reqs=SkillShare.requests(store);
        col.addView(tv("技能分享待批准区（双批准）",17,TEXT,true),lp(-1,-2,24));
        col.addView(tv("好友分享来的技能、好友向你索取技能的请求都先停在这里，"
            +"你批准了才生效；不批准，你的小白和对方都不会有任何变化。",13,SUB,false),lp(-1,-2,6));
        if(offers.isEmpty()&&reqs.isEmpty()){
            col.addView(tv("现在没有待批准的技能分享或请求。",14,SUB,false),lp(-1,-2,8));
            return;
        }
        for(final SkillShare.Offer of:offers){
            LinearLayout card=subCard(col);
            card.addView(tv("📩 "+of.fromLabel+" 分享了 "+of.skills.size()+" 个技能给你",
                15,TEXT,true));
            for(ClawHub.SkillItem s:of.skills){
                String body=s.body==null?"":s.body.trim();
                card.addView(tv("· "+s.name+"："+s.desc
                    +(body.isEmpty()?"":"\n"+body.substring(0,Math.min(300,body.length()))
                        +(body.length()>300?"…":"")),13,SUB,false),lp(-1,-2,8));
            }
            Button ok=btn("批准导入并启用（来自 "+of.fromLabel+"）",PRIMARY,ON_PRIMARY);
            ok.setOnClickListener(v->confirm("批准导入这些技能？",
                "导入后标注「来自好友 "+of.fromLabel+"」并启用，之后可逐个停用或删除。",
                ()->{ toast(SkillShare.approveOffer(store,of.id)); showIdentityConnect(); }));
            card.addView(ok,lp(-1,-2,10));
            Button no=btn("拒绝，丢弃这份分享",CARD,0xFFE5484D);
            no.setOnClickListener(v->{ toast(SkillShare.rejectOffer(store,of.id));
                showIdentityConnect(); });
            card.addView(no,lp(-1,-2,10));
        }
        for(final SkillShare.Request req:reqs){
            LinearLayout card=subCard(col);
            card.addView(tv("🙋 "+req.fromLabel+" 想拥有你的小白的能力",15,TEXT,true));
            card.addView(tv((req.note==null||req.note.isEmpty()
                ?"请求你分享技能。":req.note)
                +"\n你批准并选好技能发过去后，对方还要再批准导入；你不批准，对方什么也拿不到。",
                13,SUB,false),lp(-1,-2,8));
            Button ok=btn("选择技能批准分享给 "+req.fromLabel,PRIMARY,ON_PRIMARY);
            ok.setOnClickListener(v->approveRequestDialog(req));
            card.addView(ok,lp(-1,-2,10));
            Button no=btn("拒绝这个请求",CARD,0xFFE5484D);
            no.setOnClickListener(v->{ toast(SkillShare.rejectRequest(store,req.id));
                showIdentityConnect(); });
            card.addView(no,lp(-1,-2,10));
        }
    }
    /** v0.7.30 身份与互联整合进底部「小白互联功能」页（主人指令），设置里不再重复。 */
    void showIdentityConnect(){
        inSettingsSub=false;
        LinearLayout col=new LinearLayout(this);
        identitySection(col);
        setPage("connect",shell("身份与好友互联",page(col),"connect"));
    }
    void identitySection(LinearLayout col){
        LinearLayout card=subCard(foldSection(col,"我的名片",false));
        card.addView(tv(Identity.myName(store)+"  ·  "+Identity.myId(store)+" "+Identity.tail(Identity.pubHex(store)),17,TEXT,true));
        card.addView(tv("形象："+XiaobaiView.skinLabel(XiaobaiView.skin(this))+"（换形象在设置→外观，名片会带上）",13,SUB,false),lp(-1,-2,6));
        ImageView qr=new ImageView(this);
        qr.setImageBitmap(qrBitmap(Identity.cardPayload(this,store),dp(220)));
        LinearLayout.LayoutParams qlp=new LinearLayout.LayoutParams(dp(220),dp(220));
        qlp.gravity=Gravity.CENTER_HORIZONTAL; qlp.topMargin=dp(10);
        card.addView(qr,qlp);
        card.addView(tv("让对方小白扫这个码加你。码里只有公钥+昵称+形象+中继地址，没有私钥、没有手机号。",13,SUB,false),lp(-1,-2,8));
        Button shareCard=btn("分享名片给微信 / QQ 好友",PRIMARY,ON_PRIMARY);
        shareCard.setOnClickListener(v->shareCardDialog());
        card.addView(shareCard,lp(-1,-2,12));
        EditText nameIn=input("给自己的小白起名，如「主人的小白」",false);
        nameIn.setText(Identity.myName(store));
        card.addView(nameIn,lp(-1,-2,10));
        Button saveName=btn("保存名字（随名片带给对方）",CARD,TEXT);
        saveName.setOnClickListener(v->{ Identity.setMyName(store,nameIn.getText().toString());
            toast("名字保存好啦"); showIdentityConnect(); });
        card.addView(saveName,lp(-1,-2,10));
        Button scan=btn("扫一扫加好友",PRIMARY,ON_PRIMARY);
        scan.setOnClickListener(v->{
            if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.CAMERA)
                    !=PackageManager.PERMISSION_GRANTED){
                requestPermissions(new String[]{Manifest.permission.CAMERA},728);
                toast("先允许相机权限，再点扫一扫"); return;
            }
            startActivityForResult(new Intent(this,ScanActivity.class),7281);
        });
        col.addView(scan,lp(-1,-2,16));

        skillPendingSection(col);
        broadcastHistorySection(col);

        col.addView(tv("好友",17,TEXT,true),lp(-1,-2,24));
        List<Identity.Friend> friends=Identity.friends(store);
        if(friends.isEmpty())
            col.addView(tv("还没有好友。扫对方的码，或让对方扫你的码。",14,SUB,false),lp(-1,-2,8));
        for(final Identity.Friend f:friends){
            LinearLayout fc=subCard(col);
            LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
            ImageView av=new ImageView(this);
            av.setImageBitmap(Identity.friendAvatar(this,f,dp(52)));
            head.addView(av,new LinearLayout.LayoutParams(dp(52),dp(52)));
            // v0.7.38 平时只显示头像+备注名，点头像/行才展开菜单
            String remarkName=(f.remark!=null&&!f.remark.trim().isEmpty())?f.remark.trim():f.name;
            TextView ft=tv(remarkName,16,TEXT,true);
            LinearLayout.LayoutParams flp=new LinearLayout.LayoutParams(0,-2,1); flp.leftMargin=dp(12);
            head.addView(ft,flp);
            TextView chev=tv("›",20,SUB,false);
            head.addView(chev);
            head.setClickable(true); head.setFocusable(true);
            head.setMinimumHeight(dp(64));
            av.setClickable(false); ft.setClickable(false); chev.setClickable(false);
            fc.addView(head);
            LinearLayout menu=new LinearLayout(this); menu.setOrientation(LinearLayout.VERTICAL);
            menu.setVisibility(View.GONE);
            menu.addView(tv(XiaobaiView.skinLabel(f.skin)+" · 昵称 "+f.name+" · "+Identity.tail(f.pub),13,SUB,false),lp(-1,-2,10));
            // v0.7.41 修复：菜单必须加入好友卡片，否则点头像展开了也看不见
            fc.addView(menu);
            View.OnClickListener toggle=v->{
                boolean open=menu.getVisibility()!=View.VISIBLE;
                menu.setVisibility(open?View.VISIBLE:View.GONE);
                chev.setText(open?"⌄":"›");
                menu.requestLayout(); fc.requestLayout();
            };
            head.setOnClickListener(toggle);
            av.setOnClickListener(toggle);
            ft.setOnClickListener(toggle);
            EditText remark=input("备注名，如「老张的小白」",false);
            remark.setText(f.remark==null?"":f.remark);
            menu.addView(remark,lp(-1,-2,10));
            Button saveRemark=btn("保存备注名",CARD,TEXT);
            saveRemark.setOnClickListener(v->{ Identity.setRemark(store,f.pub,remark.getText().toString());
                toast("备注保存好啦"); showIdentityConnect(); });
            menu.addView(saveRemark,lp(-1,-2,10));
            EditText msg=input("要发的话 / 请对方办的事",false);
            menu.addView(msg,lp(-1,-2,10));
            Button sendMsg=btn("发消息",CARD,TEXT);
            sendMsg.setOnClickListener(v->{
                String text=msg.getText().toString().trim();
                if(text.isEmpty()){ toast("先写要发的话"); return; }
                confirm("发给："+f.display()+"？","内容："+text,()->
                    io.execute(()->{ String r=Relay.send(this,store,f,"msg",text);
                        runOnUiThread(()->toast(r)); }));
            });
            menu.addView(sendMsg,lp(-1,-2,10));
            Button sendTask=btn("请办事（对方批准后执行）",CARD,TEXT);
            sendTask.setOnClickListener(v->{
                String text=msg.getText().toString().trim();
                if(text.isEmpty()){ toast("先写要办的事"); return; }
                confirm("发给："+f.display()+"？","请对方办："+text,()->
                    io.execute(()->{ String r=Relay.send(this,store,f,"task",text);
                        runOnUiThread(()->toast(r)); }));
            });
            menu.addView(sendTask,lp(-1,-2,10));
            Button sendFile=btn("发文件（最近生成的，256KB内）",CARD,TEXT);
            sendFile.setOnClickListener(v->{
                File dir=new File(getFilesDir(),"files");
                File[] fs=dir.listFiles(); File latest=null;
                if(fs!=null) for(File x:fs) if(x.isFile()&&!x.getName().endsWith(".part")
                        &&(latest==null||x.lastModified()>latest.lastModified())) latest=x;
                if(latest==null){ toast("还没有生成过文件，先让小白生成一个"); return; }
                final File lf=latest;
                confirm("发给："+f.display()+"？","文件："+lf.getName()+"（"+Math.max(1,lf.length()/1024)+"KB）",()->
                    io.execute(()->{ String r=Relay.sendFile(this,store,f,lf);
                        runOnUiThread(()->toast(r)); }));
            });
            menu.addView(sendFile,lp(-1,-2,10));
            Button reqSkill=btn("请求技能",CARD,TEXT);
            reqSkill.setOnClickListener(v->requestSkillDialog(f));
            menu.addView(reqSkill,lp(-1,-2,10));
            Button del=btn("删除好友",CARD,0xFFE5484D);
            del.setOnClickListener(v->confirm("删除好友？",f.display(),()->{
                Identity.removeFriend(store,f.pub); showIdentityConnect(); }));
            menu.addView(del,lp(-1,-2,10));
        }

        LinearLayout crossFold=foldSection(col,"跨网互联",false);
        crossFold.addView(tv("消息经免费公共 MQTT 中继转发并签名验真；公共中继无 SLA，可能延迟/丢消息，正文对中继可见（未加密），大文件和敏感内容用局域网互联。当前中继："+Identity.relay(store),14,SUB,false),lp(-1,-2,6));
        Button relayOn=btn("开启跨网互联",CARD,TEXT);
        relayOn.setOnClickListener(v->toast(Relay.startListen(this,store)));
        crossFold.addView(relayOn,lp(-1,-2,10));
        Button relayOff=btn("关闭跨网互联",CARD,TEXT);
        relayOff.setOnClickListener(v->toast(Relay.stopListen(store)));
        crossFold.addView(relayOff,lp(-1,-2,10));
        // v0.7.50 好友请求审批（队列，批准即回加）
        {
            String pf=store.prefs.getString("relay_pending_friends","");
            if(pf.isEmpty()) pf=store.prefs.getString("relay_pending_friend","");
            if(!pf.isEmpty()){
                String[] reqs=pf.split("\n");
                crossFold.addView(tv("待批准的好友请求（"+reqs.length+"条）：",14,TEXT,true),lp(-1,-2,10));
                for(String req:reqs){
                    if(req.trim().isEmpty()) continue;
                    String fromPub="",fromName="小白";
                    try{ org.json.JSONObject o=new org.json.JSONObject(req);
                        fromPub=JsonText.str(o,"from"); fromName=JsonText.str(o,"name","小白"); }catch(Exception ignored){}
                    final String fp=fromPub, fn=fromName, rq=req;
                    crossFold.addView(tv(fn+" "+Identity.tail(fp)+" 想加你为好友",14,TEXT,false),lp(-1,-2,6));
                    Button okF=btn("批准加好友",PRIMARY,ON_PRIMARY);
                    okF.setOnClickListener(v->{
                        Identity.Friend nf=new Identity.Friend();
                        nf.pub=fp; nf.name=fn; nf.skin="xiaopang"; nf.relay=Identity.relay(store); nf.remark="";
                        nf.color=Identity.RING_COLORS[Math.abs(Identity.fingerprint(fp).hashCode())%Identity.RING_COLORS.length];
                        String msg=Identity.addFriend(store,nf,"");
                        String cur=store.prefs.getString("relay_pending_friends","");
                        store.prefs.edit().putString("relay_pending_friends",cur.replace(rq,"").replaceAll("\n+","\n").trim())
                            .remove("relay_pending_friend").apply();
                        toast(msg); showIdentityConnect();
                    });
                    crossFold.addView(okF,lp(-1,-2,6));
                    Button noF=btn("拒绝",CARD,TEXT);
                    noF.setOnClickListener(v->{
                        String cur=store.prefs.getString("relay_pending_friends","");
                        store.prefs.edit().putString("relay_pending_friends",cur.replace(rq,"").replaceAll("\n+","\n").trim())
                            .remove("relay_pending_friend").apply();
                        showIdentityConnect();
                    });
                    crossFold.addView(noF,lp(-1,-2,10));
                }
            }
        }
        String pending=store.prefs.getString("relay_pending_task","");
        if(!pending.isEmpty()){
            crossFold.addView(tv("待批准的远程任务：\n"+pending,14,TEXT,false),lp(-1,-2,10));
            Button approve=btn("批准执行这个任务",PRIMARY,ON_PRIMARY);
            crossFold.addView(tv("批准前须知：远程任务不能触发自我进化——对方不能给你的小白加技能、"
                +"改记忆或配置，这类动作只能由你当面指令。",13,SUB,false),lp(-1,-2,6));
            approve.setOnClickListener(v->{
                String[] parts=pending.split("\n",2);
                String task=parts.length>1?parts[1]:pending;
                store.prefs.edit().remove("relay_pending_task").apply();
                // v0.7.33 隔离：进化类远程任务直接拒绝，不进执行
                if(task.matches("(?s).*(给自己加个技能|自我进化|导入技能|skill_manage|import_skill).*")){
                    store.addAudit("远程任务隔离","拒绝进化类远程任务",task.length()>60?task.substring(0,60):task);
                    toast("已拒绝：自我进化只能由你当面指令，好友的远程任务不能给你的小白加技能。");
                    showIdentityConnect(); return;
                }
                io.execute(()->{
                    String r;
                    Tools.remoteTaskMode=true;
                    try{
                        Tools.Call c=Tools.parseCall(task);
                        r=c!=null?Tools.execute(this,store,c)
                            :AgentPlus.subAgents(this,store,task);
                    }catch(Exception e){ r="执行失败："+e.getMessage(); }
                    finally{ Tools.remoteTaskMode=false; }
                    final String fr=r;
                    store.addAudit("远程任务","已批准执行","完成");
                    store.addMainChatMessage("远程任务已执行："+fr);
                    runOnUiThread(()->{ toast(fr.length()>80?fr.substring(0,80)+"…":fr); showIdentityConnect(); });
                });
            });
            crossFold.addView(approve,lp(-1,-2,10));
            Button reject=btn("拒绝这个任务",CARD,TEXT);
            reject.setOnClickListener(v->{ store.prefs.edit().remove("relay_pending_task").apply();
                store.addAudit("远程任务","已拒绝","完成"); showIdentityConnect(); });
            crossFold.addView(reject,lp(-1,-2,10));
        }
        crossFold.addView(tv(Relay.inbox(store),13,SUB,false),lp(-1,-2,10));

        LinearLayout backupFold=foldSection(col,"备份与恢复",false);
        backupFold.addView(tv("备份含模型 Key、记忆、好友、身份私钥和仅本机的进化技能，仅供自己恢复。"
            +"私钥丢了这个小白的身份就没了，备份文件请自己保管好，不要发给别人；"
            +"导入别人的备份时，带来的技能默认不启用，逐个确认后才开。",13,SUB,false),lp(-1,-2,6));
        Button expBk=btn("导出备份文件",CARD,TEXT);
        expBk.setOnClickListener(v->confirm("导出备份？",
            "备份文件含模型 Key 和身份私钥，谁拿到谁就能冒充你的小白。只存自己手里，不要发给别人。",
            ()->exportBackup()));
        backupFold.addView(expBk,lp(-1,-2,10));
        EditText impIn=input("导入备份：把备份文件内容粘贴到这里",true);
        backupFold.addView(impIn,lp(-1,-2,10));
        Button impBk=btn("导入备份恢复",CARD,TEXT);
        impBk.setOnClickListener(v->{
            String t=impIn.getText().toString().trim();
            if(t.isEmpty()){ toast("先粘贴备份文件内容"); return; }
            boolean foreign=Backup.isForeign(store,t);
            int sk=Backup.skillsInBackup(t);
            confirm("导入备份？","会用备份覆盖当前 Key、记忆、好友和身份。"
                +(foreign?"\n\n⚠️ 这份备份看起来是别人的小白的"
                    +(sk>0?"，里面带 "+sk+" 个对方的技能":"")
                    +"。导入后这些技能默认全部不启用，你逐个确认后才开，不会悄悄改变你的小白。":"")
                +"\n确定恢复？",()->{
                try{
                    int n=Backup.importText(store,t);
                    int off=foreign?ClawHub.disableAllCustomSkills(store):0;
                    store.addAudit("备份恢复","导入 "+n+" 项"+(foreign?"（他人备份，技能已默认停用 "+off+" 个）":""),"完成");
                    toast("已恢复 "+n+" 项，重启小白后全部生效"
                        +(off>0?"；带来的 "+off+" 个技能默认未启用，在「更新与自我进化」里逐个确认再开":""));
                    showIdentityConnect();
                }catch(Exception e){ toast("导入失败："+e.getMessage()); }
            });
        });
        backupFold.addView(impBk,lp(-1,-2,12));
        LinearLayout lanFold=foldSection(col,"局域网互联（同一 WiFi）",false);
        lanFold.addView(tv("同一 WiFi 下小白之间/与电脑版互发消息、传文件、共享任务，配对码确认。本机地址："+AgentPlus.localIp()+":"+AgentPlus.LAN_PORT+"，配对码："+AgentPlus.pairCode(store),14,SUB,false),lp(-1,-2,6));
        Button lanOn=btn("开启局域网互联",CARD,TEXT);
        lanOn.setOnClickListener(v->toast(AgentPlus.startLan(this,store)));
        lanFold.addView(lanOn,lp(-1,-2,10));
        Button lanOff=btn("关闭局域网互联",CARD,TEXT);
        lanOff.setOnClickListener(v->toast(AgentPlus.stopLan(store)));
        lanFold.addView(lanOff,lp(-1,-2,10));
        final TextView lanResult=tv("",13,SUB,false);
        Button lanFind=btn("发现同网小白",CARD,TEXT);
        lanFind.setOnClickListener(v->{ lanFind.setEnabled(false); lanFind.setText("正在发现…");
            io.execute(()->{ String r=AgentPlus.lanDiscover();
                runOnUiThread(()->{ lanFind.setEnabled(true); lanFind.setText("发现同网小白");
                    lanResult.setText(r); }); }); });
        lanFold.addView(lanFind,lp(-1,-2,10));
        lanFold.addView(lanResult,lp(-1,-2,10));
        EditText peerIp=input("对方地址，如 192.168.1.20",false);
        lanFold.addView(peerIp,lp(-1,-2,10));
        EditText peerCode=input("对方配对码（6位）",false);
        lanFold.addView(peerCode,lp(-1,-2,10));
        EditText peerMsg=input("要发的话 / 共享任务",false);
        lanFold.addView(peerMsg,lp(-1,-2,10));
        Button lanSend=btn("发送到对方小白（发送前请确认）",PRIMARY,ON_PRIMARY);
        lanSend.setOnClickListener(v->{
            String msg=peerMsg.getText().toString().trim();
            if(msg.isEmpty()){ toast("先写要发的话"); return; }
            confirm("发送到对方小白？","地址 "+peerIp.getText().toString().trim()+"\n内容："+msg,()->
                io.execute(()->{ String r=AgentPlus.lanSend(peerIp.getText().toString(),
                    peerCode.getText().toString().trim(),msg);
                    runOnUiThread(()->{ lanResult.setText(r); toast(r); }); }));
        });
        lanFold.addView(lanSend,lp(-1,-2,12));
        lanFold.addView(tv(AgentPlus.lanInbox(store),13,SUB,false),lp(-1,-2,10));
    }
    /** v0.7.31 官网扫描状态一行：上次扫描时间 + 官网最新版本。 */
    String siteScanStatusText(){
        long last=store.prefs.getLong("site_scan_last",0);
        String latest=store.prefs.getString("site_latest","");
        String when=last==0?"还没扫描过"
            :new java.text.SimpleDateFormat("MM月dd日 HH:mm",java.util.Locale.CHINA)
                .format(new java.util.Date(last));
        return "上次扫描："+when+"；官网最新："+(latest.isEmpty()?"未知":"v"+latest)
            +"；当前已装：v"+Updater.CURRENT+"。";
    }
    /** v0.7.44 发现官网新版：更新提醒直接发到主聊天带去更新按钮，不弹窗、不下方蹦字。 */
    void showSiteUpdateBanner(Updater.Info site){
        store.prefs.edit().putString("site_reminded_version",site.tag).apply();
        ReminderReceiver.remind(this,"小白有新版 v"+site.tag,
            "点开小白在主聊天里更新。",
            "主人，小白有新版 v"+site.tag+"（你装的是 v"+Updater.CURRENT+"）。"
            +(site.notes==null||site.notes.isEmpty()?"":"\n\n"+site.notes)
            +"\n\n点下面的「去更新」就能下载更新，下载后系统安装界面需要你点确认。\n[[UPDATE:"+site.tag+"]]");
    }
    /** v0.7.31 从官网链接下载更新；官网链接失败兜底 GitHub Release；预检后拉起安装。 */
    void startSiteUpdate(Updater.Info site){
        toast("开始下载小白 v"+site.tag+"…");
        io.execute(()->{
            try{
                File apk;
                try{
                    apk=Updater.download(this,site,(pct,msg)->
                        runOnUiThread(()->toast(msg)));
                }catch(Exception e1){
                    Updater.Info gh=Updater.check();
                    if(gh.url==null||gh.url.isEmpty()) throw e1;
                    apk=Updater.download(this,gh,(pct,msg)->
                        runOnUiThread(()->toast(msg)));
                }
                final File apkF=apk;
                String sha=Updater.sha256(apkF);
                store.addAudit("官网更新","下载 v"+site.tag,"SHA256 "+sha.substring(0,16)+"…");
                String block=Updater.precheck(this,apkF);
                runOnUiThread(()->{
                    if(block!=null){
                        confirm("不能直接覆盖安装",block
                            +"\n\n点确定先导出备份文件（保管好，含 Key 和身份私钥），"
                            +"导出后请卸载旧版再装新版，装好在「互联 → 身份与好友互联」导入备份。",
                            ()->exportBackup());
                        return;
                    }
                    toast("下载完成，签名一致，可以覆盖安装。正在打开系统安装界面，请点确认。");
                    Updater.install(this,apkF);
                });
            }catch(Exception e){
                runOnUiThread(()->toast("更新失败："+e.getMessage()));
            }
        });
    }
    /** v0.7.30 更新与自我进化移到设置二级菜单（主人指令）。 */
    void showUpdateEvolve(){
        inSettingsSub=true;
        LinearLayout col=new LinearLayout(this);

        col.addView(tv("自主更新与自我进化",17,TEXT,true),lp(-1,-2,24));
        col.addView(tv("当前版本 v"+Updater.CURRENT+"。",14,SUB,false),lp(-1,-2,6));
        CheckBox autoUp=new CheckBox(this);
        autoUp.setText("启动时自动检查更新"); autoUp.setTextColor(TEXT); autoUp.setTextSize(15);
        autoUp.setChecked(store.prefs.getBoolean("auto_update_check",true));
        autoUp.setOnCheckedChangeListener((b,checked)->
            store.prefs.edit().putBoolean("auto_update_check",checked).apply());
        col.addView(autoUp,lp(-1,-2,10));
        final TextView upStatus=tv("",13,SUB,false);
        Button checkUp=btn("检查更新",CARD,TEXT);
        checkUp.setOnClickListener(v->{ checkUp.setEnabled(false); upStatus.setText("正在查最新版…");
            io.execute(()->{
                try{
                    Updater.Info info=Updater.check();
                    runOnUiThread(()->{ checkUp.setEnabled(true);
                        if(!info.newer){ upStatus.setText("已经是最新版 v"+Updater.CURRENT+"（线上最新 v"+info.tag+"）。"); return; }
                        upStatus.setText("有新版 v"+info.tag+"（"+(info.size/1048576)+"MB）\n"
                            +(info.notes==null?"":info.notes.substring(0,Math.min(500,info.notes.length()))));
                        confirm("下载并更新到 v"+info.tag+"？",
                            "安装包 "+info.name+"（"+(info.size/1048576)+"MB）。下载后拉起系统安装界面，需要你点确认（安卓不允许静默安装）。",
                            ()->io.execute(()->{
                                try{
                                    File apk=Updater.download(this,info,(pct,msg)->
                                        runOnUiThread(()->upStatus.setText(msg)));
                                    String sha=Updater.sha256(apk);
                                    store.addAudit("自主更新","下载 v"+info.tag,"SHA256 "+sha.substring(0,16)+"…");
                                    String block=Updater.precheck(this,apk);
                                    runOnUiThread(()->{
                                        if(block!=null){
                                            upStatus.setText("下载完成，SHA256："+sha+"\n"+block);
                                            confirm("不能直接覆盖安装",block
                                                +"\n\n点确定先导出备份文件（保管好，含 Key 和身份私钥），"
                                                +"导出后请卸载旧版再装新版，装好在「互联 → 身份与好友互联」导入备份。",
                                                ()->exportBackup());
                                            return;
                                        }
                                        upStatus.setText("下载完成，SHA256："+sha
                                            +"\n签名与已装版一致，可以覆盖安装。正在打开系统安装界面，请点确认。");
                                        Updater.install(this,apk); });
                                }catch(Exception e){
                                    runOnUiThread(()->upStatus.setText("更新失败："+e.getMessage()));
                                }
                            }));
                    });
                }catch(Exception e){
                    runOnUiThread(()->{ checkUp.setEnabled(true); upStatus.setText(e.getMessage()); });
                }
            }); });
        col.addView(checkUp,lp(-1,-2,10));
        col.addView(upStatus,lp(-1,-2,10));
        // v0.7.31 官网扫描区：开关/上次扫描/官网最新/手动扫描
        LinearLayout siteFold=foldSection(col,"官网扫描更新",false);
        siteFold.addView(tv("小白自己去官网看最新安装包，官网版本比已装的新才提醒你更新；"
            +"只看官网页面不下包，确认更新才下载。也可以说「检查官网更新」。",13,SUB,false),lp(-1,-2,6));
        CheckBox siteScan=new CheckBox(this);
        siteScan.setText("每天自动扫描官网（启动时）"); siteScan.setTextColor(TEXT); siteScan.setTextSize(15);
        siteScan.setChecked(store.prefs.getBoolean("site_scan_on",true));
        siteScan.setOnCheckedChangeListener((b,checked)->
            store.prefs.edit().putBoolean("site_scan_on",checked).apply());
        siteFold.addView(siteScan,lp(-1,-2,8));
        final TextView siteStatus=tv(siteScanStatusText(),13,SUB,false);
        Button scanSiteBtn=btn("扫描官网",CARD,TEXT);
        scanSiteBtn.setOnClickListener(v->{ scanSiteBtn.setEnabled(false);
            siteStatus.setText("正在扫描官网…");
            io.execute(()->{
                try{
                    Updater.Info site=Updater.scanSite();
                    store.prefs.edit().putLong("site_scan_last",System.currentTimeMillis())
                        .putString("site_latest",site==null?"":site.tag).apply();
                    runOnUiThread(()->{ scanSiteBtn.setEnabled(true);
                        if(site==null){ siteStatus.setText("这次没扫到官网安装包信息（没网或页面改版），稍后再试。\n"+siteScanStatusText()); return; }
                        if(!site.newer){ siteStatus.setText("官网最新 v"+site.tag+"，你装的是 v"+Updater.CURRENT+"，已经是最新，不用更新。\n"+siteScanStatusText()); return; }
                        siteStatus.setText("官网有新版 v"+site.tag+"（当前 v"+Updater.CURRENT+"），更新提醒已发到主聊天，点消息下面的「去更新」即可。");
                        showSiteUpdateBanner(site);
                    });
                }catch(Exception e){
                    runOnUiThread(()->{ scanSiteBtn.setEnabled(true);
                        siteStatus.setText("扫描官网失败（"+e.getMessage()+"），检查网络后重试。"); });
                }
            }); });
        siteFold.addView(scanSiteBtn,lp(-1,-2,10));
        siteFold.addView(siteStatus,lp(-1,-2,10));
        LinearLayout evoFold=foldSection(col,"自我进化（仅本机）",false);
        evoFold.addView(tv("自我进化只改变你自己的小白，存在这台手机上，不会自动影响其他用户，也不会上传。"
            +"好友的远程任务不能触发进化；分享名片、发文件、共享任务都不携带进化技能。"
            +"进化只能由你当面指令（在下面输入，或说「给自己加个技能：…」）。"
            +"想把技能分享给好友、或想要好友的技能，走双批准：你在技能清单点「分享」，"
            +"对方预览批准才导入；好友向你索取，你批准选技能才发出，对方还要再批准导入。"
            +"也可以说「我要老张的小白的技能」向好友索取。",13,SUB,false),lp(-1,-2,6));
        EditText skillIn=input("给自己加个技能：比如「每天提醒我喝水」",false);
        evoFold.addView(skillIn,lp(-1,-2,10));
        Button evolve=btn("自我进化：生成并启用这个技能",CARD,TEXT);
        evolve.setOnClickListener(v->{
            String want=skillIn.getText().toString().trim();
            if(want.isEmpty()){ toast("先写想加什么技能"); return; }
            toast(evolveSkill(want)); });
        evoFold.addView(evolve,lp(-1,-2,12));
        // 本机技能逐个停用/启用/删除（回滚），审计日志保留
        java.util.List<ClawHub.SkillItem> mine=new java.util.ArrayList<>();
        for(ClawHub.SkillItem si:ClawHub.skills(store)) if(!si.builtin) mine.add(si);
        evoFold.addView(tv("我的本机技能（仅本机，"+mine.size()+" 个）",15,TEXT,true),lp(-1,-2,16));
        if(mine.isEmpty())
            evoFold.addView(tv("还没有进化/导入的技能。在上面输入一句话，或说「给自己加个技能：…」。",13,SUB,false),lp(-1,-2,6));
        for(final ClawHub.SkillItem si:mine){
            evoFold.addView(tv((si.enabled?"✅ ":"⏸️ ")+si.name
                +"（"+ClawHub.originLabel(si)+"）"
                +"\n"+si.desc,13,TEXT,false),lp(-1,-2,8));
            Button shareSk=btn("分享「"+si.name+"」给好友（对方批准才生效）",CARD,TEXT);
            shareSk.setOnClickListener(v->shareSkillDialog(si));
            evoFold.addView(shareSk,lp(-1,-2,6));
            Button tg=btn(si.enabled?"停用「"+si.name+"」":"启用「"+si.name+"」",CARD,TEXT);
            tg.setOnClickListener(v->{ toast(ClawHub.setSkillEnabled(store,si.name,!si.enabled));
                showUpdateEvolve(); });
            evoFold.addView(tg,lp(-1,-2,6));
            Button del=btn("删除「"+si.name+"」",CARD,0xFFE5484D);
            del.setOnClickListener(v->confirm("删除技能？","「"+si.name+"」会从这台手机上删掉，可重新进化生成。",
                ()->{ toast(ClawHub.deleteSkill(store,si.name)); showUpdateEvolve(); }));
            evoFold.addView(del,lp(-1,-2,10));
        }
        setPage("settings",settingsShell("更新与自我进化",col,false));
    }
    void showAnnouncement(){
        inSettingsSub=true;
        LinearLayout col=new LinearLayout(this);
        broadcastSettingsSection(col);
        setPage("settings",settingsShell("官方公告",col,false));
    }
    /** v0.7.36 管理员页：仅导入官方群发私钥后有入口（按钮在官方群发旁），
     *  未导入完全不显示；这里再守一道，没私钥直接不打开。 */
    void showAdmin(){
        if(!Broadcast.hasKey(store)){ toast("这台小白没有导入官方群发私钥，没有管理员页。"); return; }
        inSettingsSub=true;
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("管理员",17,TEXT,true),lp(-1,-2,24));
        col.addView(tv("这个页面只有导入了官方群发私钥的小白能看到，普通用户看不到入口。"
            +"下面两组数据实时拉取，拉不到会如实显示失败，不会编数字。",13,SUB,false),lp(-1,-2,6));
        // 官网下载量（GitHub Release 真实计数）
        col.addView(tv("官网下载量",15,TEXT,true),lp(-1,-2,20));
        final TextView dlStatus=tv("正在拉取 GitHub Release 下载计数…",14,TEXT,false);
        col.addView(dlStatus,lp(-1,-2,8));
        final String[] dlGood={""};
        Button dlRefresh=btn("刷新下载量",CARD,TEXT);
        Runnable loadDownloads=()->{
            dlRefresh.setEnabled(false);
            if(dlGood[0].isEmpty()) dlStatus.setText("正在拉取 GitHub Release 下载计数…");
            io.execute(()->{
                try{
                    AdminStats.Downloads d=AdminStats.fetchDownloads(store);
                    dlGood[0]=d.text();
                    runOnUiThread(()->{ dlRefresh.setEnabled(true); dlStatus.setText(dlGood[0]); });
                }catch(Exception e){
                    runOnUiThread(()->{ dlRefresh.setEnabled(true);
                        dlStatus.setText((dlGood[0].isEmpty()?"":dlGood[0]+"\n\n")
                            +"刷新失败："+e.getMessage()
                            +"\n数据更新时间："+AdminStats.timeText(System.currentTimeMillis())
                            +"（本次刷新时间）"
                            +"\n来源：GitHub Release 资产下载计数 API"); });
                }
            });
        };
        dlRefresh.setOnClickListener(v->loadDownloads.run());
        col.addView(dlRefresh,lp(-1,-2,10));
        // 小白用户数量（匿名报到估算，口径见 AdminStats.Users.text）
        LinearLayout userFold=foldSection(col,"小白用户数量（近 30 天活跃）",false);
        userFold.addView(tv("口径：每台机器首次启动自动匿名报到（无开关、无用户按钮），"
            +"同一机器标识只计一次，周期心跳同标识去重；重装/清数据生成新标识会多计，"
            +"详见下方估算误差。",13,SUB,false),lp(-1,-2,6));
        final TextView userStatus=tv(AdminStats.localUsers(store).text()
            +"\n\n正在向公共中继收集最新心跳（约 9 秒）…",14,TEXT,false);
        userFold.addView(userStatus,lp(-1,-2,8));
        Button userRefresh=btn("刷新用户数量",CARD,TEXT);
        Runnable loadUsers=()->{
            userRefresh.setEnabled(false);
            io.execute(()->{
                AdminStats.Users u=AdminStats.collectUsers(store);
                runOnUiThread(()->{ userRefresh.setEnabled(true);
                    userStatus.setText(u.text()); });
            });
        };
        userRefresh.setOnClickListener(v->{
            userStatus.setText(AdminStats.localUsers(store).text()
                +"\n\n正在向公共中继收集最新心跳（约 9 秒）…");
            loadUsers.run(); });
        userFold.addView(userRefresh,lp(-1,-2,10));
        Button backBtn=btn("返回设置",CARD,TEXT);
        backBtn.setOnClickListener(v->showSettings());
        LinearLayout.LayoutParams backLp=lp(-1,-2,16); backLp.bottomMargin=dp(8);
        col.addView(backBtn,backLp);
        setPage("settings",settingsShell("管理员",col,false));
        loadDownloads.run();
        loadUsers.run();
    }
    /** v0.7.35 官方公告：接收开关（默认开）+ 群发入口（导入私钥才解锁，防冒充靠签名验真）。 */
    void broadcastSettingsSection(LinearLayout col){
        col.addView(tv("官方公告",15,TEXT,true),lp(-1,-2,24));
        col.addView(tv("小白作者可群发官方公告（如新版本介绍）给所有用户。公告带官方签名，"
            +"你的小白只认官方公钥验签，冒充的公告会被直接丢弃。群发只发公告，"
            +"不收集你的信息。公共中继无保障，公告可能延迟；重要更新还有官网扫描提醒兜底。"
            +"公告历史在「互联 → 身份与好友互联」和「动态」里看。",13,SUB,false),lp(-1,-2,6));
        CheckBox bcastOn=new CheckBox(this);
        bcastOn.setText("接收官方公告"); bcastOn.setTextColor(TEXT); bcastOn.setTextSize(15);
        bcastOn.setChecked(Broadcast.receiveOn(store));
        bcastOn.setOnCheckedChangeListener((b,checked)->{
            store.prefs.edit().putBoolean("broadcast_on",checked).apply();
            toast(checked?Broadcast.startListen(this,store):Broadcast.stopListen()); });
        col.addView(bcastOn,lp(-1,-2,8));
        if(!Broadcast.hasKey(store)){
            // 普通用户到此为止；只有作者本人导入私钥后才出现群发入口
            col.addView(tv("官方群发（仅作者本人）",15,TEXT,true),lp(-1,-2,16));
            col.addView(tv("如果你是小白作者，把私钥文件 xiaobai-broadcast-key.txt 的内容粘贴到下面导入，"
                +"群发入口就会解锁。普通用户不用管这一项，也伪造不了官方公告（没有私钥签名验不过）。",13,SUB,false),lp(-1,-2,6));
            EditText keyIn=input("粘贴私钥文件内容（只导入你自己的小白，不要发给任何人）",true);
            col.addView(keyIn,lp(-1,-2,10));
            Button importKey=btn("导入官方群发私钥",CARD,TEXT);
            importKey.setOnClickListener(v->{
                String r=Broadcast.importKey(store,keyIn.getText().toString());
                keyIn.setText(""); toast(r);
                if(Broadcast.hasKey(store)){ AdminStats.startCollectListen(store);
                    showAnnouncement(); } });
            col.addView(importKey,lp(-1,-2,10));
            return;
        }
        col.addView(tv("官方群发（已解锁）",15,TEXT,true),lp(-1,-2,16));
        col.addView(tv("写好公告点群发，所有装了小白的用户都会收到（离线的下次打开小白收到这一条）。"
            +"私钥只存在这台手机上，不进备份、不会上传；私钥文件请继续保管好，泄露等于别人能冒充官方。",13,SUB,false),lp(-1,-2,6));
        EditText bTitle=input("公告标题，如「小白 v0.7.36 发布」",false);
        col.addView(bTitle,lp(-1,-2,10));
        EditText bBody=input("公告正文：新版本介绍了什么、提醒大家更新…",true);
        col.addView(bBody,lp(-1,-2,10));
        CheckBox bVer=new CheckBox(this);
        bVer.setText("这是新版本介绍（公告里带「去更新」按钮）");
        bVer.setTextColor(TEXT); bVer.setTextSize(15);
        col.addView(bVer,lp(-1,-2,8));
        EditText bVerIn=input("版本号，如 0.7.36",false);
        col.addView(bVerIn,lp(-1,-2,10));
        final TextView bStatus=tv("",13,SUB,false);
        Button bSend=btn("预览并群发给所有小白用户",PRIMARY,ON_PRIMARY);
        bSend.setOnClickListener(v->{
            String title=bTitle.getText().toString().trim();
            String body=bBody.getText().toString().trim();
            boolean isVer=bVer.isChecked();
            String ver=bVerIn.getText().toString().trim();
            if(title.isEmpty()||body.isEmpty()){ toast("标题和正文都要写"); return; }
            if(isVer&&ver.isEmpty()){ toast("新版本介绍要填版本号"); return; }
            confirm("群发预览（发给所有小白用户）",
                "📢 "+title+"\n\n"+body+(isVer?"\n\n类型：新版本介绍 v"+ver.replaceFirst("^v","")+"（带「去更新」按钮）":"\n\n类型：普通公告")
                +"\n\n发出后所有用户都会收到，撤不回来。确认群发？",
                ()->confirm("再确认一次","真的要群发这条官方公告吗？",()->{
                    bSend.setEnabled(false); bStatus.setText("正在签名群发…");
                    io.execute(()->{
                        String r=Broadcast.send(store,title,body,isVer,ver);
                        runOnUiThread(()->{ bSend.setEnabled(true); bStatus.setText(r); toast(r); });
                    }); }));
        });
        col.addView(bSend,lp(-1,-2,12));
        col.addView(bStatus,lp(-1,-2,10));
        Button bRemove=btn("移除这台手机上的群发私钥",CARD,0xFFE5484D);
        bRemove.setOnClickListener(v->confirm("移除群发私钥？",
            "移除后这台小白不能再群发，重新导入私钥文件可恢复。私钥文件本身不受影响，请保管好。",
            ()->{ toast(Broadcast.removeKey(store));
                AdminStats.stopCollectListen(); showAnnouncement(); }));
        col.addView(bRemove,lp(-1,-2,10));
    }
    /** v0.7.35 官方公告历史卡片（互联页）：验签通过的公告，新版本类带「去更新」。 */
    void broadcastHistorySection(LinearLayout col){
        java.util.List<Broadcast.Notice> list=Broadcast.history(store);
        col.addView(tv("官方公告",17,TEXT,true),lp(-1,-2,24));
        if(list.isEmpty()){
            col.addView(tv("还没有收到官方公告。作者发布新版本等消息时，公告会到这里并提醒你（设置 → 我的账户 → 官方公告里可关接收）。",14,SUB,false),lp(-1,-2,8));
            return;
        }
        for(final Broadcast.Notice n:list){
            LinearLayout fc=subCard(col);
            fc.addView(tv("📢 "+n.title,15,TEXT,true),lp(-1,-2,4));
            fc.addView(tv(n.body+"\n"+n.timeText()+" · 官方签名已验真",13,SUB,false),lp(-1,-2,6));
            if(n.isVersion()&&Updater.compare(n.version,Updater.CURRENT)>0){
                Button go=btn("去更新到 v"+n.version,PRIMARY,ON_PRIMARY);
                go.setOnClickListener(v->showUpdateEvolve());
                fc.addView(go,lp(-1,-2,10));
            }
        }
    }
    /** 自我进化：把一句话需求写成 SKILL.md 并启用（即时生效，可停用回滚，审计记录）。 */
    String evolveSkill(String want){
        String name=want.length()>14?want.substring(0,14):want;
        String content="---\nname: "+name+"\ndescription: 主人让小白自我进化的技能："+want+"\n---\n# "+name
            +"\n当主人提到相关需求时，按这个技能办事："+want
            +"\n执行时优先用已有工具（提醒/笔记/搜索/文件/子Agent等），办完一两句汇报。\n";
        String r=ClawHub.importSkill(store,content,"local-evolve",true);
        store.addAudit("自我进化","新增技能「"+name+"」","已启用，可停用回滚");
        return r+"\n说「停用技能 "+name+"」可回滚。";
    }
    void handleScanResult(int req,int res,Intent data){
        if(req==7281&&res==RESULT_OK&&data!=null){
            String payload=data.getStringExtra("payload");
            Identity.Friend f=Identity.parseCard(payload);
            if(f==null){ toast("这个码不是小白名片"); return; }
            final EditText remark=new EditText(this);
            remark.setHint("给它起个备注名，如「老张的小白」");
            remark.setText(f.name);
            new AlertDialog.Builder(this)
                .setTitle("加好友："+f.name+" "+Identity.tail(f.pub))
                .setMessage(XiaobaiView.skinLabel(f.skin)+"形象。起个备注名区分它（同名好友靠备注+尾号分）。")
                .setView(remark)
                .setPositiveButton("加好友",(d,w)->{
                    String r=Identity.addFriend(store,f,remark.getText().toString());
                    toast(r);
                    // 回发好友请求让对方也知道（对方确认后互发）
                    io.execute(()->Relay.send(this,store,f,"friend_req","我想加你为好友"));
                    showIdentityConnect();
                })
                .setNegativeButton("取消",null).show();
        }else if(req==7281&&data!=null&&data.getStringExtra("error")!=null){
            toast(data.getStringExtra("error"));
        }
    }

    void showSettingsSub(String id){
        inSettingsSub=true;
        LinearLayout col; String title;
        switch(id){
            case "wallet": {
                title="钱包"; col=subCol("小白不持有你的钱，也不会代你付款。淘宝、京东、美团、支付宝的下单与付款，永远在平台自己的页面由你确认。");
                LinearLayout card=subCard(col);
                for(String name:new String[]{"淘宝","京东","美团","支付宝"}){
                    Connectors.Service svc=Connectors.byName(name);
                    LinearLayout wrow=new LinearLayout(this); wrow.setGravity(Gravity.CENTER_VERTICAL);
                    if(svc!=null) wrow.addView(connectorIconView(svc,30));
                    TextView wtv=tv(name+"："+(svc!=null&&store.connectorConnected(svc.id)?"已连接":"未连接"),15,TEXT,false);
                    LinearLayout.LayoutParams wlp=new LinearLayout.LayoutParams(0,-2,1); wlp.leftMargin=dp(10);
                    wrow.addView(wtv,wlp); card.addView(wrow,lp(-1,-2,10));
                }
                Button go=btn("去连接器",PRIMARY,ON_PRIMARY);
                go.setOnClickListener(v->showConnectors());
                col.addView(go,lp(-1,-2,16));
                break; }
            case "vault": {
                title="安全凭证存储库"; col=subCol("Key 只存在手机本地，脱敏显示。");
                LinearLayout vaultFold=foldSection(col,"全部 Key",false);
                for(Providers.Provider pr:Providers.ALL){
                    if(!pr.needsKey) continue;
                    LinearLayout card=subCard(vaultFold);
                    card.addView(tv(pr.name,16,TEXT,true));
                    card.addView(tv(Store.maskedKey(store.apiKey(pr.id)),14,SUB,false),lp(-1,-2,5));
                    if(!store.apiKey(pr.id).isEmpty()){
                        Button del=btn("删除这个 Key",CARD2,0xFFE5484D);
                        del.setOnClickListener(v->confirm("删除 Key？","删除 "+pr.name+" 的 Key？",()->{
                            store.prefs.edit().remove("key_"+pr.id).commit();
                            toast("已删除"); showSettingsSub("vault");
                        }));
                        card.addView(del,lp(-1,-2,10));
                    }
                }
                Button go=btn("去模型配置填写 Key",PRIMARY,ON_PRIMARY);
                go.setOnClickListener(v->showModelConfig());
                col.addView(go,lp(-1,-2,16));
                break; }
            case "permissions": {
                title="权限"; col=subCol("小白用到的权限与当前状态。");
                LinearLayout card=subCard(col);
                boolean mic=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
                boolean notif=Build.VERSION.SDK_INT<33
                    || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED;
                card.addView(tv("麦克风（语音输入）："+(mic?"已允许":"未允许"),15,TEXT,false),lp(-1,-2,6));
                card.addView(tv("通知（简报/提醒）："+(notif?"已允许":"未允许"),15,TEXT,false),lp(-1,-2,8));
                Button sys=btn("打开系统应用设置",PRIMARY,ON_PRIMARY);
                sys.setOnClickListener(v->{
                    try{ startActivity(new Intent("android.settings.APPLICATION_DETAILS_SETTINGS",
                        Uri.parse("package:"+getPackageName()))); }
                    catch(Exception e){ toast("打不开系统设置"); }
                });
                col.addView(sys,lp(-1,-2,16));
                break; }
            case "channels": {
                title="消息渠道"; col=subCol("小白通过连接器与你常用的平台互通，通过系统通知推送简报和提醒。");
                LinearLayout card=subCard(col);
                String conn=store.connectedConnectorsText();
                card.addView(tv(conn.isEmpty()?"还没有连接任何平台。":"已连接："+conn,15,TEXT,false),lp(-1,-2,6));
                Button go=btn("管理连接器",PRIMARY,ON_PRIMARY);
                go.setOnClickListener(v->showConnectors());
                col.addView(go,lp(-1,-2,16));
                break; }
            case "device": {
                title="设备"; col=subCol("");
                LinearLayout card=subCard(col);
                card.addView(tv("机型："+Build.MANUFACTURER+" "+Build.MODEL,15,TEXT,false),lp(-1,-2,6));
                card.addView(tv("系统：Android "+Build.VERSION.RELEASE+"（API "+Build.VERSION.SDK_INT+"）",15,TEXT,false),lp(-1,-2,8));
                card.addView(tv("小白版本：v"+Updater.CURRENT,15,TEXT,false),lp(-1,-2,8));
                break; }
            case "notifications": {
                title="通知"; col=subCol("晨间简报每天定时生成并通知你；提醒在聊天里说「提醒我…」即可设定。");
                LinearLayout card=subCard(col);
                CheckBox enable=new CheckBox(this);
                enable.setText("开启每日晨间简报"); enable.setTextColor(TEXT); enable.setTextSize(15);
                enable.setChecked(store.prefs.getBoolean("briefing_enabled",false));
                card.addView(enable);
                LinearLayout timeRow=new LinearLayout(this); timeRow.setGravity(Gravity.CENTER_VERTICAL);
                timeRow.addView(tv("时间（时:分）",14,SUB,true));
                EditText hour=input("8",false); hour.setInputType(InputType.TYPE_CLASS_NUMBER);
                hour.setText(String.valueOf(store.prefs.getInt("briefing_hour",8)));
                EditText minute=input("0",false); minute.setInputType(InputType.TYPE_CLASS_NUMBER);
                minute.setText(String.valueOf(store.prefs.getInt("briefing_minute",0)));
                LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(70),-2); hp.leftMargin=dp(10);
                timeRow.addView(hour,hp); timeRow.addView(tv(" : ",16,TEXT,true));
                timeRow.addView(minute,new LinearLayout.LayoutParams(dp(70),-2));
                card.addView(timeRow,lp(-1,-2,10));
                EditText topics=input("关注领域",false);
                topics.setText(store.prefs.getString("briefing_topics","AI、世界政治、军事、经济、教育"));
                card.addView(tv("关注领域",14,SUB,true),lp(-1,-2,12)); card.addView(topics,lp(-1,-2,6));
                EditText city=input("城市（天气）",false);
                city.setText(store.prefs.getString("briefing_city","章丘"));
                card.addView(tv("城市",14,SUB,true),lp(-1,-2,12)); card.addView(city,lp(-1,-2,6));
                Button save=btn("保存通知设置",PRIMARY,ON_PRIMARY);
                save.setOnClickListener(v->{
                    int h=8,m=0;
                    try{ h=Integer.parseInt(hour.getText().toString().trim()); }catch(Exception ignored){}
                    try{ m=Integer.parseInt(minute.getText().toString().trim()); }catch(Exception ignored){}
                    h=Math.max(0,Math.min(23,h)); m=Math.max(0,Math.min(59,m));
                    store.prefs.edit().putBoolean("briefing_enabled",enable.isChecked())
                        .putInt("briefing_hour",h).putInt("briefing_minute",m)
                        .putString("briefing_topics",topics.getText().toString().trim())
                        .putString("briefing_city",city.getText().toString().trim()).apply();
                    if(enable.isChecked()){ BriefingReceiver.scheduleNext(this); toast("简报已开启，每天 "+h+":"+String.format("%02d",m)); }
                    else { BriefingReceiver.cancel(this); toast("简报已关闭"); }
                });
                col.addView(save,lp(-1,-2,16));
                break; }
            case "appearance": {
                title="外观"; col=subCol("");
                LinearLayout card=subCard(col);
                LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER);
                head.addView(makeMascot(100,122,false));
                card.addView(head);
                CheckBox darkBox=new CheckBox(this);
                darkBox.setText("深色主题（默认浅色，与 Muse 一致）");
                darkBox.setTextColor(TEXT); darkBox.setTextSize(15); darkBox.setChecked(dark);
                darkBox.setOnCheckedChangeListener((v,checked)->{
                    store.prefs.edit().putBoolean("dark_mode",checked).apply();
                    applyTheme(); showSettingsSub("appearance");
                });
                card.addView(darkBox,lp(-1,-2,12));
                CheckBox animBox=new CheckBox(this);
                animBox.setText("小白动画（呼吸/互动，关掉更省电）");
                animBox.setTextColor(TEXT); animBox.setTextSize(15);
                animBox.setChecked(store.prefs.getBoolean("mascot_animate",true));
                animBox.setOnCheckedChangeListener((v,checked)->
                    store.prefs.edit().putBoolean("mascot_animate",checked).apply());
                card.addView(animBox,lp(-1,-2,8));
                // v0.7.36 双默认形象置顶：小胖（默认）/小白猫（第二默认），原小白/小狗/兔子/机器人保留在后
                // 切换即时生效并记住选择，聊天顶栏/通话大圆/侧边栏/设置预览同步
                final TextView skinLab=tv("形象："+XiaobaiView.skinLabel(XiaobaiView.skin(this)),15,TEXT,true);
                card.addView(skinLab,lp(-1,-2,14));
                // v0.7.38 形象改下拉选择，不堆按钮
                String[][] skins={{"xiaopang","小胖（默认）"},{"cat","小白猫（第二默认）"},{"sheep","小羊"},
                    {"xiaobai","原小白"},{"dog","小狗"},{"rabbit","兔子"},{"robot","机器人"}};
                Spinner skinSpin=new Spinner(this);
                String[] skinNames=new String[skins.length];
                int skinIdx=0;
                for(int si=0;si<skins.length;si++){ skinNames[si]=skins[si][1];
                    if(skins[si][0].equals(XiaobaiView.skin(this))) skinIdx=si; }
                skinSpin.setAdapter(new ArrayAdapter<>(this,
                    android.R.layout.simple_spinner_dropdown_item,skinNames));
                skinSpin.setSelection(skinIdx);
                final boolean[] skinInit={true};
                skinSpin.post(()->skinInit[0]=false);
                skinSpin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                    public void onItemSelected(AdapterView<?> a,View v,int i,long l){
                        if(skinInit[0]) return;
                        String k=skins[i][0];
                        if(k.equals(XiaobaiView.skin(MainActivity.this))) return;
                        XiaobaiView.setSkin(MainActivity.this,k);
                        skinLab.setText("形象："+XiaobaiView.skinLabel(k));
                        toast("已换成"+XiaobaiView.skinLabel(k));
                    }
                    public void onNothingSelected(AdapterView<?> a){}
                });
                card.addView(skinSpin,lp(-1,-2,8));
                card.addView(tv("聊天里说「变成小胖」「变回小白猫」随时切换（也能换小羊/原小白/小狗/兔子/机器人），动作状态对所有形象通用，圆圈背景不动。",12,SUB,false),lp(-1,-2,8));
                break; }
            case "browser": {
                title="浏览器"; col=subCol("连接器在应用内打开官方网页，登录会话 Cookie 存在手机本地。");
                Button clearCookie=btn("清除网页 Cookie（退出各平台登录）",CARD2,0xFFE5484D);
                clearCookie.setOnClickListener(v->confirm("清除 Cookie？","各连接器平台将退出登录，需要重新登录。",()->{
                    try{ CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush(); }catch(Exception ignored){}
                    for(Connectors.Service svc:Connectors.ALL) store.setConnectorConnected(svc.id,false);
                    toast("已清除");
                }));
                col.addView(clearCookie,lp(-1,-2,16));
                Button clearCache=btn("清除网页缓存",CARD2,TEXT);
                clearCache.setOnClickListener(v->{
                    try{ new WebView(this).clearCache(true); }catch(Exception ignored){}
                    toast("缓存已清除");
                });
                col.addView(clearCache,lp(-1,-2,12));
                break; }
            case "voice": {
                title="声音和虚拟形象"; col=subCol("");
                LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER);
                head.addView(makeMascot(110,134,true));
                col.addView(head,lp(-1,-2,4));
                col.addView(tv("点它，它会直接开口说话（不出字）；长按它进入语音通话。工作时顶栏头像下会显示小白正在做什么。",13,SUB,false),lp(-1,-2,8));
                col.addView(tv(speaker!=null?speaker.diagnostic():"小白的声音准备中…",
                    13, SUB, false),lp(-1,-2,8));
                col.addView(buildVoiceCard(),lp(-1,-2,14));
                LinearLayout vcard=subCard(foldSection(col,"系统声音与语调",false));
                vcard.addView(tv("系统声音（免费，不下载收费语音包）",15,TEXT,true),lp(-1,-2,10));
                Button cycVoice=btn("换一个系统音色并试听",CARD2,TEXT);
                cycVoice.setOnClickListener(v->{
                    if(speaker==null){ toast("声音准备中…"); return; }
                    java.util.List<String> names=speaker.systemVoiceNames();
                    if(names.isEmpty()){ toast("手机系统里没找到中文音色，先用上面的声音。"); return; }
                    String cur=store.prefs.getString("tts_sys_voice","");
                    int idx=names.indexOf(cur); String next=names.get((idx+1)%names.size());
                    store.prefs.edit().putString("tts_sys_voice",next).apply();
                    speaker.applyVoicePrefs();
                    toast("已换系统音色（共"+names.size()+"个中文音色）");
                    speaker.speakAsync("你好呀，我是小白，这是刚换的声音。",null);
                });
                vcard.addView(cycVoice,lp(-1,-2,10));
                Button pitchUp=btn("音调高一点并试听",CARD2,TEXT);
                pitchUp.setOnClickListener(v->{ float nv=Math.min(1.8f,store.prefs.getFloat("tts_pitch",1.15f)+0.15f);
                    store.prefs.edit().putFloat("tts_pitch",nv).apply();
                    if(speaker!=null){ speaker.applyVoicePrefs(); speaker.speakAsync("音调调高啦。",null);} });
                vcard.addView(pitchUp,lp(-1,-2,8));
                Button pitchDn=btn("音调低一点并试听",CARD2,TEXT);
                pitchDn.setOnClickListener(v->{ float nv=Math.max(0.6f,store.prefs.getFloat("tts_pitch",1.15f)-0.15f);
                    store.prefs.edit().putFloat("tts_pitch",nv).apply();
                    if(speaker!=null){ speaker.applyVoicePrefs(); speaker.speakAsync("音调调低啦。",null);} });
                vcard.addView(pitchDn,lp(-1,-2,8));
                Button rateBtn=btn("语速轮换（慢/正常/快）并试听",CARD2,TEXT);
                rateBtn.setOnClickListener(v->{ float cur=store.prefs.getFloat("tts_rate",1.0f);
                    float nv=cur<0.9f?1.0f:cur<1.2f?1.4f:0.75f;
                    store.prefs.edit().putFloat("tts_rate",nv).apply();
                    if(speaker!=null){ speaker.applyVoicePrefs(); speaker.speakAsync("语速调好啦，听听这样行不行。",null);} });
                vcard.addView(rateBtn,lp(-1,-2,8));
                vcard.addView(tv("聊天里说「声音高一点/低一点」「说话快一点/慢一点」也能调。",12,SUB,false),lp(-1,-2,8));
                LinearLayout card=subCard(foldSection(col,"语音选项",false));
                if(speaker==null || !speaker.systemChineseOk()){
                    Button installVoice=btn("安装/启用中文语音包",CARD2,TEXT);
                    installVoice.setOnClickListener(v->{
                        try{
                            Intent it=new Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
                            startActivity(it);
                        }catch(Exception e){
                            try{ startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
                            catch(Exception ignored){}
                            toast("去系统设置 → 语音合成/文字转语音，启用引擎并下载中文语音包。");
                        }
                    });
                    card.addView(installVoice,lp(-1,-2,10));
                    card.addView(tv("各品牌安卓都优先用手机自带语音引擎；自带中文语音不可用时，小白会自动用云端声音兜底。苹果版用系统 AVSpeechSynthesizer。",13,SUB,false),lp(-1,-2,8));
                }
                card.addView(tv("语音输入：手机有系统识别就直接用；没有（如华为无谷歌服务）会自动录音，用你配置的硅基流动/Groq/Gemini 免费 Key 转成文字，录音只发给该服务商。",13,SUB,false),lp(-1,-2,8));
                CheckBox ttsBox=new CheckBox(this);
                ttsBox.setText("朗读小白的回复"); ttsBox.setTextColor(TEXT); ttsBox.setTextSize(15);
                ttsBox.setChecked(ttsOn);
                ttsBox.setOnCheckedChangeListener((v,checked)->{
                    ttsOn=checked; store.prefs.edit().putBoolean("tts_on",checked).apply();
                    if(!checked && speaker!=null) speaker.stop();
                });
                CheckBox mascotVoiceBox=new CheckBox(this);
                mascotVoiceBox.setText("点小白时语音互动（不出字，直接说话）");
                mascotVoiceBox.setTextColor(TEXT); mascotVoiceBox.setTextSize(15);
                mascotVoiceBox.setChecked(store.prefs.getBoolean("mascot_voice",true));
                mascotVoiceBox.setOnCheckedChangeListener((v,checked)->
                    store.prefs.edit().putBoolean("mascot_voice",checked).apply());
                card.addView(mascotVoiceBox,lp(-1,-2,8));
                card.addView(ttsBox,lp(-1,-2,12));
                card.addView(tv("朗读语速",14,SUB,true),lp(-1,-2,14));
                LinearLayout rateRow=new LinearLayout(this);
                String[][] rates={{"慢","0.8"},{"正常","1.0"},{"快","1.25"}};
                for(String[] r:rates){
                    Button b=btn(r[0],CARD2,TEXT);
                    b.setOnClickListener(v->{
                        float rate=Float.parseFloat(r[1]);
                        store.prefs.edit().putFloat("tts_rate",rate).apply();
                        if(speaker!=null) speaker.speakAsync("你好，我是小白，语速调好了。",null);
                        toast("语速："+r[0]);
                    });
                    LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,-2,1);
                    rp.leftMargin=dp(6); rateRow.addView(b,rp);
                }
                card.addView(rateRow,lp(-1,-2,8));
                CheckBox animBox=new CheckBox(this);
                animBox.setText("小白动画"); animBox.setTextColor(TEXT); animBox.setTextSize(15);
                animBox.setChecked(store.prefs.getBoolean("mascot_animate",true));
                animBox.setOnCheckedChangeListener((v,checked)->
                    store.prefs.edit().putBoolean("mascot_animate",checked).apply());
                card.addView(animBox,lp(-1,-2,12));
                break; }
            case "applock": {
                title="应用锁";
                boolean on=store.prefs.getBoolean("applock_enabled",false);
                col=subCol(on?"应用锁已开启，打开小白时需要输入 PIN。":"开启后，打开小白需要输入 PIN 码。");
                EditText pin=input(on?"输入新 PIN（4-8 位数字）":"设置 PIN（4-8 位数字）",false);
                pin.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                col.addView(pin,lp(-1,-2,16));
                Button enableBtn=btn(on?"修改 PIN":"开启应用锁",PRIMARY,ON_PRIMARY);
                enableBtn.setOnClickListener(v->{
                    String p=pin.getText().toString().trim();
                    if(p.length()<4||p.length()>8){ toast("PIN 需要 4-8 位数字"); return; }
                    store.prefs.edit().putBoolean("applock_enabled",true)
                        .putString("applock_pin",pinHash(p)).commit();
                    unlocked=true; toast("应用锁已开启，记住你的 PIN"); showSettingsSub("applock");
                });
                col.addView(enableBtn,lp(-1,-2,14));
                if(on){
                    Button off=btn("关闭应用锁",CARD2,0xFFE5484D);
                    off.setOnClickListener(v->confirm("关闭应用锁？","打开小白将不再需要 PIN。",()->{
                        store.prefs.edit().putBoolean("applock_enabled",false).remove("applock_pin").commit();
                        toast("应用锁已关闭"); showSettingsSub("applock");
                    }));
                    col.addView(off,lp(-1,-2,12));
                }
                break; }
            case "redeem": {
                title="兑换推荐码"; col=subCol("小白是开源免费版，没有付费订阅，也没有官方推荐码。如果你有朋友分享的码，可以先保存在本地。");
                EditText code=input("输入推荐码（可选）",false);
                code.setText(store.prefs.getString("redeem_code",""));
                col.addView(code,lp(-1,-2,16));
                Button save=btn("保存",PRIMARY,ON_PRIMARY);
                save.setOnClickListener(v->{
                    store.prefs.edit().putString("redeem_code",code.getText().toString().trim()).apply();
                    toast("已保存在本地");
                });
                col.addView(save,lp(-1,-2,14));
                break; }
            case "data": {
                title="数据控制"; col=subCol("你的聊天、记忆、目标都只存在这台手机上。");
                Button export=btn("导出我的数据（JSON 分享）",PRIMARY,ON_PRIMARY);
                export.setOnClickListener(v->{
                    try{
                        org.json.JSONObject o=new org.json.JSONObject();
                        o.put("provider",store.providerId()).put("model",store.model());
                        org.json.JSONArray convs=new org.json.JSONArray();
                        for(Store.Conversation c:store.conversations()){
                            org.json.JSONObject co=new org.json.JSONObject()
                                .put("id",c.id).put("title",c.title);
                            org.json.JSONArray ms=new org.json.JSONArray();
                            for(String[] m:c.messages) ms.put(new org.json.JSONObject()
                                .put("role",m[0]).put("text",m[1]));
                            co.put("messages",ms); convs.put(co);
                        }
                        o.put("conversations",convs);
                        org.json.JSONArray mems=new org.json.JSONArray();
                        for(Store.MemoryItem m:store.memories()) mems.put(m.text);
                        o.put("memories",mems);
                        org.json.JSONArray goals=new org.json.JSONArray();
                        for(Store.Goal g:store.goals()) goals.put(new org.json.JSONObject()
                            .put("title",g.title).put("notes",g.notes==null?"":g.notes).put("done",g.done));
                        o.put("goals",goals);
                        Intent i=new Intent(Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_SUBJECT,"小白数据导出");
                        i.putExtra(Intent.EXTRA_TEXT,o.toString(2));
                        startActivity(Intent.createChooser(i,"导出小白数据"));
                    }catch(Exception e){ toast("导出失败："+e.getMessage()); }
                });
                col.addView(export,lp(-1,-2,16));
                LinearLayout clearFold=foldSection(col,"清除数据",false);
                Button clearChat=btn("清除全部聊天",CARD2,0xFFE5484D);
                clearChat.setOnClickListener(v->confirm("清除聊天？","主聊天和旁聊都会被清空，记忆和目标保留。",()->{
                    store.prefs.edit().remove("conversations").commit();
                    conv=store.conversation("main"); toast("聊天已清除");
                }));
                clearFold.addView(clearChat,lp(-1,-2,12));
                Button clearMem=btn("清除长期记忆",CARD2,0xFFE5484D);
                clearMem.setOnClickListener(v->confirm("清除记忆？","小白记住的关于你的事都会被删除。",()->{
                    store.prefs.edit().remove("memories").commit(); toast("记忆已清除");
                }));
                clearFold.addView(clearMem,lp(-1,-2,12));
                Button clearAll=btn("清除全部数据",CARD2,0xFFE5484D);
                clearAll.setOnClickListener(v->confirm("清除全部数据？","聊天、记忆、目标、笔记、点子、动态、空间、资源库和全部 Key 都会被删除，无法恢复。",()->{
                    store.prefs.edit().clear().commit();
                    applyTheme(); conv=store.conversation("main");
                    toast("已清除全部数据"); showSettings();
                }));
                clearFold.addView(clearAll,lp(-1,-2,12));
                break; }
            case "report": {
                title="报告问题"; col=subCol("把问题写下来，点按钮去 GitHub 提交（需要 GitHub 账号）。也可以截图后发给开发者。");
                EditText body=input("描述问题：做了什么、看到了什么、期望什么…",true);
                col.addView(body,lp(-1,-2,16));
                Button go=btn("去 GitHub 提交问题",PRIMARY,ON_PRIMARY);
                go.setOnClickListener(v->{
                    String text=body.getText().toString().trim();
                    String url="https://github.com/justningjx/ning-assistant/issues/new";
                    if(!text.isEmpty()) url+="?body="+Uri.encode(text);
                    startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));
                });
                col.addView(go,lp(-1,-2,14));
                break; }
                        case "localbrain": {
                title="本机小脑"; col=subCol("");
                LinearLayout card=subCard(col);
                LinearLayout brainInfo=foldSection(card,"本机小脑说明",false);
                brainInfo.addView(tv("简单问题，本机秒答",16,TEXT,true),lp(-1,-2,4));
                brainInfo.addView(tv("内置本机小脑：闲聊问候、时间日期星期、算数（含中文数字）、单位换算、提醒/笔记/记忆/目标、常见常识、简单翻译，都在这台手机上直接回答，毫秒级、不走云端、没网也能答。复杂问题才去请云端免费大模型。",14,SUB,false),lp(-1,-2,8));
                brainInfo.addView(tv("试试这样说",16,TEXT,true),lp(-1,-2,14));
                brainInfo.addView(tv("「现在几点」「明天星期几」「三加五」「100公里等于多少米」「30分钟后提醒我喝水」「记笔记：买葱」「讲个笑话」",14,SUB,false),lp(-1,-2,8));
                brainInfo.addView(tv("生日提醒（全本机）",16,TEXT,true),lp(-1,-2,14));
                brainInfo.addView(tv("跟小白说「我的生日是X月X日」，当天我主动问候；说「记住妈妈生日是X月X日」，我提前一天提醒。也可以授权我读手机日历和联系人生日，自动提前一天提醒——只在本机读，不上传。",14,SUB,false),lp(-1,-2,8));
                Button authB=btn("授权读日历和联系人生日",PRIMARY,ON_PRIMARY);
                authB.setOnClickListener(v->{
                    java.util.List<String> need=new java.util.ArrayList<>();
                    if(checkSelfPermission(Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.READ_CALENDAR);
                    if(checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.READ_CONTACTS);
                    if(need.isEmpty()) toast("已经授权啦，我每天帮你盯着生日");
                    else requestPermissions(need.toArray(new String[0]),9);
                });
                brainInfo.addView(authB,lp(-1,-2,14));
                card.addView(tv("可选本机模型（下载后离线运行）",16,TEXT,true),lp(-1,-2,14));
                card.addView(tv("推理引擎已打包进小白，模型按需下载：愿意装的人点下面按钮下载到手机本地离线用（魔搭国内源优先、断点续传、下载后校验，下完自动启用），不装的人安装包还是小小一个、本机小脑照常用。主推 1.5B 约1.12GB；轻量 0.5B 约0.49GB 更快；更好用的大模型 3B 约2.1GB 更聪明但更慢、建议内存 6GB 以上，下不下你自己决定。",14,SUB,false),lp(-1,-2,8));
                final TextView brainStatus=tv(LocalModel.statusText(this),13,SUB,false);
                card.addView(brainStatus,lp(-1,-2,10));
                addLocalModelDownloads(card,brainStatus,null,null);
                break; }
            case "help": {
                title="帮助与支持"; col=subCol("");
                LinearLayout card=subCard(foldSection(col,"常见问题",false));
                card.addView(tv("小白怎么用？",16,TEXT,true),lp(-1,-2,4));
                card.addView(tv("先在「模型配置」选一家免费模型、粘贴 Key、保存并测试连接；没 Key 可以先用演示模式。聊天里说「记住…」小白会记住，说「提醒我…」会设定提醒。侧边栏里有动态、点子、目标、资源库、连接器、空间和旁聊。",14,SUB,false),lp(-1,-2,8));
                card.addView(tv("Key 填了还是报错？",16,TEXT,true),lp(-1,-2,14));
                card.addView(tv("401 是 Key 无效或填错平台；404 是模型不存在，换一个；429 是免费限流，等一会儿。设置里点「测试连接」能直接看到原因。",14,SUB,false),lp(-1,-2,8));
                Button go=btn("项目主页（GitHub）",PRIMARY,ON_PRIMARY);
                go.setOnClickListener(v->startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/justningjx/ning-assistant"))));
                col.addView(go,lp(-1,-2,16));
                break; }
            case "legal": {
                title="法律信息"; col=subCol("");
                LinearLayout card=subCard(foldSection(col,"许可与隐私",false));
                card.addView(tv("开源许可：MIT License。本项目为原创实现，界面体验参考 Muse App 的公开样式，不包含也不复制 Muse 的模型与内部实现。",14,TEXT,false),lp(-1,-2,4));
                card.addView(tv("隐私：API Key、聊天、记忆、目标只存在你的手机本地；连接器登录在各平台官方页面完成，小白不收集密码。请求模型时会把对话内容发送给你自己选择的模型服务商，请遵守其条款。",14,SUB,false),lp(-1,-2,12));
                break; }
            default:
                title="设置"; col=subCol(""); break;
        }
        setPage("settings",settingsShell(title,col,false));
    }

    /** v0.7.30 本机模型下载/启用/删除按钮组：模型配置页与本机小脑页共用，状态同步、不重复下载。 */
    void addLocalModelDownloads(LinearLayout col,final TextView status,
            final java.util.function.Consumer<String> result,final Runnable after){
        for(int i=0;i<LocalModel.SPECS.length;i++){
            final LocalModel.Spec sp=LocalModel.SPECS[i];
            col.addView(tv(sp.name,14,TEXT,true),lp(-1,-2,14));
            col.addView(tv(sp.note,12,SUB,false),lp(-1,-2,4));
            final Button dl=btn((LocalModel.ready(this,sp)?"✓ 已就绪 ":"下载并启用 ")+sp.name,
                LocalModel.ready(this,sp)?CARD:PRIMARY,LocalModel.ready(this,sp)?TEXT:ON_PRIMARY);
            dl.setOnClickListener(v->{
                if(LocalModel.ready(this,sp)){ toast("已经下载好了，不用重复下载"); return; }
                Runnable go=()->{ dl.setEnabled(false);
                    io.execute(()->{
                        String r=LocalModel.download(this,sp,(pct,msg)->
                            runOnUiThread(()->dl.setText(msg)));
                        if(LocalModel.ready(this,sp)){ store.setModel("local",sp.id);
                            store.prefs.edit().putString("local_model_id",sp.id).apply(); }
                        runOnUiThread(()->{ dl.setEnabled(true);
                            dl.setText((LocalModel.ready(this,sp)?"✓ 已就绪 ":"下载并启用 ")+sp.name);
                            if(status!=null) status.setText(LocalModel.statusText(this));
                            if(result!=null) result.accept(r); else toast(r);
                            if(after!=null) after.run(); });
                    }); };
                if(sp.size>1500000000L){
                    double ram=LocalModel.totalRamGB(this);
                    confirm("下载大模型 "+sp.name+"？",
                        sp.note+"\n下载约"+(sp.size/1048576)+"MB，建议 WiFi，可断点续传。"
                        +(ram>0&&ram<6?"\n警告：这台手机内存约"+String.format(java.util.Locale.ROOT,"%.0f",ram)
                            +"GB，跑大模型可能卡顿或被系统杀掉，建议改下主推 1.5B。":"")
                        +"\n下不下你决定，不下不影响其他功能。",go);
                } else go.run();
            });
            col.addView(dl,lp(-1,-2,10));
            Button use=btn("启用 "+sp.name+" 聊天",CARD,TEXT);
            use.setOnClickListener(v->{
                if(!LocalModel.ready(this,sp)){ toast("还没下载，先点上面的下载"); return; }
                store.setModel("local",sp.id);
                store.prefs.edit().putString("local_model_id",sp.id).apply();
                if(after!=null) after.run();
                toast("已切换到本机模型，离线可用"); });
            col.addView(use,lp(-1,-2,10));
            Button del=btn("删除 "+sp.name+"（腾空间）",CARD,TEXT);
            del.setOnClickListener(v->confirm("删除本机模型？",sp.name+" 删掉后想用要重新下载。",()->{
                String r=LocalModel.delete(this,sp);
                dl.setText("下载并启用 "+sp.name);
                if(status!=null) status.setText(LocalModel.statusText(this));
                toast(r); }));
            col.addView(del,lp(-1,-2,10));
        }
    }

    // ================= 模型配置（设置二级页） =================
    void showModelConfig(){
        inSettingsSub=true;
        LinearLayout col=new LinearLayout(this);
        LinearLayout mascotRow=new LinearLayout(this); mascotRow.setGravity(Gravity.CENTER);
        mascotRow.addView(makeMascot(88,108,false));
        col.addView(mascotRow,lp(-1,-2,4));
        // 模型选择
        col.addView(tv("小白的大脑（默认免费，收费明码标注）",17,TEXT,true),lp(-1,-2,24));
        col.addView(tv("下拉选服务商和模型，选择即保存。默认免费模型；收费模型标注价格（$/百万token 输入/输出，2026-12-28核实，以服务商官网为准），绝不自动切换，手动选会先确认。国内直连推荐智谱 / 硅基流动。",14,SUB,false),lp(-1,-2,6));
        Spinner provSpin=new Spinner(this);
        String[] provNames=new String[Providers.ALL.length];
        for(int i=0;i<Providers.ALL.length;i++) provNames[i]=Providers.ALL[i].name;
        provSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,provNames));
        Spinner modelSpin=new Spinner(this);
        // 单一数据源=prefs。关键修复：Spinner 的 onItemSelected 是异步回调，
        // 旧代码 initializing 在回调到达前就置 false，回调重填模型列表把已保存模型重置成第一个。
        // 现在用 filledFor 记住已填充的服务商，重复回调直接忽略；初始化完成前不保存。
        final boolean[] initializing={true};
        final String[] filledFor={null};
        final TextView[] amdHintHolder={null};
        final TextView[] currentLabHolder={null};
        final TextView[] diagHolder={null};
        Runnable refreshCurrent=()->{
            if(currentLabHolder[0]!=null)
                currentLabHolder[0].setText("当前已保存："+Providers.byId(store.providerId()).name+" / "+store.model()+"（选择即自动保存）");
            if(diagHolder[0]!=null) diagHolder[0].setText(store.diagnosticsText());
        };
        java.util.function.Consumer<String> fillModels=(selectModel)->{
            Providers.Provider pr=Providers.ALL[Math.max(0,provSpin.getSelectedItemPosition())];
            String[] labels=new String[pr.models.length];
            for(int i=0;i<pr.models.length;i++) labels[i]=Providers.modelLabel(pr.id,pr.models[i]);
            modelSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));
            filledFor[0]=pr.id;
            int idx=0;
            for(int i=0;i<pr.models.length;i++) if(pr.models[i].equals(selectModel)) idx=i;
            modelSpin.setSelection(idx);
        };
        provSpin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> a,View v,int i,long l){
                Providers.Provider pr=Providers.ALL[i];
                if(initializing[0] || pr.id.equals(filledFor[0])) return; // 初始化/异步重复回调，不重置
                String model=pr.id.equals(store.providerId())?store.model():pr.models[0];
                fillModels.accept(model);
                store.setModel(pr.id,model); // 选择即保存
                if(amdHintHolder[0]!=null)
                    amdHintHolder[0].setVisibility(pr.id.equals("amd")?View.VISIBLE:View.GONE);
                refreshCurrent.run();
            }
            public void onNothingSelected(AdapterView<?> a){}
        });
        modelSpin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> a,View v,int i,long l){
                if(initializing[0]) return;
                Providers.Provider pr=Providers.ALL[Math.max(0,provSpin.getSelectedItemPosition())];
                if(!pr.id.equals(filledFor[0])) return; // 列表还没切到该服务商，忽略过期回调
                String model=pr.models[Math.min(i,pr.models.length-1)];
                if(pr.id.equals(store.providerId()) && model.equals(store.model())) return;
                if(Providers.isPaid(pr.id,model)){
                    // v0.7.47 收费模型手动选时弹一次确认，不确认不保存
                    new AlertDialog.Builder(MainActivity.this).setTitle("这是收费模型")
                        .setMessage(model+"\n"+Providers.catalogNote(pr.id,model)
                            +"（$/百万token 输入/输出，2026-12-28核实，价格以服务商官网为准）\n\n"
                            +"调用会从你的服务商账户余额扣费。花费上限默认 0 时小白会拦截不调用；"
                            +"想真正用它，还要去「小白管家 → 审批与安全」把花费上限改成大于 0。")
                        .setPositiveButton("我知道，选它",(d,w)->{ store.setModel(pr.id,model); refreshCurrent.run(); })
                        .setNegativeButton("不选，换免费的",(d,w)->{
                            int idx=0; for(int k=0;k<pr.models.length;k++)
                                if(pr.models[k].equals(store.model())) idx=k;
                            modelSpin.setSelection(idx); })
                        .show();
                    return;
                }
                store.setModel(pr.id,model); // 选择即保存
                refreshCurrent.run();
            }
            public void onNothingSelected(AdapterView<?> a){}
        });
        for(int i=0;i<Providers.ALL.length;i++)
            if(Providers.ALL[i].id.equals(store.providerId())) provSpin.setSelection(i);
        fillModels.accept(store.model());
        // 等布局与异步回调都过去再解除初始化保护（filledFor 守卫兜底，顺序无关）
        provSpin.post(()->initializing[0]=false);
        col.addView(tv("服务商",14,SUB,true),lp(-1,-2,14)); col.addView(provSpin,lp(-1,-2,6));
        col.addView(tv("模型",14,SUB,true),lp(-1,-2,14)); col.addView(modelSpin,lp(-1,-2,6));
        // v0.7.47 AMD 注意事项页面内简洁提示（选 AMD 才显示，平时隐藏）
        TextView amdHint=tv("AMD 须知：只用免费基础档（每天1.0点、约20次/分钟、零点重置）；千万别开积分兑换/翻倍档开关，开了当天首请求扣1积分；新账号送100积分，建Key前只兑1分拿优惠码再到控制台兑换，其余保留；Beta服务禁止转售，模型以接口列表为准；不绑卡不付费。",13,SUB,false);
        amdHint.setVisibility(store.providerId().equals("amd")?View.VISIBLE:View.GONE);
        amdHintHolder[0]=amdHint;
        col.addView(amdHint,lp(-1,-2,8));
        TextView currentLab=tv("",13,SUB,false);
        currentLabHolder[0]=currentLab;
        col.addView(currentLab,lp(-1,-2,10));
        TextView diagLab=tv("",13,SUB,false);
        diagHolder[0]=diagLab;
        col.addView(diagLab,lp(-1,-2,12));
        refreshCurrent.run();
        // v0.7.38 本地+在线双模型开关
        CheckBox dualBox=new CheckBox(this);
        dualBox.setText("本地+在线双模型（本地快答，在线保质）");
        dualBox.setTextColor(TEXT); dualBox.setTextSize(15);
        dualBox.setChecked(store.dualModelOn());
        dualBox.setOnCheckedChangeListener((v,checked)->
            store.prefs.edit().putBoolean("dual_model",checked).apply());
        col.addView(dualBox,lp(-1,-2,14));
        col.addView(tv("装了本机模型又配了在线 Key 时自动分工：简单短问本地秒回，复杂/长文/工具编排走在线，在线连不上本地兜底，本地不确定升级在线。聊天顶栏会标明这次由谁回答。只有一个模型时照常单用。",13,SUB,false),lp(-1,-2,6));
        // v0.7.47 模型分组一览：免费推荐 / 免费 / 收费（自愿，默认收起）
        // 主人定版：模型只分免费/收费两组，默认都收起，简洁；推荐的排免费组前面
        String[] groupNames={"免费","收费"};
        for(int g=0;g<2;g++){
            LinearLayout gf=foldSection(col,groupNames[g],false);
            StringBuilder gb=new StringBuilder();
            for(int pass=0;pass<2;pass++)
            for(Providers.Provider pr2:Providers.ALL)
                for(String m:pr2.models)
                    if(Providers.groupOf(pr2.id,m)==g && (g==1 || (pass==0)==Providers.isRecommended(pr2.id,m)))
                        gb.append("· ").append(Providers.modelLabel(pr2.id,m))
                          .append("（").append(pr2.name.split("（")[0]).append("）\n");
            if(gb.length()==0) gb.append("暂无\n");
            if(g==1) gb.append("价格 $/百万token 输入/输出，2026-12-28核实以官网为准；国外模型经 OpenRouter（充值另有约5.5%手续费）或直连，大陆可能需自备网络。收费绝不自动切换，上限默认0拦截。");
            gf.addView(tv(gb.toString().trim(),13,SUB,false),lp(-1,-2,6));
        }
        // Keys（折叠，平时收起）
        LinearLayout keysFold=foldSection(col,"免费模型 Key",false);
        Map<String,EditText> fields=new HashMap<>();
        Map<String,TextView> keyStatus=new HashMap<>();
        for(Providers.Provider pr:Providers.ALL){
            if(pr.id.equals("mock")) continue;
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(pr.name,16,TEXT,true));
            card.addView(tv(pr.note,13,SUB,false),lp(-1,-2,4));
            if(!pr.keyUrl.isEmpty()){
                TextView link=tv("免费申请："+pr.keyUrl,13,ACCENT,false);
                link.setOnClickListener(v->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(pr.keyUrl))));
                card.addView(link,lp(-1,-2,6));
            }
            if(pr.id.equals("ollama")){
                EditText base=input("Ollama 地址，如 http://192.168.1.10:11434/v1",false);
                base.setText(store.prefs.getString("ollama_base",pr.base));
                base.setOnFocusChangeListener((v,has)->{
                    if(!has){ store.saveOllamaBase(base.getText().toString()); refreshCurrent.run(); }
                });
                fields.put("ollama_base",base);
                card.addView(base,lp(-1,-2,10));
            } else {
                EditText key=input("粘贴 API Key",false);
                key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
                key.setText(store.apiKey(pr.id));
                fields.put(pr.id,key);
                card.addView(key,lp(-1,-2,10));
                TextView st=tv(Store.maskedKey(store.apiKey(pr.id)),12,SUB,false);
                keyStatus.put(pr.id,st);
                card.addView(st,lp(-1,-2,6));
                final String pid=pr.id;
                key.addTextChangedListener(new android.text.TextWatcher(){
                    public void beforeTextChanged(CharSequence c,int a,int b,int d){}
                    public void onTextChanged(CharSequence c,int a,int b,int d){}
                    public void afterTextChanged(android.text.Editable e){
                        if(e.toString().trim().length()>=10){ store.saveKey(pid,e.toString());
                            st.setText(Store.maskedKey(store.apiKey(pid)));
                            // v0.7.47 首次保存 AMD Key 弹一次注意事项确认
                            if(pid.equals("amd")&&!store.prefs.getBoolean("amd_notice_shown",false)){
                                store.prefs.edit().putBoolean("amd_notice_shown",true).apply();
                                new AlertDialog.Builder(MainActivity.this).setTitle("AMD 免费额度须知")
                                    .setMessage("只用免费基础档：每天1.0点、约20次/分钟、零点重置。\n\n千万不要打开积分兑换/翻倍档开关，开了当天第一次请求扣1个云平台积分。\n\n新账号送100开发者积分，第一次建Key前先只兑1分拿优惠码，再到控制台兑换，其余保留。\n\nBeta服务不适合生产、禁止转售，模型以接口列表为准。不绑卡不付费。")
                                    .setPositiveButton("知道了",null).show();
                            } }
                    }
                });
                key.setOnFocusChangeListener((v,has)->{
                    if(!has){ // 失焦即保存，不依赖保存按钮
                        store.saveKey(pid,key.getText().toString());
                        st.setText(Store.maskedKey(store.apiKey(pid)));
                        refreshCurrent.run();
                    }
                });
            }
            keysFold.addView(card,lp(-1,-2,14));
        }
        TextView testResult=tv("",14,SUB,false);
        Runnable saveAll=()->{
            Providers.Provider pr=Providers.ALL[provSpin.getSelectedItemPosition()];
            String model=pr.models[Math.max(0,modelSpin.getSelectedItemPosition())];
            Map<String,String> vals=new HashMap<>();
            for(Map.Entry<String,EditText> e:fields.entrySet())
                vals.put(e.getKey(),e.getValue().getText().toString());
            boolean ok=store.saveModelAndKeys(pr.id,model,vals);
            // 回读校验并刷新状态（只显示尾号，不露完整 Key）
            for(Map.Entry<String,TextView> e:keyStatus.entrySet())
                e.getValue().setText(Store.maskedKey(store.apiKey(e.getKey())));
            refreshCurrent.run();
            if(ok) toast("已保存全部配置："+pr.name+" / "+model);
            else toast("保存失败，请重试");
        };
        Button save=btn("保存全部配置（服务商+模型+Key）",PRIMARY,ON_PRIMARY);
        save.setOnClickListener(v->saveAll.run());
        col.addView(save,lp(-1,-2,20));
        Button test=btn("测试连接",CARD,TEXT);
        test.setOnClickListener(v->{
            saveAll.run();
            test.setEnabled(false); test.setText("正在测试连接…");
            testResult.setText("正在用当前服务商+模型+Key 发一条测试请求…");
            io.execute(()->{
                try{
                    String r=ChatClient.testConnection(store);
                    runOnUiThread(()->{ test.setEnabled(true); test.setText("测试连接");
                        testResult.setText(r); refreshCurrent.run(); toast("连接成功"); });
                }catch(Exception e){
                    runOnUiThread(()->{ test.setEnabled(true); test.setText("测试连接");
                        testResult.setText(e.getMessage()); refreshCurrent.run(); });
                }
            });
        });
        col.addView(test,lp(-1,-2,12));
        col.addView(testResult,lp(-1,-2,10));
        // v0.7.26 本地模型与互联
        LinearLayout localFold=foldSection(col,"本地模型（免费）",false);
        localFold.addView(tv("方式一 Ollama（推荐，真能驱动全部工具）：电脑装 Ollama 并拉一个模型（如 qwen2.5:7b），手机和电脑连同一 WiFi，上面 Ollama 卡片填电脑地址如 http://192.168.1.10:11434（不用加 /v1 也行），点下面按钮自动拉模型列表并选中，服务商切到 Ollama 即可。本地模型同样能调子Agent并行、网页搜索、文件发现、代码探索；小模型工具调用弱于云端大模型，7B 以上更稳。",14,SUB,false),lp(-1,-2,6));
        Button ollamaFetch=btn("拉取 Ollama 模型列表并自动选用",CARD,TEXT);
        ollamaFetch.setOnClickListener(v->{
            EditText baseF=fields.get("ollama_base");
            String addr=baseF!=null?baseF.getText().toString():store.prefs.getString("ollama_base","");
            store.saveOllamaBase(AgentPlus.ollamaBaseV1(addr));
            ollamaFetch.setEnabled(false); ollamaFetch.setText("正在拉模型列表…");
            io.execute(()->{
                try{
                    java.util.List<String> ms=AgentPlus.ollamaModels(addr);
                    runOnUiThread(()->{ ollamaFetch.setEnabled(true); ollamaFetch.setText("拉取 Ollama 模型列表并自动选用");
                        if(ms.isEmpty()){ testResult.setText("Ollama 连上了但还没拉模型，电脑上先运行 ollama pull qwen2.5:7b。"); return; }
                        store.setModel("ollama",ms.get(0));
                        testResult.setText("Ollama 已连上，模型："+ms+"，已自动选用 "+ms.get(0)+"。现在聊天就是本地模型驱动。");
                        refreshCurrent.run(); toast("已切换到 Ollama 本地模型"); });
                }catch(Exception e){
                    runOnUiThread(()->{ ollamaFetch.setEnabled(true); ollamaFetch.setText("拉取 Ollama 模型列表并自动选用");
                        testResult.setText(e.getMessage()); });
                }
            });
        });
        localFold.addView(ollamaFetch,lp(-1,-2,12));
        localFold.addView(tv("方式二 手机本机模型（已集成，真离线运行）",16,TEXT,true),lp(-1,-2,20));
        localFold.addView(tv("选型结论：主推 Qwen2.5-1.5B-Instruct（约1.12GB），同级中文和工具调用最稳、Apache-2.0 免费开源；轻量备选 Qwen2.5-0.5B（约0.49GB）更快省空间；更好用的大模型可选 Qwen2.5-3B（约2.1GB，更聪明但更慢、吃内存，下不下你决定）。推理引擎 llama.cpp 已打包进安装包，模型一键下载到手机（魔搭国内源优先、断点续传、下载后校验），下完自动启用，没网没 Key 也能聊天办事。实话：小模型工具调用弱于云端大模型，复杂任务切硅基免费云端或 Ollama 更稳。",14,SUB,false),lp(-1,-2,6));
        final TextView localStatus=tv(LocalModel.statusText(this),13,SUB,false);
        localFold.addView(localStatus,lp(-1,-2,10));
        addLocalModelDownloads(localFold,localStatus,r->testResult.setText(r),refreshCurrent);
        Button tryLocal=btn("试聊一句（本机模型）",PRIMARY,ON_PRIMARY);
        tryLocal.setOnClickListener(v->{ tryLocal.setEnabled(false); tryLocal.setText("本机模型思考中…");
            io.execute(()->{
                String r;
                try{
                    java.util.List<String[]> h=new java.util.ArrayList<>();
                    h.add(new String[]{"user","你好，用一句话介绍你自己，再说说你能帮我干什么。"});
                    r=LocalModel.chat(this,store,h,null);
                }catch(Exception e){ r=e.getMessage(); }
                final String fr=r;
                runOnUiThread(()->{ tryLocal.setEnabled(true); tryLocal.setText("试聊一句（本机模型）");
                    testResult.setText("本机模型试聊："+fr); });
            }); });
        localFold.addView(tryLocal,lp(-1,-2,12));
        localFold.addView(tv("小白之间互联在底部「互联 → 身份与好友互联」（扫码加好友/跨网/局域网/备份）。",13,SUB,false),lp(-1,-2,16));
        // 连接器 API
        LinearLayout apiFold=foldSection(col,"连接器官方 API（可选）",false);
        apiFold.addView(tv("微博/淘宝/京东/支付宝等开放平台的 AppKey/AppID 填在这里（自己申请，仅存本地）。不填也不影响「连接器」页的网页直连。",14,SUB,false),lp(-1,-2,6));
        Map<String,EditText> apiFields=new HashMap<>();
        String[][] apiSlots={{"weibo","微博 AppKey","https://open.weibo.com/"},
            {"taobao","淘宝 AppKey","https://open.taobao.com/"},
            {"jd","京东 AppKey","https://jos.jd.com/"},
            {"alipay","支付宝 AppID","https://open.alipay.com/"}};
        for(String[] slot:apiSlots){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(slot[1],16,TEXT,true));
            TextView link=tv("申请："+slot[2],13,ACCENT,false);
            final String url=slot[2];
            link.setOnClickListener(v->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))));
            card.addView(link,lp(-1,-2,6));
            EditText f=input("粘贴 "+slot[1]+"（可选）",false);
            f.setText(store.prefs.getString("api_"+slot[0],""));
            apiFields.put(slot[0],f);
            card.addView(f,lp(-1,-2,10));
            apiFold.addView(card,lp(-1,-2,14));
        }
        Button saveApi=btn("保存 API 配置",CARD,TEXT);
        saveApi.setOnClickListener(v->{
            android.content.SharedPreferences.Editor ed=store.prefs.edit();
            for(Map.Entry<String,EditText> e:apiFields.entrySet())
                ed.putString("api_"+e.getKey(),e.getValue().getText().toString().trim());
            ed.apply(); toast("API 配置已保存（仅存本地）");
        });
        apiFold.addView(saveApi,lp(-1,-2,16));
        foldSection(col,"关于小白",false).addView(tv("关于：小白 v0.7.51。附件菜单相机/照片/视频/文件，选中预览可逐个删；版本更新不破坏已配置的在线/离线模型。好友列表只显示头像和备注名，点开才出菜单；本地+在线双模型可同时用（本地快答、在线保质）。管理员页：导入官方群发私钥后，设置→我的账户出现「管理员」菜单（普通用户看不到），实时看小白用户数量与官网下载量（GitHub 真实计数），均按安卓/iOS/Windows/macOS 分类。官方公告：作者可签名群发新版本介绍等公告给所有用户，冒充公告验签不过会被丢弃，设置里可关接收。双批准技能分享：技能可分享给好友或向好友索取，双方都批准才生效。名片分享：身份与好友互联的二维码可生成名片图分享给微信/QQ好友。官网扫描更新：小白自己去官网看最新安装包，有新版提醒更新。语音通话提速：本机秒答、逐句早播、打断即停。本机小脑内置：闲聊/时间/计算/换算/提醒笔记等简单问题在本机毫秒直答不走云端，复杂问题再走免费大模型。单个助手，界面与 Muse 一致（主聊天/动态/点子/目标/小白互联功能，更多：资源库/连接器/创建空间，旁聊），"
            +"连接器直连微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/汽水音乐。"
            +"体验与架构为原创高仿实现，大脑是你自选的免费大模型。没填 Key 时把模型改成「演示模式」可先体验全部流程。",13,SUB,false),lp(-1,-2,16));
        setPage("settings",settingsShell("模型配置",col,false));
    }

    // ================= 语音与附件 =================
    void startVoice(final boolean forCall){
        if(dictating){ stopDictation(); return; }
        if(recording){ stopRecordingAndTranscribe(forCall); return; }
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED){
            pendingVoiceForCall=forCall;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},2);
            toast("请先允许录音权限");
            return;
        }
        if(forCall){ startRealTimeCall(); return; }
        // 聊天麦克风：实时听写。系统识别带中间结果；否则 VAD 分段转写实时追加到输入框，再点一次停。
        if(SpeechRecognizer.isRecognitionAvailable(this)) startSystemVoice(false,false);
        else if(SttClient.hasUsableKey(store)) startVadDictation();
        else startRecording(false);
    }
    @Override public void onRequestPermissionsResult(int code,String[] perms,int[] results){
        super.onRequestPermissionsResult(code,perms,results);
        if(code==2 && pendingVoiceForCall!=null){
            boolean forCall=pendingVoiceForCall; pendingVoiceForCall=null;
            if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED){
                if(forCall && callActive) startRealTimeCall(); else startVoice(forCall);
            }
            else toast("没有录音权限，语音用不了。可以在系统设置里给小白开麦克风权限。");
        }
    }
    void startSystemVoice(final boolean forCall, final boolean retried){
        if(forCall) setCallState("聆听中");
        else toast("请说话…");
        SpeechRecognizer sr=SpeechRecognizer.createSpeechRecognizer(this);
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
        sr.setRecognitionListener(new RecognitionListener(){
            public void onReadyForSpeech(Bundle p){}
            public void onBeginningOfSpeech(){}
            public void onRmsChanged(float v){}
            public void onBufferReceived(byte[] b){}
            public void onEndOfSpeech(){}
            public void onError(int e){
                sr.destroy();
                // 系统识别不可用/出错时自动改走录音+云端转文字
                if(!retried){ startRecording(forCall); }
                else {
                    toast("没听清，再点麦克风试一次");
                    if(forCall) setCallState("聆听中");
                }
            }
            public void onResults(Bundle results){
                ArrayList<String> texts=results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if(texts!=null && !texts.isEmpty() && !texts.get(0).trim().isEmpty())
                    onVoiceText(forCall,texts.get(0).trim());
                else if(forCall){ toast("没听清，再说一次"); setCallState("聆听中"); }
                sr.destroy();
            }
            public void onPartialResults(Bundle p){
                ArrayList<String> texts=p.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if(texts!=null && !texts.isEmpty() && chatInput!=null && !forCall){
                    chatInput.setText(texts.get(0));
                    chatInput.setSelection(chatInput.getText().length());
                }
            }
            public void onEvent(int t,Bundle p){}
        });
        try{ sr.startListening(i); }
        catch(Exception e){ sr.destroy(); startRecording(forCall); }
    }
    void onVoiceText(boolean forCall,String text){
        if(forCall && callActive) callTurn(text);
        else if(chatInput!=null){
            chatInput.setText(text);
            chatInput.setSelection(chatInput.getText().length());
        }
    }
    /** 无系统语音识别时：应用内录音（m4a），再用免费服务商 Key 云端转文字。 */
    void startRecording(final boolean forCall){
        if(!SttClient.hasUsableKey(store)){
            String hint=SttClient.noKeyHint(store);
            toast(hint);
            if(forCall) setCallState("聆听中");
            return;
        }
        try{
            recordFile=new File(getCacheDir(),"voice.m4a");
            recorder=new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(16000);
            recorder.setAudioChannels(1);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setOutputFile(recordFile.getAbsolutePath());
            recorder.prepare(); recorder.start();
            recording=true; recordStartMs=System.currentTimeMillis();
            if(forCall){
                if(callMicBtn!=null) callMicBtn.setText("说完了");
                setCallState("聆听中");
            } else toast("正在录音…说完再点一次麦克风");
            uiHandler.postDelayed(new Runnable(){ public void run(){
                if(!recording) return;
                long sec=(System.currentTimeMillis()-recordStartMs)/1000;
                int amp=0; try{ amp=recorder==null?0:recorder.getMaxAmplitude(); }catch(Exception ignored){}
                int bars=Math.min(10,amp/3000);
                StringBuilder wave=new StringBuilder();
                for(int k=0;k<10;k++) wave.append(k<bars?"▮":"▯");
                if(forCall) setCallState("聆听中");
                if(sec>=60){ stopRecordingAndTranscribe(forCall); return; }
                uiHandler.postDelayed(this,300);
            }},300);
        }catch(Exception e){
            recording=false; stopRecordingQuiet();
            toast("录音启动失败：检查麦克风权限，或重启小白再试。");
            if(forCall) setCallState("聆听中");
        }
    }
    void stopRecordingQuiet(){
        if(recorder!=null){
            try{ recorder.stop(); }catch(Exception ignored){}
            try{ recorder.release(); }catch(Exception ignored){}
            recorder=null;
        }
        recording=false;
        if(callMicBtn!=null) callMicBtn.setText("说话");
    }
    void stopRecordingAndTranscribe(final boolean forCall){
        long dur=System.currentTimeMillis()-recordStartMs;
        stopRecordingQuiet();
        if(dur<800){
            toast("录音太短了，说完整一句话再点「说完了」。");
            if(forCall) setCallState("聆听中");
            return;
        }
        if(forCall) setCallState("思考中");
        else toast("正在把语音转成文字…");
        final File audio=recordFile;
        io.execute(()->{
            try{
                String text=SttClient.transcribe(store,audio);
                runOnUiThread(()->onVoiceText(forCall,text));
            }catch(Exception e){
                runOnUiThread(()->{
                    toast(e.getMessage());
                    if(forCall) setCallState("聆听中");
                });
            }
        });
    }
    void startVadDictation(){
        dictating=true;
        toast("实时听写中…说话就行，再点麦克风结束");
        vadListener=new LiveVoice.VadListener(new LiveVoice.Listener(){
            public void onState(String st){}
            public void onUserText(String text,boolean fin){}
            public void onAssistantText(String text,boolean fin){}
            public void onSegment(byte[] wav){
                io.execute(()->{
                    try{
                        String text=SttClient.transcribeBytes(store,wav,"voice.wav","audio/wav");
                        runOnUiThread(()->{
                            if(chatInput==null) return;
                            String cur=chatInput.getText().toString();
                            chatInput.setText(cur.isEmpty()?text:cur+text);
                            chatInput.setSelection(chatInput.getText().length());
                        });
                    }catch(Exception ignored){}
                });
            }
            public void onLevel(float lv){}
            public void onError(String msg){ runOnUiThread(()->toast(msg)); }
        });
        vadListener.start();
    }
    void stopDictation(){
        dictating=false;
        if(vadListener!=null){ vadListener.stop(); vadListener=null; }
        toast("听写结束");
    }
    void pickImage(){ pickAttachments("photo","image/*",10); }
    /** 资源库「添加文件」旧入口：选文件存资源库（请求码 11）。 */
    void pickFile(){
        Intent i=new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        startActivityForResult(Intent.createChooser(i,"选择文件"),11);
    }
    /** v0.7.39 照片/视频/文件多选（系统选择器，无需存储权限，华为/卓易通可用）。 */
    void pickAttachments(String kind,String type,int requestCode){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(type);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{ startActivityForResult(i,requestCode); }
        catch(Exception e){
            Intent fallback=new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType(type);
            fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
            startActivityForResult(Intent.createChooser(fallback,"选择"),requestCode);
        }
    }
    /** v0.7.39 相机：调系统相机拍照，照片落本机 files/ 后进附件预览。 */
    void takePhoto(){
        try{
            File dir=new File(getFilesDir(),"files"); dir.mkdirs();
            cameraPhotoFile=new File(dir,"attach_camera_"+System.currentTimeMillis()+".jpg");
            Intent i=new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            Uri uri=FileShareProvider.uriFor(cameraPhotoFile);
            i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT,uri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(android.content.ClipData.newUri(getContentResolver(),"photo",uri));
            startActivityForResult(i,13);
        }catch(Exception e){ toast("打不开相机："+e.getMessage()); }
    }
    String queryName(Uri uri){
        String name=null;
        try{
            android.database.Cursor c=getContentResolver().query(uri,null,null,null,null);
            if(c!=null){
                if(c.moveToFirst()){
                    int idx=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if(idx>=0) name=c.getString(idx);
                }
                c.close();
            }
        }catch(Exception ignored){}
        return name==null?"文件":name;
    }
    static String safeAttachName(String name,String kind){
        String n=name==null?"":name.replaceAll("[^\\p{L}\\p{N}._-]","_");
        if(n.isEmpty()||n.equals(".")||n.equals(".."))
            n=kind+(kind.equals("video")?".mp4":kind.equals("photo")?".jpg":".bin");
        if(n.length()>80){
            int dot=n.lastIndexOf('.');
            n=dot>0? n.substring(0,Math.min(60,dot))+n.substring(dot) : n.substring(0,80);
        }
        return n;
    }
    /** 把选中的附件真复制到本机 files/（聊天显示/文件卡打开都靠它），生成缩略图。 */
    Attachment importAttachment(String kind,Uri uri,File srcFile) throws Exception{
        String name=srcFile!=null?srcFile.getName():queryName(uri);
        File dir=new File(getFilesDir(),"files"); dir.mkdirs();
        File dest=new File(dir,"attach_"+System.currentTimeMillis()+"_"
            +Math.abs((name+System.nanoTime()).hashCode())+"_"+safeAttachName(name,kind));
        InputStream is=srcFile!=null?new java.io.FileInputStream(srcFile)
            :getContentResolver().openInputStream(uri);
        if(is==null) throw new Exception("文件读不出来");
        FileOutputStream fos=new FileOutputStream(dest);
        byte[] buf=new byte[65536]; int n;
        while((n=is.read(buf))>0) fos.write(buf,0,n);
        is.close(); fos.close();
        Attachment a=new Attachment(kind,name,dest.getAbsolutePath());
        a.mime=uri!=null?getContentResolver().getType(uri):FileMaker.mimeOf(name);
        if(kind.equals("photo")||kind.equals("camera")){
            Bitmap bmp=decodeSampled(dest,1568); // v0.7.50 长边1568，细节不糊
            if(bmp==null) throw new Exception("图片读不出来");
            a.thumb=decodeSampled(dest,384);
            ByteArrayOutputStream baos=new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG,85,baos);
            a.base64=Base64.encodeToString(baos.toByteArray(),Base64.NO_WRAP);
            store.addResource("image",name,dest.getAbsolutePath());
        }else if(kind.equals("video")){
            try{
                android.media.MediaMetadataRetriever mmr=new android.media.MediaMetadataRetriever();
                mmr.setDataSource(dest.getAbsolutePath());
                Bitmap frame=mmr.getFrameAtTime(0);
                if(frame!=null){
                    a.thumb=Bitmap.createScaledBitmap(frame,
                        Math.min(384,frame.getWidth()),
                        Math.max(1,frame.getHeight()*Math.min(384,frame.getWidth())/Math.max(1,frame.getWidth())),true);
                    ByteArrayOutputStream baos=new ByteArrayOutputStream();
                    a.thumb.compress(Bitmap.CompressFormat.JPEG,80,baos);
                    a.base64=Base64.encodeToString(baos.toByteArray(),Base64.NO_WRAP);
                }
                mmr.release();
            }catch(Exception ignored){}
            store.addResource("video",name,dest.getAbsolutePath());
        }else{
            // 文本类文件摘录内容给模型看；二进制不编造
            if(dest.length()<=2*1024*1024 && isTextLike(name,a.mime)){
                byte[] data=new byte[(int)Math.min(dest.length(),60000)];
                java.io.FileInputStream fis=new java.io.FileInputStream(dest);
                int read=fis.read(data); fis.close();
                if(read>0){
                    String text=new String(data,0,read,"UTF-8")
                        .replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]","");
                    a.text=text.length()>12000?text.substring(0,12000)+"…":text;
                }
            }
            store.addResource("file",name,dest.getAbsolutePath());
        }
        return a;
    }
    static boolean isTextLike(String name,String mime){
        if(mime!=null && (mime.startsWith("text/")||mime.contains("json")||mime.contains("xml"))) return true;
        String low=name.toLowerCase(Locale.ROOT);
        return low.matches(".*\\.(txt|md|csv|json|xml|log|java|py|js|html|css)$");
    }
    static Bitmap decodeSampled(File f,int max){
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(f.getAbsolutePath(),bounds);
        int sample=1;
        while(bounds.outWidth/sample>max || bounds.outHeight/sample>max) sample*=2;
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inSampleSize=sample;
        return BitmapFactory.decodeFile(f.getAbsolutePath(),opts);
    }
    void addAttachmentsAsync(final String kind,final List<Uri> uris,final File srcFile){
        io.execute(()->{
            int ok=0; String err=null;
            if(srcFile!=null){
                try{
                    Attachment a=importAttachment(kind,null,srcFile);
                    runOnUiThread(()->{ pendingAttachments.add(a); refreshComposer(); });
                    ok++;
                }catch(Exception e){ err=e.getMessage(); }
            }
            for(Uri uri:uris){
                try{
                    Attachment a=importAttachment(kind,uri,null);
                    runOnUiThread(()->{ pendingAttachments.add(a); refreshComposer(); });
                    ok++;
                }catch(Exception e){ err=e.getMessage(); }
            }
            final int fok=ok; final String ferr=err;
            runOnUiThread(()->{
                if(fok==0 && ferr!=null) toast("附件没加上："+ferr);
            });
        });
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==7281){ handleScanResult(requestCode,resultCode,data); return; }
        if(resultCode!=RESULT_OK) return;
        if(requestCode==13){ // 相机拍照
            if(cameraPhotoFile!=null && cameraPhotoFile.exists() && cameraPhotoFile.length()>0)
                addAttachmentsAsync("camera",new ArrayList<Uri>(),cameraPhotoFile);
            else toast("没拍到照片，再试一次");
            return;
        }
        if(data==null) return;
        if(requestCode==10||requestCode==12||requestCode==14){
            List<Uri> uris=new ArrayList<>();
            if(data.getClipData()!=null)
                for(int i=0;i<data.getClipData().getItemCount();i++)
                    if(data.getClipData().getItemAt(i).getUri()!=null)
                        uris.add(data.getClipData().getItemAt(i).getUri());
            if(uris.isEmpty() && data.getData()!=null) uris.add(data.getData());
            if(uris.isEmpty()) return;
            String kind=requestCode==10?"photo":requestCode==12?"video":"file";
            addAttachmentsAsync(kind,uris,null);
            return;
        }
        if(data.getData()==null) return;
        final Uri uri=data.getData();
        if(requestCode==11){ // 资源库添加文件（旧入口）
            io.execute(()->{
                try{
                    String name=queryName(uri);
                    InputStream is=getContentResolver().openInputStream(uri);
                    ByteArrayOutputStream baos=new ByteArrayOutputStream();
                    byte[] buf=new byte[8192]; int n,total=0;
                    while((n=is.read(buf))>0 && total<200_000){ baos.write(buf,0,n); total+=n; }
                    is.close();
                    String text=new String(baos.toByteArray(),"UTF-8");
                    String printable=text.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]","");
                    store.addResource("file",name,
                        printable.length()>20000?printable.substring(0,20000)+"…":printable);
                    runOnUiThread(()->{ toast("已存入资源库："+name);
                        if(pageId.equals("library")) showLibrary(); });
                }catch(Exception e){
                    runOnUiThread(()->toast("出错了："+e.getMessage()));
                }
            });
        }
    }
}
