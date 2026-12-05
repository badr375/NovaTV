package io.github.badr375.novatv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class SvgPathTest {
    private static final float E = 0.001f;

    @Test
    public void linesAndRelativeCommands() {
        float[] p = SvgPath.parse("M3 4h18v15H3Z");
        assertArrayEquals(new float[]{
                SvgPath.MOVE, 3, 4, SvgPath.LINE, 21, 4, SvgPath.LINE, 21, 19, SvgPath.LINE, 3, 19, SvgPath.CLOSE}, p, E);
        float[] r = SvgPath.parse("m2 2 3 0l1 1");
        assertArrayEquals(new float[]{SvgPath.MOVE, 2, 2, SvgPath.LINE, 5, 2, SvgPath.LINE, 6, 3}, r, E);
    }

    @Test
    public void compactNumbersFromTheDesigns() {
        // "M15.5 15.5 20.5 20.5" and "-.8 3.2": numbers run together as SVG allows.
        float[] p = SvgPath.parse("M15.5 15.5 20.5 20.5M7 8h10l-.8 3.2");
        assertArrayEquals(new float[]{SvgPath.MOVE, 15.5f, 15.5f, SvgPath.LINE, 20.5f, 20.5f,
                SvgPath.MOVE, 7, 8, SvgPath.LINE, 17, 8, SvgPath.LINE, 16.2f, 11.2f}, p, E);
        float[] q = SvgPath.parse("M1.5.5L2-1");
        assertArrayEquals(new float[]{SvgPath.MOVE, 1.5f, 0.5f, SvgPath.LINE, 2, -1}, q, E);
    }

    @Test
    public void arcsBecomeCubicsThatEndOnTheTarget() {
        // A half circle of radius 9.5 (the search glyph's lens): two quarter-circle cubics.
        float[] p = SvgPath.parse("M12 2.5a9.5 9.5 0 1 0 0 19");
        assertEquals(SvgPath.MOVE, p[0], E);
        int cubics = 0;
        for (int i = 3; i < p.length; i += 7) {
            assertEquals(SvgPath.CUBIC, p[i], E);
            cubics++;
        }
        assertEquals(2, cubics);
        assertEquals(12f, p[p.length - 2], E);
        assertEquals(21.5f, p[p.length - 1], E);
        // Its middle point lies on the circle, on the left (sweep 0 goes counter-clockwise).
        float midX = p[8], midY = p[9];
        assertEquals(9.5f, (float) Math.hypot(midX - 12, midY - 12), 0.01f);
        assertTrue(midX < 12);
    }

    @Test
    public void flagsMayTouchTheNumbers() {
        float[] p = SvgPath.parse("M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5Z");
        assertEquals(SvgPath.CLOSE, p[p.length - 1], E);
        float[] q = SvgPath.parse("M2 2a1 1 0 011 1");
        assertEquals(3f, q[q.length - 2], E);
        assertEquals(3f, q[q.length - 1], E);
    }

    @Test
    public void quadraticAndSmoothCurves() {
        float[] p = SvgPath.parse("M0 0Q3 3 6 0S12 0 12 6");
        assertEquals(SvgPath.CUBIC, p[3], E);
        assertEquals(2f, p[4], E);
        assertEquals(2f, p[5], E);
        assertEquals(SvgPath.CUBIC, p[10], E);
    }

    @Test
    public void rejectsGarbage() {
        for (String bad : new String[]{"3 4", "M3", "M1 1 a1 1 0 2 0 3 3", "M1 1X"}) {
            try {
                SvgPath.parse(bad);
                fail(bad);
            } catch (IllegalArgumentException | StringIndexOutOfBoundsException expected) {
                // fine
            }
        }
    }
}
