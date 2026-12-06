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
public final class NovaActivity extends Activity {
    private static final String PREFS = "nova";
    private static final String K_DOCK = "dock";
    private static final String K_GRID = "grid";
    private static final String K_SEEDED = "seeded";
    private static final String K_HIDDEN = "hidden";
    private static final String K_ART = "art.";
    private static final int REQ_PHOTO = 7;
    private static final int REQ_ART = 8;
    private static final int REQ_SHELF = 9;
    private static final long LONG_PRESS_MS = 550;
    private static final long REPEAT_MS = 85;

    private static final int OV_CONTROL = 1;
    private static final int OV_INPUTS = 2;
    private static final int OV_MENU = 3;
    private static final int OV_ALERT = 5;
    private static final int OV_SCREEN = 6;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Look look = Look.get();
    private ExecutorService worker;
    private SharedPreferences prefs;

    private FrameLayout root;
    private Backdrop backdrop;
    private ShelfView shelfView;
    private HomeBoard board;
    private GlassView dockGlass;
    private TextView dockHint;
    private TextView heroTitle;
    private FrameLayout titleBox;
    private LinearLayout shelfLogo;
    private ImageView shelfLogoIcon;
    private TextView shelfLogoName;
    private String titleKey = "";
    private java.util.concurrent.ExecutorService net;
    private final Set<String> streamAsked = new HashSet<>();
    private final Map<String, Long> streamTried = new HashMap<>();
    private TextView shelfHint;
    private TextView focusLabel;
    private GlassView capsule;
    private TextView timeText;
    private GlassButton ccButton;
    private ShelfStore shelfStore;
    private final Map<String, ShelfRenderer.Shelf> shelves = new java.util.LinkedHashMap<>(8, 0.75f, true);
    private final Set<String> shelvesLoading = new HashSet<>();
    private String shelfPkg;
    private int shelfGeneration;
    private Bitmap wallpaperDeep;
    private Bitmap wallpaperSoft;
    private boolean glassGrid;
    private PerfMonitor perf;
    private boolean fullScreen;
    private final List<TextView> clocks = new ArrayList<>();
    private int statusCount = 1;

    private final Map<String, AppCatalog.App> apps = new HashMap<>();
    private final Map<String, TileView> tiles = new HashMap<>();
    private final Map<String, TextView> names = new HashMap<>();
    private final Map<String, Bitmap> art = new HashMap<>();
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
    private int dockY;
    private int trayPadX;
    private int trayPadY;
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
        final Screen screen;
        /** Run when Back closes it (an alert's Cancel). */
        Runnable onBack;

        Overlay(View panel, View scrim, View restore, int kind) {
            this.screen = panel instanceof Screen ? (Screen) panel : null;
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
                forgetShelf(data.getSchemeSpecificPart());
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
        shelfStore = new ShelfStore(prefs, artworkDir());
        applyMaterial();
        homeMode = isHomeIntent(getIntent()) || HomeButton.enabled(this);
        buildViews();
        setContentView(root);
        // In panels and pages the light follows Android's focus, as on the Home Screen it follows the tiles.
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(new android.view.ViewTreeObserver
                .OnGlobalFocusChangeListener() {
            @Override
            public void onGlobalFocusChanged(View oldFocus, View newFocus) {
                if (newFocus == null) return;
                int[] at = new int[2];
                newFocus.getLocationInWindow(at);
                Glass.lightToward(at[0] + newFocus.getWidth() / 2f, true);
            }
        });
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
        shelfStore.setStream(new File(getCacheDir(), "stream"), new SecretStore(this).has());
        if (perf == null) perf = new PerfMonitor(this);
        perf.start(getWindow());
        updatePanning();
        // With the Home helper on, NovaTV is the Home screen however it was opened: Back at the top stays.
        if (!homeMode && HomeButton.enabled(this)) homeMode = true;
        // Back from the TV's Accessibility settings: show whether the Home helper is now on.
        Overlay o = top();
        if (o != null && o.screen instanceof SettingsScreen) o.screen.resumed();
    }

    @Override
    protected void onPause() {
        try {
            unregisterReceiver(clockReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        watchNetwork(false);
        if (perf != null) perf.stop(getWindow());
        shelfView.setPanning(false);
        // Phone Upload never outlives the screen it was started from.
        Overlay o = top();
        if (o != null && o.screen != null) o.screen.paused();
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
        if (net != null) net.shutdownNow();
        main.removeCallbacks(streamRunnable);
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
            setFullScreen(false);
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
        shelfView = new ShelfView(this);
        root.addView(shelfView, new FrameLayout.LayoutParams(-1, -1));

        // The Top Shelf title, in a condensed display face, and the hint under it.
        heroTitle = new TextView(this);
        heroTitle.setTypeface(Ui.anton(this));
        heroTitle.setTextColor(0xFFFFFFFF);
        heroTitle.setIncludeFontPadding(false);
        heroTitle.setLetterSpacing(0.01f);
        heroTitle.setShadowLayer(18, 0, 2, 0x59000000);
        // The title and the app's logo share a box: the grid fades the box, a change of app cross-fades its content.
        titleBox = new FrameLayout(this);
        titleBox.setClipChildren(false);
        root.addView(titleBox, new FrameLayout.LayoutParams(-1, -1));
        titleBox.addView(heroTitle, new FrameLayout.LayoutParams(-2, -2));
        shelfLogo = new LinearLayout(this);
        shelfLogo.setOrientation(LinearLayout.HORIZONTAL);
        shelfLogo.setGravity(Gravity.CENTER_VERTICAL);
        shelfLogoIcon = new ImageView(this);
        shelfLogoIcon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        shelfLogoIcon.setClipToOutline(true);
        shelfLogo.addView(shelfLogoIcon, new LinearLayout.LayoutParams(1, 1));
        shelfLogoName = new TextView(this);
        shelfLogoName.setTypeface(Ui.anton(this));
        shelfLogoName.setTextColor(0xFFFFFFFF);
        shelfLogoName.setIncludeFontPadding(false);
        shelfLogoName.setSingleLine(true);
        shelfLogoName.setLetterSpacing(0.02f);
        shelfLogoName.setShadowLayer(14, 0, 2, 0x66000000);
        shelfLogo.addView(shelfLogoName, new LinearLayout.LayoutParams(-2, -2));
        titleBox.addView(shelfLogo, new FrameLayout.LayoutParams(-2, -2));
        shelfHint = new TextView(this);
        shelfHint.setText(R.string.full_screen_hint);
        shelfHint.setTextColor(0x9EFFFFFF);
        shelfHint.setGravity(Gravity.CENTER);
        shelfHint.setShadowLayer(6, 0, 1, 0x80000000);
        root.addView(shelfHint, new FrameLayout.LayoutParams(-1, -2));

        board = new HomeBoard(this);
        root.addView(board, new FrameLayout.LayoutParams(-1, -1));
        dockGlass = new GlassView(this, 40, true);
        dockGlass.setElevation(0);
        dockHint = Ui.text(this, Ui.Style.CALLOUT, 0xB3FFFFFF);
        dockHint.setGravity(Gravity.CENTER);
        dockHint.setText(R.string.dock_empty);
        focusLabel = new TextView(this);
        focusLabel.setTextColor(0xFFFFFFFF);
        focusLabel.setGravity(Gravity.CENTER);
        focusLabel.setSingleLine(true);
        focusLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        focusLabel.setShadowLayer(6, 0, 1, 0x66000000);
        focusLabel.setAlpha(0f);
        // Board order: the tray at the back; tiles are added later, on top; names above them.
        board.place(dockGlass, 0, 0, 1, 1);
        board.place(dockHint, 0, 0, 1, 1);
        board.place(focusLabel, 0, 0, 1, 1);

        // The status capsule, top right: time and the Control Center button.
        capsule = new GlassView(this, 17, true);
        capsule.setTone(0x2BFFFFFF);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        timeText = new TextView(this);
        timeText.setTextColor(0xFFFFFFFF);
        timeText.setSingleLine(true);
        timeText.setIncludeFontPadding(false);
        timeText.setFontFeatureSettings("tnum");
        row.addView(timeText, new LinearLayout.LayoutParams(-2, -2));
        ccButton = new GlassButton(this, 13);
        ccButton.glass(false).restFill(0x29FFFFFF).focusScale(1.12f).focusLift(6);
        ccButton.setFocusable(false);
        ccButton.setContentDescription(getString(R.string.control_center));
        Icon ccIcon = new Icon(Icons.CONTROL, 0xFFFFFFFF);
        ImageView ccImage = new ImageView(this);
        ccImage.setImageDrawable(ccIcon);
        ccButton.tint(ccIcon, 0xFFFFFFFF, GlassButton.DARK);
        ccButton.addView(ccImage, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
        row.addView(ccButton, new LinearLayout.LayoutParams(1, 1));
        capsule.addView(row, new FrameLayout.LayoutParams(-2, -1));
        root.addView(capsule, new FrameLayout.LayoutParams(-2, 1));
        applyClockLook();
    }

    /** Sizes the fixed text and the capsule in design pixels; clock placement, content and weight. */
    private void applyClockLook() {
        heroTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Px.f(96));
        shelfHint.setTypeface(Ui.font(this, Ui.MEDIUM, false));
        shelfHint.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Px.f(13));
        focusLabel.setTypeface(Ui.font(this, Ui.SEMIBOLD, false));
        focusLabel.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Px.f(15));
        int weight = "regular".equals(look.clockWeight) ? Ui.MEDIUM
                : "semibold".equals(look.clockWeight) ? Ui.SEMIBOLD + 100 : Ui.SEMIBOLD;
        timeText.setTypeface(Ui.font(this, weight, false));
        timeText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Px.f(15));
        timeText.setVisibility("off".equals(look.clockShow) ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams tl = (LinearLayout.LayoutParams) timeText.getLayoutParams();
        tl.rightMargin = Px.i(10);
        timeText.setLayoutParams(tl);
        LinearLayout.LayoutParams cl = (LinearLayout.LayoutParams) ccButton.getLayoutParams();
        cl.width = Px.i(26);
        cl.height = Px.i(26);
        ccButton.setLayoutParams(cl);
        ccButton.setRadius(Px.f(13));
        View ccImage = ccButton.getChildAt(0);
        FrameLayout.LayoutParams il = (FrameLayout.LayoutParams) ccImage.getLayoutParams();
        il.width = Px.i(15);
        il.height = Px.i(15);
        ccImage.setLayoutParams(il);
        capsule.setRadius(Px.f(17));
        capsule.setPadding("off".equals(look.clockShow) ? Px.i(4) : Px.i(14), 0, Px.i(4), 0);
        boolean left = "left".equals(look.clockPlace);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) capsule.getLayoutParams();
        lp.height = Px.i(34);
        lp.topMargin = Px.i(36);
        lp.gravity = Gravity.TOP | (left ? Gravity.START : Gravity.END);
        lp.leftMargin = left ? Px.i(35) : 0;
        lp.rightMargin = left ? 0 : Px.i(35);
        capsule.setLayoutParams(lp);
        updateClock();
    }

    private void applyMaterial() {
        Glass.setMaterial(look.light, "clear".equals(look.glass), look.transparency, look.edges);
        Glass.setRender("full".equals(look.render) ? Glass.RENDER_FULL
                : "optimized".equals(look.render) ? Glass.RENDER_OPTIMIZED : Glass.RENDER_AUTO);
    }

    /**
     * Recomputes the geometry and places every view, in the design pixels of the reference Home Screen ({@link Px}):
     * tiles 167 x 100 at x 59 + 199n, the Top Row at y 550 in its tray (31, 526, 1218 x 148), the grid peeking at
     * y 702. Cheap; called on resize, settings and app changes.
     */
    private void relayout() {
        if (screenW <= 0 || screenH <= 0) return;
        Px.setScreenWidth(screenW);
        float[] g = LookMath.grid(look.columns, look.tileSize, look.spacing, look.classic());
        side = Px.i(g[0]);
        tileW = Px.i(g[1]);
        tileH = Px.i(g[2]);
        gap = Px.i(g[3]);
        tileRadius = Px.f(LookMath.tileRadius(g[2], look.radius));
        trayPadX = Px.i(LookMath.TRAY_PAD_X);
        trayPadY = Px.i(LookMath.TRAY_PAD_Y);
        dockY = Px.i(LookMath.dockY(g[2]));
        gridTop = Px.i(LookMath.gridY());
        rowPitch = Px.i(LookMath.rowPitch(g[2]));
        labelH = Px.i(22);
        statusH = Px.i(70);
        int gridW = screenW - 2 * side;

        applyClockLook();
        FrameLayout.LayoutParams hl = (FrameLayout.LayoutParams) shelfHint.getLayoutParams();
        hl.topMargin = Px.i(494);
        shelfHint.setLayoutParams(hl);
        applyTitle();

        board.place(dockGlass, side - trayPadX, dockY - trayPadY, gridW + 2 * trayPadX, tileH + 2 * trayPadY);
        dockGlass.setRadius(LookMath.concentric(tileRadius, trayPadY));
        dockGlass.setTone(look.light ? 0x5CF2F2F7 : 0x4D606064);
        dockGlass.setVisibility("none".equals(look.dock) ? View.INVISIBLE : View.VISIBLE);
        dockGlass.setAlpha("clear".equals(look.dock) ? 0.55f : 1f);
        board.place(dockHint, side, dockY, gridW, tileH);
        board.place(focusLabel, 0, 0, tileW + gap, labelH);
        if (layout != null) {
            placeTiles(false);
            updateBoardHeight();
            int w = Math.round(tileW * 1.22f);
            if (w != artWidth) {
                main.removeCallbacks(rebuildArt);
                main.postDelayed(rebuildArt, 350);
            }
            applyFocus(false, -1);
        }
        refreshShelf(false);
    }

    private void updateBoardHeight() {
        int rows = (layout.grid.size() + look.columns - 1) / look.columns;
        board.setBoardHeight(Math.max(screenH, gridTop + rows * rowPitch + Px.i(100)));
    }

    private int tileX(int index) {
        return side + index * (tileW + gap);
    }

    private int tileY(int section, int index) {
        return section == HomeLayout.DOCK ? dockY : gridTop + (index / look.columns) * rowPitch;
    }

    /** Puts every tile (and its name) where the layout says, optionally sliding moved tiles from their old spot. */
    private void placeTiles(boolean animate) {
        List<String> order = new ArrayList<>(layout.dock);
        order.addAll(layout.grid);
        shelfStore.setOrder(order);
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
                        name = Ui.label(this, 15, Ui.SEMIBOLD, 0xFFFFFFFF);
                        name.setGravity(Gravity.CENTER);
                        AppCatalog.App app = apps.get(pkg);
                        name.setText(app != null ? app.label : pkg);
                        Ui.wallText(name, look.light);
                        names.put(pkg, name);
                    }
                    board.place(name, x - gap / 2, y + tileH + Px.i(16), tileW + gap, labelH);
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

    void loadApps() {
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
            int[] p = GridNav.clampTo(fSection, fIndex, layout.dock.size(), layout.grid.size(), statusCount);
            fSection = p[0];
            fIndex = p[1];
        }
        relayout();
        refreshArt();
    }

    File artworkDir() {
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
        // A little larger than the tile, so it stays sharp at the 1.19x focus scale; tall enough for 5:3.
        final int w = Math.round(tileW * 1.22f);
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
                    try {
                        b = AppCatalog.art(app, a, w, h, mode, dir);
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

    Set<String> hidden() {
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
        ccButton.apply(fSection == GridNav.STATUS ? 1f : 0f);
        AppCatalog.App app = pkg != null ? apps.get(pkg) : null;
        boolean inGrid = fSection == HomeLayout.GRID;
        boolean inDock = fSection == HomeLayout.DOCK;
        if (inDock && app != null && !app.pkg.equals(shelfPkg)) {
            shelfPkg = app.pkg;
            refreshShelf(animate);
        } else if (shelfPkg == null && !layout.dock.isEmpty()) {
            shelfPkg = layout.dock.get(0);
            refreshShelf(animate);
        }
        long fade = look.ms(350);
        shelfView.setGrid(inGrid, animate);
        if (inGrid != glassGrid) {
            glassGrid = inGrid;
            useFrost(shelfView.current());
        }
        // The light leans towards the focus, as Liquid Glass highlights follow the light around them.
        if (fSection == GridNav.STATUS) {
            Glass.lightToward(screenW, animate);
        } else if (pkg != null) {
            int col = inDock ? fIndex : fIndex % look.columns;
            Glass.lightToward(tileX(col) + tileW / 2f, animate);
        }
        float chrome = inGrid ? 0f : 1f;
        titleBox.animate().alpha(chrome).setDuration(fade).start();
        shelfHint.animate().alpha(inGrid || fullScreen || fSection == GridNav.STATUS || moveMode ? 0f : 1f)
                .setDuration(fade).start();

        // The name under the focused grid tile (all names when App Names is Always).
        boolean showName = "focus".equals(look.names) && app != null && inGrid;
        focusLabel.animate().cancel();
        if (showName || (moveMode && app != null)) {
            focusLabel.setText(moveMode ? getString(R.string.move_hint) : app.label);
            int col = inDock ? fIndex : fIndex % look.columns;
            int x = tileX(col) - gap / 2;
            int y = tileY(fSection, fIndex) + tileH + Px.i(16);
            if (moveMode && inDock) y = tileY(fSection, fIndex) - Px.i(40);
            // Moved by translation, not layout: no layout pass on each key press.
            focusLabel.setTranslationX(x);
            focusLabel.setTranslationY(y);
            focusLabel.setAlpha(0f);
            focusLabel.animate().alpha(1f).setStartDelay(look.ms(70)).setDuration(look.ms(200))
                    .setInterpolator(Look.EASE_OUT).start();
        } else {
            focusLabel.setAlpha(0f);
        }
        scrollTo(targetScroll(), animate);
        updatePanning();
    }

    /** Board offset: none on the Top Row; the reference -486 px in the grid, then a row at a time. */
    private float targetScroll() {
        if (fSection != HomeLayout.GRID) return 0f;
        float tileHd = tileH / Px.scale();
        return Px.f(LookMath.gridShift(tileHd, fIndex / look.columns));
    }

    private void scrollTo(float y, boolean animate) {
        if (scrollAnim != null) scrollAnim.cancel();
        if (fullScreen) y = Px.f(230);
        if (!animate || board.getTranslationY() == y) {
            board.setTranslationY(y);
            dockGlass.invalidate();
            return;
        }
        scrollAnim = ValueAnimator.ofFloat(board.getTranslationY(), y);
        scrollAnim.setDuration(look.ms(550));
        scrollAnim.setInterpolator(Look.EASE_OUT);
        scrollAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                board.setTranslationY((float) a.getAnimatedValue());
                // The glass samples what is behind it: redraw it as it moves.
                dockGlass.invalidate();
            }
        });
        scrollAnim.start();
    }

    /**
     * Full-screen Top Shelf (Up from the Top Row): the Top Row slides away and only the artwork and its title stay.
     * Down, Back or OK come back; OK also opens the app.
     */
    private void setFullScreen(boolean on) {
        if (fullScreen == on) return;
        fullScreen = on;
        board.animate().alpha(on ? 0f : 1f).setDuration(look.ms(400)).start();
        applyFocus(true, -1);
    }

    // ------------------------------------------------------------------------------------- Top Shelf

    /** The Top Shelf title at (42, 34): one line at 96 px or two at 74 px, as in the reference. */
    private void applyTitle() {
        applyTitle(false);
    }

    /**
     * The Top Shelf text at (42, 34): a title in a condensed display face, one line at 96 px or two at 74 px, as in
     * the reference; over scenery and streaming backdrops the app's logo (its icon and name) instead, with the title
     * of what is shown under it. {@code animate} cross-fades from the previous app's text.
     */
    private void applyTitle(boolean animate) {
        String pkg = shelfPkg;
        final AppCatalog.App app = pkg != null ? apps.get(pkg) : null;
        final ShelfStore.Entry e = app != null ? shelfStore.entry(pkg, app.label) : null;
        String[] lines = e != null && e.showTitle && e.kind != ShelfStore.KIND_WALLPAPER
                && e.kind != ShelfStore.KIND_SCENE ? ShelfOptions.titleLines(e.title) : new String[0];
        boolean logo = e != null && e.logo;
        if (layout != null && layout.dock.isEmpty()) {
            lines = ShelfOptions.titleLines(getString(R.string.app_name));
            logo = false;
        }
        if (moveMode && app != null) {
            lines = new String[0];
            logo = false;
        }
        StringBuilder t = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) t.append('\n');
            t.append(lines[i]);
        }
        final String text = t.toString();
        final boolean showLogo = logo;
        final int count = lines.length;
        String key = (showLogo && app != null ? app.pkg : "") + "|" + text;
        if (animate && !key.equals(titleKey) && !look.reduceMotion) {
            titleKey = key;
            heroTitle.animate().cancel();
            shelfLogo.animate().cancel();
            heroTitle.animate().alpha(0f).setDuration(look.ms(160)).start();
            shelfLogo.animate().alpha(0f).setDuration(look.ms(160)).withEndAction(new Runnable() {
                @Override
                public void run() {
                    setTitle(text, count, showLogo, app);
                    heroTitle.animate().alpha(1f).setDuration(look.ms(420)).setInterpolator(Look.SMOOTH).start();
                    shelfLogo.animate().alpha(1f).setDuration(look.ms(420)).setInterpolator(Look.SMOOTH).start();
                }
            }).start();
            return;
        }
        titleKey = key;
        setTitle(text, count, showLogo, app);
    }

    private void setTitle(String text, int lines, boolean logo, AppCatalog.App app) {
        int top = Px.i("left".equals(look.clockPlace) ? 84 : 34);
        int logoH = Px.i(44);
        shelfLogo.setVisibility(logo && app != null ? View.VISIBLE : View.GONE);
        if (logo && app != null) {
            try {
                shelfLogoIcon.setImageDrawable(app.info.loadIcon(getPackageManager()));
            } catch (RuntimeException ex) {
                shelfLogoIcon.setImageDrawable(null);
            }
            shelfLogoIcon.setBackground(roundFill(0x33FFFFFF, Px.f(10)));
            LinearLayout.LayoutParams il = (LinearLayout.LayoutParams) shelfLogoIcon.getLayoutParams();
            il.width = logoH;
            il.height = logoH;
            il.rightMargin = Px.i(14);
            shelfLogoIcon.setLayoutParams(il);
            shelfLogoName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Px.f(38));
            shelfLogoName.setText(app.label.toUpperCase(Locale.getDefault()));
            FrameLayout.LayoutParams ll = (FrameLayout.LayoutParams) shelfLogo.getLayoutParams();
            ll.leftMargin = Px.i(42);
            ll.topMargin = top;
            shelfLogo.setLayoutParams(ll);
        }
        // Under the logo, a streaming title is a little smaller: the logo leads.
        float size = Px.f(logo ? (lines >= 2 ? 58 : 68) : ShelfOptions.titleSize(lines));
        heroTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        heroTitle.setLineSpacing(0, 0.92f);
        // Keep long names within the left two thirds.
        heroTitle.setMaxWidth(Px.i(760));
        heroTitle.setText(text);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) heroTitle.getLayoutParams();
        lp.leftMargin = Px.i(42);
        lp.topMargin = logo ? top + logoH + Px.i(16) : top;
        heroTitle.setLayoutParams(lp);
    }

    /** Shows the Top Shelf of the focused Top Row app: from the cache, or rendered in the background. */
    private void refreshShelf(boolean animate) {
        if (screenW <= 0 || shelfPkg == null) {
            applyTitle();
            return;
        }
        final AppCatalog.App app = apps.get(shelfPkg);
        if (app == null) return;
        final ShelfStore.Entry e = shelfStore.entry(shelfPkg, app.label);
        applyTitle(animate);
        askStream(app);
        if (e.kind == ShelfStore.KIND_WALLPAPER) {
            shelfView.show(null, 0f, animate);
            useFrost(null);
            return;
        }
        ShelfRenderer.Shelf cached = shelves.get(e.key());
        if (cached != null) {
            shelfView.show(cached, e.dim, animate);
            useFrost(cached);
            return;
        }
        if (!shelvesLoading.add(e.key())) return;
        final int gen = ++shelfGeneration;
        final int w = screenW, h = screenH, blur = look.blur;
        final Context c = getApplicationContext();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                ShelfRenderer.Shelf r;
                try {
                    r = ShelfRenderer.render(c, e, app, w, h, blur);
                } catch (RuntimeException | OutOfMemoryError ex) {
                    r = null;
                }
                final ShelfRenderer.Shelf result = r;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        shelvesLoading.remove(e.key());
                        if (isDestroyed()) return;
                        if (result != null) {
                            shelves.put(e.key(), result);
                            trimShelves();
                        }
                        if (gen == shelfGeneration && e.pkg.equals(shelfPkg)) {
                            shelfView.show(result, e.dim, true);
                            useFrost(result);
                        }
                    }
                });
            }
        });
    }

    /**
     * Fetches what a streaming app offers for its Top Shelf, once the focus has rested on it for 0.8 s, when the
     * Movie Database is on and the cache is old or empty. One app at a time; a failure waits 30 minutes.
     */
    private void askStream(final AppCatalog.App app) {
        if (!shelfStore.streamOn() || !shelfStore.art(app.pkg).isEmpty()) return;
        main.removeCallbacks(streamRunnable);
        streamApp = app;
        main.postDelayed(streamRunnable, 800);
    }

    private AppCatalog.App streamApp;

    private final Runnable streamRunnable = new Runnable() {
        @Override
        public void run() {
            final AppCatalog.App app = streamApp;
            if (app == null || !app.pkg.equals(shelfPkg) || isDestroyed()) return;
            final File dir = shelfStore.streamDir();
            long now = System.currentTimeMillis();
            Long tried = streamTried.get(app.pkg);
            if (tried != null && now - tried < 30 * 60 * 1000L) return;
            if (!streamAsked.add(app.pkg)) return;
            final String token = new SecretStore(NovaActivity.this).get();
            if (token == null) {
                streamAsked.remove(app.pkg);
                return;
            }
            if (net == null) net = Executors.newSingleThreadExecutor();
            final String lang = "en".equals(shelfStore.get(ShelfStore.K_LANG, ShelfOptions.LANGUAGES)) ? "en-US"
                    : Tmdb.languageTag(Locale.getDefault());
            final String region = StreamArt.region(Locale.getDefault());
            net.execute(new Runnable() {
                @Override
                public void run() {
                    long t = System.currentTimeMillis();
                    StreamArt.Art art = null;
                    boolean failed = false;
                    try {
                        if (StreamArt.wanted(dir, app.pkg, t)) {
                            art = StreamArt.refresh(dir, new Tmdb(token, lang), app.pkg, app.label, region, t);
                        }
                    } catch (Tmdb.Failure f) {
                        failed = true;
                    } catch (RuntimeException ex) {
                        failed = true;
                    }
                    final boolean changed = art != null;
                    final boolean fail = failed;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            streamAsked.remove(app.pkg);
                            if (fail) streamTried.put(app.pkg, System.currentTimeMillis());
                            else streamTried.remove(app.pkg);
                            if (changed && !isDestroyed()) forgetShelf(app.pkg);
                        }
                    });
                }
            });
        }
    };

    /** At most four rendered shelves (about 15 MB at 1280 x 720), least recently shown first out. */
    private void trimShelves() {
        while (shelves.size() > 4) {
            String eldest = shelves.keySet().iterator().next();
            shelves.remove(eldest);
        }
    }

    /** Drops an app's rendered Top Shelf after its artwork or settings changed. */
    void forgetShelf(String pkg) {
        for (String k : new ArrayList<>(shelves.keySet())) {
            if (k.startsWith(pkg + "|")) shelves.remove(k);
        }
        if (pkg.equals(shelfPkg)) refreshShelf(true);
    }

    /** The Movie Database settings or token changed: streaming backdrops on or off, everything drawn again. */
    void streamChanged() {
        shelfStore.setStream(new File(getCacheDir(), "stream"), new SecretStore(this).has());
        streamTried.clear();
        forgetAllShelves();
    }

    void forgetAllShelves() {
        shelves.clear();
        refreshShelf(true);
    }

    /**
     * What Home's glass bends: the Top Shelf image (or the wallpaper) sharp, softened and tiny; in the grid, the
     * blurred backdrop the grid shows.
     */
    private void useFrost(ShelfRenderer.Shelf s) {
        int w = screenW > 0 ? screenW : getResources().getDisplayMetrics().widthPixels;
        int h = screenH > 0 ? screenH : getResources().getDisplayMetrics().heightPixels;
        Glass.setScreen(w, h);
        Bitmap sharp = s != null ? s.image : wallpaper;
        Bitmap soft = s != null && s.soft != null ? s.soft : wallpaperSoft;
        Bitmap f = s != null && s.frost != null ? s.frost : frost;
        if (fSection == HomeLayout.GRID) {
            Bitmap deep = s != null && s.deep != null ? s.deep : wallpaperDeep;
            if (deep != null) {
                sharp = deep;
                soft = deep;
            }
        }
        Glass.setBase(sharp, soft, f);
    }

    private void updatePanning() {
        boolean home = overlays.isEmpty() && fSection != HomeLayout.GRID && hasWindowFocus();
        shelfView.setPanning(home && shelfStore.panning());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (shelfView != null) updatePanning();
    }

    /** The blurred, darkened backdrop of the sidebar screens: the Top Shelf, or the wallpaper. */
    Bitmap screenBackdrop() {
        ShelfRenderer.Shelf s = shelfView.current();
        if (s != null && s.deep != null) return s.deep;
        return wallpaperDeep;
    }

    /** The sharp Top Shelf image (the Library and Artwork screens show it). */
    Bitmap shelfImage() {
        ShelfRenderer.Shelf s = shelfView.current();
        return s != null ? s.image : wallpaper;
    }

    ShelfStore shelfStore() {
        return shelfStore;
    }

    PerfMonitor perf() {
        return perf;
    }

    /** Automatic rendering found frames running slow and dropped the lens (Settings › Glass shows it). */
    void glassDegraded() {
        showToast(getString(R.string.glass_degraded));
    }

    AppCatalog.App app(String pkg) {
        return pkg != null ? apps.get(pkg) : null;
    }

    /** The apps on the Home Screen, Top Row first, in their order. */
    List<AppCatalog.App> homeApps() {
        List<AppCatalog.App> out = new ArrayList<>();
        if (layout == null) return out;
        for (String pkg : layout.dock) if (apps.get(pkg) != null) out.add(apps.get(pkg));
        for (String pkg : layout.grid) if (apps.get(pkg) != null) out.add(apps.get(pkg));
        return out;
    }

    List<String> dockPackages() {
        return layout != null ? new ArrayList<>(layout.dock) : new ArrayList<String>();
    }

    /** An app's tile artwork, if it was built already. */
    Bitmap tileArt(String pkg) {
        return art.get(pkg);
    }

    void launch(AppCatalog.App app) {
        if (!SystemActions.launch(this, app)) {
            showToast(getString(R.string.app_unavailable, app.label));
            loadApps();
        }
    }

    int screenWidth() {
        return screenW;
    }

    int screenHeight() {
        return screenH;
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
            if (screenKey(e)) return true;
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
        if (fullScreen) {
            if (dir == GridNav.DOWN) setFullScreen(false);
            else if (dir == GridNav.UP) {
                fullScreen = false;
                board.animate().alpha(1f).setDuration(look.ms(300)).start();
                setFocus(GridNav.STATUS, 0, true, dir);
            }
            return;
        }
        if (fSection == HomeLayout.DOCK && dir == GridNav.UP) {
            // Up from the Top Row: the Top Shelf full screen, as tvOS does; Up again reaches Control Center.
            setFullScreen(true);
            return;
        }
        if (fSection == HomeLayout.DOCK && dir == GridNav.LEFT && fIndex == 0) {
            showScreen(new LibraryScreen(this));
            return;
        }
        int[] p = GridNav.move(fSection, fIndex, dir, layout.dock.size(), layout.grid.size(), look.columns,
                statusCount, dockMemory);
        if (p[0] != fSection || p[1] != fIndex) setFocus(p[0], p[1], true, dir);
    }

    private void onSelect() {
        if (moveMode) {
            endMove(true);
            return;
        }
        if (fSection == GridNav.STATUS) {
            showControlCenter();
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
        if (fullScreen) {
            setFullScreen(false);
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
        // Opened from the TV's own home screen: Back returns there. As the Home app (or with the Home helper), stay.
        if (!homeMode) finish();
    }

    // ------------------------------------------------------------------------------------- move mode

    private void startMove(String pkg) {
        int[] at = layout.find(pkg);
        if (at == null) return;
        moveDockBefore = new ArrayList<>(layout.dock);
        moveGridBefore = new ArrayList<>(layout.grid);
        moveMode = true;
        fullScreen = false;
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
        int veil = kind == OV_CONTROL ? 0x52000000 : kind == OV_MENU ? 0x33000000 : kind == OV_SCREEN ? 0
                : kind == OV_ALERT ? 0x73000000 : look.scrim(false);
        scrim.setBackgroundColor(veil);
        scrim.setAlpha(0f);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        scrim.animate().alpha(1f).setDuration(look.ms(200)).start();
        root.addView(panel, lp);
        overlays.add(new Overlay(panel, scrim, focused, kind));
        panel.setAlpha(0f);
        if (kind == OV_CONTROL) capsule.animate().alpha(0f).setDuration(look.ms(150)).start();
        if (kind == OV_SCREEN) {
            panel.setScaleX(1.03f);
            panel.setScaleY(1.03f);
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(look.ms(320)).setInterpolator(Look.SHEET)
                    .start();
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
        // Liquid Glass appears by bending light in, not by fading.
        GlassView.materializeAll(panel, look.ms(kind == OV_SCREEN ? 480 : 380));
        if (kind == OV_SCREEN) {
            // The page covers Home completely: stop drawing Home under it (no overdraw on the TV's GPU).
            main.postDelayed(hideHome, look.ms(340));
        }
        updatePanning();
    }

    private final Runnable hideHome = new Runnable() {
        @Override
        public void run() {
            Overlay o = top();
            if (o != null && o.screen != null) setHomeVisible(false);
        }
    };

    private void setHomeVisible(boolean on) {
        int v = on ? View.VISIBLE : View.INVISIBLE;
        for (View h : new View[]{backdrop, shelfView, titleBox, shelfHint, board, capsule}) {
            if (h != null && h.getVisibility() != v) h.setVisibility(v);
        }
        if (on) Glass.invalidateAll();
    }

    private void popOverlay(boolean animate) {
        if (overlays.isEmpty()) return;
        final Overlay o = overlays.remove(overlays.size() - 1);
        View f = o.panel.findFocus();
        if (f != null) f.clearFocus();
        if (o.screen != null) o.screen.closed();
        boolean screenLeft = false;
        for (Overlay left : overlays) if (left.screen != null) screenLeft = true;
        if (!screenLeft) {
            main.removeCallbacks(hideHome);
            setHomeVisible(true);
        }
        if (o.kind == OV_CONTROL) capsule.animate().alpha(1f).setDuration(look.ms(200)).start();
        if (animate) {
            Exit.out(o.panel, o.kind == OV_SCREEN, look, new Runnable() {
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
        Overlay below = top();
        if (below != null && below.screen != null) below.screen.resumed();
        if (o.restore != null && o.restore.isAttachedToWindow()) o.restore.requestFocus();
        updatePanning();
    }

    private Overlay top() {
        return overlays.isEmpty() ? null : overlays.get(overlays.size() - 1);
    }

    private void onOverlayBack() {
        Overlay o = top();
        if (o == null) return;
        if (o.screen != null && o.screen.back()) return;
        Runnable cancel = o.onBack;
        popOverlay(true);
        if (cancel != null) cancel.run();
    }

    /** Closes every panel; used before opening an app or another screen. */
    private void closeAll() {
        while (!overlays.isEmpty()) popOverlay(true);
    }

    /** Opens a full-screen sidebar screen (Settings, Artwork, Import, Movie Search, Library) on top. */
    void showScreen(Screen screen) {
        if (screenW <= 0) return;
        View first = screen.build();
        pushOverlay(screen, new FrameLayout.LayoutParams(-1, -1), first, OV_SCREEN, -1, -1);
    }

    /** Closes the top screen (Done). */
    void closeScreen() {
        Overlay o = top();
        if (o != null && o.screen != null) popOverlay(true);
    }

    /** Key events for the top screen first (sliders, the full-screen keyboard), then Android focus. */
    private boolean screenKey(KeyEvent e) {
        Overlay o = top();
        return o != null && o.screen != null && o.screen.key(e);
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

    /** A view at design-pixel coordinates in a FrameLayout. */
    static FrameLayout.LayoutParams px(float x, float y, float w, float h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Px.i(w), Px.i(h));
        lp.leftMargin = Px.i(x);
        lp.topMargin = Px.i(y);
        return lp;
    }

    /**
     * Control Center, as in the approved design: the time, Wi-Fi and a white Control Center badge at the top right;
     * under it a tall Inputs button, Wi-Fi, Bluetooth, Sound and Picture capsules, and a row of round buttons (Search,
     * Accessibility, Screen Saver, NovaTV Settings). Each capsule opens the TV's own settings for it.
     */
    private void showControlCenter() {
        FrameLayout cc = new FrameLayout(this);
        cc.setClipChildren(false);
        cc.setClipToPadding(false);
        final float x0 = 927, w = 320;

        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setGravity(Gravity.CENTER_VERTICAL);
        TextView time = Ui.label(this, 22, Ui.SEMIBOLD, 0xFFFFFFFF);
        time.setLetterSpacing(-0.01f);
        time.setFontFeatureSettings("tnum");
        time.setShadowLayer(8, 0, 1, 0x4D000000);
        time.setText(timeText.getText());
        status.addView(time, new LinearLayout.LayoutParams(0, -2, 1f));
        int net = SystemActions.network(this);
        ImageView wifi = new ImageView(this);
        wifi.setImageDrawable(new Icon(net == 2 ? Icons.ETHERNET : net == 0 ? Icons.OFFLINE : Icons.WIFI, 0xFFFFFFFF));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(Px.i(22), Px.i(22));
        wl.rightMargin = Px.i(18);
        status.addView(wifi, wl);
        IconCircle badge = new IconCircle(this, Icons.CONTROL, 0xFFFFFFFF, 0xFFFFFFFF, GlassButton.DARK,
                GlassButton.DARK);
        badge.setIconFraction(22f / 42f);
        badge.setElevation(Px.f(8));
        status.addView(badge, new LinearLayout.LayoutParams(Px.i(42), Px.i(42)));
        cc.addView(status, px(x0, 35, w, 42));

        GlassButton inputs = ccButton(42);
        LinearLayout ic = new LinearLayout(this);
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setGravity(Gravity.CENTER);
        ImageView inputsIcon = new ImageView(this);
        Icon ii = new Icon(Icons.INPUTS, 0xFFFFFFFF);
        inputsIcon.setImageDrawable(ii);
        inputs.tint(ii, 0xFFFFFFFF, GlassButton.DARK);
        ic.addView(inputsIcon, new LinearLayout.LayoutParams(Px.i(64), Px.i(64)));
        TextView il = Ui.label(this, 17, Ui.SEMIBOLD, 0xFFFFFFFF);
        il.setText(R.string.inputs);
        inputs.tint(il, 0xFFFFFFFF, GlassButton.DARK);
        LinearLayout.LayoutParams ill = new LinearLayout.LayoutParams(-2, -2);
        ill.topMargin = Px.i(12);
        ic.addView(il, ill);
        inputs.addView(ic, new FrameLayout.LayoutParams(-1, -1));
        inputs.setContentDescription(getString(R.string.inputs));
        inputs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showInputs();
            }
        });
        float half = (w - 12) / 2f;
        cc.addView(inputs, px(x0, 93, half, 154));

        int netState = net == 1 ? R.string.net_connected : net == 2 ? R.string.net_ethernet
                : net == 3 ? R.string.net_connected : R.string.net_offline;
        GlassButton wifiPill = pill(net == 2 ? Icons.ETHERNET : net == 0 ? Icons.OFFLINE : Icons.WIFI,
                net == 0 ? 0xFFFFFFFF : 0xFF2F8BFF, false, getString(net == 2 ? R.string.ethernet : R.string.wifi),
                getString(netState), SystemActions.wifi());
        cc.addView(wifiPill, px(x0 + half + 12, 93, half, 70));
        String bt = SystemActions.bluetoothState(this);
        GlassButton btPill = pill(Icons.BLUETOOTH, 0xFFFFFFFF, true, getString(R.string.bluetooth), bt,
                SystemActions.bluetooth());
        cc.addView(btPill, px(x0 + half + 12, 177, half, 70));
        GlassButton sound = pill(Icons.SOUND, 0xFFFFFFFF, false, getString(R.string.sound),
                SystemActions.soundOutput(this), SystemActions.sound());
        cc.addView(sound, px(x0, 261, half, 70));
        GlassButton picture = pill(Icons.PICTURE, 0xFFFFFFFF, false, getString(R.string.picture),
                SystemActions.pictureMode(this), SystemActions.display());
        cc.addView(picture, px(x0 + half + 12, 261, half, 70));

        String[][] icons = {Icons.SEARCH, Icons.ACCESSIBILITY, Icons.MOON, Icons.SLIDERS};
        int[] names = {R.string.search, R.string.accessibility, R.string.screen_saver, R.string.nova_settings};
        float step = (w - 4 * 70) / 3f;
        for (int i = 0; i < 4; i++) {
            final int which = i;
            GlassButton round = ccButton(35);
            ImageView iv = new ImageView(this);
            Icon icon = new Icon(icons[i], 0xFFFFFFFF);
            iv.setImageDrawable(icon);
            round.tint(icon, 0xFFFFFFFF, GlassButton.DARK);
            round.addView(iv, new FrameLayout.LayoutParams(Px.i(i == 2 ? 28 : 30), Px.i(i == 2 ? 28 : 30),
                    Gravity.CENTER));
            round.setContentDescription(getString(names[i]));
            round.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (which == 3) {
                        popOverlay(false);
                        showSettings();
                        return;
                    }
                    boolean ok = which == 0 ? SystemActions.search(NovaActivity.this)
                            : which == 1 ? SystemActions.start(NovaActivity.this, SystemActions.accessibility())
                            : SystemActions.screenSaver(NovaActivity.this);
                    if (ok) closeAll();
                    else showToast(getString(R.string.not_on_this_tv));
                }
            });
            cc.addView(round, px(x0 + i * (70 + step), 345, 70, 70));
        }

        float[] from = center(ccButton);
        cc.setPivotX(from[0]);
        cc.setPivotY(from[1]);
        pushOverlay(cc, new FrameLayout.LayoutParams(-1, -1), inputs, OV_CONTROL, -1, -1);
    }

    /** A glass control of Control Center: frosted at rest, white with dark content when focused. */
    private GlassButton ccButton(float radius) {
        GlassButton b = new GlassButton(this, Px.f(radius));
        b.setTone(0x2BFFFFFF);
        b.focusScale(1.06f).focusLift(16);
        return b;
    }

    /** A Control Center capsule: icon, then a name over its state ("Wi-Fi / Connected"). */
    private GlassButton pill(String[] iconSpec, int iconColor, boolean badge, String title, String state,
                             final Intent intent) {
        GlassButton b = ccButton(35);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Px.i(badge ? 16 : 14), 0, Px.i(10), 0);
        if (badge) {
            IconCircle c = new IconCircle(this, iconSpec, 0x3DFFFFFF, 0x24000000, 0xFFFFFFFF, GlassButton.DARK);
            c.setIconFraction(18f / 32f);
            b.addTint(c);
            row.addView(c, new LinearLayout.LayoutParams(Px.i(32), Px.i(32)));
        } else {
            ImageView iv = new ImageView(this);
            Icon icon = new Icon(iconSpec, iconColor);
            iv.setImageDrawable(icon);
            if (iconColor == 0xFFFFFFFF) b.tint(icon, 0xFFFFFFFF, GlassButton.DARK);
            row.addView(iv, new LinearLayout.LayoutParams(Px.i(32), Px.i(32)));
        }
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.label(this, 17, Ui.SEMIBOLD, 0xFFFFFFFF);
        t.setText(title);
        b.tint(t, 0xFFFFFFFF, GlassButton.DARK);
        text.addView(t, new LinearLayout.LayoutParams(-2, -2));
        if (state != null && !state.isEmpty()) {
            TextView st = Ui.label(this, 17, Ui.SEMIBOLD, 0x9EFFFFFF);
            st.setText(state);
            b.tint(st, 0x9EFFFFFF, 0x9E1D1D1F);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
            sl.topMargin = Px.i(3);
            text.addView(st, sl);
        }
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = Px.i(12);
        row.addView(text, tl);
        b.addView(row, new FrameLayout.LayoutParams(-1, -1));
        b.setContentDescription(title);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (intent != null && SystemActions.start(NovaActivity.this, new Intent(intent))) closeAll();
                else showToast(getString(R.string.not_on_this_tv));
            }
        });
        return b;
    }

    /** HDMI and AV inputs with their connection state, then Live TV. */
    void showInputs() {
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
        int w = Px.i(360);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.START);
        lp.topMargin = Px.i(93);
        lp.leftMargin = Px.i(1247) - w;
        float[] from = center(ccButton);
        pushOverlay(p, lp, first, OV_INPUTS, from[0], from[1]);
    }

    private LinearLayout.LayoutParams rowParams(float heightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, heightDp));
        lp.bottomMargin = Ui.dp(this, 6);
        return lp;
    }

    /**
     * The context menu of a tile, as in the approved design: a glass menu centred over the tile, above a Top Row tile
     * and below a grid tile. Top Shelf Artwork, Move, Hide from Home, App Info, then Add to or Remove from Top Row and
     * Tile Artwork. {@code artwork} shows the one-level Tile Artwork submenu instead.
     */
    private void showTileMenu(final String pkg, boolean artwork) {
        final AppCatalog.App app = apps.get(pkg);
        TileView tile = tiles.get(pkg);
        if (app == null || tile == null) return;
        GlassView p = new GlassView(this, 26, true);
        p.setTone(0x2BFFFFFF);
        p.setPadding(Px.i(8), Px.i(8), Px.i(8), Px.i(8));
        p.setElevation(Px.f(18));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        View first;
        if (artwork) {
            first = artworkItems(col, pkg);
        } else {
            GlassButton shelf = menuItem(col, getString(R.string.top_shelf_artwork), Icons.ARTWORK);
            shelf.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeAll();
                    showScreen(new ArtworkScreen(NovaActivity.this, app));
                }
            });
            first = shelf;
            GlassButton move = menuItem(col, getString(R.string.move), Icons.MOVE);
            move.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeAll();
                    startMove(pkg);
                }
            });
            GlassButton hide = menuItem(col, getString(R.string.hide), Icons.HIDE);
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
            final Intent info = SystemActions.appInfo(pkg);
            if (SystemActions.resolves(this, info)) {
                GlassButton infoRow = menuItem(col, getString(R.string.app_info), Icons.INFO);
                infoRow.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (SystemActions.start(NovaActivity.this, new Intent(info))) closeAll();
                        else showToast(getString(R.string.not_on_this_tv));
                    }
                });
            }
            final boolean inDock = layout.dock.contains(pkg);
            if (inDock || !layout.dockFull()) {
                GlassButton pin = menuItem(col, getString(inDock ? R.string.unpin : R.string.pin), Icons.PIN);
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
            GlassButton art = menuItem(col, getString(R.string.tile_artwork), Icons.GRID);
            art.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    popOverlay(false);
                    showTileMenu(pkg, true);
                }
            });
        }
        p.addView(col, new FrameLayout.LayoutParams(-1, -2));

        int w = Px.i(300);
        int[] loc = new int[2];
        tile.getLocationInWindow(loc);
        float scale = tile.getScaleX();
        float cx = loc[0] + tile.getWidth() * scale / 2f;
        int x = Math.round(cx - w / 2f);
        x = Math.max(Px.i(31), Math.min(screenW - Px.i(31) - w, x));
        int items = col.getChildCount();
        int panelH = Px.i(16 + items * 50);
        boolean above = fSection == HomeLayout.DOCK;
        int tileTop = loc[1], tileBottom = loc[1] + Math.round(tile.getHeight() * scale);
        int y = above ? tileTop - Px.i(20) - panelH : tileBottom + Px.i(24);
        y = Math.max(Px.i(24), Math.min(screenH - panelH - Px.i(24), y));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.START);
        lp.leftMargin = x;
        lp.topMargin = y;
        pushOverlay(p, lp, first, OV_MENU, cx, above ? tileTop : tileBottom);
    }

    /** A menu item of the design: 48 px, its name on the left and its icon on the right. */
    private GlassButton menuItem(LinearLayout col, CharSequence text, String[] icon) {
        GlassButton r = new GlassButton(this, Px.f(18));
        r.glass(false).focusScale(1.02f).focusLift(0);
        TextView t = Ui.label(this, 17, Ui.SEMIBOLD, 0xFFFFFFFF);
        t.setText(text);
        r.tint(t, 0xFFFFFFFF, GlassButton.DARK);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, -1);
        tl.leftMargin = Px.i(18);
        tl.rightMargin = Px.i(48);
        r.addView(t, tl);
        if (icon != null) {
            ImageView iv = new ImageView(this);
            Icon ic = new Icon(icon, 0xFFFFFFFF);
            iv.setImageDrawable(ic);
            r.tint(ic, 0xFFFFFFFF, GlassButton.DARK);
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(Px.i(20), Px.i(20),
                    Gravity.END | Gravity.CENTER_VERTICAL);
            il.rightMargin = Px.i(18);
            r.addView(iv, il);
        }
        r.setContentDescription(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Px.i(48));
        if (col.getChildCount() > 0) lp.topMargin = Px.i(2);
        col.addView(r, lp);
        return r;
    }

    /** Tile Artwork: Automatic (the TV banner), App Icon, pictures in the artwork folder, or one chosen on the TV. */
    private View artworkItems(LinearLayout col, final String pkg) {
        String mode = artMode(pkg);
        GlassButton auto = menuItem(col, getString(R.string.artwork_auto),
                AppCatalog.ART_AUTO.equals(mode) ? Icons.CHECK : null);
        auto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setArtMode(pkg, AppCatalog.ART_AUTO);
            }
        });
        GlassButton icon = menuItem(col, getString(R.string.artwork_icon),
                AppCatalog.ART_ICON.equals(mode) ? Icons.CHECK : null);
        icon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setArtMode(pkg, AppCatalog.ART_ICON);
            }
        });
        List<File> pictures = Wallpapers.photos(artworkDir());
        for (int i = 0; i < pictures.size() && i < 5; i++) {
            final String id = "file:" + pictures.get(i).getName();
            GlassButton pic = menuItem(col, pictures.get(i).getName(), id.equals(mode) ? Icons.CHECK : null);
            pic.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setArtMode(pkg, id);
                }
            });
        }
        if (canPickPhoto()) {
            GlassButton choose = menuItem(col, getString(R.string.artwork_choose), Icons.ARTWORK);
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

    void setArtMode(String pkg, String mode) {
        prefs.edit().putString(K_ART + pkg, mode).apply();
        art.remove(pkg);
        forgetShelf(pkg);
        closeAll();
        refreshArt();
    }

    /**
     * An alert, in the approved design's form: a 520 px glass panel, title, short message, and stacked pill buttons,
     * the action on top and Cancel under it.
     */
    public void alert(String title, String message, String confirm, boolean destructive, final Runnable onConfirm) {
        alert(title, message, confirm, getString(R.string.cancel), destructive, onConfirm, null);
    }

    void alert(String title, String message, String confirm, String cancelText, boolean destructive,
               final Runnable onConfirm, final Runnable onCancel) {
        LinearLayout col = alertPanel(title, message);
        GlassButton ok = pillButton(confirm, true);
        if (destructive) {
            TextView t = (TextView) ok.getChildAt(0);
            ok.tint(t, 0xFFFF3B30, 0xFFFF3B30);
        }
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                popOverlay(true);
                if (onConfirm != null) onConfirm.run();
            }
        });
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, Px.i(52));
        ol.topMargin = Px.i(22);
        col.addView(ok, ol);
        GlassButton cancel = pillButton(cancelText, false);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                popOverlay(true);
                if (onCancel != null) onCancel.run();
            }
        });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, Px.i(52));
        cl.topMargin = Px.i(12);
        col.addView(cancel, cl);
        showAlertPanel(col, ok);
        top().onBack = onCancel;
    }

    /** A text field in an alert: a title, a field (masked for secrets) and Save / Cancel. */
    void prompt(String title, String message, String initial, boolean secret, final Callback<String> onSave) {
        LinearLayout col = alertPanel(title, message);
        final android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine(true);
        field.setTextColor(0xFFFFFFFF);
        field.setHintTextColor(0x80FFFFFF);
        field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Px.f(18));
        field.setTypeface(Ui.font(this, Ui.MEDIUM, false));
        field.setPadding(Px.i(20), 0, Px.i(20), 0);
        field.setBackground(roundFill(0x1FFFFFFF, Px.f(18)));
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | (secret
                ? android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS : 0));
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (initial != null) field.setText(initial);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, Px.i(56));
        fl.topMargin = Px.i(18);
        col.addView(field, fl);
        GlassButton ok = pillButton(getString(R.string.save), true);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String text = field.getText().toString();
                popOverlay(true);
                onSave.done(text);
            }
        });
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, Px.i(52));
        ol.topMargin = Px.i(18);
        col.addView(ok, ol);
        GlassButton cancel = pillButton(getString(R.string.cancel), false);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                popOverlay(true);
            }
        });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, Px.i(52));
        cl.topMargin = Px.i(12);
        col.addView(cancel, cl);
        showAlertPanel(col, field);
    }

    interface Callback<T> {
        void done(T value);
    }

    private LinearLayout alertPanel(String title, String message) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        TextView t = Ui.label(this, 24, Ui.SEMIBOLD + 100, 0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(false);
        t.setMaxLines(3);
        t.setLetterSpacing(-0.01f);
        t.setText(title);
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        if (message != null) {
            TextView m = Ui.label(this, 16, Ui.MEDIUM, 0xCCFFFFFF);
            m.setGravity(Gravity.CENTER);
            m.setSingleLine(false);
            m.setMaxLines(5);
            m.setLineSpacing(0, 1.3f);
            m.setText(message);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
            ml.topMargin = Px.i(12);
            col.addView(m, ml);
        }
        return col;
    }

    private void showAlertPanel(LinearLayout col, View first) {
        GlassView p = new GlassView(this, 34, true);
        p.setTone(0x8C3C3C42);
        p.setPadding(Px.i(34), Px.i(34), Px.i(34), Px.i(26));
        p.setElevation(Px.f(24));
        p.addView(col, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Px.i(520), -2, Gravity.CENTER);
        pushOverlay(p, lp, first, OV_ALERT, -1, -1);
    }

    /** A 52 px pill button: white (the main action) or clear glass (the other). */
    GlassButton pillButton(CharSequence text, boolean primary) {
        GlassButton b = new GlassButton(this, Px.f(26));
        b.glass(false).restFill(primary ? 0xFFFFFFFF : 0x29FFFFFF).focusScale(1.05f).focusLift(12);
        TextView t = Ui.label(this, 17, Ui.SEMIBOLD, primary ? GlassButton.DARK : 0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setText(text);
        if (primary) b.tint(t, GlassButton.DARK, GlassButton.DARK);
        else b.tint(t, 0xFFFFFFFF, GlassButton.DARK);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, -1);
        tl.leftMargin = Px.i(28);
        tl.rightMargin = Px.i(28);
        b.addView(t, tl);
        b.setContentDescription(text);
        return b;
    }

    static android.graphics.drawable.Drawable roundFill(int color, float radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    void showSettings() {
        showScreen(new SettingsScreen(this));
    }

    // ---------------------------------------------------------------------------- for the screens

    public SharedPreferences prefs() {
        return prefs;
    }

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

    public void pickPhoto() {
        try {
            startActivityForResult(pickerIntent(), REQ_PHOTO);
        } catch (RuntimeException e) {
            showToast(getString(R.string.not_on_this_tv));
        }
    }

    static Intent pickerIntent() {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
    }

    public boolean canPickPhoto() {
        return SystemActions.resolves(this, pickerIntent());
    }

    public File wallpaperDir() {
        File dir = getExternalFilesDir("wallpapers");
        if (dir == null) dir = new File(getFilesDir(), "wallpapers");
        if (!dir.exists() && !dir.mkdirs()) return dir;
        return dir;
    }

    /** Decodes a picture at about w x h in the background and hands it to {@code into} on the main thread. */
    void loadThumb(final File file, final int w, final int h, final Callback<Bitmap> into) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap b = Wallpapers.loadPhoto(file, w, h);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (b != null) into.done(b);
                    }
                });
            }
        });
    }

    /** Runs {@code work} on the background thread. */
    void background(Runnable work) {
        worker.execute(work);
    }

    void onMain(Runnable r) {
        main.post(r);
    }

    Handler handler() {
        return main;
    }

    public Bitmap sceneThumb(String name, int w, int h) {
        return Wallpapers.loadScene(this, name, w, h);
    }

    public void toast(String text) {
        showToast(text);
    }

    public int hiddenCount() {
        return hidden().size();
    }

    public void showHiddenApps() {
        prefs.edit().remove(K_HIDDEN).apply();
        closeAll();
        loadApps();
        showToast(getString(R.string.hidden_restored));
    }

    public void resetLayout() {
        prefs.edit().remove(K_DOCK).remove(K_GRID).remove(K_SEEDED).apply();
        closeAll();
        loadApps();
        showToast(getString(R.string.layout_reset_done));
    }

    public boolean homeOffered() {
        return SystemActions.isHomeOffered(this);
    }

    public boolean setHomeOffered(boolean on) {
        boolean ok = SystemActions.setHomeOffered(this, on);
        showToast(getString(!ok ? R.string.not_on_this_tv : on ? R.string.home_offered : R.string.home_withdrawn));
        return ok;
    }

    public String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Overlay o = top();
        if (o != null && o.screen != null) o.screen.resumed();
    }

    /** Opens the TV's file picker for a Top Shelf image of {@code pkg} (null: just import into the collection). */
    void pickShelfImage(String pkg) {
        artPkg = pkg;
        try {
            startActivityForResult(pickerIntent(), REQ_SHELF);
        } catch (RuntimeException e) {
            showToast(getString(R.string.not_on_this_tv));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if ((requestCode != REQ_PHOTO && requestCode != REQ_ART && requestCode != REQ_SHELF)
                || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final int kind = requestCode;
        final String pkg = artPkg;
        final Uri uri = data.getData();
        final File outDir = kind == REQ_PHOTO ? wallpaperDir() : artworkDir();
        final String name = (kind == REQ_PHOTO ? "photo-" : kind == REQ_ART ? "art-" : "picked-")
                + System.currentTimeMillis();
        final Context app = getApplicationContext();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final ImageImport.Kept kept = ImageImport.keep(app.getContentResolver(), uri, getCacheDir(), outDir,
                        name);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (kept == null) {
                            showToast(getString(R.string.photo_failed));
                        } else if (kind == REQ_ART && pkg != null) {
                            setArtMode(pkg, "file:" + kept.file.getName());
                        } else if (kind == REQ_SHELF) {
                            if (pkg != null) {
                                shelfStore.setImage(pkg, kept.file);
                                forgetShelf(pkg);
                            }
                            Overlay o = top();
                            if (o != null && o.screen != null) o.screen.resumed();
                        } else if (kind == REQ_PHOTO) {
                            prefs.edit().putString(Look.K_WALLPAPER, "file:" + kept.file.getName()).apply();
                            look.load(prefs);
                            loadWallpaper(true);
                            Overlay o = top();
                            if (o != null && o.screen != null) o.screen.resumed();
                        }
                    }
                });
            }
        });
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
                final Bitmap deep = Wallpapers.frost(b, 100);
                final Bitmap soft = Wallpapers.soften(b, blur);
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
                        wallpaperDeep = deep;
                        wallpaperSoft = soft;
                        shelfView.setWallpaperDeep(deep);
                        backdrop.setBitmap(wall, crossfade, look.ms(520));
                        applyMaterial();
                        useFrost(shelfView.current());
                        if (wasLight != look.light) {
                            applyClockLook();
                            relayout();
                            Overlay o = top();
                            if (o != null && o.screen != null) o.screen.resumed();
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
                final Bitmap soft = Wallpapers.soften(wall, blur);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        frost = f;
                        wallpaperSoft = soft;
                        frostBlur = blur;
                        // Shelves keep frost built at the old Blur: render them again.
                        forgetAllShelves();
                        useFrost(shelfView.current());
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
        String time = new SimpleDateFormat(timePattern, locale).format(now);
        timeText.setText("timedate".equals(look.clockShow)
                ? new SimpleDateFormat(datePattern, locale).format(now) + "  " + time : time);
        for (TextView t : clocks) t.setText(time);
    }

    /** A clock in a screen's sidebar, kept current while it is attached. */
    void registerClock(TextView t) {
        clocks.add(t);
        updateClock();
    }

    void unregisterClock(TextView t) {
        clocks.remove(t);
    }

    private void updateNetwork() {
        // Shown in Control Center when it opens; nothing to refresh on the Home Screen.
    }

    // ---------------------------------------------------------------------------------------- toast

    /** A short message in a glass capsule at the bottom of the screen. */
    void showToast(CharSequence text) {
        dismissToast();
        GlassView pill = new GlassView(this, 999);
        TextView t = Ui.text(this, Ui.Style.CALLOUT, look.label());
        t.setText(text);
        int ph = Ui.dp(this, 22);
        t.setPadding(ph, 0, ph, 0);
        pill.addView(t, new FrameLayout.LayoutParams(-2, -1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, Ui.dp(this, 46),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Px.i(48);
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

        static void out(View v, boolean screen, Look look, Runnable end) {
            if (screen) {
                v.animate().alpha(0f).scaleX(1.02f).scaleY(1.02f).setDuration(look.ms(220))
                        .setInterpolator(Look.EASE_OUT).withEndAction(end).start();
            } else {
                v.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(look.ms(160))
                        .setInterpolator(Look.EASE_OUT).withEndAction(end).start();
            }
        }
    }
}
