package io.github.badr375.novatv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ShelfOptionsTest {
    private static final float E = 0.001f;

    @Test
    public void titlesSplitLikeTheReference() {
        assertArrayEquals(new String[]{"SINTEL"}, ShelfOptions.titleLines("Sintel"));
        assertArrayEquals(new String[]{"TEARS OF", "STEEL"}, ShelfOptions.titleLines("Tears of Steel"));
        assertArrayEquals(new String[]{"BIG BUCK", "BUNNY"}, ShelfOptions.titleLines("Big  Buck Bunny "));
        assertEquals(0, ShelfOptions.titleLines("  ").length);
        assertEquals(96f, ShelfOptions.titleSize(1), E);
        assertEquals(74f, ShelfOptions.titleSize(2), E);
    }

    @Test
    public void coverKeepsTheFocusPointInsideTheImage() {
        // A 2.35:1 still on a 16:9 screen: full height, the crop slides across.
        float[] c = ShelfOptions.cover(1920, 818, 1280, 720, 0.5f);
        assertEquals(818f, c[3] - c[1], 0.5f);
        assertEquals(1920 / 2f, (c[0] + c[2]) / 2f, 0.5f);
        float[] left = ShelfOptions.cover(1920, 818, 1280, 720, ShelfOptions.focusX("left"));
        assertEquals(0f, left[0], 0.5f);
        float[] right = ShelfOptions.cover(1920, 818, 1280, 720, ShelfOptions.focusX("right"));
        assertEquals(1920f, right[2], 0.5f);
    }

    @Test
    public void dimmingFollowsTheAppOrTheGlobalSetting() {
        assertEquals(0.12f, ShelfOptions.dimAlpha(ShelfOptions.effectiveDim(null, "low")), E);
        assertEquals(0.28f, ShelfOptions.dimAlpha(ShelfOptions.effectiveDim("medium", "off")), E);
        assertEquals(0f, ShelfOptions.dimAlpha(ShelfOptions.effectiveDim("off", "medium")), E);
        assertEquals("the design's default", "low", ShelfOptions.DIMS.get(0));
    }

    @Test
    public void titlesFromFileNames() {
        assertEquals("Sintel City", ShelfOptions.titleFromFile("sintel-city.jpg"));
        assertEquals("Tears Lab 2", ShelfOptions.titleFromFile("tears_lab_2.png"));
        assertEquals("", ShelfOptions.titleFromFile("tmdb-movie-45745-1.jpg"));
        assertTrue(ShelfOptions.lowResolution(1280, 720));
        assertFalse(ShelfOptions.lowResolution(1920, 818));
    }
}
