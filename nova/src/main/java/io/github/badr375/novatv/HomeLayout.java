package io.github.badr375.novatv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Where each app sits: the Top Row (the glass dock, at most one row of favourites) and the grid of every other app.
 * Apps are keyed by package name. Pure Java, so the ordering rules are unit-tested on the JVM.
 */
final class HomeLayout {
    static final int DOCK = 0;
    static final int GRID = 1;

    /** Streaming apps put in the Top Row on first start, when installed, in this order. */
    static final List<String> PREFERRED_DOCK = Arrays.asList(
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus",
            "com.mitv.livetv",
            "com.google.android.youtube.tvmusic",
            "com.spotify.tv.android",
            "com.android.vending");

    final List<String> dock = new ArrayList<>();
    final List<String> grid = new ArrayList<>();
    final int dockMax;

    HomeLayout(int dockMax) {
        this.dockMax = Math.max(1, dockMax);
    }

    /**
     * Rebuilds the layout from what is installed now. Saved positions win; a newly installed app goes to the end of
     * the grid; an uninstalled or hidden app drops out. With no saved Top Row (first start), the Top Row is filled
     * from {@link #PREFERRED_DOCK}, then from the first installed apps.
     */
    static HomeLayout merge(List<String> installed, List<String> savedDock, List<String> savedGrid,
                            Collection<String> hidden, int dockMax, boolean firstStart) {
        HomeLayout l = new HomeLayout(dockMax);
        Set<String> present = new LinkedHashSet<>(installed);
        present.removeAll(hidden);
        Set<String> placed = new LinkedHashSet<>();
        if (firstStart) {
            for (String p : PREFERRED_DOCK) {
                if (l.dock.size() >= l.dockMax) break;
                if (present.contains(p) && placed.add(p)) l.dock.add(p);
            }
            for (String p : present) {
                if (l.dock.size() >= l.dockMax) break;
                if (placed.add(p)) l.dock.add(p);
            }
        } else {
            for (String p : savedDock) {
                if (l.dock.size() >= l.dockMax) break;
                if (present.contains(p) && placed.add(p)) l.dock.add(p);
            }
        }
        for (String p : savedGrid) {
            if (present.contains(p) && placed.add(p)) l.grid.add(p);
        }
        // Saved Top Row apps that no longer fit (fewer columns now) lead the grid.
        if (!firstStart) {
            List<String> overflow = new ArrayList<>();
            for (String p : savedDock) {
                if (present.contains(p) && placed.add(p)) overflow.add(p);
            }
            l.grid.addAll(0, overflow);
        }
        for (String p : present) {
            if (placed.add(p)) l.grid.add(p);
        }
        return l;
    }

    List<String> section(int section) {
        return section == DOCK ? dock : grid;
    }

    /** {section, index}, or null when the app is not on the screen. */
    int[] find(String pkg) {
        int i = dock.indexOf(pkg);
        if (i >= 0) return new int[]{DOCK, i};
        i = grid.indexOf(pkg);
        return i >= 0 ? new int[]{GRID, i} : null;
    }

    boolean dockFull() {
        return dock.size() >= dockMax;
    }

    /** Pins an app to the end of the Top Row. False when the row is full or the app is already there. */
    boolean addToDock(String pkg) {
        if (dockFull() || dock.contains(pkg)) return false;
        grid.remove(pkg);
        dock.add(pkg);
        return true;
    }

    /** Takes an app off the Top Row; it goes to the start of the grid, where it is easy to find again. */
    boolean removeFromDock(String pkg) {
        if (!dock.remove(pkg)) return false;
        grid.add(0, pkg);
        return true;
    }

    void remove(String pkg) {
        dock.remove(pkg);
        grid.remove(pkg);
    }

    /**
     * Moves the app at {section, index} one step, as the D-pad does in move mode, and returns its new position.
     * Inside a section the others shift to make room (tvOS behaviour). Up from the first grid row enters the Top Row
     * when it has room; Down from the Top Row drops the app into the first grid row. Returns the same position when
     * the move is not possible.
     */
    int[] move(int section, int index, int direction, int columns) {
        List<String> list = section(section);
        if (index < 0 || index >= list.size()) return new int[]{section, index};
        int cols = Math.max(1, columns);
        int target = index;
        switch (direction) {
            case GridNav.LEFT:
                if (section == GRID ? index % cols > 0 : index > 0) target = index - 1;
                break;
            case GridNav.RIGHT:
                if (index + 1 < list.size() && (section == DOCK || index % cols < cols - 1)) target = index + 1;
                break;
            case GridNav.UP:
                if (section == GRID) {
                    if (index >= cols) {
                        target = index - cols;
                    } else if (!dockFull()) {
                        String pkg = grid.remove(index);
                        int at = Math.min(index, dock.size());
                        dock.add(at, pkg);
                        return new int[]{DOCK, at};
                    }
                }
                break;
            case GridNav.DOWN:
                if (section == GRID) {
                    if (index + cols < list.size()) target = index + cols;
                    else if (index / cols < (list.size() - 1) / cols) target = list.size() - 1;
                } else {
                    String pkg = dock.remove(index);
                    int at = Math.min(index, grid.size());
                    grid.add(at, pkg);
                    return new int[]{GRID, at};
                }
                break;
            default:
                break;
        }
        if (target != index) {
            String pkg = list.remove(index);
            list.add(target, pkg);
        }
        return new int[]{section, target};
    }

    static List<String> split(String saved) {
        List<String> out = new ArrayList<>();
        if (saved == null || saved.isEmpty()) return out;
        for (String s : saved.split(",")) {
            String t = s.trim();
            if (!t.isEmpty() && !out.contains(t)) out.add(t);
        }
        return out;
    }

    static String join(List<String> list) {
        return String.join(",", list);
    }
}
