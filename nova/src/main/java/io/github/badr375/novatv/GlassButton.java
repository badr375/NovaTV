package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * A focusable control of the approved designs: a glass button of Control Center, a Settings row, a sidebar row, a menu
 * item or a pill button. At rest it is frosted glass (or clear, or a flat fill); focused it turns white, its text and
 * icons turn dark, it grows a little and lifts on a shadow, as tvOS controls do. Sizes are design pixels ({@link Px}).
 */
class GlassButton extends GlassView {
    /** Something inside that changes with focus, f = 0 (rest) .. 1 (focused). */
    interface Tint {
        void apply(float f);
    }

    static final int DARK = 0xFF1D1D1F;

    private final List<Tint> tints = new ArrayList<>();
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private boolean glassOn = true;
    private int restFill;
    private int focusFill = 0xFFFFFFFF;
    private float focusScale = 1.06f;
    private float focusLiftPx = 14f;
    private float amount;
    private boolean selected;
    private int selectedFill;
    private ValueAnimator anim;

    GlassButton(Context c, float radiusPx) {
        super(c, radiusPx, true);
        setFocusable(true);
        setClickable(true);
        setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                animateTo(has ? 1f : 0f);
            }
        });
    }

    /** Frosted glass at rest (default), or no glass: only {@link #setRestFill} and the focus fill. */
    GlassButton glass(boolean on) {
        glassOn = on;
        invalidate();
        return this;
    }

    GlassButton restFill(int argb) {
        restFill = argb;
        invalidate();
        return this;
    }

    GlassButton focusFill(int argb) {
        focusFill = argb;
        invalidate();
        return this;
    }

    GlassButton focusScale(float s) {
        focusScale = s;
        return this;
    }

    GlassButton focusLift(float designPx) {
        focusLiftPx = designPx;
        return this;
    }

    /** The current page of a sidebar: a soft fill while focus is elsewhere. */
    void setSelectedFill(boolean on, int argb) {
        selected = on;
        selectedFill = argb;
        invalidate();
    }

    void addTint(Tint t) {
        tints.add(t);
        t.apply(amount);
    }

    /** Text that blends from {@code rest} to {@code focus} colour. */
    void tint(final TextView t, final int rest, final int focus) {
        addTint(new Tint() {
            @Override
            public void apply(float f) {
                t.setTextColor(Colors.blend(rest, focus, f));
            }
        });
    }

    void tint(final Icon icon, final int rest, final int focus) {
        addTint(new Tint() {
            @Override
            public void apply(float f) {
                icon.setColor(Colors.blend(rest, focus, f));
            }
        });
    }

    float focusAmount() {
        return amount;
    }

    private void animateTo(float target) {
        if (anim != null) anim.cancel();
        Look look = Look.get();
        anim = ValueAnimator.ofFloat(amount, target);
        anim.setDuration(look.ms(target > 0 ? 220 : 180));
        anim.setInterpolator(Look.EASE_OUT);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                apply((float) a.getAnimatedValue());
            }
        });
        anim.start();
    }

    void apply(float f) {
        amount = f;
        float s = 1f + (focusScale - 1f) * f;
        setScaleX(s);
        setScaleY(s);
        setTranslationZ(Look.get().shadows ? Px.f(focusLiftPx) * f : 0f);
        // Focused glass bends light a little more, as it lifts towards the viewer.
        setLens(1f + 0.25f * f);
        for (Tint t : tints) t.apply(f);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        Glass.continuous(shape, 0, 0, w, h, radius());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (glassOn) {
            // Frost and tint at rest; the white focus fill is drawn over it below.
            super.onDraw(canvas);
        }
        int rest = selected ? selectedFill : restFill;
        if (rest != 0) {
            fillPaint.setColor(rest);
            fillPaint.setAlpha(Math.round(Colors.alpha(rest) * (1f - amount)));
            canvas.drawPath(shape, fillPaint);
        }
        if (amount > 0f) {
            fillPaint.setColor(focusFill);
            fillPaint.setAlpha(Math.round(Colors.alpha(focusFill) * amount));
            canvas.drawPath(shape, fillPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }
}
