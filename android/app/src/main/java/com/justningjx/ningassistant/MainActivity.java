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
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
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
 * 小白 v0.4.2 —— 单个助手，界面与 Muse App 一致：
 * 主聊天 / 动态 / 点子 / 目标 / 小白互联功能，更多：资源库 / 连接器 / 创建空间，旁聊。
 * 连接器直连微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/汽水音乐。
 * 体验与架构为原创高仿实现，大脑是用户自选的免费大模型。
 */
public class MainActivity extends Activity {
    int BG, CARD, CARD2, TEXT, SUB, ACCENT, MINE, PILL, PRIMARY, ON_PRIMARY, LINE;
    boolean dark;
    Store store;
    FrameLayout content, drawerLayer;
    String pageId = "chat";
    String chatDraft = "";
    boolean reorderMode = false;
    final ExecutorService io = Executors.newCachedThreadPool();
    TextToSpeech tts; boolean ttsOn = false;
    String pendingImageBase64 = null; Bitmap pendingBitmap = null;
    // 当前会话（主聊天或旁聊）
    Store.Conversation conv;
    LinearLayout chatMsgs; ScrollView chatScroll; EditText chatInput;
    XiaobaiView chatMascot, headerMascot;
    // 语音通话
    volatile boolean callActive = false;
    TextView callStatus; XiaobaiView callMascot;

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
            BG=0xFF101014; CARD=0xFF1C1C22; CARD2=0xFF26262E; TEXT=0xFFF5F5F7;
            SUB=0xFF9A9AA2; ACCENT=0xFF2DD4BF; MINE=0xFF26262E;
            PILL=0xFF26262E; PRIMARY=0xFFF5F5F7; ON_PRIMARY=0xFF111111; LINE=0xFF2A2A32;
        } else {
            BG=0xFFFFFFFF; CARD=0xFFF5F5F7; CARD2=0xFFEDEEF0; TEXT=0xFF111111;
            SUB=0xFF8A8A8E; ACCENT=0xFF0F766E; MINE=0xFFEDEEF0;
            PILL=0xFFEDEEF0; PRIMARY=0xFF111111; ON_PRIMARY=0xFFFFFFFF; LINE=0xFFE8E8EA;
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
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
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
    void toast(String s){ Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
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
            public void onPoke(String phrase){}
            public void onLongPress(){ toast("我是小白，去设置里可以换我的模型"); }
        });
        m.setLayoutParams(new LinearLayout.LayoutParams(dp(wDp),dp(hDp)));
        return m;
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
        root.setBackgroundColor(BG);
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14),dp(12),dp(16),dp(4));
        FrameLayout burger=circleIconBtn("menu",CARD,44,22);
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
        tts = new TextToSpeech(this, status -> {
            if(status==TextToSpeech.SUCCESS) tts.setLanguage(Locale.CHINA);
        });
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(BG);
        content=new FrameLayout(this);
        root.addView(content,new FrameLayout.LayoutParams(-1,-1));
        drawerLayer=new FrameLayout(this); drawerLayer.setVisibility(View.GONE);
        root.addView(drawerLayer,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);
        showChat();
    }
    @Override protected void onDestroy(){
        callActive=false;
        if(tts!=null){ tts.stop(); tts.shutdown(); }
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
        bottom.setPadding(dp(20),dp(10),dp(16),dp(22));
        FrameLayout gear=circleIconBtn("gear",CARD,56,27);
        gear.setOnClickListener(v->navigate("settings"));
        bottom.addView(gear);
        LinearLayout searchPill=new LinearLayout(this); searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setBackground(round(CARD,28)); searchPill.setPadding(dp(20),dp(16),dp(20),dp(16));
        searchPill.addView(icon("search",22,TEXT,false));
        TextView searchLab=tv("搜索",17,SUB,false);
        LinearLayout.LayoutParams sll=new LinearLayout.LayoutParams(-2,-2); sll.leftMargin=dp(8);
        searchPill.addView(searchLab,sll);
        searchPill.setOnClickListener(v->navigate("search"));
        LinearLayout.LayoutParams spp=new LinearLayout.LayoutParams(0,-2,1);
        spp.leftMargin=dp(12); spp.rightMargin=dp(12);
        bottom.addView(searchPill,spp);
        FrameLayout compose=circleIconBtn("compose",CARD,56,26);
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

    // ================= 主聊天（与截图一致的顶栏） =================
    void showChat(){
        if(conv==null) conv=store.conversation("main");
        boolean isMain=conv.id.equals("main");
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        // 顶栏：左汉堡圆钮 / 中头像+名字胶囊 / 右电话+礼物胶囊（线性布局预留空间，绝不重叠）
        LinearLayout header=new LinearLayout(this); header.setGravity(Gravity.TOP);
        header.setPadding(dp(14),dp(10),dp(14),dp(2));
        FrameLayout burger=circleIconBtn("menu",CARD,44,22);
        burger.setOnClickListener(v->openDrawer());
        header.addView(burger);
        LinearLayout center=new LinearLayout(this); center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        headerMascot=makeMascot(54,66,false);
        LinearLayout.LayoutParams hmp=new LinearLayout.LayoutParams(dp(54),dp(66));
        hmp.gravity=Gravity.CENTER_HORIZONTAL;
        center.addView(headerMascot,hmp);
        TextView namePill=tv(isMain?"小白":conv.title,14,TEXT,true);
        namePill.setSingleLine(true);
        namePill.setEllipsize(android.text.TextUtils.TruncateAt.END);
        namePill.setMaxWidth(dp(120));
        namePill.setGravity(Gravity.CENTER);
        GradientDrawable pillBg=round(BG,16);
        pillBg.setStroke(Math.max(1,dp(1)),LINE);
        namePill.setBackground(pillBg);
        namePill.setPadding(dp(14),dp(3),dp(14),dp(3));
        namePill.setElevation(dp(2));
        LinearLayout.LayoutParams nlp=new LinearLayout.LayoutParams(-2,-2);
        nlp.gravity=Gravity.CENTER_HORIZONTAL; nlp.topMargin=-dp(9);
        center.addView(namePill,nlp);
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
        chatMascot=null; // v0.4.2：按用户要求去掉右下角悬浮小白
        root.addView(chatFrame,new LinearLayout.LayoutParams(-1,0,1));
        if(conv.messages.isEmpty()){
            LinearLayout hero=new LinearLayout(this); hero.setOrientation(LinearLayout.VERTICAL);
            hero.setGravity(Gravity.CENTER_HORIZONTAL);
            hero.setPadding(dp(10),dp(18),dp(10),dp(4));
            XiaobaiView heroMascot=makeMascot(118,144,true);
            LinearLayout.LayoutParams heroLp=new LinearLayout.LayoutParams(dp(118),dp(144));
            heroLp.gravity=Gravity.CENTER_HORIZONTAL;
            hero.addView(heroMascot,heroLp);
            TextView greet=tv(isMain?"你好，我是小白":"旁聊",22,TEXT,true);
            greet.setGravity(Gravity.CENTER);
            hero.addView(greet,lp(-1,-2,14));
            TextView sub=tv(isMain
                ? "有什么事交给我？试试说「记住我喜欢…」，或点左上角打开侧边栏：动态、点子、目标、资源库、连接器、空间都在那里。"
                : "这是旁聊，聊点别的也不会打扰主聊天。想聊什么？",14,SUB,false);
            sub.setGravity(Gravity.CENTER);
            sub.setLineSpacing(dp(3),1f);
            hero.addView(sub,lp(-1,-2,8));
            if(isMain){
                TextView modelLab=tv(Providers.byId(store.providerId()).name+" · "+store.model(),11,SUB,false);
                modelLab.setGravity(Gravity.CENTER);
                modelLab.setSingleLine(true);
                modelLab.setEllipsize(android.text.TextUtils.TruncateAt.END);
                hero.addView(modelLab,lp(-1,-2,10));
            }
            chatMsgs.addView(hero,lp(-1,-2,2));
            if(isMain) addOptions(new String[]{"现在几点","章丘天气怎么样","帮我列个今日计划"});
        } else {
            for(String[] m:conv.messages){
                if(m[0].equals("user")) addBubble("我",m[1],true);
                else addBubble("小白",Tools.stripProtocol(m[1]),false);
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
                else if(idx==2){ ttsOn=!ttsOn; if(!ttsOn && tts!=null) tts.stop();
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
    TextView bubbleInto(LinearLayout container,String who,String text,boolean mine){
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        if(!mine){
            LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(XiaobaiView.avatarView(this,26));
            wrap.addView(head);
        } // 用户气泡不加「我」标签（与 Muse 一致）
        TextView bubble=tv("",16,TEXT,false);
        bubble.setText(Markdown.render(text));
        bubble.setMovementMethod(LinkMovementMethod.getInstance());
        bubble.setBackground(round(mine?MINE:CARD,18));
        bubble.setPadding(dp(15),dp(11),dp(15),dp(11));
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
                    if(tts!=null) tts.speak(plain,TextToSpeech.QUEUE_FLUSH,null,"xiaobai-read");
                } else {
                    store.addNote(plain);
                    toast("已收藏到资源库");
                }
            }).show();
            return true;
        });
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
        bp.gravity=mine?Gravity.END:Gravity.START; bp.topMargin=dp(3);
        bp.leftMargin=mine?dp(52):dp(32); bp.rightMargin=mine?0:dp(40);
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
    void addOptions(String[] options){
        if(options==null || options.length==0) return;
        LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.VERTICAL);
        for(String opt:options){
            if(opt.isEmpty()) continue;
            Button b=btn(opt,CARD,TEXT); b.setTextSize(14);
            b.setBackground(round(CARD,22)); b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            b.setPadding(dp(16),dp(11),dp(16),dp(11));
            b.setOnClickListener(v->{ chatMsgs.removeView(row); sendMessage(opt); });
            row.addView(b,lp(-1,-2,6));
        }
        chatMsgs.addView(row,lp(-1,-2,4)); scrollChat();
    }
    void setMascotState(XiaobaiView.State s){
        if(chatMascot!=null) chatMascot.setState(s);
        if(headerMascot!=null) headerMascot.setState(s);
        if(callMascot!=null) callMascot.setState(s);
    }

    void sendMessage(String text){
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
        final TextView thinking=addBubble("小白","···",false);
        io.execute(()->{
            try{
                String finalOut=agentLoop(c,image,thinking);
                runOnUiThread(()->{
                    String display=Tools.stripProtocol(finalOut);
                    thinking.setText(Markdown.render(display.isEmpty()?"（无内容）":display));
                    addOptions(Tools.parseOptions(finalOut));
                    setMascotState(XiaobaiView.State.HAPPY);
                    if(ttsOn && tts!=null)
                        tts.speak(display,TextToSpeech.QUEUE_FLUSH,null,"xiaobai");
                    scrollChat();
                });
            }catch(Exception e){
                runOnUiThread(()->{ thinking.setText("出错了："+e.getMessage());
                    setMascotState(XiaobaiView.State.IDLE); });
            }
        });
    }
    String agentLoop(Store.Conversation c,String image,TextView thinking) throws Exception {
        String out="";
        for(int step=0; step<4; step++){
            final boolean first = step==0;
            out=ChatClient.chat(store,new ArrayList<>(c.messages),first?image:null,partial->
                runOnUiThread(()->{
                    String d=Tools.stripProtocol(partial);
                    if(!d.isEmpty()) setMascotState(XiaobaiView.State.TALKING);
                    if(thinking!=null) thinking.setText(d.isEmpty()?"···":d);
                    scrollChat();
                }));
            Tools.Call call=Tools.parseCall(out);
            if(call==null){
                c.messages.add(new String[]{"assistant",out});
                store.upsertConversation(c);
                return out;
            }
            c.messages.add(new String[]{"assistant",out});
            runOnUiThread(()->addToolNote("· "+Tools.label(call.name)+" ·"));
            String result=Tools.execute(this,store,call);
            c.messages.add(new String[]{"user","【工具结果】"+result});
            store.upsertConversation(c);
        }
        String fallback="工具步骤用完了，这是目前查到的信息，见上方。";
        c.messages.add(new String[]{"assistant",fallback});
        store.upsertConversation(c);
        return fallback;
    }

    // ================= 语音通话（顶栏电话） =================
    void showVoiceCall(){
        callActive=true;
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG); root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24),dp(30),dp(24),dp(24));
        root.addView(tv("小白",26,TEXT,true));
        callStatus=tv("点下面的麦克风，和小白说话吧",15,SUB,false);
        root.addView(callStatus,lp(-1,-2,8));
        callMascot=makeMascot(190,232,false);
        LinearLayout.LayoutParams cmp=new LinearLayout.LayoutParams(dp(190),dp(232));
        cmp.topMargin=dp(26);
        root.addView(callMascot,cmp);
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER);
        Button mic=btn("说话",PRIMARY,ON_PRIMARY); mic.setTextSize(17);
        mic.setPadding(dp(26),dp(14),dp(26),dp(14));
        mic.setOnClickListener(v->startVoice(true));
        Button end=btn("挂断",0xFFDC2626,0xFFFFFFFF); end.setTextSize(17);
        end.setPadding(dp(26),dp(14),dp(26),dp(14));
        end.setOnClickListener(v->{
            callActive=false;
            if(tts!=null) tts.stop();
            conv=store.conversation("main"); showChat();
        });
        row.addView(mic);
        LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-2,-2); ep.leftMargin=dp(16);
        row.addView(end,ep);
        root.addView(row,lp(-1,-2,34));
        root.addView(tv("通话内容会记在主聊天里。语音识别依赖手机系统服务。",13,SUB,false),lp(-1,-2,16));
        setPage("call",root);
    }
    void callTurn(String text){
        if(callStatus!=null) callStatus.setText("你说："+text);
        Store.Conversation c=store.conversation("main");
        c.messages.add(new String[]{"user",text});
        store.upsertConversation(c);
        setMascotState(XiaobaiView.State.THINKING);
        io.execute(()->{
            try{
                String out=agentLoop(c,null,null);
                String display=Tools.stripProtocol(out);
                runOnUiThread(()->{
                    if(!callActive) return;
                    if(callStatus!=null) callStatus.setText("小白："+display);
                    setMascotState(XiaobaiView.State.TALKING);
                    if(tts!=null) tts.speak(display,TextToSpeech.QUEUE_FLUSH,null,"xiaobai-call");
                });
            }catch(Exception e){
                runOnUiThread(()->{ if(callStatus!=null) callStatus.setText("出错了："+e.getMessage()); });
            }
        });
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
        head.addView(makeMascot(96,117,false));
        col.addView(head);
        col.addView(tv("小白互联功能",25,TEXT,true),lp(-1,-2,8));
        String connected=store.connectedConnectorsText();
        col.addView(tv(connected.isEmpty()
            ? "小白可以和你常用的平台互联：连接后，我能帮你在这些平台搜东西、打开页面。"
            : "已互联："+connected+"。聊天时让我帮你搜，我会生成官方链接给你点开。",14,SUB,false),lp(-1,-2,6));
        String[][] cards={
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

    // ================= 连接器（直连 10 平台） =================
    void showConnectors(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("连接器",25,TEXT,true));
        col.addView(tv("直连你常用的平台：点「连接」在官方页面自己登录（会话只存手机本地，我不收集密码）；"
            +"连接后小白能帮你在这些平台搜东西、打开页面。发布/下单/付款永远由你在平台内确认。",14,SUB,false),lp(-1,-2,6));
        for(Connectors.Service svc:Connectors.ALL){
            boolean connected=store.connectorConnected(svc.id);
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
            TextView initial=tv(svc.name.substring(0,1),16,TEXT,true);
            initial.setGravity(Gravity.CENTER);
            initial.setBackground(circle(CARD2));
            head.addView(initial,new LinearLayout.LayoutParams(dp(40),dp(40)));
            TextView svcName=tv(svc.name,18,TEXT,true);
            LinearLayout.LayoutParams snp=new LinearLayout.LayoutParams(0,-2,1); snp.leftMargin=dp(12);
            head.addView(svcName,snp);
            head.addView(tv(connected?"● 已连接":"○ 未连接",13,connected?ACCENT:SUB,true));
            card.addView(head);
            card.addView(tv(svc.desc,14,SUB,false),lp(-1,-2,5));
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
            card.addView(row,lp(-1,-2,12));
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
            card.addView(searchRow,lp(-1,-2,10));
            col.addView(card,lp(-1,-2,14));
        }
        col.addView(tv("说明：这些平台的个人账号大多没有开放 API，直连方式是官方网页登录（你自己登录）+ App 跳转 + 官方搜索链接。"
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
        root.setBackgroundColor(BG);
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10),dp(8),dp(10),dp(8));
        Button back=btn("← 连接器",CARD,TEXT); back.setTextSize(13);
        back.setOnClickListener(v->showConnectors());
        bar.addView(back);
        TextView title=tv(svc.name,16,TEXT,true);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1); tp.leftMargin=dp(10);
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

    // ================= 设置 =================
    void showSettings(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("设置",25,TEXT,true));
        LinearLayout mascotRow=new LinearLayout(this); mascotRow.setGravity(Gravity.CENTER);
        mascotRow.addView(makeMascot(112,137,false));
        col.addView(mascotRow,lp(-1,-2,12));
        col.addView(tv("这是小白：白色圆脸、胖乎乎的。点它、拖它试试。",13,SUB,false),lp(-1,-2,2));
        // 模型选择
        col.addView(tv("小白的大脑（免费模型）",17,TEXT,true),lp(-1,-2,24));
        col.addView(tv("先选「服务商」（硅基流动、Gemini、Groq、OpenRouter、Ollama、演示模式都在这里），再选该服务商下面的「模型」。填好 Key 后点下方「保存全部配置」一次保存，再点「测试连接」确认。Key 只存在你的手机本地。",14,SUB,false),lp(-1,-2,6));
        Spinner provSpin=new Spinner(this);
        String[] provNames=new String[Providers.ALL.length];
        for(int i=0;i<Providers.ALL.length;i++) provNames[i]=Providers.ALL[i].name;
        provSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,provNames));
        Spinner modelSpin=new Spinner(this);
        Runnable fillModels=()->{
            Providers.Provider pr=Providers.ALL[provSpin.getSelectedItemPosition()];
            modelSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,pr.models));
        };
        final boolean[] initializing={true};
        provSpin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> a,View v,int i,long l){ if(!initializing[0]) fillModels.run(); }
            public void onNothingSelected(AdapterView<?> a){}
        });
        for(int i=0;i<Providers.ALL.length;i++)
            if(Providers.ALL[i].id.equals(store.providerId())) provSpin.setSelection(i);
        fillModels.run();
        Providers.Provider curProv=Providers.byId(store.providerId());
        for(int i=0;i<curProv.models.length;i++)
            if(curProv.models[i].equals(store.model())) modelSpin.setSelection(i);
        initializing[0]=false;
        col.addView(tv("服务商",14,SUB,true),lp(-1,-2,14)); col.addView(provSpin,lp(-1,-2,6));
        col.addView(tv("模型",14,SUB,true),lp(-1,-2,14)); col.addView(modelSpin,lp(-1,-2,6));
        TextView currentLab=tv("当前已保存："+Providers.byId(store.providerId()).name+" / "+store.model(),13,SUB,false);
        col.addView(currentLab,lp(-1,-2,12));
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
            currentLab.setText("当前已保存："+Providers.byId(store.providerId()).name+" / "+store.model());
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
                        testResult.setText(r); toast("连接成功"); });
                }catch(Exception e){
                    runOnUiThread(()->{ test.setEnabled(true); test.setText("测试连接");
                        testResult.setText(e.getMessage()); });
                }
            });
        });
        col.addView(test,lp(-1,-2,12));
        col.addView(testResult,lp(-1,-2,10));
        // 外观
        col.addView(tv("外观与互动",17,TEXT,true),lp(-1,-2,26));
        CheckBox darkBox=new CheckBox(this);
        darkBox.setText("深色主题（默认浅色，与 Muse 一致）");
        darkBox.setTextColor(TEXT); darkBox.setTextSize(15);
        darkBox.setChecked(dark);
        darkBox.setOnCheckedChangeListener((v,checked)->{
            store.prefs.edit().putBoolean("dark_mode",checked).apply();
            applyTheme(); showSettings();
        });
        col.addView(darkBox,lp(-1,-2,8));
        CheckBox animBox=new CheckBox(this);
        animBox.setText("小白动画（呼吸/互动，关掉更省电）");
        animBox.setTextColor(TEXT); animBox.setTextSize(15);
        animBox.setChecked(store.prefs.getBoolean("mascot_animate",true));
        animBox.setOnCheckedChangeListener((v,checked)->
            store.prefs.edit().putBoolean("mascot_animate",checked).apply());
        col.addView(animBox,lp(-1,-2,6));
        CheckBox ttsBox=new CheckBox(this);
        ttsBox.setText("朗读小白的回复");
        ttsBox.setTextColor(TEXT); ttsBox.setTextSize(15);
        ttsBox.setChecked(ttsOn);
        ttsBox.setOnCheckedChangeListener((v,checked)->{
            ttsOn=checked; if(!checked && tts!=null) tts.stop();
        });
        col.addView(ttsBox,lp(-1,-2,6));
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
        col.addView(tv("关于：小白 v0.4.2。单个助手，界面与 Muse 一致（主聊天/动态/点子/目标/小白互联功能，更多：资源库/连接器/创建空间，旁聊），"
            +"连接器直连微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/汽水音乐。"
            +"体验与架构为原创高仿实现，大脑是你自选的免费大模型。没填 Key 时把模型改成「演示模式」可先体验全部流程。",13,SUB,false),lp(-1,-2,16));
        setPage("settings",shell("设置",page(col),"chat"));
    }

    // ================= 语音与附件 =================
    void startVoice(final boolean forCall){
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},2);
            toast("请先允许录音权限，再点麦克风");
            return;
        }
        if(!SpeechRecognizer.isRecognitionAvailable(this)){
            toast("这台手机没有可用的语音识别服务");
            if(forCall && callStatus!=null)
                callStatus.setText("这台手机没有可用的语音识别服务（华为无谷歌服务时常见）");
            return;
        }
        if(forCall && callStatus!=null) callStatus.setText("请说话…");
        SpeechRecognizer sr=SpeechRecognizer.createSpeechRecognizer(this);
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN");
        sr.setRecognitionListener(new RecognitionListener(){
            public void onReadyForSpeech(Bundle p){ if(!forCall) toast("请说话…"); }
            public void onBeginningOfSpeech(){}
            public void onRmsChanged(float v){}
            public void onBufferReceived(byte[] b){}
            public void onEndOfSpeech(){}
            public void onError(int e){
                toast("语音识别失败（"+e+"），再试一次");
                if(forCall && callStatus!=null) callStatus.setText("没听清，再点麦克风试一次");
                sr.destroy();
            }
            public void onResults(Bundle results){
                ArrayList<String> texts=results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if(texts!=null && !texts.isEmpty()){
                    if(forCall && callActive) callTurn(texts.get(0));
                    else if(chatInput!=null){
                        chatInput.setText(texts.get(0));
                        chatInput.setSelection(chatInput.getText().length());
                    }
                }
                sr.destroy();
            }
            public void onPartialResults(Bundle p){}
            public void onEvent(int t,Bundle p){}
        });
        sr.startListening(i);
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
