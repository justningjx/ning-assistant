package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.Random;

/**
 * 小白动态形象 v0.6.5：分层 Canvas 绘制，像人一样自然动。
 * 图层：脚/腿 → 手臂（肩关节旋转摆动、挥手、说话手势）→ 身体（呼吸、重心左右转移）
 * → 头（与身体分离律动、歪头、点头）→ 脸（眨眼、微笑/说话张嘴、腮红）。
 * 所有出现处统一：聊天顶栏全身、通话大圆头像、今日惊喜、空状态、侧边栏头像。
 * 状态：IDLE 呼吸+重心转移+偶尔挥手；LISTENING 侧头点头；THINKING 歪头托腮；
 * TALKING 双手交替手势+张嘴；HAPPY 双手举高蹦跳；SLEEPY 手臂下垂打瞌睡。
 * 互动：点戳压扁回弹+爱心/星光（不出文字），可拖动松手弹簧落位，长按回调。
 */
public class XiaobaiView extends FrameLayout {
    public enum State { IDLE, THINKING, TALKING, HAPPY, SLEEPY, LISTENING }
    public interface Listener { void onPoke(String phrase); void onLongPress(); }

    /** 静态头像（侧边栏）：同样分层动画的小圆头像。 */
    public static View avatarView(Context c, int sizeDp) {
        XiaobaiView v = new XiaobaiView(c);
        float d = c.getResources().getDisplayMetrics().density;
        v.setLayoutParams(new LayoutParams((int) (sizeDp * d), (int) (sizeDp * d)));
        v.setCircleAvatar(true);
        return v;
    }

    private final LayerView layer;
    private final View ring;
    private final TextView badge;
    private State state = State.IDLE;
    private boolean animate = true, draggable = false, circleAvatar = false, callAvatar = false;
    private Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long startMs = System.currentTimeMillis(), stateSince = startMs, lastInteract = startMs;
    private float pokeScale = 1f, homeX = -1, homeY = -1;
    private final Random rnd = new Random();
    private static final String[] PHRASES = {
        "嘿嘿，我在呢", "戳我干嘛呀", "今天也要加油哦", "有什么事交给我？",
        "我胖乎乎的，很可靠", "想我了吗？", "陪你聊天最开心了", "点子、目标、简报，都交给我"};
    private final Runnable tick = new Runnable() {
        public void run() { step(); handler.postDelayed(this, 33); } // 约30fps分层动画
    };

    public XiaobaiView(Context c) {
        super(c);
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
        layer = new LayerView(c);
        addView(layer, new LayoutParams(-1, -1));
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
                        moved = false; pokeScale = 0.88f;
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
                        pokeScale = 1f;
                        long dt = System.currentTimeMillis() - downAt;
                        if (!moved && dt > 550) { if (listener != null) listener.onLongPress(); }
                        else if (!moved) poke();
                        else springHome();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        pokeScale = 1f; springHome(); return true;
                }
                return false;
            }
        });
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    public void setListener(Listener l) { listener = l; }
    /** 通话大圆头像：白色圆底，无耳机无笔记本。 */
    public void setCircleWhite(boolean white) {
        if (!circleAvatar) return;
        callAvatar = white;
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(white ? 0xFFFFFFFF : 0xFFE8E9EB);
        setBackground(bg);
        setElevation(white ? dp(6) : 0);
        layer.invalidate();
    }
    public void setDraggable(boolean d) { draggable = d; }
    /** 头像模式：圆圈底 + 圆形裁切，分层形象放大取上半身。 */
    public void setCircleAvatar(boolean circle) {
        circleAvatar = circle;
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
        layer.invalidate();
    }
    static void clipCircle(View v) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
    }
    public void setAnimate(boolean a) { animate = a; layer.invalidate(); }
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
        state = State.HAPPY; stateSince = System.currentTimeMillis(); // 点它挥手蹦跳打招呼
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
    private void step() {
        long now = System.currentTimeMillis();
        if (state == State.IDLE && now - lastInteract > 90000) { state = State.SLEEPY; updateBadge(); }
        if (state == State.HAPPY && now - stateSince > 2000) { state = State.IDLE; updateBadge(); }
        boolean working = (state == State.THINKING || state == State.TALKING);
        ring.setVisibility(working && circleAvatar ? VISIBLE : GONE);
        if (working) {
            double t = (now - startMs) / 1000.0;
            float pulse = 1f + (float) (Math.sin(t * 4) * 0.03);
            ring.setScaleX(pulse); ring.setScaleY(pulse);
            ring.setAlpha(0.45f + (float) (Math.sin(t * 4) * 0.25));
        }
        layer.invalidate();
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        handler.removeCallbacks(tick); handler.post(tick);
    }
    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    /** 分层绘制：脚→臂→身→头→脸，各层独立律动。坐标系：宽1.0、高1.22（全身） */
    private class LayerView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        LayerView(Context c) { super(c); }

        @Override protected void onDraw(Canvas cv) {
            int W = getWidth(), H = getHeight();
            if (W == 0 || H == 0) return;
            double t = animate ? (System.currentTimeMillis() - startMs) / 1000.0 : 0.6;
            double e = (System.currentTimeMillis() - stateSince) / 1000.0;

            // ---- 姿态参数（角度：0=手臂自然下垂，正=向外抬起）----
            float armL = 8, armR = 8;          // 左右臂抬起角
            float bodyShiftX = 0, bodyTilt = 0, bounce = 0, breathe = 0;
            float headTilt = 0, headNod = 0, headShiftX = 0;
            float smile = 0.5f, mouthOpen = 0, eyeHappy = 0;
            switch (state) {
                case IDLE: {
                    breathe = (float) Math.sin(t * 1.7);
                    bodyShiftX = (float) Math.sin(t * 0.55) * 0.022f;      // 重心左右转移
                    bodyTilt = (float) Math.sin(t * 0.55) * 2.2f;
                    headTilt = (float) Math.sin(t * 0.55 + 0.7) * 3.4f;    // 头身分离、相位错开
                    headShiftX = (float) Math.sin(t * 0.55 + 0.7) * 0.014f;
                    armL = 8 + (float) Math.sin(t * 1.7) * 4;               // 手臂随呼吸轻摆
                    armR = 8 + (float) Math.sin(t * 1.7 + 0.4) * 4;
                    double wave = t % 8.0;                                  // 每8秒挥手打招呼
                    if (wave > 6.2) {
                        double w = (wave - 6.2) / 1.8;
                        float lift = (float) Math.sin(Math.min(1, w) * Math.PI);
                        armR = 8 + lift * 128 + (float) Math.sin(t * 14) * 16 * lift; // 抬手+来回挥
                        headTilt += lift * 4; smile = 0.5f + lift * 0.5f; eyeHappy = lift * 0.6f;
                    }
                    break;
                }
                case LISTENING: {
                    breathe = (float) Math.sin(t * 1.4) * 0.6f;
                    headTilt = 6 + (float) Math.sin(t * 1.1) * 1.5f;        // 侧头倾听
                    headNod = (float) (Math.max(0, Math.sin(t * 2.2)) * 0.016); // 不时点头
                    bodyTilt = 1.5f;
                    armL = 6 + (float) Math.sin(t * 1.4) * 2;
                    armR = 6 + (float) Math.sin(t * 1.4 + 0.4) * 2;
                    smile = 0.65f;
                    break;
                }
                case THINKING: {
                    breathe = (float) Math.sin(t * 1.2) * 0.5f;
                    headTilt = -7 + (float) Math.sin(t * 0.9) * 2;          // 歪头思考
                    armR = 62 + (float) Math.sin(t * 2.4) * 5;              // 右手托腮边
                    armL = 14;
                    bodyShiftX = (float) Math.sin(t * 0.8) * 0.012f;
                    smile = 0.25f;
                    break;
                }
                case TALKING: {
                    breathe = (float) Math.sin(t * 3.2) * 0.7f;
                    bounce = (float) Math.abs(Math.sin(t * 3.6)) * 0.014f;
                    bodyTilt = (float) Math.sin(t * 1.8) * 2.6f;
                    headTilt = (float) Math.sin(t * 1.8 + 0.8) * 4.2f;
                    headNod = (float) (Math.abs(Math.sin(t * 3.6)) * 0.010);
                    armL = 26 + (float) (Math.sin(t * 4.4) * 20);           // 双手交替手势
                    armR = 26 + (float) (Math.sin(t * 4.4 + Math.PI) * 20);
                    mouthOpen = 0.35f + 0.65f * (float) Math.abs(Math.sin(t * 6.5)); // 张嘴说话
                    smile = 0.8f;
                    break;
                }
                case HAPPY: {
                    float decay = (float) Math.max(0, 1 - e / 1.9);
                    bounce = (float) Math.abs(Math.sin(e * 6.5)) * 0.075f * decay;
                    armL = 8 + 130 * decay + (float) Math.sin(e * 13) * 14 * decay; // 双手举高挥
                    armR = 8 + 130 * decay - (float) Math.sin(e * 13) * 14 * decay;
                    headTilt = (float) Math.sin(e * 6.5) * 5 * decay;
                    bodyTilt = (float) Math.sin(e * 6.5 + 0.6) * 3 * decay;
                    smile = 1f; eyeHappy = decay; mouthOpen = 0.4f * decay;
                    breathe = (float) Math.sin(t * 2) * 0.5f;
                    break;
                }
                case SLEEPY: {
                    breathe = (float) Math.sin(t * 0.9);
                    headTilt = 5 + (float) Math.sin(t * 0.9) * 3;
                    headNod = 0.02f + (float) Math.sin(t * 0.9) * 0.008f;
                    armL = 3; armR = 3;
                    smile = 0.3f; eyeHappy = 0.85f;
                    break;
                }
            }
            // 眨眼：每约3.4秒闭眼0.12秒
            double blink = t % 3.4;
            float eyeOpen = blink < 0.12 ? 0.12f : 1f;
            eyeOpen *= (1f - eyeHappy * 0.55f);

            // ---- 坐标变换：全身 fit；圆头像放大取上半身 ----
            float unit = circleAvatar ? W * 0.95f : Math.min(W, H / 1.22f);
            float cx = W / 2f + bodyShiftX * unit;
            float groundY = circleAvatar ? H * 1.06f : H - unit * 0.03f;
            float squash = pokeScale;
            cv.save();
            cv.translate(cx, groundY - bounce * unit);
            cv.scale(2f - squash > 1.12f ? 1.12f : 2f - squash, squash);
            cv.rotate(bodyTilt, 0, -unit * 0.45f);

            float u = unit;
            // 地面软影（全身）
            if (!circleAvatar) {
                p.setColor(0x14000000);
                cv.drawOval(new RectF(-u * 0.30f, -u * 0.035f, u * 0.30f, u * 0.03f), p);
            }
            // 脚/腿：重心转移时一脚轻抬
            float footLiftL = Math.max(0, bodyShiftX) * 0.35f, footLiftR = Math.max(0, -bodyShiftX) * 0.35f;
            drawFoot(cv, -u * 0.15f, -footLiftL * u, u);
            drawFoot(cv, u * 0.15f, -footLiftR * u, u);
            // 手臂（在身体后层，肩关节旋转）
            drawArm(cv, -1, armL, u, breathe);
            drawArm(cv, 1, armR, u, breathe);
            // 身体：胖白毛茸茸（边缘小圆 scallop 模拟绒毛）
            float bw = u * 0.335f * (1 + breathe * 0.012f), bh = u * 0.40f * (1 + breathe * 0.016f);
            float bodyCy = -u * 0.46f;
            p.setColor(0xFFFCFCFD);
            p.setShadowLayer(u * 0.03f, 0, u * 0.012f, 0x1A000000);
            cv.drawOval(new RectF(-bw, bodyCy - bh, bw, bodyCy + bh), p);
            p.clearShadowLayer();
            p.setColor(0xFFF4F4F6);
            for (int i = 0; i < 26; i++) {
                double a = i / 26.0 * Math.PI * 2;
                float fx = (float) Math.cos(a) * bw * 0.985f, fy = bodyCy + (float) Math.sin(a) * bh * 0.985f;
                cv.drawCircle(fx, fy, u * 0.028f, p);
            }
            // 肚皮高光
            p.setColor(0xFFFFFFFF);
            cv.drawOval(new RectF(-bw * 0.62f, bodyCy - bh * 0.25f, bw * 0.62f, bodyCy + bh * 0.88f), p);

            // ---- 头层：与身体分离律动 ----
            cv.save();
            float headCx = headShiftX * u, headCy = -u * 0.86f + headNod * u;
            cv.translate(headCx, headCy);
            cv.rotate(headTilt, 0, u * 0.10f);
            float hw = u * 0.265f, hh = u * 0.24f;
            // 头套绒毛
            p.setColor(0xFFFCFCFD);
            p.setShadowLayer(u * 0.025f, 0, u * 0.01f, 0x14000000);
            cv.drawOval(new RectF(-hw, -hh, hw, hh), p);
            p.clearShadowLayer();
            p.setColor(0xFFF4F4F6);
            for (int i = 0; i < 20; i++) {
                double a = i / 20.0 * Math.PI * 2;
                cv.drawCircle((float) Math.cos(a) * hw * 0.98f, (float) Math.sin(a) * hh * 0.98f, u * 0.024f, p);
            }
            // 脸
            p.setColor(0xFFFFE9D2);
            cv.drawOval(new RectF(-hw * 0.74f, -hh * 0.68f, hw * 0.74f, hh * 0.78f), p);
            // 腮红
            p.setColor(0x59F28BA8);
            cv.drawOval(new RectF(-hw * 0.62f, hh * 0.08f, -hw * 0.30f, hh * 0.34f), p);
            cv.drawOval(new RectF(hw * 0.30f, hh * 0.08f, hw * 0.62f, hh * 0.34f), p);
            // 眼睛（眨眼/开心弯眼）
            p.setColor(0xFF26262B);
            float eyeY = -hh * 0.08f, eyeDx = hw * 0.34f;
            if (eyeHappy > 0.55f) { // 弯弯笑眼
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.016f); p.setStrokeCap(Paint.Cap.ROUND);
                cv.drawArc(new RectF(-eyeDx - u * 0.035f, eyeY - u * 0.01f, -eyeDx + u * 0.035f, eyeY + u * 0.06f), 200, 140, false, p);
                cv.drawArc(new RectF(eyeDx - u * 0.035f, eyeY - u * 0.01f, eyeDx + u * 0.035f, eyeY + u * 0.06f), 200, 140, false, p);
                p.setStyle(Paint.Style.FILL);
            } else {
                float er = u * 0.026f;
                cv.drawOval(new RectF(-eyeDx - er, eyeY - er * eyeOpen, -eyeDx + er, eyeY + er * eyeOpen), p);
                cv.drawOval(new RectF(eyeDx - er, eyeY - er * eyeOpen, eyeDx + er, eyeY + er * eyeOpen), p);
                if (eyeOpen > 0.5f) { // 眼睛高光
                    p.setColor(0xFFFFFFFF);
                    cv.drawCircle(-eyeDx + er * 0.35f, eyeY - er * 0.35f, er * 0.32f, p);
                    cv.drawCircle(eyeDx + er * 0.35f, eyeY - er * 0.35f, er * 0.32f, p);
                }
            }
            // 嘴：微笑弧度随 smile，张嘴随 mouthOpen
            float mouthY = hh * 0.30f;
            if (mouthOpen > 0.08f) {
                p.setColor(0xFF8A5A4A);
                float mw = u * 0.045f, mh = u * 0.055f * mouthOpen;
                cv.drawOval(new RectF(-mw, mouthY - mh * 0.4f, mw, mouthY + mh), p);
                p.setColor(0xFFF2A0A8);
                cv.drawOval(new RectF(-mw * 0.6f, mouthY + mh * 0.35f, mw * 0.6f, mouthY + mh * 0.95f), p);
            } else {
                p.setColor(0xFF6B4A3A);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.014f); p.setStrokeCap(Paint.Cap.ROUND);
                float mw = u * (0.035f + smile * 0.035f), mh = u * (0.02f + smile * 0.045f);
                cv.drawArc(new RectF(-mw, mouthY - mh, mw, mouthY + mh), 15, 150, false, p);
                p.setStyle(Paint.Style.FILL);
            }
            // 工作耳机（思考/说话且非通话头像）
            if ((state == State.THINKING || state == State.TALKING) && !callAvatar) {
                p.setColor(0xFF9AA0A6);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.035f); p.setStrokeCap(Paint.Cap.ROUND);
                cv.drawArc(new RectF(-hw * 1.02f, -hh * 1.05f, hw * 1.02f, hh * 0.9f), 180, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF7C828A);
                cv.drawRoundRect(new RectF(-hw * 1.12f, -hh * 0.25f, -hw * 0.88f, hh * 0.35f), u * 0.03f, u * 0.03f, p);
                cv.drawRoundRect(new RectF(hw * 0.88f, -hh * 0.25f, hw * 1.12f, hh * 0.35f), u * 0.03f, u * 0.03f, p);
            }
            cv.restore();

            // 工作笔记本（思考时身前）
            if (state == State.THINKING && !callAvatar) {
                p.setColor(0xFFB9BEC6);
                cv.drawRoundRect(new RectF(-u * 0.17f, -u * 0.42f, u * 0.17f, -u * 0.20f), u * 0.025f, u * 0.025f, p);
                p.setColor(0xFF8F959E);
                cv.drawRoundRect(new RectF(-u * 0.17f, -u * 0.42f, u * 0.17f, -u * 0.36f), u * 0.025f, u * 0.025f, p);
            }
            cv.restore();
        }

        private void drawFoot(Canvas cv, float x, float liftY, float u) {
            p.setColor(0xFFFAFAFC);
            p.setShadowLayer(u * 0.02f, 0, u * 0.008f, 0x14000000);
            cv.drawOval(new RectF(x - u * 0.105f, -u * 0.13f + liftY, x + u * 0.105f, liftY), p);
            p.clearShadowLayer();
        }

        /** 手臂：肩关节为轴旋转，胖胖的绒毛胳膊+小手。side=-1左 1右，liftDeg 抬起角。 */
        private void drawArm(Canvas cv, int side, float liftDeg, float u, float breathe) {
            float shoulderX = side * u * 0.30f, shoulderY = -u * 0.68f;
            cv.save();
            cv.translate(shoulderX, shoulderY);
            cv.rotate(side * liftDeg);
            float armW = u * 0.105f, armL = u * 0.34f;
            p.setColor(0xFFFCFCFD);
            p.setShadowLayer(u * 0.02f, 0, u * 0.008f, 0x14000000);
            // 胳膊主体（向下垂，略向外弯）
            Path path = new Path();
            path.moveTo(-armW, -u * 0.02f);
            path.quadTo(side * armW * 1.15f, armL * 0.5f, side * armW * 0.35f, armL);
            path.quadTo(0, armL + u * 0.035f, -side * armW * 0.55f, armL);
            path.quadTo(-armW * 0.9f, armL * 0.45f, -armW, -u * 0.02f);
            path.close();
            cv.drawPath(path, p);
            p.clearShadowLayer();
            // 绒毛边
            p.setColor(0xFFF4F4F6);
            for (int i = 0; i < 6; i++) {
                float fy = armL * (0.12f + i * 0.16f);
                cv.drawCircle(side * armW * 0.95f, fy, u * 0.022f, p);
            }
            // 小手
            p.setColor(0xFFFFE9D2);
            cv.drawCircle(side * armW * 0.1f, armL + u * 0.01f, u * 0.042f, p);
            cv.restore();
        }
    }
}
