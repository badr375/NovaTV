package io.github.badr375.novatv;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.accessibility.AccessibilityManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * NovaTV's side of the optional Home helper ({@link HomeHelper}): whether the person has switched it on in the TV's
 * Accessibility settings, its two options, and the messages NovaTV sends it. The helper runs in its own small process
 * (":home"), so the options are a tiny file both read, and messages are broadcasts only NovaTV can send or receive.
 */
final class HomeButton {
    static final String PERMISSION = "io.github.badr375.novatv.permission.HOME_HELPER";
    /** Read the options again. */
    static final String ACTION_OPTIONS = "io.github.badr375.novatv.home.OPTIONS";
    /** The person opened Google TV on purpose: leave it on screen until they open something else. */
    static final String ACTION_PASS = "io.github.badr375.novatv.home.PASS";
    /** Switch the helper off (it leaves the TV's list of enabled accessibility services by itself). */
    static final String ACTION_OFF = "io.github.badr375.novatv.home.OFF";

    private static final String FILE = "home_helper.cfg";

    private HomeButton() {
    }

    static ComponentName component(Context c) {
        return new ComponentName(c.getPackageName(), HomeHelper.class.getName());
    }

    /** "io.github.badr375.novatv/.HomeHelper": the entry to add to enabled_accessibility_services over ADB. */
    static String shortName(Context c) {
        return component(c).flattenToShortString();
    }

    /** Whether the person has switched the helper on in the TV's Accessibility settings. */
    static boolean enabled(Context c) {
        try {
            AccessibilityManager am = (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
            if (am == null) return false;
            List<AccessibilityServiceInfo> on =
                    am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            String id = component(c).flattenToShortString(), full = component(c).flattenToString();
            for (AccessibilityServiceInfo info : on) {
                String s = info.getId();
                if (id.equals(s) || full.equals(s)) return true;
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    private static File file(Context c) {
        return new File(c.createDeviceProtectedStorageContext().getFilesDir(), FILE);
    }

    static HomeRules.Options options(Context c) {
        File f = file(c);
        if (!f.isFile() || f.length() > 4096) return new HomeRules.Options();
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r < 0) break;
                n += r;
            }
            return HomeRules.Options.parse(new String(b, 0, n, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new HomeRules.Options();
        }
    }

    static void save(Context c, HomeRules.Options o) {
        File f = file(c), tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(o.format().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException e) {
            return;
        }
        if (tmp.renameTo(f)) send(c, ACTION_OPTIONS);
    }

    static void send(Context c, String action) {
        c.sendBroadcast(new Intent(action).setPackage(c.getPackageName()), PERMISSION);
    }
}
