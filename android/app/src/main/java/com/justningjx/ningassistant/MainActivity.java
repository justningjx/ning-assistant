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
    // 当前会话（主聊天或旁聊）
    Store.Conversation conv;
    LinearLayout chatMsgs; ScrollView chatScroll; EditText chatInput;
    XiaobaiView chatMascot, headerMascot;
    TextView headerNamePill; TextView headerStatusPill; String headerBaseName="小白";
    View emptyHero; View emptyOptions; // v0.6.2 有消息后隐藏空状态
    boolean inSettingsSub=false, unlocked=false;
    // 语音通话（悬浮层，叠在聊天界面上方）
    volatile boolean callActive = false;
    volatile boolean callMuted=false, callExpanded=true, geminiSuspendedByMute=false;
    volatile int callEpoch=0;
    String callStateText="聆听中";
    String pendingCallGreeting=null; int avatarAskIdx=0; // v0.7.14 点头像说话：先问用户想干什么
    TextView callStatus; XiaobaiView callMascot;
    LiveVoice.GeminiLive geminiLive; LiveVoice.VadListener vadListener;
    volatile boolean vadBusy=false, dictating=false;
    volatile java.util.function.Consumer<String> earlySpeakSink=null; // v0.6.2 通话逐句早播
    final StringBuilder liveUserBuf=new StringBuilder(), liveAsstBuf=new StringBuilder();
    final java.util.Set<Thread> callThreads=Collections.synchronizedSet(new java.util.HashSet<Thread>());
    // 浮动任务卡 + 真实取消：cancelEpoch 失效旧任务结果，工作线程可中断
    LinearLayout taskCard; TextView taskTitleView, taskStepView;
    volatile int cancelEpoch=0;
    int activeTasks=0, taskSeq=0;
    String taskTitleText="", taskStepText="";
    String curActivityId=null, pendingActivityTitle=""; // v0.7.6 活动页记录
    // v0.7.8 人生大事记：自传回忆模式 + 习惯判定（不想被打扰绝不话唠，喜欢聊才主动）
    boolean bioActive=false, bioAwaitingConsent=false, bioPromptedThisCall=false;
    String bioTopic="童年记忆", bioStage=""; int bioTurn=0, bioShortTurns=0;
    volatile long lastCallActivityMs=0, callStartMs=0;
    final java.util.Set<Thread> taskThreads=Collections.synchronizedSet(new java.util.HashSet<Thread>());
    // 声音设置卡：试听选择与当前启用分开
    String previewVoiceId=null, currentVoiceId=null;
    LinearLayout voiceOptionsBox; TextView voiceCardSub; Icons previewIcon;
    MediaPlayer previewPlayer; volatile boolean previewing=false;
    final Object previewLock=new Object();

    static final String[][] MENU = {
        {"chat","chat","主聊天"},
        {"feed","feed","动态"},
        {"ideas","bulb","点子"},
        {"goals","goal","目标"},
        {"connect","connect","小白互联功能"},
    };
    static final String[][] MORE = {
        {"autobiography","library","人生大事记"},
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
            BG=0xFF101014; CARD=0xFF1C1C22; CARD2=0xFF26262E; TEXT=0xFFF5F5F7;
            SUB=0xFF9A9AA2; ACCENT=0xFF2DD4BF; MINE=0xFF26262E;
            PILL=0xFF26262E; BTN=0xFF26262E; PRIMARY=0xFFF5F5F7; ON_PRIMARY=0xFF111111; LINE=0xFF2A2A32;
        } else {
            BG=0xFFFFFFFF; CARD=0xFFF5F5F7; CARD2=0xFFEDEEF0; TEXT=0xFF111111;
            SUB=0xFF8A8A8E; ACCENT=0xFF0F766E; MINE=0xFFEDEEF0;
            PILL=0xFFEDEEF0; BTN=0xFFF1F1F3; PRIMARY=0xFF111111; ON_PRIMARY=0xFFFFFFFF; LINE=0xFFE8E8EA;
        }
    }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    GradientDrawable round(int color,int radius){
        GradientDrawable g=new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radius)); return g;
    }
    GradientDrawable circle(int color){
        GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(color); return g;
    }
    TextView tv(String s,int size,int color,boolean bold){
        // 中央显示守卫：任何路径（聊天/惊喜/点子/动态/简报）的文本都不显示 null 刷屏
        TextView t=new TextView(this); t.setText(JsonText.clean(s)); t.setTextSize(size); t.setTextColor(color);
        if(bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    Button btn(String s,int bg,int fg){
        Button b=new Button(this); b.setText(s); b.setTextColor(fg); b.setTextSize(15);
        b.setBackground(round(bg,14)); b.setAllCaps(false);
        b.setPadding(dp(14),dp(10),dp(14),dp(10)); return b;
    }
    Button iconBtn(String s,int size){
        Button b=btn(s,BG,TEXT); b.setTextSize(size);
        b.setBackground(circle(CARD)); b.setPadding(0,0,0,0);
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
        f.setBackground(circle(bg));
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
        ScrollView s=new ScrollView(this); s.setBackgroundColor(BG);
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
        if(speaker!=null){ // v0.7.6 聊天说话也嘴巴张合摇头晃脑，说完恢复
            setMascotState(XiaobaiView.State.TALKING);
            speaker.speakAsync(phrase,new VoiceSpeaker.Listener(){
                public void onSpeakingStart(){ runOnUiThread(()->setMascotState(XiaobaiView.State.TALKING)); }
                public void onSpeakingDone(boolean spoke){ runOnUiThread(()->setMascotState(XiaobaiView.State.IDLE)); }
                public void onError(String msg){ runOnUiThread(()->setMascotState(XiaobaiView.State.IDLE)); }
            });
        }
    }
    /** v0.7.14 点头像改成跟小白说话（大哥：点头像还是白屏，干脆点一下跟他说话，
        说话要问用户干什么）：不再出活动菜单/白屏，直接进语音通话，
        小白先开口问想干什么，说完自动聆听，用户直接回答就行。 */
    void tapAvatarToTalk(){
        String[] asks={"在呢，你想干什么？直接说就行。",
            "嗯，我在。想让我帮你干点什么？",
            "来啦，今天想聊点什么，或者有什么事交给我？"};
        String ask=asks[avatarAskIdx++ % asks.length];
        if(callActive){ // 已在通话：打断当前朗读/思考，问一句再接着听
            callEpoch++; ChatClient.cancelActive(); earlySpeakSink=null;
            synchronized(callThreads){ for(Thread t:new java.util.ArrayList<>(callThreads)) t.interrupt(); }
            if(speaker!=null) speaker.stop();
            vadBusy=false;
            if(vadListener!=null) vadListener.setPaused(true);
            setCallState("说话中"); setMascotState(XiaobaiView.State.TALKING);
            io.execute(()->{
                if(speaker!=null) speaker.speakBlocking(ask,callSpeakListener());
                if(callActive){
                    if(vadListener!=null) vadListener.setPaused(callMuted);
                    runOnUiThread(()->{ setCallState("聆听中"); setMascotState(XiaobaiView.State.LISTENING); });
                }
            });
            return;
        }
        pendingCallGreeting=ask;
        showVoiceCall();
    }
    /** 底部五页签（与截图一致）：主聊天 / 动态 / 点子 / 目标 / 互联。 */
    View bottomTabs(String active){
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(BG);
        View hair=new View(this); hair.setBackgroundColor(LINE);
        wrap.addView(hair,new LinearLayout.LayoutParams(-1,Math.max(1,dp(1))));
        LinearLayout bar=new LinearLayout(this);
        bar.setPadding(dp(18),dp(9),dp(18),dp(12));
        for(String[] t:TABS){
            LinearLayout item=new LinearLayout(this); item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            boolean sel=t[0].equals(active);
            item.addView(icon(t[1],30,sel?TEXT:SUB,sel));
            item.setContentDescription(t[2]); item.setClickable(true); item.setFocusable(true);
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
        root.setBackgroundColor(BG);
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
    /** v0.7.13 图层顺序不变式：content 最底、callLayer 中间、drawerLayer 最上。
        v0.7.12 showActivity 里 content.bringToFront() 把内容层提到最前，
        通话层/抽屉层从此被压在底下——打电话状态没了、好多按钮点了没反应。 */
    void ensureLayerOrder(){
        if(appRoot==null) return;
        if(content!=null) content.bringToFront();
        if(callLayer!=null) callLayer.bringToFront();
        if(drawerLayer!=null) drawerLayer.bringToFront();
        appRoot.requestLayout();
    }
    void setPage(String id, View v){
        pageId=id; content.removeAllViews(); content.addView(v); closeDrawer();
        ensureLayerOrder();
        // 通话中切页（活动页除外）通话状态必须还在：恢复通话层并重建（顶栏单头像规则）
        if(callActive && !"activity".equals(id)){
            buildCallOverlay();
            callLayer.setVisibility(View.VISIBLE);
            ensureLayerOrder();
        } else if(callActive && "activity".equals(id)){
            callLayer.setVisibility(View.GONE); // 活动菜单期间暂藏，关菜单/切页恢复
        }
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
            case "activity": showActivity(); break;
            case "autobiography": showAutobiography(); break;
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
        Birthdays.check(this); Birthdays.scheduleDaily(this); ChatClient.warmUp(store);
        LocalModel.autoEnsure(this); LocalModel.preloadResident(this); // v0.7.4 本地模型常驻内存 // v0.7.2 本地小模型预配置：打开即自动后台下载启用，不用配置 // 生日本机检查：当天问候/提前一天提醒
        speaker = new VoiceSpeaker(this, store); // 云端 CosyVoice 优先，系统朗读兜底
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(BG);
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
        panelRoot.setBackgroundColor(BG);
        ScrollView panelScroll=new ScrollView(this);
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
        drawerLayer.setVisibility(View.VISIBLE); ensureLayerOrder();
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

    /** v0.6.3 顶栏胶囊：名字 + 状态行（需要批准蓝字/正在思考·聆听中灰字），闲时只显示名字。 */
    void setWorkStatus(String activity){
        if(headerNamePill!=null) headerNamePill.setText(headerBaseName);
        if(headerStatusPill==null) return;
        if(activity==null || activity.isEmpty()){ headerStatusPill.setVisibility(View.GONE); return; }
        headerStatusPill.setText(activity);
        headerStatusPill.setTextColor(activity.contains("批准")?0xFF0A66E8:SUB);
        headerStatusPill.setVisibility(View.VISIBLE);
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

    // ================= 白色浮动任务卡（真实停止） =================
    FrameLayout.LayoutParams taskCardParams(){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,-2);
        p.gravity=Gravity.TOP; p.leftMargin=dp(14); p.rightMargin=dp(14); p.topMargin=dp(8);
        return p;
    }
    /** 浮在聊天上方的白卡：任务名粗体 + 当前步骤灰字 + 浅灰「停止」。 */
    LinearLayout buildTaskCard(){
        LinearLayout card=new LinearLayout(this); card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(round(dark?CARD:0xFFFFFFFF,22));
        card.setElevation(dp(6));
        card.setPadding(dp(16),dp(12),dp(12),dp(12));
        LinearLayout texts=new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
        taskTitleView=tv("",16,TEXT,true);
        taskTitleView.setSingleLine(true);
        taskTitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        taskStepView=tv("",13,SUB,false);
        taskStepView.setSingleLine(true);
        taskStepView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(taskTitleView);
        texts.addView(taskStepView,lp(-1,-2,2));
        card.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
        Button stop=btn("停止",dark?CARD2:0xFFECECEC,TEXT);
        stop.setTextSize(15);
        stop.setBackground(round(dark?CARD2:0xFFECECEC,16));
        stop.setPadding(dp(18),dp(9),dp(18),dp(9));
        stop.setOnClickListener(v->stopCurrentTask());
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-2,-2);
        sp.leftMargin=dp(12);
        card.addView(stop,sp);
        card.setVisibility(View.GONE);
        taskCard=card;
        return card;
    }
    void refreshTaskCard(){
        if(taskCard==null) return;
        boolean show=activeTasks>0;
        taskCard.setVisibility(show?View.VISIBLE:View.GONE);
        if(show){
            if(taskTitleView!=null) taskTitleView.setText(taskTitleText);
            if(taskStepView!=null) taskStepView.setText(taskStepText);
        }
    }
    /** 开始一个可停止任务（模型请求/工具/朗读），返回当时的取消代次。须在主线程调用。 */
    int beginTask(String title,String step){
        activeTasks++; taskSeq++;
        taskTitleText=title; taskStepText=step;
        String at=("小白".equals(title) && !pendingActivityTitle.isEmpty())?pendingActivityTitle:title;
        curActivityId=store.addActivity(at,step); // v0.7.6 活动页：记一条任务
        refreshTaskCard();
        return cancelEpoch;
    }
    void updateTask(int epoch,String title,String step){
        if(epoch!=cancelEpoch || activeTasks<=0) return;
        taskTitleText=title; taskStepText=step;
        store.updateActivity(curActivityId,step,false);
        refreshTaskCard();
    }
    void endTask(int epoch){
        if(epoch!=cancelEpoch) return; // 已被「停止」统一复位
        store.updateActivity(curActivityId,"已完成",true); curActivityId=null;
        if(activeTasks>0) activeTasks--;
        if(activeTasks==0){ taskTitleText=""; taskStepText=""; }
        refreshTaskCard();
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
        store.updateActivity(curActivityId,"已停止",true); curActivityId=null;
        refreshTaskCard();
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
    /** 朗读并挂任务卡（自动朗读/长按朗读），停止按钮可真实打断。 */
    void speakWithTask(String text,String step){
        if(speaker==null || text==null || text.trim().isEmpty()) return;
        final int epoch=beginTask("语音朗读",step);
        final boolean[] ended={false};
        Runnable finish=()->runOnUiThread(()->{
            if(!ended[0]){ ended[0]=true; endTask(epoch); setMascotState(XiaobaiView.State.IDLE); }
        });
        speaker.speakAsync(text,new VoiceSpeaker.Listener(){
            public void onSpeakingStart(){ runOnUiThread(()->{ updateTask(epoch,"语音朗读",step); setMascotState(XiaobaiView.State.TALKING); }); }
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
        root.setBackgroundColor(BG);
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
        headerMascot=makeMascot(62,62,false); // v0.7.15 顶栏小白变大整改：84dp→62dp照Ning小巧比例，浅灰圆底+全身占圆高约92%不变
        headerMascot.setNingStyle(true);
        // v0.7.14 点小白头像直接跟小白说话：进通话先问想干什么，不再出菜单白屏
        headerMascot.setListener(new XiaobaiView.Listener(){
            public void onPoke(String phrase){ tapAvatarToTalk(); }
            public void onLongPress(){ if(!callActive) showVoiceCall(); }
        });
        headerMascot.setContentDescription("点一下跟小白说话");
        LinearLayout.LayoutParams hmp=new LinearLayout.LayoutParams(dp(62),dp(62));
        hmp.gravity=Gravity.CENTER_HORIZONTAL;
        center.addView(headerMascot,hmp);
        LinearLayout pill=new LinearLayout(this); pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        pill.setBackground(round(dark?CARD:0xFFFFFFFF,28)); // v0.7.7 胶囊照 Ning 更窄更圆
        pill.setElevation(dp(4));
        pill.setPadding(dp(12),dp(4),dp(12),dp(5)); // v0.7.15 胶囊随顶栏小白同步收小
        TextView namePill=tv(headerBaseName,15,TEXT,true); // v0.7.15
        headerNamePill=namePill;
        namePill.setGravity(Gravity.CENTER);
        namePill.setSingleLine(true);
        namePill.setEllipsize(android.text.TextUtils.TruncateAt.END);
        namePill.setMaxWidth(dp(160));
        pill.addView(namePill);
        TextView statusPill=tv("",13,SUB,false);
        headerStatusPill=statusPill;
        statusPill.setGravity(Gravity.CENTER);
        statusPill.setSingleLine(true);
        statusPill.setVisibility(View.GONE);
        pill.addView(statusPill,lp(-2,-2,1));
        pill.setClickable(true); pill.setOnClickListener(v->tapAvatarToTalk()); // v0.7.14 点名字胶囊也跟小白说话
        LinearLayout.LayoutParams pillLp=new LinearLayout.LayoutParams(-2,-2);
        pillLp.gravity=Gravity.CENTER_HORIZONTAL; pillLp.topMargin=dp(-2); // v0.7.7 胶囊只轻压圆底2dp，脚完整露在胶囊上方像 Ning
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
        chatScroll=new ScrollView(this);
        chatMsgs=new LinearLayout(this); chatMsgs.setOrientation(LinearLayout.VERTICAL);
        chatMsgs.setPadding(dp(16),dp(6),dp(16),dp(10));
        chatScroll.addView(chatMsgs);
        FrameLayout chatFrame=new FrameLayout(this);
        chatFrame.addView(chatScroll,new FrameLayout.LayoutParams(-1,-1));
        chatFrame.addView(buildTaskCard(),taskCardParams());
        refreshTaskCard();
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
                else { String d=Tools.stripProtocol(m[1]); if(!d.isEmpty()) addBubble("小白",d,false); }
            }
            scrollChat();
        }
        // 输入栏：圆角胶囊 + / 消息 / 麦克风（打字后变发送）
        LinearLayout inputBar=new LinearLayout(this); inputBar.setGravity(Gravity.CENTER_VERTICAL);
        inputBar.setBackground(round(CARD,32));
        inputBar.setPadding(dp(10),dp(7),dp(10),dp(7));
        LinearLayout.LayoutParams ibLp=new LinearLayout.LayoutParams(-1,-2);
        ibLp.leftMargin=dp(14); ibLp.rightMargin=dp(14); ibLp.topMargin=dp(4); ibLp.bottomMargin=dp(6);
        FrameLayout plus=new FrameLayout(this);
        plus.setLayoutParams(new LinearLayout.LayoutParams(dp(40),dp(40)));
        Icons plusIcon=icon("plus",23,TEXT,false);
        FrameLayout.LayoutParams plp=new FrameLayout.LayoutParams(dp(23),dp(23));
        plp.gravity=Gravity.CENTER; plus.addView(plusIcon,plp);
        plus.setClickable(true);
        plus.setOnClickListener(v->showPlusMenu());
        inputBar.addView(plus);
        chatInput=new EditText(this);
        chatInput.setHint("消息"); chatInput.setHintTextColor(SUB);
        chatInput.setTextColor(TEXT); chatInput.setTextSize(16);
        chatInput.setBackgroundColor(0x00000000);
        chatInput.setPadding(dp(6),dp(12),dp(6),dp(12));
        chatInput.setMaxLines(4);
        if(!chatDraft.isEmpty()){ chatInput.setText(chatDraft); chatInput.setSelection(chatDraft.length()); }
        inputBar.addView(chatInput,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout micOrSend=new FrameLayout(this);
        micOrSend.setLayoutParams(new LinearLayout.LayoutParams(dp(40),dp(40)));
        final Icons micIcon=icon("mic",22,TEXT,false);
        FrameLayout.LayoutParams mip=new FrameLayout.LayoutParams(dp(24),dp(24));
        mip.gravity=Gravity.CENTER; micOrSend.addView(micIcon,mip);
        micOrSend.setClickable(true);
        if(!chatDraft.trim().isEmpty()) micIcon.setIcon("send",TEXT,true);
        micOrSend.setOnClickListener(v->{
            String text=chatInput.getText().toString().trim();
            if(text.isEmpty() && pendingImageBase64==null){ startVoice(false); return; }
            chatInput.setText("");
            sendMessage(text.isEmpty()?"请看看这张图片":text);
        });
        chatInput.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){
                if(chatDraft.isEmpty() && s.length()>0){ ChatClient.warmUp(store); LocalModel.preloadResident(MainActivity.this); } // v0.7.4 预测预热：开始打字就预热连接+本地模型
                chatDraft=s.toString();
                boolean has=s.toString().trim().length()>0 || pendingImageBase64!=null;
                micIcon.setIcon(has?"send":"mic",TEXT,has);
            }
            public void afterTextChanged(Editable s){}
        });
        inputBar.addView(micOrSend);
        root.addView(inputBar,ibLp);
        root.addView(bottomTabs("chat"));
        setPage("chat",root);
    }
    void showPlusMenu(){
        final Dialog dialog=new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet=new LinearLayout(this); sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg=new GradientDrawable(); bg.setColor(BG);
        bg.setCornerRadii(new float[]{dp(26),dp(26),dp(26),dp(26),0,0,0,0});
        sheet.setBackground(bg);
        sheet.setPadding(dp(22),dp(12),dp(22),dp(26));
        View handle=new View(this); handle.setBackground(round(CARD2,3));
        LinearLayout.LayoutParams hlp=new LinearLayout.LayoutParams(dp(42),dp(5));
        hlp.gravity=Gravity.CENTER_HORIZONTAL;
        sheet.addView(handle,hlp);
        sheet.addView(tv("添加",19,TEXT,true),lp(-1,-2,16));
        String[][] rows={
            {"image","发图片","小白可以看图"},
            {"file","发文件","存入资源库"},
            {ttsOn?"speakerOff":"speaker",ttsOn?"关闭朗读回复":"开启朗读回复","小白读出回答"},
            {"phone","语音通话","和小白语音聊天"},
            {"gift","今日惊喜","小白的每日小点子"},
        };
        for(int i=0;i<rows.length;i++){
            final int idx=i;
            if(i>0){
                View div=new View(this); div.setBackgroundColor(LINE);
                LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)));
                dlp.leftMargin=dp(52);
                sheet.addView(div,dlp);
            }
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(2),dp(14),dp(2),dp(14));
            FrameLayout iconBox=new FrameLayout(this);
            iconBox.setBackground(circle(CARD));
            iconBox.setLayoutParams(new LinearLayout.LayoutParams(dp(42),dp(42)));
            Icons ic=icon(rows[i][0],21,TEXT,false);
            FrameLayout.LayoutParams icp=new FrameLayout.LayoutParams(dp(21),dp(21));
            icp.gravity=Gravity.CENTER; iconBox.addView(ic,icp);
            row.addView(iconBox);
            LinearLayout texts=new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(tv(rows[i][1],16,TEXT,false));
            texts.addView(tv(rows[i][2],12,SUB,false),lp(-1,-2,2));
            LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(0,-2,1);
            tlp.leftMargin=dp(14);
            row.addView(texts,tlp);
            row.setClickable(true);
            row.setOnClickListener(v->{
                dialog.dismiss();
                if(idx==0) pickImage();
                else if(idx==1) pickFile();
                else if(idx==2){ ttsOn=!ttsOn; store.prefs.edit().putBoolean("tts_on",ttsOn).apply(); if(!ttsOn && speaker!=null) speaker.stop();
                    toast(ttsOn?"朗读已开启":"朗读已关闭"); }
                else if(idx==3) showVoiceCall();
                else navigate("gift");
            });
            sheet.addView(row);
        }
        dialog.setContentView(sheet);
        Window w=dialog.getWindow();
        if(w!=null){
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams wp=w.getAttributes();
            wp.width=WindowManager.LayoutParams.MATCH_PARENT;
            wp.height=WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(wp);
        }
        dialog.show();
    }
    void scrollChat(){ if(chatScroll!=null) chatScroll.post(()->chatScroll.fullScroll(View.FOCUS_DOWN)); }
    /** 一条正在生成的回复：先是三点打字气泡，首字到达后换成正式气泡。 */
    static class ReplyHolder{
        View typing; TextView bubble; boolean finished=false;
        final View[] dots=new View[3];
        Runnable anim;
    }
    /** 独立浅灰三点打字气泡，三点轻微跳动；首字到达后由 finishTyping 移除。 */
    ReplyHolder addTypingBubble(){
        final ReplyHolder h=new ReplyHolder();
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bubble=new LinearLayout(this); bubble.setGravity(Gravity.CENTER_VERTICAL);
        bubble.setBackground(round(dark?CARD:0xFFECECEC,24));
        bubble.setPadding(dp(18),dp(15),dp(18),dp(15));
        for(int i=0;i<3;i++){
            View dot=new View(this);
            dot.setBackground(circle(dark?SUB:0xFF6B6B70));
            LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(dp(8),dp(8));
            if(i>0) dlp.leftMargin=dp(6);
            bubble.addView(dot,dlp);
            h.dots[i]=dot;
        }
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
        bp.gravity=Gravity.START; bp.rightMargin=dp(48);
        wrap.addView(bubble,bp);
        h.typing=wrap;
        chatMsgs.addView(wrap,lp(-1,-2,12));
        final long start=System.currentTimeMillis();
        h.anim=new Runnable(){
            public void run(){
                if(h.finished || h.typing.getParent()==null) return;
                double t=(System.currentTimeMillis()-start)/1000.0;
                for(int i=0;i<3;i++){
                    double wave=Math.max(0,Math.sin(t*5.2-i*0.9));
                    h.dots[i].setTranslationY(-(float)(wave*dp(3)));
                    h.dots[i].setAlpha(0.45f+(float)(wave*0.55));
                }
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
    /** 首字到达：去掉打字气泡，换上正式回复气泡（之后流式更新它）。 */
    TextView ensureReplyBubble(ReplyHolder h,String text){
        removeTyping(h);
        if(h.bubble==null || h.bubble.getParent()==null){
            h.bubble=addBubble("小白",text,false);
        } else {
            h.bubble.setText(text);
        }
        return h.bubble;
    }
    TextView bubbleInto(LinearLayout container,String who,String text,boolean mine){
        // v0.6.0：用户浅蓝右对齐、小白浅灰左对齐，大圆角，无小头像
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        TextView bubble=tv("",16,TEXT,false);
        bubble.setText(Markdown.render(text));
        bubble.setMovementMethod(LinkMovementMethod.getInstance());
        int bubbleColor=mine?(dark?0xFF1D3A52:0xFFCFE6FB):(dark?CARD:0xFFECECEC);
        bubble.setBackground(round(bubbleColor,24));
        bubble.setPadding(dp(16),dp(12),dp(16),dp(12));
        bubble.setTextIsSelectable(true);
        bubble.setOnLongClickListener(v->{
            String[] actions={"复制","朗读","收藏到资源库"};
            new AlertDialog.Builder(this).setItems(actions,(d,w)->{
                String plain=bubble.getText().toString();
                if(w==0){
                    android.content.ClipboardManager cm=(android.content.ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("小白",plain));
                    toast("已复制");
                } else if(w==1){
                    speakWithTask(plain,"正在朗读这条消息");
                } else {
                    store.addNote(plain);
                    toast("已收藏到资源库");
                }
            }).show();
            return true;
        });
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
        bp.gravity=mine?Gravity.END:Gravity.START;
        bp.leftMargin=mine?dp(56):0; bp.rightMargin=mine?0:dp(48);
        wrap.addView(bubble,bp);
        container.addView(wrap,lp(-1,-2,12));
        return bubble;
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
            b.setBackground(round(CARD,22)); b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            b.setPadding(dp(16),dp(11),dp(16),dp(11));
            b.setOnClickListener(v->{ chatMsgs.removeView(row); sendMessage(opt); });
            row.addView(b,lp(-1,-2,6));
        }
        setWorkStatus("需要批准"); chatMsgs.addView(row,lp(-1,-2,4)); scrollChat(); return row;
    }
    void setMascotState(XiaobaiView.State s){
        if(chatMascot!=null) chatMascot.setState(s);
        if(headerMascot!=null) headerMascot.setState(s);
        if(callMascot!=null) callMascot.setState(s);
    }

    void sendMessage(String text){
        hideEmptyState(); // v0.6.2 发消息后空状态消失
        final Store.Conversation c=conv;
        final String image=pendingImageBase64;
        if(pendingBitmap!=null){
            ImageView iv=new ImageView(this); iv.setImageBitmap(pendingBitmap);
            iv.setAdjustViewBounds(true); iv.setMaxHeight(dp(220));
            LinearLayout wrap=new LinearLayout(this); wrap.setGravity(Gravity.END);
            wrap.addView(iv,new LinearLayout.LayoutParams(dp(200),-2));
            chatMsgs.addView(wrap,lp(-1,-2,8));
        }
        pendingImageBase64=null; pendingBitmap=null;
        addBubble("我",text,true);
        String trimmed=text.trim();
        pendingBioUserText=trimmed;
        noteHabitSignal(trimmed); // v0.7.8 判定习惯：长讲述/明确表态更新习惯分
        if(handleBioChat(c,trimmed)) return; // v0.7.8 自传回忆/想聊别的陪聊（内部决定是否拦截）
        if(Autobiography.wantsBio(trimmed)){ c.messages.add(new String[]{"user",text}); store.upsertConversation(c);
            startBioChat(Autobiography.topicOf(trimmed),""); return; }
        if(trimmed.equals("先整理成书") && !store.lifeStories().isEmpty()){ exportBook(); return; }
        if(trimmed.startsWith("记住")){
            String fact=trimmed.substring(2).replaceFirst("^[：:，,\\s]+","");
            if(!fact.isEmpty()){
                store.addMemory(fact);
                c.messages.add(new String[]{"user",text});
                String reply="记住了："+fact+"\n以后聊天我会自然地用上。在「目标」页下方可以查看/删除记忆。";
                c.messages.add(new String[]{"assistant",reply});
                store.upsertConversation(c);
                addBubble("小白",reply,false);
                setMascotState(XiaobaiView.State.HAPPY);
                return;
            }
        }
        c.messages.add(new String[]{"user",text});
        store.upsertConversation(c);
        setMascotState(XiaobaiView.State.THINKING);
        setWorkStatus("正在思考");
        final ReplyHolder holder=addTypingBubble();
        pendingActivityTitle=text.trim().length()>24?text.trim().substring(0,24)+"…":text.trim();
        final int epoch=beginTask("小白","正在思考");
        Thread worker=new Thread(()->{
            try{
                String finalOut=agentLoop(c,image,holder,()->epoch!=cancelEpoch,true,epoch);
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
                    bubble.setText(Markdown.render(bubble.getText().toString()));
                    addOptions(Tools.parseOptions(finalOut));
                    setWorkStatus(null);
                    setMascotState(XiaobaiView.State.HAPPY);
                    endTask(epoch);
                    if(ttsOn && !display.isEmpty()) speakWithTask(display,"正在朗读回复");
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
                    ensureReplyBubble(holder,e.getMessage()==null?"出错了，再试一次。":e.getMessage());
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
    /**
     * 模型+工具循环。cancelled 为真时在每一步前后抛错放弃交付；
     * 模型连接由 ChatClient.cancelActive() 断开，工具结果返回后也会被丢弃。
     * holder 非空时流式更新聊天泡（首字前保持三点打字气泡）；
     * trackTask 时同步更新浮动任务卡步骤；通话中同步更新通话状态胶囊。
     */
    volatile String raceCloudOut=null; // v0.7.4 竞速云端胜出结果
    String agentLoop(Store.Conversation c,String image,ReplyHolder holder,
                     java.util.function.BooleanSupplier cancelled,
                     boolean trackTask,int epoch) throws Exception {
        // v0.6.4 延迟深挖：简单问题本地直答，不绕模型（省1-2轮模型往返约2-8秒）
        if(image==null && !c.messages.isEmpty()){
            String[] last=c.messages.get(c.messages.size()-1);
            if(last[0].equals("user")){
                String direct=LocalBrain.answer(this,store,last[1]); // v0.6.9 本机小脑毫秒直答
                if(direct!=null){
                    c.messages.add(new String[]{"assistant",direct});
                    store.upsertConversation(c);
                    java.util.function.Consumer<String> sink=earlySpeakSink;
                    if(sink!=null) sink.accept(direct);
                    if(holder!=null) runOnUiThread(()->ensureReplyBubble(holder,direct));
                    return direct;
                }
                // v0.7.4 回答缓存：相同问题秒回
                String cached=ChatClient.cacheGet(store,last[1]);
                if(cached!=null){
                    c.messages.add(new String[]{"assistant",cached}); store.upsertConversation(c);
                    java.util.function.Consumer<String> sinkC=earlySpeakSink; if(sinkC!=null) sinkC.accept(cached);
                    if(holder!=null) runOnUiThread(()->ensureReplyBubble(holder,cached));
                    return cached;
                }
                // v0.7.4 并行竞速：本地小模型与云端同时跑，谁先回用谁（云端先出首字/本地先答完）
                if(LocalModel.suitable(last[1]) && LocalModel.ready(this) && ChatClient.cloudReady(store)){
                    if(trackTask) runOnUiThread(()->updateTask(epoch,"小白","本地与云端竞速中"));
                    final java.util.concurrent.atomic.AtomicInteger decided=new java.util.concurrent.atomic.AtomicInteger(0); //1本地 2云端
                    final String[] localOut={null}, cloudOut={null}; final Exception[] cloudErr={null};
                    final boolean[] localDone={false}, cloudDone={false};
                    final java.util.List<String[]> histCopy=new ArrayList<>(c.messages);
                    final long[] lastUiR={0};
                    Thread cloudTh=new Thread(()->{
                        try{ cloudOut[0]=ChatClient.chat(store,histCopy,null,partial->{
                            if(decided.get()==1) return;
                            if(decided.compareAndSet(0,2)) LocalModel.cancelGenerate(); // 云端先出首字，停本地
                            if(decided.get()!=2) return;
                            java.util.function.Consumer<String> sink=earlySpeakSink;
                            if(sink!=null && !cancelled.getAsBoolean()) sink.accept(partial);
                            long now=System.currentTimeMillis();
                            if(lastUiR[0]!=0 && now-lastUiR[0]<30) return; lastUiR[0]=now;
                            runOnUiThread(()->{ if(cancelled.getAsBoolean()) return;
                                String d=Tools.stripProtocol(partial);
                                if(!d.isEmpty()){ setMascotState(XiaobaiView.State.TALKING); setWorkStatus("正在回复");
                                    if(holder!=null) ensureReplyBubble(holder,d); }
                                scrollChat(); });
                        }); }catch(Exception e){ cloudErr[0]=e; }
                        cloudDone[0]=true;
                    },"xiaobai-race-cloud"); cloudTh.setDaemon(true);
                    Thread localTh=new Thread(()->{
                        String r=LocalModel.answer(this,histCopy,last[1],callActive);
                        if(r!=null){ localOut[0]=r;
                            if(decided.compareAndSet(0,1)) ChatClient.cancelActive(); } // 本地先答完，断云端
                        localDone[0]=true;
                    },"xiaobai-race-local"); localTh.setDaemon(true);
                    cloudTh.start(); localTh.start();
                    while(decided.get()==0 && !(localDone[0]&&cloudDone[0]) && !cancelled.getAsBoolean()){
                        try{ Thread.sleep(15); }catch(InterruptedException e){ break; } }
                    if(decided.get()==1){
                        try{ localTh.join(3000); }catch(Exception ignored){}
                        String local=localOut[0];
                        if(local!=null && !cancelled.getAsBoolean()){
                            ChatClient.cachePut(store,last[1],local);
                            c.messages.add(new String[]{"assistant",local}); store.upsertConversation(c);
                            java.util.function.Consumer<String> sink2=earlySpeakSink; if(sink2!=null) sink2.accept(local);
                            if(holder!=null) runOnUiThread(()->ensureReplyBubble(holder,local));
                            return local;
                        }
                    }
                    if(decided.get()==2){
                        try{ cloudTh.join(120000); }catch(Exception ignored){}
                        if(cloudOut[0]!=null){ raceCloudOut=cloudOut[0]; }
                        else if(localOut[0]!=null){ // 云端赢了首字却断了，本地兜底
                            c.messages.add(new String[]{"assistant",localOut[0]}); store.upsertConversation(c);
                            if(holder!=null) runOnUiThread(()->ensureReplyBubble(holder,localOut[0]));
                            return localOut[0];
                        }
                    }
                    // 都没赢（本地不适合产出/云端首字前失败）：落到下面正常云端流程
                } else if(LocalModel.suitable(last[1]) && LocalModel.ready(this)){
                    // 无云端 Key 时本地直答
                    String local=LocalModel.answer(this,c.messages,last[1],callActive);
                    if(local!=null && !cancelled.getAsBoolean()){
                        ChatClient.cachePut(store,last[1],local);
                        c.messages.add(new String[]{"assistant",local}); store.upsertConversation(c);
                        java.util.function.Consumer<String> sink2=earlySpeakSink; if(sink2!=null) sink2.accept(local);
                        if(holder!=null) runOnUiThread(()->ensureReplyBubble(holder,local));
                        return local;
                    }
                }
            }
        }
        String out="";
        for(int step=0; step<4; step++){
            if(cancelled.getAsBoolean()) throw new Exception("已停止");
            final boolean first = step==0;
            final long[] lastUi={0};
            if(first && raceCloudOut!=null){ out=raceCloudOut; raceCloudOut=null; }
            else out=ChatClient.chat(store,new ArrayList<>(c.messages),first?image:null,partial->{
                // v0.6.2：通话逐句早播（不等全文）；聊天 UI 节流 60ms 防逐 token 卡顿，首字立即显示
                java.util.function.Consumer<String> sink=earlySpeakSink;
                if(sink!=null && !cancelled.getAsBoolean()) sink.accept(partial);
                long now=System.currentTimeMillis();
                if(lastUi[0]!=0 && now-lastUi[0]<30) return; // v0.7.4 流式首字更快上屏
                lastUi[0]=now;
                runOnUiThread(()->{
                    if(cancelled.getAsBoolean()) return;
                    String d=Tools.stripProtocol(partial);
                    if(!d.isEmpty()){
                        setMascotState(XiaobaiView.State.TALKING);
                        setWorkStatus("正在回复");
                        if(trackTask) updateTask(epoch,"小白","正在回复");
                        if(holder!=null) ensureReplyBubble(holder,d);
                    }
                    scrollChat();
                });
            });
            if(cancelled.getAsBoolean()) throw new Exception("已停止");
            Tools.Call call=Tools.parseCall(out);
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
                c.messages.add(new String[]{"assistant",out});
                store.upsertConversation(c);
                if(first && image==null && c.messages.size()>=2) ChatClient.cachePut(store,c.messages.get(c.messages.size()-2)[1],Tools.stripProtocol(out));
                return out;
            }
            c.messages.add(new String[]{"assistant",out});
            final String activity=activityForTool(call);
            final String toolTitle=Tools.label(call.name);
            runOnUiThread(()->{
                if(cancelled.getAsBoolean()) return;
                if(holder!=null) addToolNote("· "+toolTitle+" ·");
                setWorkStatus(activity);
                setMascotState(XiaobaiView.State.THINKING);
                if(trackTask) updateTask(epoch,toolTitle,activity);
                if(callActive) setCallState("正在办事");
            });
            String result=Tools.execute(this,store,call);
            if(cancelled.getAsBoolean()) throw new Exception("已停止");
            // v0.6.4：简单工具结果直接拼人话返回，不回模型二次生成（省一轮约1-4秒）
            if(call.name.equals("weather")||call.name.equals("time")||call.name.equals("calc")){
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
        else if(st.contains("办事") || st.contains("工作")) s="努力工作中";
        else if(st.contains("思考") || st.contains("连接") || st.contains("整理")) s="努力工作中";
        else if(st.startsWith("正在")) s="努力工作中";
        else s="聆听中";
        callStateText=s;
        if(callStatus!=null){ callStatus.setText(s); callStatus.setTextColor(s.contains("批准")?0xFF0A66E8:SUB); }
        if(callActive) setWorkStatus(s);
    }
    void showVoiceCall(){
        if(callActive){ // 已在通话：把通话层带回最前显示（v0.7.13 修打电话状态没了）
            if(!pageId.equals("chat")){ conv=store.conversation("main"); showChat(); }
            buildCallOverlay();
            callLayer.setVisibility(View.VISIBLE);
            ensureLayerOrder();
            return;
        }
        if(!pageId.equals("chat")) showChat(); // 悬浮层叠在聊天界面上方
        callActive=true; callMuted=false; callExpanded=true;
        bioPromptedThisCall=false; callStartMs=System.currentTimeMillis();
        lastCallActivityMs=callStartMs; scheduleBioIdleCheck(); // v0.7.8 通话久不聊且喜欢聊才主动问自传
        ChatClient.voiceFast=true; ChatClient.warmUp(store,true); // v0.7.0 进通话预热聊天+转写连接
        geminiSuspendedByMute=false;
        setCallState("思考中");
        buildCallOverlay();
        callLayer.setVisibility(View.VISIBLE);
        ensureLayerOrder();
        startRealTimeCall();
    }
    /** 顶部居中大圆形小白头像 + 白色名字/状态胶囊 + 右侧竖排白色胶囊按钮。 */
    void buildCallOverlay(){
        if(callLayer==null) return;
        callLayer.removeAllViews();
        // v0.6.2：展开时通话层用不透明背景盖住聊天内容，绝不与空状态/顶栏文字重叠；
        // 收起时透明，只留小头像+胶囊悬浮。展开层吃掉触摸，避免误点背景。
        callLayer.setBackgroundColor(callExpanded?0xB8FFFFFF:0x00000000); // v0.7.12 照 Ning 对比：半透明白，背景聊天可见
        callLayer.setClickable(false);
        // v0.6.2 单头像：通话展开时隐藏顶栏小头像，只剩放大的同一个头像，不重叠
        if(headerMascot!=null) headerMascot.setVisibility(callExpanded?View.INVISIBLE:View.VISIBLE);
        if(headerNamePill!=null && headerNamePill.getParent() instanceof View)
            ((View)headerNamePill.getParent()).setVisibility(callExpanded?View.INVISIBLE:View.VISIBLE);
        // v0.6.3 通话参考图：中间大圆头像（白色圆底毛绒半身），只剩一个不重叠
        int screenDp=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);
        int mascotW=callExpanded?Math.min(200,Math.round(screenDp*0.52f)):72, mascotH=mascotW; // v0.7.12 照 Ning：白色大圆头像约屏宽52%
        LinearLayout center=new LinearLayout(this); center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        callMascot=makeMascot(mascotW,mascotH,false);
        callMascot.setCircleAvatar(true);
        callMascot.setCircleWhite(true); // v0.7.12 照 Ning：白色圆头像，圆圈不动只有小白动
        callMascot.setListener(new XiaobaiView.Listener(){
            public void onPoke(String phrase){ tapAvatarToTalk(); } // v0.7.14 点通话头像：问用户想干什么再接着听，不出菜单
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
        pill.setBackground(round(dark?CARD:0xFFFFFFFF,26));
        pill.setElevation(dp(5));
        pill.setPadding(dp(20),dp(7),dp(20),dp(9)); // v0.7.12 胶囊照 Ning 收窄
        TextView name=tv("小白",callExpanded?18:16,TEXT,true);
        name.setGravity(Gravity.CENTER);
        pill.addView(name);
        callStatus=tv(callStateText,13,SUB,false);
        callStatus.setGravity(Gravity.CENTER);
        pill.addView(callStatus,lp(-1,-2,2));
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-2,-2);
        pp.gravity=Gravity.CENTER_HORIZONTAL; pp.topMargin=dp(callExpanded?-20:6); // v0.7.12 胶囊轻压圆底像 Ning
        pill.setTranslationZ(dp(8));
        center.addView(pill,pp);
        FrameLayout.LayoutParams centerLp=new FrameLayout.LayoutParams(-1,-2);
        centerLp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        centerLp.topMargin=dp(callExpanded?64:14); // v0.7.12 头像位置照 Ning 靠上居中
        center.setClickable(false); callLayer.addView(center,centerLp);
        // 右侧竖排白色胶囊：红色挂断 / 静音切换 / 展开收起
        LinearLayout side=new LinearLayout(this); side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(Gravity.CENTER_HORIZONTAL);
        side.setBackground(round(dark?CARD:0xFFFFFFFF,34));
        side.setElevation(dp(6));
        side.setPadding(dp(4),dp(12),dp(4),dp(12)); side.setBackground(round(dark?CARD:0xFFFFFFFF,32)); GradientDrawable sideBg=(GradientDrawable)side.getBackground(); sideBg.setStroke(Math.max(1,dp(1)),LINE); // v0.7.12 右侧胶囊照 Ning 收窄带描边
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
        sideLp.topMargin=dp(callExpanded?64:14); sideLp.rightMargin=dp(10); // v0.7.12 按钮位置照 Ning 与头像同高
        callLayer.addView(side,sideLp);
        ensureLayerOrder();
        setMascotState("说话中".equals(callStateText)?XiaobaiView.State.TALKING
            :("努力工作中".equals(callStateText))
                ?XiaobaiView.State.THINKING:XiaobaiView.State.LISTENING);
    }
    FrameLayout callSideButton(String iconName,int color,boolean filled,String desc,
                               View.OnClickListener click){
        FrameLayout f=new FrameLayout(this);
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(52),dp(62))); // v0.7.12 照 Ning 大小间距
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
        // v0.7.8 习惯信号：通话久多半喜欢聊，很快挂断则少打扰
        if(callStartMs>0){ long dur=System.currentTimeMillis()-callStartMs;
            if(dur>180000) bumpHabit(2); else if(dur<20000 && !bioActive) bumpHabit(-1);
            callStartMs=0; }
        bioAwaitingConsent=false;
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
            String greetG=pendingCallGreeting; pendingCallGreeting=null;
            if(greetG!=null){ // v0.7.14 点头像进来：先问想干什么，说完再开实时聆听防回声
                setCallState("说话中");
                io.execute(()->{
                    if(speaker!=null) speaker.speakBlocking(greetG,callSpeakListener());
                    if(callActive && geminiLive!=null) geminiLive.start(geminiKey);
                });
            } else geminiLive.start(geminiKey);
        } else if(SttClient.hasUsableKey(store)){
            startVadCall();
        } else {
            toast("还没填能语音的 Key。填 Gemini Key 可真·实时通话，填硅基流动 Key 可近实时通话（设置 → 模型配置）。");
            setCallState("聆听中");
            String greetN=pendingCallGreeting; pendingCallGreeting=null;
            if(greetN!=null) speakPhrase(greetN); // v0.7.14 没 Key 也先开口问想干什么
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
            String greetV=pendingCallGreeting; pendingCallGreeting=null;
            if(speaker!=null) speaker.speakBlocking(greetV!=null?greetV:"你好，直接说就行。",callSpeakListener()); // v0.7.14 点头像先问想干什么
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
            String d=Tools.stripProtocol(partial);
            if(d.length()<=spoken.length() || !d.startsWith(spoken.toString())) return;
            String rest=d.substring(spoken.length());
            int cut=-1;
            for(int i=0;i<rest.length();i++){ char ch=rest.charAt(i);
                if(ch=='。'||ch=='！'||ch=='？'||ch=='\n') cut=i; }
            // v0.7.0 首句优先：还没等到句号，先按逗号分句开口（首分句≥8字），
            // 不等整句生成完；攒够24字无标点也先说，避免长句憋着不出声。
            if(cut<0 && spoken.length()==0 && rest.length()>=9){
                for(int i=6;i<rest.length();i++){ char ch=rest.charAt(i);
                    if(ch=='，'||ch=='、'||ch=='；'||ch=='：') cut=i; }
            }
            if(cut<0 && rest.length()>=22) cut=21;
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
        void finish(String full){
            done=true;
            String rest=full!=null && full.startsWith(spoken.toString())
                ? full.substring(spoken.length()).trim() : (spoken.length()==0&&full!=null?full.trim():"");
            if(!rest.isEmpty()) q.offer(rest);
            q.offer("");
            try{ th.join(120000); }catch(InterruptedException ignored){}
        }
        void abandon(){ done=true; q.offer(""); }
    }
    /** v0.7.5 通话回应人性化：先听懂再回应。问时间/计算/闲聊/普通提问直接答，
     *  不机械应「好嘞」；问天气应查天气；明确办事才先应一句。 */
    static int ackVariant=0;
    static String callAckFor(String text){
        if(text==null) return null;
        String s=text.trim();
        if(s.isEmpty()) return null;
        if(s.matches(".*(几点|现在.*时间|几号|星期几|什么日期|算一下|计算|等于多少).*")) return null;
        if(s.matches("[0-9+\\-*/().×÷= ]+")) return null;
        if(s.length()<=12 && !s.contains("天气") && s.matches(".*(你好|谢谢|再见|拜拜|笑话|你是谁|在吗|你好吗|聊聊|陪我).*")) return null;
        int v=(ackVariant++)%3; // 轮换说法，像真人，不句句同一句
        if(s.contains("天气")) return new String[]{"好，我看看天气。","嗯，我查一下天气。","我看看啊。"}[v];
        if(s.matches(".*(新闻|搜索|查一下|查查|查一查|搜一下|联网|帮我查).*"))
            return new String[]{"好，我查一下。","嗯，我看看。","稍等，我查查。"}[v];
        if(s.matches(".*(提醒|闹钟|记一下|记笔记|记住|定个|叫我起床).*"))
            return new String[]{"好嘞，我这就办。","好，我记下了。","嗯，交给我。"}[v];
        if(s.matches(".*(打开|淘宝|京东|微信|美团|支付宝|抖音|快手|小红书|微博).*"))
            return new String[]{"好嘞，我这就打开。","好，我打开看看。","嗯，这就打开。"}[v];
        if(s.matches(".*(帮我(写|做|生成|整理|翻译|画|制作)|写(一|个|篇)|做(一|个)|生成).*"))
            return new String[]{"好，我来弄。","嗯，我想想怎么写。","好，交给我。"}[v];
        return null; // 普通提问/闲聊直接回答
    }
    void vadTurn(byte[] wav){
        if(vadBusy || !callActive || callMuted) return;
        vadBusy=true;
        // v0.7.5 人一停说话立马进入思考/聆听反应，但不抢答：先听懂意图再回应，
        // 问时间直接答时间、问天气应查天气、办事才应好嘞，不机械应声。
        final EarlySpeaker earlyInstant=new EarlySpeaker(callEpoch);
        runOnUiThread(()->{ setMascotState(XiaobaiView.State.THINKING); setCallState("思考中"); });
        if(vadListener!=null) vadListener.setPaused(true);
        final int epoch=callEpoch;
        Thread worker=new Thread(()->{
            try{
                String heard=SttClient.transcribeBytes(store,wav,"voice.wav","audio/wav");
                final String text=heard;
                if(epoch!=callEpoch || !callActive) return;
                runOnUiThread(()->setCallState("思考中"));
                lastCallActivityMs=System.currentTimeMillis();
                noteHabitSignal(text);
                Store.Conversation c=store.conversation("main");
                c.messages.add(new String[]{"user",text});
                store.upsertConversation(c);
                runOnUiThread(()->setMascotState(XiaobaiView.State.THINKING));
                String display="";
                EarlySpeaker early=earlyInstant;
                String bioReply=bioVoiceReply(text); // v0.7.8 自传回忆通话：同意/讲述/拒绝/想聊别的
                if(bioReply!=null){
                    c.messages.add(new String[]{"assistant",bioReply}); store.upsertConversation(c);
                    earlySpeakSink=null;
                    if(callActive && epoch==callEpoch) early.finish(bioReply); else early.abandon();
                    lastCallActivityMs=System.currentTimeMillis();
                    return;
                }
                early.ack(callAckFor(text)); // 听懂后按意图回应，本地秒答类不加应声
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
                earlyInstant.abandon();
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
        lastCallActivityMs=System.currentTimeMillis(); noteHabitSignal(text);
        String bioReply=bioVoiceReply(text); // v0.7.8 自传回忆通话
        if(bioReply!=null){
            Store.Conversation bc=store.conversation("main");
            bc.messages.add(new String[]{"user",text});
            bc.messages.add(new String[]{"assistant",bioReply});
            store.upsertConversation(bc);
            final int bepoch=callEpoch;
            Thread bw=new Thread(()->{
                if(speaker!=null && callActive) speaker.speakBlocking(bioReply,callSpeakListener());
                lastCallActivityMs=System.currentTimeMillis();
                runOnUiThread(()->{ if(callActive && bepoch==callEpoch) setCallState("聆听中"); });
            },"xiaobai-bio-voice"); bw.setDaemon(true); callThreads.add(bw); bw.start();
            return;
        }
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

    // ================= 人生大事记 / 自传回忆（v0.7.8 照截图） =================
    // 判定习惯：不想被打扰绝不话唠，喜欢聊才主动；想聊其他话题也陪聊，不困在自传里。
    int habitScore(){
        if(!store.prefs.contains("bio_habit_score")){
            int cnt=0, chars=0;
            for(String[] m:store.conversation("main").messages)
                if(m[0].equals("user")){ cnt++; chars+=m[1].length(); }
            int init=Autobiography.habitFromHistory(cnt,chars);
            store.prefs.edit().putInt("bio_habit_score",init).apply();
            return init;
        }
        return store.prefs.getInt("bio_habit_score",0);
    }
    void bumpHabit(int delta){
        int v=Math.max(-10,Math.min(10,habitScore()+delta));
        store.prefs.edit().putInt("bio_habit_score",v).apply();
    }
    void noteHabitSignal(String text){
        if(text==null) return;
        if(Autobiography.wantsNoDisturb(text)){
            store.prefs.edit().putBoolean("bio_no_disturb",true).putInt("bio_habit_score",-10).apply();
            bioActive=false; bioAwaitingConsent=false; return;
        }
        if(Autobiography.wantsChatty(text)){
            store.prefs.edit().putBoolean("bio_no_disturb",false).apply(); bumpHabit(5); return;
        }
        int sig=Autobiography.turnSignal(text);
        if(sig!=0) bumpHabit(sig);
    }
    boolean bioNoDisturb(){ return store.prefs.getBoolean("bio_no_disturb",false); }
    /** 通话闲置检查：久不聊（60秒）+判定喜欢聊+不在冷却期，才轻轻问一次；问完不催、不重复。 */
    void scheduleBioIdleCheck(){
        uiHandler.postDelayed(new Runnable(){ public void run(){
            if(!callActive) return;
            long now=System.currentTimeMillis();
            boolean idle=now-lastCallActivityMs>=60000;
            if(idle && !bioPromptedThisCall && !bioActive && !callMuted && !vadBusy
                    && geminiLive==null // Gemini Live 无注入接口，只在近实时通话主动开口
                    && (speaker==null || !speaker.isSpeaking())
                    && Autobiography.canPromptIdle(bioNoDisturb(),habitScore(),
                        store.prefs.getLong("bio_last_prompt_ts",0),now)){
                bioPromptedThisCall=true; bioAwaitingConsent=true;
                store.prefs.edit().putLong("bio_last_prompt_ts",now).apply();
                if(vadListener!=null) vadListener.setPaused(true);
                io.execute(()->{
                    if(speaker!=null && callActive)
                        speaker.speakBlocking(Autobiography.IDLE_PROMPT,callSpeakListener());
                    lastCallActivityMs=System.currentTimeMillis(); // 说完重新计时，不连环追问
                    if(callActive && vadListener!=null) vadListener.setPaused(callMuted);
                    runOnUiThread(()->{ if(callActive) setCallState("聆听中"); });
                });
                return; // 本通话只问这一次
            }
            uiHandler.postDelayed(this,5000);
        }},5000);
    }
    boolean isOtherTopic(String s){
        return s.matches(".*(聊聊别的|聊点别的|换个话题|换话题|不想聊这个|别聊这个|聊别的吧).*")
            || s.matches(".*(天气|几点|新闻|笑话|提醒我|闹钟|打开|搜索|查一下|多少钱|等于多少).*")
            || (s.endsWith("?")||s.endsWith("？")) && s.length()<=30
                && !s.matches(".*(小时候|童年|从前|以前|奶奶|爷爷|妈妈|爸爸|老师|同学|工作|家人).*");
    }
    boolean isFollowupChip(String s){
        for(String[] f:Autobiography.FOLLOWUPS) for(String x:f) if(x.equals(s)) return true;
        return false;
    }
    /** 通话中的自传对话：返回要说的话；返回 null 表示走正常陪聊/办事（想聊别的也陪聊）。 */
    String bioVoiceReply(String text){
        if(text==null) return null;
        String s=text.trim();
        if(Autobiography.wantsNoDisturb(s)){ bioActive=false; bioAwaitingConsent=false;
            return "好，我安静陪着你，不打扰了。想说话的时候喊我就行。"; }
        if(bioAwaitingConsent){
            bioAwaitingConsent=false;
            if(Autobiography.declines(s)){
                bumpHabit(-5); // 拒绝后长期不再主动提（冷却由 last_prompt + 低分双重保证）
                store.prefs.edit().putLong("bio_last_prompt_ts",
                    System.currentTimeMillis()+27L*24*3600*1000).apply(); // 约30天内不再问
                return "好，不写也没关系。咱们随便聊聊，或者就这样安安静静待着都行。";
            }
            String topic=Autobiography.topicOf(s);
            if(Autobiography.agrees(s) || topic!=null){
                bioActive=true; bioTurn=0; bioShortTurns=0;
                bioTopic=topic!=null?topic:"童年记忆"; bumpHabit(2);
                return "好，那咱们慢慢聊，想到哪儿说到哪儿，我帮你记下来，最后整理成书。"
                    +Autobiography.opener(bioTopic);
            }
            // 没答应也没拒绝，而是聊别的：陪聊，不硬拉回自传
            return null;
        }
        if(!bioActive){
            if(Autobiography.wantsBio(s)){
                bioActive=true; bioTurn=0; bioShortTurns=0;
                String t=Autobiography.topicOf(s); if(t!=null) bioTopic=t;
                return Autobiography.INTRO.replace("\n"," ")+" "+Autobiography.opener(bioTopic);
            }
            return null;
        }
        // 自传模式中
        if(Autobiography.declines(s) || s.matches(".*(先不聊了|不聊了|停一下|休息一下).*")){
            bioActive=false;
            return "好，先聊到这儿。刚才讲的我都记好了，什么时候想接着讲，喊我就行。想聊点别的也可以。";
        }
        if(Autobiography.wantsBook(s)){
            int n=store.lifeStories().size();
            return n==0?"还没记下往事呢。先讲一小段给我听，攒几段我就能帮你整理成书。"
                :"好，我把记下的"+n+"段往事按童年、求学、工作、家人、转折整理成书了。"
                +"挂了电话在「人生大事记」里就能导出。咱们接着聊，或者聊点别的都行。";
        }
        String topic=Autobiography.topicOf(s);
        if(s.length()<=12 && topic!=null && !topic.equals(bioTopic)){
            bioTopic=topic; bioTurn=0;
            return "好，换到"+topic+"。"+Autobiography.opener(topic);
        }
        if(isOtherTopic(s)){ bioActive=false; return null; } // 想聊其他话题也陪聊，走正常回复
        if(isFollowupChip(s)) return "好，就说说「"+s+"」。你慢慢讲，我听着。";
        store.addLifeStory(bioTopic,bioStage,s);
        if(s.length()<=4){ if(++bioShortTurns>=2){ bioActive=false;
            return "嗯，我记下了。今天先聊到这儿，不勉强。想聊别的，或者安静待着，都好。"; } }
        else bioShortTurns=0;
        return Autobiography.gentleReply(bioTopic,s,bioTurn++);
    }
    /** 聊天中的自传对话：true=已处理不走模型；false=正常陪聊/办事。 */
    boolean handleBioChat(Store.Conversation c,String s){
        if(Autobiography.wantsNoDisturb(s)){
            bioActive=false; bioAwaitingConsent=false;
            bioReplyBubble(c,"好，我安静陪着，不主动打扰你了。想聊的时候喊我就行。",null);
            return true;
        }
        if(!bioActive) return false;
        if(Autobiography.declines(s) || s.matches(".*(先不聊了|不聊了|休息一下).*")){
            bioActive=false;
            bioReplyBubble(c,"好，先聊到这儿。刚才讲的都记好了，什么时候想接着讲喊我就行。想聊点别的也可以。",
                new String[]{"聊聊别的","看看人生大事记"});
            return true;
        }
        if(s.equals("看看人生大事记")){ bioActive=false; navigate("autobiography"); return true; }
        if(Autobiography.wantsBook(s)){ exportBook(); 
            bioReplyBubble(c,"整理好了，书稿已经打开分享，你可以存下来或发给家人。咱们接着聊，或者聊点别的都行。",
                Autobiography.chips(bioTopic));
            return true; }
        String topic=Autobiography.topicOf(s);
        if(s.length()<=12 && topic!=null){
            bioTopic=topic; bioTurn=0;
            bioReplyBubble(c,Autobiography.opener(topic),Autobiography.chips(topic));
            return true;
        }
        if(s.matches(".*(换个话题|聊聊别的|聊点别的).*")){
            bioActive=false;
            bioReplyBubble(c,"好，不聊往事了。想聊什么？日常、新闻、笑话，或者有什么事要我办，都行。",
                new String[]{"讲个笑话","今天有什么新鲜事","帮我列个今日计划"});
            return true;
        }
        if(isOtherTopic(s)){ bioActive=false; return false; } // 想聊其他话题也陪聊
        if(isFollowupChip(s)){
            bioReplyBubble(c,"好，就说说「"+s+"」。你慢慢讲，我听着。",null);
            return true;
        }
        store.addLifeStory(bioTopic,bioStage,s);
        if(s.length()<=4 && ++bioShortTurns>=2){ bioActive=false;
            bioReplyBubble(c,"嗯，我记下了。今天先聊到这儿，不勉强。想聊别的，或者安静待着，都好。",
                new String[]{"聊聊别的","先整理成书"});
            return true; }
        if(s.length()>4) bioShortTurns=0;
        bioReplyBubble(c,Autobiography.gentleReply(bioTopic,s,bioTurn++),Autobiography.chips(bioTopic));
        return true;
    }
    void bioReplyBubble(Store.Conversation c,String reply,String[] chips){
        c.messages.add(new String[]{"user",lastUserText(c)});
        // 上面 sendMessage 尚未把本条入 conv（拦截在入队前），这里补齐一问一答
        c.messages.add(new String[]{"assistant",reply});
        store.upsertConversation(c);
        addBubble("小白",reply,false);
        if(chips!=null) addOptions(chips);
        setMascotState(XiaobaiView.State.HAPPY);
        scrollChat();
    }
    String lastUserText(Store.Conversation c){ return pendingBioUserText; }
    String pendingBioUserText="";
    void startBioChat(String topic,String stage){
        bioActive=true; bioAwaitingConsent=false; bioTurn=0; bioShortTurns=0;
        if(topic!=null) bioTopic=topic;
        bioStage=stage==null?"":stage;
        if(!pageId.equals("chat") || conv==null || !conv.id.equals("main")){
            conv=store.conversation("main"); showChat();
        }
        hideEmptyState();
        String reply=Autobiography.INTRO+"\n\n"+Autobiography.opener(bioTopic);
        conv.messages.add(new String[]{"assistant",reply});
        store.upsertConversation(conv);
        addBubble("小白",reply,false);
        addOptions(Autobiography.TOPICS);
        scrollChat();
    }
    void exportBook(){
        java.util.List<Store.LifeStory> stories=store.lifeStories();
        String book=Autobiography.bookText(stories);
        store.addResource("note","人生大事记（自传书稿）",book);
        Intent send=new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT,"人生大事记");
        send.putExtra(Intent.EXTRA_TEXT,book);
        try{ startActivity(Intent.createChooser(send,"导出自传书稿")); }
        catch(Exception e){ toast("书稿已存入资源库"); }
    }
    /** 人生大事记页（照截图：宣纸底、红印、时间线、话题胶囊）。 */
    void showAutobiography(){
        final int paper=0xFFF3EDE2, ink=0xFF2B2620, sub=0xFF7A6F63, seal=0xFFB03A2E, chipBg=0xFFE3D2C0;
        LinearLayout col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(22),dp(14),dp(22),dp(30));
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=tv("人生大事记",30,ink,true);
        head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView sealView=tv("记",20,0xFFFFFFFF,true); sealView.setGravity(Gravity.CENTER);
        sealView.setBackground(round(seal,6)); sealView.setPadding(dp(8),dp(6),dp(8),dp(6));
        head.addView(sealView);
        col.addView(head);
        col.addView(tv("点击故事卡片，翻阅往事",15,sub,false),lp(-1,-2,6));
        col.addView(tv("从一段往事说起，或聊聊人生感悟，我们整理成书。",21,ink,true),lp(-1,-2,22));
        // 话题胶囊
        for(String topic:Autobiography.TOPICS){
            Button b=btn(topic,chipBg,ink); b.setTextSize(16);
            b.setBackground(round(chipBg,22)); b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            b.setPadding(dp(20),dp(13),dp(20),dp(13));
            final String t=topic;
            b.setOnClickListener(v->startBioChat(t,""));
            LinearLayout.LayoutParams blp=lp(-2,-2,10); blp.gravity=Gravity.START;
            col.addView(b,blp);
        }
        // 主动陪聊习惯开关：不想被打扰就关，绝不话唠
        LinearLayout habitRow=new LinearLayout(this); habitRow.setGravity(Gravity.CENTER_VERTICAL);
        habitRow.setPadding(0,dp(18),0,0);
        TextView habitLab=tv(bioNoDisturb()
            ?"主动陪聊：已关（小白不会主动打扰你）"
            :"主动陪聊：开（通话久不聊、且你喜欢聊时，小白才会轻轻问一句）",13,sub,false);
        habitRow.addView(habitLab,new LinearLayout.LayoutParams(0,-2,1));
        Button habitBtn=btn(bioNoDisturb()?"打开":"别打扰我",chipBg,ink); habitBtn.setTextSize(13);
        habitBtn.setOnClickListener(v->{
            boolean now=!bioNoDisturb();
            store.prefs.edit().putBoolean("bio_no_disturb",now)
                .putInt("bio_habit_score",now?-10:3).apply();
            toast(now?"好，小白不会主动打扰你":"好，喜欢聊的时候小白会主动陪你");
            showAutobiography();
        });
        habitRow.addView(habitBtn);
        col.addView(habitRow);
        // 时间线
        java.util.List<Store.LifeStory> stories=store.lifeStories();
        col.addView(tv("人生时间线 · 已记 "+stories.size()+" 段",17,ink,true),lp(-1,-2,26));
        for(String[] stage:Autobiography.STAGES){
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.TOP);
            row.setPadding(0,dp(12),0,dp(12));
            LinearLayout left=new LinearLayout(this); left.setOrientation(LinearLayout.VERTICAL);
            boolean numeric=stage[0].matches("[0-9]+");
            TextView age=tv(stage[0],numeric?34:16,ink,false);
            left.addView(age);
            if(numeric) left.addView(tv("岁之后",13,sub,false));
            row.addView(left,new LinearLayout.LayoutParams(dp(92),-2));
            // 竖线 + 圆点
            LinearLayout lineCol=new LinearLayout(this); lineCol.setOrientation(LinearLayout.VERTICAL);
            lineCol.setGravity(Gravity.CENTER_HORIZONTAL);
            View dot=new View(this); dot.setBackground(circle(seal));
            lineCol.addView(dot,new LinearLayout.LayoutParams(dp(9),dp(9)));
            View vline=new View(this); vline.setBackgroundColor(0xFFC9BBA6);
            lineCol.addView(vline,new LinearLayout.LayoutParams(Math.max(1,dp(1)),dp(44)));
            row.addView(lineCol,new LinearLayout.LayoutParams(dp(24),-2));
            TextView q=tv(stage[1],16,ink,false); q.setLineSpacing(dp(3),1f);
            row.addView(q,new LinearLayout.LayoutParams(0,-2,1));
            final String stageName=numeric?stage[0]+"岁之后":stage[0];
            row.setClickable(true);
            row.setOnClickListener(v->{
                if(stage[0].equals("未知年岁")){
                    toast("用法：点话题或时间线，慢慢讲给小白听；每段存本机，攒多了点下方整理成书导出。");
                    return;
                }
                String topic=stage[0].equals("我的童年")||stage[0].equals("10")?"童年记忆"
                    :stage[0].equals("20")?"工作与选择"
                    :stage[0].equals("30")||stage[0].equals("40")?"人生的转折":"家人与朋友";
                startBioChat(topic,stageName);
            });
            col.addView(row);
        }
        // 已记往事
        if(!stories.isEmpty()){
            col.addView(tv("已记下的往事",17,ink,true),lp(-1,-2,24));
            for(Store.LifeStory st:stories){
                LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(round(0xFFFFFFFF,16)); card.setPadding(dp(16),dp(12),dp(16),dp(12));
                card.addView(tv(st.topic+(st.stage.isEmpty()?"":" · "+st.stage)
                    +" · "+fmtTime(st.ts),12,sub,false));
                card.addView(tv(st.text,15,ink,false),lp(-1,-2,6));
                Button del=btn("删除这一段",chipBg,ink); del.setTextSize(12);
                final String id=st.id;
                del.setOnClickListener(v->confirm("删除这一段往事？","删掉后书稿里也不会有这一段。",()->{
                    store.deleteLifeStory(id); showAutobiography(); }));
                LinearLayout.LayoutParams dlp=lp(-2,-2,8); dlp.gravity=Gravity.START;
                card.addView(del,dlp);
                col.addView(card,lp(-1,-2,10));
            }
        }
        Button export=btn(stories.isEmpty()?"先聊一段往事":"整理成书并导出",ink,0xFFFFFFFF);
        export.setOnClickListener(v->{ if(stories.isEmpty()) startBioChat("童年记忆",""); else exportBook(); });
        col.addView(export,lp(-1,-2,26));
        col.addView(tv("往事只存在这台手机上。不想聊自传也没关系，想聊什么小白都陪你聊。",12,sub,false),lp(-1,-2,12));
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(paper);
        scroll.addView(col);
        setPage("autobiography",shell("人生大事记",scroll,null));
    }

    // ================= 今日惊喜（顶栏礼物） =================

    // ================= 活动页（v0.7.6 照 Ning 截图：点头像出活动菜单） =================
    String fmtActivityTime(long ts){
        java.util.Calendar c=java.util.Calendar.getInstance(); c.setTimeInMillis(ts);
        int h=c.get(java.util.Calendar.HOUR_OF_DAY);
        String ap=h<6?"凌晨":h<12?"上午":h<18?"下午":"晚上";
        int h12=h%12; if(h12==0) h12=12;
        return ap+h12+":"+String.format(Locale.CHINA,"%02d",c.get(java.util.Calendar.MINUTE));
    }
    String activityDayLabel(long ts){
        java.util.Calendar now=java.util.Calendar.getInstance();
        java.util.Calendar c=java.util.Calendar.getInstance(); c.setTimeInMillis(ts);
        if(now.get(java.util.Calendar.YEAR)==c.get(java.util.Calendar.YEAR)
            && now.get(java.util.Calendar.DAY_OF_YEAR)==c.get(java.util.Calendar.DAY_OF_YEAR)) return "今天";
        now.add(java.util.Calendar.DAY_OF_YEAR,-1);
        if(now.get(java.util.Calendar.YEAR)==c.get(java.util.Calendar.YEAR)
            && now.get(java.util.Calendar.DAY_OF_YEAR)==c.get(java.util.Calendar.DAY_OF_YEAR)) return "昨天";
        return new SimpleDateFormat("M月d日",Locale.CHINA).format(new Date(ts));
    }
    void showActivity(){
      // v0.7.12 根治白屏：无条件先藏通话层/抽屉层（通话中点头像也出菜单，通话不中断）
      if(callLayer!=null) callLayer.setVisibility(View.GONE);
      if(drawerLayer!=null) drawerLayer.setVisibility(View.GONE);
      if(content!=null) content.setVisibility(View.VISIBLE); ensureLayerOrder(); // v0.7.13 绝不把 content 提到覆盖层前面
      try{ showActivityInner(); }
      catch(Throwable e){ // 防白屏：出任何问题也至少显示头像+胶囊按钮（照 Ning 逻辑）
        if(callLayer!=null) callLayer.setVisibility(View.GONE);
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG); root.setPadding(dp(20),dp(24),dp(20),dp(20));
        TextView name=tv("小白",28,TEXT,true); name.setGravity(Gravity.CENTER); root.addView(name);
        root.addView(activityCapsule(),lp(-1,-2,22));
        root.addView(tv("今天",20,TEXT,true),lp(-1,-2,26));
        root.addView(tv("今天还没有任务。跟小白说一句话，这里就会记下它在忙什么。",15,SUB,false),lp(-1,-2,12));
        root.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
        root.addView(bottomTabs("chat"));
        setPage("activity",root);
      }
    }
    /** 活动页胶囊按钮栏（活动/安全/互联/目标/隐私，照 Ning 第四张图） */
    LinearLayout activityCapsule(){
        LinearLayout capsule=new LinearLayout(this); capsule.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable capBg=round(BG,36); capBg.setStroke(Math.max(1,dp(1)),LINE);
        capsule.setBackground(capBg);
        capsule.setPadding(dp(6),dp(6),dp(6),dp(6));
        String[][] capIcons={{"list","活动","activity"},{"shield","安全与批准","settings"},
            {"monitor","互联","connect"},{"clock","目标与提醒","goals"},{"fingerprint","隐私与锁","settings"}};
        for(int i=0;i<capIcons.length;i++){
            FrameLayout item=new FrameLayout(this);
            if(i==0) item.setBackground(round(CARD2,28));
            LinearLayout inner=new LinearLayout(this); inner.setOrientation(LinearLayout.VERTICAL);
            inner.setGravity(Gravity.CENTER);
            Icons ic=icon(capIcons[i][0],26,TEXT,false);
            LinearLayout.LayoutParams icp=new LinearLayout.LayoutParams(dp(26),dp(26)); icp.gravity=Gravity.CENTER_HORIZONTAL;
            inner.addView(ic,icp);
            TextView lab=tv(capIcons[i][1].replace("与批准","").replace("与提醒","").replace("与锁",""),11,TEXT,false);
            lab.setGravity(Gravity.CENTER); inner.addView(lab,lp(-1,-2,2)); // v0.7.12 按钮带文字，一眼可见
            FrameLayout.LayoutParams inp=new FrameLayout.LayoutParams(-1,-1); inp.gravity=Gravity.CENTER;
            item.addView(inner,inp);
            item.setClickable(true); item.setContentDescription(capIcons[i][1]);
            final String dest=capIcons[i][2];
            item.setOnClickListener(v->{ if(!dest.equals("activity")) navigate(dest); });
            capsule.addView(item,new LinearLayout.LayoutParams(0,dp(64),1));
        }
        return capsule;
    }
    void showActivityInner(){
        if(callLayer!=null) callLayer.setVisibility(View.GONE); if(drawerLayer!=null) drawerLayer.setVisibility(View.GONE); // v0.7.12 防覆盖层盖住活动页
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        // 顶栏：左 X 关闭 / 右分享（照截图）
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16),dp(12),dp(16),dp(0));
        FrameLayout close=circleIconBtn("close",BG,52,22);
        GradientDrawable closeBg=circle(BG); closeBg.setStroke(Math.max(1,dp(1)),LINE);
        close.setBackground(closeBg);
        close.setContentDescription("关闭");
        close.setOnClickListener(v->{ navigate("chat"); if(callActive){ buildCallOverlay(); callLayer.setVisibility(View.VISIBLE); ensureLayerOrder(); } }); // v0.7.12 关菜单回通话层
        bar.addView(close);
        bar.addView(new View(this),new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout share=circleIconBtn("share",BG,52,22);
        GradientDrawable shareBg=circle(BG); shareBg.setStroke(Math.max(1,dp(1)),LINE);
        share.setBackground(shareBg);
        share.setContentDescription("分享小白");
        share.setOnClickListener(v->{
            Intent it=new Intent(Intent.ACTION_SEND); it.setType("text/plain");
            it.putExtra(Intent.EXTRA_TEXT,"小白：不用注册、不用登录的免费 AI 助手 https://justningjx.github.io/ning-assistant/");
            startActivity(Intent.createChooser(it,"分享小白"));
        });
        bar.addView(share);
        root.addView(bar);
        LinearLayout col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20),dp(2),dp(20),dp(32));
        // 顶部头像（灰圆工作态照截图）+ 编辑小徽章 / 名字 / 状态
        FrameLayout avatarWrap=new FrameLayout(this);
        XiaobaiView avatar=makeMascot(118,118,false);
        avatar.setCircleAvatar(true);
        avatar.setState(activeTasks>0?XiaobaiView.State.THINKING:XiaobaiView.State.IDLE);
        avatar.setListener(new XiaobaiView.Listener(){
            public void onPoke(String phrase){ speakPhrase(phrase); }
            public void onLongPress(){ if(!callActive) showVoiceCall(); }
        });
        FrameLayout.LayoutParams avp=new FrameLayout.LayoutParams(dp(118),dp(118));
        avp.gravity=Gravity.CENTER_HORIZONTAL;
        avatarWrap.addView(avatar,avp);
        FrameLayout pencil=new FrameLayout(this);
        GradientDrawable penBg=circle(dark?CARD:0xFFFFFFFF);
        penBg.setStroke(Math.max(1,dp(1)),LINE);
        pencil.setBackground(penBg); pencil.setElevation(dp(2));
        Icons penIcon=icon("pencil",15,TEXT,false);
        FrameLayout.LayoutParams penIp=new FrameLayout.LayoutParams(dp(15),dp(15));
        penIp.gravity=Gravity.CENTER; pencil.addView(penIcon,penIp);
        FrameLayout.LayoutParams penLp=new FrameLayout.LayoutParams(dp(32),dp(32));
        penLp.gravity=Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM;
        penLp.leftMargin=dp(86); penLp.bottomMargin=dp(2);
        pencil.setClickable(true); pencil.setContentDescription("编辑");
        pencil.setOnClickListener(v->navigate("settings"));
        avatarWrap.addView(pencil,penLp);
        col.addView(avatarWrap,lp(-1,-2,0));
        TextView name=tv("小白",28,TEXT,true); name.setGravity(Gravity.CENTER);
        col.addView(name,lp(-1,-2,10));
        TextView status=tv(activeTasks>0?"努力工作中":(taskStepText.isEmpty()?"在线陪你":taskStepText),16,SUB,false);
        status.setGravity(Gravity.CENTER);
        col.addView(status,lp(-1,-2,2));
        // v0.7.11 头像/名字/胶囊按钮固定显示（不随列表滚动），没任务也不白屏
        root.addView(col);
        LinearLayout capWrap=new LinearLayout(this); capWrap.setOrientation(LinearLayout.VERTICAL);
        capWrap.setPadding(dp(20),0,dp(20),0);
        capWrap.addView(activityCapsule());
        root.addView(capWrap);
        ScrollView scroll=new ScrollView(this);
        LinearLayout listCol=new LinearLayout(this); listCol.setOrientation(LinearLayout.VERTICAL);
        listCol.setPadding(dp(20),0,dp(20),dp(32));
        scroll.addView(listCol);
        col=listCol;
        // 今天任务列表（时间照截图「下午6:57」）
        List<Store.ActivityItem> items=store.activities();
        if(items.isEmpty()){
            col.addView(tv("今天",20,TEXT,true),lp(-1,-2,26));
            TextView empty=tv("今天还没有任务。跟小白说一句话，这里就会记下它在忙什么。",15,SUB,false);
            empty.setLineSpacing(dp(4),1f);
            col.addView(empty,lp(-1,-2,12));
        } else {
            String lastDay="";
            for(Store.ActivityItem a:items){
                String day=activityDayLabel(a.ts);
                if(!day.equals(lastDay)){
                    lastDay=day;
                    col.addView(tv(day,20,TEXT,true),lp(-1,-2,26));
                }
                LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.TOP);
                FrameLayout left=new FrameLayout(this);
                if(a.done){
                    left.setBackground(circle(0xFF7C7C96)); // 照截图紫灰圆
                    Icons doneIcon=icon("connect",24,0xFFFFFFFF,true);
                    FrameLayout.LayoutParams dip=new FrameLayout.LayoutParams(dp(24),dp(24));
                    dip.gravity=Gravity.CENTER; left.addView(doneIcon,dip);
                } else {
                    ProgressBar spin=new ProgressBar(this);
                    FrameLayout.LayoutParams spp=new FrameLayout.LayoutParams(dp(30),dp(30));
                    spp.gravity=Gravity.CENTER; left.addView(spin,spp);
                }
                row.addView(left,new LinearLayout.LayoutParams(dp(48),dp(48)));
                LinearLayout texts=new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
                TextView title=tv(a.title.isEmpty()?"小白的任务":a.title,18,TEXT,true);
                title.setSingleLine(true);
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(title);
                if(!a.step.isEmpty()){
                    TextView sub=tv(a.step,15,SUB,false);
                    sub.setMaxLines(2);
                    sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    texts.addView(sub,lp(-1,-2,2));
                }
                texts.addView(tv(fmtActivityTime(a.ts),14,SUB,false),lp(-1,-2,3));
                LinearLayout.LayoutParams txp=new LinearLayout.LayoutParams(0,-2,1);
                txp.leftMargin=dp(14);
                row.addView(texts,txp);
                col.addView(row,lp(-1,-2,20));
            }
        }
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(bottomTabs("chat"));
        setPage("activity",root);
    }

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

    // ================= 小白互联功能 =================
    void showConnect(){
        LinearLayout col=new LinearLayout(this);
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER);
        head.addView(makeMascot(84,102,false)); // v0.7.15 互联页形象收小，胳膊不再变形抢眼
        col.addView(head);
        col.addView(tv("小白互联功能",25,TEXT,true),lp(-1,-2,8));
        String connected=store.connectedConnectorsText();
        col.addView(tv(connected.isEmpty()
            ? "小白可以和你常用的平台互联：连接后，我能帮你在这些平台搜东西、打开页面。"
            : "已互联："+connected+"。聊天时让我帮你搜，我会生成官方链接给你点开。",14,SUB,false),lp(-1,-2,6));
        String[][] cards={
            {"plug","连接器","日历/联系人置顶，微信/淘宝/京东/美团/支付宝/抖音/高德/12306 等分类直连","connectors"},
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
                if(id.equals("call")) showVoiceCall();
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

    // ================= 连接器（v0.7.3 分类版，设备置顶） =================

    // 连接器真实 App 图标（assets/connectors/<id>.png，商标归各平台所有，仅作识别）
    final java.util.Map<String,Bitmap> connectorIconCache=new java.util.HashMap<>();
    View connectorIconView(Connectors.Service svc,int sizeDp){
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
        if(bmp!=null){ iv.setImageBitmap(bmp);
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp),dp(sizeDp)));
            return iv; }
        // 无真实图标的服务：品牌色圆角块 + 首字（商标归各平台，仅作识别）
        TextView fb=tv(svc.name.substring(0,1),Math.max(13,sizeDp*2/5),0xFFFFFFFF,true);
        fb.setGravity(Gravity.CENTER);
        int col=CARD2; try{ col=android.graphics.Color.parseColor(svc.color); }catch(Exception ignored){}
        fb.setBackground(round(col,Math.max(8,sizeDp/4)));
        fb.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp),dp(sizeDp)));
        return fb;
    }
    String connectorQuery=""; boolean connectorOnlyConnected=false; String connectorExpanded=null;
    void showConnectors(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("连接器",25,TEXT,true));
        col.addView(tv("分类直连你常用的软件：日历/联系人/消息/电话/通知在最前面；"
            +"点「连接」在官方页面自己登录（会话只存手机本地，我不收集密码）；"
            +"发布/下单/付款/拨号/发送永远由你在平台或系统里确认。",14,SUB,false),lp(-1,-2,6));
        // 搜索框（像截图顶部）
        LinearLayout searchBar=new LinearLayout(this);
        EditText search=input("搜索连接器…",false);
        search.setText(connectorQuery); search.setSelection(connectorQuery.length());
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,a,e)->{ connectorQuery=search.getText().toString(); showConnectors(); return true; });
        Button searchGo=btn("搜索",CARD2,TEXT); searchGo.setTextSize(13);
        searchGo.setOnClickListener(v->{ connectorQuery=search.getText().toString(); showConnectors(); });
        searchBar.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams sg=new LinearLayout.LayoutParams(-2,-2); sg.leftMargin=dp(8);
        searchBar.addView(searchGo,sg);
        col.addView(searchBar,lp(-1,-2,12));
        // 可用 / 已连接 切换（像截图）
        LinearLayout tabs=new LinearLayout(this);
        Button tabAll=btn("可用",connectorOnlyConnected?CARD2:PRIMARY,connectorOnlyConnected?TEXT:ON_PRIMARY);
        Button tabConn=btn("已连接",connectorOnlyConnected?PRIMARY:CARD2,connectorOnlyConnected?ON_PRIMARY:TEXT);
        tabAll.setOnClickListener(v->{ connectorOnlyConnected=false; showConnectors(); });
        tabConn.setOnClickListener(v->{ connectorOnlyConnected=true; showConnectors(); });
        tabs.addView(tabAll,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams tc=new LinearLayout.LayoutParams(0,-2,1); tc.leftMargin=dp(8);
        tabs.addView(tabConn,tc);
        col.addView(tabs,lp(-1,-2,10));
        String q=connectorQuery.trim();
        int shown=0;
        for(String cat:Connectors.CATEGORIES){
            java.util.List<Connectors.Service> list=new java.util.ArrayList<>();
            for(Connectors.Service svc:Connectors.inCategory(cat)){
                if(!q.isEmpty() && !svc.name.contains(q) && !svc.id.contains(q.toLowerCase())) continue;
                if(connectorOnlyConnected && !svc.isDevice() && !store.connectorConnected(svc.id)) continue;
                list.add(svc);
            }
            if(list.isEmpty()) continue;
            shown+=list.size();
            LinearLayout headRow=new LinearLayout(this); headRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView catTv=tv(cat,17,TEXT,true);
            headRow.addView(catTv,new LinearLayout.LayoutParams(0,-2,1));
            headRow.addView(tv(list.size()+" 个",13,SUB,false));
            col.addView(headRow,lp(-1,-2,20));
            LinearLayout group=new LinearLayout(this); group.setOrientation(LinearLayout.VERTICAL);
            group.setBackground(round(CARD,18)); group.setPadding(dp(14),dp(6),dp(14),dp(6));
            boolean first=true;
            for(Connectors.Service svc:list){
                if(!first){ View div=new View(this); div.setBackgroundColor(LINE);
                    group.addView(div,new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)/2))); }
                first=false;
                group.addView(connectorRow(svc,cat));
            }
            col.addView(group,lp(-1,-2,8));
        }
        if(shown==0) col.addView(tv(connectorOnlyConnected?"还没有已连接的连接器，点「可用」去连接吧。":"没找到这个连接器，换个关键词试试。",14,SUB,false),lp(-1,-2,16));
        col.addView(tv("说明：这些平台的个人账号大多没有开放 API，直连方式是官方网页登录（你自己登录）+ App 跳转 + 官方搜索链接。"
            +"「来自你的设备」只在本机打开/读取，权限按需申请。我不会收集密码、不会绕过验证码，也不会替你下单/付款/发布/拨号/发短信——那些动作都由你确认。",13,SUB,false),lp(-1,-2,16));
        setPage("connectors",shell("连接器",page(col),"connect"));
    }
    View connectorRow(Connectors.Service svc,String cat){
        boolean connected=svc.isDevice()?deviceGranted(svc):store.connectorConnected(svc.id);
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0,dp(8),0,dp(8));
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(connectorIconView(svc,42));
        LinearLayout mid=new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
        mid.addView(tv(svc.name,16,TEXT,true));
        mid.addView(tv(svc.desc,13,SUB,false));
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(0,-2,1); mp.leftMargin=dp(12);
        row.addView(mid,mp);
        String action=svc.isDevice()?(connected?"查看":"授权"):(connected?"查看":"连接");
        Button act=btn(action,connected?CARD2:PRIMARY,connected?TEXT:ON_PRIMARY); act.setTextSize(13);
        act.setOnClickListener(v->{
            if(svc.isDevice()) openDeviceConnector(svc);
            else showConnectorWeb(svc, connected?svc.homeUrl:svc.loginUrl);
        });
        row.addView(act);
        String key=cat+":"+svc.id;
        row.setOnClickListener(v->{ connectorExpanded=key.equals(connectorExpanded)?null:key; showConnectors(); });
        wrap.addView(row);
        if(key.equals(connectorExpanded) && !svc.isDevice()){
            LinearLayout row2=new LinearLayout(this);
            Button app=btn("打开 App",CARD2,TEXT); app.setTextSize(13);
            app.setOnClickListener(v->openNativeApp(svc));
            row2.addView(app,new LinearLayout.LayoutParams(0,-2,1));
            if(connected){
                Button disc=btn("断开",CARD2,SUB); disc.setTextSize(13);
                disc.setOnClickListener(v->new AlertDialog.Builder(this)
                    .setTitle("断开 "+svc.name+"？")
                    .setMessage("将清除本机保存的连接状态。平台网页会话 Cookie 仍在浏览器内核中，可在平台内退出登录。")
                    .setPositiveButton("断开",(d,w)->{ store.setConnectorConnected(svc.id,false); showConnectors(); })
                    .setNegativeButton("取消",null).show());
                LinearLayout.LayoutParams d2=new LinearLayout.LayoutParams(0,-2,1); d2.leftMargin=dp(8);
                row2.addView(disc,d2);
            }
            wrap.addView(row2,lp(-1,-2,10));
            LinearLayout searchRow=new LinearLayout(this);
            EditText qq=input("在"+svc.name+"搜索…",false);
            Button go=btn("搜索",CARD2,TEXT); go.setTextSize(13);
            go.setOnClickListener(v->{
                String text=qq.getText().toString().trim();
                if(text.isEmpty()){ toast("先输入要搜的内容"); return; }
                showConnectorWeb(svc, svc.searchLink(text));
            });
            searchRow.addView(qq,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams g2=new LinearLayout.LayoutParams(-2,-2); g2.leftMargin=dp(8);
            searchRow.addView(go,g2);
            wrap.addView(searchRow,lp(-1,-2,8));
        }
        return wrap;
    }
    boolean deviceGranted(Connectors.Service svc){
        if(svc.id.equals("calendar"))
            return checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED;
        if(svc.id.equals("contacts"))
            return checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED;
        return true; // 消息/电话/通知打开系统页面不需要额外权限
    }
    void openDeviceConnector(Connectors.Service svc){
        try{
            if(svc.id.equals("calendar")){
                if(!deviceGranted(svc)){ requestPermissions(new String[]{Manifest.permission.READ_CALENDAR},21); return; }
                Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse("content://com.android.calendar/time"));
                startActivity(i); return;
            }
            if(svc.id.equals("contacts")){
                if(!deviceGranted(svc)){ requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},22); return; }
                startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("content://contacts/people/"))); return;
            }
            if(svc.id.equals("messages")){
                Intent i=new Intent(Intent.ACTION_MAIN); i.addCategory(Intent.CATEGORY_APP_MESSAGING);
                startActivity(i); return;
            }
            if(svc.id.equals("phone")){
                startActivity(new Intent(Intent.ACTION_DIAL)); return; // 只打开拨号盘，不自动拨出
            }
            if(svc.id.equals("notifications")){
                Intent i=new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
                i.putExtra("android.provider.extra.APP_PACKAGE",getPackageName());
                startActivity(i); return;
            }
        }catch(Exception e){ toast("没能打开"+svc.name+"，请从系统桌面打开"); }
    }
    void openNativeApp(Connectors.Service svc){
        Intent launch=getPackageManager().getLaunchIntentForPackage(svc.pkg);
        if(launch!=null){ startActivity(launch); return; }
        toast("没检测到"+svc.name+" App，打开官方网页");
        showConnectorWeb(svc, svc.homeUrl);
    }
    void showConnectorWeb(Connectors.Service svc,String url){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10),dp(8),dp(10),dp(8));
        Button back=btn("← 连接器",CARD,TEXT); back.setTextSize(13);
        back.setOnClickListener(v->showConnectors());
        bar.addView(back);
        LinearLayout.LayoutParams cip=new LinearLayout.LayoutParams(dp(28),dp(28)); cip.leftMargin=dp(10);
        View cicon=connectorIconView(svc,28); cicon.setLayoutParams(cip); bar.addView(cicon);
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
        root.setBackgroundColor(BG);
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
    int settingsBg(){ return dark?BG:0xFFF2F2F5; }
    int settingsCard(){ return dark?CARD:0xFFFFFFFF; }
    View settingsShell(String title, LinearLayout col, boolean hub){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(settingsBg());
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
        ScrollView s=new ScrollView(this); s.setBackgroundColor(settingsBg());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16),dp(10),dp(16),dp(30));
        s.addView(col);
        root.addView(s,new LinearLayout.LayoutParams(-1,0,1));
        return root;
    }
    LinearLayout settingsGroup(LinearLayout col,String[][] rows){
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(settingsCard(),20));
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
            {"star","本机小脑","localbrain","简单问题本机秒答，不走云端；可选端侧小模型说明"},
        });
        settingsGroup(col,new String[][]{
            {"plug","连接器","connectors","日历/联系人置顶，国内常用软件分类直连"},
            {"wallet","钱包","wallet","小白不代付款，付款都在平台内由你确认"},
            {"lock","安全凭证存储库","vault","已保存的 API Key（脱敏显示，可删除）"},
            {"shield","权限","permissions","麦克风、通知等权限状态"},
            {"chat","消息渠道","channels","连接器与通知渠道"},
            {"device","设备","device","这台手机的信息"},
        });
        settingsGroup(col,new String[][]{
            {"bell","通知","notifications","晨间简报与提醒"},
            {"sun","外观","appearance","深浅主题与小白动画"},
            {"globe","浏览器","browser","连接器网页缓存与 Cookie"},
            {"speaker","声音和虚拟形象","voice","朗读、语速与小白形象"},
            {"lock","应用锁","applock","PIN 码锁定小白"},
            {"star","设为默认助手","defaultAssistant","在系统设置里把小白设为默认助手"},
        });
        settingsGroup(col,new String[][]{
            {"ticket","兑换推荐码","redeem","开源版无推荐码，可本地保存"},
        });
        settingsGroup(col,new String[][]{
            {"library","数据控制","data","导出或清除你的数据"},
            {"note","报告问题","report","反馈到 GitHub Issues"},
            {"help","帮助与支持","help","常见问题与项目主页"},
            {"file","法律信息","legal","开源许可与隐私说明"},
        });
        LinearLayout acct=new LinearLayout(this); acct.setOrientation(LinearLayout.VERTICAL);
        acct.setBackground(round(settingsCard(),20));
        acct.setPadding(dp(18),dp(16),dp(18),dp(16));
        acct.addView(tv("你的账户",17,TEXT,true));
        acct.addView(tv("小白本地版 · 数据只存在这台手机上，没有云端账户。",14,SUB,false),lp(-1,-2,6));
        col.addView(acct,lp(-1,-2,16));
        settingsGroup(col,new String[][]{
            {"logout","退出","logout","清除连接器会话与 Key，回到演示模式"},
        });
        col.addView(tv("小白 v0.6.9 · 简单问题本机秒答，复杂问题走自选免费大模型",12,SUB,false),lp(-1,-2,10));
        setPage("settings",settingsShell("设置",col,true));
    }
    LinearLayout subCol(String desc){
        LinearLayout col=new LinearLayout(this);
        if(desc!=null && !desc.isEmpty()) col.addView(tv(desc,14,SUB,false),lp(-1,-2,2));
        return col;
    }
    LinearLayout subCard(LinearLayout col){
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(settingsCard(),20));
        card.setPadding(dp(16),dp(14),dp(16),dp(14));
        col.addView(card,lp(-1,-2,14));
        return card;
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
                title="安全凭证存储库"; col=subCol("Key 只存在手机本地，这里脱敏显示。删除后需重新粘贴。");
                for(Providers.Provider pr:Providers.ALL){
                    if(!pr.needsKey) continue;
                    LinearLayout card=subCard(col);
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
                card.addView(tv("小白版本：v0.6.3",15,TEXT,false),lp(-1,-2,8));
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
                LinearLayout card=subCard(col);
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
                Button clearChat=btn("清除全部聊天",CARD2,0xFFE5484D);
                clearChat.setOnClickListener(v->confirm("清除聊天？","主聊天和旁聊都会被清空，记忆和目标保留。",()->{
                    store.prefs.edit().remove("conversations").commit();
                    conv=store.conversation("main"); toast("聊天已清除");
                }));
                col.addView(clearChat,lp(-1,-2,12));
                Button clearMem=btn("清除长期记忆",CARD2,0xFFE5484D);
                clearMem.setOnClickListener(v->confirm("清除记忆？","小白记住的关于你的事都会被删除。",()->{
                    store.prefs.edit().remove("memories").commit(); toast("记忆已清除");
                }));
                col.addView(clearMem,lp(-1,-2,12));
                Button clearAll=btn("清除全部数据",CARD2,0xFFE5484D);
                clearAll.setOnClickListener(v->confirm("清除全部数据？","聊天、记忆、目标、笔记、点子、动态、空间、资源库和全部 Key 都会被删除，无法恢复。",()->{
                    store.prefs.edit().clear().commit();
                    applyTheme(); conv=store.conversation("main");
                    toast("已清除全部数据"); showSettings();
                }));
                col.addView(clearAll,lp(-1,-2,12));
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
                card.addView(tv("简单问题，本机秒答",16,TEXT,true),lp(-1,-2,4));
                card.addView(tv("v0.6.9 内置本机小脑：闲聊问候、时间日期星期、算数（含中文数字）、单位换算、提醒/笔记/记忆/目标、常见常识、简单翻译，都在这台手机上直接回答，毫秒级、不走云端、没网也能答。复杂问题才去请云端免费大模型。",14,SUB,false),lp(-1,-2,8));
                card.addView(tv("试试这样说",16,TEXT,true),lp(-1,-2,14));
                card.addView(tv("「现在几点」「明天星期几」「三加五」「100公里等于多少米」「30分钟后提醒我喝水」「记笔记：买葱」「讲个笑话」",14,SUB,false),lp(-1,-2,8));
                card.addView(tv("生日提醒（全本机）",16,TEXT,true),lp(-1,-2,14));
                card.addView(tv("跟小白说「我的生日是X月X日」，当天我主动问候；说「记住妈妈生日是X月X日」，我提前一天提醒。也可以授权我读手机日历和联系人生日，自动提前一天提醒——只在本机读，不上传。",14,SUB,false),lp(-1,-2,8));
                Button authB=btn("授权读日历和联系人生日",PRIMARY,ON_PRIMARY);
                authB.setOnClickListener(v->{
                    java.util.List<String> need=new java.util.ArrayList<>();
                    if(checkSelfPermission(Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.READ_CALENDAR);
                    if(checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.READ_CONTACTS);
                    if(need.isEmpty()) toast("已经授权啦，我每天帮你盯着生日");
                    else requestPermissions(need.toArray(new String[0]),9);
                });
                col.addView(authB,lp(-1,-2,14));
                card.addView(tv("本地小模型（已预配置，打开即用）",16,TEXT,true),lp(-1,-2,14));
                TextView lmStatus=tv(LocalModel.status(this),14,SUB,false);
                card.addView(lmStatus,lp(-1,-2,8));
                card.addView(tv("不用你配置：首次打开小白已在后台自动下载 Qwen2.5-0.5B 本地模型（约491MB，WiFi时下载、断点续传，不花流量钱），下好自动启用。简单问题在手机本地答，更快、没网也能聊（通话也一样）；复杂或需要联网的，自动请云端大模型。下载期间聊天照常。",14,SUB,false),lp(-1,-2,8));
                Button lmBig=btn("升级更聪明的1.5B（约1.12GB，可选）",BTN,TEXT);
                lmBig.setOnClickListener(v->{ toast("开始下载1.5B，WiFi下更快，可断点续传");
                    new Thread(()->{ boolean ok=LocalModel.download(this,true,(d,t,m)->runOnUiThread(()->lmStatus.setText(m+" "+(d/1048576)+"/"+(t/1048576)+"MB")));
                        runOnUiThread(()->lmStatus.setText(ok?LocalModel.status(this):"下载未完成，下次可续传")); }).start(); });
                col.addView(lmBig,lp(-1,-2,10));
                Button lmDel=btn("删除本地模型（释放空间）",BTN,TEXT);
                lmDel.setOnClickListener(v->{ LocalModel.deleteAll(this); lmStatus.setText(LocalModel.status(this)); toast("已删除，下次打开会重新自动下载"); });
                col.addView(lmDel,lp(-1,-2,10));
                break; }
            case "help": {
                title="帮助与支持"; col=subCol("");
                LinearLayout card=subCard(col);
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
                LinearLayout card=subCard(col);
                card.addView(tv("开源许可：MIT License。本项目为原创实现，界面体验参考 Muse App 的公开样式，不包含也不复制 Muse 的模型与内部实现。",14,TEXT,false),lp(-1,-2,4));
                card.addView(tv("隐私：API Key、聊天、记忆、目标只存在你的手机本地；连接器登录在各平台官方页面完成，小白不收集密码。请求模型时会把对话内容发送给你自己选择的模型服务商，请遵守其条款。",14,SUB,false),lp(-1,-2,12));
                break; }
            default:
                title="设置"; col=subCol(""); break;
        }
        setPage("settings",settingsShell(title,col,false));
    }
    // ================= 模型配置（设置二级页） =================
    void showModelConfig(){
        inSettingsSub=true;
        LinearLayout col=new LinearLayout(this);
        LinearLayout mascotRow=new LinearLayout(this); mascotRow.setGravity(Gravity.CENTER);
        mascotRow.addView(makeMascot(88,108,false));
        col.addView(mascotRow,lp(-1,-2,4));
        // 模型选择
        col.addView(tv("小白的大脑（免费模型）",17,TEXT,true),lp(-1,-2,24));
        col.addView(tv("先选「服务商」（硅基流动、Gemini、Groq、OpenRouter、Ollama、演示模式都在这里），再选该服务商下面的「模型」。选择即自动保存，Key 填完离开输入框也会自动保存；最后点「测试连接」确认。Key 只存在你的手机本地。速度推荐（国内直连最快）：智谱 glm-4.7-flash、硅基流动 Qwen/Qwen2.5-7B-Instruct；Gemini/Groq 需代理、延迟大；DeepSeek-R1 类推理模型首字较慢。",14,SUB,false),lp(-1,-2,6));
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
        final TextView[] currentLabHolder={null};
        final TextView[] diagHolder={null};
        Runnable refreshCurrent=()->{
            if(currentLabHolder[0]!=null)
                currentLabHolder[0].setText("当前已保存："+Providers.byId(store.providerId()).name+" / "+store.model()+"（选择即自动保存）");
            if(diagHolder[0]!=null) diagHolder[0].setText(store.diagnosticsText());
        };
        java.util.function.Consumer<String> fillModels=(selectModel)->{
            Providers.Provider pr=Providers.ALL[Math.max(0,provSpin.getSelectedItemPosition())];
            modelSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,pr.models));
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
        TextView currentLab=tv("",13,SUB,false);
        currentLabHolder[0]=currentLab;
        col.addView(currentLab,lp(-1,-2,10));
        TextView diagLab=tv("",13,SUB,false);
        diagHolder[0]=diagLab;
        col.addView(diagLab,lp(-1,-2,12));
        refreshCurrent.run();
        // Keys
        col.addView(tv("免费模型 Key",17,TEXT,true),lp(-1,-2,26));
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
                key.setOnFocusChangeListener((v,has)->{
                    if(!has){ // 失焦即保存，不依赖保存按钮
                        store.saveKey(pid,key.getText().toString());
                        st.setText(Store.maskedKey(store.apiKey(pid)));
                        refreshCurrent.run();
                    }
                });
            }
            col.addView(card,lp(-1,-2,14));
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
        // 连接器 API
        col.addView(tv("连接器官方 API（可选）",17,TEXT,true),lp(-1,-2,26));
        col.addView(tv("微博/淘宝/京东/支付宝等开放平台的 AppKey/AppID 填在这里（自己申请，仅存本地）。不填也不影响「连接器」页的网页直连。",14,SUB,false),lp(-1,-2,6));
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
            col.addView(card,lp(-1,-2,14));
        }
        Button saveApi=btn("保存 API 配置",CARD,TEXT);
        saveApi.setOnClickListener(v->{
            android.content.SharedPreferences.Editor ed=store.prefs.edit();
            for(Map.Entry<String,EditText> e:apiFields.entrySet())
                ed.putString("api_"+e.getKey(),e.getValue().getText().toString().trim());
            ed.apply(); toast("API 配置已保存（仅存本地）");
        });
        col.addView(saveApi,lp(-1,-2,16));
        col.addView(tv("关于：小白 v0.7.0。语音通话提速：本机秒答、逐句早播、打断即停。本机小脑内置：闲聊/时间/计算/换算/提醒笔记等简单问题在本机毫秒直答不走云端，复杂问题再走免费大模型。单个助手，界面与 Muse 一致（主聊天/动态/点子/目标/小白互联功能，更多：资源库/连接器/创建空间，旁聊），"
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
        if(code==21||code==22){ showConnectors(); return; }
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
    void pickImage(){
        Intent i=new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        startActivityForResult(Intent.createChooser(i,"选择图片"),10);
    }
    void pickFile(){
        Intent i=new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        startActivityForResult(Intent.createChooser(i,"选择文件"),11);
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
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        final Uri uri=data.getData();
        if(requestCode==10){
            io.execute(()->{
                try{
                    InputStream is=getContentResolver().openInputStream(uri);
                    Bitmap bmp=BitmapFactory.decodeStream(is);
                    if(bmp==null) throw new Exception("图片读不出来");
                    // 存入资源库
                    File f=new File(getFilesDir(),"img_"+System.currentTimeMillis()+".jpg");
                    FileOutputStream fos=new FileOutputStream(f);
                    bmp.compress(Bitmap.CompressFormat.JPEG,88,fos); fos.close();
                    store.addResource("image","图片",f.getAbsolutePath());
                    int max=1024;
                    if(bmp.getWidth()>max || bmp.getHeight()>max){
                        float scale=Math.min((float)max/bmp.getWidth(),(float)max/bmp.getHeight());
                        bmp=Bitmap.createScaledBitmap(bmp,(int)(bmp.getWidth()*scale),(int)(bmp.getHeight()*scale),true);
                    }
                    ByteArrayOutputStream baos=new ByteArrayOutputStream();
                    bmp.compress(Bitmap.CompressFormat.JPEG,80,baos);
                    pendingBitmap=bmp;
                    pendingImageBase64=Base64.encodeToString(baos.toByteArray(),Base64.NO_WRAP);
                    runOnUiThread(()->toast("图片已附上（也存入资源库），输入问题后点发送"));
                }catch(Exception e){
                    runOnUiThread(()->toast("出错了："+e.getMessage()));
                }
            });
        } else if(requestCode==11){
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
