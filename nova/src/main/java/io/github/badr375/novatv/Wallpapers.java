package io.github.badr375.novatv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Wallpapers: eight scenes of folded light rendered offline (assets/wallpapers, about 80 KB each; the generator is
 * nova/tools/make_wallpapers.py) and the person's own photos. Everything here runs on the background thread, once per
 * change; the Home Screen then draws one bitmap.
 */
final class Wallpapers {
    private Wallpapers() {
    }

    static String name(Context c, String id) {
        if (id.startsWith("file:")) return c.getString(R.string.wallpaper_photo);
        String n = id.startsWith("wall:") ? id.substring(5) : id;
        return n.isEmpty() ? n : n.substring(0, 1).toUpperCase(Locale.ROOT) + n.substring(1);
    }

    /** A built-in scene, decoded at w x h (or a smaller power-of-two reduction for thumbnails). */
    static Bitmap loadScene(Context c, String name, int w, int h) {
        try (InputStream in = c.getAssets().open("wallpapers/" + name + ".webp")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            o.inMutable = true;
            int sample = 1;
            while (1280 / (sample * 2) >= w && 720 / (sample * 2) >= h) sample *= 2;
            o.inSampleSize = sample;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            if (b == null) return null;
            if (b.getWidth() == w && b.getHeight() == h && b.isMutable()) return b;
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            new Canvas(out).drawBitmap(b, new Rect(0, 0, b.getWidth(), b.getHeight()), new Rect(0, 0, w, h),
                    new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
            b.recycle();
            return out;
        } catch (IOException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * A photo, decoded no larger than needed and cropped to fill w x h. Returns null when the file is not an image
     * that this TV can decode.
     */
    static Bitmap loadPhoto(File file, int w, int h) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap decoded;
        try {
            decoded = BitmapFactory.decodeFile(file.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
        if (decoded == null) return null;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float scale = Math.max(w / (float) decoded.getWidth(), h / (float) decoded.getHeight());
        int sw = Math.round(w / scale), sh = Math.round(h / scale);
        int sx = (decoded.getWidth() - sw) / 2, sy = (decoded.getHeight() - sh) / 2;
        c.drawBitmap(decoded, new Rect(sx, sy, sx + sw, sy + sh), new Rect(0, 0, w, h),
                new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
        decoded.recycle();
        return out;
    }

    /** A picture decoded at about the size needed to cover w x h, uncropped (for a focus point). */
    static Bitmap loadSampled(File file, int w, int h) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        try {
            return BitmapFactory.decodeFile(file.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** Average luminance 0..1, from a 16 x 9 reduction: decides a photo's Automatic appearance. */
    static float luminance(Bitmap b) {
        Bitmap small = Bitmap.createScaledBitmap(b, 16, 9, true);
        int[] px = new int[16 * 9];
        small.getPixels(px, 0, 16, 0, 0, 16, 9);
        if (small != b) small.recycle();
        float sum = 0;
        for (int p : px) sum += Colors.luminance(p);
        // Perceived brightness: luminance to lightness, roughly.
        return (float) Math.pow(sum / px.length, 1 / 2.2);
    }

    /**
     * Keeps text legible on any wallpaper without a visible band: a gentle darkening at the top (behind the clock) and
     * bottom (behind the grid) in the dark appearance, a gentle lightening in the light one. Stronger on photos.
     */
    static void bakeScrim(Bitmap b, boolean light, boolean photo) {
        int w = b.getWidth(), h = b.getHeight();
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.DITHER_FLAG);
        int tone = light ? 0xFFFFFF : 0x000000;
        int topA = photo ? (light ? 0x59 : 0x66) : (light ? 0x26 : 0x33);
        int botA = photo ? (light ? 0x66 : 0x8C) : (light ? 0x26 : 0x4D);
        p.setShader(new LinearGradient(0, 0, 0, h * 0.3f, Colors.withAlpha(tone, topA), Colors.withAlpha(tone, 0),
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.3f, p);
        p.setShader(new LinearGradient(0, h * 0.42f, 0, h, Colors.withAlpha(tone, 0), Colors.withAlpha(tone, botA),
                Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.42f, w, h, p);
    }

    /**
     * The tiny blurred copy all glass samples from: halved step by step (each step averages 2 x 2 pixels) down to
     * width / {@link LookMath#frostDivisor}, then box-blurred. One-time cost per wallpaper or Blur change.
     */
    /**
     * The backdrop of Regular Liquid Glass: a quarter-size copy (320 x 180 at 720p, 225 KB) softened by a box blur
     * whose radius follows the Blur setting (about 4 to 24 screen pixels). Made once per backdrop.
     */
    static Bitmap soften(Bitmap src, int blur) {
        if (src == null || src.isRecycled()) return null;
        int w = Math.max(16, src.getWidth() / 4), h = Math.max(9, src.getHeight() / 4);
        Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        int radius = Math.max(1, Math.round(LookMath.lerp(1f, 6f, LookMath.clamp(blur, 0, 100) / 100f)));
        Colors.boxBlur(px, w, h, radius, 3);
        Bitmap out = small.isMutable() && small != src ? small
                : Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    static Bitmap frost(Bitmap src, int blur) {
        int targetW = Math.max(16, src.getWidth() / LookMath.frostDivisor(blur));
        Bitmap cur = src;
        while (cur.getWidth() / 2 >= targetW) {
            Bitmap next = Bitmap.createScaledBitmap(cur, Math.max(1, cur.getWidth() / 2),
                    Math.max(1, cur.getHeight() / 2), true);
            if (cur != src) cur.recycle();
            cur = next;
        }
        if (cur.getWidth() != targetW) {
            Bitmap next = Bitmap.createScaledBitmap(cur, targetW, Math.max(1, targetW * src.getHeight() / src.getWidth()), true);
            if (cur != src) cur.recycle();
            cur = next;
        }
        if (cur == src) cur = src.copy(Bitmap.Config.ARGB_8888, true);
        int w = cur.getWidth(), h = cur.getHeight();
        int[] px = new int[w * h];
        cur.getPixels(px, 0, w, 0, 0, w, h);
        Colors.boxBlur(px, w, h, blur > 30 ? 2 : 1, 2);
        Bitmap out = cur.isMutable() ? cur : cur.copy(Bitmap.Config.ARGB_8888, true);
        out.setPixels(px, 0, w, 0, 0, w, h);
        if (out != cur) cur.recycle();
        return out;
    }

    /** Pictures in a folder, newest first. Only file types every TV decodes. */
    static List<File> photos(File dir) {
        List<File> out = new ArrayList<>();
        if (dir == null) return out;
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")
                    || n.endsWith(".webp"))) {
                out.add(f);
            }
        }
        out.sort(new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        return out;
    }
}
