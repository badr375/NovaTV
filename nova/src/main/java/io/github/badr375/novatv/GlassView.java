package io.github.badr375.novatv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

/**
 * A glass surface that holds other views: the Top Row tray, Control Center, menus, alerts, the Settings sheet and
 * toasts. Content inside uses fills ({@link Control}), never glass again.
 */
class GlassView extends FrameLayout {
    private final Glass glass = new Glass();
    private float radius;

    GlassView(Context c, float radiusDp) {
        this(c, radiusDp, false);
    }

    /** {@code pixels}: the radius is already in pixels (design sizes, see {@link Px}). */
    GlassView(Context c, float radiusValue, boolean pixels) {
        super(c);
        radius = pixels ? radiusValue : Ui.dp(c, radiusValue);
        setWillNotDraw(false);
        setClipToPadding(false);
        setClipChildren(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        Math.min(radius, Math.min(view.getWidth(), view.getHeight()) / 2f));
            }
        });
        Glass.register(this);
    }

    void setRadius(float px) {
        if (radius == px) return;
        radius = px;
        glass.setSize(getWidth(), getHeight(), radius, Ui.density(getContext()));
        invalidateOutline();
        invalidate();
    }

    float radius() {
        return radius;
    }

    /** This surface's own tint over the frost (see {@link Glass#setTone}). */
    void setTone(int argb) {
        glass.setTone(argb);
        invalidate();
    }

    private float lift;

    /** 0..1: brightens the glass to white, for a focused glass control. */
    void setLift(float value) {
        if (lift == value) return;
        lift = value;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        glass.setSize(w, h, radius, Ui.density(getContext()));
    }

    private float appear = 1f;
    private float lens = 1f;
    private android.animation.ValueAnimator materialize;

    /** How strongly this glass bends light: focused controls bend a little more. */
    void setLens(float value) {
        if (lens == value) return;
        lens = value;
        invalidate();
    }

    /**
     * Brings the glass in the way Liquid Glass appears: the lens bends light in from flat, the tint and the rim
     * come up with it. Nothing runs once it has arrived.
     */
    void materialize(long duration) {
        if (materialize != null) materialize.cancel();
        if (Look.get().reduceMotion) {
            appear = 1f;
            invalidate();
            return;
        }
        materialize = android.animation.ValueAnimator.ofFloat(0f, 1f);
        materialize.setDuration(duration);
        materialize.setInterpolator(Look.SHEET);
        materialize.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                appear = (float) a.getAnimatedValue();
                invalidate();
            }
        });
        appear = 0f;
        materialize.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (materialize != null) materialize.cancel();
        appear = 1f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        glass.draw(canvas, this, lift, appear, lens);
    }

    /** Materializes every glass surface in a panel that has just been opened. */
    static void materializeAll(View v, long duration) {
        if (v instanceof GlassView) ((GlassView) v).materialize(duration);
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) materializeAll(g.getChildAt(i), duration);
        }
    }
}
