package io.github.badr375.novatv;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.view.KeyEvent;
import android.content.Intent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * NovaTV Settings, as in the approved design: the pages in a glass sidebar, the focused page's rows on the right
 * over the blurred Top Shelf. Every 0.2.0 setting is here; rows show their value and change on OK (numbers also with
 * Left and Right). Back goes from a row to the sidebar, from a sub-page to its page, then closes.
 */
final class SettingsScreen extends Screen {
    private static final int APPEARANCE = 0;
    private static final int WALLPAPER = 1;
    private static final int HOME_SCREEN = 2;
    private static final int TOP_SHELF = 3;
    private static final int GLASS = 4;
    private static final int MOTION = 5;
    private static final int CLOCK = 6;
    private static final int APPS = 7;
    private static final int HOME_APP = 8;
    private static final int TMDB = 20;
    private static final int IMPORTED = 21;

    private static final String[][] PAGE_ICONS = {Icons.HALF, Icons.ARTWORK, Icons.GRID, Icons.SHELF, Icons.GLASS,
            Icons.MOTION, Icons.CLOCK, Icons.GAMEPAD, Icons.HOME};
    private static final int[] PAGE_NAMES = {R.string.set_appearance, R.string.set_wallpaper, R.string.set_home_screen,
            R.string.set_top, R.string.set_glass, R.string.set_motion, R.string.set_clock, R.string.set_apps,
            R.string.set_home_app};

    private final SharedPreferences prefs;
    private final ShelfStore shelf;
    private final List<GlassButton> pageRows = new ArrayList<>();
    private FrameLayout content;
    private int page = -1;
    private int parentPage = -1;
    private int parentRow;

    SettingsScreen(NovaActivity a) {
        super(a);
        prefs = a.prefs();
        shelf = a.shelfStore();
    }

    @Override
    View build() {
        backdrop(false);
        content = new FrameLayout(nova);
        content.setClipChildren(false);
        addView(content, new LayoutParams(-1, -1));
        FrameLayout side = sidebar();
        header(side, badge(Icons.SLIDERS, 0xFFA1A1A6, 0xFF6E6E73), s(R.string.settings), true);
        for (int i = 0; i < PAGE_NAMES.length; i++) {
            final int p = i;
            GlassButton r = sideRow(side, 86 + i * 52, PAGE_ICONS[i], s(PAGE_NAMES[i]), null);
            r.setOnFocusChangeListener(chain(r, new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    if (has && page != p) show(p, false);
                }
            }));
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (page != p) show(p, false);
                    View f = firstRow();
                    if (f != null) f.requestFocus();
                }
            });
            pageRows.add(r);
        }
        show(APPEARANCE, false);
        return pageRows.get(0);
    }

    /** Keeps the row's own focus animation and adds {@code extra}. */
    private static View.OnFocusChangeListener chain(final GlassButton b, final View.OnFocusChangeListener extra) {
        final View.OnFocusChangeListener own = b.getOnFocusChangeListener();
        return new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                if (own != null) own.onFocusChange(v, has);
                extra.onFocusChange(v, has);
            }
        };
    }

    @Override
    boolean back() {
        View f = findFocus();
        boolean inSidebar = f != null && pageRows.contains(f);
        if (page == TMDB || page == IMPORTED) {
            int row = parentRow;
            show(parentPage, false);
            View r = rowAt(row);
            if (r != null) r.requestFocus();
            return true;
        }
        if (!inSidebar && page >= 0 && page < pageRows.size()) {
            pageRows.get(page).requestFocus();
            return true;
        }
        return false;
    }

    @Override
    boolean key(KeyEvent e) {
        // Left from a row that is not a number goes back to the sidebar's current page.
        if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT && e.getAction() == KeyEvent.ACTION_DOWN) {
            View f = findFocus();
            if (f instanceof SettingRow && !((SettingRow) f).isSlider()) {
                int p = page == TMDB || page == IMPORTED ? parentPage : page;
                if (p >= 0 && p < pageRows.size()) pageRows.get(p).requestFocus();
                return true;
            }
        }
        return false;
    }

    @Override
    void resumed() {
        if (page < 0) return;
        View f = findFocus();
        int index = rowIndex(f);
        boolean inSidebar = f != null && pageRows.contains(f);
        show(page, true);
        if (!inSidebar && index >= 0) {
            View r = rowAt(index);
            if (r != null) r.requestFocus();
        }
    }

    // ------------------------------------------------------------------------------------------ pages

    private LinearLayout rows;
    private FrameLayout cards;

    private void show(int p, boolean keepScroll) {
        page = p;
        for (int i = 0; i < pageRows.size(); i++) {
            int current = p == TMDB || p == IMPORTED ? parentPage : p;
            pageRows.get(i).setSelectedFill(i == current, 0x38FFFFFF);
        }
        content.removeAllViews();
        rows = null;
        cards = null;
        float top = 40;
        if (p == TMDB || p == IMPORTED) {
            TextView back = Ui.label(nova, 15, Ui.SEMIBOLD, 0x99FFFFFF);
            back.setText("‹ " + s(R.string.set_top));
            content.addView(back, at(293, 34, 400, 20));
            top = 64;
        }
        TextView title = Ui.label(nova, 28, Ui.SEMIBOLD + 100, WHITE);
        title.setLetterSpacing(-0.01f);
        title.setText(titleOf(p));
        content.addView(title, at(293, top, 934, 36));
        ScrollView scroll = new ScrollView(nova);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setPadding(0, Px.i(8), 0, Px.i(40));
        glassScroll(scroll);
        if (p == WALLPAPER || p == IMPORTED) {
            cards = new FrameLayout(nova);
            cards.setClipChildren(false);
            cards.setClipToPadding(false);
            scroll.addView(cards, new FrameLayout.LayoutParams(-1, -2));
        } else {
            rows = new LinearLayout(nova);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setClipChildren(false);
            rows.setClipToPadding(false);
            rows.setPadding(Px.i(6), 0, Px.i(6), 0);
            scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        }
        content.addView(scroll, at(287, top + 48, 946, 680 - top - 48));
        build(p);
    }

    private String titleOf(int p) {
        if (p == TMDB) return s(R.string.movie_database);
        if (p == IMPORTED) return s(R.string.imported_artwork);
        return s(PAGE_NAMES[p]);
    }

    private View firstRow() {
        if (rows != null && rows.getChildCount() > 0) {
            for (int i = 0; i < rows.getChildCount(); i++) if (rows.getChildAt(i).isFocusable()) return rows.getChildAt(i);
        }
        if (cards != null) {
            for (int i = 0; i < cards.getChildCount(); i++) {
                View c = cards.getChildAt(i);
                if (c instanceof Card) return ((Card) c).focusTarget();
            }
        }
        return null;
    }

    private int rowIndex(View f) {
        if (f == null) return -1;
        if (rows != null) return rows.indexOfChild(f);
        if (cards != null) {
            for (int i = 0; i < cards.getChildCount(); i++) {
                View c = cards.getChildAt(i);
                if (c instanceof Card && ((Card) c).focusTarget() == f) return i;
            }
        }
        return -1;
    }

    private View rowAt(int i) {
        if (rows != null && i >= 0 && i < rows.getChildCount()) return rows.getChildAt(i);
        if (cards != null && i >= 0 && i < cards.getChildCount() && cards.getChildAt(i) instanceof Card) {
            return ((Card) cards.getChildAt(i)).focusTarget();
        }
        return firstRow();
    }

    private void build(int p) {
        switch (p) {
            case APPEARANCE:
                choice(R.string.set_appearance, null, Look.K_APPEARANCE, Look.APPEARANCES,
                        new int[]{R.string.appearance_auto, R.string.appearance_dark, R.string.appearance_light},
                        true, true);
                footer(R.string.appearance_footer);
                SettingRow restore = row(s(R.string.restore_defaults), s(R.string.restore_sub));
                restore.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        nova.alert(s(R.string.restore_title), s(R.string.restore_message), s(R.string.restore_confirm),
                                false, new Runnable() {
                                    @Override
                                    public void run() {
                                        Look.restoreDefaults(prefs);
                                        look.load(prefs);
                                        nova.lookChanged(true, true, true);
                                        show(APPEARANCE, true);
                                    }
                                });
                    }
                });
                break;
            case WALLPAPER:
                wallpapers();
                break;
            case HOME_SCREEN:
                number(R.string.set_columns, Look.K_COLUMNS, LookMath.MIN_COLUMNS, LookMath.MAX_COLUMNS, 1,
                        look.columns, null, true);
                number(R.string.set_tile_size, Look.K_TILE_SIZE, 0, 100, 10, look.tileSize, "%", true);
                number(R.string.set_spacing, Look.K_SPACING, 0, 100, 10, look.spacing, "%", true);
                number(R.string.set_radius, Look.K_RADIUS, 0, 100, 10, look.radius, "%", true);
                choice(R.string.set_shape, null, Look.K_SHAPE, Look.SHAPES,
                        new int[]{R.string.shape_classic, R.string.shape_wide}, true, false);
                choice(R.string.set_names, null, Look.K_NAMES, Look.NAMES,
                        new int[]{R.string.names_focus, R.string.names_always, R.string.names_never}, true, false);
                choice(R.string.set_dock, null, Look.K_DOCK, Look.DOCKS,
                        new int[]{R.string.dock_glass, R.string.dock_clear, R.string.dock_none}, true, false);
                break;
            case TOP_SHELF:
                topShelf();
                break;
            case GLASS:
                choice(R.string.set_glass_variant, s(R.string.glass_variant_sub), Look.K_GLASS, Look.GLASSES,
                        new int[]{R.string.glass_regular, R.string.glass_clear}, false, false);
                choice(R.string.set_rendering, s(R.string.rendering_sub), Look.K_RENDER, Look.RENDERS,
                        new int[]{R.string.rendering_auto, R.string.rendering_full, R.string.rendering_optimized},
                        false, false);
                performance();
                number(R.string.set_transparency, Look.K_TRANSPARENCY, 0, 100, 10, look.transparency, "%", false);
                number(R.string.set_blur, Look.K_BLUR, 0, 100, 10, look.blur, "%", false);
                toggle(R.string.set_edges, Look.K_EDGES, look.edges);
                footer(R.string.glass_footer);
                break;
            case MOTION:
                number(R.string.set_speed, Look.K_SPEED, 0, 100, 10, look.speed, "speed", false);
                number(R.string.set_zoom, Look.K_ZOOM, 0, 100, 10, look.zoom, "zoom", false);
                toggle(R.string.set_sweep, Look.K_SWEEP, look.sweep);
                toggle(R.string.set_shadows, Look.K_SHADOWS, look.shadows);
                toggle(R.string.set_reduce_motion, Look.K_REDUCE_MOTION, look.reduceMotion);
                footer(R.string.motion_footer);
                break;
            case CLOCK:
                choice(R.string.set_clock_show, null, Look.K_CLOCK_SHOW, Look.CLOCK_SHOWS,
                        new int[]{R.string.clock_show_both, R.string.clock_show_time, R.string.off}, true, false);
                choice(R.string.set_clock_place, null, Look.K_CLOCK_PLACE, Look.CLOCK_PLACES,
                        new int[]{R.string.place_right, R.string.place_left}, true, false);
                choice(R.string.set_clock_format, null, Look.K_CLOCK, Look.CLOCK_FORMATS,
                        new int[]{R.string.clock_auto, R.string.clock_12, R.string.clock_24}, false, false);
                choice(R.string.set_clock_weight, null, Look.K_CLOCK_WEIGHT, Look.CLOCK_WEIGHTS,
                        new int[]{R.string.weight_regular, R.string.weight_medium, R.string.weight_semibold}, true,
                        false);
                break;
            case APPS:
                apps();
                break;
            case HOME_APP:
                homeApp();
                break;
            case TMDB:
                tmdb();
                break;
            case IMPORTED:
                imported();
                break;
            default:
                break;
        }
    }

    // ----------------------------------------------------------------------------------- row kinds

    private SettingRow row(CharSequence name, CharSequence sub) {
        SettingRow r = new SettingRow(nova, name, sub);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (rows.getChildCount() > 0) lp.topMargin = Px.i(10);
        rows.addView(r, lp);
        return r;
    }

    private void footer(int text) {
        TextView t = Ui.label(nova, 13, Ui.MEDIUM, 0x99FFFFFF);
        t.setSingleLine(false);
        t.setMaxLines(4);
        t.setLineSpacing(0, 1.3f);
        t.setText(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Px.i(10);
        lp.leftMargin = Px.i(22);
        lp.rightMargin = Px.i(22);
        rows.addView(t, lp);
    }

    private static String name(SettingsScreen s, List<String> values, String current, int[] names) {
        int i = values.indexOf(current);
        return i >= 0 && i < names.length ? s.s(names[i]) : "";
    }

    /** A value that changes on each OK, tvOS-style. */
    private void choice(int titleId, CharSequence sub, final String key, final List<String> values, final int[] names,
                        final boolean layout, final boolean wallpaper) {
        final SettingRow r = row(s(titleId), sub);
        r.value(name(this, values, look.get(prefs, key, values), names));
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String now = look.get(prefs, key, values);
                String next = LookMath.cycle(values, now);
                prefs.edit().putString(key, next).apply();
                look.load(prefs);
                r.value(name(SettingsScreen.this, values, next, names));
                nova.lookChanged(layout, wallpaper, false);
            }
        });
    }

    private void toggle(int titleId, final String key, boolean current) {
        final SettingRow r = row(s(titleId), null);
        r.value(s(current ? R.string.on : R.string.off));
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !prefs.getBoolean(key, keyDefault(key));
                prefs.edit().putBoolean(key, next).apply();
                look.load(prefs);
                r.value(s(next ? R.string.on : R.string.off));
                nova.lookChanged(false, false, false);
            }
        });
    }

    private static boolean keyDefault(String key) {
        return !Look.K_REDUCE_MOTION.equals(key);
    }

    /** {@code unit}: null shows the number, "%" a percentage, "speed" and "zoom" a multiplier. */
    private void number(int titleId, final String key, int min, int max, int step, int current, final String unit,
                        final boolean layout) {
        final SettingRow r = row(s(titleId), null);
        r.value(format(current, unit));
        r.slider(min, max, step, current, new SettingRow.Slide() {
            @Override
            public void moved(int v) {
                prefs.edit().putInt(key, v).apply();
                look.load(prefs);
                r.value(format(v, unit));
                nova.lookChanged(layout, false, false);
            }
        });
    }

    private static String format(int v, String unit) {
        if (unit == null) return Integer.toString(v);
        if ("speed".equals(unit)) return String.format(java.util.Locale.ROOT, "%.1f×", 1f / LookMath.durationScale(v));
        if ("zoom".equals(unit)) return String.format(java.util.Locale.ROOT, "%.2f×", LookMath.focusScale(v));
        return v + "%";
    }

    /** A Top Shelf value: stored, and every rendered Top Shelf drawn again. */
    private void shelfChoice(int titleId, final String key, final List<String> values, final int[] names) {
        final SettingRow r = row(s(titleId), null);
        r.value(name(this, values, shelf.get(key, values), names));
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String next = LookMath.cycle(values, shelf.get(key, values));
                shelf.put(key, next);
                r.value(name(SettingsScreen.this, values, next, names));
                nova.forgetAllShelves();
                nova.lookChanged(false, false, false);
            }
        });
    }

    private SettingRow nav(CharSequence name, CharSequence sub, CharSequence value, final int target) {
        final SettingRow r = row(name, sub);
        r.value(value).chevron(true);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                parentPage = page;
                parentRow = rows.indexOfChild(r);
                show(target, false);
                View f = firstRow();
                if (f != null) f.requestFocus();
            }
        });
        return r;
    }

    // -------------------------------------------------------------------------------------- pages

    private void topShelf() {
        shelfChoice(R.string.shelf_artwork, ShelfStore.K_MODE, ShelfOptions.MODES,
                new int[]{R.string.per_app, R.string.set_wallpaper, R.string.app_banner});
        shelfChoice(R.string.shelf_fallback, ShelfStore.K_FALLBACK, ShelfOptions.FALLBACKS,
                new int[]{R.string.use_scenery, R.string.use_app_banner, R.string.use_wallpaper});
        shelfChoice(R.string.shelf_titles, ShelfStore.K_TITLES, ShelfOptions.TITLES,
                new int[]{R.string.on, R.string.off});
        final SettingRow motion = row(s(R.string.set_motion), null);
        motion.value(s(shelf.panning() ? R.string.slow_pan : R.string.still));
        motion.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String next = LookMath.cycle(ShelfOptions.MOTIONS, shelf.get(ShelfStore.K_MOTION, ShelfOptions.MOTIONS));
                shelf.put(ShelfStore.K_MOTION, next);
                motion.value(s(shelf.panning() ? R.string.slow_pan : R.string.still));
            }
        });
        shelfChoice(R.string.dimming, ShelfStore.K_DIM, ShelfOptions.DIMS,
                new int[]{R.string.low, R.string.off, R.string.medium});
        nav(s(R.string.movie_database), s(R.string.tmdb_row_sub), s(shelf.tmdbOn() ? R.string.on : R.string.off),
                TMDB);
        int count = shelf.images().size();
        nav(s(R.string.imported_artwork), null, getResources().getQuantityString(R.plurals.images, count, count),
                IMPORTED);
        SettingRow reset = row(s(R.string.reset_shelf), null).destructive();
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.alert(s(R.string.reset_shelf_title), s(R.string.reset_shelf_message), s(R.string.reset),
                        true, new Runnable() {
                            @Override
                            public void run() {
                                shelf.resetAll();
                                nova.forgetAllShelves();
                                nova.showToast(s(R.string.reset_shelf_done));
                            }
                        });
            }
        });
    }

    private void tmdb() {
        final SecretStore secrets = new SecretStore(nova);
        final SettingRow on = row(s(R.string.movie_database), s(R.string.tmdb_on_sub));
        on.value(s(shelf.tmdbOn() ? R.string.on : R.string.off));
        on.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shelf.setTmdbOn(!shelf.tmdbOn());
                on.value(s(shelf.tmdbOn() ? R.string.on : R.string.off));
                nova.streamChanged();
            }
        });
        final SettingRow token = row(s(R.string.tmdb_token), s(R.string.tmdb_token_sub));
        String current = secrets.get();
        token.value(current != null ? Tmdb.masked(current) : s(R.string.not_set));
        token.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.prompt(s(R.string.tmdb_token), s(R.string.tmdb_token_help), null, true,
                        new NovaActivity.Callback<String>() {
                            @Override
                            public void done(String value) {
                                String t = value == null ? "" : value.trim();
                                if (t.isEmpty()) return;
                                if (!Tmdb.looksValid(t)) {
                                    nova.showToast(s(R.string.tmdb_token_invalid));
                                    return;
                                }
                                secrets.put(t);
                                nova.streamChanged();
                                show(TMDB, true);
                            }
                        });
            }
        });
        if (current != null) {
            SettingRow remove = row(s(R.string.tmdb_remove_token), null).destructive();
            remove.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    secrets.clear();
                    nova.streamChanged();
                    show(TMDB, true);
                }
            });
        }
        final SettingRow stream = row(s(R.string.stream_art), s(R.string.stream_art_sub));
        stream.value(s(prefs.getBoolean(ShelfStore.K_STREAM, true) ? R.string.on : R.string.off));
        stream.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !prefs.getBoolean(ShelfStore.K_STREAM, true);
                prefs.edit().putBoolean(ShelfStore.K_STREAM, next).apply();
                stream.value(s(next ? R.string.on : R.string.off));
                nova.streamChanged();
            }
        });
        shelfChoice(R.string.search, ShelfStore.K_SCOPE, ShelfOptions.SCOPES,
                new int[]{R.string.movies_and_tv, R.string.movies, R.string.tv_shows});
        shelfChoice(R.string.language, ShelfStore.K_LANG, ShelfOptions.LANGUAGES,
                new int[]{R.string.device_language, R.string.english});
        long[] d = shelf.downloaded();
        if (shelf.streamDir() != null) {
            long[] u = StreamArt.usage(shelf.streamDir());
            d[0] += u[0];
            d[1] += u[1];
        }
        row(s(R.string.downloaded_artwork), s(R.string.downloaded_sub)).value(
                getResources().getQuantityString(R.plurals.images, (int) d[0], (int) d[0]) + " · "
                        + ShelfStore.size(d[1])).setFocusable(true);
        SettingRow clear = row(s(R.string.clear_downloaded), null).destructive();
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.alert(s(R.string.clear_downloaded_title), s(R.string.clear_downloaded_message), s(R.string.clear),
                        true, new Runnable() {
                            @Override
                            public void run() {
                                shelf.clearDownloaded();
                                if (shelf.streamDir() != null) StreamArt.clear(shelf.streamDir());
                                nova.streamChanged();
                                show(TMDB, true);
                            }
                        });
            }
        });
        LinearLayout notice = new LinearLayout(nova);
        notice.setOrientation(LinearLayout.HORIZONTAL);
        notice.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(nova);
        logo.setImageResource(R.drawable.tmdb_logo);
        logo.setAdjustViewBounds(true);
        logo.setContentDescription("TMDB");
        notice.addView(logo, new LinearLayout.LayoutParams(-2, Px.i(30)));
        TextView n = Ui.label(nova, 13, Ui.MEDIUM, 0x99FFFFFF);
        n.setSingleLine(false);
        n.setText(R.string.tmdb_notice);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.leftMargin = Px.i(14);
        notice.addView(n, nl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Px.i(18);
        lp.leftMargin = Px.i(4);
        rows.addView(notice, lp);
    }

    /** What this TV measured: frame times while NovaTV moved, and memory now. OK starts a new measurement. */
    private void performance() {
        final SettingRow r = row(s(R.string.performance), null);
        showPerformance(r);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (nova.perf() != null) nova.perf().reset();
                showPerformance(r);
                nova.showToast(s(R.string.performance_reset));
            }
        });
    }

    private void showPerformance(SettingRow r) {
        float[] f = nova.perf() != null ? nova.perf().frames() : new float[]{0, 0, 0, 0, 0};
        float[] m = PerfMonitor.memory();
        String mode = s(Glass.lensing() ? R.string.rendering_full : R.string.rendering_optimized)
                + (Glass.degraded() ? " (" + s(R.string.rendering_auto_slow) + ")" : "");
        if (f[0] < 30) {
            r.value(mode);
            r.setSubtitle(s(R.string.performance_none, Math.round(m[0]), Math.round(m[1])));
        } else {
            r.value(String.format(java.util.Locale.getDefault(), "%.1f ms", f[1]));
            r.setSubtitle(s(R.string.performance_sub, Math.round(f[0]), f[1], f[2], f[3], f[4], Math.round(m[0]),
                    Math.round(m[1]), Math.round(m[2]), mode));
        }
    }

    private void apps() {
        int hidden = nova.hiddenCount();
        if (hidden > 0) {
            SettingRow unhide = row(s(R.string.show_hidden, hidden), null);
            unhide.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nova.showHiddenApps();
                    show(APPS, true);
                }
            });
        }
        SettingRow reset = row(s(R.string.reset_layout), null).destructive();
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.alert(s(R.string.reset_layout_title), s(R.string.reset_layout_message), s(R.string.reset_layout),
                        true, new Runnable() {
                            @Override
                            public void run() {
                                nova.resetLayout();
                            }
                        });
            }
        });
        footer(R.string.apps_footer);
    }

    private void homeApp() {
        final SettingRow home = row(s(R.string.offer_home), s(R.string.offer_home_sub));
        home.value(s(nova.homeOffered() ? R.string.on : R.string.off));
        home.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (nova.homeOffered()) {
                    if (nova.setHomeOffered(false)) home.value(s(R.string.off));
                    return;
                }
                nova.alert(s(R.string.home_alert_title), s(R.string.home_alert_message), s(R.string.home_alert_ok),
                        false, new Runnable() {
                            @Override
                            public void run() {
                                if (nova.setHomeOffered(true)) home.value(s(R.string.on));
                            }
                        });
            }
        });
        homeButton();
        system(R.string.tv_settings, SystemActions.settings());
        googleTv();
        system(R.string.manage_apps, SystemActions.apps());
        TextView about = Ui.label(nova, 13, Ui.MEDIUM, 0x99FFFFFF);
        about.setSingleLine(false);
        about.setText(s(R.string.about, nova.version()));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Px.i(14);
        lp.leftMargin = Px.i(22);
        rows.addView(about, lp);
    }

    /** The optional Home helper: its state (switched on in the TV's Accessibility settings) and its two options. */
    private void homeButton() {
        final boolean on = HomeButton.enabled(nova);
        final SettingRow r = row(s(R.string.home_button), s(R.string.home_button_sub));
        r.value(s(on ? R.string.on : R.string.off));
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (HomeButton.enabled(nova)) {
                    nova.alert(s(R.string.home_button_off_title), s(R.string.home_button_off_message),
                            s(R.string.turn_off), true, new Runnable() {
                                @Override
                                public void run() {
                                    HomeButton.send(nova, HomeButton.ACTION_OFF);
                                    r.value(s(R.string.off));
                                    r.postDelayed(new Runnable() {
                                        @Override
                                        public void run() {
                                            resumed();
                                        }
                                    }, 600);
                                }
                            });
                    return;
                }
                nova.alert(s(R.string.home_button_on_title), s(R.string.home_button_on_message),
                        s(R.string.home_button_open), false, new Runnable() {
                            @Override
                            public void run() {
                                Intent a = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
                                if (!SystemActions.resolves(nova, a) || !SystemActions.start(nova, a)) {
                                    nova.alert(s(R.string.home_button), s(R.string.home_button_adb,
                                            HomeButton.shortName(nova)), s(R.string.done), false, null);
                                }
                            }
                        });
            }
        });
        if (!on) return;
        final HomeRules.Options o = HomeButton.options(nova);
        final SettingRow power = row(s(R.string.power_on_home), s(R.string.power_on_home_sub));
        power.value(s(o.powerOn ? R.string.on : R.string.off));
        power.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                o.powerOn = !o.powerOn;
                HomeButton.save(nova, o);
                power.value(s(o.powerOn ? R.string.on : R.string.off));
            }
        });
        final SettingRow key = row(s(R.string.home_response), s(R.string.home_response_sub));
        key.value(s(o.instant ? R.string.home_instant : R.string.home_standard));
        key.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                o.instant = !o.instant;
                HomeButton.save(nova, o);
                key.value(s(o.instant ? R.string.home_instant : R.string.home_standard));
            }
        });
    }

    /** Google TV's home screen, which the Home helper then leaves on screen until another app opens. */
    private void googleTv() {
        final Intent stock = SystemActions.stockHome(nova);
        if (stock == null || !SystemActions.resolves(nova, stock)) return;
        SettingRow r = row(s(R.string.google_tv), null).chevron(true);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean helper = HomeButton.enabled(nova);
                if (helper) HomeButton.send(nova, HomeButton.ACTION_PASS);
                if (!SystemActions.start(nova, new Intent(stock))) {
                    nova.showToast(s(R.string.not_on_this_tv));
                } else if (helper) {
                    nova.showToast(s(R.string.google_tv_stays));
                }
            }
        });
    }

    /** A shortcut to one of the TV's own screens (Control Center's 0.2.0 round buttons live here now). */
    private void system(int name, final android.content.Intent intent) {
        if (intent == null || !SystemActions.resolves(nova, intent)) return;
        SettingRow r = row(s(name), null).chevron(true);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!SystemActions.start(nova, new android.content.Intent(intent))) {
                    nova.showToast(s(R.string.not_on_this_tv));
                }
            }
        });
    }

    // -------------------------------------------------------------------------------------- card pages

    private int cardCount;

    private Card card(String title, String meta) {
        Card c = new Card(nova);
        c.text(title, meta);
        int i = cardCount++;
        cards.addView(c, at(6 + (i % 4) * Card.PITCH_X, 14 + (i / 4) * 178f, Card.W, 170));
        return c;
    }

    private void wallpapers() {
        cardCount = 0;
        final List<Card> all = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        int tw = Px.i(Card.W), th = Px.i(Card.H);
        for (String name : LookMath.WALLPAPERS) {
            String id = "wall:" + name;
            Card c = card(Wallpapers.name(nova, id), s(R.string.scene));
            c.image(nova.sceneThumb(name, tw, th));
            all.add(c);
            ids.add(id);
        }
        File dir = nova.wallpaperDir();
        for (File f : Wallpapers.photos(dir)) {
            final Card c = card(f.getName(), s(R.string.wallpaper_photo));
            nova.loadThumb(f, tw, th, new NovaActivity.Callback<Bitmap>() {
                @Override
                public void done(Bitmap b) {
                    c.image(b);
                }
            });
            all.add(c);
            ids.add("file:" + f.getName());
        }
        for (int i = 0; i < all.size(); i++) {
            final String id = ids.get(i);
            final Card c = all.get(i);
            c.ticked(id.equals(look.wallpaper));
            c.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    for (Card o : all) o.ticked(o == c);
                    prefs.edit().putString(Look.K_WALLPAPER, id).apply();
                    look.load(prefs);
                    nova.lookChanged(false, true, true);
                }
            });
        }
        Card importCard = card(s(R.string.import_images), s(R.string.import_sub)).tool(Icons.UPLOAD,
                s(R.string.import_images));
        importCard.onClick(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.showScreen(new ImportScreen(nova, ImportScreen.TARGET_WALLPAPER, null));
            }
        });
        if (nova.canPickPhoto()) {
            Card pick = card(s(R.string.add_photo), s(R.string.file_picker)).tool(Icons.FOLDER, s(R.string.add_photo));
            pick.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nova.pickPhoto();
                }
            });
        }
    }

    private void imported() {
        cardCount = 0;
        int tw = Px.i(Card.W), th = Px.i(Card.H);
        Card importCard = card(s(R.string.import_images), s(R.string.import_sub)).tool(Icons.UPLOAD,
                s(R.string.import_images));
        importCard.onClick(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.showScreen(new ImportScreen(nova, ImportScreen.TARGET_COLLECTION, null));
            }
        });
        for (final File f : shelf.images()) {
            final Card c = card(f.getName(), f.getName().startsWith("tmdb-") ? s(R.string.tmdb_backdrop)
                    : s(R.string.imported_image));
            nova.loadThumb(f, tw, th, new NovaActivity.Callback<Bitmap>() {
                @Override
                public void done(Bitmap b) {
                    c.image(b);
                }
            });
            c.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nova.alert(s(R.string.delete_image_title, f.getName()), s(R.string.delete_image_message),
                            s(R.string.delete), true, new Runnable() {
                                @Override
                                public void run() {
                                    shelf.delete(f);
                                    nova.forgetAllShelves();
                                    show(IMPORTED, true);
                                }
                            });
                }
            });
        }
    }
}
