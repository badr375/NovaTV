package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A glass control: Control Center tiles, the round status buttons, menu rows and setting chips. At rest it is
 * frosted glass with white content; focused, it turns near-opaque white with dark content and lifts, as tvOS does.
 */
final class GlassButton extends GlassView {
    static final int TILE = 0;
    static final int PILL = 1;
    static final int ROUND = 2;
    static final int ROW = 3;
    static final int CHIP = 4;

    private static final int REST_TINT = 0x24FFFFFF;
    private static final int FOCUS_TINT = 0xF0FFFFFF;

    private final int style;
    private final ImageView iconView;
    private final Glyph glyph;
    private final TextView title;
    private final TextView subtitle;
    private final TextView trailing;
    private ValueAnimator anim;
    private float progress;
    private boolean highlighted;
    private boolean selected;
    private boolean available = true;

    GlassButton(Context c, int style, int icon, CharSequence titleText, CharSequence subtitleText) {
        super(c, style == ROUND ? 999 : style == TILE ? 26 : style == ROW ? 16 : 999);
        this.style = style;
        glyph = icon != 0 ? new Glyph(icon, Ui.WHITE) : null;
        iconView = glyph != null ? new ImageView(c) : null;
        if (iconView != null) iconView.setImageDrawable(glyph);
        title = titleText != null ? Ui.text(c, style == TILE ? 17 : style == CHIP ? 14 : 15,
                Ui.MEDIUM, Ui.WHITE) : null;
        if (title != null) title.setText(titleText);
        subtitle = subtitleText != null ? Ui.text(c, 12.5f, Ui.REGULAR, Ui.TEXT_SECONDARY) : null;
        if (subtitle != null) subtitle.setText(subtitleText);
        trailing = style == ROW ? Ui.text(c, 13, Ui.REGULAR, Ui.TEXT_SECONDARY) : null;
        setTint(REST_TINT);
        build(c);
        if (style == CHIP && iconView != null) iconView.setVisibility(GONE);
        setFocusable(true);
        setClickable(true);
        setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                setHighlighted(hasFocus);
            }
        });
        if (titleText != null) setContentDescription(titleText);
    }

    private void build(Context c) {
        int pad = Ui.dp(c, style == CHIP ? 18 : 16);
        switch (style) {
            case TILE: {
                LinearLayout col = new LinearLayout(c);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(pad, pad, pad, pad);
                if (iconView != null) col.addView(iconView, new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40)));
                View spacer = new View(c);
                col.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));
                if (title != null) col.addView(title, wrap());
                if (subtitle != null) {
                    LinearLayout.LayoutParams lp = wrap();
                    lp.topMargin = Ui.dp(c, 4);
                    col.addView(subtitle, lp);
                }
                addView(col, new FrameLayout.LayoutParams(-1, -1));
                break;
            }
            case ROUND:
                if (iconView != null) {
                    addView(iconView, new FrameLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26), Gravity.CENTER));
                } else if (title != null) {
                    title.setGravity(Gravity.CENTER);
                    addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                }
                break;
            default: {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(pad, 0, pad, 0);
                if (iconView != null) {
                    int size = Ui.dp(c, style == PILL ? 28 : 22);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
                    lp.rightMargin = Ui.dp(c, style == PILL ? 14 : 12);
                    row.addView(iconView, lp);
                }
                LinearLayout texts = new LinearLayout(c);
                texts.setOrientation(LinearLayout.VERTICAL);
                if (title != null) texts.addView(title, wrap());
                if (subtitle != null) {
                    LinearLayout.LayoutParams lp = wrap();
                    lp.topMargin = Ui.dp(c, 3);
                    texts.addView(subtitle, lp);
                }
                row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
                if (trailing != null) row.addView(trailing, wrap());
                addView(row, new FrameLayout.LayoutParams(-1, -1));
                if (style == CHIP && title != null) title.setGravity(Gravity.CENTER);
                break;
            }
        }
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(-2, -2);
    }

    void setTitle(CharSequence text) {
        if (title != null) title.setText(text);
        setContentDescription(text);
    }

    void setSubtitle(CharSequence text) {
        if (subtitle != null) subtitle.setText(text);
    }

    void setTrailing(CharSequence text) {
        if (trailing != null) trailing.setText(text);
    }

    /** A control whose system screen is missing on this TV: dimmed, still focusable, explains itself when pressed. */
    void setAvailable(boolean ok) {
        available = ok;
        setAlpha(ok ? 1f : 0.45f);
    }

    boolean isAvailable() {
        return available;
    }

    /** A chosen option (wallpaper, columns): keeps a white rim while unfocused. */
    void setChosen(boolean chosen) {
        selected = chosen;
        setRimStrength(chosen ? 3.2f : 1f);
        // A chip's check mark shows only on the chosen option.
        if (style == CHIP && iconView != null) iconView.setVisibility(chosen ? VISIBLE : GONE);
        applyColors();
    }

    boolean isHighlighted() {
        return highlighted;
    }

    /** Focus look, driven by Android focus in panels and by the home screen's own focus for the status buttons. */
    void setHighlighted(boolean on) {
        if (highlighted == on) return;
        highlighted = on;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(progress, on ? 1f : 0f);
        anim.setDuration(on ? 170 : 140);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                progress = (float) a.getAnimatedValue();
                float scale = 1f + (style == ROW || style == CHIP ? 0.03f : 0.07f) * progress;
                setScaleX(scale);
                setScaleY(scale);
                setTranslationZ(Ui.dp(getContext(), 10) * progress);
                setTint(blend(REST_TINT, FOCUS_TINT, progress));
                applyColors();
            }
        });
        anim.start();
    }

    private void applyColors() {
        int fg = progress > 0.5f ? Ui.INK : Ui.WHITE;
        int fg2 = progress > 0.5f ? Ui.INK_SECONDARY : Ui.TEXT_SECONDARY;
        if (glyph != null) glyph.setColor(fg);
        if (title != null) title.setTextColor(fg);
        if (subtitle != null) subtitle.setTextColor(fg2);
        if (trailing != null) trailing.setTextColor(fg2);
    }

    private static int blend(int a, int b, float t) {
        return Colors.argb(
                Math.round(Colors.alpha(a) + (Colors.alpha(b) - Colors.alpha(a)) * t),
                Math.round(Colors.red(a) + (Colors.red(b) - Colors.red(a)) * t),
                Math.round(Colors.green(a) + (Colors.green(b) - Colors.green(a)) * t),
                Math.round(Colors.blue(a) + (Colors.blue(b) - Colors.blue(a)) * t));
    }

    boolean isChosen() {
        return selected;
    }
}
