package io.github.badr375.novatv;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.BlurMaskFilter;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The installed TV apps, and the artwork for their tiles. Runs on the background thread. */
final class AppCatalog {
    private AppCatalog() {
    }

    static final class App {
        final String pkg;
        final ComponentName component;
        final String label;
        final boolean leanback;
        final ActivityInfo info;

        App(String pkg, ComponentName component, String label, boolean leanback, ActivityInfo info) {
            this.pkg = pkg;
            this.component = component;
            this.label = label;
            this.leanback = leanback;
            this.info = info;
        }
    }

    /**
     * Every app with a TV entry (LEANBACK_LAUNCHER), plus phone-style apps with only a LAUNCHER entry, one per
     * package, the TV entry preferred, sorted by name. NovaTV itself is left out.
     */
    static List<App> load(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, App> byPkg = new LinkedHashMap<>();
        collect(pm, c.getPackageName(), Intent.CATEGORY_LEANBACK_LAUNCHER, true, byPkg);
        collect(pm, c.getPackageName(), Intent.CATEGORY_LAUNCHER, false, byPkg);
        List<App> apps = new ArrayList<>(byPkg.values());
        Collator collator = Collator.getInstance();
        apps.sort(new java.util.Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                return collator.compare(a.label, b.label);
            }
        });
        return apps;
    }

    private static void collect(PackageManager pm, String self, String category, boolean leanback,
                                Map<String, App> out) {
        List<ResolveInfo> list;
        try {
            list = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0);
        } catch (RuntimeException e) {
            return;
        }
        for (ResolveInfo ri : list) {
            ActivityInfo ai = ri.activityInfo;
            if (ai == null || ai.packageName == null || ai.packageName.equals(self)) continue;
            if (out.containsKey(ai.packageName)) continue;
            if (ai.applicationInfo != null && !ai.applicationInfo.enabled) continue;
            CharSequence label;
            try {
                label = ri.loadLabel(pm);
            } catch (RuntimeException e) {
                label = null;
            }
            String name = label != null && label.length() > 0 ? label.toString().trim() : ai.packageName;
            out.put(ai.packageName, new App(ai.packageName, new ComponentName(ai.packageName, ai.name), name,
                    leanback, ai));
        }
    }

    /** Artwork choice per app: the TV banner when there is one, the app icon, or a picture the person chose. */
    static final String ART_AUTO = "auto";
    static final String ART_ICON = "icon";

    /**
     * The tile artwork at w x h pixels. {@code mode} is {@link #ART_AUTO}, {@link #ART_ICON} or "file:<name>" (a
     * picture in {@code customDir}). A TV app's banner fills the tile over a backdrop in its own colour, in case the
     * banner is transparent. Otherwise the app gets a tile in the manner of a tvOS icon: its icon centred on a lit
     * field of its own colour, with no text (the name appears under the tile on focus).
     */
    static Bitmap art(Context c, App app, int w, int h, String mode, java.io.File customDir) {
        PackageManager pm = c.getPackageManager();
        if (mode != null && mode.startsWith("file:") && customDir != null) {
            Bitmap custom = Wallpapers.loadPhoto(new java.io.File(customDir, mode.substring(5)), w, h);
            if (custom != null) return custom;
        }
        // At xhdpi (banner) and xxhdpi (icon) or better: on a 213 dpi TV UI the default lookup picks low-density
        // artwork, which then blurs at focus zoom.
        int bannerRes = app.info.banner != 0 ? app.info.banner
                : app.info.applicationInfo != null ? app.info.applicationInfo.banner : 0;
        Drawable banner = ART_ICON.equals(mode) ? null : dense(pm, app, bannerRes, DisplayMetrics.DENSITY_XHIGH);
        Drawable icon = dense(pm, app, app.info.getIconResource(), DisplayMetrics.DENSITY_XXHIGH);
        try {
            if (banner == null && !ART_ICON.equals(mode)) banner = app.info.loadBanner(pm);
            if (banner == null && !ART_ICON.equals(mode) && app.info.applicationInfo != null) {
                banner = app.info.applicationInfo.loadBanner(pm);
            }
        } catch (RuntimeException | OutOfMemoryError ignored) {
        }
        try {
            if (icon == null) icon = app.info.loadIcon(pm);
        } catch (RuntimeException | OutOfMemoryError ignored) {
        }
        int base = icon != null ? dominant(icon) : (banner != null ? dominant(banner) : 0xFF3A3A3C);
        int[] g = Colors.tileGradient(base);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        bg.setShader(new LinearGradient(0, 0, w * 0.35f, h, g[0], g[1], Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bg);
        if (banner != null) {
            banner.setBounds(0, 0, w, h);
            banner.draw(canvas);
            return out;
        }
        // Light from above: a soft bloom behind the icon, as if the tile were lit from the top.
        Paint bloom = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        bloom.setShader(new RadialGradient(w * 0.5f, h * 0.18f, Math.max(w, h) * 0.75f,
                new int[]{0x38FFFFFF, 0x0AFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bloom);
        int iconSize = Math.round(h * 0.58f);
        int left = (w - iconSize) / 2;
        int top = (h - iconSize) / 2;
        // A soft contact shadow under the icon gives it depth on its field.
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(0x47000000);
        shadow.setMaskFilter(new BlurMaskFilter(iconSize * 0.09f, BlurMaskFilter.Blur.NORMAL));
        canvas.drawOval(left + iconSize * 0.12f, top + iconSize * 0.16f, left + iconSize * 0.88f,
                top + iconSize * 1.04f, shadow);
        if (icon != null) {
            icon.setBounds(left, top, left + iconSize, top + iconSize);
            icon.draw(canvas);
        }
        return out;
    }

    /**
     * The Top Shelf image for an app: its artwork flipped and blurred (what tvOS shows when an app has no Top Shelf
     * content), about 48 x 27 pixels, with its alpha already falling off to the bottom and sides.
     */
    static Bitmap ambient(Bitmap art) {
        if (art == null || art.isRecycled()) return null;
        int w = 48, h = 27;
        Bitmap small = Bitmap.createScaledBitmap(art, w, h, true);
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        if (small != art) small.recycle();
        int[] flipped = new int[w * h];
        for (int y = 0; y < h; y++) System.arraycopy(px, (h - 1 - y) * w, flipped, y * w, w);
        Colors.boxBlur(flipped, w, h, 2, 3);
        for (int y = 0; y < h; y++) {
            float fy = y / (float) (h - 1);
            float ay = 1f - smooth(0.35f, 1f, fy);
            for (int x = 0; x < w; x++) {
                float fx = x / (float) (w - 1);
                float ax = smooth(0f, 0.18f, fx) * (1f - smooth(0.82f, 1f, fx));
                int c = flipped[y * w + x];
                float[] hsl = Colors.toHsl(c);
                int toned = Colors.fromHsl(hsl[0], Math.min(1f, hsl[1] * 1.15f), Math.min(0.62f, hsl[2]));
                flipped[y * w + x] = Colors.withAlpha(toned, Math.round(255 * ay * (0.35f + 0.65f * ax)));
            }
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(flipped, 0, w, 0, 0, w, h);
        return out;
    }

    private static float smooth(float e0, float e1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - e0) / (e1 - e0)));
        return t * t * (3 - 2 * t);
    }

    /** An app's drawable at a given density or the nearest one it has; null when it cannot be loaded. */
    private static Drawable dense(PackageManager pm, App app, int res, int density) {
        if (res == 0 || app.info.applicationInfo == null) return null;
        try {
            Resources r = pm.getResourcesForApplication(app.info.applicationInfo);
            return r.getDrawableForDensity(res, density, null);
        } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** The colour a drawable reads as, from a 24 x 24 rendering of it. */
    private static int dominant(Drawable d) {
        try {
            Bitmap small = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            d.setBounds(0, 0, 24, 24);
            d.draw(c);
            int[] px = new int[24 * 24];
            small.getPixels(px, 0, 24, 0, 0, 24, 24);
            small.recycle();
            return Colors.dominant(px);
        } catch (RuntimeException e) {
            return 0xFF3A3A3C;
        }
    }
}
