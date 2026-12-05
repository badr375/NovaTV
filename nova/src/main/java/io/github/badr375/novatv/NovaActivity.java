package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * NovaTV's home screen. Layout, top to bottom: the clock and status buttons (fixed, top right), then a board that
 * scrolls: a hero title, the glass Top Row and the app grid. D-pad focus is handled here, not by Android's focus
 * search, so movement is always predictable; panels (Control Center, Inputs, tile options, Settings) use ordinary
 * Android focus. No service, no polling: the clock follows ACTION_TIME_TICK while the screen is visible.
 */
public final class NovaActivity extends Activity {
    private static final String PREFS = "nova";
    private static final String K_DOCK = "dock";
    private static final String K_GRID = "grid";
    private static final String K_SEEDED = "seeded";
    private static final String K_HIDDEN = "hidden";
    private static final String K_WALLPAPER = "wallpaper";
    private static final String K_COLUMNS = "columns";
    private static final String K_CLOCK = "clock";
    private static final int REQ_PHOTO = 7;
    private static final long LONG_PRESS_MS = 550;
    private static final long REPEAT_MS = 85;

    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService worker;
    private SharedPreferences prefs;

    private FrameLayout root;
    private Backdrop backdrop;
    private HomeBoard board;
    private GlassView dockGlass;
    private TextView dockHint;
    private TextView heroTitle;
    private TextView heroHint;
    private TextView focusLabel;
    private TextView timeText;
    private TextView dateText;
    private final GlassButton[] statusButtons = new GlassButton[2];

    private final Map<String, AppCatalog.App> apps = new HashMap<>();
    private final Map<String, TileView> tiles = new HashMap<>();
    private final Map<String, Bitmap> art = new HashMap<>();
    private HomeLayout layout;
    private int loadGeneration;
    private int artGeneration;

    // Geometry, in pixels; computed from the window size and the column count.
    private int screenW;
    private int screenH;
    private int columns = 5;
    private int side;
    private int gap;
    private int tileW;
    private int tileH;
    private int heroH;
    private int dockPad;
    private int dockH;
    private int gridTop;
    private int rowPitch;
    private int labelH;
    private int statusH;

    // Focus: section (GridNav.STATUS, HomeLayout.DOCK or HomeLayout.GRID) and index.
    private int fSection = HomeLayout.DOCK;
    private int fIndex;
    private int dockMemory;
    private ValueAnimator scrollAnim;

    private View overlay;
    private View scrim;
    private boolean moveMode;
    private List<String> moveDockBefore;
    private List<String> moveGridBefore;

    private boolean centerDown;
    private boolean longPressFired;
    private boolean swallowCenterUp;
    private long lastMoveAt;
    private boolean homeMode;
    private View toast;
    private String wallpaperId;
    private Bitmap frost;
    private int wallpaperGeneration;

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            if (!centerDown) return;
            longPressFired = true;
            swallowCenterUp = true;
            onLongPress();
        }
    };

    private final Runnable hideToast = new Runnable() {
        @Override
        public void run() {
            dismissToast();
        }
    };
    private final Runnable reloadApps = new Runnable() {
        @Override
        public void run() {
            loadApps();
        }
    };

    private final BroadcastReceiver clockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateClock();
        }
    };

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // An updated app may have new artwork: draw its tile again.
            Uri data = intent.getData();
            if (data != null && data.getSchemeSpecificPart() != null) art.remove(data.getSchemeSpecificPart());
            // Installs come in bursts (an update is a remove and an add): reload once it settles.
            main.removeCallbacks(reloadApps);
            main.postDelayed(reloadApps, 600);
        }
    };
    private boolean packageReceiverOn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        worker = Executors.newSingleThreadExecutor();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        columns = prefs.getInt(K_COLUMNS, 5) == 6 ? 6 : 5;
        homeMode = isHomeIntent(getIntent());
        buildViews();
        setContentView(root);
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != screenW || b - t != screenH) {
                    screenW = r - l;
                    screenH = b - t;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            relayout();
                        }
                    });
                }
            }
        });
        loadWallpaper(prefs.getString(K_WALLPAPER, "preset:" + Wallpapers.DEFAULT), false);
        loadApps();
        IntentFilter pf = new IntentFilter();
        pf.addAction(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addAction(Intent.ACTION_PACKAGE_REPLACED);
        pf.addDataScheme("package");
        register(packageReceiver, pf);
        packageReceiverOn = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        register(clockReceiver, f);
        updateClock();
    }

    @Override
    protected void onPause() {
        try {
            unregisterReceiver(clockReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        main.removeCallbacks(longPress);
        centerDown = false;
        swallowCenterUp = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (packageReceiverOn) {
            try {
                unregisterReceiver(packageReceiver);
            } catch (IllegalArgumentException ignored) {
            }
        }
        main.removeCallbacksAndMessages(null);
        if (worker != null) worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (isHomeIntent(intent)) {
            homeMode = true;
            // Home while already home: back to the top, as tvOS does.
            if (moveMode) endMove(true);
            closeOverlay();
            if (layout != null) {
                int[] p = GridNav.initial(layout.dock.size(), layout.grid.size());
                setFocus(p[0], p[1], true);
            }
        }
    }

    private static boolean isHomeIntent(Intent i) {
        return i != null && i.hasCategory(Intent.CATEGORY_HOME);
    }

    private void register(BroadcastReceiver r, IntentFilter f) {
        // System broadcasts only; NOT_EXPORTED still receives them and keeps other apps out.
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(r, f);
        }
    }

    // ---------------------------------------------------------------------------------------------- views

    private void buildViews() {
        root = new FrameLayout(this);
        root.setClipChildren(false);
        backdrop = new Backdrop(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        board = new HomeBoard(this);
        root.addView(board, new FrameLayout.LayoutParams(-1, -1));

        heroTitle = Ui.text(this, 38, Ui.SEMIBOLD, Ui.WHITE);
        Ui.shadow(heroTitle);
        heroHint = Ui.text(this, 14, Ui.REGULAR, Ui.TEXT_TERTIARY);
        heroHint.setText(R.string.hint_hold_ok);
        Ui.shadow(heroHint);

        dockGlass = new GlassView(this, 30);
        dockHint = Ui.text(this, 15, Ui.REGULAR, Ui.TEXT_SECONDARY);
        dockHint.setGravity(Gravity.CENTER);
        dockHint.setText(R.string.dock_empty);

        focusLabel = Ui.text(this, 14, Ui.MEDIUM, Ui.WHITE);
        focusLabel.setGravity(Gravity.CENTER);
        Ui.shadow(focusLabel);
        focusLabel.setAlpha(0f);

        // Status corner: date, time and two round glass buttons.
        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setClipChildren(false);
        status.setClipToPadding(false);
        dateText = Ui.text(this, 15, Ui.LIGHT, Ui.TEXT_SECONDARY);
        Ui.shadow(dateText);
        timeText = Ui.text(this, 23, Ui.MEDIUM, Ui.WHITE);
        Ui.shadow(timeText);
        status.addView(dateText, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.leftMargin = Ui.dp(this, 14);
        tlp.rightMargin = Ui.dp(this, 20);
        status.addView(timeText, tlp);
        statusButtons[0] = new GlassButton(this, GlassButton.ROUND, Glyph.INPUT, getString(R.string.inputs), null);
        statusButtons[1] = new GlassButton(this, GlassButton.ROUND, Glyph.CONTROL,
                getString(R.string.control_center), null);
        for (int i = 0; i < statusButtons.length; i++) {
            statusButtons[i].setFocusable(false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42));
            if (i > 0) lp.leftMargin = Ui.dp(this, 10);
            status.addView(statusButtons[i], lp);
        }
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        slp.topMargin = Ui.dp(this, 22);
        slp.rightMargin = Ui.dp(this, 44);
        root.addView(status, slp);
    }

    /** Recomputes the geometry and places every view. Cheap; called on resize, column change and app changes. */
    private void relayout() {
        if (screenW <= 0 || screenH <= 0) return;
        int oldTileW = tileW;
        side = Ui.dp(this, 48);
        gap = Ui.dp(this, columns == 6 ? 22 : 26);
        int innerW = screenW - 2 * side;
        tileW = (innerW - (columns - 1) * gap) / columns;
        tileH = Math.round(tileW * 9f / 16f);
        statusH = Ui.dp(this, 76);
        heroH = Math.round(screenH * 0.46f);
        dockPad = Ui.dp(this, 16);
        dockH = tileH + 2 * dockPad;
        gridTop = heroH + dockH + Ui.dp(this, 34);
        labelH = Ui.dp(this, 22);
        rowPitch = tileH + labelH + Ui.dp(this, 18);

        board.place(heroTitle, side, heroH - Ui.dp(this, 92), innerW, Ui.dp(this, 50));
        board.place(heroHint, side, heroH - Ui.dp(this, 38), innerW, Ui.dp(this, 20));
        board.place(dockGlass, side - dockPad, heroH, innerW + 2 * dockPad, dockH);
        board.place(dockHint, side, heroH, innerW, dockH);
        board.place(focusLabel, 0, 0, tileW + gap, labelH);
        if (layout != null) {
            placeTiles(false);
            updateBoardHeight();
            if (oldTileW != tileW) refreshArt();
            applyFocus(false);
        }
        GlassView.setFrost(frost, screenW, screenH);
    }

    private void updateBoardHeight() {
        int rows = (layout.grid.size() + columns - 1) / columns;
        board.setBoardHeight(gridTop + rows * rowPitch + Ui.dp(this, 48));
    }

    private int tileX(int index) {
        return side + index * (tileW + gap);
    }

    /** Puts every tile where the layout says, optionally sliding moved tiles from their old spot. */
    private void placeTiles(boolean animate) {
        Map<String, int[]> before = new HashMap<>();
        if (animate) {
            for (TileView t : tiles.values()) before.put(t.pkg, new int[]{t.getLeft(), t.getTop()});
        }
        for (int i = 0; i < layout.dock.size(); i++) {
            TileView t = tiles.get(layout.dock.get(i));
            if (t != null) board.place(t, tileX(i), heroH + dockPad, tileW, tileH);
        }
        for (int i = 0; i < layout.grid.size(); i++) {
            TileView t = tiles.get(layout.grid.get(i));
            if (t != null) {
                board.place(t, tileX(i % columns), gridTop + (i / columns) * rowPitch, tileW, tileH);
            }
        }
        dockHint.setVisibility(layout.dock.isEmpty() ? View.VISIBLE : View.GONE);
        if (!animate || board.getHeight() <= 0) return;
        board.measure(View.MeasureSpec.makeMeasureSpec(board.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(board.getHeight(), View.MeasureSpec.EXACTLY));
        board.layout(board.getLeft(), board.getTop(), board.getRight(), board.getBottom());
        for (TileView t : tiles.values()) {
            int[] old = before.get(t.pkg);
            if (old == null) continue;
            int dx = old[0] - t.getLeft(), dy = old[1] - t.getTop();
            if (dx == 0 && dy == 0) continue;
            t.setTranslationX(dx);
            t.setTranslationY(dy);
            t.animate().translationX(0).translationY(0).setDuration(220)
                    .setInterpolator(new DecelerateInterpolator(1.8f)).start();
        }
    }

    // ------------------------------------------------------------------------------------------- apps

    private void loadApps() {
        final int gen = ++loadGeneration;
        final Context app = getApplicationContext();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final List<AppCatalog.App> list = AppCatalog.load(app);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != loadGeneration || isDestroyed()) return;
                        onAppsLoaded(list);
                    }
                });
            }
        });
    }

    private void onAppsLoaded(List<AppCatalog.App> list) {
        String focusedPkg = focusedPkg();
        if (moveMode) {
            moveMode = false;
            moveDockBefore = null;
            moveGridBefore = null;
            for (TileView t : tiles.values()) t.setWiggle(false);
        }
        apps.clear();
        List<String> installed = new ArrayList<>();
        for (AppCatalog.App a : list) {
            apps.put(a.pkg, a);
            installed.add(a.pkg);
        }
        boolean first = !prefs.getBoolean(K_SEEDED, false);
        layout = HomeLayout.merge(installed, HomeLayout.split(prefs.getString(K_DOCK, "")),
                HomeLayout.split(prefs.getString(K_GRID, "")), hidden(), columns, first);
        saveLayout();

        // Drop tiles of apps that are gone; make tiles for new ones.
        Set<String> keep = new HashSet<>(layout.dock);
        keep.addAll(layout.grid);
        for (String pkg : new ArrayList<>(tiles.keySet())) {
            if (!keep.contains(pkg)) {
                board.removeView(tiles.remove(pkg));
                art.remove(pkg);
            }
        }
        for (String pkg : keep) {
            AppCatalog.App a = apps.get(pkg);
            if (a == null || tiles.containsKey(pkg)) continue;
            TileView t = new TileView(this, pkg, a.label);
            Bitmap b = art.get(pkg);
            if (b != null) t.setArt(b);
            tiles.put(pkg, t);
        }
        int[] at = focusedPkg != null ? layout.find(focusedPkg) : null;
        if (at != null) {
            fSection = at[0];
            fIndex = at[1];
        } else {
            int[] p = GridNav.clampTo(fSection, fIndex, layout.dock.size(), layout.grid.size(),
                    statusButtons.length);
            fSection = p[0];
            fIndex = p[1];
        }
        relayout();
        refreshArt();
    }

    /** Builds missing tile artwork in the background, Top Row first, one app at a time. */
    private void refreshArt() {
        if (layout == null || tileW <= 0) return;
        final int gen = ++artGeneration;
        // A little larger than the tile, so it stays sharp at focus scale.
        final int w = Math.round(tileW * TileView.FOCUS_SCALE);
        final int h = Math.round(tileH * TileView.FOCUS_SCALE);
        List<String> order = new ArrayList<>(layout.dock);
        order.addAll(layout.grid);
        final Context app = getApplicationContext();
        for (String pkg : order) {
            Bitmap existing = art.get(pkg);
            if (existing != null && existing.getWidth() == w) continue;
            final AppCatalog.App a = apps.get(pkg);
            if (a == null) continue;
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    if (gen != artGeneration) return;
                    Bitmap b;
                    try {
                        b = AppCatalog.art(app, a, w, h);
                    } catch (RuntimeException | OutOfMemoryError e) {
                        b = null;
                    }
                    final Bitmap result = b;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (gen != artGeneration || result == null) return;
                            art.put(a.pkg, result);
                            TileView t = tiles.get(a.pkg);
                            if (t != null) t.setArt(result);
                        }
                    });
                }
            });
        }
    }

    private Set<String> hidden() {
        return new HashSet<>(prefs.getStringSet(K_HIDDEN, new HashSet<String>()));
    }

    private void saveLayout() {
        prefs.edit()
                .putString(K_DOCK, HomeLayout.join(layout.dock))
                .putString(K_GRID, HomeLayout.join(layout.grid))
                .putBoolean(K_SEEDED, true)
                .apply();
    }

    private String focusedPkg() {
        if (layout == null || fSection == GridNav.STATUS) return null;
        List<String> list = layout.section(fSection);
        return fIndex >= 0 && fIndex < list.size() ? list.get(fIndex) : null;
    }

    // ------------------------------------------------------------------------------------------ focus

    private void setFocus(int section, int index, boolean animate) {
        if (section == HomeLayout.DOCK) dockMemory = index;
        fSection = section;
        fIndex = index;
        applyFocus(animate);
    }

    /** Shows the focus on the focused tile or button only, updates the hero and label, and scrolls. */
    private void applyFocus(boolean animate) {
        if (layout == null) return;
        String pkg = focusedPkg();
        for (TileView t : tiles.values()) {
            boolean on = t.pkg.equals(pkg);
            t.setFocusedTile(on, animate);
            if (moveMode && !on) t.setWiggle(false);
        }
        for (int i = 0; i < statusButtons.length; i++) {
            statusButtons[i].setHighlighted(fSection == GridNav.STATUS && fIndex == i);
        }
        AppCatalog.App app = pkg != null ? apps.get(pkg) : null;
        boolean inGrid = fSection == HomeLayout.GRID;
        if (fSection == HomeLayout.DOCK && app != null) heroTitle.setText(app.label);
        if (fSection == GridNav.STATUS) heroTitle.setText(statusButtons[fIndex].getContentDescription());
        if (layout.dock.isEmpty() && fSection != GridNav.STATUS) heroTitle.setText(R.string.app_name);
        if (moveMode && fSection == HomeLayout.DOCK) heroTitle.setText(R.string.move_hint);
        heroTitle.animate().alpha(inGrid ? 0f : 1f).setDuration(200).start();
        heroHint.animate().alpha(fSection == HomeLayout.DOCK && !moveMode ? 1f : 0f).setDuration(200).start();

        focusLabel.animate().cancel();
        if (inGrid && app != null) {
            focusLabel.setText(moveMode ? getString(R.string.move_hint) : app.label);
            int col = fIndex % columns, row = fIndex / columns;
            int x = tileX(col) - gap / 2;
            int y = gridTop + row * rowPitch + tileH + Math.round(tileH * (TileView.FOCUS_SCALE - 1f) / 2f)
                    + Ui.dp(this, 6);
            // Moved by translation, not layout: no layout pass on each key press.
            focusLabel.setTranslationX(x);
            focusLabel.setTranslationY(y);
            focusLabel.setAlpha(0f);
            focusLabel.animate().alpha(1f).setStartDelay(60).setDuration(160).start();
        } else {
            focusLabel.setAlpha(0f);
        }
        scrollTo(targetScroll(), animate);
    }

    /** Board scroll for the focus: none for the Top Row; for the grid, Top Row under the clock and the row in view. */
    private float targetScroll() {
        if (fSection != HomeLayout.GRID) return 0f;
        int base = -(heroH - statusH);
        int row = fIndex / columns;
        int rowBottom = gridTop + row * rowPitch + tileH + labelH + base;
        int visibleBottom = screenH - Ui.dp(this, 14);
        if (rowBottom > visibleBottom) base -= rowBottom - visibleBottom;
        return base;
    }

    private void scrollTo(float y, boolean animate) {
        if (scrollAnim != null) scrollAnim.cancel();
        if (!animate || board.getTranslationY() == y) {
            board.setTranslationY(y);
            dockGlass.invalidate();
            return;
        }
        scrollAnim = ValueAnimator.ofFloat(board.getTranslationY(), y);
        scrollAnim.setDuration(320);
        scrollAnim.setInterpolator(new DecelerateInterpolator(2f));
        scrollAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                board.setTranslationY((float) a.getAnimatedValue());
                // The glass samples the wallpaper behind it: redraw it as it moves.
                dockGlass.invalidate();
            }
        });
        scrollAnim.start();
    }

    // ------------------------------------------------------------------------------------------- keys

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean up = e.getAction() == KeyEvent.ACTION_UP;
        if (isCenter(code) && swallowCenterUp) {
            if (down && e.getRepeatCount() == 0) {
                // A fresh press: the release of the long press was lost (the app was paused). Handle it normally.
                swallowCenterUp = false;
            } else {
                // The rest of a long press that opened a panel: never let it click the panel's first button.
                if (up) swallowCenterUp = false;
                return true;
            }
        }
        if (overlay != null) {
            if (isBack(code)) {
                if (up) closeOverlay();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        if (layout == null) return isBack(code) ? super.dispatchKeyEvent(e) : true;
        int dir = direction(code);
        if (dir >= 0) {
            if (down) {
                long now = e.getEventTime();
                if (e.getRepeatCount() > 0 && now - lastMoveAt < REPEAT_MS) return true;
                lastMoveAt = now;
                onDirection(dir);
            }
            return true;
        }
        if (isCenter(code)) {
            if (down && e.getRepeatCount() == 0) {
                centerDown = true;
                longPressFired = false;
                main.postDelayed(longPress, LONG_PRESS_MS);
            } else if (up) {
                main.removeCallbacks(longPress);
                if (centerDown && !longPressFired) onSelect();
                centerDown = false;
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            if (up) onLongPress();
            return true;
        }
        if (isBack(code)) {
            if (up) onBack();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private static boolean isCenter(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A;
    }

    private static boolean isBack(int code) {
        return code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_BUTTON_B;
    }

    private static int direction(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return GridNav.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return GridNav.RIGHT;
            case KeyEvent.KEYCODE_DPAD_UP:
                return GridNav.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return GridNav.DOWN;
            default:
                return -1;
        }
    }

    private void onDirection(int dir) {
        if (moveMode) {
            if (fSection == GridNav.STATUS) return;
            int[] p = layout.move(fSection, fIndex, dir, columns);
            if (p[0] == fSection && p[1] == fIndex) return;
            fSection = p[0];
            fIndex = p[1];
            placeTiles(true);
            updateBoardHeight();
            applyFocus(true);
            return;
        }
        int[] p = GridNav.move(fSection, fIndex, dir, layout.dock.size(), layout.grid.size(), columns,
                statusButtons.length, dockMemory);
        if (p[0] != fSection || p[1] != fIndex) setFocus(p[0], p[1], true);
    }

    private void onSelect() {
        if (moveMode) {
            endMove(true);
            return;
        }
        if (fSection == GridNav.STATUS) {
            if (fIndex == 0) showInputs();
            else showControlCenter();
            return;
        }
        String pkg = focusedPkg();
        AppCatalog.App app = pkg != null ? apps.get(pkg) : null;
        if (app == null) return;
        TileView t = tiles.get(pkg);
        if (t != null) t.pulse();
        if (!SystemActions.launch(this, app)) {
            showToast(getString(R.string.app_unavailable, app.label));
            loadApps();
        }
    }

    private void onLongPress() {
        if (moveMode || overlay != null) return;
        if (fSection == GridNav.STATUS) {
            onSelect();
            return;
        }
        String pkg = focusedPkg();
        if (pkg != null) showTileOptions(pkg);
    }

    private void onBack() {
        if (moveMode) {
            endMove(false);
            return;
        }
        if (fSection == HomeLayout.GRID || fSection == GridNav.STATUS) {
            int[] p = GridNav.initial(layout.dock.size(), layout.grid.size());
            int index = p[0] == HomeLayout.DOCK ? Math.min(dockMemory, layout.dock.size() - 1) : p[1];
            if (p[0] != fSection || index != fIndex) {
                setFocus(p[0], index, true);
                return;
            }
        }
        // Opened from the TV's own home screen: Back returns there. As the Home app, stay.
        if (!homeMode) finish();
    }

    // ------------------------------------------------------------------------------------- move mode

    private void startMove(String pkg) {
        int[] at = layout.find(pkg);
        if (at == null) return;
        moveDockBefore = new ArrayList<>(layout.dock);
        moveGridBefore = new ArrayList<>(layout.grid);
        moveMode = true;
        fSection = at[0];
        fIndex = at[1];
        TileView t = tiles.get(pkg);
        if (t != null) t.setWiggle(true);
        applyFocus(true);
        showToast(getString(R.string.move_hint));
    }

    private void endMove(boolean keep) {
        if (!moveMode) return;
        String pkg = focusedPkg();
        moveMode = false;
        for (TileView t : tiles.values()) t.setWiggle(false);
        if (!keep && moveDockBefore != null) {
            layout.dock.clear();
            layout.dock.addAll(moveDockBefore);
            layout.grid.clear();
            layout.grid.addAll(moveGridBefore);
        }
        moveDockBefore = null;
        moveGridBefore = null;
        saveLayout();
        int[] at = pkg != null ? layout.find(pkg) : null;
        if (at != null) {
            fSection = at[0];
            fIndex = at[1];
            if (fSection == HomeLayout.DOCK) dockMemory = fIndex;
        }
        placeTiles(true);
        updateBoardHeight();
        applyFocus(true);
        dismissToast();
    }

    // -------------------------------------------------------------------------------------- overlays

    /** Shows a panel over a dimmed home screen and gives focus to {@code first}. Back closes it. */
    private void openOverlay(View panel, FrameLayout.LayoutParams lp, View first) {
        closeOverlay();
        scrim = new View(this);
        scrim.setBackgroundColor(0x59000000);
        scrim.setAlpha(0f);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        scrim.animate().alpha(1f).setDuration(180).start();
        overlay = panel;
        panel.setAlpha(0f);
        panel.setTranslationY(Ui.dp(this, 14));
        root.addView(panel, lp);
        panel.animate().alpha(1f).translationY(0).setDuration(220)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
        if (first != null) first.requestFocus();
    }

    private void closeOverlay() {
        if (overlay == null) return;
        final View p = overlay;
        final View s = scrim;
        overlay = null;
        scrim = null;
        View f = p.findFocus();
        if (f != null) f.clearFocus();
        p.animate().alpha(0f).translationY(Ui.dp(this, 8)).setDuration(130)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        root.removeView(p);
                    }
                }).start();
        if (s != null) s.animate().alpha(0f).setDuration(130).withEndAction(new Runnable() {
            @Override
            public void run() {
                root.removeView(s);
            }
        }).start();
    }

    private GlassView panel(float radiusDp) {
        GlassView g = new GlassView(this, radiusDp);
        int pad = Ui.dp(this, 16);
        g.setPadding(pad, pad, pad, pad);
        g.setTint(0x33FFFFFF);
        g.setElevation(Ui.dp(this, 18));
        return g;
    }

    /** Positions a child of a panel's FrameLayout at x, y (dp) with w x h (dp). */
    private FrameLayout.LayoutParams at(float x, float y, float w, float h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, w), Ui.dp(this, h));
        lp.leftMargin = Ui.dp(this, x);
        lp.topMargin = Ui.dp(this, y);
        return lp;
    }

    /** Runs an action from a panel: closes the panel when it opens something, explains when the TV lacks it. */
    private void act(GlassButton b, final Intent intent) {
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (intent != null && SystemActions.start(NovaActivity.this, new Intent(intent))) {
                    closeOverlay();
                } else {
                    showToast(getString(R.string.not_on_this_tv));
                }
            }
        });
        b.setAvailable(intent != null && SystemActions.resolves(this, intent));
    }

    private FrameLayout.LayoutParams topRight(int w) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.END);
        lp.topMargin = Ui.dp(this, 76);
        lp.rightMargin = Ui.dp(this, 40);
        return lp;
    }

    /** Control Center, after the tvOS one: large tiles for inputs and network, pills, then round shortcuts. */
    private void showControlCenter() {
        GlassView p = panel(32);
        FrameLayout grid = new FrameLayout(this);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);

        GlassButton inputs = new GlassButton(this, GlassButton.TILE, Glyph.INPUT, getString(R.string.inputs),
                getString(R.string.inputs_sub));
        inputs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showInputs();
            }
        });
        grid.addView(inputs, at(0, 0, 176, 176));

        int net = SystemActions.network(this);
        int netIcon = net == 2 ? Glyph.ETHERNET : net == 0 ? Glyph.OFFLINE : Glyph.WIFI;
        int netState = net == 1 ? R.string.net_wifi : net == 2 ? R.string.net_ethernet
                : net == 3 ? R.string.net_connected : R.string.net_offline;
        GlassButton wifi = new GlassButton(this, GlassButton.PILL, netIcon, getString(R.string.network),
                getString(netState));
        act(wifi, SystemActions.wifi());
        grid.addView(wifi, at(188, 0, 176, 82));

        GlassButton bt = new GlassButton(this, GlassButton.PILL, Glyph.BLUETOOTH, getString(R.string.bluetooth),
                getString(R.string.bluetooth_sub));
        act(bt, SystemActions.bluetooth());
        grid.addView(bt, at(188, 94, 176, 82));

        GlassButton picture = new GlassButton(this, GlassButton.PILL, Glyph.DISPLAY, getString(R.string.picture),
                null);
        act(picture, SystemActions.display());
        grid.addView(picture, at(0, 188, 176, 72));

        GlassButton sound = new GlassButton(this, GlassButton.PILL, Glyph.SOUND, getString(R.string.sound), null);
        act(sound, SystemActions.sound());
        grid.addView(sound, at(188, 188, 176, 72));

        GlassButton settings = new GlassButton(this, GlassButton.ROUND, Glyph.SETTINGS,
                getString(R.string.tv_settings), null);
        act(settings, SystemActions.settings());
        grid.addView(settings, at(0, 272, 80, 80));

        GlassButton google = new GlassButton(this, GlassButton.ROUND, Glyph.HOME, getString(R.string.google_tv),
                null);
        act(google, SystemActions.stockHome(this));
        grid.addView(google, at(95, 272, 80, 80));

        GlassButton appsBtn = new GlassButton(this, GlassButton.ROUND, Glyph.APPS, getString(R.string.manage_apps),
                null);
        act(appsBtn, SystemActions.apps());
        grid.addView(appsBtn, at(189, 272, 80, 80));

        GlassButton nova = new GlassButton(this, GlassButton.ROUND, Glyph.PALETTE,
                getString(R.string.nova_settings), null);
        nova.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        });
        grid.addView(nova, at(284, 272, 80, 80));

        final TextView caption = Ui.text(this, 13, Ui.REGULAR, Ui.TEXT_SECONDARY);
        caption.setText(R.string.cc_caption);
        grid.addView(caption, at(0, 364, 364, 18));

        p.addView(grid, new FrameLayout.LayoutParams(Ui.dp(this, 364), Ui.dp(this, 384)));
        // The round buttons speak through the caption, since they carry no text of their own.
        for (final GlassButton b : new GlassButton[]{settings, google, appsBtn, nova}) {
            b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    b.setHighlighted(has);
                    if (has) caption.setText(b.getContentDescription());
                }
            });
        }
        openOverlay(p, topRight(Ui.dp(this, 396)), inputs);
    }

    /** HDMI and AV inputs, with their connection state, then Live TV. */
    private void showInputs() {
        GlassView p = panel(28);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        TextView title = Ui.text(this, 20, Ui.SEMIBOLD, Ui.WHITE);
        title.setText(R.string.inputs);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.bottomMargin = Ui.dp(this, 12);
        tl.leftMargin = Ui.dp(this, 4);
        col.addView(title, tl);

        View first = null;
        View firstConnected = null;
        for (final SystemActions.Input in : SystemActions.inputs(this)) {
            GlassButton row = new GlassButton(this, GlassButton.ROW, in.hdmi ? Glyph.INPUT : Glyph.TV, in.label,
                    getString(in.connected ? R.string.input_connected : R.string.input_idle));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (SystemActions.openInput(NovaActivity.this, in.id)) closeOverlay();
                    else showToast(getString(R.string.input_failed, in.label));
                }
            });
            col.addView(row, rowParams());
            if (first == null) first = row;
            if (firstConnected == null && in.connected) firstConnected = row;
        }
        if (firstConnected != null) first = firstConnected;
        if (SystemActions.liveTvPackage(this) != null) {
            GlassButton live = new GlassButton(this, GlassButton.ROW, Glyph.TV, getString(R.string.live_tv),
                    getString(R.string.live_tv_sub));
            live.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (SystemActions.openLiveTv(NovaActivity.this)) closeOverlay();
                    else showToast(getString(R.string.not_on_this_tv));
                }
            });
            col.addView(live, rowParams());
            if (first == null) first = live;
        }
        if (first == null) {
            GlassButton row = new GlassButton(this, GlassButton.ROW, Glyph.INPUT,
                    getString(R.string.input_picker), getString(R.string.no_inputs));
            act(row, SystemActions.inputPicker());
            col.addView(row, rowParams());
            first = row;
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        p.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        openOverlay(p, topRight(Ui.dp(this, 360)), first);
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 58));
        lp.bottomMargin = Ui.dp(this, 10);
        return lp;
    }

    /** Long press on a tile: open, move, pin to or unpin from the Top Row, hide, app info. */
    private void showTileOptions(final String pkg) {
        final AppCatalog.App app = apps.get(pkg);
        TileView tile = tiles.get(pkg);
        if (app == null || tile == null) return;
        GlassView p = panel(24);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        TextView title = Ui.text(this, 17, Ui.SEMIBOLD, Ui.WHITE);
        title.setText(app.label);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.bottomMargin = Ui.dp(this, 12);
        tl.leftMargin = Ui.dp(this, 4);
        col.addView(title, tl);

        GlassButton open = new GlassButton(this, GlassButton.ROW, Glyph.PLAY, getString(R.string.open), null);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
                onSelect();
            }
        });
        col.addView(open, menuParams());

        GlassButton move = new GlassButton(this, GlassButton.ROW, Glyph.MOVE, getString(R.string.move), null);
        move.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
                startMove(pkg);
            }
        });
        col.addView(move, menuParams());

        final boolean inDock = layout.dock.contains(pkg);
        GlassButton pin = new GlassButton(this, GlassButton.ROW, Glyph.STAR,
                getString(inDock ? R.string.unpin : R.string.pin),
                !inDock && layout.dockFull() ? getString(R.string.top_row_full) : null);
        pin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (layout.find(pkg) == null) {
                    // The app went away (uninstalled or updated) while this menu was open.
                    closeOverlay();
                    return;
                }
                boolean changed = inDock ? layout.removeFromDock(pkg) : layout.addToDock(pkg);
                closeOverlay();
                if (!changed) {
                    showToast(getString(R.string.top_row_full));
                    return;
                }
                saveLayout();
                int[] at = layout.find(pkg);
                if (at != null) {
                    fSection = at[0];
                    fIndex = at[1];
                    if (fSection == HomeLayout.DOCK) dockMemory = fIndex;
                }
                placeTiles(true);
                updateBoardHeight();
                applyFocus(true);
            }
        });
        if (!inDock && layout.dockFull()) pin.setAvailable(false);
        col.addView(pin, menuParams());

        GlassButton hide = new GlassButton(this, GlassButton.ROW, Glyph.HIDE, getString(R.string.hide), null);
        hide.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
                Set<String> h = hidden();
                h.add(pkg);
                prefs.edit().putStringSet(K_HIDDEN, h).apply();
                showToast(getString(R.string.hidden_toast, app.label));
                loadApps();
            }
        });
        col.addView(hide, menuParams());

        GlassButton info = new GlassButton(this, GlassButton.ROW, Glyph.INFO, getString(R.string.app_info), null);
        act(info, SystemActions.appInfo(pkg));
        col.addView(info, menuParams());

        p.addView(col, new FrameLayout.LayoutParams(-1, -2));

        // Beside the tile, like a tvOS context menu.
        int w = Ui.dp(this, 280);
        int[] loc = new int[2];
        tile.getLocationInWindow(loc);
        int tileRight = loc[0] + Math.round(tile.getWidth() * tile.getScaleX());
        int x = tileRight + Ui.dp(this, 20);
        if (x + w > screenW - Ui.dp(this, 24)) x = loc[0] - Ui.dp(this, 20) - w;
        x = Math.max(Ui.dp(this, 24), x);
        int panelH = Ui.dp(this, 32 + 30 + 5 * 56);
        int y = Math.max(Ui.dp(this, 24), Math.min(loc[1] - Ui.dp(this, 12), screenH - panelH - Ui.dp(this, 24)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.START);
        lp.leftMargin = x;
        lp.topMargin = y;
        openOverlay(p, lp, open);
    }

    private LinearLayout.LayoutParams menuParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 48));
        lp.bottomMargin = Ui.dp(this, 8);
        return lp;
    }

    // --------------------------------------------------------------------------------------- settings

    private File wallpaperDir() {
        File dir = getExternalFilesDir("wallpapers");
        if (dir == null) dir = new File(getFilesDir(), "wallpapers");
        if (!dir.exists() && !dir.mkdirs()) return dir;
        return dir;
    }

    private void section(LinearLayout col, int text) {
        TextView t = Ui.text(this, 13, Ui.MEDIUM, Ui.TEXT_SECONDARY);
        t.setText(text);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, col.getChildCount() == 0 ? 2 : 20);
        lp.bottomMargin = Ui.dp(this, 10);
        lp.leftMargin = Ui.dp(this, 4);
        col.addView(t, lp);
    }

    private LinearLayout chipRow(LinearLayout col) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        col.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
        return row;
    }

    private GlassButton chip(LinearLayout row, CharSequence text, boolean chosen) {
        GlassButton b = new GlassButton(this, GlassButton.CHIP, Glyph.CHECK, text, null);
        b.setChosen(chosen);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
        lp.rightMargin = Ui.dp(this, 10);
        row.addView(b, lp);
        return b;
    }

    /** NovaTV Settings: wallpaper, columns, clock, hidden apps, layout reset, the opt-in Home entry. */
    private void showSettings() {
        GlassView p = panel(30);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        int pad = Ui.dp(this, 6);
        col.setPadding(pad, pad, pad, pad);

        TextView title = Ui.text(this, 24, Ui.SEMIBOLD, Ui.WHITE);
        title.setText(R.string.nova_settings);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));

        // Wallpaper: built-in scenes, then the person's photos, then "Add photo" where the TV has a picker.
        section(col, R.string.wallpaper);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipChildren(false);
        hs.setClipToPadding(false);
        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        swatches.setClipChildren(false);
        swatches.setClipToPadding(false);
        int pv = Ui.dp(this, 8);
        swatches.setPadding(pv, pv, pv, pv);
        hs.addView(swatches);
        col.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        final int sw = Ui.dp(this, 112);
        final int sh = Ui.dp(this, 63);
        View firstFocus = null;
        final List<Swatch> all = new ArrayList<>();
        for (String id : Wallpapers.PRESETS) {
            Swatch s = new Swatch(this, "preset:" + id, Wallpapers.presetName(id));
            s.setThumb(Wallpapers.renderPreset(id, sw / 2, sh / 2));
            all.add(s);
        }
        final File dir = wallpaperDir();
        for (File f : Wallpapers.photos(dir)) all.add(new Swatch(this, "file:" + f.getName(), f.getName()));
        for (final Swatch s : all) {
            s.setChosen(s.id.equals(wallpaperId));
            s.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    for (Swatch o : all) o.setChosen(o == s);
                    loadWallpaper(s.id, true);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sw, sh);
            lp.rightMargin = Ui.dp(this, 14);
            swatches.addView(s, lp);
            if (firstFocus == null || s.id.equals(wallpaperId)) firstFocus = s;
        }
        // Photo thumbnails decode in the background.
        for (final Swatch s : all) {
            if (!s.id.startsWith("file:")) continue;
            final File f = new File(dir, s.id.substring(5));
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    final Bitmap b = Wallpapers.loadPhoto(f, sw, sh);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            s.setThumb(b);
                        }
                    });
                }
            });
        }
        final Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*");
        if (SystemActions.resolves(this, picker)) {
            GlassButton add = new GlassButton(this, GlassButton.CHIP, Glyph.PHOTO, getString(R.string.add_photo), null);
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        startActivityForResult(picker, REQ_PHOTO);
                    } catch (RuntimeException e) {
                        showToast(getString(R.string.not_on_this_tv));
                    }
                }
            });
            swatches.addView(add, new LinearLayout.LayoutParams(-2, sh));
        }
        TextView photoHint = Ui.text(this, 12.5f, Ui.REGULAR, Ui.TEXT_TERTIARY);
        photoHint.setSingleLine(false);
        photoHint.setMaxLines(3);
        photoHint.setText(getString(R.string.photo_folder_hint, dir.getAbsolutePath()));
        col.addView(photoHint, new LinearLayout.LayoutParams(-1, -2));

        // Layout.
        section(col, R.string.layout_section);
        LinearLayout cols = chipRow(col);
        GlassButton five = chip(cols, getString(R.string.per_row, 5), columns == 5);
        GlassButton six = chip(cols, getString(R.string.per_row, 6), columns == 6);
        five.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setColumns(5);
            }
        });
        six.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setColumns(6);
            }
        });

        // Clock.
        section(col, R.string.clock);
        LinearLayout clock = chipRow(col);
        String mode = prefs.getString(K_CLOCK, ClockText.AUTO);
        String[] modes = {ClockText.AUTO, ClockText.H12, ClockText.H24};
        int[] names = {R.string.clock_auto, R.string.clock_12, R.string.clock_24};
        final List<GlassButton> clockChips = new ArrayList<>();
        for (int i = 0; i < modes.length; i++) {
            clockChips.add(chip(clock, getString(names[i]), modes[i].equals(mode)));
        }
        for (int i = 0; i < modes.length; i++) {
            final String m = modes[i];
            final GlassButton b = clockChips.get(i);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.edit().putString(K_CLOCK, m).apply();
                    updateClock();
                    for (GlassButton o : clockChips) o.setChosen(o == b);
                }
            });
        }

        // Apps.
        section(col, R.string.apps_section);
        LinearLayout appRow = chipRow(col);
        int hiddenCount = hidden().size();
        GlassButton unhide = chip(appRow, getString(R.string.show_hidden, hiddenCount), false);
        unhide.setAvailable(hiddenCount > 0);
        unhide.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (hidden().isEmpty()) return;
                prefs.edit().remove(K_HIDDEN).apply();
                closeOverlay();
                loadApps();
                showToast(getString(R.string.hidden_restored));
            }
        });
        GlassButton reset = chip(appRow, getString(R.string.reset_layout), false);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().remove(K_DOCK).remove(K_GRID).remove(K_SEEDED).apply();
                closeOverlay();
                loadApps();
                showToast(getString(R.string.layout_reset_done));
            }
        });

        // Home app: opt-in, off by default.
        section(col, R.string.home_section);
        final GlassButton home = new GlassButton(this, GlassButton.ROW, Glyph.HOME, getString(R.string.offer_home),
                getString(R.string.offer_home_sub));
        home.setTrailing(getString(SystemActions.isHomeOffered(this) ? R.string.on : R.string.off));
        home.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = !SystemActions.isHomeOffered(NovaActivity.this);
                if (SystemActions.setHomeOffered(NovaActivity.this, on)) {
                    home.setTrailing(getString(on ? R.string.on : R.string.off));
                    showToast(getString(on ? R.string.home_offered : R.string.home_withdrawn));
                } else {
                    showToast(getString(R.string.not_on_this_tv));
                }
            }
        });
        col.addView(home, new LinearLayout.LayoutParams(-1, Ui.dp(this, 64)));

        TextView about = Ui.text(this, 12, Ui.REGULAR, Ui.TEXT_TERTIARY);
        about.setSingleLine(false);
        about.setMaxLines(3);
        about.setText(getString(R.string.about, versionName()));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = Ui.dp(this, 18);
        al.leftMargin = Ui.dp(this, 4);
        col.addView(about, al);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        p.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 560), -1, Gravity.END);
        lp.topMargin = Ui.dp(this, 28);
        lp.bottomMargin = Ui.dp(this, 28);
        lp.rightMargin = Ui.dp(this, 40);
        openOverlay(p, lp, firstFocus);
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void setColumns(int n) {
        if (columns == n) {
            closeOverlay();
            return;
        }
        columns = n;
        prefs.edit().putInt(K_COLUMNS, n).apply();
        closeOverlay();
        art.clear();
        for (TileView t : tiles.values()) t.setArt(null);
        loadApps();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PHOTO || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final File out = new File(wallpaperDir(), "photo-" + System.currentTimeMillis() + ".jpg");
        final Context app = getApplicationContext();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final boolean saved = copy(app, uri, out);
                if (!saved && out.exists() && !out.delete()) out.deleteOnExit();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (saved) loadWallpaper("file:" + out.getName(), true);
                        else showToast(getString(R.string.photo_failed));
                    }
                });
            }
        });
    }

    /** Copies a picked photo into the wallpapers folder; at most 40 MB, which no wallpaper needs. */
    private static boolean copy(Context c, Uri uri, File out) {
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             OutputStream os = new FileOutputStream(out)) {
            if (in == null) return false;
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 40L * 1024 * 1024) return false;
                os.write(buf, 0, n);
            }
            return total > 0;
        } catch (Exception e) {
            return false;
        }
    }

    // -------------------------------------------------------------------------------------- wallpaper

    /** Renders or decodes the wallpaper and its frost in the background, then swaps both in. */
    private void loadWallpaper(final String id, final boolean crossfade) {
        final int gen = ++wallpaperGeneration;
        final int w = Math.max(2, getResources().getDisplayMetrics().widthPixels);
        final int h = Math.max(2, getResources().getDisplayMetrics().heightPixels);
        final File dir = wallpaperDir();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                String used = id;
                if (id.startsWith("file:")) {
                    b = Wallpapers.loadPhoto(new File(dir, id.substring(5)), w, h);
                    if (b != null) Wallpapers.bakeScrim(b, true);
                }
                if (b == null) {
                    String preset = id.startsWith("preset:") ? id.substring(7) : Wallpapers.DEFAULT;
                    if (!Wallpapers.PRESETS.contains(preset)) preset = Wallpapers.DEFAULT;
                    used = "preset:" + preset;
                    b = Wallpapers.renderPreset(preset, w / 2, h / 2);
                    Wallpapers.bakeScrim(b, false);
                }
                final Bitmap f = Wallpapers.frost(b);
                final Bitmap wall = b;
                final String usedId = used;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != wallpaperGeneration || isDestroyed()) return;
                        wallpaperId = usedId;
                        prefs.edit().putString(K_WALLPAPER, usedId).apply();
                        backdrop.setBitmap(wall, crossfade);
                        frost = f;
                        GlassView.setFrost(f, screenW > 0 ? screenW : w, screenH > 0 ? screenH : h);
                        // The wallpaper covers the window: skip the theme's background fill on every frame.
                        getWindow().setBackgroundDrawable(null);
                    }
                });
            }
        });
    }

    // ---------------------------------------------------------------------------------------- clock

    private void updateClock() {
        if (timeText == null) return;
        Locale locale = Locale.getDefault();
        String mode = prefs.getString(K_CLOCK, ClockText.AUTO);
        String timePattern = DateFormat.getBestDateTimePattern(locale,
                ClockText.timeSkeleton(mode, DateFormat.is24HourFormat(this)));
        String datePattern = DateFormat.getBestDateTimePattern(locale, ClockText.DATE_SKELETON);
        Date now = new Date();
        timeText.setText(new SimpleDateFormat(timePattern, locale).format(now));
        dateText.setText(new SimpleDateFormat(datePattern, locale).format(now));
    }

    // ---------------------------------------------------------------------------------------- toast

    /** A short message in a glass pill at the bottom of the screen. */
    private void showToast(CharSequence text) {
        dismissToast();
        GlassView pill = new GlassView(this, 999);
        pill.setTint(0x40FFFFFF);
        TextView t = Ui.text(this, 15, Ui.MEDIUM, Ui.WHITE);
        t.setText(text);
        int ph = Ui.dp(this, 22);
        t.setPadding(ph, 0, ph, 0);
        pill.addView(t, new FrameLayout.LayoutParams(-2, -1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, Ui.dp(this, 46),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Ui.dp(this, 36);
        pill.setAlpha(0f);
        pill.setTranslationY(Ui.dp(this, 10));
        pill.setElevation(Ui.dp(this, 20));
        root.addView(pill, lp);
        pill.animate().alpha(1f).translationY(0).setDuration(180).start();
        toast = pill;
        main.removeCallbacks(hideToast);
        main.postDelayed(hideToast, moveMode ? 4000 : 2600);
    }

    private void dismissToast() {
        main.removeCallbacks(hideToast);
        final View t = toast;
        toast = null;
        if (t == null) return;
        t.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() {
            @Override
            public void run() {
                ViewGroup parent = (ViewGroup) t.getParent();
                if (parent != null) parent.removeView(t);
            }
        }).start();
    }
}
