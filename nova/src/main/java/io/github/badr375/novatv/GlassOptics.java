package io.github.badr375.novatv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The optics of NovaTV's Liquid Glass, computed once and reused: pure Java, unit-tested.
 *
 * <p>Each glass shape is a slab with a convex "squircle" bezel along its edge, height
 * {@code h(t) = (1 - (1 - t)^4)^(1/4)} for t from 0 (the edge) to 1 (the flat top), the profile of the published
 * analyses of Apple's material. A ray from the backdrop enters the bezel, bends by Snell's law (glass index 1.5),
 * and leaves displaced towards the inside, so the backdrop near the edge is drawn magnified and bent: the lensing
 * that defines Liquid Glass. The flat middle shows the backdrop undistorted.
 *
 * <p>The displacement is turned into a triangle mesh over the shape, dense near the edges and sparse in the middle;
 * the GPU then draws the backdrop through it with {@code Canvas.drawVertices} (hardware accelerated from Android 10),
 * so there is no per-pixel work on the CPU and no shader compilation. A mesh depends only on the shape's size, and is
 * shared by every control of that size.
 */
final class GlassOptics {
    static final float IOR = 1.5f;
    private static final int SAMPLES = 64;
    /** Glass under the bezel, as a fraction of the bezel's height. */
    static final double SLAB = 0.35;
    private static final float[] PROFILE = buildProfile(SAMPLES, IOR);

    private GlassOptics() {
    }

    /** Squircle bezel height at t (0 = edge, 1 = top of the bezel). */
    static double height(double t) {
        double u = 1 - Math.max(0, Math.min(1, t));
        return Math.pow(1 - u * u * u * u, 0.25);
    }

    /**
     * Displacement magnitude across the bezel, normalised to 1 at its peak: for each t the slope of the surface gives
     * the angle of incidence of a vertical ray; Snell's law gives the refracted angle; the ray then travels through the
     * glass under that point (the slab plus the bezel's height there), so the offset is that path length times
     * tan(incidence - refraction). Counting the path keeps the bend visible for a third of the bezel, not 2 pixels.
     */
    static float[] buildProfile(int samples, float ior) {
        float[] out = new float[samples];
        double max = 0;
        double[] raw = new double[samples];
        double eps = 1e-4;
        for (int i = 0; i < samples; i++) {
            double t = i / (double) (samples - 1);
            double a = Math.max(0, t - eps), b = Math.min(1, t + eps);
            double slope = (height(b) - height(a)) / (b - a);
            double incidence = Math.atan(slope);
            double refracted = Math.asin(Math.sin(incidence) / ior);
            raw[i] = (SLAB + height(t)) * Math.tan(incidence - refracted);
            max = Math.max(max, raw[i]);
        }
        for (int i = 0; i < samples; i++) out[i] = max > 0 ? (float) (raw[i] / max) : 0f;
        return out;
    }

    /** The normalised displacement at t, interpolated. */
    static float profile(float t) {
        if (t <= 0f) return PROFILE[0];
        if (t >= 1f) return 0f;
        float x = t * (SAMPLES - 1);
        int i = (int) x;
        float f = x - i;
        return PROFILE[i] + (PROFILE[Math.min(SAMPLES - 1, i + 1)] - PROFILE[i]) * f;
    }

    /**
     * Bezel width for a shape, in pixels: a quarter of its short side, 8 to 30 design pixels. Larger glass gets the
     * thicker bezel and stronger lensing Apple gives larger elements.
     */
    static float bezel(float w, float h, float scale) {
        float b = Math.min(w, h) * 0.24f;
        return LookMath.clamp(b, 8f * scale, 30f * scale);
    }

    /** The largest offset, at the very edge: most of a bezel width. */
    static float maxOffset(float bezel) {
        return bezel * 0.85f;
    }

    /** Signed distance to a rounded rectangle (negative inside) and the outward normal at the nearest edge. */
    static float distance(float x, float y, float w, float h, float r, float[] normal) {
        float cx = w / 2f, cy = h / 2f;
        float px = x - cx, py = y - cy;
        float qx = Math.abs(px) - (cx - r), qy = Math.abs(py) - (cy - r);
        float sx = px < 0 ? -1f : 1f, sy = py < 0 ? -1f : 1f;
        float d;
        if (qx > 0 && qy > 0) {
            float len = (float) Math.hypot(qx, qy);
            d = len - r;
            normal[0] = sx * qx / len;
            normal[1] = sy * qy / len;
        } else if (qx > qy) {
            d = qx - r;
            normal[0] = sx;
            normal[1] = 0f;
        } else {
            d = qy - r;
            normal[0] = 0f;
            normal[1] = sy;
        }
        return d;
    }

    /** A lens mesh: vertex positions, the backdrop offset of each, and triangles. Sizes in pixels. */
    static final class Mesh {
        final float[] verts;
        final float[] offsets;
        final short[] indices;
        final int vertexCount;
        final float bezel;

        Mesh(float[] verts, float[] offsets, short[] indices, float bezel) {
            this.verts = verts;
            this.offsets = offsets;
            this.indices = indices;
            this.vertexCount = verts.length / 2;
            this.bezel = bezel;
        }

        int bytes() {
            return verts.length * 4 + offsets.length * 4 + indices.length * 2;
        }
    }

    /** Grid lines along one side: dense within reach of each edge, a vertex every ~40 px across the middle. */
    static float[] lines(float size, float dense, float scale) {
        List<Float> out = new ArrayList<>();
        float[] steps = {0f, 0.6f, 1.5f, 2.7f, 4.2f, 6f, 8.2f, 10.8f, 13.8f, 17.2f, 21f, 25.2f, 30f, 36f};
        float limit = Math.min(dense, size / 2f);
        for (float s : steps) {
            float d = s * scale;
            if (d > limit) break;
            out.add(d);
        }
        float last = out.get(out.size() - 1);
        float middle = size - 2 * last;
        int n = Math.max(1, Math.round(middle / (40f * scale)));
        for (int i = 1; i < n; i++) out.add(last + middle * i / n);
        int half = out.size();
        for (int i = half - 1; i >= 0; i--) {
            float v = size - out.get(i);
            if (v > out.get(out.size() - 1) + 0.25f) out.add(v);
        }
        if (out.get(out.size() - 1) < size) out.add(size);
        float[] a = new float[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    private static final Map<String, Mesh> CACHE = new LinkedHashMap<String, Mesh>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Mesh> eldest) {
            return size() > 24;
        }
    };

    /** The mesh for a shape, from the shared cache (most screens repeat a few sizes). */
    static synchronized Mesh mesh(float w, float h, float radius, float scale) {
        String key = Math.round(w) + "x" + Math.round(h) + "r" + Math.round(radius) + "s" + Math.round(scale * 100);
        Mesh m = CACHE.get(key);
        if (m == null) {
            m = build(Math.round(w), Math.round(h), Math.min(radius, Math.min(w, h) / 2f), scale);
            CACHE.put(key, m);
        }
        return m;
    }

    static Mesh build(float w, float h, float radius, float scale) {
        float bezel = bezel(w, h, scale);
        float max = maxOffset(bezel);
        float reach = Math.max(bezel, radius * 0.6f);
        float[] xs = lines(w, reach, scale);
        float[] ys = lines(h, reach, scale);
        int nx = xs.length, ny = ys.length;
        float[] verts = new float[nx * ny * 2];
        float[] offsets = new float[nx * ny * 2];
        float[] n = new float[2];
        int k = 0;
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                float x = xs[i], y = ys[j];
                float d = -distance(x, y, w, h, radius, n);
                float m = profile(d / bezel) * max;
                verts[k] = x;
                verts[k + 1] = y;
                // Towards the inside: the edge shows the backdrop magnified, bent around the rim.
                offsets[k] = -n[0] * m;
                offsets[k + 1] = -n[1] * m;
                k += 2;
            }
        }
        short[] idx = new short[(nx - 1) * (ny - 1) * 6];
        int t = 0;
        for (int j = 0; j < ny - 1; j++) {
            for (int i = 0; i < nx - 1; i++) {
                short a = (short) (j * nx + i), b = (short) (a + 1), c = (short) (a + nx), d = (short) (c + 1);
                idx[t++] = a;
                idx[t++] = b;
                idx[t++] = c;
                idx[t++] = b;
                idx[t++] = d;
                idx[t++] = c;
            }
        }
        return new Mesh(verts, offsets, idx, bezel);
    }

    /**
     * Adaptive tint, after Apple's: the regular material darkens more over bright backdrops so white text stays
     * legible; the clear material gets the 35% dimming layer the HIG asks for over bright content. Returns the black
     * overlay alpha, 0..1, for a backdrop luminance 0..1; {@code transparency} 0..100 is the Transparency setting.
     */
    static float dimFor(float luma, boolean clear, int transparency) {
        float t = LookMath.clamp(transparency, 0, 100) / 100f;
        if (clear) {
            float bright = LookMath.clamp((luma - 0.35f) / 0.35f, 0f, 1f);
            return LookMath.lerp(0.06f, 0.35f, bright) * LookMath.lerp(1.25f, 0.75f, t);
        }
        float base = LookMath.lerp(0.10f, 0.34f, LookMath.clamp(luma, 0f, 1f));
        return base * LookMath.lerp(1.4f, 0.6f, t);
    }

    /** The white glow added over dark backdrops so regular glass still reads as a lighter layer. */
    static float glowFor(float luma, boolean clear) {
        if (clear) return 0f;
        return LookMath.lerp(0.10f, 0.02f, LookMath.clamp(luma / 0.6f, 0f, 1f));
    }

    /** Light direction for the specular rim, in degrees: from the upper left, leaning towards the focus. */
    static float lightAngle(float focusX, float screenW) {
        float f = screenW > 0 ? LookMath.clamp(focusX / screenW, 0f, 1f) : 0.5f;
        return LookMath.lerp(-130f, -50f, f);
    }
}
