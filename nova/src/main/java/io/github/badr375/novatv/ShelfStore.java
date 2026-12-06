package io.github.badr375.novatv;

import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Top Shelf artwork: the global settings, each app's choice (image, App Banner or nothing), its title, title style,
 * focus point and dimming, and the images kept for it on the TV. Everything lives in NovaTV's own preferences and its
 * own folder, so it works offline and is removed with the app.
 */
final class ShelfStore {
    static final String K_MODE = "shelf.mode";
    static final String K_FALLBACK = "shelf.fallback";
    static final String K_TITLES = "shelf.titles";
    static final String K_MOTION = "shelf.motion";
    static final String K_DIM = "shelf.dim";
    static final String K_TMDB = "tmdb.on";
    static final String K_SCOPE = "tmdb.scope";
    static final String K_LANG = "tmdb.lang";
    /** Top Shelf from what each streaming app offers (TMDB and JustWatch), when the Movie Database is on. */
    static final String K_STREAM = "tmdb.stream";

    private static final String ART = "shelf.art.";
    private static final String TITLE = "shelf.title.";
    private static final String STYLE = "shelf.style.";
    private static final String POS = "shelf.pos.";
    private static final String DIM = "shelf.dim.";
    private static final String FILE_TITLE = "shelf.ftitle.";

    static final String BANNER = "banner";

    /** What the Top Shelf shows for an app. */
    static final int KIND_WALLPAPER = 0;
    static final int KIND_IMAGE = 1;
    static final int KIND_BANNER = 2;
    /** A scenery photograph, with the app's logo. */
    static final int KIND_SCENE = 3;
    /** A backdrop of a title the app streams (from the Movie Database), with the app's logo. */
    static final int KIND_STREAM = 4;

    static final class Entry {
        final String pkg;
        final int kind;
        final File file;
        final String title;
        final boolean showTitle;
        final String position;
        final float dim;
        /** The scene to show, and the one to fall back on if the image cannot be read. */
        String scene;
        /** Show the app's logo (icon and name) at the top left. */
        boolean logo;

        Entry(String pkg, int kind, File file, String title, boolean showTitle, String position, float dim) {
            this.pkg = pkg;
            this.kind = kind;
            this.file = file;
            this.title = title;
            this.showTitle = showTitle;
            this.position = position;
            this.dim = dim;
        }

        /** Identifies the rendered image: a new key means a new bitmap. */
        String key() {
            return pkg + "|" + kind + "|" + (file != null ? file.getName() + file.lastModified() : "") + "|" + position
                    + "|" + scene;
        }
    }

    private final SharedPreferences p;
    private final File dir;
    private File streamDir;
    private boolean streamReady;
    private List<String> order = Collections.emptyList();

    ShelfStore(SharedPreferences prefs, File artworkDir) {
        p = prefs;
        dir = artworkDir;
        // 0.2.0's "Top Shelf off" becomes Artwork: Wallpaper.
        if (!p.contains(K_MODE) && !p.getBoolean(Look.K_TOP_SHELF, true)) {
            p.edit().putString(K_MODE, "wallpaper").apply();
        }
    }

    File dir() {
        return dir;
    }

    /** Where streaming-app backdrops are cached, and whether they may be used (Movie Database on, with a token). */
    void setStream(File cacheDir, boolean ready) {
        streamDir = cacheDir;
        streamReady = ready;
    }

    File streamDir() {
        return streamDir;
    }

    /** Whether to look for an app's streaming backdrops now. */
    boolean streamOn() {
        return streamReady && tmdbOn() && p.getBoolean(K_STREAM, true) && streamDir != null;
    }

    /** The Home Screen order (Top Row first): it gives neighbouring apps different scenes. */
    void setOrder(List<String> pkgs) {
        order = new ArrayList<>(pkgs);
    }

    /** The scene an app shows today. */
    String scene(String pkg) {
        return ShelfOptions.sceneFor(order.indexOf(pkg), System.currentTimeMillis() / StreamArt.DAY, pkg);
    }

    String get(String key, List<String> values) {
        return ShelfOptions.pick(p.getString(key, values.get(0)), values);
    }

    void put(String key, String value) {
        p.edit().putString(key, value).apply();
    }

    String mode() {
        return get(K_MODE, ShelfOptions.MODES);
    }

    boolean titlesOn() {
        return "on".equals(get(K_TITLES, ShelfOptions.TITLES));
    }

    boolean panning() {
        return "pan".equals(get(K_MOTION, ShelfOptions.MOTIONS));
    }

    boolean tmdbOn() {
        return p.getBoolean(K_TMDB, false);
    }

    void setTmdbOn(boolean on) {
        p.edit().putBoolean(K_TMDB, on).apply();
    }

    // ------------------------------------------------------------------------------------- per app

    String art(String pkg) {
        return p.getString(ART + pkg, "");
    }

    void setArt(String pkg, String value) {
        p.edit().putString(ART + pkg, value).apply();
    }

    /** Chooses an image for an app, and its title when the image came with one (a movie's name). */
    void setImage(String pkg, File f) {
        SharedPreferences.Editor e = p.edit().putString(ART + pkg, "file:" + f.getName());
        String t = fileTitle(f);
        if (!t.isEmpty()) e.putString(TITLE + pkg, t);
        e.apply();
    }

    String title(String pkg, String fallback) {
        String t = p.getString(TITLE + pkg, null);
        return t != null ? t : fallback;
    }

    void setTitle(String pkg, String title) {
        p.edit().putString(TITLE + pkg, title).apply();
    }

    String style(String pkg) {
        return ShelfOptions.pick(p.getString(STYLE + pkg, "text"), ShelfOptions.STYLES);
    }

    void setStyle(String pkg, String v) {
        p.edit().putString(STYLE + pkg, v).apply();
    }

    String position(String pkg) {
        String v = p.getString(POS + pkg, "center");
        return ShelfOptions.POSITIONS.contains(v) ? v : "center";
    }

    void setPosition(String pkg, String v) {
        p.edit().putString(POS + pkg, v).apply();
    }

    String dim(String pkg) {
        return ShelfOptions.effectiveDim(p.getString(DIM + pkg, null), p.getString(K_DIM, "low"));
    }

    void setDim(String pkg, String v) {
        p.edit().putString(DIM + pkg, v).apply();
    }

    /** The title a file brought with it: a movie's name, or one taken from the file name. */
    String fileTitle(File f) {
        String t = p.getString(FILE_TITLE + f.getName(), null);
        return t != null ? t : ShelfOptions.titleFromFile(f.getName());
    }

    void setFileTitle(String name, String title) {
        p.edit().putString(FILE_TITLE + name, title).apply();
    }

    /**
     * What the Top Shelf shows for an app now, everything resolved: the app's own choice; else what the app streams
     * (when that is on and cached); else the fallback (scenery, banner or wallpaper). Reads only local files.
     */
    Entry entry(String pkg, String appLabel) {
        String mode = mode();
        String fallback = get(K_FALLBACK, ShelfOptions.FALLBACKS);
        int kind;
        File file = null;
        String scene = scene(pkg);
        String streamTitle = null;
        if ("wallpaper".equals(mode)) {
            kind = KIND_WALLPAPER;
        } else if (BANNER.equals(mode)) {
            kind = KIND_BANNER;
        } else {
            String a = art(pkg);
            if (a.startsWith("file:")) {
                File f = new File(dir, a.substring(5));
                if (f.isFile()) file = f;
            }
            if (a.startsWith("scene:") && ShelfOptions.SCENES.contains(a.substring(6))) scene = a.substring(6);
            StreamArt.Art stream = file == null && a.isEmpty() && streamOn()
                    ? StreamArt.cached(streamDir, pkg, System.currentTimeMillis()) : null;
            if (file != null) {
                kind = KIND_IMAGE;
            } else if (a.startsWith("scene:")) {
                kind = KIND_SCENE;
            } else if (BANNER.equals(a)) {
                kind = KIND_BANNER;
            } else if (stream != null) {
                kind = KIND_STREAM;
                file = stream.file;
                streamTitle = stream.title;
            } else {
                kind = "wallpaper".equals(fallback) ? KIND_WALLPAPER : BANNER.equals(fallback) ? KIND_BANNER
                        : KIND_SCENE;
            }
        }
        String title;
        if (kind == KIND_STREAM) {
            title = streamTitle != null ? streamTitle : appLabel;
        } else {
            title = title(pkg, kind == KIND_IMAGE && !fileTitle(file).isEmpty() ? fileTitle(file) : appLabel);
        }
        boolean show = titlesOn() && "text".equals(style(pkg));
        Entry e = new Entry(pkg, kind, file, title, show, kind == KIND_STREAM ? "center" : position(pkg),
                ShelfOptions.dimAlpha(dim(pkg)));
        e.scene = scene;
        e.logo = show && (kind == KIND_SCENE || kind == KIND_STREAM);
        return e;
    }

    // --------------------------------------------------------------------------------------- files

    /** Every image kept for the Top Shelf, newest first. */
    List<File> images() {
        File[] all = dir.listFiles();
        if (all == null) return Collections.emptyList();
        List<File> out = new ArrayList<>();
        for (File f : all) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"))) {
                out.add(f);
            }
        }
        Collections.sort(out, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        return out;
    }

    /** {count, bytes} of the images downloaded from the Movie Database. */
    long[] downloaded() {
        long count = 0, bytes = 0;
        for (File f : images()) {
            if (f.getName().startsWith("tmdb-")) {
                count++;
                bytes += f.length();
            }
        }
        return new long[]{count, bytes};
    }

    void delete(File f) {
        String name = f.getName();
        if (!f.delete() && f.exists()) return;
        SharedPreferences.Editor e = p.edit().remove(FILE_TITLE + name);
        for (String k : new ArrayList<>(p.getAll().keySet())) {
            if (k.startsWith(ART) && ("file:" + name).equals(p.getString(k, null))) e.remove(k);
        }
        e.apply();
    }

    void clearDownloaded() {
        for (File f : images()) {
            if (f.getName().startsWith("tmdb-")) delete(f);
        }
    }

    /** Every app back to its default Top Shelf; images stay on the TV. */
    void resetAll() {
        SharedPreferences.Editor e = p.edit();
        for (String k : new ArrayList<>(p.getAll().keySet())) {
            for (String prefix : Arrays.asList(ART, TITLE, STYLE, POS, DIM)) {
                if (k.startsWith(prefix)) e.remove(k);
            }
        }
        e.apply();
    }

    static String size(long bytes) {
        if (bytes >= 1024L * 1024) return Math.round(bytes / (1024f * 1024f)) + " MB";
        return Math.max(1, Math.round(bytes / 1024f)) + " KB";
    }
}
