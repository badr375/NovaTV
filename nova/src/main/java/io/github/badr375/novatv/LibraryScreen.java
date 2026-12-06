package io.github.badr375.novatv;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The sidebar of the approved design, opened with Left from the first Top Row app: Search, Home, Apps, Inputs and
 * Settings, then the Top Row apps. On the right, the focused app's Top Shelf with its title, and a row of cards: the
 * Top Row apps (Home) or every app (Apps). OK on a card or an app opens it. Only real apps and their own artwork are
 * shown: NovaTV has no viewing history to show and invents none.
 */
final class LibraryScreen extends Screen {
    private Scene scene;
    private TextView heroTitle;
    private TextView heroText;
    private FrameLayout cardRow;
    private LinearLayout dots;
    private final List<Card> cards = new ArrayList<>();
    private List<AppCatalog.App> shown = new ArrayList<>();
    private boolean allApps;
    private int generation;

    LibraryScreen(NovaActivity a) {
        super(a);
    }

    @Override
    View build() {
        scene = backdrop(true);
        TextView[] hero = hero(420);
        heroTitle = hero[0];
        heroText = hero[1];
        dots = new LinearLayout(nova);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams dl = at(0, 486, 0, 6);
        dl.width = FrameLayout.LayoutParams.MATCH_PARENT;
        dl.leftMargin = Px.i(10);
        addView(dots, dl);
        cardRow = new FrameLayout(nova);
        cardRow.setClipChildren(false);
        cardRow.setClipToPadding(false);
        addView(cardRow, at(293, 530, 8000, 180));

        FrameLayout side = sidebar();
        header(side, badge(Icons.TV, 0xFF6D8DFF, 0xFF3B2FC9), s(R.string.app_name), true);
        String[][] icons = {Icons.SEARCH, Icons.HOME, Icons.GRID, Icons.INPUTS, Icons.SLIDERS};
        int[] names = {R.string.search, R.string.home, R.string.apps, R.string.inputs, R.string.settings};
        GlassButton home = null;
        for (int i = 0; i < 5; i++) {
            final int which = i;
            GlassButton r = sideRow(side, 86 + i * 52, icons[i], s(names[i]), null);
            if (i == 1) home = r;
            if (i == 1 || i == 2) {
                final View.OnFocusChangeListener own = r.getOnFocusChangeListener();
                r.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override
                    public void onFocusChange(View v, boolean has) {
                        own.onFocusChange(v, has);
                        if (has) showCards(which == 2);
                    }
                });
            }
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    switch (which) {
                        case 0:
                            if (!SystemActions.search(nova)) nova.showToast(s(R.string.not_on_this_tv));
                            break;
                        case 1:
                            nova.closeScreen();
                            break;
                        case 2:
                            if (!cards.isEmpty()) cards.get(0).focusTarget().requestFocus();
                            break;
                        case 3:
                            nova.showInputs();
                            break;
                        default:
                            nova.showSettings();
                            break;
                    }
                }
            });
        }
        section(side, 415, s(R.string.your_apps));
        List<String> dock = nova.dockPackages();
        for (int i = 0; i < dock.size() && i < 3; i++) {
            final AppCatalog.App app = nova.app(dock.get(i));
            if (app == null) continue;
            GlassButton r = appRow(side, 447 + i * 52, app);
            final View.OnFocusChangeListener own = r.getOnFocusChangeListener();
            r.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    own.onFocusChange(v, has);
                    if (has) showHero(app);
                }
            });
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nova.closeScreen();
                    nova.launch(app);
                }
            });
        }
        done(side);
        showCards(false);
        return home;
    }

    private void showCards(boolean all) {
        if (all == allApps && !cards.isEmpty()) return;
        allApps = all;
        cardRow.removeAllViews();
        cardRow.setTranslationX(0);
        cards.clear();
        dots.removeAllViews();
        List<AppCatalog.App> list = new ArrayList<>();
        if (all) {
            list.addAll(nova.homeApps());
        } else {
            for (String pkg : nova.dockPackages()) {
                AppCatalog.App a = nova.app(pkg);
                if (a != null) list.add(a);
            }
        }
        shown = list;
        ShelfStore store = nova.shelfStore();
        int tw = Px.i(Card.W), th = Px.i(Card.H);
        for (int i = 0; i < list.size(); i++) {
            final AppCatalog.App app = list.get(i);
            final int n = i;
            ShelfStore.Entry e = store.entry(app.pkg, app.label);
            boolean titled = e.kind == ShelfStore.KIND_IMAGE || e.kind == ShelfStore.KIND_STREAM;
            final Card c = new Card(nova).text(titled ? e.title : app.label, titled ? app.label : s(R.string.app));
            Bitmap art = nova.tileArt(app.pkg);
            if (art != null) c.image(art);
            if ((e.kind == ShelfStore.KIND_IMAGE || e.kind == ShelfStore.KIND_STREAM) && e.file != null) {
                nova.loadThumb(e.file, tw, th, new NovaActivity.Callback<Bitmap>() {
                    @Override
                    public void done(Bitmap b) {
                        c.image(b);
                    }
                });
            }
            c.onFocus(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    if (!has) return;
                    showHero(app);
                    setDot(n);
                    float shift = n > 3 ? -(n - 3) * Card.PITCH_X : 0;
                    cardRow.animate().translationX(Px.f(shift)).setDuration(look.ms(450))
                            .setInterpolator(Look.EASE_OUT).start();
                }
            });
            c.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nova.closeScreen();
                    nova.launch(app);
                }
            });
            cardRow.addView(c, at(i * Card.PITCH_X, 0, Card.W, 180));
            cards.add(c);
            if (i < 12) {
                View d = new View(nova);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Px.i(6), Px.i(6));
                if (i > 0) lp.leftMargin = Px.i(7);
                dots.addView(d, lp);
            }
        }
        setDot(0);
        if (!list.isEmpty()) showHero(list.get(0));
    }

    private void setDot(int n) {
        for (int i = 0; i < dots.getChildCount(); i++) {
            View d = dots.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) d.getLayoutParams();
            lp.width = Px.i(i == n ? 16 : 6);
            d.setLayoutParams(lp);
            d.setBackground(NovaActivity.roundFill(i == n ? 0xFFFFFFFF : 0x6BFFFFFF, Px.f(3)));
        }
    }

    /** The hero: the app's Top Shelf, its title and what OK does. */
    private void showHero(final AppCatalog.App app) {
        final ShelfStore.Entry e = nova.shelfStore().entry(app.pkg, app.label);
        heroTitle.setText(e.title.toUpperCase(java.util.Locale.getDefault()));
        heroTitle.setVisibility(e.showTitle ? VISIBLE : INVISIBLE);
        if (e.kind == ShelfStore.KIND_SCENE) heroTitle.setText(app.label.toUpperCase(java.util.Locale.getDefault()));
        heroText.setText(s(R.string.library_open, app.label));
        scene.setDim(e.dim);
        scene.setFocusX(ShelfOptions.focusX(e.position));
        final int gen = ++generation;
        final int w = nova.screenWidth(), h = nova.screenHeight();
        nova.background(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                if (e.kind == ShelfStore.KIND_IMAGE && e.file != null) {
                    b = Wallpapers.loadSampled(e.file, w, h);
                } else if (e.kind != ShelfStore.KIND_WALLPAPER) {
                    ShelfStore.Entry center = new ShelfStore.Entry(e.pkg, e.kind, e.file, e.title, e.showTitle,
                            "center", 0f);
                    center.scene = e.scene;
                    ShelfRenderer.Shelf r = ShelfRenderer.render(nova.getApplicationContext(), center, app, w, h, 50);
                    b = r != null ? r.image : null;
                }
                final Bitmap image = b;
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != generation || !isAttachedToWindow()) return;
                        scene.setImage(image != null ? image : nova.shelfImage());
                    }
                });
            }
        });
    }
}
