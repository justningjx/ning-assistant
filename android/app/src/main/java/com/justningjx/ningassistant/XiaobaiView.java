package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.InputStream;
import java.util.Random;

/**
 * 小白动态形象 v0.7.36：双默认形象——小胖（默认，胖胖纯白绒毛、原脸不变、粉色腮红，
 * assets/xiaopang.png / xiaopang_call.png）与小白猫（第二默认，assets/xiaocat.png /
 * xiaocat_call.png），随时可切换；原小白/小狗/兔子/机器人保留在后面。设置→外观或语音切换。
 * 真图只扭曲网格顶点驱动眼/嘴/耳/爪/尾/胳膊/腿，不重绘，动作状态系统对所有形象通用。
 * 闲时全身无道具、聆听侧头、说话张嘴手势、思考歪头、工作(THINKING)小圆圈戴耳机抱电脑打字、开心蹦跳；状态平滑交叉淡入。
 * 缓动曲线+姿态平滑衔接（状态切换不跳变）、呼吸/重心/点头相位错开且周期互质、
 * 随机小动作（歪头看/小跳/伸懒腰/点头/挥手感）、说话律动跟语音节奏（onRangeStart 脉冲）。
 * 全身用 assets/xiaobai.png，圆头像/通话用 assets/xiaobai_call.png（同一形象半身），
 * 不再分层手绘。动画只做整图变换：呼吸摇摆、点头、弹跳、挥手感倾斜、说话律动。
 * 所有出现处统一：聊天顶栏、通话大头像、今日惊喜、互联、空状态、侧边栏。
 * 互动：点戳压扁回弹+爱心/星光（不出文字），可拖动松手弹簧落位，长按回调。
 */
public class XiaobaiView extends FrameLayout {
    // v0.7.18 状态机：idle/listening/speaking(TALKING)/thinking/working/happy/wave/sleepy
    public enum State { IDLE, THINKING, WORKING, TALKING, HAPPY, SLEEPY, LISTENING, WAVE }

    /**
     * v0.7.18 动作逐帧拆解：参数化关键帧表 + 帧间平滑插值（smootherstep）。
     * 每帧参数：t=时刻(秒) eyeOpen=眼睛开合 eyeCurve=弯眼 lookX/lookY=眼神
     * mouth=嘴张合 headTilt=头倾斜 headNod=点头 armL/armR=左右臂肩角
     * liftL/liftR=左右臂抬起 wave=挥手 legL/legR=腿抬脚 breath=呼吸重心
     * hop=蹦跳 squash=压扁。形象永远小白本尊真图，只扭曲网格顶点不重绘；
     * 圆圈背景不动（ring/底色不参与帧表）。参数全零时拼回原图一模一样。
     */
    static class Keyframe {
        final double t; final float eyeOpen, eyeCurve, lookX, lookY, mouth, headTilt, headNod;
        final float armL, armR, liftL, liftR, wave, legL, legR, breath, hop, squash;
        Keyframe(double t,double eyeOpen,double eyeCurve,double lookX,double lookY,double mouth,
                 double headTilt,double headNod,double armL,double armR,double liftL,double liftR,
                 double wave,double legL,double legR,double breath,double hop,double squash){
            this.t=t; this.eyeOpen=(float)eyeOpen; this.eyeCurve=(float)eyeCurve;
            this.lookX=(float)lookX; this.lookY=(float)lookY; this.mouth=(float)mouth;
            this.headTilt=(float)headTilt; this.headNod=(float)headNod;
            this.armL=(float)armL; this.armR=(float)armR; this.liftL=(float)liftL; this.liftR=(float)liftR;
            this.wave=(float)wave; this.legL=(float)legL; this.legR=(float)legR;
            this.breath=(float)breath; this.hop=(float)hop; this.squash=(float)squash;
        }
    }
    static class Pose {
        float eyeOpen=1, eyeCurve=0, lookX=0, lookY=0, mouth=0, headTilt=0, headNod=0;
        float armL=0, armR=0, liftL=0, liftR=0, wave=0, legL=0, legR=0, breath=0, hop=0, squash=0;
        // v0.7.19 小猫专属帧参数：左右耳独立（-1耷拉..1竖起/抖动）、尾巴摆动/抬起
        float earL=0, earR=0, tail=0, tailLift=0;
    }
    // 帧表：每状态一个循环（时长=末帧 t），关键帧之间平滑插值、首尾相接
    private static final Keyframe[] F_IDLE = { // 呼吸眨眼(另行)+眼神游走+重心左右+小臂摆
        new Keyframe(0.0, 1,0, 0,0, .06, 0,0, .25,-.25, 0,0, 0, .18,0, 0,0,0),
        new Keyframe(1.0, 1,0, .45,.1, .08, .3,0, -.1,.1, 0,0, 0, 0,.1, .7,0,0),
        new Keyframe(2.0, 1,0, .1,-.1, .06, .1,.15, -.3,.3, 0,0, 0, 0,.3, 1,0,-.2),
        new Keyframe(3.0, 1,0, -.45,.15, .08, -.3,0, .1,-.1, 0,0, 0, .25,0, .2,0,0),
        new Keyframe(4.0, 1,0, 0,0, .06, 0,0, .25,-.25, 0,0, 0, .18,0, 0,0,0)};
    private static final Keyframe[] F_LISTENING = { // 侧头+眼神跟随+点头有停顿
        new Keyframe(0.0, 1,0, .5,0, .05, .75,0, .1,-.1, 0,0, 0, .1,0, 0,0,0),
        new Keyframe(0.6, 1,0, .65,-.1, .05, .85,.5, .1,-.1, 0,0, 0, .1,0, .4,0,0),
        new Keyframe(1.2, 1,0, .4,.15, .07, .7,0, .15,-.15, 0,0, 0, 0,.1, .8,0,0),
        new Keyframe(1.8, 1,0, .6,0, .05, .8,.45, .1,-.1, 0,0, 0, .1,0, .3,0,0),
        new Keyframe(2.4, 1,0, .5,0, .05, .75,0, .1,-.1, 0,0, 0, .1,0, 0,0,0)};
    private static final Keyframe[] F_SPEAKING = { // 张嘴音节包络+摇头+双手交替手势
        new Keyframe(0.0, 1,.15, 0,0, .15, 0,0, .3,.3, 0,0, 0, .1,.1, 0,0,0),
        new Keyframe(0.15,1,.2, .2,0, .85, .35,.2, .95,-.2, .15,0, 0, .15,0, .3,0,.2),
        new Keyframe(0.3, 1,.15, -.1,.1, .3, 0,0, .2,.2, 0,0, 0, 0,.15, .5,0,0),
        new Keyframe(0.45,1,.2, -.25,0, .95, -.35,.2, -.2,.95, 0,.15, 0, 0,.15, .7,0,.2),
        new Keyframe(0.6, 1,.15, 0,-.1, .35, 0,0, .3,.3, 0,0, 0, .1,.1, .9,0,0),
        new Keyframe(0.75,1,.25, .15,0, .75, .3,.15, .85,-.15, .12,0, 0, .15,0, .6,0,.15),
        new Keyframe(0.9, 1,.15, -.15,.1, .25, -.2,0, .15,.15, 0,0, 0, 0,.12, .3,0,0),
        new Keyframe(1.05,1,.2, 0,0, .65, 0,.2, -.15,.8, 0,.12, 0, .1,0, .1,0,.1),
        new Keyframe(1.2, 1,.15, 0,0, .15, 0,0, .3,.3, 0,0, 0, .1,.1, 0,0,0)};
    private static final Keyframe[] F_THINKING = { // 歪头托腮+眼神上飘+慢呼吸
        new Keyframe(0.0, .92,0, -.3,-.55, .08, -.8,0, .1,.4, 0,.75, 0, .08,0, 0,0,0),
        new Keyframe(0.9, .88,0, .35,-.7, .1, -.95,.15, .1,.45, 0,.85, 0, .08,0, .6,0,0),
        new Keyframe(1.8, .95,0, .55,-.4, .06, -.7,0, .15,.4, 0,.8, 0, 0,.08, 1,0,-.15),
        new Keyframe(2.4, .9,0, -.1,-.65, .12, -.9,.2, .1,.45, 0,.85, 0, .08,0, .4,0,0),
        new Keyframe(3.0, .92,0, -.3,-.55, .08, -.8,0, .1,.4, 0,.75, 0, .08,0, 0,0,0)};
    private static final Keyframe[] F_WORKING = { // 戴耳机抱电脑：眼看屏幕+头轻点+双手交替打字(爪部另行细化)
        new Keyframe(0.0, .95,0, -.25,.65, .08, -.15,0, .5,.5, .2,.2, 0, 0,0, 0,0,0),
        new Keyframe(0.125,.95,0, -.2,.7, .08, 0,.3, .75,.3, .3,.12, 0, 0,0, .2,0,.1),
        new Keyframe(0.25, .95,0, -.3,.6, .1, .15,0, .5,.5, .2,.2, 0, 0,0, .4,0,0),
        new Keyframe(0.375,.95,0, -.2,.7, .08, 0,.3, .3,.75, .12,.3, 0, 0,0, .6,0,.1),
        new Keyframe(0.5, .95,0, -.25,.65, .08, -.15,0, .5,.5, .2,.2, 0, 0,0, .8,0,0),
        new Keyframe(0.625,.95,0, -.3,.6, .1, 0,.25, .8,.35, .32,.14, 0, 0,0, .6,0,.1),
        new Keyframe(0.75, .95,0, -.2,.7, .08, .12,0, .5,.5, .2,.2, 0, 0,0, .4,0,0),
        new Keyframe(0.875,.95,0, -.25,.65, .08, 0,.25, .35,.8, .14,.32, 0, 0,0, .2,0,.1),
        new Keyframe(1.0, .95,0, -.25,.65, .08, -.15,0, .5,.5, .2,.2, 0, 0,0, 0,0,0)};
    private static final Keyframe[] F_HAPPY = { // 弯眼+举手+蹦跳压扁+交替抬脚
        new Keyframe(0.0, .55,.9, 0,0, .5, 0,0, -1.2,1.2, .85,.85, 0, 0,0, 0,0,.7),
        new Keyframe(0.25,.5,1, 0,-.1, .6, .3,0, -1.5,1.5, 1,1, 0, .7,0, .5,1,-.4),
        new Keyframe(0.5, .55,.9, 0,0, .5, 0,.2, -1.2,1.2, .85,.85, 0, 0,0, .8,0,.7),
        new Keyframe(0.75,.5,1, 0,-.1, .6, -.3,0, -1.5,1.5, 1,1, 0, 0,.7, .5,1,-.4),
        new Keyframe(1.0, .55,.9, 0,0, .5, 0,0, -1.2,1.2, .85,.85, 0, 0,0, 0,0,.7)};
    private static final Keyframe[] F_WAVE = { // 右手举起左右挥+歪头+微笑
        new Keyframe(0.0, .9,.5, .3,0, .4, .45,0, .2,.6, 0,.55, .4, .1,0, 0,0,0),
        new Keyframe(0.2, .85,.65, .4,-.1, .5, .55,.1, .2,1.1, 0,.9, .85, .15,0, .3,.25,0),
        new Keyframe(0.4, .9,.5, .3,0, .45, .45,0, .2,.2, 0,.9, 1, .1,0, .5,0,.1),
        new Keyframe(0.6, .85,.65, .4,-.1, .5, .55,.1, .2,1.1, 0,.9, .85, .15,0, .7,.25,0),
        new Keyframe(0.8, .9,.5, .3,0, .45, .45,0, .2,.2, 0,.9, 1, .1,0, .9,0,.1),
        new Keyframe(1.0, .85,.65, .4,-.1, .5, .55,.1, .2,1.1, 0,.9, .85, .15,0, .7,.25,0),
        new Keyframe(1.2, .9,.5, .3,0, .45, .45,0, .2,.2, 0,.9, 1, .1,0, .5,0,.1),
        new Keyframe(1.4, .92,.4, .25,0, .4, .4,0, .2,.7, 0,.7, .6, .1,0, .25,.12,0),
        new Keyframe(1.6, .95,.3, .2,0, .35, .3,0, .2,.4, 0,.4, .25, .1,0, 0,0,0)};
    private static final Keyframe[] F_SLEEPY = { // 慢呼吸+半闭眼+打盹点头
        new Keyframe(0.0, .3,0, 0,.35, .05, .55,.3, .1,-.1, 0,0, 0, .05,0, 0,0,.15),
        new Keyframe(1.4, .18,0, -.1,.45, .04, .75,.85, .1,-.1, 0,0, 0, .05,0, .8,0,.3),
        new Keyframe(2.2, .5,0, 0,.2, .08, .35,.1, .12,-.12, 0,0, 0, 0,.05, 1,0,0),
        new Keyframe(3.6, .2,0, .1,.45, .04, .7,.8, .1,-.1, 0,0, 0, .05,0, .5,0,.25),
        new Keyframe(5.0, .3,0, 0,.35, .05, .55,.3, .1,-.1, 0,0, 0, .05,0, 0,0,.15)};
    private static Keyframe[] framesFor(State st){
        switch(st){
            case LISTENING: return F_LISTENING;
            case TALKING: return F_SPEAKING;
            case THINKING: return F_THINKING;
            case WORKING: return F_WORKING;
            case HAPPY: return F_HAPPY;
            case WAVE: return F_WAVE;
            case SLEEPY: return F_SLEEPY;
            default: return F_IDLE;
        }
    }
    private static float lerp(float a,float b,double k){ return (float)(a+(b-a)*k); }
    /** 按状态循环时刻采样姿态：定位关键帧区间，smootherstep 平滑插值。 */
    static Pose samplePose(State st,double timeSec){
        Keyframe[] f=framesFor(st);
        // v0.7.57 与 Muse 同节奏：所有状态放慢舒缓，怡然自得不着急
        double pace=st==State.IDLE?0.5:st==State.LISTENING?0.62:st==State.TALKING?0.68:
            st==State.THINKING?0.58:st==State.WORKING?0.55:st==State.HAPPY?0.62:
            st==State.WAVE?0.6:0.72;
        timeSec*=pace;
        double dur=f[f.length-1].t;
        double tt=dur<=0?0:((timeSec%dur)+dur)%dur;
        int i=0;
        while(i<f.length-2 && tt>f[i+1].t) i++;
        Keyframe a=f[i], b=f[i+1];
        double span=Math.max(0.0001,b.t-a.t);
        double k=smoother((tt-a.t)/span);
        Pose p=new Pose();
        p.eyeOpen=lerp(a.eyeOpen,b.eyeOpen,k); p.eyeCurve=lerp(a.eyeCurve,b.eyeCurve,k);
        p.lookX=lerp(a.lookX,b.lookX,k); p.lookY=lerp(a.lookY,b.lookY,k);
        p.mouth=lerp(a.mouth,b.mouth,k); p.headTilt=lerp(a.headTilt,b.headTilt,k);
        p.headNod=lerp(a.headNod,b.headNod,k); p.armL=lerp(a.armL,b.armL,k);
        p.armR=lerp(a.armR,b.armR,k); p.liftL=lerp(a.liftL,b.liftL,k);
        p.liftR=lerp(a.liftR,b.liftR,k); p.wave=lerp(a.wave,b.wave,k);
        p.legL=lerp(a.legL,b.legL,k); p.legR=lerp(a.legR,b.legR,k);
        p.breath=lerp(a.breath,b.breath,k); p.hop=lerp(a.hop,b.hop,k);
        p.squash=lerp(a.squash,b.squash,k);
        // 小猫耳/尾逐帧派生（与助手状态一一对应，同一帧表时刻 tt 采样）：
        // idle 耳微动尾慢摆 / listening 双耳竖起朝声源、尾尖轻 flick /
        // speaking 耳随音节微抖、尾随节奏摆 / thinking 一耳歪一耳竖、尾慢扫 /
        // working 双耳向前、尾尖随打字节奏轻点 / happy 双耳竖起、尾高举快 wag /
        // wave 双耳竖起、尾高举 wag / sleepy 双耳耷拉、尾慢卷低垂。
        double ph=tt*6.28318/Math.max(0.2,dur); // 本状态循环相位
        switch(st){
            case LISTENING:
                p.earL=0.85f+(float)Math.sin(ph*2)*0.12f; p.earR=0.95f+(float)Math.sin(ph*2+0.7)*0.12f;
                p.tail=(float)Math.sin(ph*3)*0.45f; p.tailLift=0.25f; break;
            case TALKING:
                p.earL=0.35f+p.mouth*0.35f; p.earR=0.35f+(1-p.mouth)*0.3f;
                p.tail=(float)Math.sin(ph*4)*0.6f; p.tailLift=0.35f+p.mouth*0.2f; break;
            case THINKING:
                p.earL=-0.35f; p.earR=0.8f+(float)Math.sin(ph)*0.15f;
                p.tail=(float)Math.sin(ph)*0.7f; p.tailLift=0.1f; break;
            case WORKING:
                p.earL=0.7f; p.earR=0.7f;
                p.tail=(float)Math.sin(ph*8)*0.35f; p.tailLift=0.3f; break;
            case HAPPY:
                p.earL=1f; p.earR=1f;
                p.tail=(float)Math.sin(ph*6)*0.95f; p.tailLift=1f; break;
            case WAVE:
                p.earL=0.9f; p.earR=0.9f;
                p.tail=(float)Math.sin(ph*5)*0.85f; p.tailLift=0.85f; break;
            case SLEEPY:
                p.earL=-0.85f; p.earR=-0.85f;
                p.tail=(float)Math.sin(ph)*0.25f; p.tailLift=-0.5f; break;
            default: // IDLE
                p.earL=0.25f+(float)Math.sin(ph*2+1)*0.18f; p.earR=0.25f+(float)Math.sin(ph*2+2.4)*0.18f;
                p.tail=(float)Math.sin(ph*1.5)*0.55f; p.tailLift=0.2f; break;
        }
        return p;
    }
    public interface Listener { void onPoke(String phrase); void onLongPress(); }

    public static View avatarView(Context c, int sizeDp) {
        XiaobaiView v = new XiaobaiView(c);
        float d = c.getResources().getDisplayMetrics().density;
        v.setLayoutParams(new LayoutParams((int) (sizeDp * d), (int) (sizeDp * d)));
        v.setCircleAvatar(true);
        return v;
    }

    private static volatile Bitmap fullBmp, callBmp, workBmp, catBmp, catCallBmp, pangBmp, pangCallBmp, sheepBmp, sheepCallBmp, lavBmp, lavCallBmp;
    // v0.7.57 真逐帧：4套16帧精灵图（待机眨眼/说话张嘴/挥手开心/思考工作），默认淡紫逐帧播放，不再网格扭曲糊弄
    private static volatile Bitmap frIdle, frTalk, frWave, frThink, frWork;
    private static volatile Bitmap frIdleLav, frTalkLav, frWaveLav, frThinkWorkLav, frThinkLav, frWorkLav;
    private static void ensureFrames(Context c){ ensureFrames(c,"lavender".equals(skin(c))); }
    private static void ensureFrames(Context c,boolean lav){ synchronized(LOAD_LOCK){
        if(lav){ if(frIdleLav==null)frIdleLav=load(c,"frames_idle_lavender.webp"); if(frTalkLav==null)frTalkLav=load(c,"frames_talk_lavender.webp"); if(frWaveLav==null)frWaveLav=load(c,"frames_wave_lavender.webp"); if(frThinkWorkLav==null)frThinkWorkLav=load(c,"frames_think_lavender.webp"); if(frThinkLav==null)frThinkLav=load(c,"frames_think_lavender.webp"); if(frWorkLav==null)frWorkLav=load(c,"frames_work_lavender.webp"); }
        else { if(frIdle==null)frIdle=load(c,"frames_idle.png"); if(frTalk==null)frTalk=load(c,"frames_talk.png"); if(frWave==null)frWave=load(c,"frames_wave.png"); if(frThink==null)frThink=load(c,"frames_think.png"); if(frWork==null)frWork=load(c,"frames_work.png"); } } }
    /** v0.7.58 起淡紫为默认形象，纯白小胖/小白猫为可选项，随时可切换。 */
    public static boolean isCatSkin(Context c){ return "cat".equals(skin(c)); }
    public static boolean isXiaopangSkin(Context c){ return "xiaopang".equals(skin(c)); }
    public static void setCatSkin(Context c,boolean cat){ setSkin(c,cat?"cat":"xiaobai"); }
    /**
     * 形象：lavender淡紫(默认)/xiaopang小胖/cat小白猫/sheep小羊/xiaobai原小白/dog小狗/rabbit兔子/robot机器人，
     * 动作系统通用、圆圈背景不动。
     * 升级迁移：此前明确选过形象的用户 prefs 里有 mascot_skin，尊重其选择不改；
     * 从未选过的与新装用户一样默认淡紫（v0.7.58 一次性迁移）。
     */
    public static String skin(Context c){
        android.content.SharedPreferences p=c.getSharedPreferences("ning",Context.MODE_PRIVATE);
        // v0.7.58 按 Yun 意见：淡紫为默认形象（Yun 原素材），纯白小胖降为可选项；只迁移一次，之后尊重用户选择
        if(!p.getBoolean("lavender_default_v58",false)){
            p.edit().putBoolean("lavender_default_v58",true).putString("mascot_skin","lavender").apply();
            return "lavender";
        }
        String v=p.getString("mascot_skin","lavender");
        if("lavender".equals(v)||"xiaopang".equals(v)||"cat".equals(v)||"xiaobai".equals(v)
            ||"dog".equals(v)||"rabbit".equals(v)||"robot".equals(v)||"sheep".equals(v)) return v;
        return "lavender";
    }
    /** 归一化形象名（中文口语/英文键都认）；注意「小白猫」含「小白」，必须先判猫再判原小白。 */
    public static String normalizeSkin(String skin){
        String v=skin==null?"":skin.trim().toLowerCase(java.util.Locale.ROOT);
        if(v.contains("淡紫")||v.contains("lavender")||v.contains("紫")) return "lavender";
        if(v.contains("小胖")||v.contains("xiaopang")||v.equals("pang")) return "xiaopang";
        if(v.contains("猫")||v.equals("cat")) return "cat";
        if(v.contains("羊")||v.equals("sheep")) return "sheep";
        if(v.contains("狗")||v.equals("dog")) return "dog";
        if(v.contains("兔")||v.equals("rabbit")) return "rabbit";
        if(v.contains("机器人")||v.equals("robot")) return "robot";
        if(v.contains("小白")||v.equals("xiaobai")) return "xiaobai";
        return "lavender";
    }
    // 所有活着的形象视图（顶栏/通话大圆/侧边栏/设置预览等），切换时同步刷新、即时生效
    private static final java.util.Set<XiaobaiView> LIVE_VIEWS=
        java.util.Collections.synchronizedSet(
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<XiaobaiView,Boolean>()));
    public static void setSkin(Context c,String skin){
        String v=normalizeSkin(skin);
        preloadAllSkins(c); // 目标形象若未就绪，视图保留旧形象等后台解码完再无缝换，绝不白屏
        c.getSharedPreferences("ning",Context.MODE_PRIVATE).edit().putString("mascot_skin",v).apply();
        for(final XiaobaiView view:new java.util.ArrayList<>(LIVE_VIEWS))
            view.post(new Runnable(){ public void run(){ view.applySkin(); } });
    }
    public static String skinLabel(String v){
        if("cat".equals(v)) return "小白猫形象";
        if("sheep".equals(v)) return "小羊形象";
        if("dog".equals(v)) return "小狗形象";
        if("rabbit".equals(v)) return "兔子形象";
        if("robot".equals(v)) return "机器人形象";
        if("xiaobai".equals(v)) return "原小白形象";
        if("xiaopang".equals(v)) return "小胖形象";
        return "淡紫小白形象";
    }
    private static final java.util.Map<String,Bitmap> drawnSkins=new java.util.HashMap<>();
    static Bitmap drawnSkin(String kind){
        Bitmap b=drawnSkins.get(kind);
        if(b==null){ b=AgentPlus.drawSkin(kind); drawnSkins.put(kind,b); }
        return b;
    }
    private static Bitmap load(Context c, String name) {
        try (InputStream in = c.getAssets().open(name)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) { return null; }
    }
    // v0.7.37 换形象白屏修复：形象图后台预解码，切换时目标图已就绪、无缝替换。
    // 此前每次新建形象视图都在主线程同步解码 7 张大 PNG（合计约 3.8MB），
    // 且切换后整页重建，主线程被堵住数百毫秒~数秒，屏幕只剩白色背景。
    private static volatile boolean preloadStarted = false;
    private static final Object LOAD_LOCK = new Object();
    /** 只解码某个形象需要的图（已解码直接返回）。可在任意线程调用。 */
    private static void ensureSkinBitmaps(Context c, String kind) {
        synchronized (LOAD_LOCK) {
            if ("cat".equals(kind)) {
                if (catBmp == null) catBmp = load(c, "xiaocat.png");
                if (catCallBmp == null) catCallBmp = load(c, "xiaocat_call.png");
            } else if ("xiaobai".equals(kind)) {
                if (fullBmp == null) fullBmp = load(c, "xiaobai.png");
                if (callBmp == null) callBmp = load(c, "xiaobai_call.png");
                if (workBmp == null) workBmp = load(c, "xiaobai_working.png");
            } else if ("sheep".equals(kind)) {
                if (sheepBmp == null) sheepBmp = load(c, "xiaosheep.png");
                if (sheepCallBmp == null) sheepCallBmp = load(c, "xiaosheep_call.png");
            } else if ("dog".equals(kind) || "rabbit".equals(kind) || "robot".equals(kind)) {
                drawnSkin(kind);
            } else if ("lavender".equals(kind)) {
                if (lavBmp == null) lavBmp = load(c, "xiaolavender.png");
                if (lavCallBmp == null) lavCallBmp = load(c, "xiaolavender_call.png");
            } else { // xiaopang 纯白可选
                if (pangBmp == null) pangBmp = load(c, "xiaopang.png");
                if (pangCallBmp == null) pangCallBmp = load(c, "xiaopang_call.png");
            }
        }
    }
    private static boolean skinReady(String kind) {
        if ("lavender".equals(kind)) return lavBmp != null;
        if ("cat".equals(kind)) return catBmp != null;
        if ("sheep".equals(kind)) return sheepBmp != null;
        if ("xiaobai".equals(kind)) return fullBmp != null;
        if ("dog".equals(kind) || "rabbit".equals(kind) || "robot".equals(kind))
            return drawnSkins.containsKey(kind);
        return pangBmp != null;
    }
    /** 后台预解码全部形象（只跑一次），就绪后通知所有活视图无缝对齐。 */
    static void preloadAllSkins(final Context c) {
        if (preloadStarted) return;
        preloadStarted = true;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            for (String k : new String[]{"lavender","xiaopang","cat","sheep","xiaobai","dog","rabbit","robot"})
                ensureSkinBitmaps(app, k); ensureFrames(app,true); ensureFrames(app,false);
            for (final XiaobaiView view : new java.util.ArrayList<>(LIVE_VIEWS))
                view.post(new Runnable() { public void run() { view.applySkin(); } });
        } }, "xiaobai-skin-preload").start();
    }

    private final MeshImageView img;
    private final MeshImageView workImg; // 工作状态：小圆圈戴耳机抱电脑（同一形象）
    private float workMix = 0f; // 0=闲时全身 1=工作圆圈，平滑过渡
    private final View ring;
    private final TextView badge;
    private State state = State.IDLE;
    private boolean animate = true, draggable = false, circleAvatar = false, callAvatar = false;
    private Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long startMs = System.currentTimeMillis(), stateSince = startMs, lastInteract = startMs;
    private float pokeScale = 1f, pokeTarget = 1f, homeX = -1, homeY = -1;
    // v0.6.7 自然动作：当前姿态平滑追赶目标姿态，状态切换自动衔接不跳变
    private float curRot = 0, curTx = 0, curTy = 0, curSx = 1f, curSy = 1f;
    private long lastStepMs = 0;
    private final double seed = Math.random() * 100.0; // 每只小白节奏略不同，不齐步走
    // 随机小动作调度
    private int gesture = -1; private double gestureStart = 0, gestureDur = 1, nextGestureAt = 7 + Math.random() * 6;
    private float gestureDir = 1f;
    private double gestureEnv = 0; private int gestureKind = -1;
    private double nextBlinkAt = 2, blinkStart = -9;
    // 说话音量包络：外部脉冲（TTS onRangeStart）+ 内部音节模拟，平滑衰减
    private static volatile float voicePulse = 0f;
    private float voiceLevel = 0f;
    /** TTS 每读到一段文字调一次，让说话律动跟真实语音节奏走。 */
    public static void pulseVoice(float level) { voicePulse = Math.max(voicePulse, Math.min(1f, level)); }
    private final Random rnd = new Random();
    private static final String[] PHRASES = {
        "嘿嘿，我在呢", "戳我干嘛呀", "今天也要加油哦", "有什么事交给我？",
        "我胖乎乎的，很可靠", "想我了吗？", "陪你聊天最开心了", "点子、目标、简报，都交给我"};
    private final Runnable tick = new Runnable() {
        public void run() { step(); handler.postDelayed(this, 16); } // v0.7.64 60fps
    };

    private boolean catSkin = false, pangSkin = true;
    private String skinKind = "lavender";
    private Bitmap skinBmp(boolean circle){
        if("dog".equals(skinKind)||"rabbit".equals(skinKind)||"robot".equals(skinKind))
            return drawnSkin(skinKind);
        if("sheep".equals(skinKind))
            return circle&&sheepCallBmp!=null?sheepCallBmp:(sheepBmp!=null?sheepBmp:fullBmp);
        if("cat".equals(skinKind))
            return circle&&catCallBmp!=null?catCallBmp:(catBmp!=null?catBmp:fullBmp);
        if("xiaobai".equals(skinKind)) return circle?callBmp:fullBmp;
        if("lavender".equals(skinKind))
            return circle&&lavCallBmp!=null?lavCallBmp:(lavBmp!=null?lavBmp:fullBmp);
        // 小胖纯白（可选）；图缺失时兜底原小白，不白屏
        return circle&&pangCallBmp!=null?pangCallBmp:(pangBmp!=null?pangBmp:fullBmp);
    }
    /** 按当前保存的形象刷新本视图（顶栏/通话/侧边栏/预览同步切换，即时生效）。 */
    void applySkin(){
        String target = skin(getContext());
        if (!skinReady(target)) {
            preloadAllSkins(getContext());
            if (img != null && img.hasImage()) return; // 旧形象继续显示，就绪后预加载线程会再通知刷新
            ensureSkinBitmaps(getContext(), target); // 首次上屏无图可留时才同步解码当前形象一张
        }
        skinKind = target;
        catSkin = "cat".equals(skinKind) && catBmp != null;
        pangSkin = "xiaopang".equals(skinKind) && pangBmp != null;
        img.catMode = catSkin; img.pangMode = pangSkin || "lavender".equals(skinKind);
        img.spriteMode = pangSkin || "lavender".equals(skinKind);
        if(img.spriteMode) ensureFrames(getContext(),"lavender".equals(skinKind));
        img.setImageBitmap(skinBmp(circleAvatar));
        workImg.catMode = catSkin; workImg.pangMode = pangSkin;
        // 工作态同一形象：只有原小白用戴耳机抱电脑专图，其余形象用自身全身图打字动作
        workImg.workingImg = "xiaobai".equals(skinKind);
        workImg.setImageBitmap("xiaobai".equals(skinKind) ? workBmp : skinBmp(false));
        invalidate();
    }
    public XiaobaiView(Context c) {
        super(c);
        skinKind = skin(c);
        ensureSkinBitmaps(c, skinKind); // 主线程只解码当前形象，其余后台预解码（v0.7.37 防白屏）
        preloadAllSkins(c);
        catSkin = "cat".equals(skinKind) && catBmp != null;
        pangSkin = "xiaopang".equals(skinKind) && pangBmp != null;
        ring = new View(c);
        android.graphics.drawable.GradientDrawable rd = new android.graphics.drawable.GradientDrawable();
        rd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        rd.setColor(0x00000000);
        rd.setStroke(Math.max(2, dp(2)), 0xFFC9CCD1);
        ring.setBackground(rd);
        ring.setVisibility(GONE);
        LayoutParams rp = new LayoutParams(-1, -1);
        rp.leftMargin = dp(2); rp.rightMargin = dp(2); rp.topMargin = dp(2); rp.bottomMargin = dp(2);
        addView(ring, rp);
        img = new MeshImageView(c);
        img.setCrop(false);
        addView(img, new LayoutParams(-1, -1));
        workImg = new MeshImageView(c);
        workImg.setCrop(false);
        workImg.setAlpha(0f);
        workImg.setVisibility(GONE);
        addView(workImg, new LayoutParams(-1, -1));
        applySkin(); // 按保存的形象（默认小胖）装图，工作态同一形象、圆圈背景不动
        LIVE_VIEWS.add(this);
        badge = new TextView(c);
        badge.setTextSize(14); badge.setTextColor(0xFF8A8A8E);
        badge.setVisibility(GONE);
        LayoutParams bp = new LayoutParams(-2, -2);
        bp.gravity = Gravity.TOP | Gravity.END; bp.rightMargin = dp(20); bp.topMargin = dp(16); // 大圆裁切内不被切掉
        addView(badge, bp);
        setOnTouchListener(new OnTouchListener() {
            float downX, downY, viewX, viewY; long downAt; boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY();
                        viewX = getX(); viewY = getY(); downAt = System.currentTimeMillis();
                        moved = false; pokeTarget = 0.88f;
                        if (homeX < 0) { homeX = getX(); homeY = getY(); }
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (draggable && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) > dp(10)) {
                            moved = true;
                            float nx = viewX + e.getRawX() - downX;
                            float ny = viewY + e.getRawY() - downY;
                            if (getParent() instanceof View) {
                                View par = (View) getParent();
                                nx = Math.max(dp(4), Math.min(nx, par.getWidth() - getWidth() - dp(4)));
                                ny = Math.max(dp(4), Math.min(ny, par.getHeight() - getHeight() - dp(4)));
                            }
                            setX(nx); setY(ny);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        pokeTarget = 1f;
                        long dt = System.currentTimeMillis() - downAt;
                        if (!moved && dt > 550) { if (listener != null) listener.onLongPress(); }
                        else if (!moved) poke();
                        else springHome();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        pokeTarget = 1f; springHome(); return true;
                }
                return false;
            }
        });
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    public void setListener(Listener l) { listener = l; }
    /** 通话大圆头像：白色圆底，真实形象半身图。 */
    public void setCircleWhite(boolean white) {
        if (!circleAvatar) return;
        callAvatar = white;
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(white ? 0xFFFFFFFF : 0xFFE8E9EB);
        setBackground(bg);
        setElevation(white ? dp(6) : 0);
    }
    public void setDraggable(boolean d) { draggable = d; }
    /** 头像模式：圆圈底 + 圆形裁切，真实形象半身图。 */
    public void setCircleAvatar(boolean circle) {
        circleAvatar = circle;
        img.setImageBitmap(skinBmp(circle));
        img.setCrop(circle);
        if (circle) {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            bg.setColor(0xFFE8E9EB);
            setBackground(bg);
            clipCircle(this);
        } else {
            setBackground(null);
            setClipToOutline(false);
        }
    }
    static void clipCircle(View v) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
    }
    public void setAnimate(boolean a) { animate = a; }
    public void setState(State s) {
        if (state != s) { state = s; stateSince = System.currentTimeMillis(); }
        lastInteract = System.currentTimeMillis();
        updateBadge();
    }
    private void updateBadge() {
        switch (state) {
            case SLEEPY: badge.setTextSize(12); badge.setTextColor(0xFFB0B0B6); badge.setText("\u263E"); badge.setVisibility(VISIBLE); break;
            case HAPPY: badge.setTextSize(15); badge.setTextColor(0xFFF28BA8); badge.setText("♥"); badge.setVisibility(VISIBLE); break;
            case WAVE: badge.setTextSize(15); badge.setTextColor(0xFFF28BA8); badge.setText("✦"); badge.setVisibility(VISIBLE); break;
            default: badge.setVisibility(GONE);
        }
    }
    public void poke() {
        lastInteract = System.currentTimeMillis();
        String phrase = catSkin
            ? new String[]{"喵，我在呢","戳我干嘛呀，喵","今天也要加油哦","有什么事交给我？喵",
                "我白白软软的，很可靠","想我了吗？喵","陪你聊天最开心了"}[rnd.nextInt(7)]
            : PHRASES[rnd.nextInt(PHRASES.length)];
        badge.setTextSize(17); badge.setTextColor(0xFFF28BA8);
        badge.setText(rnd.nextBoolean() ? "♥" : "✦"); badge.setVisibility(VISIBLE);
        state = State.HAPPY; stateSince = System.currentTimeMillis();
        handler.postDelayed(new Runnable() { public void run() {
            if (state == State.HAPPY) { state = State.IDLE; updateBadge(); }
        } }, 1800);
        if (listener != null) listener.onPoke(phrase);
    }
    /** v0.7.18 挥手打招呼：WAVE 帧表播约 3.2 秒自动回 idle。 */
    public void waveHello(){
        lastInteract=System.currentTimeMillis();
        state=State.WAVE; stateSince=System.currentTimeMillis(); updateBadge();
        handler.postDelayed(new Runnable(){ public void run(){
            if(state==State.WAVE){ state=State.IDLE; updateBadge(); }
        } },5200);
    }
    private void springHome() {
        if (homeX < 0) return;
        animate().x(homeX).y(homeY).setDuration(420)
            .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
    }
    // ---- v0.6.7 缓动工具 ----
    private static double smoother(double x) { // smootherstep：起步收尾都柔和
        x = Math.max(0, Math.min(1, x));
        return x * x * x * (x * (x * 6 - 15) + 10);
    }
    private static double easeInOut(double x) { return 0.5 - 0.5 * Math.cos(Math.PI * Math.max(0, Math.min(1, x))); }
    /** 非对称呼吸：吸气慢、呼气稍快，像真人。周期约 3.9s。 */
    private static double breath(double t) {
        double p = (t / 3.9) % 1.0;
        return p < 0.42 ? easeInOut(p / 0.42) * 2 - 1 : 1 - easeInOut((p - 0.42) / 0.58) * 2;
    }
    /** 姿态平滑：指数趋近，帧率无关；k 越大跟得越紧。 */
    private static float approach(float cur, float target, double dt, double k) {
        return cur + (target - cur) * (float) (1 - Math.exp(-k * dt));
    }

    /** 整图变换动画：样子不变，只动起来；动作自然不生硬。 */
    private void step() {
        long now = System.currentTimeMillis();
        double dt = lastStepMs == 0 ? 0.033 : Math.min(0.1, (now - lastStepMs) / 1000.0);
        lastStepMs = now;
        if (state == State.IDLE && now - lastInteract > 90000) { state = State.SLEEPY; updateBadge(); }
        if (state == State.HAPPY && now - stateSince > 3200) { state = State.IDLE; updateBadge(); }
        if (state == State.WAVE && now - stateSince > 5200) { state = State.IDLE; updateBadge(); }
        boolean working = (state == State.THINKING || state == State.WORKING || state == State.TALKING);
        ring.setVisibility(working && circleAvatar ? VISIBLE : GONE);
        double t = animate ? (now - startMs) / 1000.0 + seed : 0.6;
        double e = (now - stateSince) / 1000.0;
        if (working) {
            float pulse = 1f + (float) (Math.sin(t * 2.6) * 0.025);
            ring.setScaleX(pulse); ring.setScaleY(pulse);
            ring.setAlpha(0.5f + (float) (Math.sin(t * 2.6) * 0.22));
        }
        int W = getWidth(), H = getHeight();
        if (W == 0 || H == 0) return;
        // 说话音量包络平滑衰减
        voiceLevel = Math.max(voicePulse, voiceLevel * (float) Math.exp(-dt * 7));
        voicePulse *= (float) Math.exp(-dt * 10);
        pokeScale = approach(pokeScale, pokeTarget, dt, pokeTarget < 1f ? 22 : 9); // 按下快、回弹带一点弹性感

        // 基础层（所有状态共享，衔接不断）：呼吸 + 重心，相位错开、周期互质
        double br = breath(t);
        float rot = (float) (Math.sin(t * 0.83 + 1.3) * 1.6);            // 缓慢晃，周期~7.6s
        float tx = (float) (Math.sin(t * 0.83 + 0.55) * W * 0.014);      // 重心滞后于倾斜，像真人
        float ty = (float) (-br * H * 0.004);
        float sx = 1f - (float) br * 0.007f;
        float sy = 1f + (float) br * 0.014f;

        switch (state) {
            case IDLE: {
                rot += (float) (Math.sin(t * 0.47) * 1.1);
                // 随机小动作：间隔随机、种类随机、方向随机，包络缓入缓出
                if (gesture < 0 && t > nextGestureAt) {
                    gesture = rnd.nextInt(5);
                    gestureStart = t;
                    gestureDur = 2.6 + rnd.nextDouble() * 1.6;
                    gestureDir = rnd.nextBoolean() ? 1f : -1f;
                }
                if (gesture >= 0) {
                    double gp = (t - gestureStart) / gestureDur;
                    if (gp >= 1) { gesture = -1; gestureEnv = 0; gestureKind = -1; nextGestureAt = t + 8 + rnd.nextDouble() * 7; }
                    else {
                        double env = Math.sin(smoother(gp) * Math.PI); // 0→1→0 全程柔和
                        gestureEnv = env; gestureKind = gesture;
                        switch (gesture) {
                            case 0: rot += gestureDir * 5.5f * (float) env; tx += gestureDir * W * 0.02f * (float) env; break; // 歪头看一边
                            case 1: ty -= H * 0.035f * (float) (env * env); sy += 0.02f * (float) env; break;                  // 小跳
                            case 2: sy += 0.045f * (float) env; sx -= 0.02f * (float) env; ty -= H * 0.012f * (float) env; break; // 伸懒腰
                            case 3: ty += H * 0.016f * (float) (Math.sin(gp * Math.PI * 4) * env); break;                       // 点两下头
                            default: rot += gestureDir * (4f + (float) Math.sin(t * 9) * 2.2f) * (float) env; ty -= H * 0.015f * (float) env; break; // 挥手感
                        }
                    }
                }
                break;
            }
            case LISTENING: {
                rot += 3.6f + (float) (Math.sin(t * 0.9 + 0.8) * 1.2);       // 侧头倾听
                double nod = Math.pow(Math.max(0, Math.sin(t * 1.9 + 0.4)), 2); // 点头有停顿感
                ty += (float) (nod * H * 0.011);
                break;
            }
            case WORKING:
            case THINKING: {
                rot += -2.6f + (float) (Math.sin(t * 0.62 + 2.0) * 1.4);    // 歪头思考
                tx += (float) (Math.sin(t * 0.53) * W * 0.01);
                ty += (float) (Math.sin(t * 1.15 + 1.0) * H * 0.005);
                // 打字律动：双手交替敲键盘的细碎上下 + 头跟着轻点（不机械等幅）
                double typeAmp = 0.6 + 0.4 * Math.sin(t * 2.3 + 1.0);
                ty += (float) (Math.abs(Math.sin(t * 5.8)) * H * 0.003 * typeAmp);
                rot += (float) (Math.sin(t * 2.9) * 0.35 * typeAmp);
                break;
            }
            case TALKING: {
                // 音节包络：互质频率叠加 + 外部语音脉冲，强弱随说话走，不机械等幅
                double syl = 0.45 + 0.55 * Math.abs(Math.sin(t * 5.1) * 0.6 + Math.sin(t * 8.3 + 1.7) * 0.4);
                double amp = Math.max(voiceLevel, syl * 0.55);
                ty -= (float) (amp * H * 0.018);
                rot += (float) (Math.sin(t * 1.63 + 0.7) * 2.4 + Math.sin(t * 3.9) * amp * 1.2);
                sy += (float) (Math.sin(t * 7.7) * 0.008 * (0.4 + amp));
                sx -= (float) (Math.sin(t * 7.7) * 0.004 * (0.4 + amp));
                break;
            }
            case HAPPY: {
                double decay = Math.exp(-e * 1.6);                            // 蹦跳自然衰减
                double hop = Math.pow(Math.abs(Math.sin(e * 5.2)), 1.4);     // 落地有压扁感
                ty -= (float) (hop * H * 0.06 * decay);
                rot += (float) (Math.sin(e * 5.2 + 0.6) * 4.5 * decay);
                sy += (float) (Math.sin(e * 10.4) * 0.025 * decay);
                break;
            }
            case WAVE: {
                rot += 2.2f + (float)(Math.sin(e*6.28)*1.6); // 挥手时身体跟着轻轻晃
                ty -= H*0.012f*(float)Math.abs(Math.sin(e*3.14));
                break;
            }
            case SLEEPY: {
                rot += 3.4f + (float) (Math.sin(t * 0.71) * 2.0);            // 打盹点头
                ty += H * 0.008f + (float) (Math.pow(Math.max(0, Math.sin(t * 1.42)), 2) * H * 0.008);
                break;
            }
        }
        // ---- v0.7.18 逐帧姿态（帧表采样）+ 随机小动作/眨眼/语音包络叠加 ----
        // 真图网格形变，静止恒等=原图；眼睛/嘴/胳膊/腿/手独立，圆圈背景不动。
        Pose pose = samplePose(state, state==State.HAPPY||state==State.WAVE ? e : t);
        if (t > nextBlinkAt) { blinkStart = t; nextBlinkAt = t + 3.8 + rnd.nextDouble() * 3.4; }
        double blinkP = (t - blinkStart) / 0.22;
        float blinkNow = (blinkP >= 0 && blinkP < 1) ? (float) Math.sin(blinkP * Math.PI) : 0f;
        img.blink = Math.max(blinkNow, 1f - pose.eyeOpen); // 帧表眼开合（半闭眼/弯眼基础）
        img.eyeCurve = pose.eyeCurve;                       // 弯眼弧度（开心/挥手）
        img.mouth = state == State.TALKING
            ? Math.max(pose.mouth, voiceLevel)              // 说话：帧表音节包络与真实语音取大
            : pose.mouth;
        img.lookX = pose.lookX + (gestureKind == 0 ? gestureDir * (float) gestureEnv * 0.6f : 0);
        img.lookY = pose.lookY;
        img.armL = pose.armL; img.armR = pose.armR;         // 左右臂肩角独立
        img.liftL = pose.liftL; img.liftR = pose.liftR;     // 举手/托腮抬臂
        if (gestureKind == 2) { img.liftL = Math.max(img.liftL,(float)gestureEnv*0.7f); // 伸懒腰双臂上举
                                img.liftR = Math.max(img.liftR,(float)gestureEnv*0.7f); }
        img.wave = Math.max(pose.wave, (gestureKind == 4) ? (float) gestureEnv : 0f);
        img.waveSwing = (float) Math.sin((state==State.WAVE?e:t) * 5.2);
        img.legL = pose.legL; img.legR = pose.legR;         // 双腿/后爪独立抬脚
        img.earL = pose.earL; img.earR = pose.earR;         // 小猫双耳独立
        img.tail = pose.tail; img.tailLift = pose.tailLift; // 小猫尾巴摆动/抬起
        img.headTilt = pose.headTilt + (float)(Math.sin(t * 0.83 + 1.3) * 0.18);
        // 帧表呼吸/蹦跳/压扁叠加到身体变换（与状态机整图变换衔接）
        ty += (float)(pose.headNod * H * 0.008 - pose.hop * H * 0.035 * (state==State.HAPPY?Math.exp(-e*1.2):1));
        sy += pose.squash * 0.03f + pose.breath * 0.006f;
        sx -= pose.squash * 0.018f;
        // 真逐帧播放：按状态选精灵图、按帧率切16帧；圆圈背景不动、整图不再摇晃扭曲
        if (img.spriteMode) {
            // v0.7.57 所有状态与 Muse 一致：待机怡然久停、聆听侧头、思考托腮、工作在电脑上从容打字、
            // 说话嘴型舒缓、开心挥手不急、困倦慢眨。序列含停顿帧与往返，不再等速轮播显得着急。
            Bitmap sheet; int[] seq; double hold;
            // v0.7.57 流畅版：帧间隔缩短+帧间交叉淡化+连续微动，怡然但不卡顿呆板（旧版0.78秒一帧=幻灯片）
            boolean lav="lavender".equals(skinKind);
            switch(state){
                case TALKING: sheet=lav?frTalkLav:frTalk; hold=0.20-0.11*Math.min(1f,voiceLevel); // 嘴型跟音量：声音越大帧越快、张合越明显
                    seq=new int[]{0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,14,12,10,8,6,4,2}; break;
                case HAPPY: case WAVE: sheet=lav?frWaveLav:frWave; hold=0.20;
                    seq=new int[]{0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,14,12,10,8,6,4,2,0}; break;
                case THINKING: sheet=lav?(frThinkLav!=null?frThinkLav:frThinkWorkLav):frThink; hold=0.30; // 工作状态与 Muse 一致：戴白色毛绒耳机在电脑前打字（思考同属工作中）
                    seq=new int[]{0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,14,13,12,11,10,9,8,7,6,5,4,3,2,1}; break;
                case WORKING: sheet=lav?(frWorkLav!=null?frWorkLav:frThinkWorkLav):frWork; hold=0.22;
                    seq=new int[]{0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,14,13,12,11,10,9,8,7,6,5,4,3,2,1}; break;
                case SLEEPY: sheet=lav?frIdleLav:frIdle; hold=0.60;
                    seq=new int[]{12,12,13,14,15,15,14,13,12,12}; break;
                case LISTENING: sheet=lav?frIdleLav:frIdle; hold=0.38;
                    seq=new int[]{0,1,2,3,3,2,1,0,4,0,5,6,7,7,6,5,0}; break;
                default: sheet=lav?frIdleLav:frIdle; hold=0.42;
                    seq=new int[]{0,0,1,2,3,3,2,1,0,0,4,0,5,6,7,7,6,5,0,8,9,10,11,11,10,9,8,0}; break;
            }
            img.spriteSheet = sheet;
            img.headphones = false; // 耳机烘焙在精灵图里，不再外画
            if (animate) {
                double pos=e/hold; long idx=(long)Math.floor(pos); double frac=pos-idx;
                int cur=(int)((idx%seq.length+seq.length)%seq.length);
                img.frameIdx=seq[cur]; img.frameIdxNext=seq[(cur+1)%seq.length];
                // 后45%时间平滑淡入下一帧（smoothstep），动作连成一片
                double bp=Math.max(0,Math.min(1,(frac-0.55)/0.45));
                img.frameBlend=(float)(bp*bp*(3-2*bp));
            } else { img.frameIdx=0; img.frameIdxNext=0; img.frameBlend=0f; }
            // 连续微动：呼吸起伏+轻晃+点头，帧与帧之间也不静止呆板
            double mt=t;
            switch(state){
                case WORKING: case THINKING: // 从容打字：轻点头+呼吸
                    img.microRot=(float)(Math.sin(mt*1.9)*0.35);
                    img.microTy=(float)(Math.sin(mt*3.8)*H*0.0022+Math.sin(mt*1.57)*H*0.002);
                    img.microTx=0f; img.microScale=1f+(float)(Math.sin(mt*1.57)*0.004); break;
                case TALKING:
                    img.microRot=(float)(Math.sin(mt*2.2)*0.55);
                    img.microTy=(float)(Math.abs(Math.sin(mt*4.4))*H*0.003);
                    img.microTx=(float)(Math.sin(mt*1.1)*W*0.002); img.microScale=1f+(float)(Math.sin(mt*2.2)*0.005); break;
                case HAPPY: case WAVE:
                    img.microRot=(float)(Math.sin(mt*2.6)*0.8);
                    img.microTy=(float)(-Math.abs(Math.sin(mt*3.4))*H*0.006);
                    img.microTx=0f; img.microScale=1f+(float)(Math.sin(mt*3.4)*0.006); break;
                case LISTENING: // 侧头聆听，微微跟随
                    img.microRot=1.1f+(float)(Math.sin(mt*1.3)*0.45);
                    img.microTy=(float)(Math.sin(mt*1.57)*H*0.0025);
                    img.microTx=0f; img.microScale=1f+(float)(Math.sin(mt*1.57)*0.004); break;
                case SLEEPY:
                    img.microRot=1.6f+(float)(Math.sin(mt*0.8)*0.7);
                    img.microTy=(float)(Math.pow(Math.max(0,Math.sin(mt*0.8)),2)*H*0.004);
                    img.microTx=0f; img.microScale=1f+(float)(Math.sin(mt*1.05)*0.005); break;
                default: // IDLE 怡然自得：慢呼吸、轻晃、偶尔重心转移
                    img.microRot=(float)(Math.sin(mt*0.85)*0.55);
                    img.microTy=(float)(Math.sin(mt*1.57)*H*0.003);
                    img.microTx=(float)(Math.sin(mt*0.42)*W*0.003);
                    img.microScale=1f+(float)(Math.sin(mt*1.57)*0.006); break;
            }
            rot=0; tx=0; ty=0; sx=1f; sy=1f; // 背景圆圈与画布不动，只有帧内形象动
        }
        img.invalidate();
        // 工作圆圈平滑进出：THINKING/WORKING 淡入工作态（同一形象），闲时淡出恢复全身无道具
        boolean showWork = !img.spriteMode && (state == State.THINKING || state == State.WORKING)
            && skinBmp(false) != null;
        workMix = approach(workMix, showWork ? 1f : 0f, dt, 5.5);
        if (workMix < 0.01f) workMix = showWork ? workMix : 0f;
        workImg.setVisibility(workMix > 0.01f ? VISIBLE : GONE);
        workImg.setAlpha(workMix);
        img.setAlpha(1f - workMix);
        Pose workPose = samplePose(State.WORKING, t); // 工作帧表：看屏幕/点头/双手交替
        workImg.blink = img.blink; workImg.eyeCurve = 0f; workImg.mouth = workPose.mouth;
        workImg.lookX = workPose.lookX; workImg.lookY = workPose.lookY; // 眼睛看屏幕/键盘
        workImg.headTilt = workPose.headTilt + workPose.headNod * 0.4f;
        workImg.earL = workPose.earL; workImg.earR = workPose.earR;
        workImg.tail = workPose.tail; workImg.tailLift = workPose.tailLift;
        workImg.armL = workPose.armL; workImg.armR = workPose.armR;
        workImg.liftL = workPose.liftL; workImg.liftR = workPose.liftR;
        workImg.legL = workPose.legL; workImg.legR = workPose.legR;
        workImg.typing = showWork ? (float) (0.65 + 0.35 * Math.sin(t * 2.3 + 1.0)) : 0f;
        workImg.typingPhase = t * 5.8;
        workImg.invalidate();
        // 姿态平滑衔接：状态切换/小动作起落都不跳变；位移比旋转稍慢，带跟随感
        curRot = approach(curRot, rot, dt, 7);
        curTx = approach(curTx, tx, dt, 5.5);
        curTy = approach(curTy, ty, dt, 9);
        curSx = approach(curSx, sx, dt, 8);
        curSy = approach(curSy, sy, dt, 8);
        img.setPivotX(W / 2f); img.setPivotY(H * 0.92f);
        img.setRotation(curRot);
        img.setTranslationX(curTx); img.setTranslationY(curTy);
        img.setScaleX(curSx * (2f - pokeScale > 1.12f ? 1.12f : 2f - pokeScale));
        img.setScaleY(curSy * pokeScale);
        float pop = 0.92f + 0.08f * workMix; // 进工作圆圈轻轻放大落位
        workImg.setPivotX(W / 2f); workImg.setPivotY(H * 0.92f);
        workImg.setRotation(curRot);
        workImg.setTranslationX(curTx); workImg.setTranslationY(curTy);
        workImg.setScaleX(curSx * pop); workImg.setScaleY(curSy * pop);
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        LIVE_VIEWS.add(this);
        applySkin(); // 重新上屏时对齐最新形象选择
        handler.removeCallbacks(tick); handler.post(tick);
    }
    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        LIVE_VIEWS.remove(this);
        super.onDetachedFromWindow();
    }

    /**
     * 真图切片分层：把真实小白图切成网格，只扭曲网格顶点驱动眼睛/嘴巴/胳膊/手/腿。
     * 绝不手绘重绘；所有参数为 0 时网格恒等，拼回原图一模一样。
     */
    static class MeshImageView extends View {
        private Bitmap bmp; private boolean crop = false;
        float blink = 0, eyeCurve = 0, mouth = 0, lookX = 0, lookY = 0;
        float armL = 0, armR = 0, liftL = 0, liftR = 0, wave = 0, waveSwing = 0, legL = 0, legR = 0, headTilt = 0;
        float earL = 0, earR = 0, tail = 0, tailLift = 0; // v0.7.19 小猫耳/尾
        boolean workingImg = false, catMode = false, pangMode = false;
        boolean spriteMode=false; Bitmap spriteSheet=null; int frameIdx=0; int frameIdxNext=0; float frameBlend=0f;
        float microRot=0f, microTx=0f, microTy=0f, microScale=1f; boolean headphones=false; float typing = 0; double typingPhase = 0;
        private static final int COLS = 26, ROWS = 34;
        private final float[] verts = new float[(COLS + 1) * (ROWS + 1) * 2];
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        MeshImageView(Context c) { super(c); }
        void setImageBitmap(Bitmap b) { bmp = b; invalidate(); }
        boolean hasImage() { return bmp != null; }
        void setCrop(boolean c) { crop = c; invalidate(); }
        private static double gauss(double x, double y, double cx, double cy, double rx, double ry) {
            double dx = (x - cx) / rx, dy = (y - cy) / ry;
            return Math.exp(-(dx * dx + dy * dy));
        }
        private static double smoothBand(double x, double a, double b) { // a→b 平滑 0→1
            double v = Math.max(0, Math.min(1, (x - a) / (b - a)));
            return v * v * (3 - 2 * v);
        }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            if (spriteMode && spriteSheet != null) { // 真逐帧+帧间交叉淡化+连续微动：流畅不卡顿、不一帧一跳
                float vw=getWidth(), vh=getHeight();
                int cw=spriteSheet.getWidth()/4, ch=spriteSheet.getHeight()/4;
                // v0.7.57 大圆头像：形象放大占满圆圈（与 Muse 一致），底部由圆圈裁切、名字胶囊压住
                float scale=(crop?Math.max(vw/cw, vh/ch)*1.22f:Math.min(vw/cw, vh/ch)*1.06f);
                float dw=cw*scale, dh=ch*scale;
                android.graphics.RectF dst=new android.graphics.RectF((vw-dw)/2f,(vh-dh)/2f,(vw+dw)/2f,(vh+dh)/2f);
                canvas.save();
                // 连续微动（呼吸/轻晃/点头）：只动形象，圆圈背景不动；幅度小、怡然自得
                canvas.translate(vw/2f+microTx, vh*0.92f+microTy);
                canvas.rotate(microRot);
                canvas.scale(microScale, microScale);
                canvas.translate(-vw/2f, -vh*0.92f);
                int fx=(frameIdx%4)*cw, fy=(frameIdx/4)*ch;
                paint.setAlpha(255);
                canvas.drawBitmap(spriteSheet, new android.graphics.Rect(fx,fy,fx+cw,fy+ch), dst, paint);
                if (frameBlend>0.01f && frameIdxNext!=frameIdx) { // 下一帧淡入，与当前帧融合成连续动作
                    int nx=(frameIdxNext%4)*cw, ny=(frameIdxNext/4)*ch;
                    paint.setAlpha((int)(255*Math.min(1f,frameBlend)));
                    canvas.drawBitmap(spriteSheet, new android.graphics.Rect(nx,ny,nx+cw,ny+ch), dst, paint);
                    paint.setAlpha(255);
                }
                canvas.restore();
                // 工作耳机已烘焙进 frames_work 精灵图（白色毛绒耳罩贴合头部），不再程序画灰耳机
                return;
            }
            if (bmp == null) return;
            float vw = getWidth(), vh = getHeight();
            float bw = bmp.getWidth(), bh = bmp.getHeight();
            float scale = crop ? Math.max(vw / bw, vh / bh) : Math.min(vw / bw, vh / bh);
            float dw = bw * scale, dh = bh * scale;
            float ox = (vw - dw) / 2f, oy = (vh - dh) / 2f;
            if (workingImg && !catMode && !pangMode) { // 原小白工作专图：戴耳机抱电脑，只动眼/嘴/双手打字
                int j = 0;
                for (int r = 0; r <= ROWS; r++) for (int c = 0; c <= COLS; c++) {
                    double x = (double) c / COLS, y = (double) r / ROWS;
                    double dx = 0, dy = 0;
                    dx += headTilt * smoothBand(0.62 - y, 0, 0.35) * 0.008; // 头轻歪
                    for (int sIdx = 0; sIdx < 2; sIdx++) { // 眨眼+看屏幕
                        double ex = sIdx == 0 ? 0.475 : 0.625;
                        double g = gauss(x, y, ex, 0.525, 0.045, 0.04);
                        dy += (0.525 - y) * blink * 0.85 * g;
                        dx += lookX * 0.006 * g; dy += lookY * 0.005 * g;
                    }
                    double gm = gauss(x, y, 0.555, 0.565, 0.05, 0.03); // 嘴巴微动
                    dy += mouth * 0.006 * gm;
                    // 双手打字：左爪/右爪交替上下敲，带一点左右挪
                    double pawL = gauss(x, y, 0.42, 0.93, 0.13, 0.09);
                    double pawR = gauss(x, y, 0.64, 0.82, 0.10, 0.13);
                    dy -= Math.max(0, Math.sin(typingPhase)) * 0.014 * typing * pawL;
                    dy -= Math.max(0, Math.sin(typingPhase + Math.PI)) * 0.012 * typing * pawR;
                    dx += Math.sin(typingPhase * 0.5) * 0.006 * typing * pawL;
                    dx += Math.cos(typingPhase * 0.5 + 1.2) * 0.005 * typing * pawR;
                    verts[j++] = ox + (float) ((x + dx) * dw);
                    verts[j++] = oy + (float) ((y + dy) * dh);
                }
                canvas.drawBitmapMesh(bmp, COLS, ROWS, verts, 0, null, 0, paint);
                return;
            }
            if (catMode) { // v0.7.19 小猫真图网格：眼/嘴/耳/前爪/后爪/尾独立，圆圈背景不动
                // 特征点（归一化，实测图）：全身 xiaocat.png / 通话头图 xiaocat_call.png
                double eyeLX = crop ? 0.353 : 0.272, eyeRX = crop ? 0.603 : 0.473;
                double cEyeY = crop ? 0.456 : 0.307, cMouthX = crop ? 0.480 : 0.374, cMouthY = crop ? 0.598 : 0.407;
                double earLX = crop ? 0.230 : 0.173, earRX = crop ? 0.740 : 0.584, earY = crop ? 0.211 : 0.135;
                double chinY = crop ? 0.72 : 0.50;
                int ci = 0;
                for (int r = 0; r <= ROWS; r++) for (int c = 0; c <= COLS; c++) {
                    double x = (double) c / COLS, y = (double) r / ROWS;
                    double dx = 0, dy = 0;
                    double headW = smoothBand(chinY - y, 0, 0.3);
                    dx += headTilt * headW * 0.012; // 头倾斜（耳随头走）
                    // 双耳独立：竖起上提外展 / 耷拉下垂内收 / 抖动
                    double gEL = gauss(x, y, earLX, earY, 0.085, 0.11);
                    double gER = gauss(x, y, earRX, earY, 0.085, 0.11);
                    dy -= earL * 0.014 * gEL; dx -= earL * 0.008 * gEL;
                    dy -= earR * 0.014 * gER; dx += earR * 0.008 * gER;
                    // 眼睛：眨眼/弯眼/眼神跟随
                    double[] exs = {eyeLX, eyeRX};
                    for (int sIdx = 0; sIdx < 2; sIdx++) {
                        double ex = exs[sIdx];
                        double g = gauss(x, y, ex, cEyeY, 0.05, 0.042);
                        dy += (cEyeY - y) * blink * 0.85 * g;
                        double arc = Math.max(0, 1 - Math.pow((x - ex) / 0.05, 2));
                        dy -= eyeCurve * 0.010 * g * arc;
                        dx += lookX * 0.008 * g; dy += lookY * 0.006 * g;
                    }
                    // 嘴巴（鼻下小嘴）：说话张合/微笑
                    double gm = gauss(x, y, cMouthX, cMouthY, 0.06, 0.035);
                    dy += mouth * 0.011 * gm * (y >= cMouthY ? 1 : 0.25);
                    dx += (x - cMouthX) * mouth * 0.10 * gm;
                    if (!crop) {
                        // 前爪独立：arm/lift/wave 映射为抬爪（说话交替/举爪/挥爪/打字）
                        double pawLiftL = Math.max(0, Math.min(1.2, liftL + Math.max(0, armL) * 0.32));
                        double pawLiftR = Math.max(0, Math.min(1.2, liftR + Math.max(0, armR) * 0.32 + wave * 0.55));
                        double gPL = gauss(x, y, 0.232, 0.945, 0.085, 0.07);
                        double gPR = gauss(x, y, 0.477, 0.945, 0.085, 0.07);
                        double colL = gauss(x, y, 0.232, 0.82, 0.07, 0.16);
                        double colR = gauss(x, y, 0.477, 0.82, 0.07, 0.16);
                        dy -= pawLiftL * (0.052 * gPL + 0.026 * colL);
                        dy -= pawLiftR * (0.052 * gPR + 0.026 * colR);
                        dx -= pawLiftL * 0.008 * gPL; dx += pawLiftR * 0.008 * gPR;
                        if (wave > 0) dx += wave * waveSwing * 0.022 * gPR; // 挥爪左右摆
                        if (typing > 0) { // 工作打字：双前爪交替敲
                            dy -= Math.max(0, Math.sin(typingPhase)) * 0.013 * typing * gPL;
                            dy -= Math.max(0, Math.sin(typingPhase + Math.PI)) * 0.013 * typing * gPR;
                        }
                        // 后爪独立抬脚
                        dy -= legL * 0.015 * gauss(x, y, 0.359, 0.941, 0.08, 0.07);
                        dy -= legR * 0.015 * gauss(x, y, 0.627, 0.941, 0.08, 0.07);
                        // 尾巴：绕尾根摆动+抬起/低垂（尾在画面右侧）
                        double gT = gauss(x, y, 0.856, 0.835, 0.17, 0.14);
                        dx += tail * 0.030 * gT * Math.max(0, x - 0.68);
                        dy -= tailLift * 0.020 * gT;
                        dx += tail * 0.010 * gT;
                    }
                    verts[ci++] = ox + (float) ((x + dx) * dw);
                    verts[ci++] = oy + (float) ((y + dy) * dh);
                }
                canvas.drawBitmapMesh(bmp, COLS, ROWS, verts, 0, null, 0, paint);
                return;
            }
            // 特征点（归一化，实测图）：全身图 / 通话半身图。
            // 小胖 xiaopang.png 眼(0.389/0.610,0.239) 嘴(0.507,0.280)；
            // 小胖通话 xiaopang_call.png 眼(0.356/0.642,0.391) 嘴(0.509,0.453)。
            double eyeY = pangMode ? (crop ? 0.391 : 0.239) : (crop ? 0.36 : 0.226);
            double mouthY = pangMode ? (crop ? 0.453 : 0.280) : (crop ? 0.42 : 0.267);
            double mouthX = pangMode ? (crop ? 0.509 : 0.507) : 0.5;
            double eyeLX = pangMode ? (crop ? 0.356 : 0.389) : 0.372;
            double eyeRX = pangMode ? (crop ? 0.642 : 0.610) : 0.628;
            double shoulderY = pangMode ? (crop ? 0.69 : 0.44) : (crop ? 0.62 : 0.47);
            double armEdgeL = pangMode ? (crop ? 0.16 : 0.24) : 0.20;
            double armEdgeR = pangMode ? (crop ? 0.84 : 0.76) : 0.80;
            double neckY = pangMode ? (crop ? 0.62 : 0.42) : 0.44;
            int i = 0;
            for (int r = 0; r <= ROWS; r++) {
                for (int c = 0; c <= COLS; c++) {
                    double x = (double) c / COLS, y = (double) r / ROWS;
                    double dx = 0, dy = 0;
                    // 头部倾斜：越靠头顶位移越大，脖子处为0
                    double headW = smoothBand(neckY - y, 0, 0.3) * (crop ? 0.7 : 1);
                    dx += headTilt * headW * 0.012;
                    // 眼睛：眨眼纵向压扁 + 眼神跟随
                    for (int sIdx = 0; sIdx < 2; sIdx++) {
                        double ex = sIdx == 0 ? eyeLX : eyeRX;
                        double g = gauss(x, y, ex, eyeY, 0.055, 0.045);
                        dy += (eyeY - y) * blink * 0.85 * g;
                        // 弯眼：眼区中部上提成弧（开心眼），两端不动
                        double arc = Math.max(0, 1 - Math.pow((x - ex) / 0.055, 2));
                        dy -= eyeCurve * 0.010 * g * arc;
                        dx += lookX * 0.008 * g; dy += lookY * 0.006 * g;
                    }
                    // 嘴巴：说话张合（下唇下拉）/开心微笑上提两角
                    double gm = gauss(x, y, mouthX, mouthY, 0.07, 0.04);
                    dy += mouth * 0.012 * gm * (y >= mouthY ? 1 : 0.25);
                    dx += (x - mouthX) * mouth * 0.10 * gm;
                    // 胳膊+手：肩部为轴摆动，越靠手摆幅越大；挥手时右臂整体抬起
                    double armMaskL = smoothBand(armEdgeL - x, 0, 0.10) * smoothBand(y - shoulderY, -0.05, 0.12);
                    double armMaskR = smoothBand(x - armEdgeR, 0, 0.10) * smoothBand(y - shoulderY, -0.05, 0.12);
                    double lever = Math.max(0, y - shoulderY);
                    dx += armL * lever * 0.10 * armMaskL;
                    dy -= Math.abs(armL) * lever * 0.03 * armMaskL;
                    dx += armR * lever * 0.10 * armMaskR;
                    dy -= Math.abs(armR) * lever * 0.03 * armMaskR;
                    if (liftL > 0) { // 左臂抬起（举手/伸懒腰）
                        double lift = liftL * armMaskL;
                        dy -= lift * lever * 0.8;
                        dx -= lift * 0.05;
                    }
                    if (liftR > 0) { // 右臂抬起（举手/托腮：向脸靠拢）
                        double lift = liftR * armMaskR;
                        dy -= lift * lever * 0.8;
                        dx -= lift * 0.045;
                    }
                    if (wave > 0) { // 右手举起左右摆
                        double lift = wave * armMaskR;
                        dy -= lift * lever * 0.85;
                        dx += lift * (0.06 + waveSwing * 0.035 * lever * 2.2);
                    }
                    if (typing > 0 && !crop) { // 工作打字：双手交替敲（小胖/原小白/程序形象通用）
                        double handW = smoothBand(y - 0.65, 0, 0.15);
                        dy -= Math.max(0, Math.sin(typingPhase)) * 0.012 * typing * armMaskL * handW;
                        dy -= Math.max(0, Math.sin(typingPhase + Math.PI)) * 0.012 * typing * armMaskR * handW;
                    }
                    // 腿+脚：交替抬脚，重心转移时轻抬
                    if (!crop) {
                        double legMaskL = gauss(x, y, pangMode ? 0.34 : 0.31, pangMode ? 0.95 : 0.93, 0.14, 0.09);
                        double legMaskR = gauss(x, y, pangMode ? 0.66 : 0.69, pangMode ? 0.95 : 0.93, 0.14, 0.09);
                        dy -= legL * 0.016 * legMaskL;
                        dy -= legR * 0.016 * legMaskR;
                        dx += legL * 0.006 * legMaskL;
                        dx -= legR * 0.006 * legMaskR;
                    }
                    verts[i++] = ox + (float) ((x + dx) * dw);
                    verts[i++] = oy + (float) ((y + dy) * dh);
                }
            }
            canvas.drawBitmapMesh(bmp, COLS, ROWS, verts, 0, null, 0, paint);
        }
    }
}
