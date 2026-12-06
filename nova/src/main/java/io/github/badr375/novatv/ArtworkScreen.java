package io.github.badr375.novatv;

import android.graphics.Bitmap;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Top Shelf Artwork for one app, as in the approved design: the chosen artwork full screen, the app's options in the
 * sidebar (Title, Title Style, Focus Point, Dimming) with its sources (Import Images, Movie Database, Use App Banner),
 * and the candidates in a row of cards. Every change is stored at once and shows on the Home Screen.
 */
final class ArtworkScreen extends Screen {
    private final AppCatalog.App app;
    private final ShelfStore store;
    private Scene scene;
    private TextView title;
    private FrameLayout row;
    private GlassButton titleRow;
    private GlassButton styleRow;
    private GlassButton posRow;
    private GlassButton dimRow;
    private final List<Card> cards = new ArrayList<>();
    private final List<File> files = new ArrayList<>();
    private int bannerIndex;
    private int autoIndex;
    private int sceneStart;
    private int renderGeneration;

    ArtworkScreen(NovaActivity a, AppCatalog.App app) {
        super(a);
        this.app = app;
        store = a.shelfStore();
    }

    @Override
    View build() {
        scene = backdrop(true);
        TextView[] hero = hero(440);
        title = hero[0];
        hero[1].setText(s(R.string.artwork_description, app.label, app.label));
        row = new FrameLayout(nova);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        addView(row, at(293, 530, 2400, 180));

        FrameLayout side = sidebar();
        header(side, appBadge(app), app.label, false);
        GlassButton artwork = sideRow(side, 86, Icons.ARTWORK, s(R.string.artwork), null);
        artwork.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                focusSelected();
            }
        });
        titleRow = sideRow(side, 138, Icons.TITLE, s(R.string.title), null);
        titleRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.prompt(s(R.string.title), s(R.string.title_help, app.label), store.title(app.pkg, currentTitle()),
                        false, new NovaActivity.Callback<String>() {
                            @Override
                            public void done(String value) {
                                store.setTitle(app.pkg, value.trim());
                                changed();
                            }
                        });
            }
        });
        styleRow = sideRow(side, 190, Icons.STYLE, s(R.string.title_style), null);
        styleRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setStyle(app.pkg, LookMath.cycle(ShelfOptions.STYLES, store.style(app.pkg)));
                changed();
            }
        });
        posRow = sideRow(side, 242, Icons.FOCUS, s(R.string.focus_point), null);
        posRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setPosition(app.pkg, LookMath.cycle(ShelfOptions.POSITIONS, store.position(app.pkg)));
                changed();
            }
        });
        dimRow = sideRow(side, 294, Icons.HALF, s(R.string.dimming), null);
        dimRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setDim(app.pkg, LookMath.cycle(ShelfOptions.APP_DIMS, store.dim(app.pkg)));
                changed();
            }
        });
        section(side, 415, s(R.string.sources));
        GlassButton imp = sideRow(side, 447, Icons.UPLOAD, s(R.string.import_images), null);
        imp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openImport();
            }
        });
        GlassButton db = sideRow(side, 499, Icons.FILM, s(R.string.movie_database), null);
        db.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSearch();
            }
        });
        GlassButton banner = sideRow(side, 551, Icons.TV, s(R.string.use_app_banner), null);
        banner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setArt(app.pkg, ShelfStore.BANNER);
                changed();
                focusSelected();
            }
        });
        done(side);
        buildCards();
        changed();
        return artwork;
    }

    private String currentTitle() {
        return store.entry(app.pkg, app.label).title;
    }

    private void openImport() {
        nova.showScreen(new ImportScreen(nova, ImportScreen.TARGET_ART, app));
    }

    private void openSearch() {
        if (!store.tmdbOn() || !new SecretStore(nova).has()) {
            nova.alert(s(R.string.tmdb_off_title), s(R.string.tmdb_off_message), s(R.string.open_settings), false,
                    new Runnable() {
                        @Override
                        public void run() {
                            nova.showSettings();
                        }
                    });
            return;
        }
        nova.showScreen(new MovieSearchScreen(nova, app));
    }

    @Override
    void resumed() {
        View f = findFocus();
        buildCards();
        changed();
        if (f == null || !f.isAttachedToWindow()) focusSelected();
    }

    /** The candidates: Import Images, every kept image, Search Movies, the App Banner. */
    private void buildCards() {
        row.removeAllViews();
        cards.clear();
        files.clear();
        int tw = Px.i(Card.W), th = Px.i(Card.H);
        Card imp = new Card(nova).tool(Icons.UPLOAD, s(R.string.import_images)).text(s(R.string.import_images),
                s(R.string.import_sub));
        imp.onClick(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openImport();
            }
        });
        add(imp);
        // Automatic: what the app streams (with the Movie Database on), else today's scenery.
        autoIndex = cards.size();
        final Card auto = new Card(nova).text(s(R.string.automatic), s(store.streamOn() ? R.string.automatic_stream
                : R.string.automatic_scenery));
        nova.background(new Runnable() {
            @Override
            public void run() {
                final Bitmap b = ShelfRenderer.sceneThumb(nova, store.scene(app.pkg), 0, 0);
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        if (b != null) auto.image(b);
                    }
                });
            }
        });
        auto.onClick(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setArt(app.pkg, "");
                changed();
            }
        });
        add(auto);
        for (final File f : store.images()) {
            files.add(f);
            String t = store.fileTitle(f);
            final Card c = new Card(nova).text(t.isEmpty() ? f.getName() : t, s(f.getName().startsWith("tmdb-")
                    ? R.string.tmdb_backdrop : R.string.imported_image));
            nova.loadThumb(f, tw, th, new NovaActivity.Callback<Bitmap>() {
                @Override
                public void done(Bitmap b) {
                    c.image(b);
                }
            });
            c.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    store.setImage(app.pkg, f);
                    changed();
                }
            });
            add(c);
        }
        sceneStart = cards.size();
        for (final String scene : ShelfOptions.SCENES) {
            final Card c = new Card(nova).text(ShelfOptions.sceneName(scene), s(R.string.scenery));
            nova.background(new Runnable() {
                @Override
                public void run() {
                    final Bitmap b = ShelfRenderer.sceneThumb(nova, scene, 0, 0);
                    nova.onMain(new Runnable() {
                        @Override
                        public void run() {
                            if (b != null) c.image(b);
                        }
                    });
                }
            });
            c.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    store.setArt(app.pkg, "scene:" + scene);
                    changed();
                }
            });
            add(c);
        }
        Card search = new Card(nova).tool(Icons.SEARCH, s(R.string.search_movies)).text(s(R.string.search_movies),
                s(R.string.tmdb_name));
        search.onClick(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSearch();
            }
        });
        add(search);
        bannerIndex = cards.size();
        Card banner = new Card(nova).text(s(R.string.app_banner), app.label);
        Bitmap art = nova.tileArt(app.pkg);
        if (art != null) banner.image(art);
        banner.onClick(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setArt(app.pkg, ShelfStore.BANNER);
                changed();
            }
        });
        add(banner);
    }

    private void add(final Card c) {
        final int i = cards.size();
        cards.add(c);
        row.addView(c, at(i * Card.PITCH_X, 0, Card.W, 180));
        c.onFocus(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                if (!has) return;
                // The reference keeps four cards in view, then slides the row.
                float shift = i > 3 ? -(i - 3) * Card.PITCH_X : 0;
                row.animate().translationX(Px.f(shift)).setDuration(look.ms(450)).setInterpolator(Look.EASE_OUT)
                        .start();
            }
        });
    }

    private int selectedIndex() {
        ShelfStore.Entry e = store.entry(app.pkg, app.label);
        if (e.kind == ShelfStore.KIND_IMAGE && e.file != null) {
            for (int i = 0; i < files.size(); i++) {
                if (files.get(i).getName().equals(e.file.getName())) return autoIndex + 1 + i;
            }
        }
        String a = store.art(app.pkg);
        if (a.startsWith("scene:")) return sceneStart + ShelfOptions.SCENES.indexOf(a.substring(6));
        if (ShelfStore.BANNER.equals(a)) return bannerIndex;
        return a.isEmpty() ? autoIndex : -1;
    }

    private void focusSelected() {
        int i = selectedIndex();
        Card c = cards.get(i >= 0 ? i : Math.min(1, cards.size() - 1));
        c.focusTarget().requestFocus();
    }

    /** Re-reads everything from the store: ticks, values, the preview and the Home Screen's Top Shelf. */
    private void changed() {
        final ShelfStore.Entry e = store.entry(app.pkg, app.label);
        int sel = selectedIndex();
        for (int i = 0; i < cards.size(); i++) cards.get(i).ticked(i == sel);
        setRowValue(titleRow, e.title);
        setRowValue(styleRow, s("text".equals(store.style(app.pkg)) ? R.string.style_text : R.string.style_hidden));
        String pos = store.position(app.pkg);
        setRowValue(posRow, s("left".equals(pos) ? R.string.left : "right".equals(pos) ? R.string.right
                : R.string.center));
        String dim = store.dim(app.pkg);
        setRowValue(dimRow, s("off".equals(dim) ? R.string.off : "medium".equals(dim) ? R.string.medium
                : R.string.low));
        title.setText(e.title.toUpperCase(java.util.Locale.getDefault()));
        title.setVisibility("text".equals(store.style(app.pkg)) ? VISIBLE : INVISIBLE);
        scene.setDim(e.dim);
        scene.setFocusX(ShelfOptions.focusX(e.position));
        nova.forgetShelf(app.pkg);
        final int gen = ++renderGeneration;
        final int w = nova.screenWidth(), h = nova.screenHeight();
        if (e.kind == ShelfStore.KIND_WALLPAPER) {
            scene.setImage(nova.shelfImage());
            return;
        }
        // The banner composition is rendered at the default focus point; images are cropped live by the scene.
        final ShelfStore.Entry preview = new ShelfStore.Entry(e.pkg, e.kind, e.file, e.title, e.showTitle,
                "center", 0f);
        preview.scene = e.scene;
        nova.background(new Runnable() {
            @Override
            public void run() {
                final Bitmap b;
                if (preview.kind == ShelfStore.KIND_IMAGE && preview.file != null) {
                    b = Wallpapers.loadSampled(preview.file, w, h);
                } else {
                    ShelfRenderer.Shelf r = ShelfRenderer.render(nova.getApplicationContext(), preview, app, w, h, 50);
                    b = r != null ? r.image : null;
                }
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        if (gen == renderGeneration && b != null && isAttachedToWindow()) scene.setImage(b);
                    }
                });
            }
        });
    }
}
