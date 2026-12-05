package io.github.badr375.novatv;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * The line icons, drawn with a few strokes on a 24-unit grid in the style of SF Symbols. Drawing them in code keeps
 * them crisp at any size and costs no image memory.
 */
final class Glyph extends Drawable {
    static final int WIFI = 1;
    static final int ETHERNET = 2;
    static final int BLUETOOTH = 3;
    static final int DISPLAY = 4;
    static final int SOUND = 5;
    static final int INPUT = 6;
    static final int SETTINGS = 7;
    static final int HOME = 8;
    static final int APPS = 9;
    static final int PALETTE = 10;
    static final int CONTROL = 11;
    static final int TV = 12;
    static final int STAR = 13;
    static final int HIDE = 14;
    static final int INFO = 15;
    static final int MOVE = 16;
    static final int CHECK = 17;
    static final int OFFLINE = 18;
    static final int PLAY = 19;
    static final int PHOTO = 20;
    static final int BACK = 21;
    static final int CHEVRON = 22;
    static final int RESTORE = 23;
    static final int EYE = 24;

    private int kind;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();

    Glyph(int kind, int color) {
        this.kind = kind;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(1.8f);
        fill.setStyle(Paint.Style.FILL);
        setColor(color);
    }

    void setKind(int k) {
        if (kind == k) return;
        kind = k;
        invalidateSelf();
    }

    int kind() {
        return kind;
    }

    void setColor(int color) {
        stroke.setColor(color);
        fill.setColor(color);
        invalidateSelf();
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height());
        if (s <= 0) return;
        int save = c.save();
        c.translate(b.left + (b.width() - s) / 2f, b.top + (b.height() - s) / 2f);
        c.scale(s / 24f, s / 24f);
        path.reset();
        switch (kind) {
            case WIFI:
                for (float r : new float[]{4f, 8f, 12f}) {
                    oval.set(12 - r, 19.5f - r, 12 + r, 19.5f + r);
                    c.drawArc(oval, 225, 90, false, stroke);
                }
                c.drawCircle(12, 19.5f, 1.4f, fill);
                break;
            case OFFLINE:
                for (float r : new float[]{4f, 8f, 12f}) {
                    oval.set(12 - r, 19.5f - r, 12 + r, 19.5f + r);
                    c.drawArc(oval, 225, 90, false, stroke);
                }
                c.drawLine(5, 5, 19, 19, stroke);
                break;
            case ETHERNET:
                path.moveTo(5, 8);
                path.lineTo(19, 8);
                path.lineTo(19, 18);
                path.lineTo(5, 18);
                path.close();
                c.drawPath(path, stroke);
                c.drawLine(9, 14.5f, 9, 18, stroke);
                c.drawLine(12, 14.5f, 12, 18, stroke);
                c.drawLine(15, 14.5f, 15, 18, stroke);
                c.drawLine(10, 5, 14, 5, stroke);
                break;
            case BLUETOOTH:
                path.moveTo(7, 7.5f);
                path.lineTo(16.5f, 16);
                path.lineTo(12, 20);
                path.lineTo(12, 4);
                path.lineTo(16.5f, 8);
                path.lineTo(7, 16.5f);
                c.drawPath(path, stroke);
                break;
            case DISPLAY:
                oval.set(3, 4.5f, 21, 16);
                c.drawRoundRect(oval, 1.8f, 1.8f, stroke);
                c.drawLine(12, 16, 12, 19.5f, stroke);
                c.drawLine(8, 19.5f, 16, 19.5f, stroke);
                break;
            case TV:
                oval.set(3, 7, 21, 19);
                c.drawRoundRect(oval, 2f, 2f, stroke);
                c.drawLine(9, 3.5f, 12, 7, stroke);
                c.drawLine(15, 3.5f, 12, 7, stroke);
                break;
            case SOUND:
                path.moveTo(4, 9.5f);
                path.lineTo(7.5f, 9.5f);
                path.lineTo(11.5f, 6);
                path.lineTo(11.5f, 18);
                path.lineTo(7.5f, 14.5f);
                path.lineTo(4, 14.5f);
                path.close();
                c.drawPath(path, stroke);
                oval.set(10, 8.5f, 17, 15.5f);
                c.drawArc(oval, -50, 100, false, stroke);
                oval.set(8, 5, 21, 19);
                c.drawArc(oval, -50, 100, false, stroke);
                break;
            case INPUT:
                path.moveTo(3.5f, 8);
                path.lineTo(20.5f, 8);
                path.lineTo(20.5f, 12.5f);
                path.lineTo(17, 16.5f);
                path.lineTo(7, 16.5f);
                path.lineTo(3.5f, 12.5f);
                path.close();
                c.drawPath(path, stroke);
                c.drawLine(7.5f, 11.5f, 16.5f, 11.5f, stroke);
                break;
            case SETTINGS:
                c.drawCircle(12, 12, 3f, stroke);
                c.drawCircle(12, 12, 6.8f, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float x1 = 12 + (float) Math.cos(a) * 7.2f, y1 = 12 + (float) Math.sin(a) * 7.2f;
                    float x2 = 12 + (float) Math.cos(a) * 9.6f, y2 = 12 + (float) Math.sin(a) * 9.6f;
                    c.drawLine(x1, y1, x2, y2, stroke);
                }
                break;
            case HOME:
                path.moveTo(3.5f, 11.5f);
                path.lineTo(12, 4);
                path.lineTo(20.5f, 11.5f);
                path.moveTo(6, 9.5f);
                path.lineTo(6, 20);
                path.lineTo(18, 20);
                path.lineTo(18, 9.5f);
                path.moveTo(10, 20);
                path.lineTo(10, 15);
                path.lineTo(14, 15);
                path.lineTo(14, 20);
                c.drawPath(path, stroke);
                break;
            case APPS:
                for (int y = 0; y < 3; y++) {
                    for (int x = 0; x < 3; x++) c.drawCircle(6 + 6 * x, 6 + 6 * y, 1.7f, fill);
                }
                break;
            case PALETTE:
                c.drawCircle(12, 12, 8.5f, stroke);
                c.drawCircle(8.3f, 10, 1.4f, fill);
                c.drawCircle(12, 7.6f, 1.4f, fill);
                c.drawCircle(15.7f, 10, 1.4f, fill);
                c.drawCircle(9.4f, 14.6f, 1.4f, fill);
                break;
            case CONTROL:
                oval.set(3.5f, 5, 20.5f, 11);
                c.drawRoundRect(oval, 3, 3, stroke);
                c.drawCircle(17.5f, 8, 1.6f, fill);
                oval.set(3.5f, 13, 20.5f, 19);
                c.drawRoundRect(oval, 3, 3, stroke);
                c.drawCircle(6.5f, 16, 1.6f, fill);
                break;
            case STAR:
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + Math.PI / 5 * i;
                    float r = i % 2 == 0 ? 9f : 4f;
                    float x = 12 + (float) Math.cos(a) * r, y = 12.8f + (float) Math.sin(a) * r;
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                c.drawPath(path, stroke);
                break;
            case HIDE:
                path.moveTo(3, 12);
                path.quadTo(12, 3.5f, 21, 12);
                path.quadTo(12, 20.5f, 3, 12);
                c.drawPath(path, stroke);
                c.drawCircle(12, 12, 2.6f, stroke);
                c.drawLine(5, 19, 19, 5, stroke);
                break;
            case INFO:
                c.drawCircle(12, 12, 9, stroke);
                c.drawLine(12, 11, 12, 16.5f, stroke);
                c.drawCircle(12, 7.8f, 1.2f, fill);
                break;
            case MOVE:
                c.drawLine(12, 3.5f, 12, 20.5f, stroke);
                c.drawLine(3.5f, 12, 20.5f, 12, stroke);
                path.moveTo(9.5f, 6);
                path.lineTo(12, 3.5f);
                path.lineTo(14.5f, 6);
                path.moveTo(9.5f, 18);
                path.lineTo(12, 20.5f);
                path.lineTo(14.5f, 18);
                path.moveTo(6, 9.5f);
                path.lineTo(3.5f, 12);
                path.lineTo(6, 14.5f);
                path.moveTo(18, 9.5f);
                path.lineTo(20.5f, 12);
                path.lineTo(18, 14.5f);
                c.drawPath(path, stroke);
                break;
            case CHECK:
                path.moveTo(5, 12.5f);
                path.lineTo(10, 17);
                path.lineTo(19, 7.5f);
                c.drawPath(path, stroke);
                break;
            case PLAY:
                path.moveTo(8, 5.5f);
                path.lineTo(18.5f, 12);
                path.lineTo(8, 18.5f);
                path.close();
                c.drawPath(path, stroke);
                break;
            case PHOTO:
                oval.set(3.5f, 5, 20.5f, 19);
                c.drawRoundRect(oval, 2f, 2f, stroke);
                path.moveTo(4, 17);
                path.lineTo(9.5f, 11.5f);
                path.lineTo(13, 15);
                path.lineTo(15.5f, 12.5f);
                path.lineTo(20, 17);
                c.drawPath(path, stroke);
                c.drawCircle(15.5f, 8.8f, 1.3f, fill);
                break;
            case CHEVRON:
                path.moveTo(9, 5.5f);
                path.lineTo(15.5f, 12);
                path.lineTo(9, 18.5f);
                c.drawPath(path, stroke);
                break;
            case RESTORE:
                oval.set(4.5f, 4.5f, 19.5f, 19.5f);
                c.drawArc(oval, -150, 300, false, stroke);
                path.moveTo(4.2f, 5.2f);
                path.lineTo(5.2f, 9.6f);
                path.lineTo(9.4f, 8.4f);
                c.drawPath(path, stroke);
                break;
            case EYE:
                path.moveTo(3, 12);
                path.quadTo(12, 3.5f, 21, 12);
                path.quadTo(12, 20.5f, 3, 12);
                c.drawPath(path, stroke);
                c.drawCircle(12, 12, 2.6f, fill);
                break;
            case BACK:
                path.moveTo(14.5f, 5.5f);
                path.lineTo(8, 12);
                path.lineTo(14.5f, 18.5f);
                c.drawPath(path, stroke);
                break;
            default:
                break;
        }
        c.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
        stroke.setAlpha(alpha);
        fill.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        stroke.setColorFilter(cf);
        fill.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
