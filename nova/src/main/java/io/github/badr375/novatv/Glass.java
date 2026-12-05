package io.github.badr375.novatv;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Simulated Liquid Glass, painted without a real-time blur. The wallpaper is blurred once, at a tiny size, when it or
 * the Blur setting changes ({@link #setFrost}); a glass surface draws the part of that bitmap behind it, scaled up
 * with bilinear filtering, re-toned towards black (dark) or white (light), with a faint sheen and a specular edge that
 * is brightest at the top-left with a softer echo at the bottom-right. Shapes have continuous (superellipse-like)
 * corners. A few textured paths per surface: about as cheap as a colour fill on the TV's GPU.
 */
final class Glass {
    private static final Set<View> SURFACES = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());
    private static Bitmap frost;
    private static int screenW = 1;
    private static int screenH = 1;
    private static int tone = 0x66000000;
    private static boolean light;
    private static boolean edges = true;

    private final Paint frostPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint tonePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hairPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final Path shape = new Path();
    private final Path rimShape = new Path();
    private final int[] loc = new int[2];
    private BitmapShader shader;
    private Bitmap shaderBitmap;
    private float w;
    private float h;
    private float radius;
    private float density = 1f;
    private float shapeRadius = -1;
    private boolean shapeLight;
    private int ownTone;
    private boolean hasOwnTone;

    Glass() {
        rimPaint.setStyle(Paint.Style.STROKE);
        hairPaint.setStyle(Paint.Style.STROKE);
    }

    static void register(View v) {
        SURFACES.add(v);
    }

    /** The blurred wallpaper all glass samples from, and the window size it stands for. */
    static void setFrost(Bitmap blurred, int windowW, int windowH) {
        frost = blurred;
        screenW = Math.max(1, windowW);
        screenH = Math.max(1, windowH);
        invalidateAll();
    }

    /** The material for the current appearance: tone strength from Transparency, and whether edges catch light. */
    static void setMaterial(boolean lightMode, float toneAlpha, boolean edgeLight) {
        light = lightMode;
        tone = Colors.withAlpha(lightMode ? 0xFFFFFF : 0x0A0A0C, Math.round(255 * toneAlpha));
        edges = edgeLight;
        invalidateAll();
    }

    static boolean isLight() {
        return light;
    }

    static void invalidateAll() {
        for (View v : SURFACES.toArray(new View[0])) {
            if (v != null) v.invalidate();
        }
    }

    /**
     * A tint of this surface's own, as the designs give each glass element (the tray, the sidebar, a row): the
     * frosted image is drawn, then this colour over it, instead of the shared tone.
     */
    void setTone(int argb) {
        ownTone = argb;
        hasOwnTone = true;
    }

    void setSize(float width, float height, float cornerRadius, float densityScale) {
        w = width;
        h = height;
        radius = cornerRadius;
        density = densityScale;
        shapeRadius = -1;
    }

    /** Paints the glass for a view of the current size; {@code lift} 0..1 brightens it (a focused control). */
    void draw(Canvas canvas, View view, float lift) {
        if (w <= 0 || h <= 0) return;
        float r = Math.min(radius, Math.min(w, h) / 2f);
        if (r != shapeRadius || shapeLight != light) buildShapes(r);
        Bitmap f = frost;
        if (f != null && !f.isRecycled()) {
            if (shaderBitmap != f) {
                shader = new BitmapShader(f, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                shaderBitmap = f;
                frostPaint.setShader(shader);
            }
            view.getLocationInWindow(loc);
            matrix.setScale(screenW / (float) f.getWidth(), screenH / (float) f.getHeight());
            matrix.postTranslate(-loc[0], -loc[1]);
            // A scaled view (focus) samples the frost behind its scaled outline, not its unscaled one.
            float sx = view.getScaleX(), sy = view.getScaleY();
            if (sx != 1f || sy != 1f) matrix.postScale(1f / sx, 1f / sy);
            shader.setLocalMatrix(matrix);
            canvas.drawPath(shape, frostPaint);
        }
        tonePaint.setColor(hasOwnTone ? ownTone : tone);
        canvas.drawPath(shape, tonePaint);
        if (lift > 0f) {
            tonePaint.setColor(Colors.withAlpha(0xFFFFFF, Math.round(255 * lift)));
            canvas.drawPath(shape, tonePaint);
        }
        canvas.drawPath(shape, sheenPaint);
        if (light) canvas.drawPath(rimShape, hairPaint);
        if (edges) canvas.drawPath(rimShape, rimPaint);
    }

    Path path() {
        return shape;
    }

    private void buildShapes(float r) {
        shapeRadius = r;
        shapeLight = light;
        continuous(shape, 0, 0, w, h, r);
        float stroke = Math.max(1f, density);
        float in = stroke / 2f;
        continuous(rimShape, in, in, w - in, h - in, Math.max(0, r - in));
        rimPaint.setStrokeWidth(stroke);
        // Specular edge: bright where light enters (top-left), fading, with a softer echo at the bottom-right.
        int a = light ? 255 : 150;
        rimPaint.setShader(new LinearGradient(0, 0, w, h,
                new int[]{Colors.withAlpha(0xFFFFFF, a), Colors.withAlpha(0xFFFFFF, a / 5),
                        Colors.withAlpha(0xFFFFFF, a / 12), Colors.withAlpha(0xFFFFFF, a / 3)},
                new float[]{0f, 0.32f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        hairPaint.setStrokeWidth(stroke);
        hairPaint.setColor(0x14000000);
        // A soft sheen across the top: light caught by the surface, not a stripe.
        sheenPaint.setShader(new LinearGradient(0, 0, 0, h * 0.5f,
                new int[]{light ? 0x33FFFFFF : 0x14FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
    }

    /**
     * A rounded rectangle with continuous corners: each corner eases out of the straight edge over 1.53 radii, the
     * curvature Apple uses for its rounded rectangles (the published "iOS 7 rounded rect" Bezier approximation).
     */
    static void continuous(Path p, float left, float top, float right, float bottom, float radius) {
        p.reset();
        float width = right - left, height = bottom - top;
        if (radius >= Math.min(width, height) / 2f - 0.5f) {
            // Capsules and circles keep true round ends, as Apple's do.
            float half = Math.min(width, height) / 2f;
            p.addRoundRect(left, top, right, bottom, half, half, Path.Direction.CW);
            return;
        }
        float r = Math.min(radius, Math.min(width, height) / 2f / 1.52866483f);
        if (r <= 0) {
            p.addRect(left, top, right, bottom, Path.Direction.CW);
            return;
        }
        p.moveTo(left + 1.52866483f * r, top);
        p.lineTo(right - 1.52866471f * r, top);
        // Top right.
        p.cubicTo(right - 1.08849323f * r, top, right - 0.86840689f * r, top, right - 0.66993427f * r, top + 0.06549600f * r);
        p.lineTo(right - 0.63149399f * r, top + 0.07491100f * r);
        p.cubicTo(right - 0.37282392f * r, top + 0.16905899f * r, right - 0.16906013f * r, top + 0.37282401f * r,
                right - 0.07491176f * r, top + 0.63149399f * r);
        p.cubicTo(right, top + 0.86840701f * r, right, top + 1.08849299f * r, right, top + 1.52866483f * r);
        p.lineTo(right, bottom - 1.52866471f * r);
        // Bottom right.
        p.cubicTo(right, bottom - 1.08849323f * r, right, bottom - 0.86840689f * r, right - 0.06549600f * r, bottom - 0.66993427f * r);
        p.lineTo(right - 0.07491100f * r, bottom - 0.63149399f * r);
        p.cubicTo(right - 0.16905899f * r, bottom - 0.37282392f * r, right - 0.37282401f * r, bottom - 0.16906013f * r,
                right - 0.63149399f * r, bottom - 0.07491176f * r);
        p.cubicTo(right - 0.86840701f * r, bottom, right - 1.08849299f * r, bottom, right - 1.52866483f * r, bottom);
        p.lineTo(left + 1.52866471f * r, bottom);
        // Bottom left.
        p.cubicTo(left + 1.08849323f * r, bottom, left + 0.86840689f * r, bottom, left + 0.66993427f * r, bottom - 0.06549600f * r);
        p.lineTo(left + 0.63149399f * r, bottom - 0.07491100f * r);
        p.cubicTo(left + 0.37282392f * r, bottom - 0.16905899f * r, left + 0.16906013f * r, bottom - 0.37282401f * r,
                left + 0.07491176f * r, bottom - 0.63149399f * r);
        p.cubicTo(left, bottom - 0.86840701f * r, left, bottom - 1.08849299f * r, left, bottom - 1.52866483f * r);
        p.lineTo(left, top + 1.52866471f * r);
        // Top left.
        p.cubicTo(left, top + 1.08849323f * r, left, top + 0.86840689f * r, left + 0.06549600f * r, top + 0.66993427f * r);
        p.lineTo(left + 0.07491100f * r, top + 0.63149399f * r);
        p.cubicTo(left + 0.16905899f * r, top + 0.37282392f * r, left + 0.37282401f * r, top + 0.16906013f * r,
                left + 0.63149399f * r, top + 0.07491176f * r);
        p.cubicTo(left + 0.86840701f * r, top, left + 1.08849299f * r, top, left + 1.52866483f * r, top);
        p.close();
    }
}
