package io.github.badr375.novatv;

/** Colour math on packed ARGB ints, without android.graphics, so it runs in JVM unit tests. */
final class Colors {
    private Colors() {
    }

    static int argb(int a, int r, int g, int b) {
        return (clamp255(a) << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    static int alpha(int c) {
        return c >>> 24;
    }

    static int red(int c) {
        return (c >> 16) & 0xFF;
    }

    static int green(int c) {
        return (c >> 8) & 0xFF;
    }

    static int blue(int c) {
        return c & 0xFF;
    }

    /** Straight interpolation of two ARGB colours, t in 0..1. */
    static int blend(int a, int b, float t) {
        float u = t < 0 ? 0 : (t > 1 ? 1 : t);
        return argb(Math.round(alpha(a) + (alpha(b) - alpha(a)) * u),
                Math.round(red(a) + (red(b) - red(a)) * u),
                Math.round(green(a) + (green(b) - green(a)) * u),
                Math.round(blue(a) + (blue(b) - blue(a)) * u));
    }

    /** Relative luminance 0..1 of an sRGB colour (Rec. 709 weights on linearised channels). */
    static float luminance(int c) {
        return (float) (0.2126 * lin(red(c)) + 0.7152 * lin(green(c)) + 0.0722 * lin(blue(c)));
    }

    private static double lin(int v) {
        double x = v / 255.0;
        return x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
    }

    static int withAlpha(int c, int a) {
        return (clamp255(a) << 24) | (c & 0xFFFFFF);
    }

    /**
     * The colour an icon reads as: the average of its opaque, saturated pixels, weighted by saturation, so a white
     * glyph on a red disc gives red rather than pink. Greyscale icons give their average grey. Fully transparent
     * input gives a neutral graphite.
     */
    static int dominant(int[] pixels) {
        double r = 0, g = 0, b = 0, w = 0;
        double gr = 0, gg = 0, gb = 0, gw = 0;
        for (int p : pixels) {
            int a = alpha(p);
            if (a < 128) continue;
            int pr = red(p), pg = green(p), pb = blue(p);
            int max = Math.max(pr, Math.max(pg, pb));
            int min = Math.min(pr, Math.min(pg, pb));
            double sat = max == 0 ? 0 : (max - min) / (double) max;
            gr += pr;
            gg += pg;
            gb += pb;
            gw += 1;
            if (sat < 0.2 || max < 40) continue;
            double weight = sat * sat;
            r += pr * weight;
            g += pg * weight;
            b += pb * weight;
            w += weight;
        }
        if (w > 0 && w >= gw * 0.02) return argb(255, (int) (r / w), (int) (g / w), (int) (b / w));
        if (gw > 0) return argb(255, (int) (gr / gw), (int) (gg / gw), (int) (gb / gw));
        return 0xFF3A3A3C;
    }

    /** HSL: {hue 0..360, saturation 0..1, lightness 0..1}. */
    static float[] toHsl(int c) {
        float r = red(c) / 255f, g = green(c) / 255f, b = blue(c) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2f;
        float h = 0, s = 0;
        float d = max - min;
        if (d > 1e-6f) {
            s = l > 0.5f ? d / (2f - max - min) : d / (max + min);
            if (max == r) h = ((g - b) / d + (g < b ? 6 : 0));
            else if (max == g) h = ((b - r) / d + 2);
            else h = ((r - g) / d + 4);
            h *= 60f;
        }
        return new float[]{h, s, l};
    }

    static int fromHsl(float h, float s, float l) {
        s = clamp01(s);
        l = clamp01(l);
        float c = (1 - Math.abs(2 * l - 1)) * s;
        float hp = ((h % 360f) + 360f) % 360f / 60f;
        float x = c * (1 - Math.abs(hp % 2 - 1));
        float r = 0, g = 0, b = 0;
        if (hp < 1) { r = c; g = x; }
        else if (hp < 2) { r = x; g = c; }
        else if (hp < 3) { g = c; b = x; }
        else if (hp < 4) { g = x; b = c; }
        else if (hp < 5) { r = x; b = c; }
        else { r = c; b = x; }
        float m = l - c / 2;
        return argb(255, Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255));
    }

    /**
     * The two ends of an app tile's background, from its icon colour: rich and fairly dark, so a white icon and white
     * text stay readable, never neon. {top, bottom}.
     */
    static int[] tileGradient(int base) {
        float[] hsl = toHsl(base);
        float s = Math.min(hsl[1], 0.75f);
        float top = clamp(hsl[2], 0.32f, 0.46f);
        return new int[]{fromHsl(hsl[0], s, top), fromHsl(hsl[0] + 8f, Math.min(1f, s * 1.05f), top * 0.55f)};
    }

    /** Separable box blur, in place, {@code passes} times. Used on a tiny copy of the wallpaper for the glass. */
    static void boxBlur(int[] px, int w, int h, int radius, int passes) {
        if (radius < 1 || w < 2 || h < 2) return;
        int[] tmp = new int[px.length];
        for (int p = 0; p < passes; p++) {
            blurPass(px, tmp, w, h, radius, true);
            blurPass(tmp, px, w, h, radius, false);
        }
    }

    private static void blurPass(int[] src, int[] dst, int w, int h, int r, boolean horizontal) {
        int lines = horizontal ? h : w;
        int len = horizontal ? w : h;
        int div = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = src[index(line, clampInt(i, 0, len - 1), w, horizontal)];
                sa += alpha(c);
                sr += red(c);
                sg += green(c);
                sb += blue(c);
            }
            for (int i = 0; i < len; i++) {
                dst[index(line, i, w, horizontal)] = argb(sa / div, sr / div, sg / div, sb / div);
                int out = src[index(line, clampInt(i - r, 0, len - 1), w, horizontal)];
                int in = src[index(line, clampInt(i + r + 1, 0, len - 1), w, horizontal)];
                sa += alpha(in) - alpha(out);
                sr += red(in) - red(out);
                sg += green(in) - green(out);
                sb += blue(in) - blue(out);
            }
        }
    }

    private static int index(int line, int i, int w, boolean horizontal) {
        return horizontal ? line * w + i : i * w + line;
    }

    /** Adds a little noise (±amount per channel) so gradients do not band on 8-bit TV panels. Deterministic. */
    static void dither(int[] px, int amount) {
        int seed = 0x2545F491;
        for (int i = 0; i < px.length; i++) {
            seed ^= seed << 13;
            seed ^= seed >>> 17;
            seed ^= seed << 5;
            int n = (seed & 0xFF) * (2 * amount + 1) / 256 - amount;
            int c = px[i];
            px[i] = argb(alpha(c), red(c) + n, green(c) + n, blue(c) + n);
        }
    }

    private static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
