package io.github.badr375.novatv;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.LinearInterpolator;

/**
 * One app tile: its artwork, clipped to the tile's rounded rectangle, with no border (content, not chrome). Focused,
 * it does what tvOS does: grows (about 1.09x), lifts on a deep soft shadow, catches a sweep of light from the
 * direction focus came from, sways gently and settles. All of it animates RenderNode properties and one shader
 * matrix; nothing runs while the tile is at rest.
 */
final class TileView extends View {
    final String pkg;
    private final Look look = Look.get();
    private Bitmap art;
    private int placeholder = 0xFF2C2C2E;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix shineMatrix = new Matrix();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private float radius;
    private float focus;
    private float sweep = 1f;
    private int sweepDir = GridNav.RIGHT;
    private boolean focused;
    private ValueAnimator focusAnim;
    private ValueAnimator sweepAnim;
    private ObjectAnimator wiggle;

    TileView(Context c, String pkg, CharSequence label) {
        super(c);
        this.pkg = pkg;
        radius = Ui.dp(c, 11);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(Math.max(1f, Ui.density(c)));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        // A slight perspective for the sway; far enough that it never looks like a 3D flip.
        setCameraDistance(Ui.density(c) * 9000f);
        if (Build.VERSION.SDK_INT >= 28) {
            setOutlineSpotShadowColor(0xFF000000);
            setOutlineAmbientShadowColor(0xFF000000);
        }
        setContentDescription(label);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void setArt(Bitmap bitmap) {
        art = bitmap;
        invalidate();
    }

    void setPlaceholder(int color) {
        placeholder = color;
        invalidate();
    }

    void setRadius(float px) {
        if (radius == px) return;
        radius = px;
        invalidateOutline();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        // The light: a soft diagonal band, brightest near the top-left, that slides across on focus.
        shinePaint.setShader(new LinearGradient(0, 0, w * 0.55f, h,
                new int[]{0x40FFFFFF, 0x1AFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
        edgePaint.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0x99FFFFFF, 0x1FFFFFFF, 0x0AFFFFFF, 0x40FFFFFF}, new float[]{0f, 0.3f, 0.7f, 1f},
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        dst.set(0, 0, w, h);
        if (art != null && !art.isRecycled()) {
            // Centre-crop the artwork to this tile's shape (16:9 or 5:3).
            float aw = art.getWidth(), ah = art.getHeight();
            float scale = Math.max(w / aw, h / ah);
            float sw = w / scale, sh = h / scale;
            int sx = Math.round((aw - sw) / 2f), sy = Math.round((ah - sh) / 2f);
            src.set(sx, sy, sx + Math.round(sw), sy + Math.round(sh));
            canvas.drawBitmap(art, src, dst, bitmapPaint);
        } else {
            fillPaint.setColor(placeholder);
            canvas.drawRect(dst, fillPaint);
        }
        if (focus > 0.01f) {
            if (look.sweep && shinePaint.getShader() != null) {
                float travel = 1f - sweep;
                float dx = 0, dy = 0;
                if (sweepDir == GridNav.RIGHT) dx = -w * 0.9f * travel;
                else if (sweepDir == GridNav.LEFT) dx = w * 0.9f * travel;
                else if (sweepDir == GridNav.DOWN) dy = -h * 0.9f * travel;
                else dy = h * 0.9f * travel;
                shineMatrix.setTranslate(dx, dy);
                shinePaint.getShader().setLocalMatrix(shineMatrix);
                shinePaint.setAlpha(Math.round(255 * focus));
                canvas.drawRect(dst, shinePaint);
            }
            if (look.edges) {
                // Light catches the edge of a lifted tile.
                edgePaint.setAlpha(Math.round(255 * focus));
                float in = edgePaint.getStrokeWidth() / 2f;
                dst.set(in, in, w - in, h - in);
                canvas.drawRoundRect(dst, radius - in, radius - in, edgePaint);
            }
        }
    }

    /** Focus on or off. {@code direction} is the D-pad direction that brought focus here (GridNav), or -1. */
    void setFocusedTile(boolean on, boolean animate, int direction) {
        if (focused == on && focusAnim == null) return;
        focused = on;
        if (focusAnim != null) focusAnim.cancel();
        if (!animate) {
            focusAnim = null;
            applyFocus(on ? 1f : 0f);
            setRotationX(0);
            setRotationY(0);
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(focus, on ? 1f : 0f);
        a.setDuration(look.ms(on ? 260 : 180));
        a.setInterpolator(Look.EASE_OUT);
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
        if (on) {
            startSweep(direction);
            sway(direction);
        } else {
            animate().rotationX(0).rotationY(0).setDuration(look.ms(160)).setInterpolator(Look.EASE_OUT).start();
        }
    }

    private void startSweep(int direction) {
        if (sweepAnim != null) sweepAnim.cancel();
        if (!look.sweep || look.reduceMotion || direction < 0) {
            sweep = 1f;
            return;
        }
        sweepDir = direction;
        sweep = 0f;
        sweepAnim = ValueAnimator.ofFloat(0f, 1f);
        sweepAnim.setDuration(look.ms(520));
        sweepAnim.setInterpolator(Look.EASE_OUT);
        sweepAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator x) {
                sweep = (float) x.getAnimatedValue();
                invalidate();
            }
        });
        sweepAnim.start();
    }

    /** A gentle sway towards the movement that settles back flat, like a tvOS icon catching focus. */
    private void sway(int direction) {
        if (look.reduceMotion || direction < 0) return;
        float deg = 2.5f;
        if (direction == GridNav.RIGHT) setRotationY(deg);
        else if (direction == GridNav.LEFT) setRotationY(-deg);
        else if (direction == GridNav.DOWN) setRotationX(-deg);
        else setRotationX(deg);
        animate().rotationX(0).rotationY(0).setDuration(look.ms(460)).setInterpolator(Look.SHEET).start();
    }

    private void applyFocus(float f) {
        focus = f;
        float s = 1f + (look.focusScale() - 1f) * f;
        setScaleX(s);
        setScaleY(s);
        setTranslationZ(look.shadows ? Ui.dp(getContext(), 22) * f : 0f);
        invalidate();
    }

    /** Re-applies the focus scale and shadow after Focus Zoom or Shadows changed. */
    void refreshFocusLook() {
        applyFocus(focus);
    }

    /** A short press before an app opens. */
    void pulse() {
        float s = look.focusScale();
        setScaleX(s * 0.96f);
        setScaleY(s * 0.96f);
        animate().scaleX(s).scaleY(s).setDuration(look.ms(180)).setInterpolator(Look.EASE_OUT).start();
    }

    /** The jiggle of Move mode. Only the tile being moved animates. */
    void setWiggle(boolean on) {
        if (wiggle != null) {
            wiggle.cancel();
            wiggle = null;
            setRotation(0f);
        }
        if (!on || look.reduceMotion) return;
        wiggle = ObjectAnimator.ofFloat(this, View.ROTATION, -1.2f, 1.2f);
        wiggle.setDuration(140);
        wiggle.setRepeatMode(ValueAnimator.REVERSE);
        wiggle.setRepeatCount(ValueAnimator.INFINITE);
        wiggle.setInterpolator(new LinearInterpolator());
        wiggle.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        setWiggle(false);
        if (focusAnim != null) focusAnim.cancel();
        if (sweepAnim != null) sweepAnim.cancel();
        super.onDetachedFromWindow();
    }
}
