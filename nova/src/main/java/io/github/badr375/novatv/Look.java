package io.github.badr375.novatv;

import android.animation.TimeInterpolator;
import android.content.SharedPreferences;
import android.view.animation.PathInterpolator;

import java.util.Arrays;
import java.util.List;

/**
 * The appearance settings, read from and written to NovaTV's preferences, and the design tokens they resolve to for
 * the current appearance (dark or light). One instance, shared by every view; {@link #load} refreshes it.
 * Keys from 0.1.0 (wallpaper, columns, clock) are kept, so an update keeps the person's choices.
 */
final class Look {
    // 0.1.0 keys, unchanged.
    static final String K_WALLPAPER = "wallpaper";
    static final String K_COLUMNS = "columns";
    static final String K_CLOCK = "clock";
    // 0.2.0 keys.
    static final String K_APPEARANCE = "look.appearance";
    static final String K_TILE_SIZE = "look.tileSize";
    static final String K_SPACING = "look.spacing";
    static final String K_SHAPE = "look.shape";
    static final String K_RADIUS = "look.radius";
    static final String K_NAMES = "look.names";
    static final String K_TOP_SHELF = "look.topShelf";
    static final String K_DOCK = "look.dock";
    static final String K_TRANSPARENCY = "look.transparency";
    static final String K_BLUR = "look.blur";
    static final String K_EDGES = "look.edges";
    /** Liquid Glass variant: Regular (blurred, adaptive) or Clear (sharp, with a dimming layer). */
    static final String K_GLASS = "look.glass";
    /** Rendering: Automatic (full lensing, dropped if frames run slow), Full, or Optimized (no lens). */
    static final String K_RENDER = "look.render";
    static final String K_SPEED = "look.speed";
    static final String K_ZOOM = "look.zoom";
    static final String K_SWEEP = "look.sweep";
    static final String K_SHADOWS = "look.shadows";
    static final String K_REDUCE_MOTION = "look.reduceMotion";
    static final String K_CLOCK_SHOW = "look.clockShow";
    static final String K_CLOCK_PLACE = "look.clockPlace";
    static final String K_CLOCK_WEIGHT = "look.clockWeight";
    static final String K_PHOTO_LUMA = "look.photoLuma";

    /** Every key Restore Default Appearance clears: appearance only, never the app layout. */
    static final List<String> APPEARANCE_KEYS = Arrays.asList(K_WALLPAPER, K_COLUMNS, K_CLOCK, K_APPEARANCE,
            K_TILE_SIZE, K_SPACING, K_SHAPE, K_RADIUS, K_NAMES, K_TOP_SHELF, K_DOCK, K_TRANSPARENCY, K_BLUR, K_EDGES, K_GLASS, K_RENDER,
            K_SPEED, K_ZOOM, K_SWEEP, K_SHADOWS, K_REDUCE_MOTION, K_CLOCK_SHOW, K_CLOCK_PLACE, K_CLOCK_WEIGHT,
            K_PHOTO_LUMA, ShelfStore.K_MODE, ShelfStore.K_FALLBACK, ShelfStore.K_TITLES, ShelfStore.K_MOTION,
            ShelfStore.K_DIM);

    static final List<String> APPEARANCES = Arrays.asList("auto", "dark", "light");
    static final List<String> SHAPES = Arrays.asList("classic", "wide");
    static final List<String> NAMES = Arrays.asList("focus", "always", "never");
    static final List<String> DOCKS = Arrays.asList("glass", "clear", "none");
    static final List<String> GLASSES = Arrays.asList("regular", "clear");
    static final List<String> RENDERS = Arrays.asList("auto", "full", "optimized");
    static final List<String> CLOCK_SHOWS = Arrays.asList("timedate", "time", "off");
    static final List<String> CLOCK_PLACES = Arrays.asList("right", "left");
    static final List<String> CLOCK_FORMATS = Arrays.asList(ClockText.AUTO, ClockText.H12, ClockText.H24);
    static final List<String> CLOCK_WEIGHTS = Arrays.asList("regular", "medium", "semibold");

    private static final Look INSTANCE = new Look();

    static Look get() {
        return INSTANCE;
    }

    String wallpaper = LookMath.DEFAULT_WALLPAPER;
    String appearance = "auto";
    int columns = 6;
    int tileSize = 100;
    int spacing = 40;
    String shape = "classic";
    int radius = 50;
    String names = "focus";
    boolean topShelf = true;
    String dock = "glass";
    int transparency = 50;
    int blur = 55;
    boolean edges = true;
    String glass = "regular";
    String render = "auto";
    int speed = 50;
    int zoom = 50;
    boolean sweep = true;
    boolean shadows = true;
    boolean reduceMotion;
    String clockShow = "timedate";
    String clockPlace = "right";
    String clockFormat = ClockText.AUTO;
    String clockWeight = "medium";
    float photoLuma = 0.3f;

    /** Resolved appearance. */
    boolean light;

    private Look() {
    }

    void load(SharedPreferences p) {
        wallpaper = LookMath.migrateWallpaper(p.getString(K_WALLPAPER, LookMath.DEFAULT_WALLPAPER));
        appearance = pick(p.getString(K_APPEARANCE, "auto"), APPEARANCES);
        columns = LookMath.columns(p.getInt(K_COLUMNS, 6));
        tileSize = p.getInt(K_TILE_SIZE, 100);
        spacing = p.getInt(K_SPACING, 40);
        shape = pick(p.getString(K_SHAPE, "classic"), SHAPES);
        radius = p.getInt(K_RADIUS, 50);
        names = pick(p.getString(K_NAMES, "focus"), NAMES);
        topShelf = p.getBoolean(K_TOP_SHELF, true);
        dock = pick(p.getString(K_DOCK, "glass"), DOCKS);
        transparency = p.getInt(K_TRANSPARENCY, 50);
        blur = p.getInt(K_BLUR, 55);
        edges = p.getBoolean(K_EDGES, true);
        glass = pick(p.getString(K_GLASS, "regular"), GLASSES);
        render = pick(p.getString(K_RENDER, "auto"), RENDERS);
        speed = p.getInt(K_SPEED, 50);
        zoom = p.getInt(K_ZOOM, 50);
        sweep = p.getBoolean(K_SWEEP, true);
        shadows = p.getBoolean(K_SHADOWS, true);
        reduceMotion = p.getBoolean(K_REDUCE_MOTION, false);
        clockShow = pick(p.getString(K_CLOCK_SHOW, "timedate"), CLOCK_SHOWS);
        clockPlace = pick(p.getString(K_CLOCK_PLACE, "right"), CLOCK_PLACES);
        clockFormat = pick(p.getString(K_CLOCK, ClockText.AUTO), CLOCK_FORMATS);
        clockWeight = pick(p.getString(K_CLOCK_WEIGHT, "medium"), CLOCK_WEIGHTS);
        photoLuma = p.getFloat(K_PHOTO_LUMA, 0.3f);
        light = LookMath.isLight(appearance, wallpaper, photoLuma);
    }

    /** A stored choice, or its default (Medium for the clock weight, else the first value). */
    String get(SharedPreferences p, String key, List<String> values) {
        String def = K_CLOCK_WEIGHT.equals(key) ? "medium" : values.get(0);
        return pick(p.getString(key, def), values);
    }

    private static String pick(String value, List<String> allowed) {
        return allowed.contains(value) ? value : allowed.get(0);
    }

    static void restoreDefaults(SharedPreferences p) {
        SharedPreferences.Editor e = p.edit();
        for (String k : APPEARANCE_KEYS) e.remove(k);
        e.apply();
    }

    boolean classic() {
        return "classic".equals(shape);
    }

    float focusScale() {
        return reduceMotion ? Math.min(LookMath.focusScale(zoom), 1.06f) : LookMath.focusScale(zoom);
    }

    long ms(long base) {
        return LookMath.duration(base, speed, reduceMotion);
    }

    // ---- colour tokens (Apple's label and system colours) ----

    int label() {
        return light ? 0xFF1C1C1E : 0xFFFFFFFF;
    }

    int label2() {
        return light ? 0x993C3C43 : 0x99EBEBF5;
    }

    int label3() {
        return light ? 0x4D3C3C43 : 0x4DEBEBF5;
    }

    /** Platter fill inside glass, at rest. */
    int fill() {
        return light ? 0x0F000000 : 0x17FFFFFF;
    }

    /** A focused platter: near-opaque white, with dark content on it, in both appearances. */
    int fillFocused() {
        return 0xF7FFFFFF;
    }

    int onFocused() {
        return 0xFF1C1C1E;
    }

    int onFocused2() {
        return 0x991C1C1E;
    }

    int separator() {
        return light ? 0x1F3C3C43 : 0x1FEBEBF5;
    }

    int blue() {
        return light ? 0xFF0088FF : 0xFF0091FF;
    }

    int green() {
        return light ? 0xFF34C759 : 0xFF30D158;
    }

    int red() {
        return light ? 0xFFFF383C : 0xFFFF4245;
    }

    /** Behind panels: a light dim so the Home Screen stays readable as a live preview. */
    int scrim(boolean strong) {
        if (light) return strong ? 0x40000000 : 0x14000000;
        return strong ? 0x73000000 : 0x26000000;
    }

    // ---- motion ----

    /** Apple's ease-out. */
    static final TimeInterpolator EASE_OUT = new PathInterpolator(0.2f, 0f, 0f, 1f);
    /** The iOS sheet curve: quick start, long gentle settle. */
    static final TimeInterpolator SHEET = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    /** Ease-in-out for cross-fades. */
    static final TimeInterpolator SMOOTH = new PathInterpolator(0.42f, 0f, 0.58f, 1f);
}
