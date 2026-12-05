package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

public class ColorsTest {
    @Test
    public void dominantIgnoresWhiteGlyphAndTransparency() {
        int[] px = new int[100];
        Arrays.fill(px, 0x00000000);
        for (int i = 0; i < 60; i++) px[i] = 0xFFE50914; // red disc
        for (int i = 60; i < 80; i++) px[i] = 0xFFFFFFFF; // white glyph
        int c = Colors.dominant(px);
        assertTrue("reads as red: " + Integer.toHexString(c), Colors.red(c) > 200 && Colors.green(c) < 40);
    }

    @Test
    public void dominantOfGreyIconIsGrey() {
        int[] px = new int[16];
        Arrays.fill(px, 0xFF808080);
        assertEquals(0xFF808080, Colors.dominant(px));
    }

    @Test
    public void dominantOfNothingIsGraphite() {
        assertEquals(0xFF3A3A3C, Colors.dominant(new int[4]));
    }

    @Test
    public void hslRoundTrip() {
        for (int c : new int[]{0xFF1FD1B2, 0xFF7B5CFF, 0xFFE50914, 0xFF808080, 0xFF000000, 0xFFFFFFFF}) {
            float[] hsl = Colors.toHsl(c);
            int back = Colors.fromHsl(hsl[0], hsl[1], hsl[2]);
            assertTrue(Integer.toHexString(c) + " vs " + Integer.toHexString(back),
                    Math.abs(Colors.red(c) - Colors.red(back)) <= 1
                            && Math.abs(Colors.green(c) - Colors.green(back)) <= 1
                            && Math.abs(Colors.blue(c) - Colors.blue(back)) <= 1);
        }
    }

    @Test
    public void tileGradientStaysDarkEnoughForWhiteText() {
        for (int c : new int[]{0xFFFFFF00, 0xFFFFFFFF, 0xFF00FF00, 0xFF101010}) {
            int[] g = Colors.tileGradient(c);
            assertTrue(Colors.toHsl(g[0])[2] <= 0.47f);
            assertTrue(Colors.toHsl(g[1])[2] < Colors.toHsl(g[0])[2]);
        }
    }

    @Test
    public void boxBlurKeepsAFlatImageFlatAndSpreadsAnEdge() {
        int w = 8, h = 4;
        int[] flat = new int[w * h];
        Arrays.fill(flat, 0xFF336699);
        Colors.boxBlur(flat, w, h, 2, 2);
        for (int p : flat) assertEquals(0xFF336699, p);

        int[] edge = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) edge[y * w + x] = x < w / 2 ? 0xFF000000 : 0xFFFFFFFF;
        }
        Colors.boxBlur(edge, w, h, 1, 1);
        int mid = Colors.red(edge[w / 2 - 1]);
        assertTrue("edge softened: " + mid, mid > 0 && mid < 255);
    }

    @Test
    public void ditherStaysWithinRangeAndIsDeterministic() {
        int[] a = new int[64];
        Arrays.fill(a, 0xFF000000);
        int[] b = a.clone();
        Colors.dither(a, 2);
        Colors.dither(b, 2);
        assertTrue(Arrays.equals(a, b));
        for (int p : a) {
            assertEquals(0xFF, Colors.alpha(p));
            assertTrue(Colors.red(p) <= 2);
        }
    }

    @Test
    public void blendAndLuminance() {
        assertEquals(0xFF000000, Colors.blend(0xFF000000, 0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, Colors.blend(0xFF000000, 0xFFFFFFFF, 1f));
        int mid = Colors.blend(0x00000000, 0xFFFFFFFF, 0.5f);
        assertEquals(128, Colors.alpha(mid), 1);
        assertEquals(0f, Colors.luminance(0xFF000000), 1e-6f);
        assertEquals(1f, Colors.luminance(0xFFFFFFFF), 1e-4f);
        assertTrue("green reads brighter than blue", Colors.luminance(0xFF00FF00) > Colors.luminance(0xFF0000FF));
    }
}
