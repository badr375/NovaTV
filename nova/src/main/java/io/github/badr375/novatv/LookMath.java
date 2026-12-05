package io.github.badr375.novatv;

import java.util.Arrays;
import java.util.List;

/**
 * The arithmetic behind the appearance settings: grid geometry, concentric radii, focus scale, timing and
 * wallpaper ids. Pure Java, so every rule is unit-tested. Sizes are dp on a 960 x 540 dp canvas
 * (Apple's 1080p points / 2); sliders are 0..100.
 */
final class LookMath {
    private LookMath() {
    }

    /** Apple's tvOS safe area: 80 pt at the sides, 60 pt top and bottom. */
    static final float SAFE_SIDE = 40f;
    static final float SAFE_TOP = 30f;

    static final int MIN_COLUMNS = 4;
    static final int MAX_COLUMNS = 7;

    /** Built-in wallpapers, in the order Settings shows them; the last two are light. */
    static final List<String> WALLPAPERS = Arrays.asList(
            "midnight", "aurora", "sunset", "ocean", "graphite", "forest", "daylight", "mist");
    static final List<String> LIGHT_WALLPAPERS = Arrays.asList("daylight", "mist");
    static final String DEFAULT_WALLPAPER = "wall:midnight";

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static int columns(int value) {
        return clamp(value, MIN_COLUMNS, MAX_COLUMNS);
    }

    /** Gap between tiles. Spacing 40 gives Apple's 40 pt (20 dp). */
    static float gapDp(int spacing) {
        return lerp(12f, 32f, clamp(spacing, 0, 100) / 100f);
    }

    /** Height over width of a tile: 16:9 for TV banners, or the 5:3 of tvOS app icons. */
    static float aspect(boolean classic) {
        return classic ? 0.6f : 0.5625f;
    }

    /**
     * Grid geometry, {sideDp, tileWidthDp, tileHeightDp, gapDp}, for a screen widthDp wide. Tile size 100 fills the
     * safe area; 0 uses 80% of it. The grid is centred. With 5 columns, size 100 and spacing 40, tiles are Apple's
     * 320 pt (160 dp) with 40 pt gaps.
     */
    static float[] grid(float widthDp, int columns, int tileSize, int spacing, boolean classic) {
        int cols = columns(columns);
        float gap = gapDp(spacing);
        float avail = widthDp - 2 * SAFE_SIDE;
        float used = avail * lerp(0.8f, 1f, clamp(tileSize, 0, 100) / 100f);
        float tileW = (used - (cols - 1) * gap) / cols;
        float tileH = tileW * aspect(classic);
        float side = (widthDp - (cols * tileW + (cols - 1) * gap)) / 2f;
        return new float[]{side, tileW, tileH, gap};
    }

    /** Tile corner radius: 12% of the tile height, scaled by the Corner Radius setting (50 = 1x, 0..100 = 0.4x..1.6x). */
    static float tileRadius(float tileHeight, int radiusSetting) {
        return tileHeight * 0.12f * radiusScale(radiusSetting);
    }

    static float radiusScale(int radiusSetting) {
        return lerp(0.4f, 1.6f, clamp(radiusSetting, 0, 100) / 100f);
    }

    /** A container's radius is its child's plus the padding between them: corners stay concentric. */
    static float concentric(float childRadius, float padding) {
        return childRadius + padding;
    }

    /** Focus scale: Focus Zoom 0..100 gives 1.04..1.14; 50 is tvOS's 1.09 for 16:9 content. */
    static float focusScale(int zoom) {
        return lerp(1.04f, 1.14f, clamp(zoom, 0, 100) / 100f);
    }

    /** Duration multiplier: Animation Speed 50 is 1x, 0 is 2x slower, 100 is 2x faster. */
    static float durationScale(int speed) {
        return (float) Math.pow(2.0, (50 - clamp(speed, 0, 100)) / 50.0);
    }

    static long duration(long baseMs, int speed, boolean reduceMotion) {
        long ms = Math.round(baseMs * durationScale(speed));
        return reduceMotion ? Math.min(ms, 200) : ms;
    }

    /** Glass darkening over dark scenes (or whitening over light): Transparency 0 is dense, 100 is clear. */
    static float glassTone(int transparency, boolean light) {
        float t = clamp(transparency, 0, 100) / 100f;
        return light ? lerp(0.78f, 0.30f, t) : lerp(0.62f, 0.12f, t);
    }

    /** How small the frost bitmap is (screen width / this): Blur 0 is 6 (crisp), 100 is 28 (very soft). */
    static int frostDivisor(int blur) {
        return Math.round(lerp(6f, 28f, clamp(blur, 0, 100) / 100f));
    }

    /**
     * Wallpaper id from any stored value: "wall:<name>" and "file:<name>" pass through, 0.1.0's "preset:<scene>"
     * maps to the nearest new scene, anything else falls back to the default.
     */
    static String migrateWallpaper(String stored) {
        if (stored == null || stored.isEmpty()) return DEFAULT_WALLPAPER;
        if (stored.startsWith("file:")) return stored;
        if (stored.startsWith("wall:")) {
            return WALLPAPERS.contains(stored.substring(5)) ? stored : DEFAULT_WALLPAPER;
        }
        if (stored.startsWith("preset:")) {
            switch (stored.substring(7)) {
                case "aurora":
                    return "wall:aurora";
                case "dusk":
                case "ember":
                    return "wall:sunset";
                case "ocean":
                    return "wall:ocean";
                case "graphite":
                    return "wall:graphite";
                case "meadow":
                    return "wall:forest";
                default:
                    return DEFAULT_WALLPAPER;
            }
        }
        return DEFAULT_WALLPAPER;
    }

    /** Light appearance? "dark"/"light" decide; "auto" follows the wallpaper (a photo by its brightness, 0..1). */
    static boolean isLight(String appearance, String wallpaperId, float photoLuminance) {
        if ("light".equals(appearance)) return true;
        if ("dark".equals(appearance)) return false;
        if (wallpaperId != null && wallpaperId.startsWith("wall:")) {
            return LIGHT_WALLPAPERS.contains(wallpaperId.substring(5));
        }
        return photoLuminance > 0.62f;
    }

    /** Next value of a small cycling setting (tvOS Settings rows change value on each press). */
    static String cycle(List<String> values, String current) {
        int i = values.indexOf(current);
        return values.get((i + 1 + values.size()) % values.size());
    }
}
