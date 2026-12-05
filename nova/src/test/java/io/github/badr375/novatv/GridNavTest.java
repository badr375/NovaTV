package io.github.badr375.novatv;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class GridNavTest {
    private static final int D = HomeLayout.DOCK;
    private static final int G = HomeLayout.GRID;
    private static final int S = GridNav.STATUS;

    /** Top Row of 4, grid of 7 in 5 columns (one full row, one row of two), two status buttons. */
    private static int[] go(int section, int index, int dir) {
        return GridNav.move(section, index, dir, 4, 7, 5, 2, 1);
    }

    @Test
    public void rowsDoNotWrap() {
        assertArrayEquals(new int[]{G, 5}, go(G, 5, GridNav.LEFT));
        assertArrayEquals(new int[]{G, 4}, go(G, 4, GridNav.RIGHT));
        assertArrayEquals(new int[]{D, 0}, go(D, 0, GridNav.LEFT));
        assertArrayEquals(new int[]{D, 3}, go(D, 3, GridNav.RIGHT));
    }

    @Test
    public void upAndDownKeepTheColumn() {
        assertArrayEquals(new int[]{G, 2}, go(D, 2, GridNav.DOWN));
        assertArrayEquals(new int[]{D, 2}, go(G, 2, GridNav.UP));
        assertArrayEquals(new int[]{G, 1}, go(G, 6, GridNav.UP));
    }

    @Test
    public void theTopRowClampsToItsLastTile() {
        assertArrayEquals(new int[]{D, 3}, go(G, 4, GridNav.UP));
    }

    @Test
    public void downIntoAShorterLastRowTakesItsLastTile() {
        assertArrayEquals(new int[]{G, 6}, go(G, 3, GridNav.DOWN));
        assertArrayEquals(new int[]{G, 5}, go(G, 0, GridNav.DOWN));
        assertArrayEquals("last row: nowhere to go", new int[]{G, 6}, go(G, 6, GridNav.DOWN));
    }

    @Test
    public void statusButtonsSitAboveTheTopRow() {
        assertArrayEquals(new int[]{S, 1}, go(D, 0, GridNav.UP));
        assertArrayEquals(new int[]{S, 0}, go(S, 1, GridNav.LEFT));
        assertArrayEquals(new int[]{S, 1}, go(S, 1, GridNav.RIGHT));
        // Down returns to the remembered Top Row tile (1 here).
        assertArrayEquals(new int[]{D, 1}, go(S, 0, GridNav.DOWN));
    }

    @Test
    public void emptyTopRowIsSkipped() {
        assertArrayEquals(new int[]{S, 1}, GridNav.move(G, 2, GridNav.UP, 0, 7, 5, 2, 0));
        assertArrayEquals(new int[]{G, 0}, GridNav.move(S, 0, GridNav.DOWN, 0, 7, 5, 2, 0));
        assertArrayEquals(new int[]{G, 0}, GridNav.initial(0, 7));
    }

    @Test
    public void clampKeepsFocusOnSomethingThatExists() {
        assertArrayEquals(new int[]{G, 2}, GridNav.clampTo(G, 9, 4, 3, 2));
        assertArrayEquals(new int[]{D, 0}, GridNav.clampTo(G, 0, 4, 0, 2));
        assertArrayEquals(new int[]{S, 0}, GridNav.clampTo(D, 0, 0, 0, 2));
    }
}
