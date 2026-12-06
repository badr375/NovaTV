package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * The cinematic Top Shelf: the focused app's artwork, full screen behind everything, with the soft top shade of the
 * reference. It cross-fades between apps, drifts slowly when Motion is Slow Pan, and in grid mode turns into the
 * blurred, dimmed and slightly enlarged backdrop of the app grid. One or two bitmaps per frame; nothing runs while
 * the pan is off and nothing changes.
 */
final class ShelfView extends View {
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint fill = new Paint();
    private final Paint top = new Paint(Paint.DITHER_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private ShelfRenderer.Shelf current;
    private ShelfRenderer.Shelf previous;
    private Bitmap wallpaperDeep;
    private float fade = 1f;
    private float dim;
    private float previousDim;
    private float grid;
    private float pan = 0.5f;
    private boolean panOn;
    private ValueAnimator fadeAnim;
    private ValueAnimator gridAnim;
    private ValueAnimator panAnim;

    ShelfView(Context c) {
        super(c);
    }

    ShelfRenderer.Shelf current() {
        return current;
    }

    /** The wallpaper's deep blur, behind the grid when the Top Shelf shows the wallpaper. */
    void setWallpaperDeep(Bitmap b) {
        wallpaperDeep = b;
        invalidate();
    }

    void show(ShelfRenderer.Shelf s, float dimAlpha, boolean animate) {
        if (s == current && dimAlpha == dim) return;
        // A new image drifts again; then everything rests.
        if (panOn && s != current) startDrift();
        if (fadeAnim != null) fadeAnim.cancel();
        previous = current;
        previousDim = dim;
        current = s;
        dim = dimAlpha;
        reportRect();
        if (!animate || previous == current) {
            previous = null;
            fade = 1f;
            invalidate();
            return;
        }
        fade = 0f;
        fadeAnim = ValueAnimator.ofFloat(0f, 1f);
        fadeAnim.setDuration(Look.get().ms(800));
        fadeAnim.setInterpolator(Look.SMOOTH);
        fadeAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                fade = (float) a.getAnimatedValue();
                if (fade >= 1f) previous = null;
                invalidate();
            }
        });
        fadeAnim.start();
    }

    /**
     * Where the sharp Top Shelf image is drawn now: glass bends exactly what is behind it. Called whenever the pan or
     * the grid zoom moves it, never from a draw.
     */
    private void reportRect() {
        int w = getWidth(), h = getHeight();
        if (w <= 0) return;
        if (current == null) {
            Glass.setBaseRect(0, 0, w, h);
            return;
        }
        float zoom = (panOn ? 1.06f : 1f) + 0.08f * grid;
        float panX = panOn ? pan : 0.5f;
        float ew = w * zoom, eh = h * zoom, slack = ew - w;
        float x = -slack / 2f + (panX - 0.5f) * slack, y = -(eh - h) / 2f;
        Glass.setBaseRect(x, y, x + ew, y + eh);
    }

    /** 0 = Home, 1 = grid (blurred, dimmed, enlarged). */
    void setGrid(boolean on, boolean animate) {
        float target = on ? 1f : 0f;
        if (gridAnim != null) gridAnim.cancel();
        if (!animate) {
            grid = target;
            invalidate();
            return;
        }
        gridAnim = ValueAnimator.ofFloat(grid, target);
        gridAnim.setDuration(Look.get().ms(550));
        gridAnim.setInterpolator(Look.EASE_OUT);
        gridAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                grid = (float) a.getAnimatedValue();
                reportRect();
                invalidate();
            }
        });
        gridAnim.start();
    }

    /**
     * The slow drift of Motion: Slow Pan. It runs only while the Home Screen is on screen, and only for a while after
     * each new image (24 s): at rest, nothing is drawn.
     */
    void setPanning(boolean on) {
        on = on && !Look.get().reduceMotion;
        if (on == panOn) return;
        panOn = on;
        if (panAnim != null) panAnim.cancel();
        panAnim = null;
        if (on) startDrift();
        reportRect();
        invalidate();
    }

    private boolean driftRight = true;

    private void startDrift() {
        if (panAnim != null) panAnim.cancel();
        float target = driftRight ? 0.85f : 0.15f;
        driftRight = !driftRight;
        panAnim = ValueAnimator.ofFloat(pan, target);
        panAnim.setDuration(24000);
        panAnim.setInterpolator(Look.SMOOTH);
        panAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                pan = (float) a.getAnimatedValue();
                if (grid < 1f) {
                    reportRect();
                    invalidate();
                }
            }
        });
        panAnim.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        top.setShader(new LinearGradient(0, 0, 0, Px.f(260), 0x47000000, 0x00000000, Shader.TileMode.CLAMP));
        reportRect();
    }

    private void drawImage(Canvas c, Bitmap b, int alpha, float zoom, float panX) {
        if (b == null || b.isRecycled() || alpha <= 0) return;
        int w = getWidth(), h = getHeight();
        src.set(0, 0, b.getWidth(), b.getHeight());
        float ew = w * zoom, eh = h * zoom;
        float slack = ew - w;
        float x = -slack / 2f + (panX - 0.5f) * slack, y = -(eh - h) / 2f;
        dst.set(x, y, x + ew, y + eh);
        paint.setAlpha(alpha);
        c.drawBitmap(b, src, dst, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        // Slow Pan works inside a 6% enlargement; the grid adds the reference 8%.
        float zoom = (panOn ? 1.06f : 1f) + 0.08f * grid;
        float panX = panOn ? pan : 0.5f;
        int sharp = Math.round(255 * (1f - grid));
        int deep = Math.round(255 * grid);
        if (previous != null && fade < 1f) {
            // Fading to the wallpaper: the old image fades out itself; otherwise the new one covers it.
            int pa = current == null ? Math.round(255 * (1f - fade)) : 255;
            if (pa < 255) c.saveLayerAlpha(0, 0, w, h, pa);
            drawImage(c, previous.image, sharp, zoom, panX);
            drawImage(c, previous.deep, deep, zoom, 0.5f);
            dimLayer(c, previousDim * (1f - grid), w, h);
            if (pa < 255) c.restore();
        }
        int a = Math.round(255 * fade);
        if (current != null) {
            if (a < 255) c.saveLayerAlpha(0, 0, w, h, a);
            drawImage(c, current.image, sharp, zoom, panX);
            drawImage(c, current.deep, deep, zoom, 0.5f);
            dimLayer(c, dim * (1f - grid), w, h);
            if (a < 255) c.restore();
        } else if (wallpaperDeep != null && grid > 0f) {
            drawImage(c, wallpaperDeep, Math.round(deep * fade), zoom, 0.5f);
        }
        if (grid > 0f) {
            // brightness(.5) of the reference's grid backdrop.
            fill.setColor(0xFF000000);
            fill.setAlpha(Math.round(128 * grid));
            c.drawRect(0, 0, w, h, fill);
        }
        if (grid < 1f) {
            top.setAlpha(Math.round(255 * (1f - grid)));
            c.drawRect(0, 0, w, Px.f(260), top);
        }
    }

    private void dimLayer(Canvas c, float alpha, int w, int h) {
        if (alpha <= 0f) return;
        fill.setColor(0xFF000000);
        fill.setAlpha(Math.round(255 * alpha));
        c.drawRect(0, 0, w, h, fill);
    }

    @Override
    protected void onDetachedFromWindow() {
        for (ValueAnimator v : new ValueAnimator[]{fadeAnim, gridAnim, panAnim}) if (v != null) v.cancel();
        panOn = false;
        super.onDetachedFromWindow();
    }

}
