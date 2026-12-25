package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.io.InputStream;
import java.util.Random;

/**
 * 小白动态形象（v0.4.5 精修）：白色毛茸茸胖圆脸，颜色不变，边缘无毛边/光晕。
 * 闲置：全身透明底图（assets/xiaobai.png）；头像模式：浅灰圆圈底上半身
 * （assets/xiaobai_avatar.png）；工作时交叉淡入戴耳机敲笔记本的工作图
 * （assets/xiaobai_working.png，灰色圆圈背景，像 Ning 工作头像）。
 * 状态：待机呼吸浮动、思考/回复切工作图、说话弹跳、开心蹦跳、久置打瞌睡（月亮标记）；
 * 互动：点戳压扁回弹+爱心/星光（不出文字，台词交给上层用语音说），可拖动松手弹簧落位，长按回调。
 */
public class XiaobaiView extends FrameLayout {
    public enum State { IDLE, THINKING, TALKING, HAPPY, SLEEPY, LISTENING } // v0.6.4 聆听倾听姿态
    public interface Listener { void onPoke(String phrase); void onLongPress(); }

    private static Bitmap fullBitmap, avatarBitmap, workingBitmap, callBitmap;
    public static Bitmap call(Context c){ if(callBitmap==null) callBitmap=load(c,"xiaobai_call.png"); return callBitmap; }
    public static Bitmap full(Context c){
        if(fullBitmap==null) fullBitmap=load(c,"xiaobai.png");
        return fullBitmap;
    }
    public static Bitmap avatar(Context c){
        if(avatarBitmap==null) avatarBitmap=load(c,"xiaobai_avatar.png");
        return avatarBitmap;
    }
    public static Bitmap working(Context c){
        if(workingBitmap==null) workingBitmap=load(c,"xiaobai_working.png");
        return workingBitmap;
    }
    private static Bitmap load(Context c,String name){
        try{ InputStream is=c.getAssets().open(name);
            Bitmap b=BitmapFactory.decodeStream(is); is.close(); return b;
        }catch(Exception e){ return null; }
    }
    /** 圆形裁切（灰圆圈头像），无毛边。 */
    static void clipCircle(View v){
        v.setClipToOutline(true);
        v.setOutlineProvider(new android.view.ViewOutlineProvider(){
            public void getOutline(View view, android.graphics.Outline outline){
                outline.setOval(0,0,view.getWidth(),view.getHeight());
            }
        });
    }
    /** 静态头像（侧边栏/消息头像）：浅灰圆圈底 + 圆形裁切。 */
    public static ImageView avatarView(Context c,int sizeDp){
        ImageView iv=new ImageView(c);
        iv.setImageBitmap(avatar(c));
        float d=c.getResources().getDisplayMetrics().density;
        iv.setLayoutParams(new LayoutParams((int)(sizeDp*d),(int)(sizeDp*d)));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(0xFFE8E9EB);
        iv.setBackground(bg);
        clipCircle(iv);
        return iv;
    }

    private final ImageView img;
    private final ImageView workImg;
    private final View ring;
    private final TextView badge;
    private State state=State.IDLE;
    private boolean animate=true, draggable=false, circleAvatar=false, showingWork=false, callAvatar=false;
    private Listener listener;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private long startMs=System.currentTimeMillis(), stateSince=startMs, lastInteract=startMs;
    private float pokeScale=1f, homeX=-1, homeY=-1;
    private final Random rnd=new Random();
    private static final String[] PHRASES={
        "嘿嘿，我在呢","戳我干嘛呀","今天也要加油哦","有什么事交给我？",
        "我胖乎乎的，很可靠","想我了吗？","陪你聊天最开心了","点子、目标、简报，都交给我"};
    private final Runnable tick=new Runnable(){
        public void run(){
            step();
            handler.postDelayed(this,66); // 约15fps变换动画，流畅且省电
        }
    };

    public XiaobaiView(Context c){
        super(c);
        ring=new View(c);
        android.graphics.drawable.GradientDrawable rd=new android.graphics.drawable.GradientDrawable();
        rd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        rd.setColor(0x00000000);
        rd.setStroke(Math.max(2,dp(2)),0xFFC9CCD1);
        ring.setBackground(rd);
        ring.setVisibility(GONE);
        LayoutParams rp=new LayoutParams(-1,-1);
        rp.leftMargin=dp(2); rp.rightMargin=dp(2); rp.topMargin=dp(2); rp.bottomMargin=dp(2);
        addView(ring,rp);
        img=new ImageView(c);
        img.setImageBitmap(full(c));
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(img,new LayoutParams(-1,-1));
        // 工作图层（戴耳机敲笔记本，灰圆圈底）：工作时交叉淡入，闲时淡出
        workImg=new ImageView(c);
        workImg.setImageBitmap(working(c));
        workImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        workImg.setAlpha(0f);
        workImg.setVisibility(GONE);
        addView(workImg,new LayoutParams(-1,-1));
        badge=new TextView(c);
        badge.setTextSize(14); badge.setTextColor(0xFF8A8A8E);
        badge.setVisibility(GONE);
        LayoutParams dp2=new LayoutParams(-2,-2);
        dp2.gravity=Gravity.TOP|Gravity.END; dp2.rightMargin=dp(6); dp2.topMargin=dp(2);
        addView(badge,dp2);
        setOnTouchListener(new OnTouchListener(){
            float downX,downY,viewX,viewY; long downAt; boolean moved;
            public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        downX=e.getRawX(); downY=e.getRawY();
                        viewX=getX(); viewY=getY(); downAt=System.currentTimeMillis();
                        moved=false; pokeScale=0.88f;
                        if(homeX<0){ homeX=getX(); homeY=getY(); }
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if(draggable && Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>dp(10)){
                            moved=true;
                            float nx=viewX+e.getRawX()-downX;
                            float ny=viewY+e.getRawY()-downY;
                            if(getParent() instanceof View){
                                View par=(View)getParent();
                                nx=Math.max(dp(4),Math.min(nx,par.getWidth()-getWidth()-dp(4)));
                                ny=Math.max(dp(4),Math.min(ny,par.getHeight()-getHeight()-dp(4)));
                            }
                            setX(nx); setY(ny);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        pokeScale=1f;
                        long dt=System.currentTimeMillis()-downAt;
                        if(!moved && dt>550){
                            if(listener!=null) listener.onLongPress();
                        } else if(!moved){
                            poke();
                        } else {
                            springHome();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        pokeScale=1f; springHome(); return true;
                }
                return false;
            }
        });
    }
    private int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    public void setListener(Listener l){ listener=l; }
    /** 通话大圆头像：白色圆底（参考图），其余头像保持浅灰圆底。 */
    public void setCircleWhite(boolean white){
        if(!circleAvatar) return;
        callAvatar=white; // v0.6.4 通话头像：白色圆底毛绒半身，无耳机无笔记本，工作中也不切换
        if(white){ img.setImageBitmap(call(getContext())); showWork(false); }
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(white?0xFFFFFFFF:0xFFE8E9EB);
        setBackground(bg);
        setElevation(white?dp(6):0);
    }
    public void setDraggable(boolean d){ draggable=d; }
    /** 头像模式：浅灰圆圈底 + 圆形裁切；工作时切戴耳机敲笔记本的工作图。 */
    public void setCircleAvatar(boolean circle){
        circleAvatar=circle;
        if(circle){
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            bg.setColor(0xFFE8E9EB);
            setBackground(bg);
            img.setImageBitmap(avatar(getContext()));
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            clipCircle(img); clipCircle(workImg);
        } else {
            setBackground(null);
            img.setImageBitmap(full(getContext()));
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            img.setClipToOutline(false); workImg.setClipToOutline(false);
            showWork(false);
        }
    }
    private void showWork(boolean work){
        if(callAvatar) work=false;
        if(!circleAvatar || showingWork==work) return;
        showingWork=work;
        workImg.animate().cancel();
        if(work){
            workImg.setVisibility(VISIBLE);
            workImg.setScaleX(0.94f); workImg.setScaleY(0.94f);
            workImg.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(280).start();
        } else {
            workImg.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(240)
                .withEndAction(new Runnable(){ public void run(){
                    if(!showingWork) workImg.setVisibility(GONE);
                }}).start();
        }
    }
    public void setAnimate(boolean a){
        animate=a;
        if(!a){ img.setScaleX(1); img.setScaleY(1); img.setRotation(0); img.setTranslationY(0); }
    }
    public void setState(State s){
        if(state!=s){ state=s; stateSince=System.currentTimeMillis(); }
        lastInteract=System.currentTimeMillis();
        // 思考/工具/流式回复 = 工作中：头像切戴耳机敲笔记本图；闲时淡回闲置图
        showWork(s==State.THINKING || s==State.TALKING);
        updateBadge();
    }
    private void updateBadge(){
        switch(state){
            case THINKING:
                // 头像模式工作图+状态胶囊已表达状态，不再叠点点标记
                if(circleAvatar){ badge.setVisibility(GONE); }
                else { badge.setText("···"); badge.setVisibility(VISIBLE); }
                break;
            case SLEEPY: badge.setTextSize(12); badge.setTextColor(0xFFB0B0B6); badge.setText("\u263E"); badge.setVisibility(VISIBLE); break;
            case HAPPY: badge.setTextSize(15); badge.setTextColor(0xFFF28BA8); badge.setText("♥"); badge.setVisibility(VISIBLE); break;
            default: badge.setVisibility(GONE);
        }
    }
    public void poke(){
        lastInteract=System.currentTimeMillis();
        String phrase=PHRASES[rnd.nextInt(PHRASES.length)];
        // 互动不出字：只有爱心/星光视觉，台词由上层用语音说出来
        badge.setTextSize(17); badge.setTextColor(0xFFF28BA8); badge.setText(rnd.nextBoolean()?"♥":"✦"); badge.setVisibility(VISIBLE);
        state=State.TALKING; stateSince=System.currentTimeMillis();
        handler.postDelayed(new Runnable(){ public void run(){
            if(state==State.TALKING){ state=State.HAPPY; stateSince=System.currentTimeMillis(); updateBadge(); }
        }},1600);
        if(listener!=null) listener.onPoke(phrase);
    }
    private void springHome(){
        if(homeX<0) return;
        animate().x(homeX).y(homeY).setDuration(420)
            .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
    }
    private void step(){
        if(!animate) return;
        long now=System.currentTimeMillis();
        double t=(now-startMs)/1000.0;
        // 久置打瞌睡
        if(state==State.IDLE && now-lastInteract>90000){ state=State.SLEEPY; updateBadge(); }
        float scaleY=pokeScale, scaleX=2f-pokeScale>1.12f?1.12f:2f-pokeScale;
        float transY=0, transX=0, rot=0;
        // v0.6.4 眨眼：每约3.4秒短暂压扁（变换模拟眼睑）
        double blinkPhase=t%3.4;
        if(blinkPhase<0.12) scaleY*=0.94f;
        switch(state){
            case IDLE: // 呼吸 + 摇头晃脑轻摇摆
                transY=(float)(Math.sin(t*1.8)*dp(3));
                transX=(float)(Math.sin(t*0.9)*dp(2));
                scaleY*=1f+(float)(Math.sin(t*1.8)*0.018);
                scaleX*=1f-(float)(Math.sin(t*1.8)*0.008);
                rot=(float)(Math.sin(t*0.9)*3.2);
                break;
            case LISTENING: // 倾听：微微侧头前倾、缓慢点头
                rot=4f+(float)(Math.sin(t*1.6)*1.6);
                transY=(float)(Math.sin(t*1.6)*dp(2));
                scaleY*=1.01f;
                break;
            case THINKING: // 歪头思考 + 轻弹
                rot=-6f+(float)(Math.sin(t*1.4)*2.0);
                transY=-(float)(Math.abs(Math.sin(t*3.2))*dp(3));
                break;
            case TALKING: // 说话律动：身体弹跳+嘴部节奏式缩放
                transY=-(float)(Math.abs(Math.sin(t*7))*dp(5));
                scaleY*=1f+(float)(Math.sin(t*11)*0.028);
                scaleX*=1f-(float)(Math.sin(t*11)*0.012);
                rot=(float)(Math.sin(t*3.5)*2.4);
                break;
            case HAPPY: {
                double e=(now-stateSince)/1000.0;
                transY=-(float)(Math.abs(Math.sin(e*6))*dp(10)*Math.max(0,1-e/1.6));
                rot=(float)(Math.sin(e*6)*4);
                if(e>1.8){ state=State.IDLE; updateBadge(); }
                break;
            }
            case SLEEPY:
                rot=(float)(Math.sin(t*0.8)*2.5);
                transY=(float)(Math.sin(t*0.8)*dp(2));
                scaleY*=1f+(float)(Math.sin(t*0.8)*0.02);
                break;
        }
        boolean working=(state==State.THINKING||state==State.TALKING);
        ring.setVisibility(working?VISIBLE:GONE);
        if(working){
            float pulse=1f+(float)(Math.sin(t*4)*0.03);
            ring.setScaleX(pulse); ring.setScaleY(pulse);
            ring.setAlpha(0.45f+(float)(Math.sin(t*4)*0.25));
        }
        if(circleAvatar){ transY*=0.35f; rot*=0.35f; } // 圆圈头像律动更克制、更精致
        img.setScaleX(scaleX); img.setScaleY(scaleY);
        img.setTranslationY(transY); img.setTranslationX(transX); img.setRotation(rot);
        if(showingWork){ workImg.setTranslationY(transY); workImg.setTranslationX(transX); workImg.setRotation(rot); }
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        handler.removeCallbacks(tick); handler.post(tick);
    }
    @Override protected void onDetachedFromWindow(){
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
}
