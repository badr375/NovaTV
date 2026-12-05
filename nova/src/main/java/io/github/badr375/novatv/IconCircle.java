package io.github.badr375.novatv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * A round badge holding a line icon (the sidebars' 31 px circles, Control Center's Bluetooth badge) or an app's own
 * icon. Its colours follow the focus of the row it sits in ({@link GlassButton.Tint}).
 */
final class IconCircle extends View implements GlassButton.Tint {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Icon icon;
    private Drawable image;
    private int bgRest;
    private int bgFocus;
    private int inkRest;
    private int inkFocus;
    private int[] gradient;
    private float iconFraction = 0.58f;
    private final android.graphics.Path clip = new android.graphics.Path();

    IconCircle(Context c, String[] spec, int bgRest, int bgFocus, int inkRest, int inkFocus) {
        super(c);
        icon = new Icon(spec, inkRest);
        this.bgRest = bgRest;
        this.bgFocus = bgFocus;
        this.inkRest = inkRest;
        this.inkFocus = inkFocus;
        setWillNotDraw(false);
        apply(0f);
    }

    /** An app's icon fills the circle instead of a glyph. */
    void setImage(Drawable d) {
        image = d;
        invalidate();
    }

    /** A vertical two-colour fill, as the app badges and the NovaTV badge have. */
    void setGradient(int top, int bottom) {
        gradient = new int[]{top, bottom};
        fill.setShader(null);
        invalidate();
    }

    void setIconFraction(float f) {
        iconFraction = f;
        invalidate();
    }

    void setSpec(String[] spec) {
        icon.setSpec(spec);
        invalidate();
    }

    @Override
    public void apply(float f) {
        fill.setColor(Colors.blend(bgRest, bgFocus, f));
        icon.setColor(Colors.blend(inkRest, inkFocus, f));
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (gradient != null) {
            fill.setShader(new android.graphics.LinearGradient(0, 0, w * 0.3f, h, gradient[0], gradient[1],
                    android.graphics.Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f;
        if (gradient != null && fill.getShader() == null) onSizeChanged((int) w, (int) h, 0, 0);
        if (image != null) {
            int save = c.save();
            clip.reset();
            clip.addCircle(w / 2f, h / 2f, r, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            image.setBounds(0, 0, (int) w, (int) h);
            image.draw(c);
            c.restoreToCount(save);
            return;
        }
        if (gradient == null && Colors.alpha(fill.getColor()) == 0 && bgRest != 0) fill.setColor(bgRest);
        c.drawCircle(w / 2f, h / 2f, r, fill);
        int s = Math.round(Math.min(w, h) * iconFraction);
        int l = Math.round((w - s) / 2f), t = Math.round((h - s) / 2f);
        icon.setBounds(l, t, l + s, t + s);
        icon.draw(c);
    }
}
