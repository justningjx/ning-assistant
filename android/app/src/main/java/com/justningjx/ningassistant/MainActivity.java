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
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Ning 伙伴助手 v0.2.0 —— 高仿 Muse/Ning 的体验与架构（原创实现）：
 * 聊天优先、流式输出、选项按钮、多伙伴各选模型、协作、长期记忆、目标、
 * 晨间简报、工具调用、语音输入/朗读、图片附件。
 */
public class MainActivity extends Activity {
    static final int BG=0xFF0F1420, CARD=0xFF1B2436, CARD2=0xFF232F47, TEXT=0xFFF2F5FA,
                     SUB=0xFF9FB0C7, ACCENT=0xFF2DD4BF, GOLD=0xFFF59E0B, MINE=0xFF14532D;
    Store store;
    List<Providers.Partner> partners = new ArrayList<>();
    Providers.Partner current;
    FrameLayout content;
    final ExecutorService io = Executors.newCachedThreadPool();
    TextToSpeech tts; boolean ttsOn = false;
    String pendingImageBase64 = null; Bitmap pendingBitmap = null;
    // 聊天页状态（切页回来保留）
    final List<String[]> history = new ArrayList<>();
    LinearLayout chatMsgs; ScrollView chatScroll; EditText chatInput; TextView chatTitle;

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
        e.setBackground(round(CARD2,14)); e.setPadding(dp(14),dp(12),dp(14),dp(12)); e.setTextSize(15);
        if(multi){ e.setMinLines(2); e.setGravity(Gravity.TOP); }
        return e;
    }
    LinearLayout.LayoutParams lp(int w,int h,int top){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h); p.topMargin=dp(top); return p;
    }
    void toast(String s){ Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    ScrollView page(LinearLayout col){
        ScrollView s=new ScrollView(this); s.setBackgroundColor(BG);
        col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(18),dp(20),dp(18),dp(24));
        s.addView(col); return s;
    }
    void setPage(View v){ content.removeAllViews(); content.addView(v); }

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        store = new Store(this);
        partners = store.loadPartners();
        current = store.defaultPartner(partners);
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        tts = new TextToSpeech(this, status -> {
            if(status==TextToSpeech.SUCCESS) tts.setLanguage(Locale.CHINA);
        });
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        content=new FrameLayout(this);
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout tabs=new LinearLayout(this); tabs.setBackgroundColor(CARD);
        String[] names={"💬 聊天","🌟 伙伴","🤝 协作","🧠 记忆","⚙️ 设置"};
        for(int i=0;i<names.length;i++){
            final int idx=i;
            Button t=btn(names[i],CARD,TEXT); t.setTextSize(13);
            t.setPadding(dp(2),dp(12),dp(2),dp(12));
            t.setOnClickListener(v->{
                if(idx==0) showChat(); else if(idx==1) showPartners();
                else if(idx==2) showCollab(); else if(idx==3) showMemoryGoals();
                else showSettings();
            });
            tabs.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(tabs);
        setContentView(root);
        showChat();
    }
    @Override protected void onDestroy(){
        if(tts!=null){ tts.stop(); tts.shutdown(); }
        super.onDestroy();
    }

    // ================= 聊天（首页） =================
    void showChat(){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG); root.setPadding(dp(14),dp(14),dp(14),dp(8));
        // 伙伴切换条
        HorizontalScrollView hsv=new HorizontalScrollView(this);
        LinearLayout chips=new LinearLayout(this);
        for(Providers.Partner p:partners){
            boolean sel = current!=null && p.id.equals(current.id);
            Button chip=btn(p.emoji+" "+p.name, sel?ACCENT:CARD2, sel?0xFF06231D:TEXT);
            chip.setTextSize(13);
            chip.setOnClickListener(v->{ current=p; history.clear(); showChat(); });
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2); cp.rightMargin=dp(8);
            chips.addView(chip,cp);
        }
        hsv.addView(chips); root.addView(hsv);
        LinearLayout head=new LinearLayout(this);
        chatTitle=tv(current==null?"":current.emoji+" "+current.name+" · "+current.role+" · "+current.model,14,SUB,true);
        head.addView(chatTitle,new LinearLayout.LayoutParams(0,-2,1));
        Button ttsBtn=btn(ttsOn?"🔊 朗读开":"🔇 朗读关",CARD2,TEXT); ttsBtn.setTextSize(12);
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
            addBubble(current.emoji+" "+current.name,
                "你好，我是"+current.name+"。有什么事交给我？\n试试说「记住我喜欢…」「章丘天气怎么样」「1分钟后提醒我喝水」，或点下面按钮。",false);
            addOptions(new String[]{"现在几点","章丘天气怎么样","帮我列个今日计划"});
        } else {
            for(String[] m:history){
                if(m[0].equals("user")) addBubble("我",m[1],true);
                else addBubble(current.emoji+" "+current.name,Tools.stripProtocol(m[1]),false);
            }
            scrollChat();
        }
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        Button attach=btn("📎",CARD2,TEXT);
        attach.setOnClickListener(v->pickImage());
        Button mic=btn("🎤",CARD2,TEXT);
        mic.setOnClickListener(v->startVoice());
        chatInput=input("和"+(current==null?"伙伴":current.name)+"说点什么…",false);
        Button send=btn("发送",ACCENT,0xFF06231D);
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
        setPage(root);
    }
    void scrollChat(){ if(chatScroll!=null) chatScroll.post(()->chatScroll.fullScroll(View.FOCUS_DOWN)); }
    TextView addBubble(String who,String text,boolean mine){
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
        chatMsgs.addView(wrap,lp(-1,-2,10));
        scrollChat();
        return bubble;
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
            Button b=btn(opt,CARD2,ACCENT); b.setTextSize(14);
            b.setOnClickListener(v->{ chatMsgs.removeView(row); sendMessage(opt); });
            row.addView(b,lp(-1,-2,6));
        }
        chatMsgs.addView(row,lp(-1,-2,4)); scrollChat();
    }

    // ================= 发送 + Agent 工具循环 =================
    void sendMessage(String text){
        if(current==null){ toast("先去「伙伴」页创建一位伙伴"); return; }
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
        // 记住… 直接存长期记忆
        String trimmed=text.trim();
        if(trimmed.startsWith("记住")){
            String fact=trimmed.substring(2).replaceFirst("^[：:，,\\s]+","");
            if(!fact.isEmpty()){
                store.addMemory(fact);
                history.add(new String[]{"user",text});
                String reply="记住了 🧠："+fact+"\n以后聊天我会自然地用上。在「记忆」页可以查看/删除。";
                history.add(new String[]{"assistant",reply});
                addBubble(p.emoji+" "+p.name,reply,false);
                return;
            }
        }
        history.add(new String[]{"user",text});
        final TextView thinking=addBubble(p.emoji+" "+p.name,"思考中…",false);
        io.execute(()->{
            try{
                String finalOut=agentLoop(p,image,thinking);
                runOnUiThread(()->{
                    String display=Tools.stripProtocol(finalOut);
                    thinking.setText(Markdown.render(display.isEmpty()?"（无内容）":display));
                    addOptions(Tools.parseOptions(finalOut));
                    if(ttsOn && tts!=null)
                        tts.speak(display,TextToSpeech.QUEUE_FLUSH,null,"ning");
                    scrollChat();
                });
            }catch(Exception e){
                runOnUiThread(()->thinking.setText("⚠️ "+e.getMessage()));
            }
        });
    }
    /** Agent 循环：模型输出工具调用 -> 执行 -> 结果喂回，最多 4 步。 */
    String agentLoop(Providers.Partner p,String image,TextView thinking) throws Exception {
        String out="";
        for(int step=0; step<4; step++){
            final boolean first = step==0;
            out=ChatClient.chat(store,p,new ArrayList<>(history),first?image:null,partial->
                runOnUiThread(()->{
                    String d=Tools.stripProtocol(partial);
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

    // ================= 伙伴页 =================
    void showPartners(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("🌟 我的伙伴",26,TEXT,true));
        col.addView(tv("每位伙伴可以选不同的免费模型。点「聊天」开始，或新建你的专属伙伴。",14,SUB,false),lp(-1,-2,6));
        for(Providers.Partner p:partners){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            boolean isDefault = store.defaultPartner(partners)!=null
                && store.defaultPartner(partners).id.equals(p.id);
            card.addView(tv(p.emoji+"  "+p.name+"  ·  "+p.role+(isDefault?"  ⭐默认":""),18,TEXT,true));
            card.addView(tv(p.personality,14,SUB,false),lp(-1,-2,4));
            card.addView(tv("模型："+Providers.byId(p.providerId).name+" / "+p.model,13,ACCENT,false),lp(-1,-2,6));
            LinearLayout row=new LinearLayout(this);
            Button chatB=btn("💬 聊天",ACCENT,0xFF06231D);
            chatB.setOnClickListener(v->{ current=p; history.clear(); showChat(); });
            Button editB=btn("✏️ 编辑",CARD2,TEXT);
            editB.setOnClickListener(v->editPartner(p));
            Button delB=btn("🗑 删除",CARD2,0xFFFCA5A5);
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
        Button add=btn("＋ 新建伙伴",GOLD,0xFF2A1A00);
        add.setOnClickListener(v->editPartner(null));
        col.addView(add,lp(-1,-2,18));
        setPage(page(col));
    }
    void editPartner(Providers.Partner existing){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv(existing==null?"＋ 新建伙伴":"✏️ 编辑伙伴",24,TEXT,true));
        EditText name=input("名字，如：小宁",false);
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
        defaultBox.setText("设为默认伙伴（晨间简报用它）"); defaultBox.setTextColor(TEXT);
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
        } else { emoji.setText("🤖"); fillModels.run(); }
        col.addView(tv("名字",14,SUB,true),lp(-1,-2,16)); col.addView(name,lp(-1,-2,6));
        col.addView(tv("头像表情",14,SUB,true),lp(-1,-2,14)); col.addView(emoji,lp(-1,-2,6));
        col.addView(tv("角色",14,SUB,true),lp(-1,-2,14)); col.addView(role,lp(-1,-2,6));
        col.addView(tv("性格",14,SUB,true),lp(-1,-2,14)); col.addView(personality,lp(-1,-2,6));
        col.addView(tv("选择模型服务商（免费）",14,SUB,true),lp(-1,-2,14)); col.addView(provSpin,lp(-1,-2,6));
        col.addView(tv("选择模型",14,SUB,true),lp(-1,-2,14)); col.addView(modelSpin,lp(-1,-2,6));
        col.addView(defaultBox,lp(-1,-2,14));
        Button save=btn("💾 保存伙伴",ACCENT,0xFF06231D);
        save.setOnClickListener(v->{
            if(name.getText().toString().trim().isEmpty()){ toast("先给伙伴起个名字"); return; }
            Providers.Provider pr=Providers.ALL[provSpin.getSelectedItemPosition()];
            String model=pr.models[Math.max(0,modelSpin.getSelectedItemPosition())];
            Providers.Partner target;
            if(existing==null){
                target=new Providers.Partner(name.getText().toString().trim(),
                    emoji.getText().toString().trim().isEmpty()?"🤖":emoji.getText().toString().trim(),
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
        Button back=btn("← 返回",CARD2,TEXT); back.setOnClickListener(v->showPartners());
        col.addView(back,lp(-1,-2,10));
        setPage(page(col));
    }

    // ================= 协作页 =================
    void showCollab(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("🤝 伙伴协作办公",26,TEXT,true));
        col.addView(tv("给一个任务，勾选的伙伴按顺序接力：第一位先产出，后面的在它基础上完善/审校，最后由第一位汇总成交付版。每位伙伴用自己选的模型。",14,SUB,false),lp(-1,-2,6));
        EditText task=input("任务，如：帮我写一篇章丘古城的小红书文案，要有标题和话题标签",true);
        col.addView(task,lp(-1,-2,14));
        col.addView(tv("选择协作伙伴（按列表顺序接力）",15,TEXT,true),lp(-1,-2,16));
        List<CheckBox> boxes=new ArrayList<>();
        for(int i=0;i<partners.size();i++){
            Providers.Partner p=partners.get(i);
            CheckBox cb=new CheckBox(this);
            cb.setText(p.emoji+" "+p.name+"（"+p.role+"）· "+p.model);
            cb.setTextColor(TEXT); cb.setTextSize(15); cb.setChecked(i<3);
            boxes.add(cb); col.addView(cb,lp(-1,-2,4));
        }
        Button run=btn("🚀 开始协作",GOLD,0xFF2A1A00);
        col.addView(run,lp(-1,-2,18));
        LinearLayout out=new LinearLayout(this); out.setOrientation(LinearLayout.VERTICAL);
        col.addView(out,lp(-1,-2,8));
        // 协作输出复用气泡样式（临时指向 out）
        run.setOnClickListener(v->{
            String taskText=task.getText().toString().trim();
            if(taskText.isEmpty()){ toast("先写任务"); return; }
            List<Providers.Partner> team=new ArrayList<>();
            for(int i=0;i<partners.size();i++) if(boxes.get(i).isChecked()) team.add(partners.get(i));
            if(team.isEmpty()){ toast("至少勾选一位伙伴"); return; }
            run.setEnabled(false); run.setText("协作中…");
            out.removeAllViews();
            io.execute(()->{
                String prev=null;
                try{
                    for(int i=0;i<team.size();i++){
                        Providers.Partner p=team.get(i);
                        final int step=i;
                        final TextView[] holder=new TextView[1];
                        runOnUiThread(()->{
                            TextView h=tv("第"+(step+1)+"步 · "+p.emoji+" "+p.name+"（"+p.model+"）工作中…",15,ACCENT,true);
                            out.addView(h,lp(-1,-2,14));
                            TextView body=tv("",15,TEXT,false);
                            body.setBackground(round(CARD,16)); body.setPadding(dp(14),dp(10),dp(14),dp(10));
                            body.setTextIsSelectable(true);
                            out.addView(body,lp(-1,-2,6));
                            holder[0]=body;
                        });
                        String prompt = i==0
                            ? "任务："+taskText+"\n\n请以你的角色完成你负责的部分，给出可直接使用的成果。"
                            : "任务："+taskText+"\n\n前面伙伴的成果：\n"+prev
                              +"\n\n请在它的基础上以你的角色继续完善/审查，输出改进后的完整成果。";
                        String result=ChatClient.chat(store,p,
                            Collections.singletonList(new String[]{"user",prompt}),null,
                            partial->runOnUiThread(()->{
                                if(holder[0]!=null) holder[0].setText(Markdown.render(Tools.stripProtocol(partial)));
                            }));
                        prev=Tools.stripProtocol(result);
                        final String shown=prev;
                        runOnUiThread(()->{ if(holder[0]!=null) holder[0].setText(Markdown.render(shown)); });
                    }
                    String finalText=prev;
                    if(team.size()>1){
                        Providers.Partner lead=team.get(0);
                        finalText=Tools.stripProtocol(ChatClient.chat(store,lead,
                            Collections.singletonList(new String[]{"user",
                            "任务："+taskText+"\n\n团队最终成果如下，请整理成一份干净、可直接交付的最终版（不要提过程）：\n"+prev}),null,null));
                    }
                    final String ft=finalText;
                    runOnUiThread(()->{
                        out.addView(tv("✅ 最终成果（可长按复制）",18,ACCENT,true),lp(-1,-2,18));
                        TextView body=tv("",16,TEXT,false);
                        body.setText(Markdown.render(ft));
                        body.setBackground(round(MINE,16)); body.setPadding(dp(14),dp(10),dp(14),dp(10));
                        body.setTextIsSelectable(true);
                        out.addView(body,lp(-1,-2,6));
                        Button saveNote=btn("📝 存为笔记",CARD2,TEXT);
                        saveNote.setOnClickListener(vv->{ store.addNote(ft); toast("已存为笔记"); });
                        out.addView(saveNote,lp(-1,-2,10));
                        run.setEnabled(true); run.setText("🚀 开始协作");
                    });
                }catch(Exception e){
                    runOnUiThread(()->{ toast("⚠️ "+e.getMessage());
                        run.setEnabled(true); run.setText("🚀 开始协作"); });
                }
            });
        });
        setPage(page(col));
    }

    // ================= 记忆 · 目标 · 简报 =================
    void showMemoryGoals(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("🧠 长期记忆",24,TEXT,true));
        col.addView(tv("伙伴会记住这些，聊天时自然用上。在聊天里说「记住…」也能添加。",14,SUB,false),lp(-1,-2,6));
        List<Store.MemoryItem> mems=store.memories();
        if(mems.isEmpty()) col.addView(tv("（还没有记忆）",14,SUB,false),lp(-1,-2,10));
        for(Store.MemoryItem m:mems){
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(round(CARD,14)); row.setPadding(dp(14),dp(10),dp(10),dp(10));
            row.addView(tv("• "+m.text,15,TEXT,false),new LinearLayout.LayoutParams(0,-2,1));
            Button del=btn("删除",CARD2,0xFFFCA5A5); del.setTextSize(12);
            del.setOnClickListener(v->{ store.deleteMemory(m.id); showMemoryGoals(); });
            row.addView(del);
            col.addView(row,lp(-1,-2,8));
        }
        LinearLayout addRow=new LinearLayout(this);
        EditText memInput=input("添加一条记忆，如：我住在章丘",false);
        Button memAdd=btn("记住",ACCENT,0xFF06231D);
        memAdd.setOnClickListener(v->{
            String t=memInput.getText().toString().trim();
            if(!t.isEmpty()){ store.addMemory(t); showMemoryGoals(); }
        });
        addRow.addView(memInput,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-2,-2); ap.leftMargin=dp(8);
        addRow.addView(memAdd,ap);
        col.addView(addRow,lp(-1,-2,12));

        col.addView(tv("🎯 我的目标",24,TEXT,true),lp(-1,-2,26));
        List<Store.Goal> goals=store.goals();
        if(goals.isEmpty()) col.addView(tv("（还没有目标，定一个吧）",14,SUB,false),lp(-1,-2,10));
        for(Store.Goal g:goals){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,16)); card.setPadding(dp(16),dp(12),dp(16),dp(12));
            card.addView(tv((g.done?"✅ ":"🎯 ")+g.title,17,g.done?SUB:TEXT,true));
            if(g.notes!=null && !g.notes.isEmpty())
                card.addView(tv(g.notes,14,SUB,false),lp(-1,-2,4));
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
                            store.saveGoals(all); showMemoryGoals();
                        }
                    }).setNegativeButton("取消",null).show();
            });
            Button doneB=btn(g.done?"↩️ 恢复":"✔️ 完成",CARD2,ACCENT); doneB.setTextSize(13);
            doneB.setOnClickListener(v->{
                List<Store.Goal> all=store.goals();
                for(Store.Goal x:all) if(x.id.equals(g.id)) x.done=!x.done;
                store.saveGoals(all); showMemoryGoals();
            });
            Button delB=btn("🗑",CARD2,0xFFFCA5A5); delB.setTextSize(13);
            delB.setOnClickListener(v->{
                List<Store.Goal> all=store.goals();
                for(int i=all.size()-1;i>=0;i--) if(all.get(i).id.equals(g.id)) all.remove(i);
                store.saveGoals(all); showMemoryGoals();
            });
            row.addView(noteB,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams d2=new LinearLayout.LayoutParams(0,-2,1); d2.leftMargin=dp(8);
            row.addView(doneB,d2);
            LinearLayout.LayoutParams d3=new LinearLayout.LayoutParams(0,-2,1); d3.leftMargin=dp(8);
            row.addView(delB,d3);
            card.addView(row,lp(-1,-2,10));
            col.addView(card,lp(-1,-2,12));
        }
        LinearLayout goalRow=new LinearLayout(this);
        EditText goalInput=input("新目标，如：用手机拍好风景和城市",false);
        Button goalAdd=btn("＋ 目标",GOLD,0xFF2A1A00);
        goalAdd.setOnClickListener(v->{
            String t=goalInput.getText().toString().trim();
            if(!t.isEmpty()){ store.addGoal(t); showMemoryGoals(); }
        });
        goalRow.addView(goalInput,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-2,-2); gp.leftMargin=dp(8);
        goalRow.addView(goalAdd,gp);
        col.addView(goalRow,lp(-1,-2,12));

        col.addView(tv("🌅 晨间简报",24,TEXT,true),lp(-1,-2,26));
        col.addView(tv("每天定时由默认伙伴生成简报并推送通知。",14,SUB,false),lp(-1,-2,6));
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
        Button saveBrief=btn("💾 保存简报设置",ACCENT,0xFF06231D);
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
        Button genNow=btn("🌅 立即生成一份简报",GOLD,0xFF2A1A00);
        TextView briefOut=tv("",15,TEXT,false);
        briefOut.setBackground(round(CARD,16)); briefOut.setPadding(dp(14),dp(12),dp(14),dp(12));
        briefOut.setTextIsSelectable(true);
        String last=store.prefs.getString("last_briefing","");
        briefOut.setText(last.isEmpty()?"（还没有生成过简报）":last);
        genNow.setOnClickListener(v->{
            genNow.setEnabled(false); briefOut.setText("生成中…");
            io.execute(()->{
                try{
                    String text=BriefingReceiver.generate(this);
                    store.prefs.edit().putString("last_briefing",text)
                        .putLong("last_briefing_ts",System.currentTimeMillis()).apply();
                    runOnUiThread(()->{ briefOut.setText(Markdown.render(text)); genNow.setEnabled(true); });
                }catch(Exception e){
                    runOnUiThread(()->{ briefOut.setText("⚠️ "+e.getMessage()); genNow.setEnabled(true); });
                }
            });
        });
        col.addView(genNow,lp(-1,-2,12));
        col.addView(briefOut,lp(-1,-2,10));
        setPage(page(col));
    }

    // ================= 设置 =================
    void showSettings(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("⚙️ 设置 · 免费模型 Key",24,TEXT,true));
        col.addView(tv("下面几家都有免费额度。点链接免费申请 Key，粘贴进来保存即可。Key 只存在你的手机本地，不会上传。",14,SUB,false),lp(-1,-2,6));
        Map<String,EditText> fields=new HashMap<>();
        for(Providers.Provider pr:Providers.ALL){
            if(pr.id.equals("mock")) continue;
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(pr.name,17,TEXT,true));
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
        Button save=btn("💾 保存设置",ACCENT,0xFF06231D);
        save.setOnClickListener(v->{
            android.content.SharedPreferences.Editor ed=store.prefs.edit();
            for(Map.Entry<String,EditText> e:fields.entrySet()){
                if(e.getKey().equals("ollama_base")) ed.putString("ollama_base",e.getValue().getText().toString().trim());
                else ed.putString("key_"+e.getKey(),e.getValue().getText().toString().trim());
            }
            ed.apply(); toast("已保存，去和伙伴聊天吧");
        });
        col.addView(save,lp(-1,-2,20));
        col.addView(tv("关于：Ning 伙伴助手 v0.2.0。体验与架构高仿 Muse/Ning（聊天、记忆、目标、简报、工具、多伙伴协作），"
            +"大脑是你自选的免费大模型。没填 Key 时把伙伴模型改成「演示模式」可先体验全部流程。",13,SUB,false),lp(-1,-2,14));
        setPage(page(col));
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
