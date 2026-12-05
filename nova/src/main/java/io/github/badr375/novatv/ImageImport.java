package io.github.badr375.novatv;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Every image NovaTV keeps passes through here, whatever it came from (USB drive, TV storage, phone, file picker,
 * Movie Database): it must decode as an image of sensible size; it is then scaled to at most 3840 x 2160 and written
 * again as a fresh JPEG. Re-encoding drops everything but the pixels (location, camera data, anything hidden in the
 * file), and keeps storage in check.
 */
final class ImageImport {
    static final int MAX_W = 3840;
    static final int MAX_H = 2160;
    static final long MAX_SOURCE = 40L * 1024 * 1024;

    private ImageImport() {
    }

    /** The result: the kept file and its size. */
    static final class Kept {
        final File file;
        final int width;
        final int height;

        Kept(File file, int width, int height) {
            this.file = file;
            this.width = width;
            this.height = height;
        }

        String size() {
            return width + " × " + height;
        }
    }

    /** {width, height} of an image file, or null if it is not one. */
    static int[] bounds(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        return o.outWidth > 0 && o.outHeight > 0 ? new int[]{o.outWidth, o.outHeight} : null;
    }

    /** Re-encodes {@code source} into {@code outDir} as {@code name} (.jpg). Null if it is not a usable image. */
    static Kept keep(File source, File outDir, String name) {
        if (source == null || !source.isFile() || source.length() > MAX_SOURCE) return null;
        int[] b = bounds(source);
        if (b == null || b[0] < 64 || b[1] < 64 || b[0] > 20000 || b[1] > 20000) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample(b[0], b[1], MAX_W, MAX_H);
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bmp;
        try {
            bmp = BitmapFactory.decodeFile(source.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
        if (bmp == null) return null;
        try {
            float s = Math.min(1f, Math.min(MAX_W / (float) bmp.getWidth(), MAX_H / (float) bmp.getHeight()));
            int w = Math.max(1, Math.round(bmp.getWidth() * s)), h = Math.max(1, Math.round(bmp.getHeight() * s));
            // Transparent pixels (PNG, WebP) on black, as JPEG has no alpha.
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(0xFF000000);
            c.drawBitmap(bmp, null, new android.graphics.Rect(0, 0, w, h),
                    new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
            bmp.recycle();
            File dest = unique(outDir, name);
            File temp = new File(outDir, dest.getName() + ".part");
            boolean ok;
            try (OutputStream os = new FileOutputStream(temp)) {
                ok = out.compress(Bitmap.CompressFormat.JPEG, 92, os);
            }
            out.recycle();
            if (!ok || !temp.renameTo(dest)) {
                if (!temp.delete()) temp.deleteOnExit();
                return null;
            }
            return new Kept(dest, w, h);
        } catch (IOException | OutOfMemoryError | RuntimeException e) {
            return null;
        }
    }

    /** Copies a content URI (file picker, MediaStore) to a temporary file, at most 40 MB, then keeps it. */
    static Kept keep(ContentResolver cr, Uri uri, File tempDir, File outDir, String name) {
        File temp = null;
        try {
            temp = File.createTempFile("import-", ".part", tempDir);
            long total = 0;
            try (InputStream in = cr.openInputStream(uri); OutputStream os = new FileOutputStream(temp)) {
                if (in == null) return null;
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_SOURCE) return null;
                    os.write(buf, 0, n);
                }
            }
            return keep(temp, outDir, name);
        } catch (IOException | RuntimeException e) {
            return null;
        } finally {
            if (temp != null && temp.exists() && !temp.delete()) temp.deleteOnExit();
        }
    }

    static int sample(int w, int h, int maxW, int maxH) {
        int s = 1;
        while (w / (s * 2) >= maxW && h / (s * 2) >= maxH) s *= 2;
        return s;
    }

    /** A file name in {@code dir} that is not taken yet: "name.jpg", "name-2.jpg", ... */
    static File unique(File dir, String base) {
        String clean = base.replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("^[-.]+", "");
        int dot = clean.lastIndexOf('.');
        if (dot > 0) clean = clean.substring(0, dot);
        if (clean.isEmpty()) clean = "image";
        if (clean.length() > 60) clean = clean.substring(0, 60);
        File f = new File(dir, clean + ".jpg");
        for (int i = 2; f.exists(); i++) f = new File(dir, clean + "-" + i + ".jpg");
        return f;
    }
}
