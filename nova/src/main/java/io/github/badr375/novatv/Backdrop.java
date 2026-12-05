package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

/** The wallpaper: one bitmap scaled to the screen, with a short cross-fade when it changes. */
final class Backdrop extends View {
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint oldPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Rect src = new Rect();
    private final Rect dst = new Rect();
    private Bitmap bitmap;
    private Bitmap previous;
    private float fade = 1f;
    private ValueAnimator anim;

    Backdrop(Context c) {
        super(c);
    }

    void setBitmap(Bitmap b, boolean crossfade, long durationMs) {
        if (anim != null) anim.cancel();
        previous = crossfade ? bitmap : null;
        bitmap = b;
        if (previous == null) {
            fade = 1f;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(durationMs);
        anim.setInterpolator(Look.SMOOTH);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                fade = (float) a.getAnimatedValue();
                if (fade >= 1f) previous = null;
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        dst.set(0, 0, getWidth(), getHeight());
        if (previous != null && !previous.isRecycled() && fade < 1f) {
            src.set(0, 0, previous.getWidth(), previous.getHeight());
            canvas.drawBitmap(previous, src, dst, oldPaint);
        }
        if (bitmap != null && !bitmap.isRecycled()) {
            src.set(0, 0, bitmap.getWidth(), bitmap.getHeight());
            paint.setAlpha(Math.round(255 * fade));
            canvas.drawBitmap(bitmap, src, dst, paint);
        } else if (previous == null) {
            canvas.drawColor(0xFF05060F);
        }
    }
}
