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
 * 小白动态形象 v0.7.4 互动精细化像真人：微表情眼神嘴型手势头部重心呼吸眨眼节奏、说话律动、聆听反应、随机小动作、状态过渡全面细腻；原 v0.7.2 全面排查：每处出现（顶栏/通话/空状态/设置/侧边栏/惊喜/互联）统一同一套动作。
 * v0.7.2 修胳膊黏连：旧版胳膊整片平移且半程往肚子里挤、权重带到肚皮；现改胶囊权重只罩胳膊本身、
 * 绕肩关节真旋转、常驻微外摆留间隙，肚子不跟动；整体幅度收小不拉变形，像真人。原 v0.6.8：真实毛茸茸全身图样子绝对不变，按状态像真人来回变。
 * 闲时全身无道具、聆听侧头、说话张嘴手势、思考歪头、工作(THINKING)小圆圈戴耳机抱电脑打字、开心蹦跳；状态平滑交叉淡入。
 * 缓动曲线+姿态平滑衔接（状态切换不跳变）、呼吸/重心/点头相位错开且周期互质、
 * 随机小动作（歪头看/小跳/伸懒腰/点头/挥手感）、说话律动跟语音节奏（onRangeStart 脉冲）。
 * 全身用 assets/xiaobai.png，圆头像/通话用 assets/xiaobai_call.png（同一形象半身），
 * 不再分层手绘。动画只做整图变换：呼吸摇摆、点头、弹跳、挥手感倾斜、说话律动。
 * 所有出现处统一：聊天顶栏、通话大头像、今日惊喜、互联、空状态、侧边栏。
 * 互动：点戳压扁回弹+爱心/星光（不出文字），可拖动松手弹簧落位，长按回调。
 */
public class XiaobaiView extends FrameLayout {
    public enum State { IDLE, THINKING, TALKING, HAPPY, SLEEPY, LISTENING }
    public interface Listener { void onPoke(String phrase); void onLongPress(); }

    public static View avatarView(Context c, int sizeDp) {
        XiaobaiView v = new XiaobaiView(c);
        float d = c.getResources().getDisplayMetrics().density;
        v.setLayoutParams(new LayoutParams((int) (sizeDp * d), (int) (sizeDp * d)));
        v.setCircleAvatar(true);
        return v;
    }

    private static Bitmap fullBmp, callBmp, workBmp;
    private static Bitmap load(Context c, String name) {
        try (InputStream in = c.getAssets().open(name)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) { return null; }
    }

    private final MeshImageView img;
    private final MeshImageView workImg; // 工作状态：小圆圈戴耳机抱电脑（同一形象）
    private final View workBg; // 工作状态灰色小圆背景（像 Ning 顶栏工作态）
    private final View ningBg; // v0.7.7 顶栏浅灰圆背景（照 Ning：圆圈固定不动，只有小白动）
    private boolean ningStyle = false;
    private boolean callWhite = false; // v0.7.11 通话纯白无圆：无圆底/无灰圆/无工作图圆圈 // v0.7.7 顶栏比例照 Ning：全身占圆高约92%、圆宽约68%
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
    private int gesture = -1; private double gestureStart = 0, gestureDur = 1, nextGestureAt = 3 + Math.random() * 4;
    private float gestureDir = 1f;
    private double gestureEnv = 0; private int gestureKind = -1;
    private double nextBlinkAt = 2, blinkStart = -9, blinkDur = 0.24; private boolean doubleBlink = false;
    // v0.7.4 微表情/眼神：扫视(saccade)快跳+停留、微笑/脸颊、嘴型宽窄、弹簧次级运动
    private float gazeX = 0, gazeY = 0, gazeTX = 0, gazeTY = 0; private double nextGazeAt = 1;
    private float yawCur=0,yawVel=0,pitchCur=0,hipCur=0,aliveSeed=Math.random()*10>5?1:-1; private double nextImpulseAt=1.2,impulseStart=-9,impulseDur=1; private float impulseDir=1; private float smileCur = 0, velRot = 0, velTx = 0, velTy = 0, armVelL = 0, armVelR = 0, headVel = 0, headCur = 0;
    private double nextNodAt = 2, nodStart = -9; private float breathDepth = 1f;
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
        public void run() { step(); handler.postDelayed(this, 16); } // v0.7.9 约60fps
    };

    public XiaobaiView(Context c) {
        super(c);
        if (fullBmp == null) fullBmp = load(c, "xiaobai.png");
        if (callBmp == null) callBmp = load(c, "xiaobai_call.png");
        if (workBmp == null) workBmp = load(c, "xiaobai_working.png");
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
        ningBg = new View(c);
        android.graphics.drawable.GradientDrawable nbg = new android.graphics.drawable.GradientDrawable();
        nbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        nbg.setColor(0xFFF2F2F3); // Ning 顶栏同款浅灰圆底
        ningBg.setBackground(nbg);
        ningBg.setVisibility(GONE);
        LayoutParams nbp = new LayoutParams(-1, -1); nbp.gravity = Gravity.CENTER;
        addView(ningBg, nbp);
        img = new MeshImageView(c);
        img.setImageBitmap(fullBmp);
        img.setCrop(false);
        addView(img, new LayoutParams(-1, -1));
        workBg = new View(c);
        android.graphics.drawable.GradientDrawable wbg = new android.graphics.drawable.GradientDrawable();
        wbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        wbg.setColor(0xFFE8E9EB); // 灰色圆底
        workBg.setBackground(wbg);
        workBg.setAlpha(0f); workBg.setVisibility(GONE);
        LayoutParams wbp = new LayoutParams(-2, -2); wbp.gravity = Gravity.CENTER;
        addView(workBg, wbp);
        workImg = new MeshImageView(c);
        clipCircle(workImg); // 工作图裁成小圆，灰底+戴耳机抱电脑打字
        workImg.setImageBitmap(workBmp);
        workImg.setCrop(false);
        workImg.workingImg = true;
        workImg.setAlpha(0f);
        workImg.setVisibility(GONE);
        addView(workImg, new LayoutParams(-1, -1));
        badge = new TextView(c);
        badge.setTextSize(14); badge.setTextColor(0xFF8A8A8E);
        badge.setVisibility(GONE);
        LayoutParams bp = new LayoutParams(-2, -2);
        bp.gravity = Gravity.TOP | Gravity.END; bp.rightMargin = dp(6); bp.topMargin = dp(2);
        addView(badge, bp);
        setOnTouchListener(new OnTouchListener() {
            float downX, downY, viewX, viewY; long downAt; boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY();
                        viewX = getX(); viewY = getY(); downAt = System.currentTimeMillis();
                        moved = false; pokeTarget = 0.93f;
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
    /** v0.7.11 通话界面所有背景白色、不要圆圈：去掉圆底/描边环/灰色工作圆，形象直接站在白底上。 */
    public void setCallWhite(boolean on) {
        callWhite = on;
        if (on) {
            setBackground(null); setClipToOutline(false); setElevation(0);
            ring.setVisibility(GONE); ningBg.setVisibility(GONE);
            workBg.setVisibility(GONE); workImg.setVisibility(GONE);
            img.setCrop(true); // 通话半身图本身白底，与通话白背景融为一体
        }
    }
    /** v0.7.7 顶栏照 Ning 比例/背景：浅灰圆底固定，全身小白占圆高约92%、圆宽约68%，脚露在胶囊上方；样子不变只改占位比例。 */
    public void setNingStyle(boolean on) {
        ningStyle = on;
        ningBg.setVisibility(on ? VISIBLE : GONE);
        requestLayout();
    }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w == 0 || h == 0) return;
        if (circleAvatar && !callAvatar && !ningStyle) { // v0.7.15 侧栏头像：形象内缩居中，浅灰圆底整圈均匀露出，灰白协调
            int m = Math.round(Math.min(w, h) * 0.08f);
            LayoutParams lp = (LayoutParams) img.getLayoutParams();
            lp.leftMargin = m; lp.rightMargin = m; lp.topMargin = m; lp.bottomMargin = 0;
            img.setLayoutParams(lp);
            return;
        }
        if (!ningStyle) return;
        int d = Math.min(w, h);
        LayoutParams nbp = (LayoutParams) ningBg.getLayoutParams();
        nbp.width = d; nbp.height = d; nbp.gravity = Gravity.CENTER;
        ningBg.setLayoutParams(nbp);
        // 形象内缩到 Ning 占位：宽约圆的68%、高约圆的92%（原图等比不拉变形）
        int mx = Math.round((w - d * 0.68f) / 2f), my = Math.round((h - d * 0.92f) / 2f);
        for (View v : new View[]{img, workImg}) {
            LayoutParams lp = (LayoutParams) v.getLayoutParams();
            lp.leftMargin = mx; lp.rightMargin = mx; lp.topMargin = my; lp.bottomMargin = my;
            v.setLayoutParams(lp);
        }
    }
    /** 头像模式：圆圈底 + 圆形裁切，真实形象半身图。 */
    public void setCircleAvatar(boolean circle) {
        circleAvatar = circle;
        img.setImageBitmap(circle && callBmp != null ? callBmp : fullBmp);
        img.setCrop(circle);
        if (circle) {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            bg.setColor(0xFFF2F2F3); // v0.7.15 侧边栏头像灰白不协调整改：统一浅灰圆底整圆铺满，不再灰白月牙拼凑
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
            default: badge.setVisibility(GONE);
        }
    }
    public void poke() {
        lastInteract = System.currentTimeMillis();
        String phrase = PHRASES[rnd.nextInt(PHRASES.length)];
        badge.setTextSize(17); badge.setTextColor(0xFFF28BA8);
        badge.setText(rnd.nextBoolean() ? "♥" : "✦"); badge.setVisibility(VISIBLE);
        state = State.HAPPY; stateSince = System.currentTimeMillis();
        handler.postDelayed(new Runnable() { public void run() {
            if (state == State.HAPPY) { state = State.IDLE; updateBadge(); }
        } }, 1800);
        if (listener != null) listener.onPoke(phrase);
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
    /** 二阶弹簧：带速度的次级运动（头/手臂滞后回弹，像真人肌肉感），返回新位置，vel[0] 更新。 */
    private static float spring(float cur, float target, float[] vel, double dt, double stiff, double damp) {
        double acc = stiff * (target - cur) - damp * vel[0];
        vel[0] += (float) (acc * dt);
        return cur + vel[0] * (float) dt;
    }

    /** 整图变换动画：样子不变，只动起来；动作自然不生硬。 */
    private void step() {
        long now = System.currentTimeMillis();
        double dt = lastStepMs == 0 ? 0.033 : Math.min(0.1, (now - lastStepMs) / 1000.0);
        lastStepMs = now;
        if (state == State.IDLE && now - lastInteract > 90000) { state = State.SLEEPY; updateBadge(); }
        if (state == State.HAPPY && now - stateSince > 2000) { state = State.IDLE; updateBadge(); }
        boolean working = (state == State.THINKING || state == State.TALKING);
        ring.setVisibility(working && circleAvatar && !callWhite ? VISIBLE : GONE);
        double t = animate ? (now - startMs) / 1000.0 + seed : 0.6;
        double e = (now - stateSince) / 1000.0;
        // v0.7.6 背后圆圈背景固定不动，只有小白动：圆圈不缩放不脉冲
        ring.setScaleX(1f); ring.setScaleY(1f); ring.setAlpha(0.55f);
        int W = getWidth(), H = getHeight();
        if (W == 0 || H == 0) return;
        // 说话音量包络平滑衰减
        voiceLevel = Math.max(voicePulse, voiceLevel * (float) Math.exp(-dt * 7));
        voicePulse *= (float) Math.exp(-dt * 10);
        pokeScale = approach(pokeScale, pokeTarget, dt, pokeTarget < 1f ? 22 : 9); // 按下快、回弹带一点弹性感

        // 基础层（所有状态共享，衔接不断）：呼吸 + 重心，相位错开、周期互质
        breathDepth = approach(breathDepth, 0.82f + 0.35f * (float) (0.5 + 0.5 * Math.sin(t * 0.23 + seed)), dt, 0.4); double br = breath(t) * breathDepth * (gestureKind == 5 ? 1 + gestureEnv * 0.9 : 1); // 呼吸深浅缓变+叹气深呼吸
        float rot = (float) (Math.sin(t * 0.83 + 1.3) * 1.1 + Math.sin(t*0.37+seed)*0.4); // v0.7.13 动作收稳不傻晃 // v0.7.9 明显摇头晃脑像Ning            // 缓慢晃，周期~7.6s
        float tx = (float) (Math.sin(t * 0.83 + 0.55) * W * 0.008);      // 重心滞后于倾斜，像真人
        float ty = (float) (-br * H * 0.010 + Math.sin(t*1.7+seed)*H*0.004);
        float sx = 1f - (float) br * 0.010f;
        float sy = 1f + (float) br * 0.018f;

        switch (state) {
            case IDLE: {
                rot += (float) (Math.sin(t * 0.47) * 0.7);
                // 随机小动作：间隔随机、种类随机、方向随机，包络缓入缓出
                if (gesture < 0 && t > nextGestureAt) {
                    gesture = new int[]{0,3,4,4,7,8,8}[rnd.nextInt(7)]; // v0.7.15 抬胳膊挥手/指点更常出现像图 // v0.7.13 只留自然小动作，去掉难过/欢呼等夸张姿态 // v0.7.12 姿态库扩到12种：挥手/指点/看书/难过/欢呼等照图
                    gestureStart = t;
                    gestureDur = 1.4 + rnd.nextDouble() * 1.1;
                    gestureDir = rnd.nextBoolean() ? 1f : -1f;
                }
                if (gesture >= 0) {
                    double gp = (t - gestureStart) / gestureDur;
                    if (gp >= 1) { gesture = -1; gestureEnv = 0; gestureKind = -1; nextGestureAt = t + 6 + rnd.nextDouble() * 7; }
                    else {
                        double env = Math.sin(smoother(gp) * Math.PI); // 0→1→0 全程柔和
                        gestureEnv = env; gestureKind = gesture;
                        switch (gesture) {
                            case 0: rot += gestureDir * 3.2f * (float) env; tx += gestureDir * W * 0.012f * (float) env; break; // 歪头看一边
                            case 1: ty -= H * 0.022f * (float) (env * env); sy += 0.02f * (float) env; break;                  // 小跳
                            case 2: sy += 0.025f * (float) env; sx -= 0.011f * (float) env; ty -= H * 0.008f * (float) env; break; // 伸懒腰
                            case 3: ty += H * 0.016f * (float) (Math.sin(gp * Math.PI * 4) * env); break;                       // 点两下头
                            case 4: rot += gestureDir * (2.4f + (float) Math.sin(t * 9) * 1.3f) * (float) env; ty -= H * 0.015f * (float) env; break; // 挥手感
                            case 5: ty += H * 0.010f * (float) env; rot += gestureDir * 1.2f * (float) env; break; // 叹气：深呼吸+肩膀一沉
                            case 6: tx += gestureDir * W * 0.020f * (float) env; rot += gestureDir * 1.8f * (float) env; ty -= H * 0.006f * (float) (env * env); break; // 重心换脚站
                            case 7: rot += gestureDir * 2.0f * (float) env; ty += H * 0.008f * (float) (Math.sin(gp * Math.PI * 2) * env); break; // 歪头微笑
                            case 8: ty -= H*0.010f*(float)env; rot += gestureDir*1.6f*(float)env; break; // 指点讲解
                            case 9: ty += H*0.012f*(float)env; break; // 低头看书
                            case 10: ty += H*0.016f*(float)env; rot += gestureDir*1.0f*(float)env; break; // 难过抱胸
                            default: ty -= H*0.030f*(float)(env*env); break; // 双手欢呼蹦
                        }
                    }
                }
                break;
            }
            case LISTENING: {
                rot += 2.4f + (float) (Math.sin(t * 0.9 + 0.8) * 0.8);       // 侧头倾听
                if (t > nextNodAt) { nodStart = t; nextNodAt = t + 1.6 + rnd.nextDouble() * 2.4; } // 随机附和点头，不机械
                double nodP = (t - nodStart) / 0.55;
                double nod = nodP >= 0 && nodP < 1 ? Math.sin(nodP * Math.PI * 2) * Math.sin(nodP * Math.PI) : 0;
                ty += (float) (nod * H * 0.013); rot += (float) (nod * 0.7);
                break;
            }
            case THINKING: {
                rot += -1.8f + (float) (Math.sin(t * 0.62 + 2.0) * 0.9);    // 歪头思考
                tx += (float) (Math.sin(t * 0.53) * W * 0.01);
                ty += (float) (Math.sin(t * 1.15 + 1.0) * H * 0.005);
                // 打字律动：双手交替敲键盘的细碎上下 + 头跟着轻点（不机械等幅）
                double typeAmp = 0.6 + 0.4 * Math.sin(t * 2.3 + 1.0);
                ty += (float) (Math.abs(Math.sin(t * 10.5)) * H * 0.0045 * typeAmp);
                rot += (float) (Math.sin(t * 5.25) * 0.55 * typeAmp);
                break;
            }
            case TALKING: {
                // 音节包络：互质频率叠加 + 外部语音脉冲，强弱随说话走，不机械等幅
                double syl = 0.45 + 0.55 * Math.abs(Math.sin(t * 5.1) * 0.6 + Math.sin(t * 8.3 + 1.7) * 0.4);
                double amp = Math.max(voiceLevel, syl * 0.55);
                // v0.7.6 说话摇头晃脑像 Ning：头左右摇+随音节点头+重心跟随，幅度明显但不拉变形
                ty -= (float) (amp * H * 0.014);
                ty += (float) (Math.sin(t * 5.1) * amp * H * 0.006); // 随音节轻点头
                rot += (float) (Math.sin(t * 1.63 + 0.7) * 1.0 + Math.sin(t * 3.9) * amp * 0.5);
                tx += (float) (Math.sin(t * 1.63 + 0.2) * W * 0.014 * (0.5 + amp));
                sy += (float) (Math.sin(t * 7.7) * 0.008 * (0.4 + amp));
                sx -= (float) (Math.sin(t * 7.7) * 0.004 * (0.4 + amp));
                break;
            }
            case HAPPY: {
                double decay = Math.exp(-e * 1.6);                            // 蹦跳自然衰减
                double hop = Math.pow(Math.abs(Math.sin(e * 5.2)), 1.4);     // 落地有压扁感
                ty -= (float) (hop * H * 0.04 * decay);
                rot += (float) (Math.sin(e * 5.2 + 0.6) * 3.0 * decay);
                sy += (float) (Math.sin(e * 10.4) * 0.016 * decay);
                break;
            }
            case SLEEPY: {
                rot += 2.4f + (float) (Math.sin(t * 0.71) * 1.3);            // 打盹点头
                ty += H * 0.008f + (float) (Math.pow(Math.max(0, Math.sin(t * 1.42)), 2) * H * 0.008);
                break;
            }
        }
        // v0.7.9 有生命感：随机冲量小动作带预备-过冲-回稳，永不完全静止；转身/俯仰/髋部反摆
        if (t>nextImpulseAt){impulseStart=t;impulseDur=0.9+rnd.nextDouble()*0.9;impulseDir=rnd.nextBoolean()?1:-1;nextImpulseAt=t+5+rnd.nextDouble()*6;}
        double ip=(t-impulseStart)/impulseDur; double imp=ip>=0&&ip<1?Math.sin(ip*Math.PI*2.2)*Math.sin(ip*Math.PI):0;
        float yawT=(float)(Math.sin(t*0.53+seed)*0.22+Math.sin(t*1.31)*0.08+imp*impulseDir*0.25+(state==State.TALKING?Math.sin(t*1.63)*0.45:state==State.LISTENING?0.35:state==State.THINKING?-0.3:0));
        float[] yv={yawVel}; yawCur=spring(yawCur,yawT,yv,dt,26,7.5); yawVel=yv[0];
        pitchCur=approach(pitchCur,(float)(Math.sin(t*0.71+1)*0.35+(state==State.THINKING?0.55:state==State.LISTENING?-0.2:0)+imp*0.25),dt,5);
        hipCur=approach(hipCur,(float)(-Math.sin(t*0.83+0.55)*0.8-imp*impulseDir*0.5),dt,6);
        img.yaw=yawCur; img.pitch=pitchCur; img.hip=hipCur; img.belly=(float)br; img.alive=(float)imp;
        rot+=(float)(imp*impulseDir*0.7); tx+=(float)(imp*impulseDir*W*0.004);
        // ---- 切片分层动作（真图网格形变，静止恒等=原图）----
        if (t > nextBlinkAt) { blinkStart = t; blinkDur = state == State.SLEEPY ? 0.5 : 0.19 + rnd.nextDouble() * 0.09;
            doubleBlink = rnd.nextDouble() < 0.18; nextBlinkAt = t + (state == State.TALKING ? 1.6 : 2.2) + rnd.nextDouble() * 3.4; }
        double blinkP = (t - blinkStart) / blinkDur;
        // 眨眼不对称：闭得快、睁得慢；偶尔连眨两下，像真人
        java.util.function.DoubleUnaryOperator blinkCurve = pp -> pp < 0 || pp >= 1 ? 0 : (pp < 0.38 ? Math.sin(pp / 0.38 * Math.PI / 2) : Math.cos((pp - 0.38) / 0.62 * Math.PI / 2));
        img.blink = (float) Math.max(blinkCurve.applyAsDouble(blinkP), doubleBlink ? blinkCurve.applyAsDouble((t - blinkStart - blinkDur - 0.09) / blinkDur) * 0.9 : 0);
        if (state == State.HAPPY) img.blink = Math.max(img.blink, 0.55f); // 开心弯眼
        if (state == State.SLEEPY) img.blink = Math.max(img.blink, 0.8f);
        // 眼神扫视：目标随机、快跳过去再停留；聆听看对方、思考飘开、说话基本看对方
        if (t > nextGazeAt) { nextGazeAt = t + 0.7 + rnd.nextDouble() * 1.9;
            if (state == State.LISTENING || state == State.TALKING) { gazeTX = (float) (rnd.nextGaussian() * 0.16); gazeTY = (float) (rnd.nextGaussian() * 0.10); }
            else if (state == State.THINKING) { gazeTX = (rnd.nextBoolean() ? 1 : -1) * (0.45f + rnd.nextFloat() * 0.4f); gazeTY = -0.35f - rnd.nextFloat() * 0.3f; }
            else { gazeTX = (float) (rnd.nextGaussian() * 0.55); gazeTY = (float) (rnd.nextGaussian() * 0.28); } }
        gazeX = approach(gazeX, gazeTX, dt, 16); gazeY = approach(gazeY, gazeTY, dt, 16); // 扫视快
        img.lookX = gazeX + (gestureKind == 0 ? gestureDir * (float) gestureEnv * 0.7f : 0);
        img.lookY = gazeY + (state == State.THINKING ? -0.25f : 0);
        // 微表情：微笑/脸颊随状态缓变，点戳/开心笑意最浓，思考抿嘴
        float smileT = state == State.HAPPY ? 1f : state == State.TALKING ? 0.45f : state == State.LISTENING ? 0.4f
            : state == State.THINKING ? 0.05f : state == State.SLEEPY ? 0.15f : 0.3f + (gestureKind == 7 ? (float) gestureEnv * 0.5f : 0);
        smileCur = approach(smileCur, smileT, dt, 3.5);
        img.smile = smileCur; img.cheek = smileCur * 0.8f;
        // 嘴型：说话开合与宽窄反相（音节感），音量大张大、停顿合上；闲时微笑弧
        if (state == State.TALKING) {
            // v0.7.6 嘴巴明显自然张合跟声音同步：语音脉冲驱动为主，音节模拟兜底，
            // 张大时嘴变窄变圆、合上时变宽微笑，像真人说话（通话+聊天同一套）
            double syl = 0.5 + 0.5 * Math.sin(t * 9.3 + Math.sin(t * 3.1) * 1.6);
            double driven = voiceLevel > 0.08 ? Math.min(1, voiceLevel * 1.25) : syl * 0.75;
            double open = 0.12 + driven * 0.88;
            img.mouth = (float) Math.min(1, open);
            img.mouthW = (float) (0.75 - open * 0.55 + smileCur * 0.2);
        } else { img.mouth = state == State.HAPPY ? 0.4f : 0.05f + smileCur * 0.08f; img.mouthW = 0.4f + smileCur * 0.45f; }
        // 胳膊绕肩真旋转（弧度）：常驻微外摆与肚子留间隙，左右反相像真人走路/说话手势，绝不往肚子里挤
        float swing = (float) Math.sin(t * 1.15 + 0.9);
        float targetArmL = 0.05f + swing * 0.045f, targetArmR = -0.05f + swing * 0.045f; // v0.7.14 像Ning自然垂放微外摆（左正=向外、右负=向外），手不横扫肚子
        img.swingL=(float)Math.sin(t*1.9+0.9); img.swingR=(float)Math.sin(t*1.9+0.9+Math.PI);
        if (state == State.TALKING) { float ga=0.09f+voiceLevel*0.08f; targetArmL += (float) Math.sin(t * 3.4) * ga + voiceLevel*0.04f; targetArmR += (float) Math.sin(t * 3.4 + 2.4) * ga - voiceLevel*0.04f; } // v0.7.14 说话手势收自然像Ning，不大开大合
        if (state == State.LISTENING) { targetArmL += 0.02f; targetArmR -= 0.02f; }
        if (gestureKind == 2) { targetArmL += (float) gestureEnv * 0.13f; targetArmR -= (float) gestureEnv * 0.13f; } // 伸懒腰
        if (state == State.HAPPY) { targetArmL = 0.30f + (float) Math.sin(t * 10) * 0.03f; targetArmR = -0.30f - (float) Math.sin(t * 10) * 0.03f; }
        if (gestureKind == 4) targetArmR = targetArmR * (1 - (float) gestureEnv) + (-0.30f + (float) Math.sin(t * 9) * 0.06f) * (float) gestureEnv; // 挥手
        if (state == State.TALKING) { float emph = voiceLevel * 0.05f; targetArmL += emph; targetArmR -= emph; } // 重音手势
        // v0.7.12 身体部位灵活姿态（照大哥图：挥手/指点/看书/难过/生气/欢呼/工作打字），胳膊绕肩大角度独立动
        float pose=(float)gestureEnv;
        if(state==State.IDLE && pose>0){
            if(gestureKind==4){ targetArmR=targetArmR*(1-pose)+(-1.08f+(float)Math.sin(t*6)*0.12f)*pose; } // v0.7.15 举手挥手照图抬高过肩
            else if(gestureKind==8){ targetArmL=targetArmL*(1-pose)+(0.98f+(float)Math.sin(t*3)*0.05f)*pose; targetArmR=targetArmR*(1-pose)+(0.10f)*pose; } // 指点讲解：一手向外指、一手自然垂放
            else if(gestureKind==9){ targetArmL=targetArmL*(1-pose)-0.35f*pose; targetArmR=targetArmR*(1-pose)+0.35f*pose; } // 双手捧书：向内收（左负右正=向内）
            else if(gestureKind==10){ targetArmL=targetArmL*(1-pose)-0.55f*pose; targetArmR=targetArmR*(1-pose)+0.55f*pose; } // 难过双手抱胸：向内收
            else if(gestureKind==11){ targetArmL=targetArmL*(1-pose)+(1.38f+(float)Math.sin(t*9)*0.12f)*pose; targetArmR=targetArmR*(1-pose)+(-1.38f-(float)Math.sin(t*9+1)*0.12f)*pose; } // v0.7.15 双手欢呼照图举高 // 双手欢呼：向外举高封顶不露腰
            else if(gestureKind==2){ targetArmL+=(float)gestureEnv*0.70f; targetArmR-=(float)gestureEnv*0.70f; } // 伸懒腰举手
        }
        if(state==State.HAPPY){ targetArmL=0.98f+(float)Math.sin(t*6)*0.08f; targetArmR=-0.98f-(float)Math.sin(t*6)*0.08f; } // v0.7.15 开心双手照图抬高
        img.emotion = state==State.HAPPY?1f:(state==State.IDLE&&gestureKind==10)?-(float)gestureEnv:(state==State.IDLE&&gestureKind==11)?(float)gestureEnv:state==State.TALKING?0.35f:0f;
        if(img.emotion<-0.3f){ img.smile=-0.6f; img.mouth=0.02f; } // 难过嘴角下弯
        if(img.emotion>0.6f){ img.mouth=Math.max(img.mouth,0.75f); img.mouthW=0.85f; } // 开心张嘴笑
        float[] avL = {armVelL}, avR = {armVelR};
        img.armL = spring(img.armL, targetArmL, avL, dt, 26, 8); armVelL = avL[0]; // v0.7.14 弹簧放慢放柔像Ning，手臂滞后回弹不抽动
        img.armR = spring(img.armR, targetArmR, avR, dt, 26, 8); armVelR = avR[0];
        double stepPh = state == State.HAPPY ? Math.sin(e * 5.2) : Math.sin(t * 0.83 + 0.55);
        img.legL = (float) Math.max(0, stepPh) * (state == State.HAPPY ? 0.5f : 0.18f); // v0.7.12 腿脚交替更明显
        img.legR = (float) Math.max(0, -stepPh) * (state == State.HAPPY ? 0.5f : 0.18f);
        float headT = (float) (Math.sin(t * 0.83 + 1.3) * 0.28 + Math.sin(t * 0.31 + seed) * 0.14 + (state == State.LISTENING ? 0.7 : state == State.THINKING ? -0.8 : state == State.TALKING ? Math.sin(t * 1.63) * 0.55 + Math.sin(t * 3.9) * voiceLevel * 0.3 : 0));
        float[] hv = {headVel}; headCur = spring(headCur, headT, hv, dt, 30, 8.5); headVel = hv[0]; img.headTilt = headCur*0.9f; img.headYaw=yawCur*0.8f+gazeX*0.35f;
        img.invalidate();
        // 工作圆圈平滑进出：THINKING 淡入戴耳机抱电脑，闲时淡出恢复全身无道具
        workMix = approach(workMix, state == State.THINKING && workBmp != null && !callWhite ? 1f : 0f, dt, 5.5); // v0.7.11 通话不显示灰圆工作图
        if (workMix < 0.01f) workMix = state == State.THINKING ? workMix : 0f;
        workImg.setVisibility(workMix > 0.01f ? VISIBLE : GONE);
        workImg.setAlpha(workMix);
        int circ = Math.min(W, H);
        LayoutParams wbp2 = (LayoutParams) workBg.getLayoutParams();
        if (wbp2.width != circ) { wbp2.width = circ; wbp2.height = circ; workBg.setLayoutParams(wbp2); }
        workBg.setVisibility(workMix > 0.01f ? VISIBLE : GONE);
        workBg.setAlpha(workMix);
        workBg.setScaleX(1f); workBg.setScaleY(1f); // v0.7.6 灰圆背景固定不动，只有小白动
        img.setAlpha(1f - workMix);
        workImg.blink = img.blink; workImg.mouth = 0.08f;
        workImg.lookX = -0.25f; workImg.lookY = 0.65f; // 眼睛看屏幕/键盘
        workImg.headTilt = img.headTilt * 0.6f;
        workImg.typing = state == State.THINKING ? (float) (0.65 + 0.35 * Math.sin(t * 2.3 + 1.0)) : 0f;
        workImg.typingPhase = t * 10.5; workImg.yaw=yawCur*0.7f; workImg.pitch=pitchCur; workImg.hip=hipCur; workImg.belly=(float)br; workImg.alive=(float)imp; workImg.swingL=img.swingL; workImg.swingR=img.swingR;
        workImg.invalidate();
        // 姿态平滑衔接：状态切换/小动作起落都不跳变；位移比旋转稍慢，带跟随感
        float[] vr = {velRot}, vx = {velTx}, vy = {velTy};
        curRot = spring(curRot, rot, vr, dt, 55, 11); velRot = vr[0];
        curTx = spring(curTx, tx, vx, dt, 38, 9.5); velTx = vx[0];
        curTy = spring(curTy, ty, vy, dt, 80, 13); velTy = vy[0];
        curSx = approach(curSx, sx, dt, 8);
        curSy = approach(curSy, sy, dt, 8);
        img.setPivotX(W / 2f); img.setPivotY(H * 0.92f);
        img.setRotation(curRot);
        img.setTranslationX(curTx); img.setTranslationY(curTy);
        img.setScaleX(pokeScale); // v0.7.11 不拉伸挤压：点戳只等比缩放，呼吸只在躯干部位
        img.setScaleY(pokeScale);
        float pop = ningStyle ? 1.0f : circleAvatar ? 0.92f + 0.08f * workMix : 0.98f + 0.14f * workMix; // v0.7.7 顶栏工作态同圆同比例不放大溢出 // 顶栏工作小圆更醒目，轻轻放大落位
        workImg.setPivotX(W / 2f); workImg.setPivotY(H * 0.92f);
        workImg.setRotation(curRot);
        workImg.setTranslationX(curTx); workImg.setTranslationY(curTy + (state == State.THINKING ? (float) Math.abs(Math.sin(t * 10.5)) * H * 0.006f : 0)); // 打字身体轻 bob
        workImg.setScaleX(pop); workImg.setScaleY(pop);
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        handler.removeCallbacks(tick); handler.post(tick);
    }
    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    /**
     * 真图切片分层：把真实小白图切成网格，只扭曲网格顶点驱动眼睛/嘴巴/胳膊/手/腿。
     * 绝不手绘重绘；所有参数为 0 时网格恒等，拼回原图一模一样。
     */
    /**
     * v0.7.11 分部位刚体渲染（大哥：先分清身体各个部位，让各部位像人一样灵活的动，
     * 而不是一张图拉伸挤压）：真图按轮廓切成头/躯干(肚子)/左臂/右臂/左腿/右腿六个部位，
     * 每部位绕自己的关节（脖子/肩/髋）刚体旋转平移，绝不网格拉伸；躯干在胳膊下层有完整
     * 肚皮填充，胳膊摆开露出肚子边缘、与肚子明显分开不黏连。接缝羽化，静止拼回原图。
     * 只有脸部（眼睛/嘴巴）保留小范围网格驱动眨眼张嘴。样子绝对不变，绝不手绘。
     */
    static class MeshImageView extends View {
        private Bitmap bmp; private boolean crop = false;
        float blink = 0, mouth = 0, lookX = 0, lookY = 0, smile = 0, cheek = 0, mouthW = 0.5f;
        float armL = 0, armR = 0, wave = 0, waveSwing = 0, legL = 0, legR = 0, headTilt = 0;
        float yaw=0,pitch=0,hip=0,belly=0,alive=0,swingL=0,swingR=0,headYaw=0;
        float emotion=0; // v0.7.12 表情：0平静 1开心 -1难过 -2生气（照大哥姿态图）
        boolean workingImg = false; float typing = 0; double typingPhase = 0;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        MeshImageView(Context c) { super(c); }
        void setImageBitmap(Bitmap b) { bmp = b; invalidate(); }
        void setCrop(boolean c) { crop = c; invalidate(); }
        private static double gauss(double x, double y, double cx, double cy, double rx, double ry) {
            double dx = (x - cx) / rx, dy = (y - cy) / ry;
            return Math.exp(-(dx * dx + dy * dy));
        }
        // ---- 部位切分（归一化多边形，按真图轮廓；躯干含胳膊下填充）----
        static class Part { Bitmap bmp; float x0, y0; }
        private static Part[] fullParts, callParts;
        private static final float[][][] FULL_POLY = {
            // 左腿, 右腿, 躯干, 左臂, 右臂, 头
            {{.14f,.80f},{.50f,.86f},{.50f,1f},{.18f,1f},{.15f,.90f}},
            {{.50f,.86f},{.86f,.80f},{.85f,.90f},{.82f,1f},{.50f,1f}},
            {{.24f,.36f},{.76f,.36f},{.815f,.50f},{.835f,.66f},{.80f,.82f},{.68f,.905f},{.32f,.905f},{.20f,.82f},{.165f,.66f},{.185f,.50f}}, // v0.7.15 躯干收窄不含胳膊，胳膊/身体分界清楚
            {{.195f,.43f},{.15f,.52f},{.12f,.66f},{.125f,.765f},{.07f,.79f},{.02f,.74f},{.03f,.58f},{.09f,.465f},{.15f,.41f}}, // v0.7.15 左臂按真图轮廓收窄，抬起不拉成带子
            {{.805f,.43f},{.85f,.52f},{.88f,.66f},{.875f,.765f},{.93f,.79f},{.98f,.74f},{.97f,.58f},{.91f,.465f},{.85f,.41f}}, // v0.7.15 右臂同左
            {{.17f,0f},{.83f,0f},{.85f,.28f},{.81f,.44f},{.19f,.44f},{.15f,.28f}},
        };
        private static final float[][][] CALL_POLY = {
            {{.16f,.52f},{.84f,.52f},{.90f,1f},{.10f,1f}},                 // 躯干
            {{.20f,.56f},{.145f,.70f},{.12f,1f},{.02f,1f},{.02f,.76f},{.09f,.62f}}, // 左臂 v0.7.15 收窄分界
            {{.80f,.56f},{.855f,.70f},{.88f,1f},{.98f,1f},{.98f,.76f},{.91f,.62f}}, // 右臂 v0.7.15 收窄分界
            {{.14f,0f},{.86f,0f},{.875f,.42f},{.83f,.60f},{.17f,.60f},{.125f,.42f}}, // 头
        };
        private static Part makePart(Bitmap src, float[][] poly) {
            int W = src.getWidth(), H = src.getHeight();
            float minX = 1, minY = 1, maxX = 0, maxY = 0;
            android.graphics.Path path = new android.graphics.Path();
            for (int i = 0; i < poly.length; i++) {
                float x = poly[i][0], y = poly[i][1];
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                if (i == 0) path.moveTo(x * W, y * H); else path.lineTo(x * W, y * H);
            }
            path.close();
            int pad = Math.max(4, W / 90);
            int x0 = Math.max(0, (int) (minX * W) - pad), y0 = Math.max(0, (int) (minY * H) - pad);
            int x1 = Math.min(W, (int) Math.ceil(maxX * W) + pad), y1 = Math.min(H, (int) Math.ceil(maxY * H) + pad);
            Bitmap mask = Bitmap.createBitmap(x1 - x0, y1 - y0, Bitmap.Config.ALPHA_8);
            android.graphics.Canvas mc = new android.graphics.Canvas(mask);
            mc.translate(-x0, -y0);
            android.graphics.Paint mp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            mp.setColor(0xFFFFFFFF);
            mp.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(2f, W / 160f), android.graphics.BlurMaskFilter.Blur.NORMAL)); // 接缝羽化
            mc.drawPath(path, mp);
            Part part = new Part();
            part.bmp = Bitmap.createBitmap(src, x0, y0, x1 - x0, y1 - y0).copy(Bitmap.Config.ARGB_8888, true);
            android.graphics.Canvas pc = new android.graphics.Canvas(part.bmp);
            android.graphics.Paint dp = new android.graphics.Paint();
            dp.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
            pc.drawBitmap(mask, 0, 0, dp);
            mask.recycle();
            part.x0 = (float) x0 / W; part.y0 = (float) y0 / H;
            return part;
        }
        private Part[] parts() {
            if (crop) {
                if (callParts == null) { callParts = new Part[CALL_POLY.length];
                    for (int i = 0; i < CALL_POLY.length; i++) callParts[i] = makePart(bmp, CALL_POLY[i]); }
                return callParts;
            }
            if (fullParts == null) { fullParts = new Part[FULL_POLY.length];
                for (int i = 0; i < FULL_POLY.length; i++) fullParts[i] = makePart(bmp, FULL_POLY[i]); }
            return fullParts;
        }
        /** 刚体画一个部位：绕关节旋转+平移+等比缩放，不拉伸。 */
        private void drawPart(android.graphics.Canvas canvas, Part part, float ox, float oy, float dw, float dh,
                              float pivotX, float pivotY, float deg, float tx, float ty, float scale) {
            canvas.save();
            float px = ox + pivotX * dw, py = oy + pivotY * dh;
            canvas.translate(px + tx, py + ty);
            canvas.rotate(deg);
            canvas.scale(scale, scale);
            canvas.translate(-px, -py);
            android.graphics.RectF dst = new android.graphics.RectF(
                ox + part.x0 * dw, oy + part.y0 * dh,
                ox + part.x0 * dw + part.bmp.getWidth() * dw / bmp.getWidth(),
                oy + part.y0 * dh + part.bmp.getHeight() * dh / bmp.getHeight());
            canvas.drawBitmap(part.bmp, null, dst, paint);
            canvas.restore();
        }

        /** v0.7.15 胳膊/身体分界线：沿胳膊内侧画柔和褶皱阴影，随胳膊一起抬，白色胳膊与白色肚子分得清。 */
        private void drawArm(android.graphics.Canvas canvas, Part part, float ox, float oy, float dw, float dh,
                             float pivotX, float pivotY, float deg, boolean left) {
            drawPart(canvas, part, ox, oy, dw, dh, pivotX, pivotY, deg, 0, 0, 1f);
            canvas.save();
            float px = ox + pivotX * dw, py = oy + pivotY * dh;
            canvas.translate(px, py); canvas.rotate(deg); canvas.translate(-px, -py);
            android.graphics.Paint cp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            cp.setStyle(android.graphics.Paint.Style.STROKE);
            cp.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            cp.setColor(0x557A6A5E); cp.setStrokeWidth(Math.max(1.2f, dw * 0.009f));
            cp.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(1f, dw * 0.006f), android.graphics.BlurMaskFilter.Blur.NORMAL));
            android.graphics.Path path = new android.graphics.Path();
            if (!crop) {
                if (left) { path.moveTo(ox + 0.185f * dw, oy + 0.47f * dh); path.quadTo(ox + 0.135f * dw, oy + 0.62f * dh, ox + 0.125f * dw, oy + 0.75f * dh); }
                else { path.moveTo(ox + 0.815f * dw, oy + 0.47f * dh); path.quadTo(ox + 0.865f * dw, oy + 0.62f * dh, ox + 0.875f * dw, oy + 0.75f * dh); }
            } else {
                if (left) { path.moveTo(ox + 0.19f * dw, oy + 0.62f * dh); path.quadTo(ox + 0.145f * dw, oy + 0.82f * dh, ox + 0.13f * dw, oy + 0.97f * dh); }
                else { path.moveTo(ox + 0.81f * dw, oy + 0.62f * dh); path.quadTo(ox + 0.855f * dw, oy + 0.82f * dh, ox + 0.87f * dw, oy + 0.97f * dh); }
            }
            canvas.drawPath(path, cp);
            canvas.restore();
        }
        /** 头部：刚体转动 + 脸部小网格（眨眼/眼神/嘴巴），其余部位不参与形变。 */
        private void drawHead(android.graphics.Canvas canvas, Part head, float ox, float oy, float dw, float dh) {
            float eyeY = crop ? 0.36f : 0.226f, mouthY = crop ? 0.42f : 0.267f;
            float neckY = crop ? 0.56f : 0.40f;
            canvas.save();
            float px = ox + 0.5f * dw, py = oy + neckY * dh;
            canvas.translate(px + headYaw * dw * 0.012f, py + pitch * dh * 0.008f);
            canvas.rotate(headTilt * 1.2f + yaw * 1.2f);
            canvas.translate(-px, -py);
            int cols = 24, rows = 18;
            float hx = ox + head.x0 * dw, hy = oy + head.y0 * dh;
            float hw = head.bmp.getWidth() * dw / bmp.getWidth(), hh = head.bmp.getHeight() * dh / bmp.getHeight();
            float[] verts = new float[(cols + 1) * (rows + 1) * 2];
            int j = 0;
            for (int r = 0; r <= rows; r++) for (int c = 0; c <= cols; c++) {
                double fx = head.x0 + (double) c / cols * head.bmp.getWidth() / bmp.getWidth();
                double fy = head.y0 + (double) r / rows * head.bmp.getHeight() / bmp.getHeight();
                double dx = 0, dy = 0;
                for (int sIdx = 0; sIdx < 2; sIdx++) {
                    double ex = sIdx == 0 ? 0.372 : 0.628;
                    double g = gauss(fx, fy, ex, eyeY, 0.055, 0.045);
                    dy += (eyeY - fy) * blink * 0.85 * g;
                    dx += lookX * 0.011 * g; dy += lookY * 0.008 * g;
                }
                double gm = gauss(fx, fy, 0.5, mouthY, 0.07, 0.04);
                dy += mouth * 0.024 * gm * (fy >= mouthY ? 1 : 0.2);
                dx += (fx - 0.5) * (mouthW * 0.16 - mouth * 0.05) * gm;
                dy -= smile * 0.007 * gauss(fx, fy, 0.455, mouthY, 0.028, 0.025);
                dy -= smile * 0.007 * gauss(fx, fy, 0.545, mouthY, 0.028, 0.025);
                dy -= cheek * 0.006 * gauss(fx, fy, 0.36, mouthY - 0.015, 0.07, 0.04);
                dy -= cheek * 0.006 * gauss(fx, fy, 0.64, mouthY - 0.015, 0.07, 0.04);
                verts[j++] = hx + (float) c / cols * hw + (float) (dx * dw);
                verts[j++] = hy + (float) r / rows * hh + (float) (dy * dh);
            }
            canvas.drawBitmapMesh(head.bmp, cols, rows, verts, 0, null, 0, paint);
            // v0.7.12 表情眉眼（照姿态图：难过八字眉+泪，生气竖眉）只叠加细线不改样子
            if (emotion < -0.25f) {
                android.graphics.Paint bp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                bp.setColor(0xFF3A2E28); bp.setStrokeWidth(Math.max(1.5f, dw * 0.006f)); bp.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                float ey = oy + (eyeY - 0.045f) * dh, ex1 = ox + 0.372f * dw, ex2 = ox + 0.628f * dw, bw2 = dw * 0.045f;
                if (emotion < -1.5f) { canvas.drawLine(ex1-bw2, ey-bw2*0.7f, ex1+bw2, ey+bw2*0.5f, bp); canvas.drawLine(ex2+bw2, ey-bw2*0.7f, ex2-bw2, ey+bw2*0.5f, bp); }
                else { canvas.drawLine(ex1-bw2, ey+bw2*0.4f, ex1+bw2, ey-bw2*0.6f, bp); canvas.drawLine(ex2+bw2, ey+bw2*0.4f, ex2-bw2, ey-bw2*0.6f, bp);
                    bp.setColor(0xAA7FB8D8); bp.setStyle(android.graphics.Paint.Style.FILL);
                    canvas.drawCircle(ex1-bw2*0.6f, oy+(eyeY+0.035f)*dh, dw*0.011f, bp);
                    canvas.drawCircle(ex2+bw2*0.6f, oy+(eyeY+0.035f)*dh, dw*0.011f, bp); }
            }
            canvas.restore();
        }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            if (bmp == null) return;
            float vw = getWidth(), vh = getHeight();
            if (vw <= 0 || vh <= 0) return;
            float bw = bmp.getWidth(), bh = bmp.getHeight();
            float scale = crop ? Math.max(vw / bw, vh / bh) : Math.min(vw / bw, vh / bh);
            float dw = bw * scale, dh = bh * scale;
            float ox = (vw - dw) / 2f, oy = (vh - dh) / 2f;
            if (workingImg) { // 工作图整图刚体轻动+双手打字小网格（通话白底模式不显示此图）
                int cols = 28, rows = 28;
                float[] verts = new float[(cols + 1) * (rows + 1) * 2];
                int j = 0;
                for (int r = 0; r <= rows; r++) for (int c = 0; c <= cols; c++) {
                    double x = (double) c / cols, y = (double) r / rows;
                    double dx = 0, dy = 0;
                    for (int sIdx = 0; sIdx < 2; sIdx++) {
                        double ex = sIdx == 0 ? 0.475 : 0.625;
                        double g = gauss(x, y, ex, 0.525, 0.045, 0.04);
                        dy += (0.525 - y) * blink * 0.85 * g;
                        dx += lookX * 0.006 * g; dy += lookY * 0.005 * g;
                    }
                    dy += mouth * 0.014 * gauss(x, y, 0.555, 0.565, 0.05, 0.03);
                    double pawL = gauss(x, y, 0.42, 0.93, 0.13, 0.09);
                    double pawR = gauss(x, y, 0.64, 0.82, 0.10, 0.13);
                    dy -= Math.max(0, Math.sin(typingPhase)) * 0.030 * typing * pawL;
                    dy -= Math.max(0, Math.sin(typingPhase + Math.PI)) * 0.027 * typing * pawR;
                    verts[j++] = ox + (float) ((x + dx) * dw);
                    verts[j++] = oy + (float) ((y + dy) * dh);
                }
                canvas.save();
                canvas.rotate(headTilt * 0.8f, ox + dw / 2, oy + dh * 0.9f);
                canvas.drawBitmapMesh(bmp, cols, rows, verts, 0, null, 0, paint);
                canvas.restore();
                return;
            }
            Part[] ps = parts();
            if (!crop) {
                // 腿绕髋交替抬脚（刚体）
                drawPart(canvas, ps[0], ox, oy, dw, dh, 0.32f, 0.86f, legL * 5f, 0, -legL * dh * 0.012f, 1f);
                drawPart(canvas, ps[1], ox, oy, dw, dh, 0.68f, 0.86f, -legR * 5f, 0, -legR * dh * 0.012f, 1f);
                // 躯干/肚子：呼吸只等比微缩放+髋部轻摆，肚子不被胳膊带走
                drawPart(canvas, ps[2], ox, oy, dw, dh, 0.5f, 0.90f, hip * 1.1f, hip * dw * 0.008f, 0, 1f + belly * 0.007f);
                // 胳膊绕肩刚体摆动，与肚子分开（下层肚皮填充露出边缘）
                // v0.7.14 修手一动背景不对腰露出来：旧版旋转方向反了，手横扫肚子把腰侧露出来；
                // 现左臂正角顺时针向外、右臂负角逆时针向外，绕肩自然抬放像Ning；胳膊不缩放不带背景楔子
                drawArm(canvas, ps[3], ox, oy, dw, dh, 0.185f, 0.45f, armL * 57.3f + swingL * 1.5f, true); // v0.7.15 带分界线
                drawArm(canvas, ps[4], ox, oy, dw, dh, 0.815f, 0.45f, armR * 57.3f - swingR * 1.5f, false);
                drawHead(canvas, ps[5], ox, oy, dw, dh);
            } else {
                drawPart(canvas, ps[0], ox, oy, dw, dh, 0.5f, 0.98f, hip * 0.8f, hip * dw * 0.006f, 0, 1f + belly * 0.006f);
                drawArm(canvas, ps[1], ox, oy, dw, dh, 0.17f, 0.60f, armL * 57.3f + swingL * 1.5f, true); // v0.7.15 通话半身同样抬胳膊带分界线
                drawArm(canvas, ps[2], ox, oy, dw, dh, 0.83f, 0.60f, armR * 57.3f - swingR * 1.5f, false);
                drawHead(canvas, ps[3], ox, oy, dw, dh);
            }
        }
    }
}
