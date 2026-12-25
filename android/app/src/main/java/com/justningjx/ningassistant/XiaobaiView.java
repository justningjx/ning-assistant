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
 * 小白动态形象：用户提供的白色毛茸茸胖圆脸形象（透明底抠图，assets/xiaobai.png）。
 * 状态：待机呼吸/眨眼感浮动、思考倾斜+点点、说话弹跳、开心蹦跳、久置打瞌睡 Zzz；
 * 互动：点戳压扁回弹+爱心+气泡台词，可拖动松手弹簧落位，长按回调。
 */
public class XiaobaiView extends FrameLayout {
    public enum State { IDLE, THINKING, TALKING, HAPPY, SLEEPY }
    public interface Listener { void onPoke(String phrase); void onLongPress(); }

    private static Bitmap fullBitmap, avatarBitmap;
    public static Bitmap full(Context c){
        if(fullBitmap==null) fullBitmap=load(c,"xiaobai.png");
        return fullBitmap;
    }
    public static Bitmap avatar(Context c){
        if(avatarBitmap==null) avatarBitmap=load(c,"xiaobai_avatar.png");
        return avatarBitmap;
    }
    private static Bitmap load(Context c,String name){
        try{ InputStream is=c.getAssets().open(name);
            Bitmap b=BitmapFactory.decodeStream(is); is.close(); return b;
        }catch(Exception e){ return null; }
    }
    public static ImageView avatarView(Context c,int sizeDp){
        ImageView iv=new ImageView(c);
        iv.setImageBitmap(avatar(c));
        float d=c.getResources().getDisplayMetrics().density;
        iv.setLayoutParams(new LayoutParams((int)(sizeDp*d),(int)(sizeDp*d)));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return iv;
    }

    private final ImageView img;
    private final View ring;
    private final TextView bubble, badge;
    private State state=State.IDLE;
    private boolean animate=true, draggable=false;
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
            handler.postDelayed(this,50);
        }
    };

    public XiaobaiView(Context c){
        super(c);
        ring=new View(c);
        android.graphics.drawable.GradientDrawable rd=new android.graphics.drawable.GradientDrawable();
        rd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        rd.setColor(0x00000000);
        rd.setStroke(Math.max(2,dp(2)),0xFF0F766E);
        ring.setBackground(rd);
        ring.setVisibility(GONE);
        LayoutParams rp=new LayoutParams(-1,-1);
        rp.leftMargin=dp(2); rp.rightMargin=dp(2); rp.topMargin=dp(2); rp.bottomMargin=dp(2);
        addView(ring,rp);
        img=new ImageView(c);
        img.setImageBitmap(full(c));
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(img,new LayoutParams(-1,-1));
        bubble=new TextView(c);
        bubble.setTextSize(12); bubble.setTextColor(0xFF111111);
        android.graphics.drawable.GradientDrawable bb=new android.graphics.drawable.GradientDrawable();
        bb.setColor(0xF2F5F5F7); bb.setCornerRadius(dp(14));
        bb.setStroke(Math.max(1,dp(1)),0xFFE8E8EA);
        bubble.setBackground(bb);
        bubble.setMaxWidth(dp(150));
        bubble.setPadding(dp(11),dp(6),dp(11),dp(6));
        bubble.setVisibility(GONE);
        LayoutParams bp=new LayoutParams(-2,-2);
        bp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        addView(bubble,bp);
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
    public void setDraggable(boolean d){ draggable=d; }
    public void setAnimate(boolean a){
        animate=a;
        if(!a){ img.setScaleX(1); img.setScaleY(1); img.setRotation(0); img.setTranslationY(0); }
    }
    public void setState(State s){
        if(state!=s){ state=s; stateSince=System.currentTimeMillis(); }
        lastInteract=System.currentTimeMillis();
        updateBadge();
    }
    private void updateBadge(){
        switch(state){
            case THINKING: badge.setText("···"); badge.setVisibility(VISIBLE); break;
            case SLEEPY: badge.setTextSize(12); badge.setTextColor(0xFFB0B0B6); badge.setText("z z"); badge.setVisibility(VISIBLE); break;
            case HAPPY: badge.setTextSize(15); badge.setTextColor(0xFFF28BA8); badge.setText("♥"); badge.setVisibility(VISIBLE); break;
            default: badge.setVisibility(GONE);
        }
    }
    public void poke(){
        lastInteract=System.currentTimeMillis();
        String phrase=PHRASES[rnd.nextInt(PHRASES.length)];
        bubble.setText(phrase); bubble.setVisibility(VISIBLE);
        badge.setTextSize(15); badge.setTextColor(0xFFF28BA8); badge.setText(rnd.nextBoolean()?"♥":"✦"); badge.setVisibility(VISIBLE);
        state=State.HAPPY; stateSince=System.currentTimeMillis();
        handler.postDelayed(new Runnable(){ public void run(){
            bubble.setVisibility(GONE);
            if(state==State.HAPPY){ state=State.IDLE; updateBadge(); }
        }},2200);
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
        float transY=0, rot=0;
        switch(state){
            case IDLE:
                transY=(float)(Math.sin(t*1.8)*dp(3));
                scaleY*=1f+(float)(Math.sin(t*1.8)*0.012);
                rot=(float)(Math.sin(t*0.7)*1.2);
                break;
            case THINKING:
                // 工作中：打字式轻弹 + 脉冲环
                rot=(float)(Math.sin(t*2.2)*2.5);
                transY=-(float)(Math.abs(Math.sin(t*5.5))*dp(4));
                break;
            case TALKING:
                transY=-(float)(Math.abs(Math.sin(t*7))*dp(5));
                scaleY*=1f+(float)(Math.sin(t*7)*0.02);
                break;
            case HAPPY: {
                double e=(now-stateSince)/1000.0;
                transY=-(float)(Math.abs(Math.sin(e*6))*dp(10)*Math.max(0,1-e/1.6));
                rot=(float)(Math.sin(e*6)*4);
                if(e>1.8 && bubble.getVisibility()!=VISIBLE){ state=State.IDLE; updateBadge(); }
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
        img.setScaleX(scaleX); img.setScaleY(scaleY);
        img.setTranslationY(transY); img.setRotation(rot);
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
