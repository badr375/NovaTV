package io.github.badr375.novatv;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.nayuki.qrcodegen.QrCode;

/**
 * Import Artwork, as in the approved design: pictures from a USB drive or the TV's storage in a grid (low-resolution
 * ones flagged), or sent from a phone. Phone Upload is off until the person turns it on here; it then shows a QR
 * code, the address and a pairing code, asks before receiving anything, and turns itself off after the transfer,
 * after 10 minutes, or when this screen closes. Every image is checked and re-encoded ({@link ImageImport}).
 */
final class ImportScreen extends Screen {
    static final int TARGET_ART = 0;
    static final int TARGET_WALLPAPER = 1;
    static final int TARGET_COLLECTION = 2;

    private static final int SRC_USB = 0;
    private static final int SRC_TV = 1;
    private static final int SRC_PHONE = 2;
    private static final int REQ_READ = 41;

    private final int target;
    private final AppCatalog.App app;
    private final ShelfStore store;
    private final List<GlassButton> sources = new ArrayList<>();
    private FrameLayout body;
    private TextView headTitle;
    private TextView headSub;
    private int source = -1;
    private int listGeneration;

    // Phone Upload.
    private UploadServer server;
    private FrameLayout phonePanel;
    private final List<View[]> incoming = new ArrayList<>();
    private UploadServer.Offer offer;
    private int receivedCount;

    ImportScreen(NovaActivity a, int target, AppCatalog.App app) {
        super(a);
        this.target = target;
        this.app = app;
        store = a.shelfStore();
    }

    /** A picture found on the TV or a USB drive. */
    private static final class Picture {
        final Uri uri;
        final String name;
        final int width;
        final int height;

        Picture(Uri uri, String name, int width, int height) {
            this.uri = uri;
            this.name = name;
            this.width = width;
            this.height = height;
        }
    }

    @Override
    View build() {
        backdrop(false);
        LinearLayout head = new LinearLayout(nova);
        head.setOrientation(LinearLayout.VERTICAL);
        headTitle = Ui.label(nova, 28, Ui.SEMIBOLD + 100, WHITE);
        headTitle.setLetterSpacing(-0.01f);
        head.addView(headTitle, new LinearLayout.LayoutParams(-2, -2));
        headSub = Ui.label(nova, 15, Ui.MEDIUM, 0x99FFFFFF);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.topMargin = Px.i(4);
        head.addView(headSub, sl);
        addView(head, at(293, 40, 934, 70));
        body = new FrameLayout(nova);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        addView(body, new LayoutParams(-1, -1));

        FrameLayout side = sidebar();
        IconCircle b = new IconCircle(nova, Icons.UPLOAD, 0x33FFFFFF, 0x33FFFFFF, WHITE, WHITE);
        b.setIconFraction(18f / 33f);
        header(side, b, s(R.string.import_artwork), false);
        String[][] icons = {Icons.USB, Icons.FOLDER, Icons.PHONE};
        int[] names = {R.string.usb_drive, R.string.tv_storage, R.string.from_phone};
        for (int i = 0; i < 3; i++) {
            final int src = i;
            final GlassButton r = sideRow(side, 86 + i * 52, icons[i], s(names[i]), null);
            final View.OnFocusChangeListener own = r.getOnFocusChangeListener();
            r.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    own.onFocusChange(v, has);
                    if (has && source != src) showSource(src);
                }
            });
            sources.add(r);
        }
        section(side, 415, s(R.string.best_results));
        TextView tips = Ui.label(nova, 13, Ui.MEDIUM, 0xBFFFFFFF);
        tips.setSingleLine(false);
        tips.setLineSpacing(0, 1.45f);
        tips.setText(R.string.import_tips);
        side.addView(tips, at(16, 443, 195, 150));
        done(side);
        showSource(SRC_USB);
        return sources.get(0);
    }

    @Override
    boolean back() {
        View f = findFocus();
        if (f != null && !sources.contains(f) && source >= 0) {
            sources.get(source).requestFocus();
            return true;
        }
        return false;
    }

    @Override
    void paused() {
        stopServer();
    }

    @Override
    void closed() {
        stopServer();
        super.closed();
    }

    @Override
    void resumed() {
        if (source == SRC_USB || source == SRC_TV) showSource(source);
    }

    private void showSource(int src) {
        if (source == SRC_PHONE && src != SRC_PHONE) stopServer();
        source = src;
        for (int i = 0; i < sources.size(); i++) sources.get(i).setSelectedFill(i == src, 0x38FFFFFF);
        body.removeAllViews();
        phonePanel = null;
        if (src == SRC_PHONE) {
            headTitle.setText(R.string.from_your_phone);
            headSub.setText(R.string.over_home_wifi);
            phoneOff();
            return;
        }
        headTitle.setText(src == SRC_USB ? s(R.string.usb_drive) : s(R.string.pictures));
        headSub.setText("");
        if (!canRead()) {
            message(s(R.string.storage_permission_title), s(R.string.storage_permission_text),
                    s(R.string.allow_access), new Runnable() {
                        @Override
                        public void run() {
                            nova.requestPermissions(new String[]{readPermission()}, REQ_READ);
                        }
                    });
            return;
        }
        final int gen = ++listGeneration;
        final Context c = nova.getApplicationContext();
        nova.background(new Runnable() {
            @Override
            public void run() {
                final String[] label = new String[1];
                final List<Picture> found = list(c, src == SRC_USB, label);
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        if (gen == listGeneration && isAttachedToWindow()) showPictures(src, found, label[0]);
                    }
                });
            }
        });
    }

    private static String readPermission() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES"
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean canRead() {
        return nova.checkSelfPermission(readPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    /** A centred message with one button, in place of the grid. */
    private void message(String title, String text, String button, final Runnable action) {
        LinearLayout col = new LinearLayout(nova);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t = Ui.label(nova, 24, Ui.SEMIBOLD + 100, WHITE);
        t.setGravity(Gravity.CENTER);
        t.setText(title);
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView m = Ui.label(nova, 17, Ui.MEDIUM, 0xCCFFFFFF);
        m.setGravity(Gravity.CENTER);
        m.setSingleLine(false);
        m.setLineSpacing(0, 1.45f);
        m.setText(text);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(Px.i(560), -2);
        ml.topMargin = Px.i(16);
        col.addView(m, ml);
        if (button != null) {
            GlassButton b = nova.pillButton(button, true);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    action.run();
                }
            });
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, Px.i(52));
            bl.topMargin = Px.i(24);
            col.addView(b, bl);
        }
        body.addView(col, at(293, 200, 934, 360));
    }

    // ------------------------------------------------------------------------------- USB, TV storage

    /** Pictures on the TV's own storage or on removable drives, newest first, at most 200. */
    static List<Picture> list(Context c, boolean usb, String[] label) {
        List<Picture> out = new ArrayList<>();
        ContentResolver cr = c.getContentResolver();
        List<String> volumes = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 29) {
            for (String v : MediaStore.getExternalVolumeNames(c)) {
                boolean primary = MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(v);
                if (primary != usb) volumes.add(v);
            }
        } else {
            volumes.add("external");
        }
        String primaryPath = Environment.getExternalStorageDirectory().getAbsolutePath();
        for (String v : volumes) {
            Uri base = MediaStore.Images.Media.getContentUri(v);
            String[] cols = Build.VERSION.SDK_INT >= 29
                    ? new String[]{MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT}
                    : new String[]{MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT, "_data"};
            try (Cursor cur = cr.query(base, cols, null, null, MediaStore.Images.Media.DATE_MODIFIED + " DESC")) {
                if (cur == null) continue;
                while (cur.moveToNext() && out.size() < 200) {
                    if (Build.VERSION.SDK_INT < 29) {
                        String path = cur.getString(4);
                        boolean primary = path != null && path.startsWith(primaryPath);
                        if (primary == usb) continue;
                    }
                    String name = cur.getString(1);
                    String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
                    if (!(lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")
                            || lower.endsWith(".webp"))) {
                        continue;
                    }
                    out.add(new Picture(ContentUris.withAppendedId(base, cur.getLong(0)), name, cur.getInt(2),
                            cur.getInt(3)));
                }
            } catch (RuntimeException e) {
                // A drive that went away while it was read.
            }
        }
        if (usb) {
            try {
                StorageManager sm = (StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
                for (StorageVolume v : sm.getStorageVolumes()) {
                    if (v.isRemovable()) {
                        label[0] = v.getDescription(c);
                        break;
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
        return out;
    }

    private void showPictures(int src, List<Picture> pictures, String label) {
        if (src == SRC_USB && label != null) headTitle.setText(label);
        String where = s(src == SRC_USB ? R.string.usb_drive_lower : R.string.tv_storage_lower);
        headSub.setText(where + " · " + getResources().getQuantityString(R.plurals.images, pictures.size(),
                pictures.size()));
        if (pictures.isEmpty() && (src == SRC_USB || !nova.canPickPhoto())) {
            message(s(src == SRC_USB ? R.string.no_usb_title : R.string.no_pictures_title),
                    s(src == SRC_USB ? R.string.no_usb_text : R.string.no_pictures_text), null, null);
            return;
        }
        ScrollView scroll = new ScrollView(nova);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        FrameLayout grid = new FrameLayout(nova);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        scroll.addView(grid, new FrameLayout.LayoutParams(-1, -2));
        body.addView(scroll, at(287, 122, 946, 598));
        int tw = Px.i(Card.W), th = Px.i(Card.H);
        int i = 0;
        for (final Picture p : pictures) {
            boolean low = p.width > 0 && ShelfOptions.lowResolution(p.width, p.height);
            String meta = p.width > 0 ? p.width + " × " + p.height : "";
            if (low) meta += " · " + s(R.string.low_resolution);
            final Card c = new Card(nova).text(p.name, meta).metaColor(low ? 0xFFFFB340 : 0x99FFFFFF);
            grid.addView(c, at(6 + (i % 4) * Card.PITCH_X, 6 + (i / 4) * 206f, Card.W, 180));
            thumb(p.uri, tw, th, c);
            c.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    importPicture(p);
                }
            });
            i++;
        }
        if (src == SRC_TV && nova.canPickPhoto()) {
            Card pick = new Card(nova).tool(Icons.FOLDER, s(R.string.file_picker)).text(s(R.string.file_picker),
                    s(R.string.file_picker_sub));
            grid.addView(pick, at(6 + (i % 4) * Card.PITCH_X, 6 + (i / 4) * 206f, Card.W, 180));
            pick.onClick(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (target == TARGET_WALLPAPER) nova.pickPhoto();
                    else nova.pickShelfImage(app != null ? app.pkg : null);
                }
            });
        }
        // Grid pages keep a little space at the end, so the last row's names can grow on focus.
        View spacer = new View(nova);
        grid.addView(spacer, at(0, 6 + ((i + 3) / 4 + 1) * 206f, 1, 40));
    }

    private void thumb(final Uri uri, final int w, final int h, final Card into) {
        final ContentResolver cr = nova.getContentResolver();
        nova.background(new Runnable() {
            @Override
            public void run() {
                final Bitmap b = decodeThumb(cr, uri, w, h);
                if (b == null) return;
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        into.image(b);
                    }
                });
            }
        });
    }

    static Bitmap decodeThumb(ContentResolver cr, Uri uri, int w, int h) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = cr.openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            if (o.outWidth <= 0) return null;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            try (InputStream in = cr.openInputStream(uri)) {
                return BitmapFactory.decodeStream(in, null, d);
            }
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private File targetDir(String use) {
        return UploadServer.USE_WALLPAPER.equals(use) || target == TARGET_WALLPAPER ? nova.wallpaperDir()
                : store.dir();
    }

    private void importPicture(final Picture p) {
        final ContentResolver cr = nova.getContentResolver();
        final File dir = targetDir(null);
        final File temp = nova.getCacheDir();
        nova.showToast(s(R.string.importing, p.name));
        nova.background(new Runnable() {
            @Override
            public void run() {
                final ImageImport.Kept k = ImageImport.keep(cr, p.uri, temp, dir, (source == SRC_USB ? "usb-" : "tv-")
                        + p.name);
                nova.onMain(new Runnable() {
                    @Override
                    public void run() {
                        if (k == null) {
                            nova.showToast(s(R.string.photo_failed));
                            return;
                        }
                        kept(k, p.name, null);
                        nova.showToast(s(R.string.imported_one, p.name));
                        if (target != TARGET_COLLECTION) nova.closeScreen();
                    }
                });
            }
        });
    }

    /** After an image was kept: its title, and what it is for. Main thread. */
    private void kept(ImageImport.Kept k, String original, String use) {
        String title = ShelfOptions.titleFromFile(original);
        if (!UploadServer.USE_WALLPAPER.equals(use) && target != TARGET_WALLPAPER) {
            store.setFileTitle(k.file.getName(), title);
            if (target == TARGET_ART && app != null && use == null) {
                store.setImage(app.pkg, k.file);
                nova.forgetShelf(app.pkg);
            }
        } else if (target == TARGET_WALLPAPER && use == null) {
            nova.prefs().edit().putString(Look.K_WALLPAPER, "file:" + k.file.getName()).apply();
            look.load(nova.prefs());
            nova.lookChanged(false, true, true);
        }
    }

    // ------------------------------------------------------------------------------------ phone

    private FrameLayout phonePanel() {
        body.removeAllViews();
        GlassView panel = new GlassView(nova, Px.f(30), true);
        panel.setTone(0x24FFFFFF);
        panel.setElevation(Px.f(18));
        FrameLayout inner = new FrameLayout(nova);
        inner.setPadding(Px.i(40), Px.i(40), Px.i(40), Px.i(40));
        inner.setClipChildren(false);
        inner.setClipToPadding(false);
        panel.addView(inner, new FrameLayout.LayoutParams(-1, -1));
        body.addView(panel, at(293, 120, 934, 440));
        phonePanel = inner;
        return inner;
    }

    private LinearLayout centred(FrameLayout panel) {
        LinearLayout col = new LinearLayout(nova);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        panel.addView(col, new FrameLayout.LayoutParams(-1, -1));
        return col;
    }

    private TextView line(LinearLayout col, float size, int weight, int color, CharSequence text, float top) {
        TextView t = Ui.label(nova, size, weight, color);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(false);
        t.setLineSpacing(0, 1.45f);
        t.setText(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Px.i(top);
        col.addView(t, lp);
        return t;
    }

    private IconCircle bigBadge(String[] icon, int color) {
        IconCircle c = new IconCircle(nova, icon, color, color, WHITE, WHITE);
        c.setIconFraction(30f / 64f);
        return c;
    }

    /** Off: what Phone Upload does, and the button that turns it on. */
    private void phoneOff() {
        FrameLayout p = phonePanel();
        LinearLayout col = centred(p);
        col.addView(bigBadge(Icons.PHONE, 0x2EFFFFFF), new LinearLayout.LayoutParams(Px.i(64), Px.i(64)));
        line(col, 24, Ui.SEMIBOLD + 100, WHITE, s(R.string.phone_off_title), 16);
        TextView t = line(col, 17, Ui.MEDIUM, 0xCCFFFFFF, s(R.string.phone_off_text), 16);
        t.setMaxWidth(Px.i(560));
        GlassButton on = nova.pillButton(s(R.string.phone_turn_on), true);
        on.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startServer();
            }
        });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, Px.i(52));
        bl.topMargin = Px.i(24);
        col.addView(on, bl);
        line(col, 13, Ui.MEDIUM, 0x8CFFFFFF, s(R.string.phone_off_note), 16);
    }

    private void startServer() {
        java.net.InetAddress lan = SystemActions.lanAddress(nova);
        if (lan == null) {
            nova.showToast(s(R.string.phone_no_network));
            return;
        }
        Map<String, byte[]> pages = new HashMap<>();
        try {
            byte[] index = asset("web/index.html");
            pages.put("/", index);
            pages.put("/index.html", index);
            pages.put("/app.js", asset("web/app.js"));
            pages.put("/app.css", asset("web/app.css"));
        } catch (IOException e) {
            nova.showToast(s(R.string.phone_failed));
            return;
        }
        File temp = new File(nova.getCacheDir(), "upload");
        if (!temp.isDirectory() && !temp.mkdirs()) {
            nova.showToast(s(R.string.phone_failed));
            return;
        }
        server = new UploadServer(temp, listener, new SecureRandom(), pages);
        try {
            server.start(lan, 8080);
        } catch (IOException e) {
            server = null;
            nova.showToast(s(R.string.phone_failed));
            return;
        }
        phoneWaiting();
    }

    private byte[] asset(String path) throws IOException {
        try (InputStream in = nova.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private void stopServer() {
        UploadServer s = server;
        server = null;
        if (s != null && s.running()) s.stop(UploadServer.STOP_USER);
    }

    /** Waiting: the QR code, the address and the pairing code, Stop. */
    private void phoneWaiting() {
        if (server == null) return;
        FrameLayout p = phonePanel();
        LinearLayout row = new LinearLayout(nova);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout qrCard = new FrameLayout(nova);
        qrCard.setBackground(NovaActivity.roundFill(0xFFFFFFFF, Px.f(22)));
        ImageView qr = new ImageView(nova);
        qr.setImageBitmap(qr(server.url(), Px.i(244)));
        qr.setContentDescription(s(R.string.qr_code));
        qrCard.addView(qr, new FrameLayout.LayoutParams(Px.i(244), Px.i(244), Gravity.CENTER));
        row.addView(qrCard, new LinearLayout.LayoutParams(Px.i(280), Px.i(280)));
        LinearLayout col = new LinearLayout(nova);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.label(nova, 24, Ui.SEMIBOLD + 100, WHITE);
        t.setText(R.string.phone_scan);
        col.addView(t, new LinearLayout.LayoutParams(-2, -2));
        TextView or = Ui.label(nova, 16, Ui.MEDIUM, 0xCCFFFFFF);
        or.setText(R.string.phone_or_open);
        addTo(col, or, 12);
        TextView url = Ui.label(nova, 22, Ui.SEMIBOLD, WHITE);
        url.setFontFeatureSettings("tnum");
        url.setText("http://" + server.host());
        addTo(col, url, 12);
        TextView cl = Ui.label(nova, 13, Ui.SEMIBOLD, 0x99FFFFFF);
        cl.setText(R.string.pairing_code);
        addTo(col, cl, 16);
        TextView code = Ui.label(nova, 44, Ui.SEMIBOLD + 100, WHITE);
        code.setLetterSpacing(0.12f);
        code.setFontFeatureSettings("tnum");
        String c = server.code();
        code.setText(c.substring(0, 3) + " " + c.substring(3));
        addTo(col, code, 12);
        LinearLayout actions = new LinearLayout(nova);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        GlassButton stop = nova.pillButton(s(R.string.stop), false);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopServer();
                phoneOff();
            }
        });
        actions.addView(stop, new LinearLayout.LayoutParams(-2, Px.i(52)));
        final View dot = new View(nova);
        dot.setBackground(NovaActivity.roundFill(0xFF30D158, Px.f(5)));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Px.i(9), Px.i(9));
        dl.leftMargin = Px.i(16);
        dl.rightMargin = Px.i(8);
        actions.addView(dot, dl);
        if (!look.reduceMotion) {
            android.animation.ObjectAnimator pulse = android.animation.ObjectAnimator.ofFloat(dot, View.ALPHA, 1f,
                    0.25f);
            pulse.setDuration(700);
            pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            pulse.start();
        }
        TextView wait = Ui.label(nova, 14, Ui.MEDIUM, 0xB3FFFFFF);
        wait.setText(R.string.phone_waiting);
        actions.addView(wait, new LinearLayout.LayoutParams(-2, -2));
        addTo(col, actions, 18);
        LinearLayout.LayoutParams colL = new LinearLayout.LayoutParams(0, -2, 1f);
        colL.leftMargin = Px.i(44);
        row.addView(col, colL);
        p.addView(row, new FrameLayout.LayoutParams(-1, -1));
        stop.requestFocus();
    }

    private static void addTo(LinearLayout col, View v, float top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Px.i(top);
        col.addView(v, lp);
    }

    /** A QR code as a sharp bitmap: whole pixels per module, a quiet zone of 2 modules. */
    static Bitmap qr(String text, int size) {
        QrCode q = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int n = q.size + 4;
        int scale = Math.max(1, size / n);
        int px = n * scale;
        int[] pixels = new int[px * px];
        for (int y = 0; y < px; y++) {
            for (int x = 0; x < px; x++) {
                boolean dark = q.getModule(x / scale - 2, y / scale - 2);
                pixels[y * px + x] = dark ? 0xFF1D1D1F : 0xFFFFFFFF;
            }
        }
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        b.setPixels(pixels, 0, px, 0, 0, px, px);
        return b;
    }

    /** Receiving: one row per image, with its progress. */
    private void phoneReceiving() {
        FrameLayout p = phonePanel();
        incoming.clear();
        LinearLayout col = new LinearLayout(nova);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.label(nova, 24, Ui.SEMIBOLD + 100, WHITE);
        t.setText(getResources().getQuantityString(R.plurals.receiving, offer.count(), offer.count()));
        col.addView(t, new LinearLayout.LayoutParams(-2, -2));
        ScrollView scroll = new ScrollView(nova);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(nova);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        for (int i = 0; i < offer.count(); i++) {
            LinearLayout r = new LinearLayout(nova);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            ImageView th = new ImageView(nova);
            th.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.setBackground(NovaActivity.roundFill(0x1FFFFFFF, Px.f(9)));
            th.setClipToOutline(true);
            r.addView(th, new LinearLayout.LayoutParams(Px.i(128), Px.i(72)));
            LinearLayout right = new LinearLayout(nova);
            right.setOrientation(LinearLayout.VERTICAL);
            LinearLayout names = new LinearLayout(nova);
            names.setOrientation(LinearLayout.HORIZONTAL);
            TextView n = Ui.label(nova, 15, Ui.SEMIBOLD, WHITE);
            n.setText(offer.names.get(i));
            names.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView m = Ui.label(nova, 15, Ui.MEDIUM, 0x99FFFFFF);
            m.setText(ShelfStore.size(offer.sizes.get(i)));
            names.addView(m, new LinearLayout.LayoutParams(-2, -2));
            right.addView(names, new LinearLayout.LayoutParams(-1, -2));
            FrameLayout bar = new FrameLayout(nova);
            bar.setBackground(NovaActivity.roundFill(0x2EFFFFFF, Px.f(3)));
            View fill = new View(nova);
            fill.setBackground(NovaActivity.roundFill(0xFFFFFFFF, Px.f(3)));
            fill.setPivotX(0);
            fill.setScaleX(0f);
            bar.addView(fill, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, Px.i(6));
            bl.topMargin = Px.i(8);
            right.addView(bar, bl);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1f);
            rl.leftMargin = Px.i(18);
            r.addView(right, rl);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Px.i(18);
            list.addView(r, lp);
            incoming.add(new View[]{th, fill, m});
        }
        col.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        p.addView(col, new FrameLayout.LayoutParams(-1, -1));
        p.setFocusable(true);
        p.requestFocus();
    }

    private void progress(long bytesDone) {
        if (offer == null) return;
        long before = 0;
        for (int i = 0; i < incoming.size(); i++) {
            long size = offer.sizes.get(i);
            float f = Math.max(0f, Math.min(1f, (bytesDone - before) / (float) size));
            incoming.get(i)[1].setScaleX(f);
            before += size;
        }
    }

    /** Done: how many arrived; Phone Upload has turned itself off. */
    private void phoneDone(int count) {
        FrameLayout p = phonePanel();
        LinearLayout col = centred(p);
        IconCircle ok = bigBadge(Icons.CHECK, 0xFF30D158);
        col.addView(ok, new LinearLayout.LayoutParams(Px.i(64), Px.i(64)));
        line(col, 24, Ui.SEMIBOLD + 100, WHITE, getResources().getQuantityString(R.plurals.imported, count, count), 14);
        line(col, 16, Ui.MEDIUM, 0xBFFFFFFF, s(R.string.phone_turned_off), 14);
        LinearLayout actions = new LinearLayout(nova);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        View first = null;
        if (target != TARGET_WALLPAPER && offer != null && !UploadServer.USE_WALLPAPER.equals(offer.use)) {
            GlassButton choose = nova.pillButton(s(R.string.choose_shelf_artwork), true);
            choose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (target == TARGET_ART) {
                        nova.closeScreen();
                    } else {
                        List<AppCatalog.App> home = nova.homeApps();
                        if (!home.isEmpty()) nova.showScreen(new ArtworkScreen(nova, home.get(0)));
                    }
                }
            });
            actions.addView(choose, new LinearLayout.LayoutParams(-2, Px.i(52)));
            first = choose;
        }
        GlassButton more = nova.pillButton(s(R.string.send_more), false);
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startServer();
            }
        });
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, Px.i(52));
        if (first != null) ml.leftMargin = Px.i(14);
        actions.addView(more, ml);
        if (first == null) first = more;
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2);
        al.topMargin = Px.i(22);
        col.addView(actions, al);
        first.requestFocus();
    }

    private final UploadServer.Listener listener = new UploadServer.Listener() {
        @Override
        public void onOffer(final UploadServer.Offer o) {
            nova.onMain(new Runnable() {
                @Override
                public void run() {
                    final UploadServer s = server;
                    if (s == null || !isAttachedToWindow()) return;
                    nova.alert(s(R.string.phone_allow_title), s(R.string.phone_allow_text, o.address,
                            getResources().getQuantityString(R.plurals.images, o.count(), o.count()),
                            ShelfStore.size(o.total)), s(R.string.allow), s(R.string.dont_allow), false,
                            new Runnable() {
                                @Override
                                public void run() {
                                    offer = o;
                                    receivedCount = 0;
                                    s.allow();
                                    phoneReceiving();
                                }
                            }, new Runnable() {
                                @Override
                                public void run() {
                                    s.deny();
                                }
                            });
                }
            });
        }

        @Override
        public String onFile(File temp, final int index, final String name, final String use) {
            final ImageImport.Kept k = ImageImport.keep(temp, targetDir(use),
                    (UploadServer.USE_WALLPAPER.equals(use) ? "phone-wall-" : "phone-") + name);
            if (k == null) return null;
            final Bitmap thumb = Wallpapers.loadPhoto(k.file, Px.i(128), Px.i(72));
            nova.onMain(new Runnable() {
                @Override
                public void run() {
                    kept(k, name, use);
                    receivedCount++;
                    if (index < incoming.size()) {
                        if (thumb != null) ((ImageView) incoming.get(index)[0]).setImageBitmap(thumb);
                        ((TextView) incoming.get(index)[2]).setText(k.size());
                    }
                }
            });
            return k.size();
        }

        @Override
        public void onProgress(int filesDone, int filesTotal, final long bytesDone, long bytesTotal) {
            nova.onMain(new Runnable() {
                @Override
                public void run() {
                    progress(bytesDone);
                }
            });
        }

        @Override
        public void onFinished(final int imported) {
            nova.onMain(new Runnable() {
                @Override
                public void run() {
                    server = null;
                    if (isAttachedToWindow() && source == SRC_PHONE) phoneDone(imported);
                    if (UploadServer.USE_WALLPAPER.equals(offer != null ? offer.use : null)) {
                        nova.showToast(s(R.string.phone_wallpapers_added));
                    }
                }
            });
        }

        @Override
        public void onStopped(final String reason) {
            nova.onMain(new Runnable() {
                @Override
                public void run() {
                    if (UploadServer.STOP_DONE.equals(reason) || UploadServer.STOP_USER.equals(reason)) return;
                    server = null;
                    if (isAttachedToWindow() && source == SRC_PHONE) phoneOff();
                    nova.showToast(s(UploadServer.STOP_TIMEOUT.equals(reason) ? R.string.phone_timeout
                            : UploadServer.STOP_TRIES.equals(reason) ? R.string.phone_tries : R.string.phone_failed));
                }
            });
        }
    };
}
