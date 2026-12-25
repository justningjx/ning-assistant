package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * 统一的极简线条图标（Canvas 绘制，零依赖）。
 * 风格与 Muse 一致：圆角线条，未选中灰色描边，选中黑色填充/加粗。
 * 坐标系 24x24，绘制时按 View 尺寸缩放。
 */
public class Icons extends View {
    private String name;
    private int color;
    private boolean filled;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    public Icons(Context c, String name, int color, boolean filled) {
        super(c);
        this.name = name; this.color = color; this.filled = filled;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
    }
    public void setIcon(String name, int color, boolean filled) {
        this.name = name; this.color = color; this.filled = filled; invalidate();
    }

    private float s; // scale: px per unit
    private float u(float v) { return v * s; }
    private void line(Canvas c, float x1, float y1, float x2, float y2) {
        c.drawLine(u(x1), u(y1), u(x2), u(y2), stroke);
    }
    private void circle(Canvas c, float cx, float cy, float r, boolean f) {
        c.drawCircle(u(cx), u(cy), u(r), f ? fill : stroke);
    }
    private void rrect(Canvas c, float l, float t, float r, float b, float rad, boolean f) {
        c.drawRoundRect(new RectF(u(l), u(t), u(r), u(b)), u(rad), u(rad), f ? fill : stroke);
    }
    private void path(Canvas c, Path p, boolean f) { c.drawPath(p, f ? fill : stroke); }
    private Path poly(float... pts) {
        Path p = new Path();
        p.moveTo(u(pts[0]), u(pts[1]));
        for (int i = 2; i < pts.length; i += 2) p.lineTo(u(pts[i]), u(pts[i + 1]));
        return p;
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float size = Math.min(getWidth(), getHeight());
        s = size / 24f;
        c.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        stroke.setColor(color);
        stroke.setStrokeWidth(Math.max(1.6f, u(filled ? 2.1f : 1.8f)));
        fill.setColor(color);
        switch (name) {
            case "chat": { // 对话气泡
                Path p = new Path();
                p.moveTo(u(4), u(5));
                p.lineTo(u(20), u(5)); p.quadTo(u(21.5f), u(5), u(21.5f), u(7));
                p.lineTo(u(21.5f), u(15)); p.quadTo(u(21.5f), u(17), u(19.5f), u(17));
                p.lineTo(u(10), u(17)); p.lineTo(u(5), u(20.5f)); p.lineTo(u(5), u(17));
                p.lineTo(u(4.5f), u(17)); p.quadTo(u(2.5f), u(17), u(2.5f), u(15));
                p.lineTo(u(2.5f), u(7)); p.quadTo(u(2.5f), u(5), u(4), u(5));
                p.close();
                if (filled) {
                    path(c, p, true);
                    fill.setColor(0xFFFFFFFF);
                    circle(c, 8, 11, 1.15f, true); circle(c, 12, 11, 1.15f, true); circle(c, 16, 11, 1.15f, true);
                    fill.setColor(color);
                } else {
                    path(c, p, false);
                    circle(c, 8, 11, 1.05f, true); circle(c, 12, 11, 1.05f, true); circle(c, 16, 11, 1.05f, true);
                }
                break;
            }
            case "feed": // 报纸/动态
                rrect(c, 3.5f, 5, 17.5f, 19, 2, filled);
                path(c, poly(17.5f, 8, 20.5f, 8, 20.5f, 17.5f, 19, 19), false);
                if (!filled) {
                    line(c, 6.5f, 9, 14.5f, 9); line(c, 6.5f, 12.5f, 14.5f, 12.5f); line(c, 6.5f, 16, 11.5f, 16);
                } else {
                    int old = stroke.getColor(); stroke.setColor(0xFFFFFFFF);
                    line(c, 6.5f, 9, 14.5f, 9); line(c, 6.5f, 12.5f, 14.5f, 12.5f); line(c, 6.5f, 16, 11.5f, 16);
                    stroke.setColor(old);
                }
                break;
            case "bulb": // 灯泡/点子
                circle(c, 12, 9.5f, 5.5f, filled);
                line(c, 9.5f, 16.5f, 14.5f, 16.5f);
                line(c, 10.2f, 19.5f, 13.8f, 19.5f);
                if (!filled) { /* 灯丝 */ path(c, poly(10, 12, 12, 8.5f, 14, 12), false); }
                break;
            case "goal": // 方框对勾/目标
                rrect(c, 4, 4, 20, 20, 5, filled);
                if (filled) { int old = stroke.getColor(); stroke.setColor(0xFFFFFFFF);
                    path(c, poly(8, 12.5f, 11, 15.5f, 16.5f, 9), false); stroke.setColor(old); }
                else path(c, poly(8, 12.5f, 11, 15.5f, 16.5f, 9), false);
                break;
            case "connect": // 互联：两个相扣的圆
                circle(c, 9, 12, 5.2f, false);
                circle(c, 15, 12, 5.2f, false);
                if (filled) { circle(c, 9, 12, 1.6f, true); circle(c, 15, 12, 1.6f, true); }
                break;
            case "library": // 资源库：叠层
                path(c, poly(12, 4, 20.5f, 8.5f, 12, 13, 3.5f, 8.5f, 12, 4), filled);
                path(c, poly(4, 12.5f, 12, 16.8f, 20, 12.5f), false);
                path(c, poly(4, 16.5f, 12, 20.8f, 20, 16.5f), false);
                break;
            case "plug": // 连接器：插头
                line(c, 9, 3.5f, 9, 8); line(c, 15, 3.5f, 15, 8);
                path(c, poly(6, 8, 18, 8, 18, 12, 15, 15.5f, 9, 15.5f, 6, 12, 6, 8), filled);
                line(c, 12, 15.5f, 12, 20.5f);
                break;
            case "space": // 创建空间：方框加号
                rrect(c, 4, 4, 20, 20, 5, filled);
                if (filled) { int old = stroke.getColor(); stroke.setColor(0xFFFFFFFF);
                    line(c, 12, 8.5f, 12, 15.5f); line(c, 8.5f, 12, 15.5f, 12); stroke.setColor(old); }
                else { line(c, 12, 8.5f, 12, 15.5f); line(c, 8.5f, 12, 15.5f, 12); }
                break;
            case "sidechat": // 旁聊：小气泡
                circle(c, 12, 11, 6.5f, false);
                path(c, poly(8, 16, 6.5f, 20, 11, 17.2f), false);
                circle(c, 9.5f, 11, 0.95f, true); circle(c, 14.5f, 11, 0.95f, true);
                break;
            case "menu":
                line(c, 4.5f, 7.5f, 19.5f, 7.5f); line(c, 4.5f, 16.5f, 19.5f, 16.5f);
                break;
            case "phone": {
                Path p = new Path();
                p.moveTo(u(6.5f), u(4)); p.lineTo(u(9.5f), u(4));
                p.lineTo(u(11), u(9)); p.lineTo(u(8.8f), u(11));
                p.quadTo(u(10.5f), u(14.5f), u(13.5f), u(15.8f));
                p.lineTo(u(15.5f), u(13.8f)); p.lineTo(u(20), u(15.2f));
                p.lineTo(u(20), u(18.2f)); p.quadTo(u(20), u(20), u(18.2f), u(20));
                p.quadTo(u(8), u(19.5f), u(4.2f), u(6.2f));
                p.quadTo(u(4), u(4.2f), u(6.5f), u(4)); p.close();
                path(c, p, filled);
                break;
            }
            case "gift":
                rrect(c, 4.5f, 10, 19.5f, 20, 1.5f, false);
                line(c, 3.5f, 7, 20.5f, 7); line(c, 3.5f, 10, 20.5f, 10);
                line(c, 12, 7, 12, 20);
                circle(c, 9, 4.8f, 2.1f, false); circle(c, 15, 4.8f, 2.1f, false);
                break;
            case "plus":
                line(c, 12, 5.5f, 12, 18.5f); line(c, 5.5f, 12, 18.5f, 12);
                break;
            case "mic": { // v0.7.6 照Ning：窄胶囊麦头 + U形托 + 短杆
                stroke.setStrokeWidth(Math.max(1.8f, u(2.0f)));
                rrect(c, 9.4f, 2.8f, 14.6f, 13.8f, 2.6f, filled);
                Path arc = new Path();
                arc.addArc(new RectF(u(5.6f), u(7.5f), u(18.4f), u(19.5f)), 0, 180);
                path(c, arc, false);
                line(c, 12, 19.5f, 12, 21.8f);
                break;
            }
            case "send":
                circle(c, 12, 12, 9, true);
                int old = stroke.getColor(); stroke.setColor(0xFFFFFFFF);
                path(c, poly(12, 16.5f, 12, 8), false);
                path(c, poly(8, 11.5f, 12, 7.5f, 16, 11.5f), false);
                stroke.setColor(old);
                break;
            case "gear": { // 8 齿齿轮轮廓 + 中心圆（与 Muse 设置图标一致）
                Path g = new Path();
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4 - Math.PI / 2;
                    double[] angs = {a - 0.30, a - 0.17, a + 0.17, a + 0.30};
                    float[] rads = {7.1f, 9.2f, 9.2f, 7.1f};
                    for (int k = 0; k < 4; k++) {
                        float x = 12 + (float) Math.cos(angs[k]) * rads[k];
                        float y = 12 + (float) Math.sin(angs[k]) * rads[k];
                        if (i == 0 && k == 0) g.moveTo(u(x), u(y)); else g.lineTo(u(x), u(y));
                    }
                    double na = a + Math.PI / 4;
                    float mx = 12 + (float) Math.cos(a + 0.30 + (Math.PI / 4 - 0.60) / 2) * 7.1f;
                    float my = 12 + (float) Math.sin(a + 0.30 + (Math.PI / 4 - 0.60) / 2) * 7.1f;
                    float ex = 12 + (float) Math.cos(na - 0.30) * 7.1f;
                    float ey = 12 + (float) Math.sin(na - 0.30) * 7.1f;
                    g.quadTo(u(mx), u(my), u(ex), u(ey));
                }
                g.close();
                stroke.setStrokeWidth(Math.max(1.6f, u(1.7f)));
                path(c, g, false);
                circle(c, 12, 12, 3.1f, false);
                break;
            }
            case "search":
                stroke.setStrokeWidth(Math.max(1.8f, u(2.0f)));
                circle(c, 10.3f, 10.3f, 6.1f, false);
                line(c, 15.0f, 15.0f, 20.3f, 20.3f);
                break;
            case "compose": { // 圆角方框（右上开口）+ 斜铅笔，与 Muse 新建图标一致
                stroke.setStrokeWidth(Math.max(1.6f, u(1.8f)));
                Path box = new Path();
                box.moveTo(u(20), u(13.8f));
                box.lineTo(u(20), u(17.4f));
                box.quadTo(u(20), u(20), u(17.4f), u(20));
                box.lineTo(u(6.6f), u(20));
                box.quadTo(u(4), u(20), u(4), u(17.4f));
                box.lineTo(u(4), u(6.6f));
                box.quadTo(u(4), u(4), u(6.6f), u(4));
                box.lineTo(u(10.6f), u(4));
                path(c, box, false);
                Path pen = new Path();
                pen.moveTo(u(8.1f), u(15.9f));
                pen.lineTo(u(9.0f), u(12.7f));
                pen.lineTo(u(16.6f), u(5.1f));
                pen.quadTo(u(17.6f), u(4.1f), u(18.6f), u(5.1f));
                pen.lineTo(u(18.9f), u(5.4f));
                pen.quadTo(u(19.9f), u(6.4f), u(18.9f), u(7.4f));
                pen.lineTo(u(11.3f), u(15.0f));
                pen.close();
                path(c, pen, false);
                line(c, 15.1f, 6.6f, 17.4f, 8.9f);
                break;
            }
            case "image":
                rrect(c, 3.5f, 5, 20.5f, 19, 2.5f, false);
                circle(c, 9, 10, 1.8f, false);
                path(c, poly(4.5f, 17.5f, 10, 12.5f, 13.5f, 15.5f, 16, 13.5f, 19.5f, 17.5f), false);
                break;
            case "file":
                path(c, poly(7, 3.5f, 14, 3.5f, 18, 7.5f, 18, 20.5f, 7, 20.5f, 7, 3.5f), false);
                path(c, poly(14, 3.5f, 14, 8, 18, 8), false);
                line(c, 10, 13, 15.5f, 13); line(c, 10, 16.5f, 15.5f, 16.5f);
                break;
            case "speaker":
                path(c, poly(4.5f, 10, 8.5f, 10, 14, 5.5f, 14, 18.5f, 8.5f, 14, 4.5f, 14, 4.5f, 10), filled);
                Path a1 = new Path(); a1.addArc(new RectF(u(13), u(8), u(20), u(16)), -55, 110); path(c, a1, false);
                Path a2 = new Path(); a2.addArc(new RectF(u(11.5f), u(5.5f), u(22), u(18.5f)), -55, 110); path(c, a2, false);
                break;
            case "speakerOff":
                path(c, poly(4.5f, 10, 8.5f, 10, 14, 5.5f, 14, 18.5f, 8.5f, 14, 4.5f, 14, 4.5f, 10), filled);
                line(c, 16.5f, 9.5f, 21, 14.5f); line(c, 21, 9.5f, 16.5f, 14.5f);
                break;
            case "star": {
                Path p = new Path();
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float r = (i % 2 == 0) ? 8.5f : 3.6f;
                    float x = 12 + (float) Math.cos(a) * r, y = 12.5f + (float) Math.sin(a) * r;
                    if (i == 0) p.moveTo(u(x), u(y)); else p.lineTo(u(x), u(y));
                }
                p.close(); path(c, p, filled);
                break;
            }
            case "sun":
                circle(c, 12, 12, 4, filled);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    line(c, 12 + (float) Math.cos(a) * 6.2f, 12 + (float) Math.sin(a) * 6.2f,
                            12 + (float) Math.cos(a) * 8.6f, 12 + (float) Math.sin(a) * 8.6f);
                }
                break;
            case "note":
                path(c, poly(6, 4, 18, 4, 18, 20, 6, 20, 6, 4), false);
                line(c, 9, 9, 15, 9); line(c, 9, 13, 15, 13); line(c, 9, 17, 12.5f, 17);
                break;
            case "share":
                path(c, poly(12, 15, 12, 4), false);
                path(c, poly(8, 7.5f, 12, 3.5f, 16, 7.5f), false);
                path(c, poly(6, 12, 6, 20, 18, 20, 18, 12), false);
                break;
            case "back":
                path(c, poly(15, 5, 8, 12, 15, 19), false);
                break;
            case "check":
                path(c, poly(5, 13, 10, 18, 19, 6.5f), false);
                break;
            case "heart": {
                Path p = new Path();
                p.moveTo(u(12), u(20));
                p.cubicTo(u(4), u(14.5f), u(3.5f), u(9), u(6.8f), u(6.2f));
                p.cubicTo(u(9.2f), u(4.2f), u(12), u(6.5f), u(12), u(8.5f));
                p.cubicTo(u(12), u(6.5f), u(14.8f), u(4.2f), u(17.2f), u(6.2f));
                p.cubicTo(u(20.5f), u(9), u(20), u(14.5f), u(12), u(20));
                p.close(); path(c, p, filled);
                break;
            }
            case "chevron":
                path(c, poly(10, 5, 17, 12, 10, 19), false);
                break;
            case "wallet":
                rrect(c, 3.5f, 6, 20.5f, 18, 3, false);
                path(c, poly(3.5f, 9.5f, 20.5f, 9.5f), false);
                circle(c, 16.8f, 14.5f, 1.2f, true);
                break;
            case "lock":
                rrect(c, 5.5f, 10.5f, 18.5f, 20, 2.5f, false);
                Path sh = new Path(); sh.addArc(new RectF(u(8), u(4), u(16), u(13)), 180, 180); path(c, sh, false);
                circle(c, 12, 15, 1.5f, true);
                break;
            case "shield":
                path(c, poly(12, 3.5f, 19, 6, 19, 12, 12, 20.5f, 5, 12, 5, 6, 12, 3.5f), false);
                path(c, poly(9, 12, 11.2f, 14.2f, 15.5f, 9.5f), false);
                break;
            case "bell":
                path(c, poly(6, 16.5f, 6, 10, 12, 5, 18, 10, 18, 16.5f, 19.5f, 18.5f, 4.5f, 18.5f, 6, 16.5f), false);
                path(c, poly(10, 20.5f, 14, 20.5f), false);
                break;
            case "globe":
                circle(c, 12, 12, 8.5f, false);
                line(c, 3.5f, 12, 20.5f, 12);
                Path e1 = new Path(); e1.addArc(new RectF(u(8), u(3.5f), u(16), u(20.5f)), 90, 180); path(c, e1, false);
                Path e2 = new Path(); e2.addArc(new RectF(u(8), u(3.5f), u(16), u(20.5f)), -90, 180); path(c, e2, false);
                break;
            case "device":
                rrect(c, 7, 3.5f, 17, 20.5f, 2.5f, false);
                line(c, 10.5f, 18, 13.5f, 18);
                break;
            case "ticket":
                rrect(c, 3.5f, 7, 20.5f, 17, 2.5f, false);
                line(c, 15, 7, 15, 17);
                circle(c, 9, 12, 1.3f, true);
                break;
            case "help":
                circle(c, 12, 12, 8.5f, false);
                path(c, poly(9.5f, 9.5f, 12, 7.5f, 14.5f, 9.5f, 12, 12.5f, 12, 15), false);
                circle(c, 12, 17.8f, 1.1f, true);
                break;
            case "logout":
                path(c, poly(14, 5, 6, 5, 6, 19, 14, 19), false);
                line(c, 10.5f, 12, 20, 12);
                path(c, poly(16.5f, 8.5f, 20, 12, 16.5f, 15.5f), false);
                break;
            case "key":
                circle(c, 8.5f, 15.5f, 4.5f, false);
                line(c, 12, 12, 20, 4);
                line(c, 16.5f, 7.5f, 19.5f, 10.5f);
                break;
            case "hangup": { // v0.7.6 照Ning：红色实心电话听筒（横置），不是弧线
                Path hp = new Path();
                // 听筒主体：上凸弧带 + 两端耳机块下垂，整体实心填充
                hp.moveTo(u(3.2f), u(10.2f));
                hp.quadTo(u(3.2f), u(7.6f), u(6.2f), u(7.0f));
                hp.quadTo(u(12), u(5.4f), u(17.8f), u(7.0f));
                hp.quadTo(u(20.8f), u(7.6f), u(20.8f), u(10.2f));
                hp.lineTo(u(20.8f), u(13.4f));
                hp.quadTo(u(20.8f), u(15.2f), u(19.0f), u(15.2f));
                hp.lineTo(u(16.6f), u(15.2f));
                hp.quadTo(u(15.2f), u(15.2f), u(15.0f), u(13.8f));
                hp.quadTo(u(12), u(12.6f), u(9.0f), u(13.8f));
                hp.quadTo(u(8.8f), u(15.2f), u(7.4f), u(15.2f));
                hp.lineTo(u(5.0f), u(15.2f));
                hp.quadTo(u(3.2f), u(15.2f), u(3.2f), u(13.4f));
                hp.close();
                path(c, hp, true);
                break;
            }
            case "micOff": { // v0.7.6 同mic形状 + 斜杠（静音）
                stroke.setStrokeWidth(Math.max(1.8f, u(2.0f)));
                rrect(c, 9.4f, 2.8f, 14.6f, 13.8f, 2.6f, false);
                Path marc = new Path();
                marc.addArc(new RectF(u(5.6f), u(7.5f), u(18.4f), u(19.5f)), 0, 180);
                path(c, marc, false);
                line(c, 12, 19.5f, 12, 21.8f);
                line(c, 4, 4, 20, 20);
                break;
            }
            case "expand": { // v0.7.6 照Ning：右上↗ + 左下↙ 向外展开
                stroke.setStrokeWidth(Math.max(2.0f, u(2.2f)));
                line(c, 13.8f, 10.2f, 19.6f, 4.4f);
                path(c, poly(14.2f, 4.4f, 19.6f, 4.4f, 19.6f, 9.8f), false);
                line(c, 10.2f, 13.8f, 4.4f, 19.6f);
                path(c, poly(9.8f, 19.6f, 4.4f, 19.6f, 4.4f, 14.2f), false);
                break;
            }
            case "collapse": { // v0.7.6 照Ning截图：右上箭头指向左下↙ + 左下箭头指向右上↗ 向内收起
                stroke.setStrokeWidth(Math.max(2.0f, u(2.2f)));
                line(c, 19.6f, 4.4f, 13.8f, 10.2f);
                path(c, poly(18.8f, 10.2f, 13.8f, 10.2f, 13.8f, 5.2f), false);
                line(c, 4.4f, 19.6f, 10.2f, 13.8f);
                path(c, poly(5.2f, 13.8f, 10.2f, 13.8f, 10.2f, 18.8f), false);
                break;
            }
            case "play": // 播放三角
                path(c, poly(9, 6, 18.5f, 12, 9, 18, 9, 6), true);
                break;
            case "stop": // 停止方块
                rrect(c, 7, 7, 17, 17, 2, true);
                break;
            case "close": // X 关闭
                line(c, 6, 6, 18, 18); line(c, 18, 6, 6, 18);
                break;
            case "list": // 活动列表：点+线
                circle(c, 5.5f, 7, 1.1f, true); circle(c, 5.5f, 12, 1.1f, true); circle(c, 5.5f, 17, 1.1f, true);
                line(c, 10, 7, 20, 7); line(c, 10, 12, 20, 12); line(c, 10, 17, 20, 17);
                break;
            case "monitor": // 显示器
                rrect(c, 3.5f, 5, 20.5f, 16.5f, 2, false);
                line(c, 9, 20.5f, 15, 20.5f); line(c, 12, 16.5f, 12, 20.5f);
                break;
            case "clock": // 时钟
                circle(c, 12, 12, 8.5f, false);
                path(c, poly(12, 7.5f, 12, 12, 15.5f, 14), false);
                break;
            case "fingerprint": // 指纹：同心弧
                { Path fp1=new Path(); fp1.addArc(new RectF(u(5),u(4.5f),u(19),u(19.5f)),180,270); path(c,fp1,false);
                  Path fp2=new Path(); fp2.addArc(new RectF(u(8),u(7.5f),u(16),u(18)),180,300); path(c,fp2,false);
                  Path fp3=new Path(); fp3.addArc(new RectF(u(10.5f),u(10),u(14.5f),u(16.5f)),180,270); path(c,fp3,false);
                  line(c, 12, 13.5f, 12, 19); }
                break;
            case "pencil": // 编辑铅笔
                path(c, poly(5, 19, 6.2f, 14.8f, 16.5f, 4.5f, 19.5f, 7.5f, 9.2f, 17.8f, 5, 19), false);
                line(c, 14.5f, 6.5f, 17.5f, 9.5f);
                break;
            default:
                circle(c, 12, 12, 7, false);
        }
    }
}
