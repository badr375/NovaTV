package io.github.badr375.novatv;

import java.util.HashSet;
import java.util.Set;

/**
 * The Home helper's state machine, pure Java so whole sequences (Home from an app, power-on, Google TV opened on
 * purpose, a launcher that keeps restarting itself) are unit-tested. {@link HomeHelper} feeds it Android's events and
 * opens NovaTV when it says so.
 */
final class HomeState {
    static final int NOTHING = 0;
    /** Open NovaTV. */
    static final int OPEN = 1;
    /** Open NovaTV and look again after {@link HomeRules#RECHECK_MS}. */
    static final int REDIRECT = 2;

    /** Never a loop: at most this many redirects in {@link #LOOP_MS}. */
    static final int LOOP_REDIRECTS = 4;
    static final long LOOP_MS = 10_000L;

    final Set<String> stockHome = new HashSet<>();
    final Set<String> stockPackages = new HashSet<>();
    final String own;
    boolean powerOn = true;

    String front = "";
    boolean passing;
    private boolean otherSince;
    private int rechecksLeft;
    private final long[] redirects = new long[LOOP_REDIRECTS];
    private int redirectAt;
    private long screenOnAt = -1;
    private boolean reclaimed;

    HomeState(String own) {
        this.own = own;
    }

    /** A HOME activity of the TV; kept only if NovaTV may replace it. */
    void addHome(String pkg, String cls, String target) {
        if (!HomeRules.replaceable(pkg, cls, own)) return;
        stockHome.add(cls);
        if (target != null) stockHome.add(target);
        stockPackages.add(pkg);
    }

    void clearHomes() {
        stockHome.clear();
        stockPackages.clear();
    }

    /** A window came to the front. {@code pane}: a pane inside a window changed, not a new window. */
    int onWindow(String pkg, String cls, boolean pane, long now) {
        if (pkg == null) return NOTHING;
        if (pkg.equals(own)) {
            front = own;
            return NOTHING;
        }
        if (stockPackages.contains(pkg)) {
            if (cls != null && stockHome.contains(cls)) {
                if (pane) return NOTHING;
                front = pkg;
                return passing ? NOTHING : redirect(now);
            }
            if (HomeRules.incidental(pkg)) return NOTHING;
            // One of Google TV's own screens: the person is using it.
            front = pkg;
            otherSince = true;
            return NOTHING;
        }
        if (HomeRules.incidental(pkg)) return NOTHING;
        front = pkg;
        otherSince = true;
        passing = false;
        if (powerOn && screenOnAt >= 0 && HomeRules.wakeReclaim(pkg, now - screenOnAt, reclaimed)) {
            reclaimed = true;
            return OPEN;
        }
        return NOTHING;
    }

    private int redirect(long now) {
        long oldest = redirects[redirectAt];
        if (oldest != 0 && now - oldest < LOOP_MS) return NOTHING;
        redirects[redirectAt] = now;
        redirectAt = (redirectAt + 1) % redirects.length;
        otherSince = false;
        rechecksLeft = HomeRules.RECHECKS;
        return REDIRECT;
    }

    /** {@link HomeRules#RECHECK_MS} after a redirect: whether to open NovaTV again (and look once more). */
    boolean onRecheck() {
        if (!HomeRules.recheck(own.equals(front), otherSince, rechecksLeft)) return false;
        rechecksLeft--;
        return true;
    }

    /** The person opened Google TV on purpose: leave it until another app opens or the screen turns off. */
    void onPass() {
        passing = true;
    }

    /** The Home key itself (Instant): always NovaTV. */
    int onHomeKey() {
        passing = false;
        return OPEN;
    }

    /** The screen turned on, or the TV booted: NovaTV after {@link HomeRules#WAKE_DELAY_MS}, if Open at Power On. */
    boolean onScreenOn(long now) {
        passing = false;
        if (!powerOn) return false;
        screenOnAt = now;
        reclaimed = false;
        return true;
    }

    void onScreenOff() {
        screenOnAt = -1;
    }
}
