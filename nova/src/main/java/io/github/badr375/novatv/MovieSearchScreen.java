package io.github.badr375.novatv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Search the Movie Database for a Top Shelf backdrop, as in the approved design: a search field, Movies and TV Shows,
 * the result (Left and Right move between results) and its backdrops. Choosing one downloads it at the highest
 * resolution TMDB has (kept at up to 3840 x 2160), stores it on the TV for offline use and makes it the app's Top
 * Shelf, with the title. TMDB is contacted only from this screen, with the person's own token, and attributed.
 */
final class MovieSearchScreen extends Screen {
    private static final LruCache<String, Bitmap> THUMBS = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static final long DISK_CACHE = 25L * 1024 * 1024;

    private final AppCatalog.App app;
    private final ShelfStore store;
    private Tmdb tmdb;
    private EditText field;
    private final List<GlassButton> tabs = new ArrayList<>();
    private final List<String> tabTypes = new ArrayList<>();
    private String type;
    private GlassButton result;
    private ImageView resultImage;
    private TextView resultTitle;
    private TextView resultMeta;
    private TextView resultBlurb;
    private TextView resultCount;
    private TextView status;
    private TextView backdropsTitle;
    private TextView backdropsNote;
    private FrameLayout backdrops;
    private List<Tmdb.Result> results = Collections.emptyList();
    private int index;
    private int generation;
    private boolean downloading;

    MovieSearchScreen(NovaActivity a, AppCatalog.App app) {
        super(a);
        this.app = app;
        store = a.shelfStore();
    }

    @Override
    View build() {
        backdrop(false);
        String lang = "en".equals(store.get(ShelfStore.K_LANG, ShelfOptions.LANGUAGES)) ? "en-US"
                : Tmdb.languageTag(Locale.getDefault());
        tmdb = new Tmdb(new SecretStore(nova).get(), lang);

        GlassButton cancel = new GlassButton(nova, Px.f(22));
        cancel.setTone(0x29FFFFFF);
        cancel.focusScale(1.05f).focusLift(10);
        TextView ct = Ui.label(nova, 16, Ui.SEMIBOLD, WHITE);
        ct.setGravity(Gravity.CENTER);
        ct.setText(R.string.cancel);
        cancel.tint(ct, WHITE, GlassButton.DARK);
        cancel.addView(ct, new FrameLayout.LayoutParams(-1, -1));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nova.closeScreen();
            }
        });
        addView(cancel, at(53, 40, 104, 44));

        GlassView box = new GlassView(nova, Px.f(26), true);
        box.setTone(0x29FFFFFF);
        LinearLayout fieldRow = new LinearLayout(nova);
        fieldRow.setOrientation(LinearLayout.HORIZONTAL);
        fieldRow.setGravity(Gravity.CENTER_VERTICAL);
        fieldRow.setPadding(Px.i(20), 0, Px.i(20), 0);
        fieldRow.addView(icon(Icons.SEARCH, 0xB3FFFFFF), new LinearLayout.LayoutParams(Px.i(22), Px.i(22)));
        field = new EditText(nova);
        field.setBackground(null);
        field.setSingleLine(true);
        field.setTextColor(WHITE);
        field.setHintTextColor(0x80FFFFFF);
        field.setHint(R.string.search_hint);
        field.setTypeface(Ui.font(nova, Ui.MEDIUM, false));
        field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Px.f(20));
        field.setPadding(0, 0, 0, 0);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        field.setText(store.title(app.pkg, ""));
        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                search();
                return true;
            }
        });
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, -1, 1f);
        fl.leftMargin = Px.i(12);
        fieldRow.addView(field, fl);
        box.addView(fieldRow, new FrameLayout.LayoutParams(-1, -1));
        addView(box, at(340, 36, 600, 52));

        String scope = store.get(ShelfStore.K_SCOPE, ShelfOptions.SCOPES);
        GlassView seg = new GlassView(nova, Px.f(20), true);
        seg.setTone(0x29FFFFFF);
        LinearLayout segRow = new LinearLayout(nova);
        segRow.setOrientation(LinearLayout.HORIZONTAL);
        segRow.setPadding(Px.i(3), Px.i(3), Px.i(3), Px.i(3));
        if (!"tv".equals(scope)) tab(segRow, Tmdb.MOVIE, s(R.string.movies));
        if (!"movie".equals(scope)) tab(segRow, Tmdb.TV, s(R.string.tv_shows));
        seg.addView(segRow, new FrameLayout.LayoutParams(-2, -1));
        FrameLayout.LayoutParams segL = at(0, 102, 0, 40);
        segL.width = FrameLayout.LayoutParams.WRAP_CONTENT;
        segL.leftMargin = 0;
        segL.gravity = Gravity.CENTER_HORIZONTAL;
        addView(seg, segL);
        type = tabTypes.get(0);
        selectTab(type);

        result = new GlassButton(nova, Px.f(16));
        result.glass(false).focusFill(0xF5FFFFFF).focusScale(1.01f).focusLift(10);
        LinearLayout rr = new LinearLayout(nova);
        rr.setOrientation(LinearLayout.HORIZONTAL);
        rr.setGravity(Gravity.CENTER_VERTICAL);
        rr.setPadding(Px.i(12), Px.i(8), Px.i(20), Px.i(8));
        resultImage = new ImageView(nova);
        resultImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        resultImage.setBackground(NovaActivity.roundFill(0x1FFFFFFF, Px.f(10)));
        resultImage.setClipToOutline(true);
        rr.addView(resultImage, new LinearLayout.LayoutParams(Px.i(192), Px.i(108)));
        LinearLayout text = new LinearLayout(nova);
        text.setOrientation(LinearLayout.VERTICAL);
        resultTitle = Ui.label(nova, 24, Ui.SEMIBOLD + 100, WHITE);
        result.tint(resultTitle, WHITE, GlassButton.DARK);
        text.addView(resultTitle, new LinearLayout.LayoutParams(-2, -2));
        resultMeta = Ui.label(nova, 15, Ui.MEDIUM, 0xA8FFFFFF);
        result.tint(resultMeta, 0xA8FFFFFF, 0xA81D1D1F);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2);
        ml.topMargin = Px.i(4);
        text.addView(resultMeta, ml);
        resultBlurb = Ui.label(nova, 15, Ui.MEDIUM, 0xD1FFFFFF);
        resultBlurb.setSingleLine(false);
        resultBlurb.setMaxLines(2);
        resultBlurb.setLineSpacing(0, 1.4f);
        result.tint(resultBlurb, 0xD1FFFFFF, 0xD11D1D1F);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Px.i(720), -2);
        bl.topMargin = Px.i(4);
        text.addView(resultBlurb, bl);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = Px.i(14);
        rr.addView(text, tl);
        resultCount = Ui.label(nova, 15, Ui.MEDIUM, 0x99FFFFFF);
        result.tint(resultCount, 0x99FFFFFF, 0x991D1D1F);
        rr.addView(resultCount, new LinearLayout.LayoutParams(-2, -2));
        result.addView(rr, new FrameLayout.LayoutParams(-1, -1));
        result.setVisibility(GONE);
        addView(result, at(41, 160, 1186, 124));

        status = Ui.label(nova, 20, Ui.SEMIBOLD, 0x99FFFFFF);
        status.setGravity(Gravity.CENTER);
        status.setSingleLine(false);
        addView(status, at(140, 250, 1000, 80));

        backdropsTitle = Ui.label(nova, 22, Ui.SEMIBOLD + 100, 0x99FFFFFF);
        addView(backdropsTitle, at(53, 306, 700, 28));
        backdropsNote = Ui.label(nova, 14, Ui.MEDIUM, 0x8CFFFFFF);
        backdropsNote.setGravity(Gravity.END);
        backdropsNote.setText(R.string.backdrops_note);
        addView(backdropsNote, at(527, 312, 700, 20));
        backdrops = new FrameLayout(nova);
        backdrops.setClipChildren(false);
        backdrops.setClipToPadding(false);
        addView(backdrops, at(53, 346, 5000, 160));
        showBackdropsHeader(false);

        TextView notice = Ui.label(nova, 13, Ui.MEDIUM, 0x8CFFFFFF);
        notice.setText(R.string.tmdb_footer);
        addView(notice, at(53, 668, 1174, 20));

        if (field.getText().length() > 0) {
            search();
        } else {
            status.setText(R.string.search_prompt);
        }
        return field;
    }

    private void tab(LinearLayout row, final String t, String label) {
        final GlassButton b = new GlassButton(nova, Px.f(17));
        b.glass(false).focusScale(1.04f).focusLift(6);
        TextView tv = Ui.label(nova, 15, Ui.SEMIBOLD, WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setText(label);
        tv.setTag("label");
        b.addView(tv, new FrameLayout.LayoutParams(-1, -1));
        final View.OnFocusChangeListener own = b.getOnFocusChangeListener();
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                own.onFocusChange(v, has);
                if (has && !t.equals(type)) {
                    selectTab(t);
                    search();
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Px.i(34));
        if (!tabs.isEmpty()) lp.leftMargin = Px.i(2);
        tv.setPadding(Px.i(20), 0, Px.i(20), 0);
        row.addView(b, lp);
        tabs.add(b);
        tabTypes.add(t);
    }

    private void selectTab(String t) {
        type = t;
        for (int i = 0; i < tabs.size(); i++) {
            boolean sel = tabTypes.get(i).equals(t);
            GlassButton b = tabs.get(i);
            b.setSelectedFill(sel, 0xFFFFFFFF);
            ((TextView) b.findViewWithTag("label")).setTextColor(sel ? GlassButton.DARK : WHITE);
        }
    }

    @Override
    boolean key(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN || findFocus() != result || results.size() < 2) return false;
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_DPAD_LEFT && index > 0) {
            showResult(index - 1);
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_RIGHT && index < results.size() - 1) {
            showResult(index + 1);
            return true;
        }
        return false;
    }

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) nova.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    private void search() {
        final String q = field.getText().toString().trim();
        if (q.isEmpty()) return;
        hideKeyboard();
        final int gen = ++generation;
        final String t = type;
        results = Collections.emptyList();
        result.setVisibility(GONE);
        backdrops.removeAllViews();
        showBackdropsHeader(false);
        status.setText(R.string.searching);
        nova.background(new Runnable() {
            @Override
            public void run() {
                List<Tmdb.Result> found = null;
                int error = 0;
                try {
                    found = tmdb.search(q, t);
                } catch (Tmdb.Failure f) {
                    error = f.kind;
                }
                final List<Tmdb.Result> r = found;
                final int err = error;
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != generation || !isAttachedToWindow()) return;
                        if (r == null) {
                            status.setText(err == Tmdb.Failure.TOKEN ? R.string.tmdb_error_token
                                    : err == Tmdb.Failure.OFFLINE ? R.string.tmdb_error_offline
                                    : R.string.tmdb_error_server);
                            return;
                        }
                        results = r;
                        if (r.isEmpty()) {
                            status.setText(s(Tmdb.TV.equals(t) ? R.string.no_tv_found : R.string.no_movies_found, q));
                            return;
                        }
                        status.setText("");
                        result.setVisibility(VISIBLE);
                        showResult(0);
                        result.requestFocus();
                    }
                });
            }
        });
    }

    private void showBackdropsHeader(boolean on) {
        backdropsTitle.setVisibility(on ? VISIBLE : INVISIBLE);
        backdropsNote.setVisibility(on ? VISIBLE : INVISIBLE);
    }

    private void showResult(int i) {
        index = i;
        final Tmdb.Result r = results.get(i);
        final int gen = ++generation;
        resultTitle.setText(r.title);
        resultMeta.setText(Tmdb.meta(r, null));
        resultBlurb.setText(r.overview);
        resultCount.setText(results.size() > 1 ? "‹ " + (i + 1) + " / " + results.size() + " ›" : "");
        resultImage.setImageBitmap(null);
        load(Tmdb.imageUrl("w300", r.backdrop), Px.i(192), Px.i(108), new NovaActivity.Callback<Bitmap>() {
            @Override
            public void done(Bitmap b) {
                if (gen == generation) resultImage.setImageBitmap(b);
            }
        });
        backdrops.removeAllViews();
        backdrops.setTranslationX(0);
        backdropsTitle.setText(s(R.string.backdrops_for, r.title));
        showBackdropsHeader(true);
        nova.background(new Runnable() {
            @Override
            public void run() {
                Tmdb.Details d;
                try {
                    d = tmdb.details(r);
                } catch (Tmdb.Failure f) {
                    d = null;
                }
                final Tmdb.Details details = d;
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != generation || !isAttachedToWindow()) return;
                        if (details == null) {
                            status.setText(R.string.tmdb_error_offline);
                            return;
                        }
                        resultMeta.setText(Tmdb.meta(r, details));
                        showBackdrops(r, details.backdrops, gen);
                    }
                });
            }
        });
    }

    private void showBackdrops(final Tmdb.Result r, List<Tmdb.Backdrop> list, int gen) {
        if (list.isEmpty()) {
            backdropsTitle.setText(s(R.string.no_backdrops, r.title));
            return;
        }
        int tw = Px.i(Card.W), th = Px.i(Card.H);
        for (int i = 0; i < list.size(); i++) {
            final int n = i;
            final Tmdb.Backdrop b = list.get(i);
            final Card c = new Card(nova);
            c.text("", s(R.string.backdrop) + " · " + b.width + " × " + b.height);
            c.title.setVisibility(GONE);
            ((FrameLayout.LayoutParams) c.meta.getLayoutParams()).topMargin = 0;
            backdrops.addView(c, at(i * Card.PITCH_X, 0, Card.W, 160));
            final int g = gen;
            load(Tmdb.imageUrl("w780", b.path), tw, th, new NovaActivity.Callback<Bitmap>() {
                @Override
                public void done(Bitmap bm) {
                    if (g == generation) c.image(bm);
                }
            });
            c.onFocus(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    if (!has) return;
                    float shift = n > 4 ? -(n - 4) * Card.PITCH_X : 0;
                    backdrops.animate().translationX(Px.f(shift)).setDuration(look.ms(450))
                            .setInterpolator(Look.EASE_OUT).start();
                }
            });
            c.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    choose(r, b, n);
                }
            });
        }
    }

    /** Downloads the original, keeps it on the TV and makes it this app's Top Shelf. */
    private void choose(final Tmdb.Result r, final Tmdb.Backdrop b, final int n) {
        if (downloading) return;
        final String url = Tmdb.imageUrl("original", b.path);
        if (url == null) return;
        downloading = true;
        nova.showToast(s(R.string.downloading));
        final File cache = nova.getCacheDir();
        nova.background(new Runnable() {
            @Override
            public void run() {
                ImageImport.Kept k = null;
                File temp = null;
                try {
                    temp = File.createTempFile("tmdb-", ".part", cache);
                    Tmdb.download(url, temp, ImageImport.MAX_SOURCE);
                    k = ImageImport.keep(temp, store.dir(), "tmdb-" + r.type + "-" + r.id + "-" + (n + 1));
                } catch (Tmdb.Failure | java.io.IOException e) {
                    k = null;
                } finally {
                    if (temp != null && temp.exists() && !temp.delete()) temp.deleteOnExit();
                }
                final ImageImport.Kept kept = k;
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        downloading = false;
                        if (kept == null) {
                            nova.showToast(s(R.string.tmdb_error_offline));
                            return;
                        }
                        store.setFileTitle(kept.file.getName(), r.title);
                        store.setImage(app.pkg, kept.file);
                        store.setTitle(app.pkg, r.title);
                        nova.forgetShelf(app.pkg);
                        nova.showToast(s(R.string.backdrop_saved, r.title));
                        nova.closeScreen();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------------- image cache

    /** A TMDB image: from memory, from the small disk cache, or downloaded (only from TMDB's image host). */
    private void load(final String url, final int w, final int h, final NovaActivity.Callback<Bitmap> into) {
        if (url == null) return;
        Bitmap cached = THUMBS.get(url);
        if (cached != null) {
            into.done(cached);
            return;
        }
        final File dir = new File(nova.getCacheDir(), "tmdb");
        nova.background(new Runnable() {
            @Override
            public void run() {
                if (!dir.isDirectory() && !dir.mkdirs()) return;
                File f = new File(dir, hash(url) + ".img");
                Bitmap b = null;
                try {
                    if (!f.isFile()) {
                        File part = new File(dir, f.getName() + ".part");
                        Tmdb.download(url, part, 4L * 1024 * 1024);
                        if (!part.renameTo(f) && !part.delete()) part.deleteOnExit();
                        trim(dir);
                    }
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                    int sample = 1;
                    while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2;
                    BitmapFactory.Options d = new BitmapFactory.Options();
                    d.inSampleSize = sample;
                    b = BitmapFactory.decodeFile(f.getAbsolutePath(), d);
                } catch (Tmdb.Failure | RuntimeException | OutOfMemoryError e) {
                    b = null;
                }
                if (b == null) return;
                final Bitmap bm = b;
                THUMBS.put(url, bm);
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        into.done(bm);
                    }
                });
            }
        });
    }

    /** Keeps the thumbnail cache under 25 MB, oldest out first. */
    private static void trim(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_CACHE) return;
        List<File> list = new ArrayList<>(Arrays.asList(files));
        Collections.sort(list, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        for (File f : list) {
            if (total <= DISK_CACHE * 3 / 4) break;
            total -= f.length();
            if (!f.delete()) f.deleteOnExit();
        }
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 12; i++) b.append(String.format(Locale.ROOT, "%02x", d[i] & 0xff));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}
