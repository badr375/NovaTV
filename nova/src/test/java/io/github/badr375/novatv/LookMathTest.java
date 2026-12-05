package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

public class LookMathTest {
    private static final float E = 0.01f;

    @Test
    public void defaultFiveColumnGridIsApplesGrid() {
        float[] g = LookMath.grid(960, 5, 100, 40, false);
        assertEquals("Apple's 40 pt gap", 20f, g[3], E);
        assertEquals("Apple's 320 pt tiles", 160f, g[1], E);
        assertEquals(90f, g[2], E);
        assertEquals("the safe area", 40f, g[0], E);
    }

    @Test
    public void gridStaysCentredAndWithinTheSafeArea() {
        for (int cols = 2; cols <= 9; cols++) {
            for (int size = 0; size <= 100; size += 25) {
                float[] g = LookMath.grid(960, cols, size, 70, true);
                int c = LookMath.columns(cols);
                float right = g[0] + c * g[1] + (c - 1) * g[3];
                assertEquals(960f - right, g[0], E);
                assertTrue(g[0] >= LookMath.SAFE_SIDE - E);
            }
        }
        assertEquals(4, LookMath.columns(1));
        assertEquals(7, LookMath.columns(12));
    }

    @Test
    public void shapesAndRadiiAreConcentric() {
        assertEquals(0.6f, LookMath.aspect(true), E);
        assertEquals(0.5625f, LookMath.aspect(false), E);
        float tile = LookMath.tileRadius(90, 50);
        assertEquals(10.8f, tile, E);
        assertEquals(tile + 16, LookMath.concentric(tile, 16), E);
        assertTrue(LookMath.tileRadius(90, 0) < tile && LookMath.tileRadius(90, 100) > tile);
    }

    @Test
    public void focusAndTimingFollowTheirSliders() {
        assertEquals(1.09f, LookMath.focusScale(50), E);
        assertEquals(1.04f, LookMath.focusScale(-5), E);
        assertEquals(1f, LookMath.durationScale(50), E);
        assertEquals(2f, LookMath.durationScale(0), E);
        assertEquals(0.5f, LookMath.durationScale(100), E);
        assertEquals(520, LookMath.duration(260, 0, false));
        assertEquals("Reduce Motion caps durations", 200, LookMath.duration(260, 0, true));
    }

    @Test
    public void glassSettingsStayInRange() {
        assertTrue(LookMath.glassTone(0, false) > LookMath.glassTone(100, false));
        assertTrue(LookMath.glassTone(50, true) > LookMath.glassTone(50, false));
        assertEquals(6, LookMath.frostDivisor(0));
        assertEquals(28, LookMath.frostDivisor(100));
    }

    @Test
    public void oldWallpaperIdsMigrate() {
        assertEquals("wall:aurora", LookMath.migrateWallpaper("preset:aurora"));
        assertEquals("wall:sunset", LookMath.migrateWallpaper("preset:dusk"));
        assertEquals("wall:forest", LookMath.migrateWallpaper("preset:meadow"));
        assertEquals("file:a.jpg", LookMath.migrateWallpaper("file:a.jpg"));
        assertEquals("wall:mist", LookMath.migrateWallpaper("wall:mist"));
        assertEquals(LookMath.DEFAULT_WALLPAPER, LookMath.migrateWallpaper("wall:nope"));
        assertEquals(LookMath.DEFAULT_WALLPAPER, LookMath.migrateWallpaper(null));
    }

    @Test
    public void appearanceFollowsTheWallpaperOnAutomatic() {
        assertTrue(LookMath.isLight("auto", "wall:daylight", 0));
        assertFalse(LookMath.isLight("auto", "wall:midnight", 1));
        assertTrue(LookMath.isLight("auto", "file:x.jpg", 0.8f));
        assertFalse(LookMath.isLight("auto", "file:x.jpg", 0.3f));
        assertTrue(LookMath.isLight("light", "wall:midnight", 0));
        assertFalse(LookMath.isLight("dark", "wall:daylight", 1));
    }

    @Test
    public void cycleWraps() {
        assertEquals("b", LookMath.cycle(Arrays.asList("a", "b", "c"), "a"));
        assertEquals("a", LookMath.cycle(Arrays.asList("a", "b", "c"), "c"));
        assertEquals("a", LookMath.cycle(Arrays.asList("a", "b", "c"), "zzz"));
    }
}
