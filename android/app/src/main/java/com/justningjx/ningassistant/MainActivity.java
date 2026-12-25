package com.justningjx.ningassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Ning 伙伴助手：多个 AI 伙伴，各自选模型，可协作办公。 */
public class MainActivity extends Activity {
    // ---------- 免费模型服务商（全部 OpenAI 兼容接口） ----------
    static class Provider {
        String id, name, base, keyUrl, note; String[] models; boolean needsKey = true;
        Provider(String id, String name, String base, String keyUrl, String note, String... models) {
            this.id=id; this.name=name; this.base=base; this.keyUrl=keyUrl; this.note=note; this.models=models;
        }
    }
    static final Provider[] PROVIDERS = {
        new Provider("gemini","Google Gemini（免费额度）","https://generativelanguage.googleapis.com/v1beta/openai",
            "https://aistudio.google.com/apikey","AI Studio 免费申请 Key，每日有免费额度",
            "gemini-2.0-flash","gemini-2.0-flash-lite","gemini-2.5-flash"),
        new Provider("groq","Groq（免费额度·极速）","https://api.groq.com/openai/v1",
            "https://console.groq.com/keys","注册即有免费额度，速度很快",
            "llama-3.3-70b-versatile","llama-3.1-8b-instant","qwen-qwq-32b"),
        new Provider("openrouter","OpenRouter（免费模型）","https://openrouter.ai/api/v1",
            "https://openrouter.ai/keys","带 :free 后缀的模型免费",
            "meta-llama/llama-3.3-70b-instruct:free","deepseek/deepseek-r1:free","google/gemma-3-27b-it:free"),
        new Provider("siliconflow","硅基流动（免费模型·国内直连）","https://api.siliconflow.cn/v1",
            "https://cloud.siliconflow.cn/account/ak","小参数模型免费，国内可直连",
            "Qwen/Qwen2.5-7B-Instruct","THUDM/glm-4-9b-chat","deepseek-ai/DeepSeek-R1-Distill-Qwen-7B"),
        new Provider("ollama","Ollama 本地模型（完全免费）","http://10.0.2.2:11434/v1",
            "","电脑上运行 Ollama，手机填电脑局域网地址（设置里可改）",
            "llama3.2","qwen2.5:7b","deepseek-r1:7b"),
        new Provider("mock","演示模式（离线模拟）","","","不联网，先体验流程","demo"),
    };
    static Provider provider(String id) {
        for (Provider p : PROVIDERS) if (p.id.equals(id)) return p;
        return PROVIDERS[0];
    }

    static class Partner {
        String id = UUID.randomUUID().toString().substring(0,8);
        String name, emoji, role, personality, providerId, model;
        Partner(String n,String e,String r,String pe,String pr,String m){
            name=n;emoji=e;role=r;personality=pe;providerId=pr;model=m;
        }
        String systemPrompt(){ return "你是"+name+"，角色是"+role+"。性格："+personality+"用中文回答，简洁有用。"; }
        JSONObject toJson() throws Exception {
            return new JSONObject().put("id",id).put("name",name).put("emoji",emoji).put("role",role)
                .put("personality",personality).put("provider",providerId).put("model",model);
        }
        static Partner fromJson(JSONObject o){
            Partner p=new Partner(o.optString("name"),o.optString("emoji","🤖"),o.optString("role","助手"),
                o.optString("personality",""),o.optString("provider","gemini"),o.optString("model","gemini-2.0-flash"));
            p.id=o.optString("id",p.id); return p;
        }
    }

    // ---------- 颜色与小工具 ----------
    static final int BG=0xFF0F1420, CARD=0xFF1B2436, CARD2=0xFF232F47, TEXT=0xFFF2F5FA,
                     SUB=0xFF9FB0C7, ACCENT=0xFF2DD4BF, GOLD=0xFFF59E0B;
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
        b.setPadding(dp(16),dp(10),dp(16),dp(10)); return b;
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

    SharedPreferences prefs;
    List<Partner> partners = new ArrayList<>();
    FrameLayout content;
    final ExecutorService io = Executors.newCachedThreadPool();

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        prefs = getSharedPreferences("ning", MODE_PRIVATE);
        loadPartners();
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        content=new FrameLayout(this);
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout tabs=new LinearLayout(this); tabs.setBackgroundColor(CARD);
        String[] names={"🌟 伙伴","🤝 协作","⚙️ 设置"};
        for(int i=0;i<3;i++){
            final int idx=i;
            Button t=btn(names[i],CARD,TEXT);
            t.setOnClickListener(v->{ if(idx==0)showPartners(); else if(idx==1)showCollab(); else showSettings(); });
            tabs.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(tabs);
        setContentView(root);
        showPartners();
    }

    // ---------- 伙伴存储 ----------
    void loadPartners(){
        String raw=prefs.getString("partners",null);
        if(raw!=null){
            try{ JSONArray a=new JSONArray(raw);
                for(int i=0;i<a.length();i++) partners.add(Partner.fromJson(a.getJSONObject(i)));
                if(!partners.isEmpty()) return;
            }catch(Exception ignored){}
        }
        partners.addAll(Arrays.asList(
            new Partner("小宁","🌟","全能助手","温暖聪明，像朋友一样帮忙，先做事后汇报。","gemini","gemini-2.0-flash"),
            new Partner("策划师","🧭","任务规划","把大任务拆成清晰步骤，排出优先级。","groq","llama-3.3-70b-versatile"),
            new Partner("写手","✍️","文案写作","文笔好，擅长公众号、小红书、邮件和汇报。","siliconflow","Qwen/Qwen2.5-7B-Instruct"),
            new Partner("审校","🔍","审查把关","挑错、查逻辑、给修改建议，建设性地不留情面。","openrouter","meta-llama/llama-3.3-70b-instruct:free"),
            new Partner("本地管家","🏠","离线助手","只用本地模型，注重隐私。","ollama","llama3.2")
        ));
        savePartners();
    }
    void savePartners(){
        try{ JSONArray a=new JSONArray();
            for(Partner p:partners) a.put(p.toJson());
            prefs.edit().putString("partners",a.toString()).apply();
        }catch(Exception ignored){}
    }
    String apiKey(String providerId){ return prefs.getString("key_"+providerId,""); }

    // ---------- 网络：OpenAI 兼容聊天 ----------
    String chat(Partner p, List<String[]> history) throws Exception {
        Provider prov=provider(p.providerId);
        if(prov.id.equals("mock")){
            String last=history.isEmpty()?"":history.get(history.size()-1)[1];
            return "（演示回复）已收到："+last.substring(0,Math.min(80,last.length()))
                 +"。去「设置」填入免费 Key 后，我就能真正思考回答了。";
        }
        String key=apiKey(prov.id);
        if(!prov.id.equals("ollama") && key.isEmpty())
            throw new Exception("还没填 "+prov.name+" 的 Key。去「设置」页免费申请并填入。");
        String base = prov.id.equals("ollama")
            ? prefs.getString("ollama_base",prov.base) : prov.base;
        JSONArray msgs=new JSONArray();
        msgs.put(new JSONObject().put("role","system").put("content",p.systemPrompt()));
        for(String[] m:history) msgs.put(new JSONObject().put("role",m[0]).put("content",m[1]));
        JSONObject body=new JSONObject().put("model",p.model).put("messages",msgs);
        HttpURLConnection c=(HttpURLConnection)new URL(base+"/chat/completions").openConnection();
        c.setRequestMethod("POST"); c.setConnectTimeout(20000); c.setReadTimeout(120000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Authorization","Bearer "+(key.isEmpty()?"ollama":key));
        try(OutputStream os=c.getOutputStream()){ os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code=c.getResponseCode();
        InputStream is = code<400 ? c.getInputStream() : c.getErrorStream();
        String resp=new String(readAll(is),StandardCharsets.UTF_8);
        if(code>=400) throw new Exception(prov.name+" 请求失败 HTTP "+code+"："+resp.substring(0,Math.min(300,resp.length())));
        return new JSONObject(resp).getJSONArray("choices").getJSONObject(0)
                   .getJSONObject("message").getString("content");
    }
    static byte[] readAll(InputStream is) throws Exception {
        ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] buf=new byte[8192]; int n;
        while((n=is.read(buf))>0) o.write(buf,0,n); return o.toByteArray();
    }

    ScrollView page(LinearLayout col){
        ScrollView s=new ScrollView(this); s.setBackgroundColor(BG);
        col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(18),dp(20),dp(18),dp(24));
        s.addView(col); return s;
    }
    void setPage(View v){ content.removeAllViews(); content.addView(v); }

    // ---------- 伙伴列表 ----------
    void showPartners(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("🌟 我的伙伴",26,TEXT,true));
        col.addView(tv("每位伙伴可以选不同的免费模型。点一位开始聊天，或新建你的专属伙伴。",14,SUB,false),lp(-1,-2,6));
        for(Partner p:partners){
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(p.emoji+"  "+p.name+"  ·  "+p.role,18,TEXT,true));
            card.addView(tv(p.personality,14,SUB,false),lp(-1,-2,4));
            card.addView(tv("模型："+provider(p.providerId).name+" / "+p.model,13,ACCENT,false),lp(-1,-2,6));
            LinearLayout row=new LinearLayout(this);
            Button chatB=btn("💬 聊天",ACCENT,0xFF06231D);
            chatB.setOnClickListener(v->showChat(p));
            Button editB=btn("✏️ 编辑",CARD2,TEXT);
            editB.setOnClickListener(v->editPartner(p));
            Button delB=btn("🗑 删除",CARD2,0xFFFCA5A5);
            delB.setOnClickListener(v->new AlertDialog.Builder(this)
                .setTitle("删除伙伴 "+p.name+"？")
                .setPositiveButton("删除",(d,w)->{ partners.remove(p); savePartners(); showPartners(); })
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

    // ---------- 新建/编辑伙伴 ----------
    void editPartner(Partner existing){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv(existing==null?"＋ 新建伙伴":"✏️ 编辑伙伴",24,TEXT,true));
        EditText name=input("名字，如：小宁",false);
        EditText emoji=input("头像表情，如：🌟",false);
        EditText role=input("角色，如：文案写作",false);
        EditText personality=input("性格/系统提示，如：温暖聪明，先做事后汇报",true);
        Spinner provSpin=new Spinner(this);
        String[] provNames=new String[PROVIDERS.length];
        for(int i=0;i<PROVIDERS.length;i++) provNames[i]=PROVIDERS[i].name;
        provSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,provNames));
        Spinner modelSpin=new Spinner(this);
        Runnable fillModels=()->{
            Provider pr=PROVIDERS[provSpin.getSelectedItemPosition()];
            modelSpin.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,pr.models));
        };
        provSpin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> a,View v,int i,long l){ fillModels.run(); }
            public void onNothingSelected(AdapterView<?> a){}
        });
        if(existing!=null){
            name.setText(existing.name); emoji.setText(existing.emoji);
            role.setText(existing.role); personality.setText(existing.personality);
            for(int i=0;i<PROVIDERS.length;i++)
                if(PROVIDERS[i].id.equals(existing.providerId)) provSpin.setSelection(i);
            fillModels.run();
            Provider pr=provider(existing.providerId);
            for(int i=0;i<pr.models.length;i++)
                if(pr.models[i].equals(existing.model)) modelSpin.setSelection(i);
        } else { emoji.setText("🤖"); fillModels.run(); }
        col.addView(tv("名字",14,SUB,true),lp(-1,-2,16)); col.addView(name,lp(-1,-2,6));
        col.addView(tv("头像表情",14,SUB,true),lp(-1,-2,14)); col.addView(emoji,lp(-1,-2,6));
        col.addView(tv("角色",14,SUB,true),lp(-1,-2,14)); col.addView(role,lp(-1,-2,6));
        col.addView(tv("性格",14,SUB,true),lp(-1,-2,14)); col.addView(personality,lp(-1,-2,6));
        col.addView(tv("选择模型服务商（免费）",14,SUB,true),lp(-1,-2,14)); col.addView(provSpin,lp(-1,-2,6));
        col.addView(tv("选择模型",14,SUB,true),lp(-1,-2,14)); col.addView(modelSpin,lp(-1,-2,6));
        Button save=btn("💾 保存伙伴",ACCENT,0xFF06231D);
        save.setOnClickListener(v->{
            if(name.getText().toString().trim().isEmpty()){ toast("先给伙伴起个名字"); return; }
            Provider pr=PROVIDERS[provSpin.getSelectedItemPosition()];
            String model=pr.models[Math.max(0,modelSpin.getSelectedItemPosition())];
            if(existing==null){
                partners.add(new Partner(name.getText().toString().trim(),
                    emoji.getText().toString().trim().isEmpty()?"🤖":emoji.getText().toString().trim(),
                    role.getText().toString().trim(),personality.getText().toString().trim(),pr.id,model));
            } else {
                existing.name=name.getText().toString().trim();
                existing.emoji=emoji.getText().toString().trim();
                existing.role=role.getText().toString().trim();
                existing.personality=personality.getText().toString().trim();
                existing.providerId=pr.id; existing.model=model;
            }
            savePartners(); toast("伙伴已保存"); showPartners();
        });
        col.addView(save,lp(-1,-2,22));
        Button back=btn("← 返回",CARD2,TEXT); back.setOnClickListener(v->showPartners());
        col.addView(back,lp(-1,-2,10));
        setPage(page(col));
    }

    // ---------- 聊天 ----------
    void showChat(Partner p){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG); root.setPadding(dp(14),dp(16),dp(14),dp(10));
        LinearLayout head=new LinearLayout(this);
        Button back=btn("←",CARD2,TEXT); back.setOnClickListener(v->showPartners());
        head.addView(back);
        TextView title=tv("  "+p.emoji+" "+p.name+" · "+p.model,17,TEXT,true);
        head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(head);
        ScrollView scroll=new ScrollView(this);
        LinearLayout msgs=new LinearLayout(this); msgs.setOrientation(LinearLayout.VERTICAL);
        msgs.setPadding(0,dp(12),0,dp(12));
        scroll.addView(msgs);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        List<String[]> history=new ArrayList<>();
        addBubble(msgs,p.emoji+" "+p.name,"你好，我是"+p.name+"（"+p.role+"）。有什么可以帮你？",false);
        LinearLayout row=new LinearLayout(this);
        EditText input=input("和"+p.name+"说点什么…",false);
        row.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        Button send=btn("发送",ACCENT,0xFF06231D);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-2,-2); sp.leftMargin=dp(8);
        row.addView(send,sp);
        root.addView(row);
        send.setOnClickListener(v->{
            String text=input.getText().toString().trim();
            if(text.isEmpty()) return;
            input.setText("");
            addBubble(msgs,"我",text,true);
            history.add(new String[]{"user",text});
            TextView thinking=addBubble(msgs,p.emoji+" "+p.name,"思考中…",false);
            scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
            io.execute(()->{
                try{
                    String out=chat(p,new ArrayList<>(history));
                    history.add(new String[]{"assistant",out});
                    runOnUiThread(()->{ thinking.setText(out);
                        scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN)); });
                }catch(Exception e){
                    runOnUiThread(()->thinking.setText("⚠️ "+e.getMessage()));
                }
            });
        });
        setPage(root);
    }
    TextView addBubble(LinearLayout parent,String who,String text,boolean mine){
        LinearLayout wrap=new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        TextView w=tv(who,12,SUB,true);
        w.setGravity(mine?Gravity.END:Gravity.START);
        TextView bubble=tv(text,16,TEXT,false);
        bubble.setBackground(round(mine?0xFF14532D:CARD,16));
        bubble.setPadding(dp(14),dp(10),dp(14),dp(10));
        bubble.setTextIsSelectable(true);
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
        bp.gravity=mine?Gravity.END:Gravity.START; bp.topMargin=dp(3);
        wrap.addView(w); wrap.addView(bubble,bp);
        parent.addView(wrap,lp(-1,-2,10));
        return bubble;
    }

    // ---------- 多伙伴协作办公 ----------
    void showCollab(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("🤝 伙伴协作办公",26,TEXT,true));
        col.addView(tv("给一个任务，勾选的伙伴按顺序接力：第一位先产出，后面的在它基础上完善/审校，最后由第一位汇总成交付版。每位伙伴用自己选的模型。",14,SUB,false),lp(-1,-2,6));
        EditText task=input("任务，如：帮我写一篇章丘古城的小红书文案，要有标题和话题标签",true);
        col.addView(task,lp(-1,-2,14));
        col.addView(tv("选择协作伙伴（按列表顺序接力）",15,TEXT,true),lp(-1,-2,16));
        List<CheckBox> boxes=new ArrayList<>();
        for(int i=0;i<partners.size();i++){
            Partner p=partners.get(i);
            CheckBox cb=new CheckBox(this);
            cb.setText(p.emoji+" "+p.name+"（"+p.role+"）· "+p.model);
            cb.setTextColor(TEXT); cb.setTextSize(15); cb.setChecked(i<3);
            boxes.add(cb); col.addView(cb,lp(-1,-2,4));
        }
        Button run=btn("🚀 开始协作",GOLD,0xFF2A1A00);
        col.addView(run,lp(-1,-2,18));
        LinearLayout out=new LinearLayout(this); out.setOrientation(LinearLayout.VERTICAL);
        col.addView(out,lp(-1,-2,8));
        run.setOnClickListener(v->{
            String taskText=task.getText().toString().trim();
            if(taskText.isEmpty()){ toast("先写任务"); return; }
            List<Partner> team=new ArrayList<>();
            for(int i=0;i<partners.size();i++) if(boxes.get(i).isChecked()) team.add(partners.get(i));
            if(team.isEmpty()){ toast("至少勾选一位伙伴"); return; }
            run.setEnabled(false); run.setText("协作中…");
            out.removeAllViews();
            io.execute(()->{
                String prev=null;
                try{
                    for(int i=0;i<team.size();i++){
                        Partner p=team.get(i);
                        final int step=i;
                        runOnUiThread(()->addBubble(out,"第"+(step+1)+"步 · "+p.emoji+" "+p.name+"（"+p.model+"）","工作中…",false));
                        String prompt = i==0
                            ? "任务："+taskText+"\n\n请以你的角色完成你负责的部分，给出可直接使用的成果。"
                            : "任务："+taskText+"\n\n前面伙伴的成果：\n"+prev
                              +"\n\n请在它的基础上以你的角色继续完善/审查，输出改进后的完整成果。";
                        String result=chat(p,Collections.singletonList(new String[]{"user",prompt}));
                        prev=result;
                        runOnUiThread(()->{
                            TextView last=(TextView)((LinearLayout)out.getChildAt(out.getChildCount()-1)).getChildAt(1);
                            last.setText(result);
                        });
                    }
                    String finalText=prev;
                    if(team.size()>1){
                        Partner lead=team.get(0);
                        finalText=chat(lead,Collections.singletonList(new String[]{"user",
                            "任务："+taskText+"\n\n团队最终成果如下，请整理成一份干净、可直接交付的最终版（不要提过程）：\n"+prev}));
                    }
                    final String ft=finalText;
                    runOnUiThread(()->{
                        TextView h=tv("✅ 最终成果（可长按复制）",18,ACCENT,true);
                        out.addView(h,lp(-1,-2,16));
                        addBubble(out,"交付版",ft,false);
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

    // ---------- 设置：免费 Key ----------
    void showSettings(){
        LinearLayout col=new LinearLayout(this);
        col.addView(tv("⚙️ 设置 · 免费模型 Key",24,TEXT,true));
        col.addView(tv("下面几家都有免费额度。点链接免费申请 Key，粘贴进来保存即可。Key 只存在你的手机本地，不会上传。",14,SUB,false),lp(-1,-2,6));
        Map<String,EditText> fields=new HashMap<>();
        for(Provider pr:PROVIDERS){
            if(pr.id.equals("mock")) continue;
            LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD,18)); card.setPadding(dp(16),dp(14),dp(16),dp(14));
            card.addView(tv(pr.name,17,TEXT,true));
            card.addView(tv(pr.note,13,SUB,false),lp(-1,-2,4));
            if(!pr.keyUrl.isEmpty()){
                TextView link=tv("👉 免费申请："+pr.keyUrl,13,ACCENT,false);
                link.setOnClickListener(v->startActivity(new android.content.Intent(
                    android.content.Intent.ACTION_VIEW,android.net.Uri.parse(pr.keyUrl))));
                card.addView(link,lp(-1,-2,6));
            }
            if(pr.id.equals("ollama")){
                EditText base=input("Ollama 地址，如 http://192.168.1.10:11434/v1",false);
                base.setText(prefs.getString("ollama_base",pr.base));
                fields.put("ollama_base",base);
                card.addView(base,lp(-1,-2,10));
            } else {
                EditText key=input("粘贴 API Key",false);
                key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
                key.setText(apiKey(pr.id));
                fields.put(pr.id,key);
                card.addView(key,lp(-1,-2,10));
            }
            col.addView(card,lp(-1,-2,14));
        }
        Button save=btn("💾 保存设置",ACCENT,0xFF06231D);
        save.setOnClickListener(v->{
            SharedPreferences.Editor ed=prefs.edit();
            for(Map.Entry<String,EditText> e:fields.entrySet()){
                if(e.getKey().equals("ollama_base")) ed.putString("ollama_base",e.getValue().getText().toString().trim());
                else ed.putString("key_"+e.getKey(),e.getValue().getText().toString().trim());
            }
            ed.apply(); toast("已保存，去和伙伴聊天吧");
        });
        col.addView(save,lp(-1,-2,20));
        col.addView(tv("小提示：没填 Key 时可以把伙伴的模型改成「演示模式」先体验流程。",13,SUB,false),lp(-1,-2,12));
        setPage(page(col));
    }
}
