package io.github.badr375.novatv;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import java.util.List;

/**
 * Optional, off until the person switches it on in the TV's Accessibility settings. Makes NovaTV behave as the Home
 * screen on TVs that keep Google TV as Home whatever app is chosen (Xiaomi MiTV-MOSR4: upstream cleanyourtv #49),
 * while Google TV and every system package stay installed and enabled.
 *
 * <ul>
 * <li>When Google TV's home screen comes to the front (the Home button, Back out of an app, power-on), NovaTV is opened
 * in its place, started like an app so Google TV stays Android's Home and the remote's YouTube and Netflix buttons
 * keep working through it (upstream #1274).</li>
 * <li>When the TV is turned on or wakes from standby, NovaTV opens (option "Open at Power On").</li>
 * <li>"Instant" also catches the Home key itself, so Google TV never shows. Off by default: on the MiTV-MOSR4 a
 * key-filtering helper stops a held volume key from repeating (upstream #944).</li>
 * </ul>
 *
 * It runs in its own small process (":home") with no bitmaps, so NovaTV's artwork memory is not kept alive while
 * another app plays; it is told only about window changes (a few per user action) and no window content; nothing
 * runs on a timer.
 */
public class HomeHelper extends AccessibilityService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private HomeState state;
    private HomeRules.Options options = new HomeRules.Options();
    private BroadcastReceiver commands;
    private BroadcastReceiver screen;
    private BroadcastReceiver unlock;

    private final Runnable recheck = new Runnable() {
        @Override
        public void run() {
            if (state == null || !state.onRecheck()) return;
            openNova();
            handler.postDelayed(this, HomeRules.RECHECK_MS);
        }
    };

    private final Runnable wakeOpen = new Runnable() {
        @Override
        public void run() {
            if (options.powerOn && interactive()) openNova();
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        state = new HomeState(getPackageName());
        options = HomeButton.options(this);
        state.powerOn = options.powerOn;
        loadStockHome();
        applyKeyFilter();

        commands = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String a = intent.getAction();
                if (HomeButton.ACTION_OPTIONS.equals(a)) {
                    options = HomeButton.options(HomeHelper.this);
                    state.powerOn = options.powerOn;
                    applyKeyFilter();
                } else if (HomeButton.ACTION_PASS.equals(a)) {
                    state.onPass();
                } else if (HomeButton.ACTION_OFF.equals(a)) {
                    disableSelf();
                }
            }
        };
        IntentFilter cf = new IntentFilter();
        cf.addAction(HomeButton.ACTION_OPTIONS);
        cf.addAction(HomeButton.ACTION_PASS);
        cf.addAction(HomeButton.ACTION_OFF);
        // Only NovaTV holds this signature permission, so no other app can send these.
        register(commands, cf, HomeButton.PERMISSION);

        screen = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                handler.removeCallbacks(wakeOpen);
                if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                    loadStockHome();
                    if (state.onScreenOn(SystemClock.elapsedRealtime())) {
                        handler.postDelayed(wakeOpen, HomeRules.WAKE_DELAY_MS);
                    }
                } else {
                    state.onScreenOff();
                }
            }
        };
        IntentFilter sf = new IntentFilter(Intent.ACTION_SCREEN_ON);
        sf.addAction(Intent.ACTION_SCREEN_OFF);
        register(screen, sf, null);

        atBoot();
    }

    /** The first connection after the TV was turned on: open NovaTV once the user is unlocked (at once on a TV). */
    private void atBoot() {
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        SharedPreferences state = createDeviceProtectedStorageContext()
                .getSharedPreferences("home_helper_state", MODE_PRIVATE);
        if (!HomeRules.firstBindAfterBoot(boot, state.getInt("boot", -1), SystemClock.elapsedRealtime())) return;
        state.edit().putInt("boot", boot).apply();
        if (!options.powerOn) return;
        UserManager users = getSystemService(UserManager.class);
        if (users == null || users.isUserUnlocked()) {
            bootOpen();
            return;
        }
        unlock = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                dropUnlock();
                bootOpen();
            }
        };
        register(unlock, new IntentFilter(Intent.ACTION_USER_UNLOCKED), null);
        if (users.isUserUnlocked()) {
            dropUnlock();
            bootOpen();
        }
    }

    /** Not exported: only the system and NovaTV's own process can reach these receivers. */
    private void register(BroadcastReceiver r, IntentFilter f, String permission) {
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, permission, handler, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(r, f, permission, handler);
        }
    }

    private void bootOpen() {
        loadStockHome();
        if (state.onScreenOn(SystemClock.elapsedRealtime())) handler.postDelayed(wakeOpen, HomeRules.WAKE_DELAY_MS);
    }

    private void dropUnlock() {
        if (unlock == null) return;
        try {
            unregisterReceiver(unlock);
        } catch (RuntimeException ignored) {
        }
        unlock = null;
    }

    /** The HOME screens NovaTV may replace (Google TV's), never setup or recovery. Re-read at each screen-on. */
    private void loadStockHome() {
        state.clearHomes();
        List<ResolveInfo> homes;
        try {
            homes = getPackageManager().queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                    PackageManager.MATCH_DIRECT_BOOT_AWARE | PackageManager.MATCH_DIRECT_BOOT_UNAWARE);
        } catch (RuntimeException e) {
            return;
        }
        for (ResolveInfo ri : homes) {
            ActivityInfo ai = ri.activityInfo;
            if (ai != null) state.addHome(ai.packageName, ai.name, ai.targetActivity);
        }
    }

    private void applyKeyFilter() {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        boolean has = (info.flags & AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) != 0;
        if (has == options.instant) return;
        if (options.instant) info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        else info.flags &= ~AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        setServiceInfo(info);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (state == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName(), cls = event.getClassName();
        int act = state.onWindow(pkg == null ? null : pkg.toString(), cls == null ? null : cls.toString(),
                event.getContentChangeTypes() != AccessibilityEvent.CONTENT_CHANGE_TYPE_UNDEFINED,
                SystemClock.elapsedRealtime());
        if (act == HomeState.NOTHING) return;
        openNova();
        if (act == HomeState.REDIRECT) {
            // Google TV may restart its own home screen just after NovaTV opened, with no event: look again.
            handler.removeCallbacks(recheck);
            handler.postDelayed(recheck, HomeRules.RECHECK_MS);
        }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        // Only while "Instant" is on (the key filter is requested only then); every other key passes through.
        if (!options.instant || event.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && state != null) {
            if (state.onHomeKey() == HomeState.OPEN) openNova();
        }
        return true;
    }

    private void openNova() {
        // Always NovaTV itself, never a Home intent: on the MiTV-MOSR4 Android can report NovaTV as Home while the
        // Home button still opens Google TV, and a Home intent would then land on Google TV again. Started like an
        // app (CATEGORY_HOME without ACTION_MAIN is not a Home intent to Android), Google TV stays the home process,
        // while NovaTV still treats it as Home: back to the top, and Back stays.
        Intent open = new Intent(this, NovaActivity.class).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(open);
        } catch (RuntimeException ignored) {
        }
    }

    private boolean interactive() {
        PowerManager pm = getSystemService(PowerManager.class);
        return pm == null || pm.isInteractive();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        release();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        release();
        super.onDestroy();
    }

    private void release() {
        handler.removeCallbacksAndMessages(null);
        dropUnlock();
        if (commands != null) {
            try {
                unregisterReceiver(commands);
            } catch (RuntimeException ignored) {
            }
            commands = null;
        }
        if (screen != null) {
            try {
                unregisterReceiver(screen);
            } catch (RuntimeException ignored) {
            }
            screen = null;
        }
    }

    @Override
    public void onInterrupt() {
    }
}
