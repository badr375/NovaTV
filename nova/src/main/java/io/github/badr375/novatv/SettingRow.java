package io.github.badr375.novatv;

import android.content.Context;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A row of the approved Settings design: frosted glass, at least 60 px tall, radius 20, its name (17 px) with an
 * optional line under it, the value at the right and a chevron. OK changes the value or opens the page; a row that
 * holds a number (Columns, Blur, ...) also moves with Left and Right.
 */
final class SettingRow extends GlassButton {
    interface Slide {
        void moved(int value);
    }

    static final int DESTRUCTIVE = 0xFFFF6961;

    private final TextView label;
    private final TextView sub;
    private final TextView value;
    private final ImageView chevron;
    private int min;
    private int max;
    private int step;
    private int current;
    private Slide slide;

    SettingRow(Context c, CharSequence name, CharSequence subtitle) {
        super(c, Px.f(20));
        setTone(0x1FFFFFFF);
        focusScale(1.02f).focusLift(14);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Px.i(22), Px.i(12), Px.i(18), Px.i(12));
        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        label = Ui.label(c, 17, Ui.SEMIBOLD, 0xFFFFFFFF);
        label.setText(name);
        tint(label, 0xFFFFFFFF, DARK);
        text.addView(label, new LinearLayout.LayoutParams(-2, -2));
        sub = Ui.label(c, 13, Ui.MEDIUM, 0x9EFFFFFF);
        sub.setSingleLine(false);
        sub.setMaxLines(2);
        tint(sub, 0x9EFFFFFF, 0x9E1D1D1F);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.topMargin = Px.i(3);
        text.addView(sub, sl);
        setSubtitle(subtitle);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        value = Ui.label(c, 17, Ui.MEDIUM, 0x9EFFFFFF);
        tint(value, 0x9EFFFFFF, 0x9E1D1D1F);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, -2);
        vl.leftMargin = Px.i(12);
        row.addView(value, vl);
        chevron = new ImageView(c);
        Icon ch = new Icon(Icons.CHEVRON, 0x9EFFFFFF);
        chevron.setImageDrawable(ch);
        tint(ch, 0x9EFFFFFF, 0x9E1D1D1F);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Px.i(16), Px.i(16));
        cl.leftMargin = Px.i(10);
        row.addView(chevron, cl);
        chevron.setVisibility(GONE);
        addView(row, new LayoutParams(-1, -2));
        setMinimumHeight(Px.i(60));
        setContentDescription(name);
    }

    SettingRow value(CharSequence v) {
        value.setText(v == null ? "" : v);
        value.setVisibility(v == null || v.length() == 0 ? GONE : VISIBLE);
        return this;
    }

    SettingRow chevron(boolean on) {
        chevron.setVisibility(on ? VISIBLE : GONE);
        return this;
    }

    SettingRow setSubtitle(CharSequence s) {
        sub.setText(s == null ? "" : s);
        sub.setVisibility(s == null || s.length() == 0 ? GONE : VISIBLE);
        return this;
    }

    /** Red text, for rows that remove something. */
    SettingRow destructive() {
        tint(label, DESTRUCTIVE, 0xFFFF3B30);
        return this;
    }

    /** A number row: Left and Right move it by {@code step}; OK steps forward and wraps. */
    SettingRow slider(int min, int max, int step, int current, Slide s) {
        this.min = min;
        this.max = max;
        this.step = step;
        this.current = current;
        this.slide = s;
        return this;
    }

    boolean isSlider() {
        return slide != null;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (slide != null && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            int next = LookMath.clamp(current + (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? step : -step), min, max);
            if (next != current) {
                current = next;
                slide.moved(current);
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean performClick() {
        if (slide != null) {
            current = current + step > max ? min : current + step;
            slide.moved(current);
            return super.performClick();
        }
        return super.performClick();
    }
}
