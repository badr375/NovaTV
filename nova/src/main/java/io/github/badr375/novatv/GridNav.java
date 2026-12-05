package io.github.badr375.novatv;

/**
 * D-pad focus on the home screen, kept out of Android's focus search so it is predictable: no wrapping at row ends,
 * Up and Down keep the column, and a shorter last row takes its last tile. Three sections, top to bottom: the status
 * buttons (top right), the Top Row, the grid. Pure Java, unit-tested.
 */
final class GridNav {
    static final int STATUS = -1;

    static final int LEFT = 0;
    static final int RIGHT = 1;
    static final int UP = 2;
    static final int DOWN = 3;

    private GridNav() {
    }

    /**
     * The focus after one key press. {@code dockMemory} is the Top Row tile to return to from the status buttons.
     * Returns {section, index}; the same position when the key leads nowhere.
     */
    static int[] move(int section, int index, int direction, int dockSize, int gridSize, int columns,
                      int statusCount, int dockMemory) {
        int cols = Math.max(1, columns);
        switch (section) {
            case STATUS:
                if (direction == LEFT && index > 0) return pos(STATUS, index - 1);
                if (direction == RIGHT && index < statusCount - 1) return pos(STATUS, index + 1);
                if (direction == DOWN) {
                    if (dockSize > 0) return pos(HomeLayout.DOCK, clamp(dockMemory, 0, dockSize - 1));
                    if (gridSize > 0) return pos(HomeLayout.GRID, 0);
                }
                return pos(section, index);
            case HomeLayout.DOCK:
                if (direction == LEFT && index > 0) return pos(section, index - 1);
                if (direction == RIGHT && index < dockSize - 1) return pos(section, index + 1);
                if (direction == UP && statusCount > 0) return pos(STATUS, statusCount - 1);
                if (direction == DOWN && gridSize > 0) {
                    return pos(HomeLayout.GRID, Math.min(index, Math.min(cols, gridSize) - 1));
                }
                return pos(section, index);
            default: {
                int col = index % cols;
                int row = index / cols;
                int lastRow = (gridSize - 1) / cols;
                if (direction == LEFT && col > 0) return pos(section, index - 1);
                if (direction == RIGHT && col < cols - 1 && index + 1 < gridSize) return pos(section, index + 1);
                if (direction == UP) {
                    if (row > 0) return pos(section, index - cols);
                    if (dockSize > 0) return pos(HomeLayout.DOCK, Math.min(col, dockSize - 1));
                    if (statusCount > 0) return pos(STATUS, statusCount - 1);
                }
                if (direction == DOWN && row < lastRow) return pos(section, Math.min(index + cols, gridSize - 1));
                return pos(section, index);
            }
        }
    }

    /** First focus: the Top Row, else the grid, else the status buttons. */
    static int[] initial(int dockSize, int gridSize) {
        if (dockSize > 0) return pos(HomeLayout.DOCK, 0);
        if (gridSize > 0) return pos(HomeLayout.GRID, 0);
        return pos(STATUS, 0);
    }

    /** Keeps a position valid after apps were added or removed. */
    static int[] clampTo(int section, int index, int dockSize, int gridSize, int statusCount) {
        if (section == HomeLayout.DOCK && dockSize > 0) return pos(section, clamp(index, 0, dockSize - 1));
        if (section == HomeLayout.GRID && gridSize > 0) return pos(section, clamp(index, 0, gridSize - 1));
        if (section == STATUS && statusCount > 0) return pos(section, clamp(index, 0, statusCount - 1));
        return initial(dockSize, gridSize);
    }

    private static int[] pos(int section, int index) {
        return new int[]{section, index};
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
