package io.github.badr375.novatv;

/**
 * The Home helper's decisions, pure Java so they are unit-tested: which home screens it may replace, when it opens
 * NovaTV, and its two settings. {@link HomeHelper} feeds it what Android reports and does what it says.
 */
final class HomeRules {
    private HomeRules() {
    }

    /** How long after boot the helper's first connection still counts as "the TV was just turned on". */
    static final long BOOT_WINDOW_MS = 3 * 60 * 1000L;
    /** After the screen turns on: wait for the firmware to bring back what it shows, then open NovaTV. */
    static final long WAKE_DELAY_MS = 1000L;
    /** For this long after the screen turns on, a Live TV window the firmware resumes by itself is sent back once. */
    static final long WAKE_WINDOW_MS = 4000L;
    /**
     * Google TV restarts its own home screen when it has been in the background for a while ("Background timeout
     * reached, starting home intent"), just after NovaTV opened; no window event may come for it. Look again.
     */
    static final long RECHECK_MS = 1200L;
    static final int RECHECKS = 2;

    /** Live TV apps that some firmware resumes on its own at power-on (the last HDMI input or channel). */
    static final String[] LIVE_TV = {
            "com.mitv.livetv", "com.google.android.tv", "com.android.tv", "com.mediatek.wwtv.tvcenter",
            "com.droidlogic.tvinput",
    };

    /**
     * Whether a HOME activity may be replaced by NovaTV. Never NovaTV itself, never Android's placeholder home in
     * Settings, and never a setup or recovery screen (Google TV's setupwraith also answers HOME, and on the
     * MiTV-MOSR4 interrupting its recovery screen led to a factory reset).
     */
    static boolean replaceable(String pkg, String cls, String own) {
        if (pkg == null || cls == null || pkg.isEmpty() || cls.isEmpty()) return false;
        if (pkg.equals(own)) return false;
        if (pkg.equals("android") || pkg.equals("com.android.settings") || pkg.equals("com.android.tv.settings")
                || pkg.equals("com.android.provision")) {
            return false;
        }
        String p = pkg.toLowerCase(java.util.Locale.ROOT), c = cls.toLowerCase(java.util.Locale.ROOT);
        return !(p.contains("setupwraith") || p.contains("setupwizard") || p.contains(".setup")
                || c.contains("recovery") || c.contains("setup") || c.contains("fallbackhome"));
    }

    /** Windows that say nothing about what the person is doing: the volume bar, toasts, the keyboard. */
    static boolean incidental(String pkg) {
        return pkg == null || pkg.equals("com.android.systemui") || pkg.equals("android")
                || pkg.contains("inputmethod") || pkg.equals("com.google.android.tvkeyboard");
    }

    static boolean isLiveTv(String pkg) {
        if (pkg == null) return false;
        for (String p : LIVE_TV) if (p.equals(pkg)) return true;
        return false;
    }

    /** The first connection after a boot (Android also reconnects after NovaTV is updated or restarted). */
    static boolean firstBindAfterBoot(int boot, int lastBoot, long uptimeMs) {
        return boot >= 0 && boot != lastBoot && uptimeMs < BOOT_WINDOW_MS;
    }

    /** Look again only while NovaTV is not in front and no other app came up since NovaTV was opened. */
    static boolean recheck(boolean novaInFront, boolean otherWindowSince, int rechecksLeft) {
        return !novaInFront && !otherWindowSince && rechecksLeft > 0;
    }

    /** Shortly after the screen came on, the firmware resumed Live TV over NovaTV: send it back once. */
    static boolean wakeReclaim(String pkg, long sinceScreenOnMs, boolean alreadyReclaimed) {
        return !alreadyReclaimed && isLiveTv(pkg) && sinceScreenOnMs >= 0 && sinceScreenOnMs < WAKE_WINDOW_MS;
    }

    /** The helper's two settings, kept as text in device-protected storage so it can read them before unlock. */
    static final class Options {
        /** Open NovaTV when the TV is turned on or wakes from standby. */
        boolean powerOn = true;
        /** Catch the Home key itself (no glimpse of Google TV; on some TVs held volume then steps once per press). */
        boolean instant = false;

        static Options parse(String text) {
            Options o = new Options();
            if (text == null) return o;
            for (String line : text.split("\n")) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String k = line.substring(0, eq).trim(), v = line.substring(eq + 1).trim();
                boolean on = v.equals("1") || v.equalsIgnoreCase("true");
                if (k.equals("power_on")) o.powerOn = on;
                else if (k.equals("instant")) o.instant = on;
            }
            return o;
        }

        String format() {
            return "power_on=" + (powerOn ? 1 : 0) + "\ninstant=" + (instant ? 1 : 0) + "\n";
        }
    }
}
