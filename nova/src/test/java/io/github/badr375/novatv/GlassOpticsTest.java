package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GlassOpticsTest {
    private static final float E = 0.001f;

    @Test
    public void refractionPeaksJustInsideTheEdgeAndFadesAcrossTheBezel() {
        float[] p = GlassOptics.buildProfile(64, GlassOptics.IOR);
        int peak = 0;
        for (int i = 1; i < p.length; i++) if (p[i] > p[peak]) peak = i;
        assertEquals(1f, p[peak], E);
        assertTrue("the peak sits in the outer tenth of the bezel", peak <= 6);
        assertTrue("the very edge still bends strongly", p[0] > 0.4f);
        assertEquals("the flat top does not bend light", 0f, p[63], E);
        for (int i = peak + 1; i < p.length; i++) assertTrue("fades from the peak at " + i, p[i] <= p[i - 1] + 1e-6f);
        assertTrue("still bending a third of the way in", GlassOptics.profile(0.3f) > 0.2f);
        assertTrue("most of the bending happens near the rim", GlassOptics.profile(0.5f) < 0.15f);
        assertEquals(0f, GlassOptics.profile(1.2f), E);
        assertTrue(GlassOptics.height(0) == 0 && GlassOptics.height(1) == 1);
    }

    @Test
    public void distanceAndNormalsOfARoundedRectangle() {
        float[] n = new float[2];
        assertEquals("centre of a 200 x 100 box", -50f, GlassOptics.distance(100, 50, 200, 100, 20, n), E);
        assertEquals(-5f, GlassOptics.distance(5, 50, 200, 100, 20, n), E);
        assertEquals(-1f, n[0], E);
        assertEquals(0f, n[1], E);
        float d = GlassOptics.distance(0, 0, 200, 100, 20, n);
        assertTrue("the square corner is outside the rounded one", d > 0);
        assertEquals(-Math.sqrt(0.5), n[0], 0.01);
        assertEquals(-Math.sqrt(0.5), n[1], 0.01);
    }

    @Test
    public void meshIsDenseAtTheEdgesAndPointsInwards() {
        GlassOptics.Mesh m = GlassOptics.build(1218, 148, 40, 1f);
        assertTrue("a tray is a few hundred vertices", m.vertexCount > 200 && m.vertexCount < 2500);
        assertEquals(0, m.indices.length % 3);
        for (short i : m.indices) assertTrue(i >= 0 && i < m.vertexCount);
        float maxOffset = 0;
        for (int v = 0; v < m.vertexCount; v++) {
            float x = m.verts[v * 2], y = m.verts[v * 2 + 1];
            float ox = m.offsets[v * 2], oy = m.offsets[v * 2 + 1];
            maxOffset = Math.max(maxOffset, (float) Math.hypot(ox, oy));
            // On the left half the backdrop comes from further right (inside), and so on.
            if (x < 10 && y > 60 && y < 88) assertTrue(ox > 0);
            if (x > 1208 && y > 60 && y < 88) assertTrue(ox < 0);
            if (x > 600 && x < 618 && y > 70 && y < 78) assertEquals("flat middle", 0f, (float) Math.hypot(ox, oy), E);
        }
        assertEquals(GlassOptics.maxOffset(m.bezel), maxOffset, 0.5f);
        assertTrue(m.bytes() < 64 * 1024);
    }

    @Test
    public void gridLinesCoverBothEdgesInOrder() {
        for (float size : new float[]{20, 47, 70, 154, 674, 1218}) {
            float[] l = GlassOptics.lines(size, 22, 1f);
            assertEquals(0f, l[0], E);
            assertEquals(size, l[l.length - 1], E);
            for (int i = 1; i < l.length; i++) assertTrue(size + ": " + i, l[i] > l[i - 1]);
        }
    }

    @Test
    public void meshesAreSharedBySize() {
        assertTrue(GlassOptics.mesh(934, 60, 20, 1f) == GlassOptics.mesh(934, 60, 20, 1f));
        assertEquals(8f, GlassOptics.bezel(20, 20, 1f), E);
        assertEquals(30f, GlassOptics.bezel(1218, 674, 1f), E);
    }

    @Test
    public void tintAdaptsToTheBackdrop() {
        assertTrue("darker over bright content", GlassOptics.dimFor(0.9f, false, 50) > GlassOptics.dimFor(0.1f, false, 50));
        assertEquals("the HIG's 35% dimming for clear glass over bright content", 0.35f,
                GlassOptics.dimFor(1f, true, 50), 0.01f);
        assertTrue("more transparency, less tint", GlassOptics.dimFor(0.5f, false, 100) < GlassOptics.dimFor(0.5f, false, 0));
        assertEquals(0f, GlassOptics.glowFor(0.2f, true), E);
        assertEquals(-130f, GlassOptics.lightAngle(0, 1280), E);
        assertEquals(-50f, GlassOptics.lightAngle(1280, 1280), E);
    }
}
