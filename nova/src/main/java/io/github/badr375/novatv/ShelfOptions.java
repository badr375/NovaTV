package io.github.badr375.novatv;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Top Shelf choices and the rules behind them, pure Java and unit-tested. Values are stored as these strings; the first
 * of each list is the default, as in the approved designs.
 */
final class ShelfOptions {
    private ShelfOptions() {
    }

    // Global, in Settings > Top Shelf.
    static final List<String> MODES = Arrays.asList("perapp", "wallpaper", "banner");
    /** When an app has no artwork of its own: scenery (the default), its banner, or the wallpaper. */
    static final List<String> FALLBACKS = Arrays.asList("scenery", "banner", "wallpaper");

    /**
     * The scenery of the Top Shelf (assets/shelf/NAME.webp, 1280 x 720): public-domain and Unsplash-licence
     * photographs, credited in SCENERY-CREDITS.md.
     */
    static final List<String> SCENES = Arrays.asList("summit", "canyon", "mesa", "jellyfish", "reflection", "dunes",
            "valley", "startrails", "ocean", "slotcanyon", "pier", "nightearth", "meadow", "facade", "nebula");

    /**
     * The scene for the app at {@code position} on the Home Screen (Top Row first) on day {@code day}: neighbours get
     * different scenes, and every app moves on to the next scene each day.
     */
    static String sceneFor(int position, long day, String pkg) {
        int n = SCENES.size();
        long base = position >= 0 ? position : (pkg == null ? 0 : (pkg.hashCode() & 0x7fffffffL));
        return SCENES.get((int) Math.floorMod(base + day, (long) n));
    }

    /** "slotcanyon" gives "Slot Canyon": the names shown on the Top Shelf Artwork cards. */
    static String sceneName(String scene) {
        switch (scene) {
            case "slotcanyon":
                return "Slot Canyon";
            case "startrails":
                return "Star Trails";
            case "nightearth":
                return "Earth at Night";
            default:
                return scene.isEmpty() ? "" : Character.toUpperCase(scene.charAt(0)) + scene.substring(1);
        }
    }
    static final List<String> TITLES = Arrays.asList("on", "off");
    static final List<String> MOTIONS = Arrays.asList("pan", "still");
    static final List<String> DIMS = Arrays.asList("low", "off", "medium");

    // Per app, in Top Shelf Artwork.
    static final List<String> STYLES = Arrays.asList("text", "hidden");
    /** Focus point; the default is "center", the middle value. */
    static final List<String> POSITIONS = Arrays.asList("left", "center", "right");
    /** An app's own dimming; unset, it follows the global Dimming. */
    static final List<String> APP_DIMS = Arrays.asList("off", "low", "medium");

    /** TMDB search scope. */
    static final List<String> SCOPES = Arrays.asList("both", "movie", "tv");
    static final List<String> LANGUAGES = Arrays.asList("device", "en");

    static String pick(String value, List<String> allowed) {
        return allowed.contains(value) ? value : allowed.get(0);
    }

    /** Extra darkening over the artwork: Off 0, Low 12%, Medium 28% (the design's values). */
    static float dimAlpha(String dim) {
        if ("low".equals(dim)) return 0.12f;
        if ("medium".equals(dim)) return 0.28f;
        return 0f;
    }

    /** An app's dimming, or the global one when the app follows it. */
    static String effectiveDim(String appDim, String globalDim) {
        return APP_DIMS.contains(appDim) ? appDim : pick(globalDim, DIMS);
    }

    /** Horizontal focus point of a cropped image, 0..1: Left 20%, Center 50%, Right 80%. */
    static float focusX(String position) {
        if ("left".equals(position)) return 0.2f;
        if ("right".equals(position)) return 0.8f;
        return 0.5f;
    }

    /**
     * The source rectangle {left, top, right, bottom} of a {@code w} x {@code h} image that covers a {@code dw} x
     * {@code dh} screen, its centre near {@code fx} across, kept inside the image.
     */
    static float[] cover(float w, float h, float dw, float dh, float fx) {
        float scale = Math.max(dw / w, dh / h);
        float sw = dw / scale, sh = dh / scale;
        float left = LookMath.clamp(fx * w - sw / 2f, 0f, w - sw);
        float top = (h - sh) / 2f;
        return new float[]{left, top, left + sw, top + sh};
    }

    /**
     * A title for the Top Shelf, upper case as in the designs, on one line or split in two at the space nearest the
     * middle ("TEARS OF\nSTEEL"). Names of 11 characters or fewer stay on one line.
     */
    static String[] titleLines(String title) {
        if (title == null) return new String[0];
        String t = title.trim().replaceAll("\\s+", " ").toUpperCase(Locale.getDefault());
        if (t.isEmpty()) return new String[0];
        if (t.length() <= 11 || t.indexOf(' ') < 0) return new String[]{t};
        int mid = t.length() / 2, best = -1;
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) == ' ' && (best < 0 || Math.abs(i - mid) < Math.abs(best - mid))) best = i;
        }
        return new String[]{t.substring(0, best), t.substring(best + 1)};
    }

    /** Title size in design px: 96 for one line, 74 for two, as in the reference. */
    static float titleSize(int lines) {
        return lines >= 2 ? 74f : 96f;
    }

    /** A title from an image's file name: "sintel-city_2.jpg" gives "Sintel City 2". */
    static String titleFromFile(String fileName) {
        if (fileName == null) return "";
        String n = fileName;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        if (n.startsWith("tmdb-") || n.startsWith("art-") || n.startsWith("phone-") || n.startsWith("usb-")) {
            return "";
        }
        n = n.replaceAll("[_\\-.]+", " ").trim();
        StringBuilder b = new StringBuilder();
        for (String w : n.split(" ")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }

    /** Below this width an imported image is flagged as low resolution (amber), as in the Import design. */
    static boolean lowResolution(int width, int height) {
        return width < 1920 || height < 800;
    }
}
