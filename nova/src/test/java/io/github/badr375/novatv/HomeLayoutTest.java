package io.github.badr375.novatv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class HomeLayoutTest {
    private static List<String> l(String... s) {
        return Arrays.asList(s);
    }

    @Test
    public void firstStartPinsStreamingAppsThenFillsTheTopRow() {
        HomeLayout h = HomeLayout.merge(
                l("a.files", "com.netflix.ninja", "b.music", "com.google.android.youtube.tv", "c.photos", "d.x"),
                l(), l(), Collections.<String>emptySet(), 4, true);
        assertEquals(l("com.google.android.youtube.tv", "com.netflix.ninja", "a.files", "b.music"), h.dock);
        assertEquals(l("c.photos", "d.x"), h.grid);
    }

    @Test
    public void savedOrderWinsAndNewAppsGoLast() {
        HomeLayout h = HomeLayout.merge(l("a", "b", "c", "d", "new"), l("c"), l("d", "a", "b"),
                Collections.<String>emptySet(), 5, false);
        assertEquals(l("c"), h.dock);
        assertEquals(l("d", "a", "b", "new"), h.grid);
    }

    @Test
    public void uninstalledAndHiddenAppsDropOut() {
        HomeLayout h = HomeLayout.merge(l("a", "b", "c"), l("gone", "a"), l("b", "c", "gone2"),
                Collections.singleton("c"), 5, false);
        assertEquals(l("a"), h.dock);
        assertEquals(l("b"), h.grid);
    }

    @Test
    public void topRowOverflowLeadsTheGridWhenColumnsShrink() {
        HomeLayout h = HomeLayout.merge(l("a", "b", "c", "d", "e", "f", "g"), l("a", "b", "c", "d", "e", "f"),
                l("g"), Collections.<String>emptySet(), 5, false);
        assertEquals(l("a", "b", "c", "d", "e"), h.dock);
        assertEquals(l("f", "g"), h.grid);
    }

    @Test
    public void pinAndUnpin() {
        HomeLayout h = HomeLayout.merge(l("a", "b", "c"), l("a"), l("b", "c"), Collections.<String>emptySet(),
                2, false);
        assertTrue(h.addToDock("c"));
        assertEquals(l("a", "c"), h.dock);
        assertFalse("row full", h.addToDock("b"));
        assertTrue(h.removeFromDock("a"));
        assertEquals(l("a", "b"), h.grid);
        assertEquals(l("c"), h.dock);
    }

    @Test
    public void moveInsideTheGridShiftsTheOthers() {
        HomeLayout h = HomeLayout.merge(l("a", "b", "c", "d", "e", "f", "g"), l(), l("a", "b", "c", "d", "e", "f", "g"),
                Collections.<String>emptySet(), 3, false);
        // grid of 3 columns: a b c / d e f / g
        assertArrayEquals(new int[]{HomeLayout.GRID, 4}, h.move(HomeLayout.GRID, 1, GridNav.DOWN, 3));
        assertEquals(l("a", "c", "d", "e", "b", "f", "g"), h.grid);
        assertArrayEquals(new int[]{HomeLayout.GRID, 3}, h.move(HomeLayout.GRID, 4, GridNav.LEFT, 3));
        assertArrayEquals("no wrap at a row start", new int[]{HomeLayout.GRID, 3},
                h.move(HomeLayout.GRID, 3, GridNav.LEFT, 3));
    }

    @Test
    public void moveUpFromTheFirstRowEntersTheTopRowWhenItHasRoom() {
        HomeLayout h = HomeLayout.merge(l("a", "b", "c"), l("a"), l("b", "c"), Collections.<String>emptySet(),
                3, false);
        assertArrayEquals(new int[]{HomeLayout.DOCK, 1}, h.move(HomeLayout.GRID, 1, GridNav.UP, 3));
        assertEquals(l("a", "c"), h.dock);
        assertArrayEquals(new int[]{HomeLayout.GRID, 0}, h.move(HomeLayout.DOCK, 0, GridNav.DOWN, 3));
        assertEquals(l("a", "b"), h.grid);
        assertEquals(l("c"), h.dock);
    }

    @Test
    public void moveUpIsRefusedWhenTheTopRowIsFull() {
        HomeLayout h = HomeLayout.merge(l("a", "b", "c"), l("a", "b"), l("c"), Collections.<String>emptySet(),
                2, false);
        assertArrayEquals(new int[]{HomeLayout.GRID, 0}, h.move(HomeLayout.GRID, 0, GridNav.UP, 2));
        assertEquals(l("a", "b"), h.dock);
    }

    @Test
    public void downIntoAShorterLastRowTakesItsLastPlace() {
        HomeLayout h = HomeLayout.merge(l("a", "b", "c", "d", "e"), l(), l("a", "b", "c", "d", "e"),
                Collections.<String>emptySet(), 3, false);
        // a b c / d e
        assertArrayEquals(new int[]{HomeLayout.GRID, 4}, h.move(HomeLayout.GRID, 2, GridNav.DOWN, 3));
        assertEquals(l("a", "b", "d", "e", "c"), h.grid);
    }

    @Test
    public void splitAndJoinRoundTrip() {
        assertEquals(l("a", "b"), HomeLayout.split(" a, b ,,a"));
        assertEquals("a,b", HomeLayout.join(l("a", "b")));
        assertTrue(HomeLayout.split(null).isEmpty());
    }
}
