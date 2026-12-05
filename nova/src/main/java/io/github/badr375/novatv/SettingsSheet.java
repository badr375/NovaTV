package io.github.badr375.novatv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * NovaTV Settings, laid out like tvOS Settings: a list of rows with their current value; a row opens a page, flips a
 * switch, cycles a value or moves a slider with Left and Right. The sheet sits on the right so the Home Screen stays
 * visible beside it: every change shows there at once. Back goes up a page, then closes.
 */
final class SettingsSheet {
    interface Host {
        SharedPreferences prefs();

        /** Something in {@link Look} changed: re-read and re-apply. {@code heavy} work (new bitmaps) may be deferred. */
        void lookChanged(boolean layout, boolean wallpaper, boolean heavy);

        void pickPhoto();

        boolean canPickPhoto();

        File wallpaperDir();

        void loadThumb(File file, int w, int h, Swatch into);

        Bitmap sceneThumb(String name, int w, int h);

        void alert(String title, String message, String confirm, boolean destructive, Runnable onConfirm);

        void toast(String text);

        int hiddenCount();

        void showHiddenApps();

        void resetLayout();

        boolean homeOffered();

        boolean setHomeOffered(boolean on);

        String version();
    }

    private static final int ROOT = 0;
    private static final int APPEARANCE = 1;
    private static final int WALLPAPER = 2;
    private static final int HOME_SCREEN = 3;
    private static final int TOP = 4;
    private static final int GLASS = 5;
    private static final int MOTION = 6;
    private static final int CLOCK = 7;
    private static final int APPS = 8;
    private static final int HOME_APP = 9;

    private final Context c;
    private final Host host;
    private final Look look = Look.get();
    private final GlassView sheet;
    private final TextView title;
    private final FrameLayout pages;
    private final Deque<Integer> stack = new ArrayDeque<>();
    private final Deque<Integer> focusStack = new ArrayDeque<>();
    private LinearLayout rows;

    SettingsSheet(Context context, Host host) {
        this.c = context;
        this.host = host;
        sheet = new GlassView(c, 32);
        int pad = Ui.dp(c, 14);
        sheet.setPadding(pad, Ui.dp(c, 20), pad, pad);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        title = Ui.text(c, Ui.Style.TITLE3, look.label());
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.bottomMargin = Ui.dp(c, 14);
        col.addView(title, tl);
        pages = new FrameLayout(c);
        pages.setClipChildren(false);
        pages.setClipToPadding(false);
        col.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1f));
        sheet.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    View view() {
        return sheet;
    }

    /** Builds the first page; returns the view to focus. */
    View open() {
        stack.clear();
        focusStack.clear();
        return show(ROOT, 0, 0);
    }

    /** Back: up a page. False at the top, where the caller closes the sheet. */
    boolean back() {
        if (stack.size() <= 1) return false;
        stack.pop();
        int page = stack.pop();
        int focusIndex = focusStack.isEmpty() ? 0 : focusStack.pop();
        View f = show(page, -1, focusIndex);
        if (f != null) f.requestFocus();
        return true;
    }

    private void push(int page) {
        View focused = rows != null ? rows.findFocus() : null;
        int index = 0;
        if (focused != null && rows != null) {
            View child = focused;
            while (child.getParent() != rows && child.getParent() instanceof View) child = (View) child.getParent();
            index = Math.max(0, rows.indexOfChild(child));
        }
        focusStack.push(index);
        View f = show(page, 1, 0);
        if (f != null) f.requestFocus();
    }

    /** Re-reads colours after an appearance change: the sheet is rebuilt in place on the same page. */
    void refresh() {
        title.setTextColor(look.label());
        if (stack.isEmpty()) return;
        int page = stack.pop();
        View focused = rows != null ? rows.findFocus() : null;
        int index = 0;
        if (focused != null) {
            View child = focused;
            while (child.getParent() != rows && child.getParent() instanceof View) child = (View) child.getParent();
            index = Math.max(0, rows.indexOfChild(child));
        }
        View f = show(page, 0, index);
        if (f != null) f.requestFocus();
    }

    /** Shows a page; direction 1 slides in from the right, -1 from the left, 0 swaps in place. */
    private View show(int page, int direction, int focusIndex) {
        stack.push(page);
        title.setText(titleOf(page));
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setSmoothScrollingEnabled(true);
        int edge = Ui.dp(c, 4);
        rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.setPadding(edge, edge, edge, Ui.dp(c, 12));
        scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        build(page);
        final View old = pages.getChildCount() > 0 ? pages.getChildAt(pages.getChildCount() - 1) : null;
        pages.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        float shift = Ui.dp(c, 36);
        if (old != null) {
            if (direction == 0) {
                pages.removeView(old);
            } else {
                old.animate().alpha(0f).translationX(-direction * shift).setDuration(look.ms(200))
                        .setInterpolator(Look.EASE_OUT).withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                pages.removeView(old);
                            }
                        }).start();
                scroll.setAlpha(0f);
                scroll.setTranslationX(direction * shift);
                scroll.animate().alpha(1f).translationX(0).setDuration(look.ms(280)).setInterpolator(Look.SHEET).start();
            }
        }
        View target = null;
        int seen = 0;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View child = rows.getChildAt(i);
            View f = firstFocusable(child);
            if (f == null) continue;
            if (target == null) target = f;
            if (i >= focusIndex && seen == 0) {
                target = f;
                seen = 1;
            }
        }
        return target;
    }

    private static View firstFocusable(View v) {
        if (v.isFocusable() && v.getVisibility() == View.VISIBLE) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = firstFocusable(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    private String titleOf(int page) {
        switch (page) {
            case APPEARANCE:
                return s(R.string.set_appearance);
            case WALLPAPER:
                return s(R.string.set_wallpaper);
            case HOME_SCREEN:
                return s(R.string.set_home_screen);
            case TOP:
                return s(R.string.set_top);
            case GLASS:
                return s(R.string.set_glass);
            case MOTION:
                return s(R.string.set_motion);
            case CLOCK:
                return s(R.string.set_clock);
            case APPS:
                return s(R.string.set_apps);
            case HOME_APP:
                return s(R.string.set_home_app);
            default:
                return s(R.string.nova_settings);
        }
    }

    private String s(int id) {
        return c.getString(id);
    }

    // ------------------------------------------------------------------------------------------ pages

    private void build(int page) {
        switch (page) {
            case APPEARANCE:
                choices(Look.K_APPEARANCE, Look.APPEARANCES, new int[]{R.string.appearance_auto,
                        R.string.appearance_dark, R.string.appearance_light}, look.appearance, false, true);
                footer(R.string.appearance_footer);
                break;
            case WALLPAPER:
                wallpapers();
                break;
            case HOME_SCREEN:
                slider(R.string.set_columns, LookMath.MIN_COLUMNS, LookMath.MAX_COLUMNS, 1, look.columns,
                        Look.K_COLUMNS, true, null);
                slider(R.string.set_tile_size, 0, 100, 10, look.tileSize, Look.K_TILE_SIZE, true, "%");
                slider(R.string.set_spacing, 0, 100, 10, look.spacing, Look.K_SPACING, true, "%");
                slider(R.string.set_radius, 0, 100, 10, look.radius, Look.K_RADIUS, true, "%");
                cycle(R.string.set_shape, Look.K_SHAPE, Look.SHAPES,
                        new int[]{R.string.shape_wide, R.string.shape_classic}, true);
                cycle(R.string.set_names, Look.K_NAMES, Look.NAMES,
                        new int[]{R.string.names_focus, R.string.names_always, R.string.names_never}, true);
                break;
            case TOP:
                toggle(R.string.set_top_shelf, Look.K_TOP_SHELF, look.topShelf, true);
                footer(R.string.top_shelf_footer);
                cycle(R.string.set_dock, Look.K_DOCK, Look.DOCKS,
                        new int[]{R.string.dock_glass, R.string.dock_clear, R.string.dock_none}, true);
                break;
            case GLASS:
                slider(R.string.set_transparency, 0, 100, 10, look.transparency, Look.K_TRANSPARENCY, false, "%");
                slider(R.string.set_blur, 0, 100, 10, look.blur, Look.K_BLUR, false, "%");
                toggle(R.string.set_edges, Look.K_EDGES, look.edges, false);
                footer(R.string.glass_footer);
                break;
            case MOTION:
                slider(R.string.set_speed, 0, 100, 10, look.speed, Look.K_SPEED, false, "speed");
                slider(R.string.set_zoom, 0, 100, 10, look.zoom, Look.K_ZOOM, false, "zoom");
                toggle(R.string.set_sweep, Look.K_SWEEP, look.sweep, false);
                toggle(R.string.set_shadows, Look.K_SHADOWS, look.shadows, false);
                toggle(R.string.set_reduce_motion, Look.K_REDUCE_MOTION, look.reduceMotion, false);
                footer(R.string.motion_footer);
                break;
            case CLOCK:
                cycle(R.string.set_clock_show, Look.K_CLOCK_SHOW, Look.CLOCK_SHOWS,
                        new int[]{R.string.clock_show_both, R.string.clock_show_time, R.string.off}, true);
                cycle(R.string.set_clock_place, Look.K_CLOCK_PLACE, Look.CLOCK_PLACES,
                        new int[]{R.string.place_right, R.string.place_left}, true);
                cycle(R.string.set_clock_format, Look.K_CLOCK, Look.CLOCK_FORMATS,
                        new int[]{R.string.clock_auto, R.string.clock_12, R.string.clock_24}, false);
                cycle(R.string.set_clock_weight, Look.K_CLOCK_WEIGHT, Look.CLOCK_WEIGHTS,
                        new int[]{R.string.weight_regular, R.string.weight_medium, R.string.weight_semibold}, true);
                break;
            case APPS: {
                int hidden = host.hiddenCount();
                if (hidden > 0) {
                    Control unhide = row(c.getString(R.string.show_hidden, hidden), null, Glyph.EYE);
                    unhide.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            host.showHiddenApps();
                        }
                    });
                }
                Control reset = row(s(R.string.reset_layout), null, 0);
                reset.setDestructive(true);
                reset.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.alert(s(R.string.reset_layout_title),
                                                s(R.string.reset_layout_message), s(R.string.reset_layout), true, new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        host.resetLayout();
                                                    }
                                                });
                    }
                });
                footer(R.string.apps_footer);
                break;
            }
            case HOME_APP: {
                final Control home = row(s(R.string.offer_home), null, 0);
                home.setSwitch(host.homeOffered());
                home.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (host.homeOffered()) {
                            if (host.setHomeOffered(false)) home.setSwitch(false);
                            return;
                        }
                        host.alert(s(R.string.home_alert_title), s(R.string.home_alert_message), s(R.string.home_alert_ok),
                                false, new Runnable() {
                                    @Override
                                    public void run() {
                                        if (host.setHomeOffered(true)) home.setSwitch(true);
                                    }
                                });
                    }
                });
                footer(R.string.offer_home_sub);
                break;
            }
            default:
                root();
                break;
        }
    }

    private void root() {
        nav(APPEARANCE, R.string.set_appearance, valueName(Look.APPEARANCES, look.appearance,
                new int[]{R.string.appearance_auto, R.string.appearance_dark, R.string.appearance_light}));
        nav(WALLPAPER, R.string.set_wallpaper, Wallpapers.name(c, look.wallpaper));
        nav(HOME_SCREEN, R.string.set_home_screen, c.getString(R.string.columns_value, look.columns));
        nav(TOP, R.string.set_top, look.topShelf ? s(R.string.on) : s(R.string.off));
        nav(GLASS, R.string.set_glass, null);
        nav(MOTION, R.string.set_motion, look.reduceMotion ? s(R.string.set_reduce_motion) : null);
        nav(CLOCK, R.string.set_clock, null);
        nav(APPS, R.string.set_apps, null);
        nav(HOME_APP, R.string.set_home_app, host.homeOffered() ? s(R.string.on) : s(R.string.off));
        gap(14);
        Control restore = row(s(R.string.restore_defaults), null, Glyph.RESTORE);
        restore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.alert(s(R.string.restore_title), s(R.string.restore_message),
                                s(R.string.restore_confirm), false, new Runnable() {
                                    @Override
                                    public void run() {
                                        Look.restoreDefaults(host.prefs());
                                        look.load(host.prefs());
                                        host.lookChanged(true, true, true);
                                        refresh();
                                    }
                                });
            }
        });
        TextView about = footer(0);
        about.setText(c.getString(R.string.about, host.version()));
    }

    private String valueName(List<String> values, String current, int[] names) {
        int i = values.indexOf(current);
        return i >= 0 && i < names.length ? s(names[i]) : "";
    }

    private void wallpapers() {
        final int sw = Ui.dp(c, 112), sh = Ui.dp(c, 63);
        final List<Swatch> all = new ArrayList<>();
        for (String name : LookMath.WALLPAPERS) {
            Swatch s = new Swatch(c, "wall:" + name, Wallpapers.name(c, "wall:" + name));
            s.setThumb(host.sceneThumb(name, sw, sh));
            all.add(s);
        }
        File dir = host.wallpaperDir();
        for (File f : Wallpapers.photos(dir)) {
            Swatch s = new Swatch(c, "file:" + f.getName(), f.getName());
            host.loadThumb(f, sw, sh, s);
            all.add(s);
        }
        LinearLayout line = null;
        for (int i = 0; i < all.size(); i++) {
            if (i % 3 == 0) {
                line = new LinearLayout(c);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setClipChildren(false);
                line.setClipToPadding(false);
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, sh);
                ll.bottomMargin = Ui.dp(c, 14);
                rows.addView(line, ll);
            }
            final Swatch s = all.get(i);
            s.setChosen(s.id.equals(look.wallpaper));
            s.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    for (Swatch o : all) o.setChosen(o == s);
                    host.prefs().edit().putString(Look.K_WALLPAPER, s.id).apply();
                    look.load(host.prefs());
                    host.lookChanged(false, true, true);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sw, sh);
            if (i % 3 != 2) lp.rightMargin = Ui.dp(c, 12);
            line.addView(s, lp);
        }
        if (host.canPickPhoto()) {
            Control add = row(s(R.string.add_photo), null, Glyph.PHOTO);
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.pickPhoto();
                }
            });
        }
        TextView hint = footer(0);
        hint.setText(c.getString(R.string.photo_folder_hint, dir.getAbsolutePath()));
    }

    // ---------------------------------------------------------------------------------------- row kinds

    private Control row(CharSequence titleText, CharSequence subtitle, int icon) {
        Control r = new Control(c, Control.ROW, icon, titleText, subtitle);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(c, subtitle != null ? 62 : 50));
        lp.bottomMargin = Ui.dp(c, 6);
        rows.addView(r, lp);
        return r;
    }

    private void nav(final int page, int titleId, String value) {
        Control r = row(s(titleId), null, 0);
        if (value != null) r.setValue(value);
        r.setChevron(true);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                push(page);
            }
        });
    }

    private void choices(final String key, final List<String> values, int[] names, String current,
                         final boolean layout, final boolean wallpaper) {
        final List<Control> list = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            final String value = values.get(i);
            final Control r = row(s(names[i]), null, 0);
            r.setChecked(value.equals(current));
            list.add(r);
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.prefs().edit().putString(key, value).apply();
                    look.load(host.prefs());
                    for (Control o : list) o.setChecked(o == r);
                    host.lookChanged(layout, wallpaper, true);
                }
            });
        }
    }

    /** A row whose value changes on each press, for settings with two or three values. */
    private void cycle(int titleId, final String key, final List<String> values, final int[] names,
                       final boolean layout) {
        final Control r = row(s(titleId), null, 0);
        String current = host.prefs().getString(key, values.get(0));
        r.setValue(valueName(values, values.contains(current) ? current : values.get(0), names));
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String now = host.prefs().getString(key, values.get(0));
                String next = LookMath.cycle(values, now);
                host.prefs().edit().putString(key, next).apply();
                look.load(host.prefs());
                r.setValue(valueName(values, next, names));
                host.lookChanged(layout, false, false);
            }
        });
    }

    private void toggle(int titleId, final String key, boolean current, final boolean layout) {
        final Control r = row(s(titleId), null, 0);
        r.setSwitch(current);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !r.switchOn();
                host.prefs().edit().putBoolean(key, next).apply();
                look.load(host.prefs());
                r.setSwitch(next);
                host.lookChanged(layout, false, false);
            }
        });
    }

    /** {@code unit}: null shows the number, "%" a percentage, "speed" and "zoom" a multiplier. */
    private void slider(int titleId, int min, int max, int step, int current, final String key,
                        final boolean layout, final String unit) {
        final Control r = new Control(c, Control.SLIDER, 0, s(titleId), null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(c, 64));
        lp.bottomMargin = Ui.dp(c, 6);
        rows.addView(r, lp);
        r.setValue(format(current, unit));
        r.setSlider(min, max, step, current, new Control.OnSlide() {
            @Override
            public void onSlide(int v) {
                host.prefs().edit().putInt(key, v).apply();
                look.load(host.prefs());
                r.setValue(format(v, unit));
                host.lookChanged(layout, false, false);
            }
        });
    }

    private String format(int v, String unit) {
        if (unit == null) return Integer.toString(v);
        if ("speed".equals(unit)) return String.format(java.util.Locale.ROOT, "%.1f×", 1f / LookMath.durationScale(v));
        if ("zoom".equals(unit)) return String.format(java.util.Locale.ROOT, "%.2f×", LookMath.focusScale(v));
        return v + "%";
    }

    private void gap(float dp) {
        rows.addView(new View(c), new LinearLayout.LayoutParams(-1, Ui.dp(c, dp)));
    }

    private TextView footer(int textId) {
        TextView t = Ui.text(c, Ui.Style.CAPTION, look.label2());
        t.setSingleLine(false);
        t.setMaxLines(4);
        t.setGravity(Gravity.START);
        t.setLineSpacing(0, 1.15f);
        if (textId != 0) t.setText(textId);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = Ui.dp(c, 16);
        lp.rightMargin = Ui.dp(c, 16);
        lp.topMargin = Ui.dp(c, 4);
        lp.bottomMargin = Ui.dp(c, 14);
        rows.addView(t, lp);
        return t;
    }
}
