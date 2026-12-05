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

    @Override
    protected void onDraw(Canvas canvas) {
        glass.draw(canvas, this, lift);
    }
}
