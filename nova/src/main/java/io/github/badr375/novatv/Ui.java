package io.github.badr375.novatv;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * Sizes and type. The typeface is Inter 4, the open face closest to SF Pro, with its Display optical size for large
 * text. Text styles follow tvOS's (Apple's 1080p points / 2 in dp), and like SF Pro on tvOS they are mostly Medium.
 */
final class Ui {
    private Ui() {
    }

    static final int REGULAR = 400;
    static final int MEDIUM = 500;
    static final int SEMIBOLD = 600;

    /** tvOS text styles: size in dp, weight. */
    enum Style {
        TITLE1(38f, SEMIBOLD, true, -0.012f),
        TITLE3(24f, MEDIUM, true, -0.006f),
        HEADLINE(19f, SEMIBOLD, false, 0f),
        CALLOUT(15.5f, MEDIUM, false, 0f),
        BODY(14.5f, REGULAR, false, 0f),
        CAPTION(12.5f, MEDIUM, false, 0.004f);

        final float dp;
        final int weight;
        final boolean display;
        final float tracking;

        Style(float dp, int weight, boolean display, float tracking) {
            this.dp = dp;
            this.weight = weight;
            this.display = display;
            this.tracking = tracking;
        }
    }

    private static final Map<Integer, Typeface> FONTS = new HashMap<>();

    static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    static int dp(Context c, float dp) {
        return Math.round(dp * density(c));
    }

    /**
     * Inter at a weight, at the Display (32) or Text (14) optical size. Each instance is built once: building a
     * variable font costs about 10 ms on a TV CPU. Falls back to the system sans-serif if the asset cannot be read.
     */
    static synchronized Typeface font(Context c, int weight, boolean display) {
        int key = weight * 2 + (display ? 1 : 0);
        Typeface cached = FONTS.get(key);
        if (cached != null) return cached;
        Typeface built;
        try {
            AssetManager assets = c.getApplicationContext().getAssets();
            built = new Typeface.Builder(assets, "fonts/inter.ttf")
                    .setFontVariationSettings("'wght' " + weight + ", 'opsz' " + (display ? 32 : 14))
                    .setWeight(weight)
                    .build();
        } catch (RuntimeException e) {
            built = null;
        }
        if (built == null) built = Typeface.create("sans-serif", weight >= SEMIBOLD ? Typeface.BOLD : Typeface.NORMAL);
        FONTS.put(key, built);
        return built;
    }

    private static Typeface anton;

    /**
     * Anton, the condensed display face of the Top Shelf titles (SIL Open Font License; see ANTON-LICENSE-OFL.txt).
     * Falls back to a condensed system face.
     */
    static synchronized Typeface anton(Context c) {
        if (anton != null) return anton;
        try {
            anton = Typeface.createFromAsset(c.getApplicationContext().getAssets(), "fonts/anton.ttf");
        } catch (RuntimeException e) {
            anton = Typeface.create("sans-serif-condensed", Typeface.BOLD);
        }
        return anton;
    }

    /** Text at a size in design pixels ({@link Px}) and a weight: the sizes of the approved designs. */
    static TextView label(Context c, float sizePx, int weight, int color) {
        TextView t = new TextView(c);
        t.setTypeface(font(c, weight, sizePx >= 26f));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Px.f(sizePx));
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    static TextView text(Context c, Style style, int color) {
        TextView t = new TextView(c);
        style(t, style);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    static void style(TextView t, Style style) {
        t.setTypeface(font(t.getContext(), style.weight, style.display));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, style.dp);
        t.setLetterSpacing(style.tracking);
    }

    static void weight(TextView t, int weight, float sizeDp) {
        t.setTypeface(font(t.getContext(), weight, sizeDp >= 20f));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
    }

    /** A soft shadow for text that sits on the wallpaper, not on glass; none in light mode, where it would smudge. */
    static void wallText(TextView t, boolean light) {
        float d = density(t.getContext());
        if (light) t.setShadowLayer(0, 0, 0, 0);
        else t.setShadowLayer(8 * d, 0, 1.5f * d, 0x59000000);
    }
}
