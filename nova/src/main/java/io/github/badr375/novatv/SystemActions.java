package io.github.badr375.novatv;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Everything NovaTV opens outside itself: apps, settings screens, HDMI inputs and the TV's own home screen. Each
 * entry point checks first whether this TV has it, so a missing screen is shown as unavailable instead of crashing.
 * Nothing here changes a system setting.
 */
final class SystemActions {
    private SystemActions() {
    }

    /** The TV's own home screens, preferred in this order. Google TV first: the target set ships launcherx. */
    static final List<String> STOCK_HOMES = Arrays.asList(
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.google.android.leanbacklauncher",
            "com.mitv.tvhome",
            "com.amazon.tv.launcher");

    /** Live TV apps that play an HDMI input when given its channel URI. Xiaomi first (com.mitv.livetv). */
    static final List<String> LIVE_TV = Arrays.asList(
            "com.mitv.livetv",
            "com.google.android.tv",
            "com.android.tv",
            "com.droidlogic.tvinput",
            "com.mediatek.wwtv.tvcenter");

    static final String VIEW_INPUTS = "com.android.tv.action.VIEW_INPUTS";
    private static final String CHANNEL_TYPE = "vnd.android.cursor.item/channel";

    static boolean resolves(Context c, Intent i) {
        try {
            return i.resolveActivity(c.getPackageManager()) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Starts an activity; false (never an exception) when this TV has nothing to open it or refuses it. */
    static boolean start(Context c, Intent i) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Opens an app through its TV entry, falling back to whatever entry the package has now. */
    static boolean launch(Context c, AppCatalog.App app) {
        Intent i = new Intent(Intent.ACTION_MAIN)
                .addCategory(app.leanback ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER)
                .setComponent(app.component)
                .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        if (start(c, i)) return true;
        PackageManager pm = c.getPackageManager();
        Intent fallback = null;
        try {
            fallback = pm.getLeanbackLaunchIntentForPackage(app.pkg);
            if (fallback == null) fallback = pm.getLaunchIntentForPackage(app.pkg);
        } catch (RuntimeException ignored) {
        }
        return fallback != null && start(c, fallback);
    }

    static Intent settings() {
        return new Intent(Settings.ACTION_SETTINGS);
    }

    static Intent wifi() {
        return new Intent(Settings.ACTION_WIFI_SETTINGS);
    }

    static Intent bluetooth() {
        return new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
    }

    static Intent display() {
        return new Intent(Settings.ACTION_DISPLAY_SETTINGS);
    }

    static Intent sound() {
        return new Intent(Settings.ACTION_SOUND_SETTINGS);
    }

    static Intent apps() {
        return new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS);
    }

    static Intent appInfo(String pkg) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null));
    }

    /** The TV's own home screen (Google TV), as an explicit HOME intent, or null if none is installed. */
    static Intent stockHome(Context c) {
        PackageManager pm = c.getPackageManager();
        List<ResolveInfo> homes;
        try {
            homes = pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        } catch (RuntimeException e) {
            return null;
        }
        ResolveInfo best = null;
        int bestRank = Integer.MAX_VALUE;
        for (ResolveInfo ri : homes) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            // Skip ourselves and Android's "FallbackHome" placeholder in Settings.
            if (pkg.equals(c.getPackageName()) || pkg.equals("com.android.settings")
                    || pkg.equals("com.android.tv.settings")) {
                continue;
            }
            int rank = STOCK_HOMES.indexOf(pkg);
            if (rank < 0) rank = STOCK_HOMES.size();
            if (rank < bestRank) {
                best = ri;
                bestRank = rank;
            }
        }
        if (best == null) return null;
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setComponent(new ComponentName(best.activityInfo.packageName, best.activityInfo.name));
    }

    static String liveTvPackage(Context c) {
        PackageManager pm = c.getPackageManager();
        for (String pkg : LIVE_TV) {
            try {
                if (pm.getLaunchIntentForPackage(pkg) != null || pm.getLeanbackLaunchIntentForPackage(pkg) != null) {
                    return pkg;
                }
            } catch (RuntimeException ignored) {
            }
        }
        return null;
    }

    static boolean openLiveTv(Context c) {
        String pkg = liveTvPackage(c);
        if (pkg == null) return false;
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i != null && start(c, i);
    }

    /** One HDMI or AV input as Android's TV input framework reports it. */
    static final class Input {
        final String id;
        final String label;
        final boolean connected;
        final boolean hdmi;

        Input(String id, String label, boolean connected, boolean hdmi) {
            this.id = id;
            this.label = label;
            this.connected = connected;
            this.hdmi = hdmi;
        }
    }

    /** The passthrough inputs (HDMI, AV), with the names the person gave them in TV settings. */
    static List<Input> inputs(Context c) {
        List<Input> out = new ArrayList<>();
        TvInputManager tim;
        try {
            tim = (TvInputManager) c.getSystemService(Context.TV_INPUT_SERVICE);
        } catch (RuntimeException e) {
            return out;
        }
        if (tim == null) return out;
        List<TvInputInfo> list;
        try {
            list = tim.getTvInputList();
        } catch (RuntimeException e) {
            return out;
        }
        for (TvInputInfo info : list) {
            try {
                if (!info.isPassthroughInput() || info.isHidden(c)) continue;
                // An HDMI-CEC device is listed as a child of its port: show the port once.
                if (info.getParentId() != null) continue;
                CharSequence custom = info.loadCustomLabel(c);
                CharSequence label = custom != null && custom.length() > 0 ? custom : info.loadLabel(c);
                int state = tim.getInputState(info.getId());
                out.add(new Input(info.getId(), label != null ? label.toString() : info.getId(),
                        state == TvInputManager.INPUT_STATE_CONNECTED,
                        info.getType() == TvInputInfo.TYPE_HDMI));
            } catch (RuntimeException ignored) {
                // A vendor input that throws on one call is skipped; the others still show.
            }
        }
        return out;
    }

    /**
     * Switches to an input: ACTION_VIEW on its passthrough channel URI, aimed at the Live TV app first (on the
     * MiTV-MOSR4 that is com.mitv.livetv), so a second app that claims channel URIs cannot raise a chooser.
     */
    static boolean openInput(Context c, String inputId) {
        Uri uri = TvContract.buildChannelUriForPassthroughInput(inputId);
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, CHANNEL_TYPE);
        String live = liveTvPackage(c);
        if (live != null && start(c, new Intent(view).setPackage(live))) return true;
        return start(c, view);
    }

    /** The TV's own input picker, for sets whose framework lists no inputs. */
    static Intent inputPicker() {
        return new Intent(VIEW_INPUTS);
    }

    /** 0 offline, 1 Wi-Fi, 2 Ethernet, 3 another network. */
    static int network(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return 0;
            Network n = cm.getActiveNetwork();
            NetworkCapabilities caps = n != null ? cm.getNetworkCapabilities(n) : null;
            if (caps == null) return 0;
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return 2;
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return 1;
            return 3;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** "On" or "Off" for Control Center; empty when this TV will not say. */
    static String bluetoothState(Context c) {
        try {
            android.bluetooth.BluetoothManager bm =
                    (android.bluetooth.BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
            android.bluetooth.BluetoothAdapter a = bm != null ? bm.getAdapter() : null;
            if (a == null) return "";
            return c.getString(a.isEnabled() ? R.string.on : R.string.off);
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Where the sound goes: Bluetooth, HDMI ARC, USB or the TV's speakers. */
    static String soundOutput(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return c.getString(R.string.speakers);
            boolean arc = false, usb = false;
            for (android.media.AudioDeviceInfo d : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return c.getString(R.string.bluetooth);
                // 29 is TYPE_HDMI_EARC (API 31).
                if (t == android.media.AudioDeviceInfo.TYPE_HDMI_ARC || t == 29) arc = true;
                if (t == android.media.AudioDeviceInfo.TYPE_USB_DEVICE
                        || t == android.media.AudioDeviceInfo.TYPE_USB_HEADSET) {
                    usb = true;
                }
            }
            return c.getString(arc ? R.string.hdmi_arc : usb ? R.string.usb_audio : R.string.speakers);
        } catch (RuntimeException e) {
            return c.getString(R.string.speakers);
        }
    }

    /**
     * The picture's resolution ("1080p", "4K"): the TV's picture mode is private to its maker, so Control Center shows
     * what it can know for certain.
     */
    static String pictureMode(Context c) {
        try {
            android.view.WindowManager wm = (android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            android.view.Display.Mode m = wm.getDefaultDisplay().getMode();
            int h = Math.min(m.getPhysicalWidth(), m.getPhysicalHeight());
            return h >= 2160 ? "4K" : h >= 1080 ? "1080p" : h >= 720 ? "720p" : h + "p";
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** The TV's search (Google Assistant or the system's search screen). */
    static boolean search(Context c) {
        Intent assist = new Intent(Intent.ACTION_ASSIST);
        if (resolves(c, assist) && start(c, assist)) return true;
        Intent global = new Intent("android.search.action.GLOBAL_SEARCH");
        return resolves(c, global) && start(c, global);
    }

    static Intent accessibility() {
        return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
    }

    /** Starts the screen saver now, or opens its settings when the TV cannot start it directly. */
    static boolean screenSaver(Context c) {
        Intent dream = new Intent(Intent.ACTION_MAIN)
                .setComponent(new ComponentName("com.android.systemui", "com.android.systemui.Somnambulator"));
        if (resolves(c, dream) && start(c, dream)) return true;
        Intent settings = new Intent("android.settings.DREAM_SETTINGS");
        return resolves(c, settings) && start(c, settings);
    }

    /** The TV's IPv4 address on the home network (Wi-Fi or Ethernet), or null. */
    static java.net.InetAddress lanAddress(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm != null ? cm.getActiveNetwork() : null;
            NetworkCapabilities caps = n != null ? cm.getNetworkCapabilities(n) : null;
            if (caps == null || !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
                return null;
            }
            android.net.LinkProperties lp = cm.getLinkProperties(n);
            if (lp == null) return null;
            for (android.net.LinkAddress la : lp.getLinkAddresses()) {
                java.net.InetAddress a = la.getAddress();
                if (a instanceof java.net.Inet4Address && a.isSiteLocalAddress()) return a;
            }
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }

    /** The opt-in HOME entry (an activity-alias, disabled at install). */
    static ComponentName homeAlias(Context c) {
        return new ComponentName(c, "io.github.badr375.novatv.HomeAlias");
    }

    static boolean isHomeOffered(Context c) {
        try {
            return c.getPackageManager().getComponentEnabledSetting(homeAlias(c))
                    == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Turns NovaTV's own HOME entry on or off. This changes only NovaTV's manifest state; which Home app the TV
     * uses stays the person's (or the firmware's) choice.
     */
    static boolean setHomeOffered(Context c, boolean on) {
        try {
            c.getPackageManager().setComponentEnabledSetting(homeAlias(c),
                    on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
