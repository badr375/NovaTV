package io.github.badr375.novatv;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * One app tile: its artwork in a rounded rectangle. Focused, it grows, lifts on a soft shadow and catches a glass
 * highlight across its top, the tvOS focus effect, using only RenderNode properties and two gradient fills.
 */
final class TileView extends View {
    static final float FOCUS_SCALE = 1.12f;

    final String pkg;
    private Bitmap art;
    private int placeholder = 0xFF2C2C2E;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final float radius;
    private final float lift;
    private float focus;
    private boolean focused;
    private ValueAnimator focusAnim;
    private ObjectAnimator wiggle;

    TileView(Context c, String pkg, CharSequence label) {
        super(c);
        this.pkg = pkg;
        radius = Ui.dp(c, 14);
        lift = Ui.dp(c, 16);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(Math.max(1f, Ui.density(c) * 1.2f));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        setContentDescription(label);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void setArt(Bitmap bitmap) {
        art = bitmap;
        invalidate();
    }

    boolean hasArt() {
        return art != null;
    }

    void setPlaceholder(int color) {
        placeholder = color;
        fillPaint.setColor(color);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        // Glass highlight: bright at the top-left corner, gone by the middle. Its alpha follows the focus.
        shinePaint.setShader(new LinearGradient(0, 0, w * 0.35f, h,
                new int[]{0x4DFFFFFF, 0x14FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.35f, 0.62f},
                Shader.TileMode.CLAMP));
        rimPaint.setShader(new LinearGradient(0, 0, 0, h, 0xA6FFFFFF, 0x1AFFFFFF, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (art != null && !art.isRecycled()) {
            src.set(0, 0, art.getWidth(), art.getHeight());
            dst.set(0, 0, w, h);
            canvas.drawBitmap(art, src, dst, bitmapPaint);
        } else {
            fillPaint.setColor(placeholder);
            canvas.drawRect(0, 0, w, h, fillPaint);
        }
        if (focus > 0.01f) {
            shinePaint.setAlpha(Math.round(255 * focus));
            canvas.drawRect(0, 0, w, h, shinePaint);
        }
        rimPaint.setAlpha(Math.round(40 + 150 * focus));
        float inset = rimPaint.getStrokeWidth() / 2f;
        dst.set(inset, inset, w - inset, h - inset);
        canvas.drawRoundRect(dst, radius - inset, radius - inset, rimPaint);
    }

    void setFocusedTile(boolean on, boolean animate) {
        if (focused == on && focusAnim == null) return;
        focused = on;
        if (focusAnim != null) focusAnim.cancel();
        if (!animate) {
            focusAnim = null;
            applyFocus(on ? 1f : 0f);
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(focus, on ? 1f : 0f);
        a.setDuration(on ? 200 : 150);
        a.setInterpolator(new DecelerateInterpolator(on ? 2.2f : 1.5f));
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator x) {
                applyFocus((float) x.getAnimatedValue());
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (focusAnim == animation) focusAnim = null;
            }
        });
        focusAnim = a;
        a.start();
    }

    private void applyFocus(float f) {
        focus = f;
        float s = 1f + (FOCUS_SCALE - 1f) * f;
        setScaleX(s);
        setScaleY(s);
        setTranslationZ(lift * f);
        invalidate();
    }

    /** A short press feedback before an app opens. */
    void pulse() {
        animate().cancel();
        setScaleX(FOCUS_SCALE * 0.96f);
        setScaleY(FOCUS_SCALE * 0.96f);
        animate().scaleX(FOCUS_SCALE).scaleY(FOCUS_SCALE).setDuration(160)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    /** The jiggle of move mode. Only the tile being moved animates, so it costs one RenderNode update a frame. */
    void setWiggle(boolean on) {
        if (wiggle != null) {
            wiggle.cancel();
            wiggle = null;
            setRotation(0f);
        }
        if (!on) return;
        wiggle = ObjectAnimator.ofFloat(this, View.ROTATION, -1.4f, 1.4f);
        wiggle.setDuration(130);
        wiggle.setRepeatMode(ValueAnimator.REVERSE);
        wiggle.setRepeatCount(ValueAnimator.INFINITE);
        wiggle.setInterpolator(new LinearInterpolator());
        wiggle.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        setWiggle(false);
        if (focusAnim != null) focusAnim.cancel();
        super.onDetachedFromWindow();
    }
}
