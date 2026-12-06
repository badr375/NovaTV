package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class FrameStatsTest {
    @Test
    public void percentilesAndSlowShare() {
        long[] ns = new long[100];
        for (int i = 0; i < 100; i++) ns[i] = (i + 1) * 1_000_000L; // 1..100 ms
        float[] s = FrameStats.of(ns, 25_000_000L);
        assertEquals(100f, s[0], 0f);
        assertEquals(50f, s[1], 0.001f);
        assertEquals(95f, s[2], 0.001f);
        assertEquals(99f, s[3], 0.001f);
        assertEquals("76 of 100 frames take 25 ms or more", 76f, s[4], 0.001f);
    }

    @Test
    public void noFramesIsAllZeroAndInputIsNotReordered() {
        assertEquals(0f, FrameStats.of(new long[0], 1)[0], 0f);
        long[] ns = {30, 10, 20};
        FrameStats.of(ns, 25);
        assertEquals(30, ns[0]);
    }
}
