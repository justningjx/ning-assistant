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
import android.widget.ImageView;
import android.widget.TextView;
import java.io.InputStream;
import java.util.Random;

/**
 * 小白动态形象 v0.6.6：恢复真实毛茸茸全身图，样子不变，只让它能动。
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

    private static Bitmap fullBmp, callBmp;
    private static Bitmap load(Context c, String name) {
        try (InputStream in = c.getAssets().open(name)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) { return null; }
    }

    private final ImageView img;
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
        public void run() { step(); handler.postDelayed(this, 33); }
    };

    public XiaobaiView(Context c) {
        super(c);
        if (fullBmp == null) fullBmp = load(c, "xiaobai.png");
        if (callBmp == null) callBmp = load(c, "xiaobai_call.png");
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
        img = new ImageView(c);
        img.setImageBitmap(fullBmp);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(img, new LayoutParams(-1, -1));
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
        img.setImageBitmap(circle && callBmp != null ? callBmp : fullBmp);
        img.setScaleType(circle ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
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
    /** 整图变换动画：样子不变，只动起来。 */
    private void step() {
        long now = System.currentTimeMillis();
        if (state == State.IDLE && now - lastInteract > 90000) { state = State.SLEEPY; updateBadge(); }
        if (state == State.HAPPY && now - stateSince > 2000) { state = State.IDLE; updateBadge(); }
        boolean working = (state == State.THINKING || state == State.TALKING);
        ring.setVisibility(working && circleAvatar ? VISIBLE : GONE);
        double t = animate ? (now - startMs) / 1000.0 : 0.6;
        double e = (now - stateSince) / 1000.0;
        if (working) {
            float pulse = 1f + (float) (Math.sin(t * 4) * 0.03);
            ring.setScaleX(pulse); ring.setScaleY(pulse);
            ring.setAlpha(0.45f + (float) (Math.sin(t * 4) * 0.25));
        }
        int W = getWidth(), H = getHeight();
        if (W == 0 || H == 0) return;
        float rot = 0, tx = 0, ty = 0, sx = 1f, sy = 1f;
        switch (state) {
            case IDLE: {
                float breathe = (float) Math.sin(t * 1.7);
                sy = 1f + breathe * 0.015f; sx = 1f - breathe * 0.008f;   // 呼吸
                rot = (float) Math.sin(t * 0.55) * 2.4f;                    // 摇头晃脑
                tx = (float) Math.sin(t * 0.55) * W * 0.02f;                // 重心转移
                double wave = t % 8.0;                                      // 每8秒挥手感倾斜
                if (wave > 6.2) {
                    float lift = (float) Math.sin(Math.min(1, (wave - 6.2) / 1.8) * Math.PI);
                    rot += lift * (6f + (float) Math.sin(t * 14) * 3f);
                    ty = -lift * H * 0.02f;
                }
                break;
            }
            case LISTENING: {
                rot = 4f + (float) Math.sin(t * 1.1) * 1.5f;                // 侧头倾听
                ty = (float) (Math.max(0, Math.sin(t * 2.2)) * H * 0.012);  // 点头
                sy = 1f + (float) Math.sin(t * 1.4) * 0.01f;
                break;
            }
            case THINKING: {
                rot = -5f + (float) Math.sin(t * 0.9) * 2f;                 // 歪头思考
                tx = (float) Math.sin(t * 0.8) * W * 0.012f;
                sy = 1f + (float) Math.sin(t * 1.2) * 0.008f;
                break;
            }
            case TALKING: {
                float b = (float) Math.abs(Math.sin(t * 3.6));
                ty = -b * H * 0.02f;                                        // 说话律动弹跳
                rot = (float) Math.sin(t * 1.8) * 3f;
                sy = 1f + (float) Math.sin(t * 6.5) * 0.012f;
                sx = 1f - (float) Math.sin(t * 6.5) * 0.006f;
                break;
            }
            case HAPPY: {
                float decay = (float) Math.max(0, 1 - e / 1.9);
                ty = -(float) Math.abs(Math.sin(e * 6.5)) * H * 0.07f * decay; // 蹦跳
                rot = (float) Math.sin(e * 6.5) * 5f * decay;
                sy = 1f + (float) Math.sin(e * 13) * 0.03f * decay;
                break;
            }
            case SLEEPY: {
                rot = 4f + (float) Math.sin(t * 0.9) * 2.5f;
                ty = H * 0.01f + (float) Math.sin(t * 0.9) * H * 0.006f;
                sy = 1f + (float) Math.sin(t * 0.9) * 0.012f;
                break;
            }
        }
        img.setPivotX(W / 2f); img.setPivotY(H * 0.92f);
        img.setRotation(rot);
        img.setTranslationX(tx); img.setTranslationY(ty);
        img.setScaleX(sx * (2f - pokeScale > 1.12f ? 1.12f : 2f - pokeScale));
        img.setScaleY(sy * pokeScale);
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        handler.removeCallbacks(tick); handler.post(tick);
    }
    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
}
