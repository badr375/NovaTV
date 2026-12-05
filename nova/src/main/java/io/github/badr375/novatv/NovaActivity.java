package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.Network;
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
import android.widget.FrameLayout;
import android.widget.ImageView;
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
 * NovaTV's Home Screen. Fixed at the top: the clock and status buttons. Below, a board that scrolls: Top Shelf, the
 * Top Row and the app grid. D-pad focus on the board is computed here (GridNav), not by Android's focus search, so it
 * is always predictable; panels (Control Center, Inputs, menus, alerts, Settings) use Android focus. Nothing polls:
 * the clock follows ACTION_TIME_TICK and the network glyph a network callback, only while the screen is visible.
 */
public final class NovaActivity extends Activity implements SettingsSheet.Host {
    private static final String PREFS = "nova";
    private static final String K_DOCK = "dock";
    private static final String K_GRID = "grid";
    private static final String K_SEEDED = "seeded";
    private static final String K_HIDDEN = "hidden";
    private static final String K_ART = "art.";
    private static final int REQ_PHOTO = 7;
    private static final int REQ_ART = 8;
    private static final long LONG_PRESS_MS = 550;
    private static final long REPEAT_MS = 85;

    private static final int OV_CONTROL = 1;
    private static final int OV_INPUTS = 2;
    private static final int OV_MENU = 3;
    private static final int OV_SHEET = 4;
    private static final int OV_ALERT = 5;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Look look = Look.get();
    private ExecutorService worker;
    private SharedPreferences prefs;

    private FrameLayout root;
    private Backdrop backdrop;
    private HomeBoard board;
    private TopShelf topShelf;
    private GlassView dockGlass;
    private TextView dockHint;
    private TextView heroTitle;
    private TextView focusLabel;
    private LinearLayout clockGroup;
    private TextView timeText;
    private TextView dateText;
    private ImageView netIcon;
    private Glyph netGlyph;
    private LinearLayout buttonsGroup;
    private final Control[] statusButtons = new Control[2];

    private final Map<String, AppCatalog.App> apps = new HashMap<>();
    private final Map<String, TileView> tiles = new HashMap<>();
    private final Map<String, TextView> names = new HashMap<>();
    private final Map<String, Bitmap> art = new HashMap<>();
    private final Map<String, Bitmap> ambient = new HashMap<>();
    private HomeLayout layout;
    private int loadGeneration;
    private int artGeneration;
    private int artWidth;

    // Geometry, in pixels.
    private int screenW;
    private int screenH;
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
    private float tileRadius;

    private int fSection = HomeLayout.DOCK;
    private int fIndex;
    private int dockMemory;
    private int lastColumns;
    private ValueAnimator scrollAnim;

    private final List<Overlay> overlays = new ArrayList<>();
    private SettingsSheet sheet;
    private boolean moveMode;
    private List<String> moveDockBefore;
    private List<String> moveGridBefore;
    private String artPkg;

    private boolean centerDown;
    private boolean longPressFired;
    private boolean swallowCenterUp;
    private long lastMoveAt;
    private boolean homeMode;
    private View toast;
    private Bitmap wallpaper;
    private Bitmap frost;
    private int frostBlur = -1;
    private int wallpaperGeneration;
    private ConnectivityManager.NetworkCallback netCallback;

    /** A panel on screen, with its dimming layer and the view to give focus back to when it closes. */
    private static final class Overlay {
        final View panel;
        final View scrim;
        final View restore;
        final int kind;

        Overlay(View panel, View scrim, View restore, int kind) {
            this.panel = panel;
            this.scrim = scrim;
            this.restore = restore;
            this.kind = kind;
        }
    }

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
    private final Runnable rebuildFrost = new Runnable() {
        @Override
        public void run() {
            buildFrost();
        }
    };
    private final Runnable rebuildArt = new Runnable() {
        @Override
        public void run() {
            refreshArt();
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
            if (data != null && data.getSchemeSpecificPart() != null) {
                art.remove(data.getSchemeSpecificPart());
                ambient.remove(data.getSchemeSpecificPart());
            }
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
        look.load(prefs);
        applyMaterial();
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
        loadWallpaper(false);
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
        updateNetwork();
        watchNetwork(true);
    }

    @Override
    protected void onPause() {
        try {
            unregisterReceiver(clockReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        watchNetwork(false);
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
            while (!overlays.isEmpty()) popOverlay(false);
            if (layout != null) {
                int[] p = GridNav.initial(layout.dock.size(), layout.grid.size());
                setFocus(p[0], p[1], true, -1);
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

    private void watchNetwork(boolean on) {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        try {
            if (on && netCallback == null) {
                netCallback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                updateNetwork();
                            }
                        });
                    }

                    @Override
                    public void onLost(Network network) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                updateNetwork();
                            }
                        });
                    }
                };
                cm.registerDefaultNetworkCallback(netCallback);
            } else if (!on && netCallback != null) {
                cm.unregisterNetworkCallback(netCallback);
                netCallback = null;
            }
        } catch (RuntimeException e) {
            netCallback = null;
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

        topShelf = new TopShelf(this);
        heroTitle = Ui.text(this, Ui.Style.TITLE1, look.label());
        dockGlass = new GlassView(this, 24);
        dockHint = Ui.text(this, Ui.Style.CALLOUT, look.label2());
        dockHint.setGravity(Gravity.CENTER);
        dockHint.setText(R.string.dock_empty);
        focusLabel = Ui.text(this, Ui.Style.CALLOUT, look.label());
        focusLabel.setGravity(Gravity.CENTER);
        focusLabel.setAlpha(0f);
        // Board order: Top Shelf at the back, then text and tray; tiles are added later, on top.
        board.place(topShelf, 0, 0, 1, 1);
        board.place(heroTitle, 0, 0, 1, 1);
        board.place(dockGlass, 0, 0, 1, 1);
        board.place(dockHint, 0, 0, 1, 1);
        board.place(focusLabel, 0, 0, 1, 1);

        clockGroup = new LinearLayout(this);
        clockGroup.setOrientation(LinearLayout.HORIZONTAL);
        clockGroup.setGravity(Gravity.CENTER_VERTICAL);
        dateText = Ui.text(this, Ui.Style.BODY, look.label2());
        timeText = Ui.text(this, Ui.Style.TITLE3, look.label());
        // Tabular digits: the time does not shift sideways as it changes.
        timeText.setFontFeatureSettings("tnum");
        netGlyph = new Glyph(Glyph.WIFI, look.label2());
        netIcon = new ImageView(this);
        netIcon.setImageDrawable(netGlyph);
        clockGroup.addView(dateText, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.leftMargin = Ui.dp(this, 12);
        clockGroup.addView(timeText, tlp);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(Ui.dp(this, 17), Ui.dp(this, 17));
        nlp.leftMargin = Ui.dp(this, 12);
        clockGroup.addView(netIcon, nlp);
        root.addView(clockGroup, new FrameLayout.LayoutParams(-2, Ui.dp(this, 40)));

        buttonsGroup = new LinearLayout(this);
        buttonsGroup.setOrientation(LinearLayout.HORIZONTAL);
        buttonsGroup.setGravity(Gravity.CENTER_VERTICAL);
        buttonsGroup.setClipChildren(false);
        buttonsGroup.setClipToPadding(false);
        statusButtons[0] = new Control(this, Control.ROUND_GLASS, Glyph.INPUT, getString(R.string.inputs), null);
        statusButtons[1] = new Control(this, Control.ROUND_GLASS, Glyph.CONTROL,
                getString(R.string.control_center), null);
        for (int i = 0; i < statusButtons.length; i++) {
            statusButtons[i].setFocusable(false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
            if (i > 0) lp.leftMargin = Ui.dp(this, 10);
            buttonsGroup.addView(statusButtons[i], lp);
        }
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, Ui.dp(this, 40), Gravity.TOP | Gravity.END);
        blp.topMargin = Ui.dp(this, LookMath.SAFE_TOP);
        blp.rightMargin = Ui.dp(this, LookMath.SAFE_SIDE);
        root.addView(buttonsGroup, blp);
        applyClockLook();
    }

    /** Clock placement, content and weight; colours of the fixed text. */
    private void applyClockLook() {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) clockGroup.getLayoutParams();
        lp.topMargin = Ui.dp(this, LookMath.SAFE_TOP);
        boolean left = "left".equals(look.clockPlace);
        lp.gravity = Gravity.TOP | (left ? Gravity.START : Gravity.END);
        lp.leftMargin = left ? Ui.dp(this, LookMath.SAFE_SIDE) : 0;
        lp.rightMargin = left ? 0 : Ui.dp(this, LookMath.SAFE_SIDE + 40 + 10 + 40 + 20);
        clockGroup.setLayoutParams(lp);
        clockGroup.setVisibility("off".equals(look.clockShow) ? View.GONE : View.VISIBLE);
        dateText.setVisibility("timedate".equals(look.clockShow) ? View.VISIBLE : View.GONE);
        int weight = "regular".equals(look.clockWeight) ? Ui.REGULAR
                : "semibold".equals(look.clockWeight) ? Ui.SEMIBOLD : Ui.MEDIUM;
        Ui.weight(timeText, weight, Ui.Style.TITLE3.dp);
        timeText.setTextColor(look.label());
        dateText.setTextColor(look.label2());
        netGlyph.setColor(look.label2());
        heroTitle.setTextColor(look.label());
        focusLabel.setTextColor(look.label());
        dockHint.setTextColor(look.label2());
        for (TextView t : new TextView[]{timeText, dateText, heroTitle, focusLabel, dockHint}) Ui.wallText(t, look.light);
        for (TextView t : names.values()) {
            t.setTextColor(look.label());
            Ui.wallText(t, look.light);
        }
        for (Control b : statusButtons) b.applyColors();
        updateClock();
    }

    private void applyMaterial() {
        Glass.setMaterial(look.light, LookMath.glassTone(look.transparency, look.light), look.edges);
    }

    /** Recomputes the geometry and places every view. Cheap; called on resize, settings and app changes. */
    private void relayout() {
        if (screenW <= 0 || screenH <= 0) return;
        float d = Ui.density(this);
        float[] g = LookMath.grid(screenW / d, look.columns, look.tileSize, look.spacing, look.classic());
        side = Math.round(g[0] * d);
        tileW = Math.round(g[1] * d);
        tileH = Math.round(g[2] * d);
        gap = Math.round(g[3] * d);
        tileRadius = LookMath.tileRadius(g[2], look.radius) * d;
        statusH = Ui.dp(this, LookMath.SAFE_TOP + 40 + 16);
        heroH = look.topShelf ? Math.round(screenH * 0.47f) : statusH;
        dockPad = Ui.dp(this, 14);
        dockH = tileH + 2 * dockPad;
        gridTop = heroH + dockH + Ui.dp(this, 30);
        labelH = Ui.dp(this, 24);
        rowPitch = tileH + labelH + Ui.dp(this, 22);
        int gridW = screenW - 2 * side;

        board.place(topShelf, 0, 0, screenW, heroH + dockH / 2);
        topShelf.setVisibility(look.topShelf ? View.VISIBLE : View.GONE);
        topShelf.setStrength(look.light ? 0.55f : 0.9f);
        board.place(heroTitle, side, heroH - Ui.dp(this, 74), gridW, Ui.dp(this, 50));
        heroTitle.setVisibility(look.topShelf ? View.VISIBLE : View.GONE);
        board.place(dockGlass, side - dockPad, heroH, gridW + 2 * dockPad, dockH);
        dockGlass.setRadius(LookMath.concentric(tileRadius, dockPad));
        dockGlass.setVisibility("none".equals(look.dock) ? View.INVISIBLE : View.VISIBLE);
        dockGlass.setAlpha("clear".equals(look.dock) ? 0.55f : 1f);
        board.place(dockHint, side, heroH, gridW, dockH);
        board.place(focusLabel, 0, 0, tileW + gap, labelH);
        if (layout != null) {
            placeTiles(false);
            updateBoardHeight();
            int w = Math.round(tileW * 1.14f);
            if (w != artWidth) {
                main.removeCallbacks(rebuildArt);
                main.postDelayed(rebuildArt, 350);
            }
            applyFocus(false, -1);
        }
        Glass.setFrost(frost, screenW, screenH);
    }

    private void updateBoardHeight() {
        int rows = (layout.grid.size() + look.columns - 1) / look.columns;
        board.setBoardHeight(gridTop + rows * rowPitch + Ui.dp(this, 48));
    }

    private int tileX(int index) {
        return side + index * (tileW + gap);
    }

    private int tileY(int section, int index) {
        return section == HomeLayout.DOCK ? heroH + dockPad : gridTop + (index / look.columns) * rowPitch;
    }

    /** Puts every tile (and its name) where the layout says, optionally sliding moved tiles from their old spot. */
    private void placeTiles(boolean animate) {
        Map<String, int[]> before = new HashMap<>();
        if (animate) {
            for (TileView t : tiles.values()) before.put(t.pkg, new int[]{t.getLeft(), t.getTop()});
        }
        boolean always = "always".equals(look.names);
        for (int s = HomeLayout.DOCK; s <= HomeLayout.GRID; s++) {
            List<String> list = layout.section(s);
            for (int i = 0; i < list.size(); i++) {
                String pkg = list.get(i);
                TileView t = tiles.get(pkg);
                if (t == null) continue;
                int x = tileX(s == HomeLayout.DOCK ? i : i % look.columns), y = tileY(s, i);
                board.place(t, x, y, tileW, tileH);
                t.setRadius(tileRadius);
                TextView name = names.get(pkg);
                if (always && s == HomeLayout.GRID) {
                    if (name == null) {
                        name = Ui.text(this, Ui.Style.CAPTION, look.label());
                        name.setGravity(Gravity.CENTER);
                        AppCatalog.App app = apps.get(pkg);
                        name.setText(app != null ? app.label : pkg);
                        Ui.wallText(name, look.light);
                        names.put(pkg, name);
                    }
                    board.place(name, x - gap / 2, y + tileH + Ui.dp(this, 8), tileW + gap, labelH);
                    name.setVisibility(View.VISIBLE);
                } else if (name != null) {
                    name.setVisibility(View.GONE);
                }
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
            t.animate().translationX(0).translationY(0).setDuration(look.ms(260))
                    .setInterpolator(Look.SHEET).start();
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
        lastColumns = look.columns;
        layout = HomeLayout.merge(installed, HomeLayout.split(prefs.getString(K_DOCK, "")),
                HomeLayout.split(prefs.getString(K_GRID, "")), hidden(), look.columns, first);
        saveLayout();

        Set<String> keep = new HashSet<>(layout.dock);
        keep.addAll(layout.grid);
        for (String pkg : new ArrayList<>(tiles.keySet())) {
            if (!keep.contains(pkg)) {
                board.removeView(tiles.remove(pkg));
                TextView n = names.remove(pkg);
                if (n != null) board.removeView(n);
                art.remove(pkg);
                ambient.remove(pkg);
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

    private File artworkDir() {
        File dir = getExternalFilesDir("artwork");
        if (dir == null) dir = new File(getFilesDir(), "artwork");
        if (!dir.exists() && !dir.mkdirs()) return dir;
        return dir;
    }

    private String artMode(String pkg) {
        return prefs.getString(K_ART + pkg, AppCatalog.ART_AUTO);
    }

    /** Builds missing tile artwork and Top Shelf images in the background, Top Row first, one app at a time. */
    private void refreshArt() {
        if (layout == null || tileW <= 0) return;
        final int gen = ++artGeneration;
        // A little larger than the tile, so it stays sharp at focus scale; tall enough for the 5:3 shape.
        final int w = Math.round(tileW * 1.14f);
        final int h = Math.round(w * 0.6f);
        artWidth = w;
        List<String> order = new ArrayList<>(layout.dock);
        order.addAll(layout.grid);
        final Context app = getApplicationContext();
        final File dir = artworkDir();
        for (String pkg : order) {
            Bitmap existing = art.get(pkg);
            if (existing != null && existing.getWidth() == w) continue;
            final AppCatalog.App a = apps.get(pkg);
            if (a == null) continue;
            final String mode = artMode(pkg);
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    if (gen != artGeneration) return;
                    Bitmap b;
                    Bitmap amb;
                    try {
                        b = AppCatalog.art(app, a, w, h, mode, dir);
                        amb = AppCatalog.ambient(b);
                    } catch (RuntimeException | OutOfMemoryError e) {
                        b = null;
                        amb = null;
                    }
                    final Bitmap result = b;
                    final Bitmap shelf = amb;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (gen != artGeneration || result == null) return;
                            art.put(a.pkg, result);
                            if (shelf != null) ambient.put(a.pkg, shelf);
                            TileView t = tiles.get(a.pkg);
                            if (t != null) t.setArt(result);
                            if (a.pkg.equals(focusedPkg()) && fSection == HomeLayout.DOCK) topShelf.show(shelf);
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

    private void setFocus(int section, int index, boolean animate, int direction) {
        if (section == HomeLayout.DOCK) dockMemory = index;
        fSection = section;
        fIndex = index;
        applyFocus(animate, direction);
    }

    /** Shows focus on one tile or button, updates Top Shelf and the name, and scrolls. */
    private void applyFocus(boolean animate, int direction) {
        if (layout == null) return;
        String pkg = focusedPkg();
        for (TileView t : tiles.values()) {
            boolean on = t.pkg.equals(pkg);
            t.setFocusedTile(on, animate, direction);
            if (moveMode && !on) t.setWiggle(false);
        }
        for (int i = 0; i < statusButtons.length; i++) {
            statusButtons[i].setHighlighted(fSection == GridNav.STATUS && fIndex == i);
        }
        AppCatalog.App app = pkg != null ? apps.get(pkg) : null;
        boolean inGrid = fSection == HomeLayout.GRID;
        boolean inDock = fSection == HomeLayout.DOCK;
        if (inDock && app != null) {
            heroTitle.setText(moveMode ? getString(R.string.move_hint) : app.label);
            topShelf.show(ambient.get(pkg));
        }
        if (layout.dock.isEmpty()) heroTitle.setText(R.string.app_name);
        long fade = look.ms(220);
        heroTitle.animate().alpha(inGrid ? 0f : 1f).setDuration(fade).setInterpolator(Look.EASE_OUT).start();

        // The name under the focused tile: grid tiles always, Top Row tiles when Top Shelf is off.
        boolean showName = "focus".equals(look.names) && app != null && (inGrid || (inDock && !look.topShelf));
        focusLabel.animate().cancel();
        if (showName || (moveMode && app != null && inGrid)) {
            focusLabel.setText(moveMode ? getString(R.string.move_hint) : app.label);
            int col = inDock ? fIndex : fIndex % look.columns;
            int x = tileX(col) - gap / 2;
            int y = tileY(fSection, fIndex) + tileH + Math.round(tileH * (look.focusScale() - 1f) / 2f)
                    + Ui.dp(this, 8);
            // Moved by translation, not layout: no layout pass on each key press.
            focusLabel.setTranslationX(x);
            focusLabel.setTranslationY(y);
            focusLabel.setAlpha(0f);
            focusLabel.animate().alpha(1f).setStartDelay(look.ms(70)).setDuration(look.ms(180))
                    .setInterpolator(Look.EASE_OUT).start();
        } else {
            focusLabel.setAlpha(0f);
        }
        scrollTo(targetScroll(), animate);
    }

    /** Board scroll for the focus: none for the Top Row; for the grid, Top Row under the clock and the row in view. */
    private float targetScroll() {
        if (fSection != HomeLayout.GRID) return 0f;
        int base = -(heroH - statusH);
        int row = fIndex / look.columns;
        int rowBottom = gridTop + row * rowPitch + tileH + labelH + base;
        int visibleBottom = screenH - Ui.dp(this, LookMath.SAFE_TOP);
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
        scrollAnim.setDuration(look.ms(420));
        scrollAnim.setInterpolator(Look.SHEET);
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
        if (!overlays.isEmpty()) {
            if (isBack(code)) {
                if (up) onOverlayBack();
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
            int[] p = layout.move(fSection, fIndex, dir, look.columns);
            if (p[0] == fSection && p[1] == fIndex) return;
            fSection = p[0];
            fIndex = p[1];
            placeTiles(true);
            updateBoardHeight();
            applyFocus(true, -1);
            return;
        }
        int[] p = GridNav.move(fSection, fIndex, dir, layout.dock.size(), layout.grid.size(), look.columns,
                statusButtons.length, dockMemory);
        if (p[0] != fSection || p[1] != fIndex) setFocus(p[0], p[1], true, dir);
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
        if (moveMode || !overlays.isEmpty()) return;
        if (fSection == GridNav.STATUS) {
            onSelect();
            return;
        }
        String pkg = focusedPkg();
        if (pkg != null) showTileMenu(pkg, false);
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
                setFocus(p[0], index, true, GridNav.UP);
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
        applyFocus(true, -1);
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
        applyFocus(true, -1);
        dismissToast();
    }

    // -------------------------------------------------------------------------------------- overlays

    /**
     * Shows a panel above everything else, over a dimming layer, and focuses {@code first}. It grows out of the point
     * (pivotX, pivotY) in window pixels, the control that opened it, as Apple's menus "pop" from their source.
     */
    private void pushOverlay(View panel, FrameLayout.LayoutParams lp, View first, int kind, float pivotX,
                             float pivotY) {
        View focused = getCurrentFocus();
        View scrim = new View(this);
        scrim.setBackgroundColor(look.scrim(kind == OV_ALERT));
        scrim.setAlpha(0f);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        scrim.animate().alpha(1f).setDuration(look.ms(200)).start();
        root.addView(panel, lp);
        overlays.add(new Overlay(panel, scrim, focused, kind));
        panel.setAlpha(0f);
        if (kind == OV_SHEET) {
            panel.setTranslationX(Ui.dp(this, 48));
            panel.animate().alpha(1f).translationX(0).setDuration(look.ms(340)).setInterpolator(Look.SHEET).start();
        } else {
            float start = kind == OV_ALERT ? 1.08f : 0.9f;
            panel.setScaleX(start);
            panel.setScaleY(start);
            if (pivotX >= 0) {
                panel.setPivotX(pivotX - lp.leftMargin);
                panel.setPivotY(pivotY - lp.topMargin);
            }
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(look.ms(kind == OV_ALERT ? 220 : 300))
                    .setInterpolator(Look.SHEET).start();
        }
        if (first != null) first.requestFocus();
    }

    private void popOverlay(boolean animate) {
        if (overlays.isEmpty()) return;
        final Overlay o = overlays.remove(overlays.size() - 1);
        View f = o.panel.findFocus();
        if (f != null) f.clearFocus();
        if (o.kind == OV_SHEET) sheet = null;
        if (animate) {
            Exit.out(o.panel, o.kind == OV_SHEET, look, new Runnable() {
                @Override
                public void run() {
                    root.removeView(o.panel);
                }
            });
            o.scrim.animate().alpha(0f).setDuration(look.ms(160)).withEndAction(new Runnable() {
                @Override
                public void run() {
                    root.removeView(o.scrim);
                }
            }).start();
        } else {
            root.removeView(o.panel);
            root.removeView(o.scrim);
        }
        if (o.restore != null && o.restore.isAttachedToWindow()) o.restore.requestFocus();
    }

    private Overlay top() {
        return overlays.isEmpty() ? null : overlays.get(overlays.size() - 1);
    }

    private void onOverlayBack() {
        Overlay o = top();
        if (o == null) return;
        if (o.kind == OV_SHEET && sheet != null && sheet.back()) return;
        popOverlay(true);
    }

    /** Closes every panel; used before opening an app or another screen. */
    private void closeAll() {
        while (!overlays.isEmpty()) popOverlay(true);
    }

    private GlassView panel(float radiusDp, float padDp) {
        GlassView g = new GlassView(this, radiusDp);
        int pad = Ui.dp(this, padDp);
        g.setPadding(pad, pad, pad, pad);
        g.setElevation(Ui.dp(this, 24));
        return g;
    }

    private FrameLayout.LayoutParams at(float x, float y, float w, float h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, w), Ui.dp(this, h));
        lp.leftMargin = Ui.dp(this, x);
        lp.topMargin = Ui.dp(this, y);
        return lp;
    }

    /** Opens a system screen from a panel; panels close when it opens, and a missing screen is explained. */
    private void act(Control b, final Intent intent) {
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (intent != null && SystemActions.start(NovaActivity.this, new Intent(intent))) {
                    closeAll();
                } else {
                    showToast(getString(R.string.not_on_this_tv));
                }
            }
        });
    }

    private float[] center(View v) {
        int[] loc = new int[2];
        v.getLocationInWindow(loc);
        return new float[]{loc[0] + v.getWidth() * v.getScaleX() / 2f, loc[1] + v.getHeight() * v.getScaleY() / 2f};
    }

    /**
     * Control Center, after tvOS 26's: one glass panel at the top right. A large Inputs platter, then Network,
     * Bluetooth, Picture and Sound, then round shortcuts. Only what this TV offers appears (HIG: hide, don't dim).
     */
    private void showControlCenter() {
        final GlassView p = panel(34, 14);
        FrameLayout grid = new FrameLayout(this);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        float unit = 168, g = 12;

        Control inputs = new Control(this, Control.TILE, Glyph.INPUT, getString(R.string.inputs),
                getString(R.string.inputs_sub));
        inputs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showInputs();
            }
        });
        grid.addView(inputs, at(0, 0, unit, unit));

        List<Control> pills = new ArrayList<>();
        int net = SystemActions.network(this);
        int netIconKind = net == 2 ? Glyph.ETHERNET : net == 0 ? Glyph.OFFLINE : Glyph.WIFI;
        int netState = net == 1 ? R.string.net_wifi : net == 2 ? R.string.net_ethernet
                : net == 3 ? R.string.net_connected : R.string.net_offline;
        addPill(pills, netIconKind, getString(R.string.network), getString(netState), SystemActions.wifi());
        addPill(pills, Glyph.BLUETOOTH, getString(R.string.bluetooth), getString(R.string.bluetooth_sub),
                SystemActions.bluetooth());
        addPill(pills, Glyph.DISPLAY, getString(R.string.picture), null, SystemActions.display());
        addPill(pills, Glyph.SOUND, getString(R.string.sound), null, SystemActions.sound());
        float[][] slots = {{unit + g, 0, unit, (unit - g) / 2}, {unit + g, (unit + g) / 2, unit, (unit - g) / 2},
                {0, unit + g, unit, 62}, {unit + g, unit + g, unit, 62}};
        float y = unit + g;
        for (int i = 0; i < pills.size() && i < slots.length; i++) {
            float[] s = slots[i];
            grid.addView(pills.get(i), at(s[0], s[1], s[2], s[3]));
            if (i >= 2) y = unit + g + 62 + g;
        }

        List<Control> rounds = new ArrayList<>();
        addRound(rounds, Glyph.SETTINGS, getString(R.string.tv_settings), SystemActions.settings());
        addRound(rounds, Glyph.HOME, getString(R.string.google_tv), SystemActions.stockHome(this));
        addRound(rounds, Glyph.APPS, getString(R.string.manage_apps), SystemActions.apps());
        Control nova = new Control(this, Control.ROUND, Glyph.PALETTE, getString(R.string.nova_settings), null);
        nova.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                popOverlay(false);
                showSettings();
            }
        });
        rounds.add(nova);
        float width = 2 * unit + g;
        float size = 66;
        float space = rounds.size() > 1 ? (width - rounds.size() * size) / (rounds.size() - 1) : 0;
        final TextView caption = Ui.text(this, Ui.Style.CAPTION, look.label2());
        caption.setGravity(Gravity.CENTER);
        for (int i = 0; i < rounds.size(); i++) {
            final Control b = rounds.get(i);
            grid.addView(b, at(i * (size + space), y, size, size));
            b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    b.setHighlighted(has);
                    if (has) caption.setText(b.getContentDescription());
                }
            });
        }
        caption.setText(rounds.get(0).getContentDescription());
        grid.addView(caption, at(0, y + size + 10, width, 18));
        p.addView(grid, new FrameLayout.LayoutParams(Ui.dp(this, width), Ui.dp(this, y + size + 30)));

        int w = Ui.dp(this, width + 28);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.START);
        lp.topMargin = Ui.dp(this, LookMath.SAFE_TOP + 40 + 14);
        lp.leftMargin = screenW - Ui.dp(this, LookMath.SAFE_SIDE) - w;
        float[] from = center(statusButtons[1]);
        pushOverlay(p, lp, inputs, OV_CONTROL, from[0], from[1]);
    }

    private void addPill(List<Control> into, int icon, String title, String subtitle, Intent intent) {
        if (intent == null || !SystemActions.resolves(this, intent)) return;
        Control c = new Control(this, Control.PILL, icon, title, subtitle);
        act(c, intent);
        into.add(c);
    }

    private void addRound(List<Control> into, int icon, String title, Intent intent) {
        if (intent == null || !SystemActions.resolves(this, intent)) return;
        Control c = new Control(this, Control.ROUND, icon, title, null);
        act(c, intent);
        into.add(c);
    }

    /** HDMI and AV inputs with their connection state, then Live TV. */
    private void showInputs() {
        final GlassView p = panel(30, 12);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        TextView title = Ui.text(this, Ui.Style.HEADLINE, look.label());
        title.setText(R.string.inputs);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = Ui.dp(this, 6);
        tl.bottomMargin = Ui.dp(this, 12);
        tl.leftMargin = Ui.dp(this, 16);
        col.addView(title, tl);

        View first = null;
        View firstConnected = null;
        for (final SystemActions.Input in : SystemActions.inputs(this)) {
            Control row = new Control(this, Control.ROW, in.hdmi ? Glyph.INPUT : Glyph.TV, in.label,
                    getString(in.connected ? R.string.input_connected : R.string.input_idle));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (SystemActions.openInput(NovaActivity.this, in.id)) closeAll();
                    else showToast(getString(R.string.input_failed, in.label));
                }
            });
            col.addView(row, rowParams(60));
            if (first == null) first = row;
            if (firstConnected == null && in.connected) firstConnected = row;
        }
        if (firstConnected != null) first = firstConnected;
        if (SystemActions.liveTvPackage(this) != null) {
            Control live = new Control(this, Control.ROW, Glyph.TV, getString(R.string.live_tv),
                    getString(R.string.live_tv_sub));
            live.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (SystemActions.openLiveTv(NovaActivity.this)) closeAll();
                    else showToast(getString(R.string.not_on_this_tv));
                }
            });
            col.addView(live, rowParams(60));
            if (first == null) first = live;
        }
        if (first == null) {
            Control row = new Control(this, Control.ROW, Glyph.INPUT, getString(R.string.input_picker),
                    getString(R.string.no_inputs));
            act(row, SystemActions.inputPicker());
            col.addView(row, rowParams(60));
            first = row;
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        p.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        int w = Ui.dp(this, 360);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.START);
        lp.topMargin = Ui.dp(this, LookMath.SAFE_TOP + 40 + 14);
        lp.leftMargin = screenW - Ui.dp(this, LookMath.SAFE_SIDE) - w;
        float[] from = center(statusButtons[0]);
        pushOverlay(p, lp, first, OV_INPUTS, from[0], from[1]);
    }

    private LinearLayout.LayoutParams rowParams(float heightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, heightDp));
        lp.bottomMargin = Ui.dp(this, 6);
        return lp;
    }

    /**
     * The context menu of a tile, beside it: Open, Move, Top Row, Artwork, App Info, Hide. Unavailable items are
     * hidden, not dimmed (HIG). {@code artwork} shows the one-level Artwork submenu instead.
     */
    private void showTileMenu(final String pkg, boolean artwork) {
        final AppCatalog.App app = apps.get(pkg);
        TileView tile = tiles.get(pkg);
        if (app == null || tile == null) return;
        final GlassView p = panel(24, 8);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        View first;
        if (artwork) {
            first = artworkItems(col, pkg);
        } else {
            Control open = menuItem(col, R.string.open, Glyph.PLAY);
            open.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeAll();
                    onSelect();
                }
            });
            first = open;
            Control move = menuItem(col, R.string.move, Glyph.MOVE);
            move.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeAll();
                    startMove(pkg);
                }
            });
            final boolean inDock = layout.dock.contains(pkg);
            if (inDock || !layout.dockFull()) {
                Control pin = menuItem(col, inDock ? R.string.unpin : R.string.pin, Glyph.STAR);
                pin.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        closeAll();
                        if (layout.find(pkg) == null) return;
                        boolean changed = inDock ? layout.removeFromDock(pkg) : layout.addToDock(pkg);
                        if (!changed) return;
                        saveLayout();
                        int[] at = layout.find(pkg);
                        if (at != null) {
                            fSection = at[0];
                            fIndex = at[1];
                            if (fSection == HomeLayout.DOCK) dockMemory = fIndex;
                        }
                        placeTiles(true);
                        updateBoardHeight();
                        applyFocus(true, -1);
                    }
                });
            }
            Control art = menuItem(col, R.string.artwork, Glyph.PHOTO);
            art.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    popOverlay(false);
                    showTileMenu(pkg, true);
                }
            });
            Intent info = SystemActions.appInfo(pkg);
            if (SystemActions.resolves(this, info)) {
                Control infoRow = menuItem(col, R.string.app_info, Glyph.INFO);
                act(infoRow, info);
            }
            Control hide = menuItem(col, R.string.hide, Glyph.HIDE);
            hide.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeAll();
                    Set<String> h = hidden();
                    h.add(pkg);
                    prefs.edit().putStringSet(K_HIDDEN, h).apply();
                    showToast(getString(R.string.hidden_toast, app.label));
                    loadApps();
                }
            });
        }
        p.addView(col, new FrameLayout.LayoutParams(-1, -2));

        int w = Ui.dp(this, 270);
        int[] loc = new int[2];
        tile.getLocationInWindow(loc);
        float scale = tile.getScaleX();
        int tileRight = loc[0] + Math.round(tile.getWidth() * scale);
        boolean right = tileRight + Ui.dp(this, 22) + w <= screenW - Ui.dp(this, LookMath.SAFE_SIDE);
        int x = right ? tileRight + Ui.dp(this, 22) : loc[0] - Ui.dp(this, 22) - w;
        x = Math.max(Ui.dp(this, LookMath.SAFE_SIDE), x);
        int items = col.getChildCount();
        int panelH = Ui.dp(this, 16 + items * 50);
        int y = Math.max(Ui.dp(this, LookMath.SAFE_TOP),
                Math.min(loc[1] - Ui.dp(this, 8), screenH - panelH - Ui.dp(this, LookMath.SAFE_TOP)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.START);
        lp.leftMargin = x;
        lp.topMargin = y;
        pushOverlay(p, lp, first, OV_MENU, right ? x : x + w, loc[1] + tile.getHeight() * scale / 2f);
    }

    private Control menuItem(LinearLayout col, int text, int icon) {
        return menuItem(col, getString(text), icon);
    }

    private Control menuItem(LinearLayout col, CharSequence text, int icon) {
        Control r = new Control(this, Control.ROW, icon, text, null);
        r.setRadius(Ui.dp(this, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 46));
        lp.bottomMargin = Ui.dp(this, 4);
        col.addView(r, lp);
        return r;
    }

    /** Artwork: Automatic (the TV banner), App Icon, pictures in the artwork folder, or one chosen on the TV. */
    private View artworkItems(LinearLayout col, final String pkg) {
        String mode = artMode(pkg);
        final List<Control> items = new ArrayList<>();
        Control auto = menuItem(col, R.string.artwork_auto, 0);
        auto.setChecked(AppCatalog.ART_AUTO.equals(mode));
        auto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setArtMode(pkg, AppCatalog.ART_AUTO);
            }
        });
        items.add(auto);
        Control icon = menuItem(col, R.string.artwork_icon, 0);
        icon.setChecked(AppCatalog.ART_ICON.equals(mode));
        icon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setArtMode(pkg, AppCatalog.ART_ICON);
            }
        });
        items.add(icon);
        List<File> pictures = Wallpapers.photos(artworkDir());
        for (int i = 0; i < pictures.size() && i < 6; i++) {
            final String id = "file:" + pictures.get(i).getName();
            Control pic = menuItem(col, pictures.get(i).getName(), 0);
            pic.setChecked(id.equals(mode));
            pic.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setArtMode(pkg, id);
                }
            });
        }
        if (canPickPhoto()) {
            Control choose = menuItem(col, R.string.artwork_choose, Glyph.PHOTO);
            choose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    artPkg = pkg;
                    closeAll();
                    try {
                        startActivityForResult(pickerIntent(), REQ_ART);
                    } catch (RuntimeException e) {
                        showToast(getString(R.string.not_on_this_tv));
                    }
                }
            });
        }
        return auto;
    }

    private void setArtMode(String pkg, String mode) {
        prefs.edit().putString(K_ART + pkg, mode).apply();
        art.remove(pkg);
        ambient.remove(pkg);
        closeAll();
        refreshArt();
    }

    /** An alert, in Apple's form: title, short message, stacked buttons, the action on top and Cancel last. */
    @Override
    public void alert(String title, String message, String confirm, boolean destructive, final Runnable onConfirm) {
        final GlassView p = panel(30, 18);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        TextView t = Ui.text(this, Ui.Style.HEADLINE, look.label());
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(false);
        t.setText(title);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = Ui.dp(this, 6);
        col.addView(t, tl);
        if (message != null) {
            TextView m = Ui.text(this, Ui.Style.BODY, look.label2());
            m.setGravity(Gravity.CENTER);
            m.setSingleLine(false);
            m.setMaxLines(4);
            m.setLineSpacing(0, 1.15f);
            m.setText(message);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
            ml.topMargin = Ui.dp(this, 8);
            col.addView(m, ml);
        }
        col.addView(new View(this), new LinearLayout.LayoutParams(1, Ui.dp(this, 18)));
        Control ok = new Control(this, Control.BUTTON, 0, confirm, null);
        ok.setDestructive(destructive);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                popOverlay(true);
                if (onConfirm != null) onConfirm.run();
            }
        });
        col.addView(ok, rowParams(50));
        Control cancel = new Control(this, Control.BUTTON, 0, getString(R.string.cancel), null);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                popOverlay(true);
            }
        });
        col.addView(cancel, rowParams(50));
        p.addView(col, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 380), -2, Gravity.CENTER);
        pushOverlay(p, lp, ok, OV_ALERT, -1, -1);
    }

    private void showSettings() {
        sheet = new SettingsSheet(this, this);
        View first = sheet.open();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 400), -1, Gravity.END);
        int m = Ui.dp(this, 20);
        lp.topMargin = m;
        lp.bottomMargin = m;
        lp.rightMargin = m;
        sheet.view().setElevation(Ui.dp(this, 28));
        pushOverlay(sheet.view(), lp, first, OV_SHEET, -1, -1);
    }

    // ------------------------------------------------------------------------- SettingsSheet.Host

    @Override
    public SharedPreferences prefs() {
        return prefs;
    }

    @Override
    public void lookChanged(boolean relayoutNeeded, boolean wallpaperChanged, boolean heavy) {
        if (lastColumns != 0 && lastColumns != look.columns) {
            // The Top Row holds one row: re-merge so it never holds more tiles than the new column count.
            lastColumns = look.columns;
            loadApps();
        }
        applyMaterial();
        applyClockLook();
        dockGlass.invalidate();
        for (TileView t : tiles.values()) t.refreshFocusLook();
        if (relayoutNeeded) relayout();
        else applyFocus(false, -1);
        if (wallpaperChanged) {
            loadWallpaper(true);
        } else if (frostBlur != look.blur) {
            main.removeCallbacks(rebuildFrost);
            main.postDelayed(rebuildFrost, 250);
        }
    }

    @Override
    public void pickPhoto() {
        try {
            startActivityForResult(pickerIntent(), REQ_PHOTO);
        } catch (RuntimeException e) {
            showToast(getString(R.string.not_on_this_tv));
        }
    }

    private static Intent pickerIntent() {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
    }

    @Override
    public boolean canPickPhoto() {
        return SystemActions.resolves(this, pickerIntent());
    }

    @Override
    public File wallpaperDir() {
        File dir = getExternalFilesDir("wallpapers");
        if (dir == null) dir = new File(getFilesDir(), "wallpapers");
        if (!dir.exists() && !dir.mkdirs()) return dir;
        return dir;
    }

    @Override
    public void loadThumb(final File file, final int w, final int h, final Swatch into) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap b = Wallpapers.loadPhoto(file, w, h);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        into.setThumb(b);
                    }
                });
            }
        });
    }

    @Override
    public Bitmap sceneThumb(String name, int w, int h) {
        return Wallpapers.loadScene(this, name, w, h);
    }

    @Override
    public void toast(String text) {
        showToast(text);
    }

    @Override
    public int hiddenCount() {
        return hidden().size();
    }

    @Override
    public void showHiddenApps() {
        prefs.edit().remove(K_HIDDEN).apply();
        closeAll();
        loadApps();
        showToast(getString(R.string.hidden_restored));
    }

    @Override
    public void resetLayout() {
        prefs.edit().remove(K_DOCK).remove(K_GRID).remove(K_SEEDED).apply();
        closeAll();
        loadApps();
        showToast(getString(R.string.layout_reset_done));
    }

    @Override
    public boolean homeOffered() {
        return SystemActions.isHomeOffered(this);
    }

    @Override
    public boolean setHomeOffered(boolean on) {
        boolean ok = SystemActions.setHomeOffered(this, on);
        showToast(getString(!ok ? R.string.not_on_this_tv : on ? R.string.home_offered : R.string.home_withdrawn));
        return ok;
    }

    @Override
    public String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if ((requestCode != REQ_PHOTO && requestCode != REQ_ART) || resultCode != RESULT_OK || data == null
                || data.getData() == null) {
            return;
        }
        final boolean forArt = requestCode == REQ_ART;
        final String pkg = artPkg;
        final Uri uri = data.getData();
        final File out = new File(forArt ? artworkDir() : wallpaperDir(),
                (forArt ? "art-" : "photo-") + System.currentTimeMillis() + ".jpg");
        final Context app = getApplicationContext();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final boolean saved = copy(app, uri, out);
                if (!saved && out.exists() && !out.delete()) out.deleteOnExit();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!saved) {
                            showToast(getString(R.string.photo_failed));
                        } else if (forArt && pkg != null) {
                            setArtMode(pkg, "file:" + out.getName());
                        } else if (!forArt) {
                            prefs.edit().putString(Look.K_WALLPAPER, "file:" + out.getName()).apply();
                            look.load(prefs);
                            loadWallpaper(true);
                        }
                    }
                });
            }
        });
    }

    /** Copies a picked picture into NovaTV's folder; at most 40 MB, which no wallpaper needs. */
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

    /**
     * Decodes the wallpaper, decides the Automatic appearance from it, bakes the legibility scrim for that
     * appearance and builds the frost, all in the background; then swaps everything in at once.
     */
    private void loadWallpaper(final boolean crossfade) {
        final int gen = ++wallpaperGeneration;
        final String id = look.wallpaper;
        final int w = Math.max(2, getResources().getDisplayMetrics().widthPixels);
        final int h = Math.max(2, getResources().getDisplayMetrics().heightPixels);
        final File dir = wallpaperDir();
        final Context app = getApplicationContext();
        final String appearance = look.appearance;
        final int blur = look.blur;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                String used = id;
                boolean photo = false;
                float luma = look.photoLuma;
                if (id.startsWith("file:")) {
                    b = Wallpapers.loadPhoto(new File(dir, id.substring(5)), w, h);
                    if (b != null) {
                        photo = true;
                        luma = Wallpapers.luminance(b);
                    }
                }
                if (b == null) {
                    used = id.startsWith("wall:") ? id : LookMath.DEFAULT_WALLPAPER;
                    b = Wallpapers.loadScene(app, used.substring(5), w, h);
                }
                if (b == null) b = Wallpapers.loadScene(app, LookMath.DEFAULT_WALLPAPER.substring(5), w, h);
                if (b == null) return;
                boolean light = LookMath.isLight(appearance, used, luma);
                Wallpapers.bakeScrim(b, light, photo);
                final Bitmap f = Wallpapers.frost(b, blur);
                final Bitmap wall = b;
                final String usedId = used;
                final float usedLuma = luma;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != wallpaperGeneration || isDestroyed()) return;
                        prefs.edit().putString(Look.K_WALLPAPER, usedId).putFloat(Look.K_PHOTO_LUMA, usedLuma).apply();
                        boolean wasLight = look.light;
                        look.load(prefs);
                        wallpaper = wall;
                        frost = f;
                        frostBlur = blur;
                        backdrop.setBitmap(wall, crossfade, look.ms(520));
                        applyMaterial();
                        Glass.setFrost(f, screenW > 0 ? screenW : w, screenH > 0 ? screenH : h);
                        if (wasLight != look.light) {
                            applyClockLook();
                            relayout();
                            if (sheet != null) sheet.refresh();
                        }
                        // The wallpaper covers the window: skip the theme's background fill on every frame.
                        getWindow().setBackgroundDrawable(null);
                    }
                });
            }
        });
    }

    /** New frost for the current wallpaper after the Blur setting moved (debounced while the slider moves). */
    private void buildFrost() {
        final Bitmap wall = wallpaper;
        if (wall == null) return;
        final int blur = look.blur;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap f = Wallpapers.frost(wall, blur);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        frost = f;
                        frostBlur = blur;
                        Glass.setFrost(f, screenW, screenH);
                    }
                });
            }
        });
    }

    // ---------------------------------------------------------------------------------- clock, network

    private void updateClock() {
        if (timeText == null) return;
        Locale locale = Locale.getDefault();
        String timePattern = DateFormat.getBestDateTimePattern(locale,
                ClockText.timeSkeleton(look.clockFormat, DateFormat.is24HourFormat(this)));
        String datePattern = DateFormat.getBestDateTimePattern(locale, ClockText.DATE_SKELETON);
        Date now = new Date();
        timeText.setText(new SimpleDateFormat(timePattern, locale).format(now));
        dateText.setText(new SimpleDateFormat(datePattern, locale).format(now));
    }

    private void updateNetwork() {
        if (netGlyph == null) return;
        int net = SystemActions.network(this);
        netGlyph.setKind(net == 2 ? Glyph.ETHERNET : net == 0 ? Glyph.OFFLINE : Glyph.WIFI);
        netIcon.setContentDescription(getString(net == 0 ? R.string.net_offline : R.string.net_connected));
    }

    // ---------------------------------------------------------------------------------------- toast

    /** A short message in a glass capsule at the bottom of the screen. */
    private void showToast(CharSequence text) {
        dismissToast();
        GlassView pill = new GlassView(this, 999);
        TextView t = Ui.text(this, Ui.Style.CALLOUT, look.label());
        t.setText(text);
        int ph = Ui.dp(this, 22);
        t.setPadding(ph, 0, ph, 0);
        pill.addView(t, new FrameLayout.LayoutParams(-2, -1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, Ui.dp(this, 46),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Ui.dp(this, LookMath.SAFE_TOP + 6);
        pill.setAlpha(0f);
        pill.setTranslationY(Ui.dp(this, 12));
        pill.setElevation(Ui.dp(this, 20));
        root.addView(pill, lp);
        pill.animate().alpha(1f).translationY(0).setDuration(look.ms(260)).setInterpolator(Look.SHEET).start();
        toast = pill;
        main.removeCallbacks(hideToast);
        main.postDelayed(hideToast, moveMode ? 4000 : 2600);
    }

    private void dismissToast() {
        main.removeCallbacks(hideToast);
        final View t = toast;
        toast = null;
        if (t == null) return;
        t.animate().alpha(0f).setDuration(look.ms(180)).withEndAction(new Runnable() {
            @Override
            public void run() {
                ViewGroup parent = (ViewGroup) t.getParent();
                if (parent != null) parent.removeView(t);
            }
        }).start();
    }

    /** Exit animations for panels. */
    private static final class Exit {
        private Exit() {
        }

        static void out(View v, boolean sheetLike, Look look, Runnable end) {
            if (sheetLike) {
                v.animate().alpha(0f).translationX(Ui.dp(v.getContext(), 40)).setDuration(look.ms(220))
                        .setInterpolator(Look.EASE_OUT).withEndAction(end).start();
            } else {
                v.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(look.ms(160))
                        .setInterpolator(Look.EASE_OUT).withEndAction(end).start();
            }
        }
    }
}
