package io.github.badr375.novatv;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/** Sizes, colours and the Outfit typeface, shared by every screen. Built once per process. */
final class Ui {
    private Ui() {
    }

    static final int WHITE = 0xFFFFFFFF;
    static final int TEXT_SECONDARY = 0xB3FFFFFF;
    static final int TEXT_TERTIARY = 0x73FFFFFF;
    /** Text and icons on a focused (white) glass surface, as on tvOS. */
    static final int INK = 0xFF1C1C1E;
    static final int INK_SECONDARY = 0x991C1C1E;

    static final int REGULAR = 400;
    static final int MEDIUM = 500;
    static final int SEMIBOLD = 600;
    static final int LIGHT = 300;

    private static Typeface regular;
    private static Typeface medium;
    private static Typeface semibold;
    private static Typeface light;

    static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    static int dp(Context c, float dp) {
        return Math.round(dp * density(c));
    }

    /** Outfit at the given weight. The variable font is instantiated once per weight, not once per view: building it
     *  costs about 10 ms on a TV CPU. Falls back to the system sans-serif if the asset cannot be read. */
    static synchronized Typeface font(Context c, int weight) {
        Typeface cached = weight >= SEMIBOLD ? semibold : weight >= MEDIUM ? medium : weight <= LIGHT ? light : regular;
        if (cached != null) return cached;
        Typeface built;
        try {
            AssetManager assets = c.getApplicationContext().getAssets();
            built = new Typeface.Builder(assets, "fonts/outfit.ttf")
                    .setFontVariationSettings("'wght' " + weight)
                    .setWeight(weight)
                    .build();
        } catch (RuntimeException e) {
            built = null;
        }
        if (built == null) built = Typeface.create("sans-serif", Typeface.NORMAL);
        if (weight >= SEMIBOLD) semibold = built;
        else if (weight >= MEDIUM) medium = built;
        else if (weight <= LIGHT) light = built;
        else regular = built;
        return built;
    }

    /** A single-line label in Outfit, white, with a soft shadow so it reads on any wallpaper. */
    static TextView text(Context c, float sp, int weight, int color) {
        TextView t = new TextView(c);
        t.setTypeface(font(c, weight));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    static void shadow(TextView t) {
        float d = density(t.getContext());
        t.setShadowLayer(6 * d, 0, 1.5f * d, 0x66000000);
    }
}
