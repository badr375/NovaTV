package io.github.badr375.novatv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Renders an app's Top Shelf once, in the background, into one screen-sized bitmap: the chosen image cropped around
 * its focus point, or the App Banner composition (the banner on a field of its own colours, as tvOS shows an app
 * without Top Shelf content). Also builds the two tiny blurred copies: the frost the glass samples, and the deep blur
 * behind the app grid.
 */
final class ShelfRenderer {
    private ShelfRenderer() {
    }

    static final class Shelf {
        final String key;
        final Bitmap image;
        final Bitmap frost;
        final Bitmap deep;

        /** The softened copy Regular Liquid Glass bends. */
        Bitmap soft;

        Shelf(String key, Bitmap image, Bitmap frost, Bitmap deep) {
            this.key = key;
            this.image = image;
            this.frost = frost;
            this.deep = deep;
        }

        int bytes() {
            int b = 0;
            for (Bitmap x : new Bitmap[]{image, frost, deep, soft}) if (x != null) b += x.getByteCount();
            return b;
        }
    }

    /** Null for the wallpaper (nothing to draw). Runs on a worker thread. */
    static Shelf render(Context c, ShelfStore.Entry e, AppCatalog.App app, int w, int h, int blur) {
        Bitmap image = null;
        try {
            if ((e.kind == ShelfStore.KIND_IMAGE || e.kind == ShelfStore.KIND_STREAM) && e.file != null) {
                image = image(e, w, h);
            }
            // A scene, or the scene standing in for an image that could not be read.
            if (image == null && e.kind != ShelfStore.KIND_WALLPAPER && e.kind != ShelfStore.KIND_BANNER
                    && e.scene != null) {
                image = scene(c, e.scene, w, h);
            }
            if (image != null && (e.kind == ShelfStore.KIND_SCENE || e.kind == ShelfStore.KIND_STREAM)) {
                corner(image);
            }
            if (image == null && e.kind != ShelfStore.KIND_WALLPAPER && app != null) image = banner(c, app, w, h);
        } catch (OutOfMemoryError oom) {
            image = null;
        }
        if (image == null) return null;
        Shelf shelf = new Shelf(e.key(), image, Wallpapers.frost(image, blur), Wallpapers.frost(image, 100));
        shelf.soft = Wallpapers.soften(image, blur);
        return shelf;
    }

    /**
     * A soft shade in the top-left corner, under the app's logo: legible on bright skies, the rest of the image
     * untouched (no blur). Baked once into the rendered bitmap.
     */
    private static void corner(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        float r = w * 0.55f;
        android.graphics.RadialGradient g = new android.graphics.RadialGradient(0, 0, r,
                new int[]{0x5C000000, 0x33000000, 0x0F000000, 0x00000000}, new float[]{0f, 0.35f, 0.7f, 1f},
                Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(1f, 0.625f);
        g.setLocalMatrix(m);
        Paint p = new Paint(Paint.DITHER_FLAG);
        p.setShader(g);
        new Canvas(b).drawRect(0, 0, w, Math.min(h, r), p);
    }

    /** A scenery photograph from the app's assets, scaled to cover the screen. */
    static Bitmap scene(Context c, String name, int w, int h) {
        Bitmap src;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inMutable = true;
        try (java.io.InputStream in = c.getAssets().open("shelf/" + name + ".webp")) {
            src = BitmapFactory.decodeStream(in, null, opts);
        } catch (java.io.IOException ex) {
            return null;
        }
        if (src == null) return null;
        if (src.getWidth() == w && src.getHeight() == h) return src;
        float[] r = ShelfOptions.cover(src.getWidth(), src.getHeight(), w, h, 0.5f);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(src, new Rect(Math.round(r[0]), Math.round(r[1]), Math.round(r[2]),
                Math.round(r[3])), new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
        src.recycle();
        return out;
    }

    /** A scene at card size, for Top Shelf Artwork. */
    static Bitmap sceneThumb(Context c, String name, int w, int h) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 4;
        try (java.io.InputStream in = c.getAssets().open("shelf/" + name + ".webp")) {
            return BitmapFactory.decodeStream(in, null, o);
        } catch (java.io.IOException | OutOfMemoryError ex) {
            return null;
        }
    }

    private static Bitmap image(ShelfStore.Entry e, int w, int h) {
        int[] b = ImageImport.bounds(e.file);
        if (b == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        int s = 1;
        while (b[0] / (s * 2) >= w && b[1] / (s * 2) >= h) s *= 2;
        o.inSampleSize = s;
        Bitmap src = BitmapFactory.decodeFile(e.file.getAbsolutePath(), o);
        if (src == null) return null;
        float[] r = ShelfOptions.cover(src.getWidth(), src.getHeight(), w, h, ShelfOptions.focusX(e.position));
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(src, new Rect(Math.round(r[0]), Math.round(r[1]), Math.round(r[2]),
                Math.round(r[3])), new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
        src.recycle();
        return out;
    }

    /**
     * The App Banner composition: the banner's own colours, blurred, fill the screen and darken towards the bottom;
     * the banner itself sits sharp on the right, lifted on a shadow.
     */
    private static Bitmap banner(Context c, AppCatalog.App app, int w, int h) {
        int bw = Math.round(w * 0.42f), bh = Math.round(bw * 0.5625f);
        Bitmap art = AppCatalog.art(c, app, bw, bh, AppCatalog.ART_AUTO, null);
        if (art == null) return null;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Bitmap wash = Bitmap.createScaledBitmap(art, 16, 9, true);
        int[] px = new int[16 * 9];
        wash.getPixels(px, 0, 16, 0, 0, 16, 9);
        Colors.boxBlur(px, 16, 9, 2, 3);
        wash = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
        wash.setPixels(px, 0, 16, 0, 0, 16, 9);
        cv.drawBitmap(wash, null, new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
        wash.recycle();
        Paint shade = new Paint(Paint.DITHER_FLAG);
        shade.setShader(new LinearGradient(0, 0, 0, h, 0x14000000, 0x8C000000, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, shade);
        float right = w - w * (150f / LookMath.DESIGN_W), top = h * 0.2f;
        RectF dst = new RectF(right - bw, top, right, top + bh);
        float radius = bh * 0.09f;
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(0x73000000);
        shadow.setMaskFilter(new BlurMaskFilter(bh * 0.08f, BlurMaskFilter.Blur.NORMAL));
        cv.drawRoundRect(dst.left, dst.top + bh * 0.06f, dst.right, dst.bottom + bh * 0.06f, radius, radius, shadow);
        Path clip = new Path();
        Glass.continuous(clip, dst.left, dst.top, dst.right, dst.bottom, radius);
        int save = cv.save();
        cv.clipPath(clip);
        cv.drawBitmap(art, null, dst, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        cv.restoreToCount(save);
        art.recycle();
        return out;
    }
}
