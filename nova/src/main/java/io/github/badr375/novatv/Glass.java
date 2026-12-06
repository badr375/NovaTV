package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * NovaTV's Liquid Glass. Android 11 has no runtime shaders and no live blur, so the material is built from what its
 * GPU does fast:
 * <ul>
 * <li><b>Lensing.</b> The backdrop (the Top Shelf, the wallpaper or a screen's background) is drawn through a
 * triangle mesh whose texture coordinates are bent by Snell's law across a squircle bezel ({@link GlassOptics}):
 * sharp for Clear glass, from a softened copy for Regular. One {@code drawVertices} call per surface; meshes are
 * computed once per size and shared.</li>
 * <li><b>Adaptive tint.</b> The brightness of the backdrop under each surface sets its tint and dimming, as Apple's
 * material darkens over bright content and the clear variant gains its dimming layer.</li>
 * <li><b>Specular rim.</b> A thin highlight with a softer inner glow runs around the edge, brightest towards the light
 * and with an echo on the far side; the light leans towards the focus and moves when the focus moves.</li>
 * <li><b>Materialize.</b> Glass appears by bending light in from flat (lens 0 to 1) rather than by fading.</li>
 * </ul>
 * Nothing animates at rest. In Optimized mode (chosen in Settings, or automatically when frames run slow) the mesh is
 * skipped: the softened backdrop is drawn flat with the same tint and rim.
 */
final class Glass {
    static final int RENDER_AUTO = 0;
    static final int RENDER_FULL = 1;
    static final int RENDER_OPTIMIZED = 2;

    private static final Set<View> SURFACES = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());
    private static final List<Backdrop> STACK = new ArrayList<>();
    private static Backdrop base = new Backdrop(null);
    private static int render = RENDER_AUTO;
    private static boolean degraded;
    private static boolean clear;
    private static boolean light;
    private static boolean edges = true;
    private static int transparency = 50;
    private static float lightAngle = -100f;
    private static ValueAnimator lightAnim;
    private static int screenW = 1;
    private static int screenH = 1;

    /** What glass bends: a backdrop image as drawn on screen, in three resolutions. */
    static final class Backdrop {
        final Object owner;
        Bitmap sharp;
        Bitmap soft;
        Bitmap frost;
        /** Where the images are drawn, in window pixels. */
        final RectF dst = new RectF();
        int version;
        int[] luma;
        int lumaW;
        int lumaH;

        Backdrop(Object owner) {
            this.owner = owner;
        }

        void set(Bitmap s, Bitmap so, Bitmap f) {
            sharp = s;
            soft = so;
            frost = f;
            version++;
            luma = null;
            Bitmap l = f != null ? f : so;
            if (l != null && !l.isRecycled()) {
                lumaW = l.getWidth();
                lumaH = l.getHeight();
                if ((long) lumaW * lumaH <= 32 * 1024) {
                    int[] px = new int[lumaW * lumaH];
                    l.getPixels(px, 0, lumaW, 0, 0, lumaW, lumaH);
                    luma = new int[px.length];
                    for (int i = 0; i < px.length; i++) luma[i] = Math.round(255 * Colors.luminance(px[i]));
                }
            }
        }

        /** Mean luminance 0..1 of the backdrop under a window rectangle. */
        float lumaAt(float left, float top, float right, float bottom) {
            if (luma == null || dst.width() <= 0) return 0.3f;
            int x0 = clampI((int) ((left - dst.left) / dst.width() * lumaW), lumaW);
            int x1 = clampI((int) Math.ceil((right - dst.left) / dst.width() * lumaW), lumaW);
            int y0 = clampI((int) ((top - dst.top) / dst.height() * lumaH), lumaH);
            int y1 = clampI((int) Math.ceil((bottom - dst.top) / dst.height() * lumaH), lumaH);
            long sum = 0;
            int n = 0;
            for (int y = y0; y <= y1 && y < lumaH; y++) {
                for (int x = x0; x <= x1 && x < lumaW; x++) {
                    sum += luma[y * lumaW + x];
                    n++;
                }
            }
            return n == 0 ? 0.3f : sum / (255f * n);
        }

        private static int clampI(int v, int size) {
            return Math.max(0, Math.min(size - 1, v));
        }
    }

    // ------------------------------------------------------------------------------------- global

    static void register(View v) {
        SURFACES.add(v);
    }

    static void setScreen(int w, int h) {
        screenW = Math.max(1, w);
        screenH = Math.max(1, h);
        if (base.dst.isEmpty()) base.dst.set(0, 0, screenW, screenH);
    }

    /** The Home Screen's backdrop: the Top Shelf (or wallpaper) at full, softened and tiny sizes. */
    static void setBase(Bitmap sharp, Bitmap soft, Bitmap frost) {
        base.set(sharp, soft, frost);
        if (STACK.isEmpty()) invalidateAll();
    }

    /** Where the Home Screen's backdrop is drawn (the Top Shelf's slow pan and grid zoom move it). */
    static void setBaseRect(float left, float top, float right, float bottom) {
        if (base.dst.left == left && base.dst.top == top && base.dst.right == right && base.dst.bottom == bottom) return;
        base.dst.set(left, top, right, bottom);
        if (STACK.isEmpty()) invalidateAll();
    }

    /** A full-screen page brings its own backdrop; glass on it bends that one until it closes. */
    static void push(Object owner, Bitmap sharp, Bitmap soft, Bitmap frost) {
        Backdrop b = find(owner);
        if (b == null) {
            b = new Backdrop(owner);
            STACK.add(b);
        }
        b.dst.set(0, 0, screenW, screenH);
        b.set(sharp, soft, frost);
        invalidateAll();
    }

    static void pop(Object owner) {
        Backdrop b = find(owner);
        if (b != null) {
            STACK.remove(b);
            invalidateAll();
        }
    }

    private static Backdrop find(Object owner) {
        for (Backdrop b : STACK) if (b.owner == owner) return b;
        return null;
    }

    static Backdrop current() {
        return STACK.isEmpty() ? base : STACK.get(STACK.size() - 1);
    }

    /** Regular or Clear, light or dark, how transparent, whether edges catch light. */
    static void setMaterial(boolean lightMode, boolean clearGlass, int transparencySetting, boolean edgeLight) {
        light = lightMode;
        clear = clearGlass;
        transparency = transparencySetting;
        edges = edgeLight;
        invalidateAll();
    }

    static void setRender(int mode) {
        render = mode;
        if (mode != RENDER_AUTO) degraded = false;
        invalidateAll();
    }

    /** Automatic rendering found frames running slow: drop the lens until the setting changes. */
    static void setDegraded(boolean on) {
        if (degraded == on) return;
        degraded = on;
        invalidateAll();
    }

    static boolean degraded() {
        return degraded;
    }

    static boolean lensing() {
        return render == RENDER_FULL || (render == RENDER_AUTO && !degraded);
    }

    static boolean isLight() {
        return light;
    }

    /** Moves the light towards the focus (window x), over half a second; nothing runs afterwards. */
    static void lightToward(float focusX, boolean animate) {
        float target = GlassOptics.lightAngle(focusX, screenW);
        if (Math.abs(target - lightAngle) < 0.5f) return;
        if (lightAnim != null) lightAnim.cancel();
        if (!animate || Look.get().reduceMotion) {
            lightAngle = target;
            invalidateAll();
            return;
        }
        lightAnim = ValueAnimator.ofFloat(lightAngle, target);
        lightAnim.setDuration(Look.get().ms(520));
        lightAnim.setInterpolator(Look.EASE_OUT);
        lightAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                lightAngle = (float) a.getAnimatedValue();
                invalidateAll();
            }
        });
        lightAnim.start();
    }

    static void invalidateAll() {
        for (View v : SURFACES.toArray(new View[0])) {
            if (v != null && v.isShown()) v.invalidate();
        }
    }

    // ----------------------------------------------------------------------------------- per surface

    private final Paint meshPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint flatPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hairPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final Matrix rimMatrix = new Matrix();
    private final Path shape = new Path();
    private final Path rimShape = new Path();
    private final Path glowShape = new Path();
    private final int[] loc = new int[2];
    private BitmapShader meshShader;
    private Bitmap meshBitmap;
    private BitmapShader flatShader;
    private Bitmap flatBitmap;
    private SweepGradient rimGradient;
    private GlassOptics.Mesh mesh;
    private float[] texs;
    private float w;
    private float h;
    private float radius;
    private float density = 1f;
    private float shapeRadius = -1;
    private int ownTone;
    private boolean hasOwnTone;
    // What the texture coordinates were computed for.
    private float texX = Float.NaN;
    private float texY;
    private float texScale;
    private float texLens;
    private int texVersion = -1;
    private Backdrop texBackdrop;
    private RectF texDst = new RectF();
    // Cached luminance under the surface.
    private float lumaX = Float.NaN;
    private float lumaY;
    private int lumaVersion = -1;
    private Backdrop lumaBackdrop;
    private float luma = 0.3f;

    Glass() {
        rimPaint.setStyle(Paint.Style.STROKE);
        hairPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.STROKE);
    }

    /** A tint of this surface's own (the designs give the tray, sidebar and rows theirs); it adapts to the backdrop. */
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
        mesh = null;
        texX = Float.NaN;
    }

    /**
     * Paints the glass. {@code lift} 0..1 turns it white (a focused tvOS control); {@code appear} 0..1 is how far it
     * has materialized; {@code lens} scales the bending (focused glass bends a little more).
     */
    void draw(Canvas canvas, View view, float lift, float appear, float lens) {
        if (w <= 0 || h <= 0) return;
        float r = Math.min(radius, Math.min(w, h) / 2f);
        if (r != shapeRadius) buildShapes(r);
        Backdrop b = current();
        view.getLocationInWindow(loc);
        float s = view.getScaleX();
        float wx = loc[0], wy = loc[1];
        // Adaptive: how bright is the backdrop under this surface (recomputed only when it moves or changes).
        if (wx != lumaX || wy != lumaY || b != lumaBackdrop || b.version != lumaVersion) {
            luma = b.lumaAt(wx, wy, wx + w * s, wy + h * s);
            lumaX = wx;
            lumaY = wy;
            lumaBackdrop = b;
            lumaVersion = b.version;
        }
        Bitmap src = clear && b.sharp != null ? b.sharp : b.soft != null ? b.soft : b.frost;
        if (src != null && src.isRecycled()) src = null;
        boolean full = lensing() && src != null && appear > 0f && canvas.isHardwareAccelerated();
        if (full) {
            drawLens(canvas, b, src, wx, wy, s, lens * appear);
        } else if (src != null) {
            drawFlat(canvas, b, src, wx, wy, s);
        }
        drawTint(canvas, appear);
        if (lift > 0f) {
            tintPaint.setColor(Colors.withAlpha(0xFFFFFF, Math.round(255 * lift)));
            canvas.drawPath(shape, tintPaint);
        }
        if (appear > 0f) {
            sheenPaint.setAlpha(Math.round(255 * appear));
            canvas.drawPath(shape, sheenPaint);
        }
        if (light) canvas.drawPath(rimShape, hairPaint);
        if (edges && appear > 0f) drawRim(canvas, appear * (1f - 0.5f * lift));
    }

    private void drawLens(Canvas canvas, Backdrop b, Bitmap src, float wx, float wy, float s, float lens) {
        if (mesh == null) mesh = GlassOptics.mesh(w, h, Math.min(radius, Math.min(w, h) / 2f), Px.scale());
        if (meshBitmap != src) {
            meshShader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            meshBitmap = src;
            meshPaint.setShader(meshShader);
        }
        matrix.setScale(b.dst.width() / src.getWidth(), b.dst.height() / src.getHeight());
        matrix.postTranslate(b.dst.left, b.dst.top);
        meshShader.setLocalMatrix(matrix);
        if (texs == null || texs.length != mesh.verts.length) {
            texs = new float[mesh.verts.length];
            texX = Float.NaN;
        }
        if (wx != texX || wy != texY || s != texScale || lens != texLens || b != texBackdrop
                || b.version != texVersion || !texDst.equals(b.dst)) {
            float[] v = mesh.verts, o = mesh.offsets;
            for (int i = 0; i < v.length; i += 2) {
                texs[i] = wx + (v[i] + o[i] * lens) * s;
                texs[i + 1] = wy + (v[i + 1] + o[i + 1] * lens) * s;
            }
            texX = wx;
            texY = wy;
            texScale = s;
            texLens = lens;
            texBackdrop = b;
            texVersion = b.version;
            texDst.set(b.dst);
        }
        int save = canvas.save();
        canvas.clipPath(shape);
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, mesh.verts.length, mesh.verts, 0, texs, 0, null, 0,
                mesh.indices, 0, mesh.indices.length, meshPaint);
        canvas.restoreToCount(save);
    }

    /** Optimized: the softened backdrop behind the surface, flat, with no lens. */
    private void drawFlat(Canvas canvas, Backdrop b, Bitmap src, float wx, float wy, float s) {
        if (flatBitmap != src) {
            flatShader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            flatBitmap = src;
            flatPaint.setShader(flatShader);
        }
        matrix.setScale(b.dst.width() / src.getWidth(), b.dst.height() / src.getHeight());
        matrix.postTranslate(b.dst.left - wx, b.dst.top - wy);
        // A scaled view (focus) samples the backdrop behind its scaled outline, not its unscaled one.
        if (s != 1f) matrix.postScale(1f / s, 1f / s);
        flatShader.setLocalMatrix(matrix);
        canvas.drawPath(shape, flatPaint);
    }

    /** Tint and dimming that follow the backdrop's brightness. */
    private void drawTint(Canvas canvas, float appear) {
        if (light) {
            int a = Math.round(255 * appear * LookMath.lerp(0.62f, 0.38f, transparency / 100f));
            tintPaint.setColor(Colors.withAlpha(0xF5F5F7, a));
            canvas.drawPath(shape, tintPaint);
            return;
        }
        float dim;
        if (hasOwnTone) {
            float own = Colors.alpha(ownTone) / 255f;
            dim = clear ? GlassOptics.dimFor(luma, true, transparency)
                    : own * LookMath.lerp(0.75f, 1.6f, luma) * LookMath.lerp(1.3f, 0.7f, transparency / 100f);
            tintPaint.setColor(Colors.withAlpha(clear ? 0x000000 : ownTone & 0xFFFFFF,
                    Math.round(255 * LookMath.clamp(dim * appear, 0f, 0.85f))));
        } else {
            dim = GlassOptics.dimFor(luma, clear, transparency);
            tintPaint.setColor(Colors.withAlpha(0x0A0A0C, Math.round(255 * LookMath.clamp(dim * appear, 0f, 0.85f))));
        }
        canvas.drawPath(shape, tintPaint);
        float glow = GlassOptics.glowFor(luma, clear) * appear;
        if (glow > 0f) {
            tintPaint.setColor(Colors.withAlpha(0xFFFFFF, Math.round(255 * glow)));
            canvas.drawPath(shape, tintPaint);
        }
    }

    /** The specular rim: a crisp highlight and a soft inner glow, both turned towards the light. */
    private void drawRim(Canvas canvas, float strength) {
        rimMatrix.setRotate(lightAngle, w / 2f, h / 2f);
        rimGradient.setLocalMatrix(rimMatrix);
        int a = Math.round(255 * strength);
        rimPaint.setAlpha(a);
        canvas.drawPath(rimShape, rimPaint);
        glowPaint.setAlpha(Math.round(a * 0.45f));
        canvas.drawPath(glowShape, glowPaint);
    }

    Path path() {
        return shape;
    }

    private void buildShapes(float r) {
        shapeRadius = r;
        continuous(shape, 0, 0, w, h, r);
        float stroke = Math.max(1f, 1.2f * Px.scale());
        float in = stroke / 2f;
        continuous(rimShape, in, in, w - in, h - in, Math.max(0, r - in));
        float soft = Math.max(2f, 3.5f * Px.scale());
        float gi = stroke + soft / 2f;
        continuous(glowShape, gi, gi, w - gi, h - gi, Math.max(0, r - gi));
        // Around the edge from the light: bright, fading, dark at the sides, a softer echo opposite (light leaving).
        rimGradient = new SweepGradient(w / 2f, h / 2f,
                new int[]{0xF2FFFFFF, 0x80FFFFFF, 0x14FFFFFF, 0x05FFFFFF, 0x66FFFFFF, 0x05FFFFFF, 0x14FFFFFF,
                        0x80FFFFFF, 0xF2FFFFFF},
                new float[]{0f, 0.07f, 0.2f, 0.36f, 0.5f, 0.64f, 0.8f, 0.93f, 1f});
        rimPaint.setShader(rimGradient);
        rimPaint.setStrokeWidth(stroke);
        glowPaint.setShader(rimGradient);
        glowPaint.setStrokeWidth(soft);
        hairPaint.setStrokeWidth(stroke);
        hairPaint.setColor(0x1A000000);
        // A faint sheen across the top half: light caught by the curved surface.
        sheenPaint.setShader(new LinearGradient(0, 0, 0, h * 0.55f,
                new int[]{light ? 0x29FFFFFF : 0x12FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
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
        p.cubicTo(right - 1.08849323f * r, top, right - 0.86840689f * r, top, right - 0.66993427f * r,
                top + 0.06549600f * r);
        p.lineTo(right - 0.63149399f * r, top + 0.07491100f * r);
        p.cubicTo(right - 0.37282392f * r, top + 0.16905899f * r, right - 0.16906013f * r, top + 0.37282401f * r,
                right - 0.07491176f * r, top + 0.63149399f * r);
        p.cubicTo(right, top + 0.86840701f * r, right, top + 1.08849299f * r, right, top + 1.52866483f * r);
        p.lineTo(right, bottom - 1.52866471f * r);
        p.cubicTo(right, bottom - 1.08849323f * r, right, bottom - 0.86840689f * r, right - 0.06549600f * r,
                bottom - 0.66993427f * r);
        p.lineTo(right - 0.07491100f * r, bottom - 0.63149399f * r);
        p.cubicTo(right - 0.16905899f * r, bottom - 0.37282392f * r, right - 0.37282401f * r,
                bottom - 0.16906013f * r, right - 0.63149399f * r, bottom - 0.07491176f * r);
        p.cubicTo(right - 0.86840701f * r, bottom, right - 1.08849299f * r, bottom, right - 1.52866483f * r, bottom);
        p.lineTo(left + 1.52866471f * r, bottom);
        p.cubicTo(left + 1.08849323f * r, bottom, left + 0.86840689f * r, bottom, left + 0.66993427f * r,
                bottom - 0.06549600f * r);
        p.lineTo(left + 0.63149399f * r, bottom - 0.07491100f * r);
        p.cubicTo(left + 0.37282392f * r, bottom - 0.16905899f * r, left + 0.16906013f * r,
                bottom - 0.37282401f * r, left + 0.07491176f * r, bottom - 0.63149399f * r);
        p.cubicTo(left, bottom - 0.86840701f * r, left, bottom - 1.08849299f * r, left, bottom - 1.52866483f * r);
        p.lineTo(left, top + 1.52866471f * r);
        p.cubicTo(left, top + 1.08849323f * r, left, top + 0.86840689f * r, left + 0.06549600f * r,
                top + 0.66993427f * r);
        p.lineTo(left + 0.07491100f * r, top + 0.63149399f * r);
        p.cubicTo(left + 0.16905899f * r, top + 0.37282392f * r, left + 0.37282401f * r, top + 0.16906013f * r,
                left + 0.63149399f * r, top + 0.07491176f * r);
        p.cubicTo(left + 0.86840701f * r, top, left + 1.08849299f * r, top, left + 1.52866483f * r, top);
        p.close();
    }
}
