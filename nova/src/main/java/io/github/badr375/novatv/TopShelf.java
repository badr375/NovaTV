package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

/**
 * Top Shelf. With no live content to show, tvOS fills the top of the Home Screen with the focused Dock app's image,
 * flipped and blurred; NovaTV does the same with the app's artwork. The ambient image is a few dozen pixels, built once
 * per app ({@link AppCatalog#ambient}) with its edges already faded, so this view draws one filtered bitmap
 * (two while cross-fading).
 */
final class TopShelf extends View {
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint oldPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Rect src = new Rect();
    private final Rect dst = new Rect();
    private Bitmap current;
    private Bitmap previous;
    private float fade = 1f;
    private float strength = 1f;
    private ValueAnimator anim;

    TopShelf(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    /** How strongly the colour washes the top: lighter over light wallpapers. */
    void setStrength(float s) {
        strength = s;
        invalidate();
    }

    void show(Bitmap b) {
        if (b == current) return;
        if (anim != null) anim.cancel();
        previous = current;
        current = b;
        if (previous == null && current == null) return;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(Look.get().ms(420));
        anim.setInterpolator(Look.SMOOTH);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                fade = (float) a.getAnimatedValue();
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
            oldPaint.setAlpha(Math.round(255 * strength * (1f - fade)));
            canvas.drawBitmap(previous, src, dst, oldPaint);
        }
        if (current != null && !current.isRecycled()) {
            src.set(0, 0, current.getWidth(), current.getHeight());
            paint.setAlpha(Math.round(255 * strength * fade));
            canvas.drawBitmap(current, src, dst, paint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }
}
