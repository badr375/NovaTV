package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Every control: Control Center platters, menu and Settings rows (with a value, chevron, checkmark, switch or slider),
 * alert buttons, and the round glass buttons by the clock. Inside a glass panel a control is a fill, never glass
 * again; focused, it turns near-opaque white with dark content and lifts, as on tvOS.
 */
final class Control extends FrameLayout {
    static final int ROUND_GLASS = 0;
    static final int TILE = 1;
    static final int PILL = 2;
    static final int ROUND = 3;
    static final int ROW = 4;
    static final int BUTTON = 5;
    static final int SLIDER = 6;

    interface OnSlide {
        void onSlide(int value);
    }

    private final int style;
    private final Look look = Look.get();
    private final Glass glass;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Glyph glyph;
    private final ImageView iconView;
    private final TextView title;
    private final TextView subtitle;
    private TextView value;
    private ImageView trailIcon;
    private Glyph trailGlyph;
    private SwitchView toggle;
    private SliderBar slider;
    private OnSlide onSlide;
    private int sliderMin;
    private int sliderMax = 100;
    private int sliderStep = 5;
    private int sliderValue;
    private float radius;
    private float progress;
    private boolean highlighted;
    private boolean destructive;
    private ValueAnimator anim;

    Control(Context c, int style, int icon, CharSequence titleText, CharSequence subtitleText) {
        super(c);
        this.style = style;
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        glass = style == ROUND_GLASS ? new Glass() : null;
        if (glass != null) Glass.register(this);
        radius = Ui.dp(c, style == ROW || style == SLIDER || style == BUTTON ? 14 : style == TILE || style == PILL ? 20 : 999);
        glyph = icon != 0 ? new Glyph(icon, look.label()) : null;
        iconView = glyph != null ? new ImageView(c) : null;
        if (iconView != null) iconView.setImageDrawable(glyph);
        Ui.Style ts = style == TILE ? Ui.Style.HEADLINE : Ui.Style.CALLOUT;
        title = titleText != null ? Ui.text(c, ts, look.label()) : null;
        if (title != null) title.setText(titleText);
        subtitle = subtitleText != null ? Ui.text(c, Ui.Style.BODY, look.label2()) : null;
        if (subtitle != null) subtitle.setText(subtitleText);
        build(c);
        setFocusable(true);
        setClickable(true);
        setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                setHighlighted(hasFocus);
            }
        });
        if (titleText != null) setContentDescription(titleText);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        Math.min(radius, Math.min(view.getWidth(), view.getHeight()) / 2f));
            }
        });
        applyColors();
    }

    private void build(Context c) {
        int pad = Ui.dp(c, style == TILE ? 18 : 16);
        switch (style) {
            case TILE: {
                LinearLayout col = new LinearLayout(c);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(pad, pad, pad, pad);
                if (iconView != null) col.addView(iconView, new LinearLayout.LayoutParams(Ui.dp(c, 34), Ui.dp(c, 34)));
                col.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1f));
                if (title != null) col.addView(title, wrap());
                if (subtitle != null) col.addView(subtitle, gapAbove(c, 3));
                addView(col, new FrameLayout.LayoutParams(-1, -1));
                break;
            }
            case ROUND:
            case ROUND_GLASS:
                if (iconView != null) {
                    int s = Ui.dp(c, style == ROUND_GLASS ? 22 : 28);
                    addView(iconView, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
                }
                break;
            case BUTTON:
                if (title != null) {
                    title.setGravity(Gravity.CENTER);
                    addView(title, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
                }
                break;
            case SLIDER: {
                LinearLayout col = new LinearLayout(c);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER_VERTICAL);
                col.setPadding(pad, 0, pad, 0);
                LinearLayout top = new LinearLayout(c);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                if (title != null) top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
                value = Ui.text(c, Ui.Style.BODY, look.label2());
                top.addView(value, wrap());
                col.addView(top, new LinearLayout.LayoutParams(-1, -2));
                slider = new SliderBar(c);
                LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, Ui.dp(c, 6));
                sl.topMargin = Ui.dp(c, 10);
                col.addView(slider, sl);
                addView(col, new FrameLayout.LayoutParams(-1, -1));
                break;
            }
            default: {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(pad, 0, pad, 0);
                if (style == PILL && iconView != null) {
                    int s = Ui.dp(c, 26);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
                    lp.rightMargin = Ui.dp(c, 14);
                    row.addView(iconView, lp);
                }
                LinearLayout texts = new LinearLayout(c);
                texts.setOrientation(LinearLayout.VERTICAL);
                if (title != null) texts.addView(title, wrap());
                if (subtitle != null) texts.addView(subtitle, gapAbove(c, 2));
                row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
                if (style == ROW) {
                    value = Ui.text(c, Ui.Style.BODY, look.label2());
                    LinearLayout.LayoutParams vl = wrap();
                    vl.leftMargin = Ui.dp(c, 12);
                    row.addView(value, vl);
                    // Apple menus put the symbol at the trailing edge.
                    if (iconView != null) {
                        int s = Ui.dp(c, 20);
                        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(s, s);
                        il.leftMargin = Ui.dp(c, 12);
                        row.addView(iconView, il);
                    }
                    trailGlyph = new Glyph(Glyph.CHEVRON, look.label3());
                    trailIcon = new ImageView(c);
                    trailIcon.setImageDrawable(trailGlyph);
                    trailIcon.setVisibility(GONE);
                    int s = Ui.dp(c, 16);
                    LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(s, s);
                    tl.leftMargin = Ui.dp(c, 8);
                    row.addView(trailIcon, tl);
                    toggle = new SwitchView(c);
                    toggle.setVisibility(GONE);
                    LinearLayout.LayoutParams sw = new LinearLayout.LayoutParams(Ui.dp(c, 42), Ui.dp(c, 25));
                    sw.leftMargin = Ui.dp(c, 12);
                    row.addView(toggle, sw);
                }
                addView(row, new FrameLayout.LayoutParams(-1, -1));
                break;
            }
        }
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(-2, -2);
    }

    private static LinearLayout.LayoutParams gapAbove(Context c, float dp) {
        LinearLayout.LayoutParams lp = wrap();
        lp.topMargin = Ui.dp(c, dp);
        return lp;
    }

    // ------------------------------------------------------------------------------------------ content

    void setTitle(CharSequence text) {
        if (title != null) title.setText(text);
        setContentDescription(text);
    }

    void setSubtitle(CharSequence text) {
        if (subtitle != null) subtitle.setText(text);
    }

    /** Trailing value text ("Dark", "On"). */
    void setValue(CharSequence text) {
        if (value != null) value.setText(text);
    }

    /** A row that opens another page. */
    void setChevron(boolean on) {
        if (trailIcon == null) return;
        trailGlyph.setKind(Glyph.CHEVRON);
        trailIcon.setVisibility(on ? VISIBLE : GONE);
    }

    /** A choice row: a checkmark on the chosen one. */
    void setChecked(boolean on) {
        if (trailIcon == null) return;
        trailGlyph.setKind(Glyph.CHECK);
        trailIcon.setVisibility(on ? VISIBLE : INVISIBLE);
        applyColors();
    }

    void setSwitch(boolean on) {
        if (toggle == null) return;
        toggle.setVisibility(VISIBLE);
        toggle.setOn(on, isAttachedToWindow());
    }

    boolean switchOn() {
        return toggle != null && toggle.isOn();
    }

    /** Red title, for an action that cannot be taken back. */
    void setDestructive(boolean on) {
        destructive = on;
        applyColors();
    }

    void setSlider(int min, int max, int step, int current, OnSlide listener) {
        sliderMin = min;
        sliderMax = max;
        sliderStep = Math.max(1, step);
        onSlide = listener;
        setSliderValue(current);
    }

    void setSliderValue(int v) {
        sliderValue = Math.max(sliderMin, Math.min(sliderMax, v));
        if (slider != null) slider.setFraction((sliderValue - sliderMin) / (float) Math.max(1, sliderMax - sliderMin));
    }

    int sliderValue() {
        return sliderValue;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (style == SLIDER && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            int next = sliderValue + (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? sliderStep : -sliderStep);
            next = Math.max(sliderMin, Math.min(sliderMax, next));
            if (next != sliderValue) {
                setSliderValue(next);
                if (onSlide != null) onSlide.onSlide(next);
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ---------------------------------------------------------------------------------------- appearance

    void setRadius(float px) {
        radius = px;
        int w = getWidth(), h = getHeight();
        if (glass != null) glass.setSize(w, h, radius, Ui.density(getContext()));
        if (w > 0) Glass.continuous(shape, 0, 0, w, h, Math.min(radius, Math.min(w, h) / 2f));
        invalidateOutline();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (glass != null) glass.setSize(w, h, radius, Ui.density(getContext()));
        Glass.continuous(shape, 0, 0, w, h, Math.min(radius, Math.min(w, h) / 2f));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (glass != null) {
            glass.draw(canvas, this, progress, 1f, 1f + 0.2f * progress);
            return;
        }
        fillPaint.setColor(Colors.blend(look.fill(), look.fillFocused(), progress));
        canvas.drawPath(shape, fillPaint);
    }

    boolean isHighlighted() {
        return highlighted;
    }

    /** The focus look. Android focus drives it in panels; the home screen drives it for the round status buttons. */
    void setHighlighted(boolean on) {
        if (highlighted == on) return;
        highlighted = on;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(progress, on ? 1f : 0f);
        anim.setDuration(look.ms(on ? 180 : 140));
        anim.setInterpolator(Look.EASE_OUT);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                progress = (float) a.getAnimatedValue();
                float lift = style == ROW || style == SLIDER || style == BUTTON ? 0.025f : 0.07f;
                float s = 1f + lift * progress;
                setScaleX(s);
                setScaleY(s);
                if (look.shadows) setTranslationZ(Ui.dp(getContext(), style == ROW ? 6 : 12) * progress);
                applyColors();
                invalidate();
            }
        });
        anim.start();
    }

    /** Re-reads colours (after an appearance change). */
    void applyColors() {
        boolean on = progress > 0.5f;
        int fg = on ? look.onFocused() : look.label();
        int fg2 = on ? look.onFocused2() : look.label2();
        if (glyph != null) glyph.setColor(fg);
        if (title != null) title.setTextColor(destructive ? look.red() : fg);
        if (subtitle != null) subtitle.setTextColor(fg2);
        if (value != null) value.setTextColor(fg2);
        if (trailGlyph != null) trailGlyph.setColor(trailGlyph.kind() == Glyph.CHECK ? (on ? look.onFocused() : look.blue()) : fg2);
        if (toggle != null) toggle.setFocusedLook(on);
        if (slider != null) slider.setColors(on ? look.onFocused() : look.label(), on ? 0x26000000 : (look.light ? 0x1F000000 : 0x2EFFFFFF));
        invalidate();
    }

    /** A switch, as in iOS and tvOS lists: green when on, the knob sliding across. */
    static final class SwitchView extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean on;
        private boolean focusedLook;
        private float pos;
        private ValueAnimator a;

        SwitchView(Context c) {
            super(c);
            knob.setColor(0xFFFFFFFF);
            knob.setShadowLayer(Ui.dp(c, 2), 0, Ui.dp(c, 1), 0x33000000);
        }

        boolean isOn() {
            return on;
        }

        void setOn(boolean value, boolean animate) {
            on = value;
            if (a != null) a.cancel();
            if (!animate) {
                pos = value ? 1f : 0f;
                invalidate();
                return;
            }
            a = ValueAnimator.ofFloat(pos, value ? 1f : 0f);
            a.setDuration(Look.get().ms(220));
            a.setInterpolator(Look.EASE_OUT);
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator x) {
                    pos = (float) x.getAnimatedValue();
                    invalidate();
                }
            });
            a.start();
        }

        void setFocusedLook(boolean f) {
            focusedLook = f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            Look look = Look.get();
            float w = getWidth(), h = getHeight();
            rect.set(0, 0, w, h);
            int offColor = focusedLook ? 0x29000000 : (look.light ? 0x29787880 : 0x3D787880);
            track.setColor(Colors.blend(offColor, look.green(), pos));
            c.drawRoundRect(rect, h / 2f, h / 2f, track);
            float inset = h * 0.09f;
            float r = h / 2f - inset;
            float cx = inset + r + (w - 2 * inset - 2 * r) * pos;
            c.drawCircle(cx, h / 2f, r, knob);
        }
    }

    /** A slider track: the filled part in the label colour, the rest faint. Left and Right change the value. */
    static final class SliderBar extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rest = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float fraction;
        private float shown;
        private ValueAnimator a;

        SliderBar(Context c) {
            super(c);
        }

        void setColors(int filled, int empty) {
            fill.setColor(filled);
            rest.setColor(empty);
            invalidate();
        }

        void setFraction(float f) {
            fraction = Math.max(0f, Math.min(1f, f));
            if (a != null) a.cancel();
            a = ValueAnimator.ofFloat(shown, fraction);
            a.setDuration(Look.get().ms(120));
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator x) {
                    shown = (float) x.getAnimatedValue();
                    invalidate();
                }
            });
            a.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            rect.set(0, 0, w, h);
            c.drawRoundRect(rect, r, r, rest);
            rect.set(0, 0, Math.max(h, w * shown), h);
            c.drawRoundRect(rect, r, r, fill);
        }
    }
}
