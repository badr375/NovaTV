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
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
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

    /**
     * The tile artwork at w x h pixels. A TV app's banner fills the tile, over a backdrop in its own colour in case
     * the banner is transparent. An app without one gets a tvOS-style tile: its icon on a gradient taken from the
     * icon's colour, with the app's name.
     */
    static Bitmap art(Context c, App app, int w, int h) {
        PackageManager pm = c.getPackageManager();
        // At xhdpi (banner) and xxhdpi (icon) or better: on a 213 dpi TV UI the default lookup picks low-density
        // artwork, which then blurs at focus zoom.
        int bannerRes = app.info.banner != 0 ? app.info.banner
                : app.info.applicationInfo != null ? app.info.applicationInfo.banner : 0;
        Drawable banner = dense(pm, app, bannerRes, DisplayMetrics.DENSITY_XHIGH);
        Drawable icon = dense(pm, app, app.info.getIconResource(), DisplayMetrics.DENSITY_XXHIGH);
        try {
            if (banner == null) banner = app.info.loadBanner(pm);
            if (banner == null && app.info.applicationInfo != null) banner = app.info.applicationInfo.loadBanner(pm);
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
        bg.setShader(new LinearGradient(0, 0, w * 0.3f, h, g[0], g[1], Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bg);
        if (banner != null) {
            banner.setBounds(0, 0, w, h);
            banner.draw(canvas);
            return out;
        }
        // Icon tile: the icon centred in the upper part, the name below it.
        int iconSize = Math.round(h * 0.46f);
        int left = (w - iconSize) / 2;
        int top = Math.round(h * 0.14f);
        if (icon != null) {
            icon.setBounds(left, top, left + iconSize, top + iconSize);
            icon.draw(canvas);
        }
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Ui.WHITE);
        tp.setTypeface(Ui.font(c, Ui.MEDIUM));
        tp.setTextSize(h * 0.135f);
        tp.setShadowLayer(h * 0.03f, 0, h * 0.01f, 0x55000000);
        CharSequence name = TextUtils.ellipsize(app.label, tp, w * 0.86f, TextUtils.TruncateAt.END);
        float textW = tp.measureText(name, 0, name.length());
        canvas.drawText(name, 0, name.length(), (w - textW) / 2f, h * 0.86f, tp);
        return out;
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
