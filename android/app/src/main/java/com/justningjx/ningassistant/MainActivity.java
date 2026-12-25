package com.justningjx.ningassistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.text.InputType;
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
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 小白 v0.3.0 —— 界面与 Muse App 一致的左侧边栏结构：
 * 主聊天 / 动态 / 点子 / 目标 / 伙伴 / 协作项目 / 伙伴互联 / 设置。
 * 伙伴由用户自己创建：等于多个不同模型的小白 集成在一起，
 * 可以互相沟通（伙伴互联群聊）、相互协作（协作项目）。
 * 体验与架构为原创高仿实现，大脑是用户自选的免费大模型。
 */
public class MainActivity extends Activity {
    // 主题色（浅色默认，与截图一致；设置里可切深色）
    int BG, CARD, CARD2, TEXT, SUB, ACCENT, GOLD, MINE, PILL, PRIMARY, ON_PRIMARY;
    boolean dark;
    Store store;
    List<Providers.Partner> partners = new ArrayList<>();
    Providers.Partner current;
    FrameLayout content, drawerLayer;
    String pageId = "chat";
    boolean reorderMode = false;
    final ExecutorService io = Executors.newCachedThreadPool();
    TextToSpeech tts; boolean ttsOn = false;
    String pendingImageBase64 = null; Bitmap pendingBitmap = null;
    // 主聊天状态
    final List<String[]> history = new ArrayList<>();
    LinearLayout chatMsgs; ScrollView chatScroll; EditText chatInput;
    // 伙伴互联群聊状态
    final List<String[]> groupLog = new ArrayList<>(); // [speaker, text]
    final Set<String> groupSelected = new HashSet<>();
    volatile boolean groupStop = false;
    LinearLayout groupMsgs; ScrollView groupScroll;
    MascotView chatMascot;
    MascotView makeMascot(int sizeDp){
        MascotView m=new MascotView(this);
        m.setAnimate(store.prefs.getBoolean("mascot_animate",true));
        m.setListener(new MascotView.Listener(){
            public void onPoke(String phrase){}
            public void onLongPress(){ toast("长按小白：去切换伙伴"); showPartners(); }
        });
        m.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp),dp(sizeDp)));
        return m;
    }

    // 侧边栏菜单定义：id, 图标, 名称
    static final String[][] MENU = {
        {"chat","💬","主聊天"},
        {"feed","📰","动态"},
        {"ideas","💡","点子"},
        {"goals","☑️","目标"},
        {"partners","👥","伙伴"},
        {"projects","🤝","协作项目"},
        {"group","🔗","伙伴互联"},
        {"connectors","🧩","连接器"},
        {"settings","⚙️","设置"},
    };

    void applyTheme(){
        dark = store.prefs.getBoolean("dark_mode", false);
        if(dark){
            BG=0xFF0F1420; CARD=0xFF1B2436; CARD2=0xFF232F47; TEXT=0xFFF2F5FA;
            SUB=0xFF9FB0C7; ACCENT=0xFF2DD4BF; GOLD=0xFFF59E0B; MINE=0xFF14532D;
            PILL=0xFF232F47; PRIMARY=0xFF2DD4BF; ON_PRIMARY=0xFF06231D;
        } else {
            BG=0xFFFFFFFF; CARD=0xFFF5F5F7; CARD2=0xFFEDEEF0; TEXT=0xFF111111;
            SUB=0xFF8A8A8E; ACCENT=0xFF0F766E; GOLD=0xFFD97706; MINE=0xFFEDEEF0;
            PILL=0xFFEDEEF0; PRIMARY=0xFF111111; ON_PRIMARY=0xFFFFFFFF;
        }
    }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    GradientDrawable round(int color,int radius){
        GradientDrawable g=new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radius)); return g;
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
        col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(18),dp(16),dp(18),dp(24));
        s.addView(col); return s;
    }
    /** 带顶栏（汉堡按钮 + 标题）的页面外壳，与 Muse 一致的侧边栏入口。 */
    View shell(String title, View body){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10),dp(10),dp(14),dp(6));
        Button burger=btn("☰",BG,TEXT); burger.setTextSize(22);
        burger.setPadding(dp(10),dp(4),dp(10),dp(4));
        burger.setOnClickListener(v->openDrawer());
        bar.addView(burger);
        TextView t=tv(title,19,TEXT,true);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1); tp.leftMargin=dp(4);
        bar.addView(t,tp);
        root.addView(bar);
        root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        return root;
    }
    void setPage(String id, View v){
        pageId=id; content.removeAllViews(); content.addView(v); closeDrawer();
    }

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        store = new Store(this);
        applyTheme();
        partners = store.loadPartners();
        current = store.defaultPartner(partners);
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
        if(tts!=null){ tts.stop(); tts.shutdown(); }
        super.onDestroy();
    }
    @Override public void onBackPressed(){
        if(drawerLayer.getVisibility()==View.VISIBLE){ closeDrawer(); return; }
        if(!pageId.equals("chat")){ showChat(); return; }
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
    void openDrawer(){
        drawerLayer.removeAllViews();
        View scrim=new View(this); scrim.setBackgroundColor(0x66000000);
        scrim.setOnClickListener(v->closeDrawer());
        drawerLayer.addView(scrim,new FrameLayout.LayoutParams(-1,-1));
        ScrollView panelScroll=new ScrollView(this);
        panelScroll.setBackgroundColor(BG);
        LinearLayout panel=new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22),dp(44),dp(14),dp(24));
        String title = current!=null ? current.name : "小白";
        LinearLayout header=new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(makeMascot(76));
        TextView titleView=tv(title,34,TEXT,true);
        LinearLayout.LayoutParams tvLp=new LinearLayout.LayoutParams(0,-2,1); tvLp.leftMargin=dp(6);
        header.addView(titleView,tvLp);
        panel.addView(header);
        panel.addView(tv("选项卡",15,SUB,false),lp(-1,-2,34));
        panel.addView(tv(reorderMode?"点 ↑ ↓ 调整顺序，点任意项完成":"你可以长按来重新排序",16,SUB,false),lp(-1,-2,12));
        List<String[]> menu=orderedMenu();
        for(int i=0;i<menu.size();i++){
            final String[] m=menu.get(i); final int idx=i;
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            boolean sel=m[0].equals(pageId);
            if(sel) row.setBackground(round(PILL,16));
            row.setPadding(dp(14),dp(13),dp(10),dp(13));
            row.addView(tv(m[1],21,TEXT,false));
            TextView label=tv(m[2],21,TEXT,false);
            LinearLayout.LayoutParams labLp=new LinearLayout.LayoutParams(0,-2,1); labLp.leftMargin=dp(16);
            row.addView(label,labLp);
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
        panel.addView(tv("伙伴由你自己创建：多个不同模型的小白，\n可以互相沟通、协作办公。",13,SUB,false),lp(-1,-2,26));
        panelScroll.addView(panel);
        FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(
            (int)(getResources().getDisplayMetrics().widthPixels*0.84),-1);
        drawerLayer.addView(panelScroll,pp);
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
    void navigate(String id){
        switch(id){
            case "chat": showChat(); break;
            case "feed": showFeed(); break;
            case "ideas": showIdeas(); break;
            case "goals": showGoals(); break;
            case "partners": showPartners(); break;
            case "projects": showProjects(); break;
            case "group": showGroup(); break;
            case "connectors": showConnectors(); break;
            case "settings": showSettings(); break;
            default: showChat();
        }
    }
    Providers.Partner partnerById(String id){
        for(Providers.Partner p:partners) if(p.id.equals(id)) return p;
        return null;
    }

    // ================= 主聊天 =================
    void showChat(){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG); root.setPadding(dp(14),dp(6),dp(14),dp(8));
        HorizontalScrollView hsv=new HorizontalScrollView(this);
        LinearLayout chips=new LinearLayout(this);
        for(Providers.Partner p:partners){
            boolean sel = current!=null && p.id.equals(current.id);
            Button chip=btn(p.emoji+" "+p.name, sel?PRIMARY:CARD, sel?ON_PRIMARY:TEXT);
            chip.setTextSize(13);
            chip.setOnClickListener(v->{ current=p; history.clear(); showChat(); });
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2); cp.rightMargin=dp(8);
            chips.addView(chip,cp);
        }
        Button addChip=btn("＋ 创建伙伴",CARD,ACCENT); addChip.setTextSize(13);
        addChip.setOnClickListener(v->editPartner(null));
        chips.addView(addChip);
        hsv.addView(chips); root.addView(hsv);
        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(tv(current==null?"":current.emoji+" "+current.name+" · "+current.role+" · "+current.model,13,SUB,true),
            new LinearLayout.LayoutParams(0,-2,1));
        Button ttsBtn=btn(ttsOn?"🔊 朗读开":"🔇 朗读关",CARD,TEXT); ttsBtn.setTextSize(12);
        ttsBtn.setOnClickListener(v->{ ttsOn=!ttsOn; ttsBtn.setText(ttsOn?"🔊 朗读开":"🔇 朗读关");
            if(!ttsOn && tts!=null) tts.stop(); });
        head.addView(ttsBtn);
        root.addView(head,lp(-1,-2,8));
        chatScroll=new ScrollView(this);
        chatMsgs=new LinearLayout(this); chatMsgs.setOrientation(LinearLayout.VERTICAL);
        chatMsgs.setPadding(0,dp(8),0,dp(8));
        chatScroll.addView(chatMsgs);
        root.addView(chatScroll,new LinearLayout.LayoutParams(-1,0,1));
        if(history.isEmpty() && current!=null){
            LinearLayout hero=new LinearLayout(this); hero.setGravity(Gravity.CENTER);
            hero.addView(makeMascot(150));
            chatMsgs.addView(hero,lp(-1,-2,6));
            addBubble(current.emoji+" "+current.name,
                "你好，我是"+current.name+"。有什么事交给我？\n试试说「记住我喜欢…」「章丘天气怎么样」，或点左上角 ☰ 打开侧边栏：动态、点子、目标、伙伴、协作项目、伙伴互联都在那里。",false);
            addOptions(new String[]{"现在几点","章丘天气怎么样","帮我列个今日计划"});
        } else if(current!=null){
            for(String[] m:history){
                if(m[0].equals("user")) addBubble("我",m[1],true);
                else addBubble(current.emoji+" "+current.name,Tools.stripProtocol(m[1]),false);
            }
            scrollChat();
        }
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        Button attach=btn("📎",CARD,TEXT);
        attach.setOnClickListener(v->pickImage());
        Button mic=btn("🎤",CARD,TEXT);
        mic.setOnClickListener(v->startVoice());
        chatInput=input("和"+(current==null?"伙伴":current.name)+"说点什么…",false);
        Button send=btn("发送",PRIMARY,ON_PRIMARY);
        row.addView(attach);
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-2,-2); mp.leftMargin=dp(6);
        row.addView(mic,mp);
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(0,-2,1); ip.leftMargin=dp(6);
        row.addView(chatInput,ip);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-2,-2); sp.leftMargin=dp(6);
        row.addView(send,sp);
        root.addView(row,lp(-1,-2,6));
        send.setOnClickListener(v->{
            String text=chatInput.getText().toString().trim();
            if(text.isEmpty() && pendingImageBase64==null) return;
            chatInput.setText("");
            sendMessage(text.isEmpty()?"请看看这张图片":text);
        });
        FrameLayout frame=new FrameLayout(this);
        frame.addView(root,new FrameLayout.LayoutParams(-1,-1));
        chatMascot=makeMascot(68);
        FrameLayout.LayoutParams mascotLp=new FrameLayout.LayoutParams(dp(68),dp(68));
        mascotLp.gravity=Gravity.BOTTOM|Gravity.END; mascotLp.rightMargin=dp(12); mascotLp.bottomMargin=dp(84);
        frame.addView(chatMascot,mascotLp);
        setPage("chat",shell(current!=null?current.name:"小白",frame));
    }
    void scrollChat(){ if(chatScroll!=null) chatScroll.post(()->chatScroll.fullScroll(View.FOCUS_DOWN)); }
    TextView bubbleInto(LinearLayout container,String who,String text,boolean mine){
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        TextView w=tv(who,12,SUB,true);
        w.setGravity(mine?Gravity.END:Gravity.START);
        TextView bubble=tv("",16,TEXT,false);
        bubble.setText(Markdown.render(text));
        bubble.setMovementMethod(LinkMovementMethod.getInstance());
        bubble.setBackground(round(mine?MINE:CARD,16));
        bubble.setPadding(dp(14),dp(10),dp(14),dp(10));
        bubble.setTextIsSelectable(true);
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
        bp.gravity=mine?Gravity.END:Gravity.START; bp.topMargin=dp(3);
        bp.leftMargin=mine?dp(48):0; bp.rightMargin=mine?0:dp(48);
        wrap.addView(w); wrap.addView(bubble,bp);
        container.addView(wrap,lp(-1,-2,10));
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
            Button b=btn(opt,CARD,ACCENT); b.setTextSize(14);
            b.setOnClickListener(v->{ chatMsgs.removeView(row); sendMessage(opt); });
            row.addView(b,lp(-1,-2,6));
        }
        chatMsgs.addView(row,lp(-1,-2,4)); scrollChat();
    }

    void sendMessage(String text){
        if(current==null){ toast("先去「伙伴」页创建一位伙伴"); showPartners(); return; }
        final Providers.Partner p=current;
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
                history.add(new String[]{"user",text});
                String reply="记住了 🧠："+fact+"\n以后聊天我会自然地用上。在「目标」页下方可以查看/删除记忆。";
                history.add(new String[]{"assistant",reply});
                addBubble(p.emoji+" "+p.name,reply,false);
                return;
            }
        }
        history.add(new String[]{"user",text});
        if(chatMascot!=null) chatMascot.setState(MascotView.State.THINKING);
        final TextView thinking=addBubble(p.emoji+" "+p.name,"思考中…",false);
        io.execute(()->{
            try{
                String finalOut=agentLoop(p,image,thinking);
                runOnUiThread(()->{
                    String display=Tools.stripProtocol(finalOut);
                    thinking.setText(Markdown.render(display.isEmpty()?"（无内容）":display));
                    addOptions(Tools.parseOptions(finalOut));
                    if(chatMascot!=null) chatMascot.setState(MascotView.State.HAPPY);
                    if(ttsOn && tts!=null)
                        tts.speak(display,TextToSpeech.QUEUE_FLUSH,null,"ning");
                    scrollChat();
                });
            }catch(Exception e){
                runOnUiThread(()->{ thinking.setText("⚠️ "+e.getMessage());
                    if(chatMascot!=null) chatMascot.setState(MascotView.State.IDLE); });
            }
        });
    }
    String agentLoop(Providers.Partner p,String image,TextView thinking) throws Exception {
        String out="";
        for(int step=0; step<4; step++){
            final boolean first = step==0;
            out=ChatClient.chat(store,p,new ArrayList<>(history),first?image:null,partial->
                runOnUiThread(()->{
                    String d=Tools.stripProtocol(partial);
                    if(chatMascot!=null && !d.isEmpty())
                        chatMascot.setState(MascotView.State.TALKING);
                    thinking.setText(d.isEmpty()?"思考中…":d);
                    scrollChat();
                }));
            Tools.Call call=Tools.parseCall(out);
            if(call==null){
                history.add(new String[]{"assistant",out});
                return out;
            }
            history.add(new String[]{"assistant",out});
            runOnUiThread(()->addToolNote("· "+Tools.label(call.name)+" ·"));
            String result=Tools.execute(this,store,call);
            history.add(new String[]{"user","【工具结果】"+result});
        }
        String fallback="工具步骤用完了，这是目前查到的信息，见上方。";
        history.add(new String[]{"assistant",fallback});
        return fallback;
    }

    // ================= 动态（Feed） =================
    void showFeed(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("📰 动态",26,TEXT,true));
        col.addView(tv("晨间简报、协作项目完成、伙伴留言，都汇集在这里。",14,SUB,false),lp(-1,-2,6));
        LinearLayout row=new LinearLayout(this);
        Button gen=btn("🌅 生成晨间简报",PRIMARY,ON_PRIMARY); gen.setTextSize(14);
        Button note=btn("✍️ 让伙伴写条动态",CARD,TEXT); note.setTextSize(14);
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
                    store.addFeed("🌅","晨间简报",text);
                    runOnUiThread(()->{ toast("简报已生成"); showFeed(); });
                }catch(Exception e){
                    runOnUiThread(()->{ toast("⚠️ "+e.getMessage());
                        gen.setEnabled(true); gen.setText("🌅 生成晨间简报"); });
                }
            });
        });
        note.setOnClickListener(v->{
            Providers.Partner p=store.defaultPartner(partners);
            if(p==null){ toast("先创建一位伙伴"); return; }
            note.setEnabled(false); note.setText("伙伴写作中…");
            io.execute(()->{
                try{
                    String out=ChatClient.chatCustom(store,p,
                        "你是"+p.name+"，"+p.role+"。性格："+p.personality
                        +"。给用户写一条简短温暖的动态（100字内），结合你记住的用户信息和目标，给一点鼓励或小建议。不要编造新闻。",
                        Collections.singletonList(new String[]{"user","写一条今天的动态。"+store.memoryBlock()}),
                        null,null);
                    store.addFeed(p.emoji,p.name+" 的动态",Tools.stripProtocol(out));
                    runOnUiThread(()->showFeed());
                }catch(Exception e){
                    runOnUiThread(()->{ toast("⚠️ "+e.getMessage());
                        note.setEnabled(true); note.setText("✍️ 让伙伴写条动态"); });
                }
            });
        });
        for(Store.FeedItem f:store.feed()){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(f.icon+"  "+f.title,17,TEXT,true));
            card.addView(tv(fmtTime(f.ts),12,SUB,false),lp(-1,-2,3));
            TextView body=tv("",15,TEXT,false);
            body.setText(Markdown.render(f.body)); body.setTextIsSelectable(true);
            card.addView(body,lp(-1,-2,8));
            col.addView(card,lp(-1,-2,14));
        }
        setPage("feed",shell("动态",page(col)));
    }

    // ================= 点子（Ideas） =================
    void showIdeas(){
        LinearLayout col=new LinearLayout(this);
        LinearLayout ideasHead=new LinearLayout(this); ideasHead.setGravity(Gravity.CENTER_VERTICAL);
        ideasHead.addView(makeMascot(56));
        ideasHead.addView(tv("💡 点子",26,TEXT,true));
        col.addView(ideasHead);
        col.addView(tv("伙伴结合你的目标和记忆想出的点子。点「运行」就变成一个协作项目，伙伴们组队去做。",14,SUB,false),lp(-1,-2,6));
        Button gen=btn("✨ 让伙伴想几个点子",PRIMARY,ON_PRIMARY);
        col.addView(gen,lp(-1,-2,14));
        gen.setOnClickListener(v->{
            Providers.Partner p=store.defaultPartner(partners);
            if(p==null){ toast("先创建一位伙伴"); return; }
            gen.setEnabled(false); gen.setText("伙伴思考中…");
            io.execute(()->{
                try{
                    StringBuilder ctx=new StringBuilder();
                    ctx.append(store.memoryBlock());
                    List<Store.Goal> goals=store.goals();
                    if(!goals.isEmpty()){
                        ctx.append("\n用户目标：");
                        for(Store.Goal g:goals) if(!g.done) ctx.append(g.title).append("；");
                    }
                    String out=ChatClient.chatCustom(store,p,
                        "你是"+p.name+"，"+p.role+"。性格："+p.personality
                        +"。你负责给用户出点子：具体、能落地、和用户目标相关。",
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
                    runOnUiThread(()->{ toast("新点子来了 💡"); showIdeas(); });
                }catch(Exception e){
                    runOnUiThread(()->{ toast("⚠️ "+e.getMessage());
                        gen.setEnabled(true); gen.setText("✨ 让伙伴想几个点子"); });
                }
            });
        });
        List<Store.Idea> ideas=store.ideas();
        if(ideas.isEmpty())
            col.addView(tv("（还没有点子，点上面的按钮让伙伴想几个）",14,SUB,false),lp(-1,-2,16));
        for(Store.Idea idea:ideas){
            if(idea.status.equals("dismissed")) continue;
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv((idea.status.equals("fav")?"⭐ ":"💡 ")+idea.title,17,TEXT,true));
            card.addView(tv(idea.desc,14,SUB,false),lp(-1,-2,5));
            LinearLayout row=new LinearLayout(this);
            Button run=btn("🚀 运行",PRIMARY,ON_PRIMARY); run.setTextSize(13);
            run.setOnClickListener(v->{
                Store.Project pr=new Store.Project();
                pr.title=idea.title;
                pr.task=idea.title+"。"+idea.desc+"。请伙伴们协作把这个点子做成可直接使用的成果。";
                pr.mode="pipeline";
                for(int i=0;i<Math.min(3,partners.size());i++) pr.partnerIds.add(partners.get(i).id);
                store.upsertProject(pr);
                toast("已创建协作项目");
                showProjectDetail(pr.id);
            });
            Button fav=btn(idea.status.equals("fav")?"取消收藏":"⭐ 收藏",CARD2,TEXT); fav.setTextSize(13);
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
        setPage("ideas",shell("点子",page(col)));
    }

    // ================= 目标（含记忆与简报设置） =================
    void showGoals(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("☑️ 目标",26,TEXT,true));
        col.addView(tv("你定下的目标，伙伴们会陪你推进。",14,SUB,false),lp(-1,-2,6));
        List<Store.Goal> goals=store.goals();
        if(goals.isEmpty()) col.addView(tv("还没有目标。定一个吧，伙伴会记住并帮你推进。",14,SUB,false),lp(-1,-2,16));
        for(Store.Goal g:goals){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv((g.done?"✅ ":"🎯 ")+g.title,17,g.done?SUB:TEXT,true));
            if(g.notes!=null && !g.notes.isEmpty())
                card.addView(tv(g.notes,14,SUB,false),lp(-1,-2,5));
            LinearLayout row=new LinearLayout(this);
            Button noteB=btn("📈 记进展",CARD2,TEXT); noteB.setTextSize(13);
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
            Button doneB=btn(g.done?"↩️ 恢复":"✔️ 完成",CARD2,ACCENT); doneB.setTextSize(13);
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
        Button goalAdd=btn("＋ 目标",PRIMARY,ON_PRIMARY);
        goalAdd.setOnClickListener(v->{
            String t=goalInput.getText().toString().trim();
            if(!t.isEmpty()){ store.addGoal(t); showGoals(); }
        });
        goalRow.addView(goalInput,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-2,-2); gp.leftMargin=dp(8);
        goalRow.addView(goalAdd,gp);
        col.addView(goalRow,lp(-1,-2,14));

        col.addView(tv("🧠 长期记忆",22,TEXT,true),lp(-1,-2,30));
        col.addView(tv("伙伴记住的关于你的事，聊天时自然用上。说「记住…」也能添加。",14,SUB,false),lp(-1,-2,6));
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

        col.addView(tv("🌅 晨间简报",22,TEXT,true),lp(-1,-2,30));
        col.addView(tv("每天定时由默认伙伴生成简报，推送到「动态」并通知你。",14,SUB,false),lp(-1,-2,6));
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
        setPage("goals",shell("目标",page(col)));
    }

    // ================= 伙伴（用户自己创建的多个小白） =================
    void showPartners(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("👥 伙伴",26,TEXT,true));
        col.addView(tv("伙伴由你自己创建：每一位都是一个小白，有自己的名字、性格和模型。他们可以互相沟通、协作办公。",14,SUB,false),lp(-1,-2,6));
        for(Providers.Partner p:partners){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            boolean isDefault = store.defaultPartner(partners)!=null
                && store.defaultPartner(partners).id.equals(p.id);
            card.addView(tv(p.emoji+"  "+p.name+"  ·  "+p.role+(isDefault?"  ⭐默认":""),18,TEXT,true));
            card.addView(tv(p.personality,14,SUB,false),lp(-1,-2,4));
            card.addView(tv("模型："+Providers.byId(p.providerId).name+" / "+p.model,13,ACCENT,false),lp(-1,-2,6));
            LinearLayout row=new LinearLayout(this);
            Button chatB=btn("💬 聊天",PRIMARY,ON_PRIMARY); chatB.setTextSize(13);
            chatB.setOnClickListener(v->{ current=p; history.clear(); showChat(); });
            Button editB=btn("✏️ 编辑",CARD2,TEXT); editB.setTextSize(13);
            editB.setOnClickListener(v->editPartner(p));
            Button delB=btn("删除",CARD2,SUB); delB.setTextSize(13);
            delB.setOnClickListener(v->new AlertDialog.Builder(this)
                .setTitle("删除伙伴 "+p.name+"？")
                .setPositiveButton("删除",(d,w)->{ partners.remove(p); store.savePartners(partners);
                    if(current!=null && current.id.equals(p.id)) current=store.defaultPartner(partners);
                    showPartners(); })
                .setNegativeButton("取消",null).show());
            row.addView(chatB,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams e2=new LinearLayout.LayoutParams(0,-2,1); e2.leftMargin=dp(8);
            row.addView(editB,e2);
            LinearLayout.LayoutParams e3=new LinearLayout.LayoutParams(0,-2,1); e3.leftMargin=dp(8);
            row.addView(delB,e3);
            card.addView(row,lp(-1,-2,12));
            col.addView(card,lp(-1,-2,14));
        }
        Button add=btn("＋ 创建我的小白",PRIMARY,ON_PRIMARY);
        add.setOnClickListener(v->editPartner(null));
        col.addView(add,lp(-1,-2,18));
        setPage("partners",shell("伙伴",page(col)));
    }
    void editPartner(Providers.Partner existing){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv(existing==null?"＋ 创建我的小白":"✏️ 编辑伙伴",24,TEXT,true));
        col.addView(tv("给它起名字、定性格、选模型——它就是你的另一个小白。",14,SUB,false),lp(-1,-2,6));
        EditText name=input("名字，如：小白",false);
        EditText emoji=input("头像表情，如：🌟",false);
        EditText role=input("角色，如：文案写作",false);
        EditText personality=input("性格/系统提示，如：温暖聪明，先做事后汇报",true);
        Spinner provSpin=new Spinner(this);
        String[] provNames=new String[Providers.ALL.length];
        for(int i=0;i<Providers.ALL.length;i++) provNames[i]=Providers.ALL[i].name;
        provSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,provNames));
        Spinner modelSpin=new Spinner(this);
        Runnable fillModels=()->{
            Providers.Provider pr=Providers.ALL[provSpin.getSelectedItemPosition()];
            modelSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,pr.models));
        };
        provSpin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> a,View v,int i,long l){ fillModels.run(); }
            public void onNothingSelected(AdapterView<?> a){}
        });
        CheckBox defaultBox=new CheckBox(this);
        defaultBox.setText("设为默认伙伴（简报/动态用它）"); defaultBox.setTextColor(TEXT);
        if(existing!=null){
            name.setText(existing.name); emoji.setText(existing.emoji);
            role.setText(existing.role); personality.setText(existing.personality);
            for(int i=0;i<Providers.ALL.length;i++)
                if(Providers.ALL[i].id.equals(existing.providerId)) provSpin.setSelection(i);
            fillModels.run();
            Providers.Provider pr=Providers.byId(existing.providerId);
            for(int i=0;i<pr.models.length;i++)
                if(pr.models[i].equals(existing.model)) modelSpin.setSelection(i);
            defaultBox.setChecked(store.prefs.getString("default_partner","").equals(existing.id));
        } else { emoji.setText("🌟"); fillModels.run(); }
        col.addView(tv("名字",14,SUB,true),lp(-1,-2,18)); col.addView(name,lp(-1,-2,6));
        col.addView(tv("头像表情",14,SUB,true),lp(-1,-2,14)); col.addView(emoji,lp(-1,-2,6));
        col.addView(tv("角色",14,SUB,true),lp(-1,-2,14)); col.addView(role,lp(-1,-2,6));
        col.addView(tv("性格",14,SUB,true),lp(-1,-2,14)); col.addView(personality,lp(-1,-2,6));
        col.addView(tv("选择模型服务商（免费）",14,SUB,true),lp(-1,-2,14)); col.addView(provSpin,lp(-1,-2,6));
        col.addView(tv("选择模型",14,SUB,true),lp(-1,-2,14)); col.addView(modelSpin,lp(-1,-2,6));
        col.addView(defaultBox,lp(-1,-2,14));
        Button save=btn("保存伙伴",PRIMARY,ON_PRIMARY);
        save.setOnClickListener(v->{
            if(name.getText().toString().trim().isEmpty()){ toast("先给伙伴起个名字"); return; }
            Providers.Provider pr=Providers.ALL[provSpin.getSelectedItemPosition()];
            String model=pr.models[Math.max(0,modelSpin.getSelectedItemPosition())];
            Providers.Partner target;
            if(existing==null){
                target=new Providers.Partner(name.getText().toString().trim(),
                    emoji.getText().toString().trim().isEmpty()?"🌟":emoji.getText().toString().trim(),
                    role.getText().toString().trim(),personality.getText().toString().trim(),pr.id,model);
                partners.add(target);
            } else {
                target=existing;
                target.name=name.getText().toString().trim();
                target.emoji=emoji.getText().toString().trim();
                target.role=role.getText().toString().trim();
                target.personality=personality.getText().toString().trim();
                target.providerId=pr.id; target.model=model;
            }
            if(defaultBox.isChecked())
                store.prefs.edit().putString("default_partner",target.id).apply();
            store.savePartners(partners); toast("伙伴已保存"); showPartners();
        });
        col.addView(save,lp(-1,-2,22));
        Button back=btn("← 返回",CARD,TEXT); back.setOnClickListener(v->showPartners());
        col.addView(back,lp(-1,-2,10));
        setPage("partners",shell("伙伴",page(col)));
    }

    // ================= 协作项目 =================
    String modeName(String mode){
        if("roundtable".equals(mode)) return "圆桌讨论";
        if("group".equals(mode)) return "群聊讨论";
        return "流水线接力";
    }
    void showProjects(){
        LinearLayout col=new LinearLayout(this);
        LinearLayout projHead=new LinearLayout(this); projHead.setGravity(Gravity.CENTER_VERTICAL);
        projHead.addView(makeMascot(56));
        projHead.addView(tv("🤝 协作项目",26,TEXT,true));
        col.addView(projHead);
        col.addView(tv("伙伴们组队干活的地方：流水线接力、圆桌讨论或群聊讨论，最后汇总交付。",14,SUB,false),lp(-1,-2,6));
        Button create=btn("＋ 新建协作项目",PRIMARY,ON_PRIMARY);
        create.setOnClickListener(v->showProjectCreate());
        col.addView(create,lp(-1,-2,16));
        List<Store.Project> projects=store.projects();
        if(projects.isEmpty())
            col.addView(tv("还没有项目。新建一个，选几位伙伴，让他们协作完成。",14,SUB,false),lp(-1,-2,18));
        for(Store.Project pr:projects){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(pr.title,17,TEXT,true));
            StringBuilder team=new StringBuilder();
            for(String pid:pr.partnerIds){
                Providers.Partner p=partnerById(pid);
                if(p!=null) team.append(p.emoji).append(p.name).append(" ");
            }
            card.addView(tv(modeName(pr.mode)+" · "+pr.status+" · "+team,13,SUB,false),lp(-1,-2,5));
            card.addView(tv(fmtTime(pr.ts),12,SUB,false),lp(-1,-2,3));
            card.setOnClickListener(v->showProjectDetail(pr.id));
            col.addView(card,lp(-1,-2,14));
        }
        setPage("projects",shell("协作项目",page(col)));
    }
    void showProjectCreate(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("＋ 新建协作项目",24,TEXT,true));
        EditText title=input("项目名，如：章丘古城宣传文案",false);
        EditText task=input("任务，如：写一篇章丘古城小红书文案，要有标题和话题标签",true);
        Spinner modeSpin=new Spinner(this);
        modeSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"流水线接力（策划→执行→审校）","圆桌讨论（轮流发言→汇总）","群聊讨论（互相沟通→汇总）"}));
        col.addView(tv("项目名",14,SUB,true),lp(-1,-2,18)); col.addView(title,lp(-1,-2,6));
        col.addView(tv("任务",14,SUB,true),lp(-1,-2,14)); col.addView(task,lp(-1,-2,6));
        col.addView(tv("协作方式",14,SUB,true),lp(-1,-2,14)); col.addView(modeSpin,lp(-1,-2,6));
        col.addView(tv("选择伙伴（各自用自己的模型）",14,SUB,true),lp(-1,-2,16));
        List<CheckBox> boxes=new ArrayList<>();
        for(int i=0;i<partners.size();i++){
            Providers.Partner p=partners.get(i);
            CheckBox cb=new CheckBox(this);
            cb.setText(p.emoji+" "+p.name+"（"+p.role+"）· "+p.model);
            cb.setTextColor(TEXT); cb.setTextSize(15); cb.setChecked(i<3);
            boxes.add(cb); col.addView(cb,lp(-1,-2,4));
        }
        Button create=btn("创建项目",PRIMARY,ON_PRIMARY);
        create.setOnClickListener(v->{
            if(task.getText().toString().trim().isEmpty()){ toast("先写任务"); return; }
            Store.Project pr=new Store.Project();
            pr.title=title.getText().toString().trim().isEmpty()
                ? task.getText().toString().trim().substring(0,Math.min(20,task.getText().toString().trim().length()))
                : title.getText().toString().trim();
            pr.task=task.getText().toString().trim();
            pr.mode=new String[]{"pipeline","roundtable","group"}[modeSpin.getSelectedItemPosition()];
            for(int i=0;i<partners.size();i++) if(boxes.get(i).isChecked()) pr.partnerIds.add(partners.get(i).id);
            if(pr.partnerIds.isEmpty()){ toast("至少选一位伙伴"); return; }
            store.upsertProject(pr);
            showProjectDetail(pr.id);
        });
        col.addView(create,lp(-1,-2,20));
        Button back=btn("← 返回",CARD,TEXT); back.setOnClickListener(v->showProjects());
        col.addView(back,lp(-1,-2,10));
        setPage("projects",shell("协作项目",page(col)));
    }
    Store.Project findProject(String id){
        for(Store.Project pr:store.projects()) if(pr.id.equals(id)) return pr;
        return null;
    }
    void showProjectDetail(String projectId){
        Store.Project pr=findProject(projectId);
        if(pr==null){ showProjects(); return; }
        LinearLayout col=new LinearLayout(this);
        col.addView(tv(pr.title,24,TEXT,true));
        StringBuilder team=new StringBuilder();
        for(String pid:pr.partnerIds){
            Providers.Partner p=partnerById(pid);
            if(p!=null) team.append(p.emoji).append(p.name).append("（").append(p.model).append("） ");
        }
        col.addView(tv(modeName(pr.mode)+" · "+pr.status,14,ACCENT,true),lp(-1,-2,6));
        col.addView(tv("伙伴："+team,13,SUB,false),lp(-1,-2,4));
        LinearLayout taskCard=new LinearLayout(this); taskCard.setOrientation(LinearLayout.VERTICAL);
        taskCard.setBackground(round(CARD,16)); taskCard.setPadding(dp(16),dp(12),dp(16),dp(12));
        taskCard.addView(tv("任务",13,SUB,true));
        taskCard.addView(tv(pr.task,15,TEXT,false),lp(-1,-2,4));
        col.addView(taskCard,lp(-1,-2,14));
        Button run=btn(pr.contributions.isEmpty()?"🚀 开始协作":"🔁 重新运行",PRIMARY,ON_PRIMARY);
        col.addView(run,lp(-1,-2,16));
        LinearLayout out=new LinearLayout(this); out.setOrientation(LinearLayout.VERTICAL);
        col.addView(out,lp(-1,-2,4));
        for(Store.Contribution c:pr.contributions){
            out.addView(tv(c.emoji+" "+c.partner+" · "+c.model,14,ACCENT,true),lp(-1,-2,16));
            TextView body=tv("",15,TEXT,false);
            body.setText(Markdown.render(c.text));
            body.setBackground(round(CARD,16)); body.setPadding(dp(14),dp(10),dp(14),dp(10));
            body.setTextIsSelectable(true);
            out.addView(body,lp(-1,-2,6));
        }
        if(pr.finalText!=null && !pr.finalText.isEmpty()){
            out.addView(tv("✅ 最终成果（可长按复制）",17,TEXT,true),lp(-1,-2,20));
            TextView body=tv("",16,TEXT,false);
            body.setText(Markdown.render(pr.finalText));
            body.setBackground(round(MINE,16)); body.setPadding(dp(14),dp(10),dp(14),dp(10));
            body.setTextIsSelectable(true);
            out.addView(body,lp(-1,-2,6));
            LinearLayout row=new LinearLayout(this);
            Button saveNote=btn("📝 存为笔记",CARD,TEXT); saveNote.setTextSize(13);
            saveNote.setOnClickListener(v->{ store.addNote(pr.finalText); toast("已存为笔记"); });
            Button share=btn("↗️ 分享",CARD,TEXT); share.setTextSize(13);
            share.setOnClickListener(v->{
                Intent i=new Intent(Intent.ACTION_SEND);
                i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT,pr.finalText);
                startActivity(Intent.createChooser(i,"分享成果"));
            });
            row.addView(saveNote,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams s2=new LinearLayout.LayoutParams(0,-2,1); s2.leftMargin=dp(8);
            row.addView(share,s2);
            out.addView(row,lp(-1,-2,10));
        }
        LinearLayout bottomRow=new LinearLayout(this);
        Button back=btn("← 项目列表",CARD,TEXT); back.setTextSize(13);
        back.setOnClickListener(v->showProjects());
        Button del=btn("删除项目",CARD,SUB); del.setTextSize(13);
        del.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("删除这个项目？")
            .setPositiveButton("删除",(d,w)->{ store.deleteProject(pr.id); showProjects(); })
            .setNegativeButton("取消",null).show());
        bottomRow.addView(back,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams b2=new LinearLayout.LayoutParams(0,-2,1); b2.leftMargin=dp(8);
        bottomRow.addView(del,b2);
        col.addView(bottomRow,lp(-1,-2,22));
        run.setOnClickListener(v->runProject(pr,run,out));
        setPage("projects",shell("协作项目",page(col)));
    }
    String partnerSystem(Providers.Partner p,String extra){
        return "你是"+p.name+"，角色是"+p.role+"。性格："+p.personality+"\n"
            +"你正在和用户的其他 AI 伙伴协作。你可以用 @伙伴名 点名让某位伙伴接着说。"
            +"用中文，简洁有用，不要编造事实。"+(extra==null?"":"\n"+extra)+store.memoryBlock();
    }
    void runProject(Store.Project pr,Button run,LinearLayout out){
        List<Providers.Partner> team=new ArrayList<>();
        for(String pid:pr.partnerIds){
            Providers.Partner p=partnerById(pid);
            if(p!=null) team.add(p);
        }
        if(team.isEmpty()){ toast("项目伙伴已不存在，先编辑伙伴"); return; }
        run.setEnabled(false); run.setText("协作中…");
        pr.status="进行中"; pr.contributions.clear(); pr.finalText="";
        store.upsertProject(pr);
        out.removeAllViews();
        io.execute(()->{
            try{
                List<Store.Contribution> contribs=new ArrayList<>();
                String prev=null;
                int rounds = pr.mode.equals("pipeline") ? 1 : 2;
                for(int round=0; round<rounds; round++){
                    for(int i=0;i<team.size();i++){
                        Providers.Partner p=team.get(i);
                        final TextView[] holder=new TextView[1];
                        runOnUiThread(()->{
                            out.addView(tv(p.emoji+" "+p.name+"（"+p.model+"）工作中…",14,ACCENT,true),lp(-1,-2,16));
                            TextView body=tv("",15,TEXT,false);
                            body.setBackground(round(CARD,16)); body.setPadding(dp(14),dp(10),dp(14),dp(10));
                            body.setTextIsSelectable(true);
                            out.addView(body,lp(-1,-2,6));
                            holder[0]=body;
                        });
                        String prompt;
                        if(pr.mode.equals("pipeline")){
                            prompt = i==0
                                ? "任务："+pr.task+"\n\n请以你的角色完成你负责的部分，给出可直接使用的成果。"
                                : "任务："+pr.task+"\n\n前面伙伴的成果：\n"+prev
                                  +"\n\n请在它的基础上以你的角色继续完善/审查，输出改进后的完整成果。";
                        } else {
                            StringBuilder said=new StringBuilder();
                            for(Store.Contribution c:contribs)
                                said.append(c.partner).append("：").append(c.text).append("\n\n");
                            prompt = "项目任务："+pr.task+"\n\n伙伴们已经说过：\n"
                                +(said.length()==0?"（尚无人发言）":said.toString())
                                +"\n请以你的角色发言：回应伙伴的观点（同意/补充/不同意都可以，点名回应），"
                                +"给出你的贡献，不要重复别人说过的话。";
                        }
                        String result=Tools.stripProtocol(ChatClient.chatCustom(store,p,partnerSystem(p,null),
                            Collections.singletonList(new String[]{"user",prompt}),null,
                            partial->runOnUiThread(()->{
                                if(holder[0]!=null) holder[0].setText(Markdown.render(Tools.stripProtocol(partial)));
                            })));
                        prev=result;
                        contribs.add(new Store.Contribution(p.name,p.emoji,p.model,result));
                        final String shown=result;
                        runOnUiThread(()->{ if(holder[0]!=null) holder[0].setText(Markdown.render(shown)); });
                    }
                }
                Providers.Partner lead=team.get(0);
                StringBuilder all=new StringBuilder();
                for(Store.Contribution c:contribs)
                    all.append("【").append(c.partner).append("】\n").append(c.text).append("\n\n");
                String finalText=Tools.stripProtocol(ChatClient.chatCustom(store,lead,partnerSystem(lead,null),
                    Collections.singletonList(new String[]{"user",
                    "项目任务："+pr.task+"\n\n伙伴们的全部贡献如下，请汇总成一份干净、可直接交付的最终版（不要提过程）：\n"+all}),
                    null,null));
                pr.contributions=contribs; pr.finalText=finalText; pr.status="已完成";
                store.upsertProject(pr);
                store.addFeed("🤝","协作项目完成："+pr.title,
                    finalText.length()>300?finalText.substring(0,300)+"…":finalText);
                runOnUiThread(()->{ toast("协作完成 ✅"); showProjectDetail(pr.id); });
            }catch(Exception e){
                pr.status="失败"; store.upsertProject(pr);
                runOnUiThread(()->{ toast("⚠️ "+e.getMessage());
                    run.setEnabled(true); run.setText("🚀 开始协作"); });
            }
        });
    }

    // ================= 伙伴互联（群聊：伙伴互相沟通） =================
    void showGroup(){
        if(groupSelected.isEmpty())
            for(int i=0;i<Math.min(3,partners.size());i++) groupSelected.add(partners.get(i).id);
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG); root.setPadding(dp(14),dp(6),dp(14),dp(8));
        root.addView(tv("伙伴们在同一个群里互相沟通：他们会回应彼此、点名接力。你随时可以插话，用 @名字 指定某位伙伴回答。",13,SUB,false));
        HorizontalScrollView hsv=new HorizontalScrollView(this);
        LinearLayout chips=new LinearLayout(this);
        for(Providers.Partner p:partners){
            boolean sel=groupSelected.contains(p.id);
            Button chip=btn((sel?"✓ ":"")+p.emoji+" "+p.name, sel?PRIMARY:CARD, sel?ON_PRIMARY:TEXT);
            chip.setTextSize(13);
            chip.setOnClickListener(v->{
                if(groupSelected.contains(p.id)) groupSelected.remove(p.id);
                else groupSelected.add(p.id);
                showGroup();
            });
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2); cp.rightMargin=dp(8);
            chips.addView(chip,cp);
        }
        hsv.addView(chips); root.addView(hsv,lp(-1,-2,10));
        groupScroll=new ScrollView(this);
        groupMsgs=new LinearLayout(this); groupMsgs.setOrientation(LinearLayout.VERTICAL);
        groupMsgs.setPadding(0,dp(8),0,dp(8));
        groupScroll.addView(groupMsgs);
        root.addView(groupScroll,new LinearLayout.LayoutParams(-1,0,1));
        if(groupLog.isEmpty()){
            bubbleInto(groupMsgs,"🔗 伙伴互联",
                "这里是伙伴们的群聊。发一个话题，他们会轮流发言、互相回应。试试：「大家讨论一下，怎么帮我把摄影练好？」",false);
        } else {
            for(String[] m:groupLog)
                bubbleInto(groupMsgs,m[0],m[1],m[0].equals("我"));
            scrollGroup();
        }
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        EditText inputBox=input("发个话题，或 @伙伴名 提问…",false);
        Button stop=btn("⏹",CARD,TEXT);
        stop.setOnClickListener(v->{ groupStop=true; toast("已停止本轮讨论"); });
        Button send=btn("发送",PRIMARY,ON_PRIMARY);
        row.addView(stop);
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(0,-2,1); ip.leftMargin=dp(6);
        row.addView(inputBox,ip);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-2,-2); sp.leftMargin=dp(6);
        row.addView(send,sp);
        root.addView(row,lp(-1,-2,6));
        send.setOnClickListener(v->{
            String text=inputBox.getText().toString().trim();
            if(text.isEmpty()) return;
            inputBox.setText("");
            sendGroup(text);
        });
        setPage("group",shell("伙伴互联",root));
    }
    void scrollGroup(){ if(groupScroll!=null) groupScroll.post(()->groupScroll.fullScroll(View.FOCUS_DOWN)); }
    void sendGroup(String text){
        List<Providers.Partner> team=new ArrayList<>();
        for(Providers.Partner p:partners) if(groupSelected.contains(p.id)) team.add(p);
        if(team.isEmpty()){ toast("先在上方勾选至少一位伙伴"); return; }
        groupStop=false;
        groupLog.add(new String[]{"我",text});
        bubbleInto(groupMsgs,"我",text,true); scrollGroup();
        // @指定：只让被点名的伙伴先答
        List<Providers.Partner> order=new ArrayList<>();
        for(Providers.Partner p:team) if(text.contains("@"+p.name)) order.add(p);
        if(order.isEmpty()) order.addAll(team);
        final List<Providers.Partner> queue=new ArrayList<>(order);
        io.execute(()->{
            int turns=0;
            while(!queue.isEmpty() && !groupStop && turns<8){
                Providers.Partner p=queue.remove(0);
                turns++;
                final TextView[] holder=new TextView[1];
                runOnUiThread(()->{
                    holder[0]=bubbleInto(groupMsgs,p.emoji+" "+p.name+" · "+p.model,"思考中…",false);
                    scrollGroup();
                });
                StringBuilder transcript=new StringBuilder();
                for(String[] m:groupLog) transcript.append(m[0]).append("：").append(m[1]).append("\n\n");
                String prompt="这是伙伴互联群聊记录：\n"+transcript
                    +"\n现在轮到你（"+p.name+"）发言。回应用户和其他伙伴的话：可以同意、补充、提出不同看法，"
                    +"点名回应具体伙伴。想让某位伙伴接着说，就在结尾 @他的名字。简洁自然，像真人聊天，不要长篇大论。";
                try{
                    String out=Tools.stripProtocol(ChatClient.chatCustom(store,p,partnerSystem(p,null),
                        Collections.singletonList(new String[]{"user",prompt}),null,
                        partial->runOnUiThread(()->{
                            if(holder[0]!=null) holder[0].setText(Markdown.render(Tools.stripProtocol(partial)));
                            scrollGroup();
                        })));
                    groupLog.add(new String[]{p.emoji+" "+p.name,out});
                    final String shown=out;
                    runOnUiThread(()->{
                        if(holder[0]!=null) holder[0].setText(Markdown.render(shown));
                        scrollGroup();
                    });
                    // 伙伴 @了别人 -> 排进队列接力（不重复排自己）
                    for(Providers.Partner other:team)
                        if(!other.id.equals(p.id) && out.contains("@"+other.name) && !queue.contains(other))
                            queue.add(other);
                }catch(Exception e){
                    runOnUiThread(()->{
                        if(holder[0]!=null) holder[0].setText("⚠️ "+e.getMessage());
                    });
                    break;
                }
            }
        });
    }


    // ================= 连接器（直连微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/汽水音乐） =================
    void showConnectors(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("🧩 连接器",26,TEXT,true));
        col.addView(tv("直连你常用的平台：点「连接」在官方页面自己登录（会话只存手机本地，我不收集密码）；"
            +"连接后伙伴能帮你在这些平台搜东西、打开页面。发布/下单/付款永远由你在平台内确认。",14,SUB,false),lp(-1,-2,6));
        for(Connectors.Service svc:Connectors.ALL){
            boolean connected=store.connectorConnected(svc.id);
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(tv(svc.icon+"  "+svc.name,18,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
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
            // 平台内搜索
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
        setPage("connectors",shell("连接器",page(col)));
    }
    void openNativeApp(Connectors.Service svc){
        Intent launch=getPackageManager().getLaunchIntentForPackage(svc.pkg);
        if(launch!=null){ startActivity(launch); return; }
        // 没装 App：打开官方网页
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
        bar.addView(tv(svc.icon+" "+svc.name,16,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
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
        Button confirm=btn(store.connectorConnected(svc.id)?"✓ 已连接（点此刷新状态）":"我已登录，完成连接",PRIMARY,ON_PRIMARY);
        confirm.setOnClickListener(v->{
            CookieManager.getInstance().flush();
            store.setConnectorConnected(svc.id,true);
            store.addFeed("🧩","已连接"+svc.name,"伙伴现在可以帮你在"+svc.name+"搜索和打开页面了。");
            toast("✅ "+svc.name+" 已连接");
            showConnectors();
        });
        bottom.addView(confirm,new LinearLayout.LayoutParams(-1,-2));
        root.addView(bottom);
        setPage("connectors",root);
        web.loadUrl(url);
    }

    // ================= 设置 =================
    void showSettings(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("⚙️ 设置",26,TEXT,true));
        col.addView(tv("外观",17,TEXT,true),lp(-1,-2,20));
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
        animBox.setText("小白动画（呼吸/眨眼/互动，关掉更省电）");
        animBox.setTextColor(TEXT); animBox.setTextSize(15);
        animBox.setChecked(store.prefs.getBoolean("mascot_animate",true));
        animBox.setOnCheckedChangeListener((v,checked)->
            store.prefs.edit().putBoolean("mascot_animate",checked).apply());
        col.addView(animBox,lp(-1,-2,6));
        LinearLayout mascotRow=new LinearLayout(this); mascotRow.setGravity(Gravity.CENTER);
        mascotRow.addView(makeMascot(120));
        col.addView(mascotRow,lp(-1,-2,10));
        col.addView(tv("这是小白：白色圆脸、胖乎乎的。点它、拖它、长按它试试。",13,SUB,false),lp(-1,-2,2));
        col.addView(tv("免费模型 Key",17,TEXT,true),lp(-1,-2,24));
        col.addView(tv("下面几家都有免费额度。点链接免费申请 Key，粘贴进来保存即可。Key 只存在你的手机本地，不会上传。",14,SUB,false),lp(-1,-2,6));
        Map<String,EditText> fields=new HashMap<>();
        for(Providers.Provider pr:Providers.ALL){
            if(pr.id.equals("mock")) continue;
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(pr.name,16,TEXT,true));
            card.addView(tv(pr.note,13,SUB,false),lp(-1,-2,4));
            if(!pr.keyUrl.isEmpty()){
                TextView link=tv("👉 免费申请："+pr.keyUrl,13,ACCENT,false);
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
            }
            col.addView(card,lp(-1,-2,14));
        }
        Button save=btn("保存设置",PRIMARY,ON_PRIMARY);
        save.setOnClickListener(v->{
            android.content.SharedPreferences.Editor ed=store.prefs.edit();
            for(Map.Entry<String,EditText> e:fields.entrySet()){
                if(e.getKey().equals("ollama_base")) ed.putString("ollama_base",e.getValue().getText().toString().trim());
                else ed.putString("key_"+e.getKey(),e.getValue().getText().toString().trim());
            }
            ed.apply(); toast("已保存，去和伙伴聊天吧");
        });
        col.addView(save,lp(-1,-2,20));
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
            TextView link=tv("👉 申请："+slot[2],13,ACCENT,false);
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
        col.addView(tv("关于：小白 v0.3.0。界面与 Muse 一致的左侧边栏（主聊天/动态/点子/目标/伙伴/协作项目/伙伴互联/连接器/设置），"
            +"伙伴由你自己创建，等于多个不同模型的小白 集成在一起，互相沟通、协作办公。"
            +"体验与架构为原创高仿实现，大脑是你自选的免费大模型。没填 Key 时把伙伴模型改成「演示模式」可先体验全部流程。",13,SUB,false),lp(-1,-2,16));
        setPage("settings",shell("设置",page(col)));
    }

    // ================= 语音与附件 =================
    void startVoice(){
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},2);
            toast("请先允许录音权限，再点 🎤");
            return;
        }
        if(!SpeechRecognizer.isRecognitionAvailable(this)){
            toast("这台手机没有可用的语音识别服务");
            return;
        }
        SpeechRecognizer sr=SpeechRecognizer.createSpeechRecognizer(this);
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN");
        sr.setRecognitionListener(new RecognitionListener(){
            public void onReadyForSpeech(Bundle p){ toast("🎤 请说话…"); }
            public void onBeginningOfSpeech(){}
            public void onRmsChanged(float v){}
            public void onBufferReceived(byte[] b){}
            public void onEndOfSpeech(){}
            public void onError(int e){ toast("语音识别失败（"+e+"），再试一次"); sr.destroy(); }
            public void onResults(Bundle results){
                ArrayList<String> texts=results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if(texts!=null && !texts.isEmpty() && chatInput!=null){
                    chatInput.setText(texts.get(0));
                    chatInput.setSelection(chatInput.getText().length());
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
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==10 && resultCode==RESULT_OK && data!=null && data.getData()!=null){
            io.execute(()->{
                try{
                    InputStream is=getContentResolver().openInputStream(data.getData());
                    Bitmap bmp=BitmapFactory.decodeStream(is);
                    if(bmp==null) throw new Exception("图片读不出来");
                    int max=1024;
                    if(bmp.getWidth()>max || bmp.getHeight()>max){
                        float scale=Math.min((float)max/bmp.getWidth(),(float)max/bmp.getHeight());
                        bmp=Bitmap.createScaledBitmap(bmp,(int)(bmp.getWidth()*scale),(int)(bmp.getHeight()*scale),true);
                    }
                    ByteArrayOutputStream baos=new ByteArrayOutputStream();
                    bmp.compress(Bitmap.CompressFormat.JPEG,80,baos);
                    pendingBitmap=bmp;
                    pendingImageBase64=Base64.encodeToString(baos.toByteArray(),Base64.NO_WRAP);
                    runOnUiThread(()->toast("📎 图片已附上，输入问题后点发送（Gemini 等视觉模型可看图）"));
                }catch(Exception e){
                    runOnUiThread(()->toast("⚠️ "+e.getMessage()));
                }
            });
        }
    }
}
