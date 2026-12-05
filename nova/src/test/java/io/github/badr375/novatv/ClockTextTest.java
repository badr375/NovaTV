package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ClockTextTest {
    @Test
    public void automaticFollowsTheTv() {
        assertEquals("Hmm", ClockText.timeSkeleton(ClockText.AUTO, true));
        assertEquals("hmma", ClockText.timeSkeleton(ClockText.AUTO, false));
        assertEquals("hmma", ClockText.timeSkeleton(null, false));
    }

    @Test
    public void explicitChoiceWins() {
        assertEquals("hmma", ClockText.timeSkeleton(ClockText.H12, true));
        assertEquals("Hmm", ClockText.timeSkeleton(ClockText.H24, false));
    }
}
