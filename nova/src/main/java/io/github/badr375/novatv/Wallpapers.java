package io.github.badr375.novatv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Wallpapers: built-in gradient scenes rendered in code (no image files in the APK), and the person's own photos.
 * Everything here runs once per wallpaper change, on the background thread; the home screen then draws a single
 * bitmap.
 */
final class Wallpapers {
    private Wallpapers() {
    }

    /** Built-in scenes, in the order the settings show them. */
    static final List<String> PRESETS = Arrays.asList("aurora", "dusk", "ocean", "graphite", "meadow", "ember");
    static final String DEFAULT = "aurora";

    /** A built-in scene: a vertical base gradient and three soft glows. */
    private static final class Scene {
        final int top;
        final int bottom;
        final int[] glow;
        /** x, y and radius of each glow, as fractions of the width (radius) and of the size (x, y). */
        final float[] at;

        Scene(int top, int bottom, int[] glow, float[] at) {
            this.top = top;
            this.bottom = bottom;
            this.glow = glow;
            this.at = at;
        }
    }

    private static Scene scene(String id) {
        switch (id) {
            case "dusk":
                return new Scene(0xFF2A1408, 0xFF0E0704,
                        new int[]{0xC0FF8A3D, 0x80C2410C, 0x807C2D12},
                        new float[]{0.52f, 0.42f, 0.70f, 0.08f, 0.95f, 0.55f, 0.95f, 0.05f, 0.45f});
            case "ocean":
                return new Scene(0xFF031B34, 0xFF010A14,
                        new int[]{0x800EA5E9, 0x991E40AF, 0x5022D3EE},
                        new float[]{0.28f, 0.18f, 0.62f, 0.92f, 0.70f, 0.66f, 0.60f, 1.05f, 0.48f});
            case "graphite":
                return new Scene(0xFF1C1C1E, 0xFF0A0A0B,
                        new int[]{0x99404044, 0x40636366, 0x802C2C2E},
                        new float[]{0.25f, 0.15f, 0.75f, 0.88f, 0.55f, 0.55f, 0.50f, 1.05f, 0.60f});
            case "meadow":
                return new Scene(0xFF06241B, 0xFF020D09,
                        new int[]{0x7334D399, 0x4DA3E635, 0x990F766E},
                        new float[]{0.22f, 0.28f, 0.60f, 0.86f, 0.12f, 0.46f, 0.70f, 0.98f, 0.66f});
            case "ember":
                return new Scene(0xFF1A0610, 0xFF08020A,
                        new int[]{0x8CF43F5E, 0x73FB923C, 0x739333EA},
                        new float[]{0.18f, 0.22f, 0.58f, 0.82f, 0.38f, 0.52f, 0.55f, 1.02f, 0.62f});
            case "aurora":
            default:
                return new Scene(0xFF0B1026, 0xFF05060F,
                        new int[]{0x8C1FD1B2, 0x997B5CFF, 0x59FF5CA8},
                        new float[]{0.18f, 0.12f, 0.66f, 0.86f, 0.30f, 0.62f, 0.55f, 1.02f, 0.56f});
        }
    }

    /** Human name for a built-in scene id. */
    static String presetName(String id) {
        if (id.isEmpty()) return id;
        return id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1);
    }

    /** A built-in scene at w x h. Rendered small (half the screen) and drawn scaled up: gradients lose nothing. */
    static Bitmap renderPreset(String id, int w, int h) {
        Scene s = scene(PRESETS.contains(id) ? id : DEFAULT);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, s.top, s.bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        for (int i = 0; i < s.glow.length; i++) {
            int color = s.glow[i];
            float r = s.at[i * 3 + 2] * w;
            p.setShader(new RadialGradient(s.at[i * 3] * w, s.at[i * 3 + 1] * h, r,
                    new int[]{color, Colors.withAlpha(color, Colors.alpha(color) / 3), Colors.withAlpha(color, 0)},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
        }
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        Colors.dither(px, 2);
        b.setPixels(px, 0, w, 0, 0, w, h);
        return b;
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

    /** Darkens the top (behind the clock) and the bottom (behind the app grid) so white text always reads. */
    static void bakeScrim(Bitmap b, boolean photo) {
        int w = b.getWidth(), h = b.getHeight();
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h * 0.28f, photo ? 0x73000000 : 0x40000000, 0x00000000,
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.28f, p);
        p.setShader(new LinearGradient(0, h * 0.45f, 0, h, 0x00000000, photo ? 0x99000000 : 0x66000000,
                Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.45f, w, h, p);
    }

    /**
     * The tiny blurred copy the glass samples from: halved step by step (each step averages 2 x 2 pixels), then
     * box-blurred. About 80 x 45 pixels for a 720p screen.
     */
    static Bitmap frost(Bitmap src) {
        Bitmap cur = src;
        int targetW = Math.max(16, src.getWidth() / 16);
        while (cur.getWidth() / 2 >= targetW) {
            Bitmap next = Bitmap.createScaledBitmap(cur, Math.max(1, cur.getWidth() / 2),
                    Math.max(1, cur.getHeight() / 2), true);
            if (cur != src) cur.recycle();
            cur = next;
        }
        if (cur == src) cur = src.copy(Bitmap.Config.ARGB_8888, true);
        int w = cur.getWidth(), h = cur.getHeight();
        int[] px = new int[w * h];
        cur.getPixels(px, 0, w, 0, 0, w, h);
        Colors.boxBlur(px, w, h, 2, 2);
        Bitmap out = cur.isMutable() ? cur : cur.copy(Bitmap.Config.ARGB_8888, true);
        out.setPixels(px, 0, w, 0, 0, w, h);
        if (out != cur) cur.recycle();
        return out;
    }

    /** Photos in the wallpapers folder, newest first. Only file types every TV decodes. */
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
