package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

public class LookMathTest {
    private static final float E = 0.01f;

    @Test
    public void defaultGridIsTheReferenceHomeScreen() {
        float[] g = LookMath.grid(6, 100, 40, true);
        assertEquals("first tile at x 59", 59f, g[0], E);
        assertEquals("167 px tiles", 167f, g[1], E);
        assertEquals("100 px tall (5:3)", 100.2f, g[2], E);
        assertEquals("32 px apart", 32f, g[3], E);
        assertEquals("tile x of the sixth column", 1054f, g[0] + 5 * (g[1] + g[3]), E);
    }

    @Test
    public void gridStaysCentred() {
        for (int cols = 2; cols <= 9; cols++) {
            for (int size = 0; size <= 100; size += 25) {
                float[] g = LookMath.grid(cols, size, 70, true);
                int c = LookMath.columns(cols);
                float right = g[0] + c * g[1] + (c - 1) * g[3];
                assertEquals(LookMath.DESIGN_W - right, g[0], E);
                assertTrue(g[0] >= LookMath.HOME_SIDE - E);
            }
        }
        assertEquals(4, LookMath.columns(1));
        assertEquals(7, LookMath.columns(12));
    }

    @Test
    public void homeRowsSitWhereTheReferenceHasThem() {
        assertEquals("Top Row tiles at y 550", 550f, LookMath.dockY(100), E);
        assertEquals("tray from y 526", 526f, LookMath.dockY(100) - LookMath.TRAY_PAD_Y, E);
        assertEquals("grid peeks at y 702", 702f, LookMath.gridY(), E);
        assertEquals("156 px rows", 156f, LookMath.rowPitch(100), E);
        assertEquals("the grid moves up 486 px", -486f, LookMath.gridShift(100, 0), E);
        assertEquals(-486f, LookMath.gridShift(100, 2), E);
        float deeper = LookMath.gridShift(100, 5);
        assertTrue("later rows scroll further", deeper < -486f);
        float rowTop = LookMath.gridY() + 5 * LookMath.rowPitch(100) + deeper;
        assertTrue("and stay on screen", rowTop + 100 <= LookMath.DESIGN_H);
    }

    @Test
    public void shapesAndRadiiAreConcentric() {
        assertEquals(0.6f, LookMath.aspect(true), E);
        assertEquals(0.5625f, LookMath.aspect(false), E);
        float tile = LookMath.tileRadius(100, 50);
        assertEquals("the reference 15 px corners", 15f, tile, E);
        assertEquals("the tray's 39 px", tile + 24, LookMath.concentric(tile, LookMath.TRAY_PAD_Y), E);
        assertTrue(LookMath.tileRadius(100, 0) < tile && LookMath.tileRadius(100, 100) > tile);
    }

    @Test
    public void focusAndTimingFollowTheirSliders() {
        assertEquals("the reference 1.19", 1.19f, LookMath.focusScale(50), E);
        assertEquals(1.09f, LookMath.focusScale(-5), E);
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
