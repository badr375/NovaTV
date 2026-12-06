package io.github.badr375.novatv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * A full-screen page of the approved sidebar designs (Library, Settings, Top Shelf Artwork, Import Artwork, Movie
 * Search): a backdrop, a glass sidebar on the left (24, 23, 225 x 674) with 47 px rows every 52 px, and content from
 * x 293. All positions are design pixels ({@link Px}). Screens stack above the Home Screen; Back closes the top one.
 */
abstract class Screen extends FrameLayout {
    static final int WHITE = 0xFFFFFFFF;
    static final int SOFT = 0xE0FFFFFF;
    static final int DIM = 0x9EFFFFFF;

    final NovaActivity nova;
    final Look look = Look.get();
    private final List<TextView> clocks = new ArrayList<>();

    Screen(NovaActivity a) {
        super(a);
        nova = a;
        setClipChildren(false);
        setClipToPadding(false);
        // A screen takes every touch and key; nothing reaches the Home Screen under it.
        setClickable(true);
    }

    /** Builds the screen; returns the view to focus first. */
    abstract View build();

    /** Back: true when handled inside (a sub-page, focus back to the sidebar); false closes the screen. */
    boolean back() {
        return false;
    }

    /** A key before Android focus handling; true to consume it. */
    boolean key(KeyEvent e) {
        return false;
    }

    /** The screen above this one closed, or something it shows changed: refresh. */
    void resumed() {
    }

    /** The app went to the background: stop anything that must not outlive the screen. */
    void paused() {
    }

    void closed() {
        for (TextView t : clocks) nova.unregisterClock(t);
        clocks.clear();
        removeCallbacks(snapshot);
        Glass.pop(this);
    }

    // ------------------------------------------------------------------------------ glass backdrop

    private Scene scene;
    private final Bitmap[] shots = new Bitmap[2];
    private int shot;
    private int snapshotGeneration;

    private final Runnable snapshot = new Runnable() {
        @Override
        public void run() {
            takeSnapshot();
        }
    };

    /** Glass rows that scroll redraw against the backdrop behind their new position. */
    static void glassScroll(final android.widget.ScrollView scroll) {
        scroll.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver
                .OnScrollChangedListener() {
            @Override
            public void onScrollChanged() {
                Glass.invalidateAll();
            }
        });
    }

    /** Glass on this page bends this page's backdrop: a half-size picture of it, taken when it settles. */
    void scheduleSnapshot(long delay) {
        removeCallbacks(snapshot);
        postDelayed(snapshot, delay);
    }

    private void takeSnapshot() {
        if (scene == null || scene.getWidth() <= 0 || !isAttachedToWindow()) return;
        int w = Math.max(16, scene.getWidth() / 2), h = Math.max(9, scene.getHeight() / 2);
        // Two buffers, used in turn: the one glass is drawing from is never written.
        shot = 1 - shot;
        Bitmap b = shots[shot];
        if (b == null || b.getWidth() != w || b.getHeight() != h) {
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            shots[shot] = b;
        }
        Canvas c = new Canvas(b);
        c.drawColor(0xFF000000);
        c.scale(w / (float) scene.getWidth(), h / (float) scene.getHeight());
        scene.draw(c);
        final Bitmap sharp = b;
        final int blur = look.blur;
        final int gen = ++snapshotGeneration;
        nova.background(new Runnable() {
            @Override
            public void run() {
                final Bitmap soft = Wallpapers.soften(sharp, blur);
                final Bitmap frost = Wallpapers.frost(sharp, blur);
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        if (gen == snapshotGeneration && isAttachedToWindow()) Glass.push(Screen.this, sharp, soft, frost);
                    }
                });
            }
        });
    }

    String s(int id) {
        return nova.getString(id);
    }

    String s(int id, Object... args) {
        return nova.getString(id, args);
    }

    static LayoutParams at(float x, float y, float w, float h) {
        return NovaActivity.px(x, y, w, h);
    }

    // ------------------------------------------------------------------------------------- backdrops

    /**
     * The backdrop of a page: {@code sharp} is the Top Shelf image with the reference's bottom and left shades (Library,
     * Artwork); otherwise the Top Shelf (or wallpaper) blurred and darkened to 40% (Settings, Import, Search).
     */
    Scene backdrop(boolean sharp) {
        Scene b = new Scene(sharp);
        scene = b;
        b.setImage(sharp ? nova.shelfImage() : nova.screenBackdrop());
        addView(b, 0, new LayoutParams(-1, -1));
        // Until the first picture is ready, glass here bends nothing rather than Home's backdrop.
        Glass.push(this, null, null, null);
        return b;
    }

    final class Scene extends View {
        private final boolean sharp;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint shade = new Paint(Paint.DITHER_FLAG);
        private final Paint side = new Paint(Paint.DITHER_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private Bitmap image;
        private Bitmap previous;
        private float fade = 1f;
        private float dim;
        private float focusX = 0.5f;
        private android.animation.ValueAnimator anim;

        Scene(boolean sharp) {
            super(nova);
            this.sharp = sharp;
        }

        void setImage(Bitmap b) {
            if (b == image) return;
            if (anim != null) anim.cancel();
            previous = image;
            image = b;
            fade = previous == null ? 1f : 0f;
            if (previous != null) {
                anim = android.animation.ValueAnimator.ofFloat(0f, 1f);
                anim.setDuration(look.ms(600));
                anim.setInterpolator(Look.SMOOTH);
                anim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(android.animation.ValueAnimator a) {
                        fade = (float) a.getAnimatedValue();
                        invalidate();
                    }
                });
                anim.start();
            }
            invalidate();
            scheduleSnapshot(previous != null ? look.ms(600) + 60 : 0);
        }

        /** Extra darkening (the Dimming setting), 0..1. */
        void setDim(float d) {
            if (dim == d) return;
            dim = d;
            invalidate();
            scheduleSnapshot(120);
        }

        /** Where a wider image is cropped, 0..1 across. */
        void setFocusX(float fx) {
            if (focusX == fx) return;
            focusX = fx;
            invalidate();
            scheduleSnapshot(120);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            scheduleSnapshot(0);
            shade.setShader(new LinearGradient(0, h, 0, 0, new int[]{0xC7000000, 0x59000000, 0x00000000},
                    new float[]{0f, 0.34f, 0.58f}, Shader.TileMode.CLAMP));
            side.setShader(new LinearGradient(0, 0, w * 0.48f, 0, 0x52000000, 0x00000000, Shader.TileMode.CLAMP));
        }

        private void draw(Canvas c, Bitmap b, int alpha) {
            if (b == null || b.isRecycled()) return;
            int w = getWidth(), h = getHeight();
            if (sharp) {
                float[] r = ShelfOptions.cover(b.getWidth(), b.getHeight(), w, h, focusX);
                src.set(Math.round(r[0]), Math.round(r[1]), Math.round(r[2]), Math.round(r[3]));
                dst.set(0, 0, w, h);
            } else {
                // The reference blurs a slightly enlarged image so its edges stay dark, not see-through.
                src.set(0, 0, b.getWidth(), b.getHeight());
                dst.set(-Px.f(40), -Px.f(40), w + Px.f(40), h + Px.f(40));
            }
            paint.setAlpha(alpha);
            c.drawBitmap(b, src, dst, paint);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            c.drawColor(0xFF000000);
            if (previous != null && fade < 1f) draw(c, previous, 255);
            draw(c, image, Math.round(255 * fade));
            if (sharp) {
                if (dim > 0) c.drawColor(Colors.withAlpha(0, Math.round(255 * dim)));
                c.drawRect(0, 0, w, h, shade);
                c.drawRect(0, 0, w, h, side);
            } else {
                // brightness(.4)
                c.drawColor(0x99000000);
            }
        }
    }

    // --------------------------------------------------------------------------------------- sidebar

    /** The glass sidebar, 225 x 674 at (24, 23), radius 24. */
    FrameLayout sidebar() {
        GlassView side = new GlassView(nova, Px.f(24), true);
        side.setTone(0x5C62626A);
        side.setElevation(Px.f(18));
        addView(side, at(24, 23, 225, 674));
        return side;
    }

    /** The sidebar's header row: a 33 px badge, a name and (optionally) the time. */
    void header(FrameLayout side, View badge, CharSequence name, boolean clock) {
        LinearLayout row = new LinearLayout(nova);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (badge != null) {
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Px.i(33), Px.i(33));
            bl.rightMargin = Px.i(10);
            row.addView(badge, bl);
        }
        TextView t = Ui.label(nova, 16, Ui.SEMIBOLD, 0xE6FFFFFF);
        t.setText(name);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (clock) {
            TextView time = Ui.label(nova, 14, Ui.MEDIUM, 0x8CFFFFFF);
            time.setFontFeatureSettings("tnum");
            row.addView(time, new LinearLayout.LayoutParams(-2, -2));
            clocks.add(time);
            nova.registerClock(time);
        }
        side.addView(row, at(13, 13, 200, 33));
    }

    /** A badge with a line icon on a two-colour field (the NovaTV and Settings badges). */
    IconCircle badge(String[] icon, int top, int bottom) {
        IconCircle c = new IconCircle(nova, icon, top, top, WHITE, WHITE);
        c.setGradient(top, bottom);
        c.setIconFraction(18f / 33f);
        return c;
    }

    /** A badge showing an app's icon. */
    IconCircle appBadge(AppCatalog.App app) {
        IconCircle c = new IconCircle(nova, Icons.APPS, 0x29FFFFFF, 0x29FFFFFF, WHITE, WHITE);
        try {
            c.setImage(app.info.loadIcon(nova.getPackageManager()));
        } catch (RuntimeException e) {
            // The glyph stays.
        }
        return c;
    }

    /** A sidebar row at {@code y}: 214 x 47, a 31 px icon circle, its name and an optional value at the right. */
    GlassButton sideRow(FrameLayout side, float y, String[] icon, CharSequence label, CharSequence value) {
        GlassButton r = new GlassButton(nova, Px.f(14));
        r.glass(false).focusFill(0xF5FFFFFF).focusScale(1.03f).focusLift(8);
        LinearLayout row = new LinearLayout(nova);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Px.i(7), 0, Px.i(12), 0);
        if (icon != null) {
            IconCircle c = new IconCircle(nova, icon, 0x29FFFFFF, GlassButton.DARK, WHITE, WHITE);
            c.setIconFraction(16f / 31f);
            r.addTint(c);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Px.i(31), Px.i(31));
            cl.rightMargin = Px.i(10);
            row.addView(c, cl);
        }
        TextView t = Ui.label(nova, 16, Ui.MEDIUM, SOFT);
        t.setText(label);
        r.tint(t, SOFT, GlassButton.DARK);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = Ui.label(nova, 13, Ui.MEDIUM, 0x99FFFFFF);
        v.setText(value == null ? "" : value);
        v.setTag("value");
        r.tint(v, 0x99FFFFFF, 0x991D1D1F);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, -2);
        vl.leftMargin = Px.i(6);
        row.addView(v, vl);
        r.addView(row, new LayoutParams(-1, -1));
        r.setContentDescription(label);
        side.addView(r, at(6, y, 214, 47));
        return r;
    }

    /** Replaces the value at the right of a sidebar row. */
    static void setRowValue(GlassButton row, CharSequence value) {
        View v = row.findViewWithTag("value");
        if (v instanceof TextView) ((TextView) v).setText(value);
    }

    /** A sidebar row with an app's own icon in its circle. */
    GlassButton appRow(FrameLayout side, float y, AppCatalog.App app) {
        GlassButton r = sideRow(side, y, null, app.label, null);
        LinearLayout row = (LinearLayout) r.getChildAt(0);
        IconCircle c = appBadge(app);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Px.i(31), Px.i(31));
        cl.rightMargin = Px.i(10);
        row.addView(c, 0, cl);
        return r;
    }

    /** A small section title in the sidebar ("Your Apps", "Sources"). */
    TextView section(FrameLayout side, float y, CharSequence text) {
        TextView t = Ui.label(nova, 13, Ui.SEMIBOLD, 0x80FFFFFF);
        t.setText(text);
        side.addView(t, at(16, y, 195, 18));
        return t;
    }

    /** Done, at the bottom of the sidebar (y 615). */
    GlassButton done(FrameLayout side) {
        GlassButton d = new GlassButton(nova, Px.f(14));
        d.glass(false).restFill(0x24FFFFFF).focusFill(0xF5FFFFFF).focusScale(1.03f).focusLift(8);
        TextView t = Ui.label(nova, 16, Ui.MEDIUM, SOFT);
        t.setGravity(Gravity.CENTER);
        t.setText(R.string.done);
        d.tint(t, SOFT, GlassButton.DARK);
        d.addView(t, new LayoutParams(-1, -1));
        d.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.closeScreen();
            }
        });
        side.addView(d, at(6, 615, 214, 47));
        return d;
    }

    /** A page title (28 px, bold) with an optional line under it. */
    TextView pageTitle(float x, float y, CharSequence title, CharSequence sub) {
        LinearLayout col = new LinearLayout(nova);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.label(nova, 28, Ui.SEMIBOLD + 100, WHITE);
        t.setLetterSpacing(-0.01f);
        t.setText(title);
        col.addView(t, new LinearLayout.LayoutParams(-2, -2));
        TextView st = Ui.label(nova, 15, Ui.MEDIUM, 0x99FFFFFF);
        st.setText(sub == null ? "" : sub);
        st.setVisibility(sub == null ? GONE : VISIBLE);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.topMargin = Px.i(4);
        col.addView(st, sl);
        addView(col, at(x, y, 934, 70));
        st.setTag("sub");
        return t;
    }

    /** The large title and description of the Library and Artwork pages (x 290, y 196). */
    TextView[] hero(float descWidth) {
        LinearLayout col = new LinearLayout(nova);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(nova);
        title.setTypeface(Ui.anton(nova));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Px.f(64));
        title.setTextColor(WHITE);
        title.setIncludeFontPadding(false);
        title.setLetterSpacing(0.03f);
        title.setSingleLine(true);
        title.setShadowLayer(18, 0, 2, 0x4D000000);
        col.addView(title, new LinearLayout.LayoutParams(-2, -2));
        TextView desc = Ui.label(nova, 17, Ui.MEDIUM, WHITE);
        desc.setSingleLine(false);
        desc.setMaxLines(4);
        desc.setLineSpacing(0, 1.32f);
        desc.setShadowLayer(8, 0, 1, 0x66000000);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Px.i(descWidth), -2);
        dl.topMargin = Px.i(14);
        col.addView(desc, dl);
        addView(col, at(290, 196, 900, 300));
        return new TextView[]{title, desc};
    }

    /** An icon in an ImageView. */
    ImageView icon(String[] spec, int color) {
        ImageView iv = new ImageView(nova);
        iv.setImageDrawable(new Icon(spec, color));
        return iv;
    }
}
