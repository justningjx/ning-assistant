package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import java.util.Random;

/**
 * 小白 —— 原创吉祥物：白色圆脸、胖乎乎的脸颊、豆豆眼、小微笑、粉腮红、头顶小芽。
 * 纯 Canvas 绘制，动态互动：
 *  - 待机：呼吸起伏、眨眼、眼珠偶尔四处看
 *  - 思考：眼睛上看、脑袋微倾、头顶冒点点
 *  - 说话：嘴巴开合
 *  - 开心：弹跳 + 笑眼（点它 / 任务完成）
 *  - 困了：长时间没互动垂眼 + Zzz，点一下醒来
 *  - 点戳：压扁回弹 + 随机反应（眨眼/爱心/转圈）+ 冒泡台词
 *  - 拖动：可拖着走，松手弹簧落位；长按回调（切伙伴）
 * 设置里可关动画（reduced motion）。
 */
public class MascotView extends View {
    public enum State { IDLE, THINKING, TALKING, HAPPY, SLEEPY }
    public interface Listener {
        void onPoke(String phrase);
        void onLongPress();
    }

    private State state = State.IDLE;
    private Listener listener;
    private boolean animate = true;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private long startMs = System.currentTimeMillis();
    private long lastInteractMs = System.currentTimeMillis();
    private long blinkUntil = 0, nextBlink = 1800;
    private float lookX = 0, lookY = 0;
    private long nextLook = 2600;
    private long happyUntil = 0, winkUntil = 0, heartUntil = 0, spinStart = -1;
    private float squash = 0; // 点戳压扁量
    private float dragDx = 0, dragDy = 0, downX, downY, origX, origY;
    private boolean dragging = false, moved = false;
    private String bubble = null;
    private long bubbleUntil = 0;

    private static final String[] PHRASES = {
        "嘿嘿，在呢！", "有什么事交给我？", "今天也要加油呀", "我陪你一起想办法",
        "戳我干嘛，痒痒的", "伙伴们都准备好了", "要不要去看看动态？", "我胖乎乎的，很可靠"
    };

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!animate) return;
            long now = System.currentTimeMillis();
            // 眨眼
            if (now > nextBlink) { blinkUntil = now + 140; nextBlink = now + 1800 + random.nextInt(2600); }
            // 眼珠四处看
            if (now > nextLook) {
                lookX = (random.nextFloat() - 0.5f) * 2f;
                lookY = (random.nextFloat() - 0.5f) * 1.2f;
                nextLook = now + 2400 + random.nextInt(3000);
            }
            // 长时间没互动 -> 困了
            if (state == State.IDLE && now - lastInteractMs > 45000) state = State.SLEEPY;
            invalidate();
            handler.postDelayed(this, 50);
        }
    };

    public MascotView(Context c) { super(c); setClickable(true); }

    public void setListener(Listener l) { listener = l; }
    public void setAnimate(boolean on) {
        animate = on;
        handler.removeCallbacks(ticker);
        if (on) handler.post(ticker);
        invalidate();
    }
    public void setState(State s) {
        if (s == State.HAPPY) happyUntil = System.currentTimeMillis() + 1600;
        state = s;
        lastInteractMs = System.currentTimeMillis();
        invalidate();
    }
    public State getState() { return state; }
    public void say(String text) {
        bubble = text;
        bubbleUntil = System.currentTimeMillis() + 2400;
        invalidate();
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animate) { handler.removeCallbacks(ticker); handler.post(ticker); }
    }
    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX(); downY = e.getRawY();
                origX = getTranslationX(); origY = getTranslationY();
                dragging = true; moved = false;
                lastInteractMs = System.currentTimeMillis();
                if (state == State.SLEEPY) { state = State.IDLE; say("嗯？我醒啦！"); }
                handler.postDelayed(longPressCheck, 550);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    dragDx = e.getRawX() - downX; dragDy = e.getRawY() - downY;
                    if (Math.abs(dragDx) + Math.abs(dragDy) > 24) {
                        moved = true;
                        handler.removeCallbacks(longPressCheck);
                        setTranslationX(origX + dragDx);
                        setTranslationY(origY + dragDy);
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressCheck);
                dragging = false;
                if (moved) {
                    // 弹簧落位（简单回弹动画）
                    animate().translationX(origX).translationY(origY)
                        .setDuration(420).setInterpolator(new android.view.animation.OvershootInterpolator(2.2f))
                        .start();
                } else if (e.getAction() == MotionEvent.ACTION_UP) {
                    poke();
                }
                return true;
        }
        return super.onTouchEvent(e);
    }
    private final Runnable longPressCheck = new Runnable() {
        @Override public void run() {
            if (dragging && !moved && listener != null) listener.onLongPress();
        }
    };
    private void poke() {
        long now = System.currentTimeMillis();
        lastInteractMs = now;
        squash = 1f;
        state = State.HAPPY; happyUntil = now + 1400;
        int r = random.nextInt(3);
        if (r == 0) winkUntil = now + 700;
        else if (r == 1) heartUntil = now + 1200;
        else spinStart = now;
        String phrase = PHRASES[random.nextInt(PHRASES.length)];
        say(phrase);
        if (listener != null) listener.onPoke(phrase);
        // 压扁回弹
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                squash *= 0.55f;
                if (squash > 0.03f) { invalidate(); handler.postDelayed(this, 40); }
                else { squash = 0; invalidate(); }
            }
        }, 40);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = System.currentTimeMillis();
        float t = (now - startMs) / 1000f;
        boolean happy = state == State.HAPPY && now < happyUntil;
        if (state == State.HAPPY && now >= happyUntil) state = State.IDLE;
        boolean sleepy = state == State.SLEEPY;
        boolean thinking = state == State.THINKING;
        boolean talking = state == State.TALKING;

        float cx = w / 2f;
        float bob = animate ? (float) Math.sin(t * 2.2) * h * 0.018f : 0;
        if (happy && animate) bob -= Math.abs((float) Math.sin(t * 10)) * h * 0.07f;
        float cy = h * 0.54f + bob;
        float rx = w * 0.40f;           // 胖脸：横向更宽
        float ry = h * 0.36f;
        float sq = squash;
        rx *= (1 + sq * 0.16f); ry *= (1 - sq * 0.18f);

        canvas.save();
        if (spinStart > 0 && animate) {
            float p = (now - spinStart) / 650f;
            if (p >= 1) spinStart = -1;
            else canvas.rotate(360f * p, cx, cy);
        }
        if (thinking && animate) canvas.rotate((float) Math.sin(t * 2.6) * 5f, cx, cy);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        // 影子
        paint.setColor(0x1A000000);
        canvas.drawOval(new RectF(cx - rx * 0.75f, cy + ry * 0.92f, cx + rx * 0.75f, cy + ry * 1.08f), paint);
        // 小耳朵
        paint.setColor(0xFFFFFFFF);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx - rx * 0.82f, cy - ry * 0.55f, rx * 0.22f, paint);
        canvas.drawCircle(cx + rx * 0.82f, cy - ry * 0.55f, rx * 0.22f, paint);
        paint.setColor(0xFFFFD6DE);
        canvas.drawCircle(cx - rx * 0.82f, cy - ry * 0.55f, rx * 0.11f, paint);
        canvas.drawCircle(cx + rx * 0.82f, cy - ry * 0.55f, rx * 0.11f, paint);
        // 白色圆胖脸 + 浅灰描边
        paint.setColor(0xFFFFFFFF);
        canvas.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, w * 0.012f));
        paint.setColor(0xFFE3E5E8);
        canvas.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), paint);
        paint.setStyle(Paint.Style.FILL);
        // 头顶小芽
        paint.setColor(0xFF4CAF7D);
        float sway = animate ? (float) Math.sin(t * 2.2) * rx * 0.05f : 0;
        Path sprout = new Path();
        sprout.moveTo(cx, cy - ry * 0.96f);
        sprout.quadTo(cx + sway, cy - ry * 1.18f, cx + rx * 0.20f + sway, cy - ry * 1.22f);
        sprout.quadTo(cx + rx * 0.05f + sway, cy - ry * 1.05f, cx, cy - ry * 0.96f);
        canvas.drawPath(sprout, paint);
        Path sprout2 = new Path();
        sprout2.moveTo(cx, cy - ry * 0.96f);
        sprout2.quadTo(cx + sway, cy - ry * 1.16f, cx - rx * 0.18f + sway, cy - ry * 1.20f);
        sprout2.quadTo(cx - rx * 0.04f + sway, cy - ry * 1.04f, cx, cy - ry * 0.96f);
        canvas.drawPath(sprout2, paint);
        // 腮红
        paint.setColor(0x66FF9FB2);
        canvas.drawOval(new RectF(cx - rx * 0.78f, cy + ry * 0.08f, cx - rx * 0.42f, cy + ry * 0.34f), paint);
        canvas.drawOval(new RectF(cx + rx * 0.42f, cy + ry * 0.08f, cx + rx * 0.78f, cy + ry * 0.34f), paint);
        // 眼睛
        float eyeY = cy - ry * 0.12f;
        float eyeDx = rx * 0.38f;
        float eyeR = Math.max(3f, rx * 0.075f);
        boolean blinking = now < blinkUntil;
        boolean winking = now < winkUntil;
        paint.setColor(0xFF222222);
        paint.setStrokeWidth(Math.max(2.5f, w * 0.016f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int side = -1; side <= 1; side += 2) {
            float ex = cx + side * eyeDx + (thinking ? 0 : lookX * rx * 0.06f);
            float ey = eyeY + (thinking ? -ry * 0.10f : lookY * ry * 0.05f);
            boolean closed = blinking || sleepy || happy || (winking && side > 0);
            if (closed) {
                paint.setStyle(Paint.Style.STROKE);
                if (happy && !sleepy) {
                    // 笑眼：上弯弧
                    canvas.drawArc(new RectF(ex - eyeR * 1.6f, ey - eyeR * 0.4f, ex + eyeR * 1.6f, ey + eyeR * 2.0f),
                        200, 140, false, paint);
                } else {
                    canvas.drawLine(ex - eyeR * 1.5f, ey, ex + eyeR * 1.5f, ey, paint);
                }
                paint.setStyle(Paint.Style.FILL);
            } else {
                canvas.drawCircle(ex, ey, eyeR, paint);
                paint.setColor(0xFFFFFFFF);
                canvas.drawCircle(ex + eyeR * 0.35f, ey - eyeR * 0.35f, eyeR * 0.32f, paint);
                paint.setColor(0xFF222222);
            }
        }
        // 嘴巴
        float mouthY = cy + ry * 0.30f;
        paint.setColor(0xFF222222);
        if (talking && animate) {
            float open = (0.35f + 0.65f * Math.abs((float) Math.sin(t * 14))) * ry * 0.16f;
            canvas.drawOval(new RectF(cx - rx * 0.11f, mouthY - open * 0.4f,
                cx + rx * 0.11f, mouthY + open), paint);
            paint.setColor(0xFFFF8FA3);
            canvas.drawOval(new RectF(cx - rx * 0.07f, mouthY + open * 0.35f,
                cx + rx * 0.07f, mouthY + open * 0.92f), paint);
        } else if (sleepy) {
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawCircle(cx, mouthY + ry * 0.04f, rx * 0.055f, paint);
            paint.setStyle(Paint.Style.FILL);
        } else {
            paint.setStyle(Paint.Style.STROKE);
            float smile = happy ? ry * 0.34f : ry * 0.22f;
            canvas.drawArc(new RectF(cx - rx * 0.20f, mouthY - smile * 0.55f,
                cx + rx * 0.20f, mouthY + smile * 0.75f), 25, 130, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        canvas.restore();

        // 思考点点 / 困了 Zzz / 爱心 / 冒泡台词
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xFF8A8A8E);
        text.setTextAlign(Paint.Align.CENTER);
        if (thinking) {
            text.setTextSize(h * 0.13f);
            int dots = 1 + (int) ((now / 380) % 3);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < dots; i++) sb.append("·");
            canvas.drawText(sb.toString(), cx + rx * 0.85f, cy - ry * 0.95f, text);
        }
        if (sleepy) {
            text.setTextSize(h * 0.12f);
            float drift = animate ? (float) Math.sin(t * 1.6) * h * 0.02f : 0;
            canvas.drawText("z", cx + rx * 0.85f, cy - ry * 0.85f + drift, text);
            text.setTextSize(h * 0.16f);
            canvas.drawText("Z", cx + rx * 1.02f, cy - ry * 1.08f + drift, text);
        }
        if (now < heartUntil) {
            text.setColor(0xFFFF6B8A);
            text.setTextSize(h * 0.20f);
            float rise = animate ? (1200 - (heartUntil - now)) / 1200f * h * 0.14f : 0;
            canvas.drawText("♥", cx + rx * 0.72f, cy - ry * 0.80f - rise, text);
        }
        if (bubble != null && now < bubbleUntil && w >= 140) {
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(0xFF111111);
            text.setColor(0xFFFFFFFF);
            text.setTextSize(Math.max(12f, h * 0.085f));
            float tw = text.measureText(bubble);
            float bw = Math.min(w - 8, tw + 28), bh = text.getTextSize() + 20;
            float bx = Math.max(4, Math.min(w - bw - 4, cx - bw / 2f));
            float by = Math.max(2, cy - ry - bh - h * 0.10f);
            canvas.drawRoundRect(new RectF(bx, by, bx + bw, by + bh), bh / 2, bh / 2, bg);
            canvas.drawText(bubble, bx + bw / 2f, by + bh / 2f + text.getTextSize() * 0.36f, text);
        }
    }
}
