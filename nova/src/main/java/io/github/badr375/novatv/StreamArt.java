package io.github.badr375.novatv;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Top Shelf artwork from what a streaming app offers. Android gives a third-party launcher no way to read another
 * app's content (the TV Provider is limited to each app's own rows; only system apps read it all), so NovaTV asks
 * The Movie Database which titles that service streams in the TV's region (availability from JustWatch), and shows
 * one of their backdrops: a different one each day.
 *
 * <p>Only with the Movie Database turned on, only for apps that match a streaming service, and only when the app is
 * focused on the Home Screen. Per app at most two small requests a day and one image (about 200 KB, w1280); the
 * list of services once a week. Everything is cached in NovaTV's cache folder, at most {@value #MAX_IMAGES} images.
 * Pure Java, unit-tested.
 */
final class StreamArt {
    static final long DAY = 24L * 60 * 60 * 1000;
    static final long LIST_TTL = DAY;
    static final long PROVIDERS_TTL = 7 * DAY;
    static final long NO_MATCH_TTL = 7 * DAY;
    static final int MAX_IMAGES = 24;
    static final int MAX_ITEMS = 12;
    static final long MAX_IMAGE_BYTES = 4L * 1024 * 1024;

    /**
     * Apps whose label is not the service's name in TMDB, by package: the names to look for. Other apps are matched by
     * their own label ("Netflix", "Disney+", "Hulu", "Peacock", ...).
     */
    private static final String[][] ALIASES = {
            {"com.amazon.amazonvideo.livingroom", "amazonprimevideo", "primevideo"},
            {"com.amazon.avod.thirdpartyclient", "amazonprimevideo", "primevideo"},
            {"com.disney.disneyplus", "disneyplus"},
            {"com.apple.atve.androidtv.appletv", "appletvplus", "appletv"},
            {"com.wbd.stream", "max", "hbomax"},
            {"com.hbo.hbonow", "max", "hbomax"},
            {"com.cbs.ott", "paramountplus"},
            {"com.peacocktv.peacockandroid", "peacock", "peacockpremium"},
            {"com.crunchyroll.crunchyroid", "crunchyroll"},
            {"com.google.android.youtube.tv", "youtube", "youtubepremium"},
            {"com.google.android.youtube.tvunplugged", "youtubetv"},
            {"com.google.android.videos", "googleplaymovies", "googletv"},
            {"com.plexapp.android", "plex", "plexchannel"},
            {"com.mubi", "mubi"},
            {"com.hulu.livingroomplus", "hulu"},
            {"tv.pluto.android", "plutotv"},
            {"com.tubitv", "tubitv", "tubi"},
            {"com.netflix.ninja", "netflix"},
            {"com.netflix.mediaclient", "netflix"},
            {"com.canal.android.canal", "canalplus"},
            {"com.viaplay.android", "viaplay"},
            {"no.tv2.sumo", "tv2play"},
            {"com.skyshowtime.skyshowtime.google", "skyshowtime"},
            {"com.britbox.tv", "britbox"},
    };

    /** A backdrop for the Top Shelf: the image on disk and the title it belongs to. */
    static final class Art {
        final File file;
        final String title;
        /** True when a newer choice should be fetched (the list is old, or today's image is not here yet). */
        final boolean stale;

        Art(File file, String title, boolean stale) {
            this.file = file;
            this.title = title;
            this.stale = stale;
        }
    }

    private StreamArt() {
    }

    /** The service id for an app, or -1: by its package's known names, then by its own label. */
    static int match(String pkg, String label, Map<String, Integer> providers) {
        for (String[] a : ALIASES) {
            if (!a[0].equals(pkg)) continue;
            for (int i = 1; i < a.length; i++) {
                Integer id = providers.get(a[i]);
                if (id != null) return id;
            }
        }
        String key = Tmdb.normalise(label);
        if (key.length() < 3) return -1;
        Integer id = providers.get(key);
        if (id == null) id = providers.get(key + "plus");
        return id != null ? id : -1;
    }

    /** Today's pick among {@code count} items for an app: steady through the day, different for each app. */
    static int pick(int count, long nowMillis, String pkg) {
        if (count <= 0) return -1;
        long day = nowMillis / DAY;
        return (int) Math.floorMod(day + (pkg.hashCode() & 0x7fffffffL), (long) count);
    }

    /** The TMDB region from the TV's locale ("IS", "US"); "US" when the TV has none. */
    static String region(Locale l) {
        String c = l.getCountry();
        return c != null && c.matches("[A-Z]{2}") ? c : "US";
    }

    // ------------------------------------------------------------------------------- the cache

    private static File listFile(File dir, String pkg) {
        return new File(dir, "list-" + safe(pkg) + ".json");
    }

    private static File imageFile(File dir, String pkg, String path) {
        return new File(dir, "art-" + safe(pkg) + "-" + hash(path) + ".jpg");
    }

    /** What the cache holds for an app now, with no network: null when there is nothing to show. */
    static Art cached(File dir, String pkg, long now) {
        Map<String, Object> list = readJson(listFile(dir, pkg));
        if (list == null) return null;
        List<Object> items = Json.list(list.get("items"));
        boolean old = now - (long) Json.num(list, "t", 0) > LIST_TTL;
        if (items.isEmpty()) return null;
        int i = pick(items.size(), now, pkg);
        Map<String, Object> item = Json.object(items.get(i));
        File today = imageFile(dir, pkg, Json.str(item, "path"));
        if (today.isFile()) return new Art(today, Json.str(item, "title"), old);
        // Yesterday's image keeps the Top Shelf filled until today's arrives (or while offline).
        for (Object o : items) {
            Map<String, Object> other = Json.object(o);
            File f = imageFile(dir, pkg, Json.str(other, "path"));
            if (f.isFile()) return new Art(f, Json.str(other, "title"), true);
        }
        return null;
    }

    /** Whether the network should be asked about this app now (nothing cached, or the cache is old). */
    static boolean wanted(File dir, String pkg, long now) {
        Map<String, Object> list = readJson(listFile(dir, pkg));
        if (list == null) return true;
        long age = now - (long) Json.num(list, "t", 0);
        if (Json.list(list.get("items")).isEmpty()) return age > NO_MATCH_TTL;
        Art a = cached(dir, pkg, now);
        return a == null || a.stale || age > LIST_TTL;
    }

    /**
     * Brings an app's cache up to date: the list of services (weekly), the app's popular titles (daily), today's
     * backdrop. Network; call on a worker thread. Returns the art to show, or null when the app is not a service.
     */
    static Art refresh(File dir, Tmdb tmdb, String pkg, String label, String region, long now) throws Tmdb.Failure {
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        Map<String, Object> list = readJson(listFile(dir, pkg));
        boolean fresh = list != null && now - (long) Json.num(list, "t", 0) <= LIST_TTL
                && region.equals(Json.str(list, "region"));
        if (!fresh) {
            int provider = match(pkg, label, providers(dir, tmdb, region, now));
            List<Tmdb.Result> picked = new ArrayList<>();
            if (provider > 0) {
                List<Tmdb.Result> movies = tmdb.discover(Tmdb.MOVIE, provider, region);
                List<Tmdb.Result> shows = tmdb.discover(Tmdb.TV, provider, region);
                for (int i = 0; picked.size() < MAX_ITEMS && (i < movies.size() || i < shows.size()); i++) {
                    if (i < shows.size() && shows.get(i).backdrop != null) picked.add(shows.get(i));
                    if (i < movies.size() && movies.get(i).backdrop != null && picked.size() < MAX_ITEMS) {
                        picked.add(movies.get(i));
                    }
                }
            }
            StringBuilder b = new StringBuilder("{\"t\":").append(now).append(",\"region\":")
                    .append(Json.quote(region)).append(",\"items\":[");
            for (int i = 0; i < picked.size(); i++) {
                if (i > 0) b.append(',');
                b.append("{\"title\":").append(Json.quote(picked.get(i).title)).append(",\"path\":")
                        .append(Json.quote(picked.get(i).backdrop)).append('}');
            }
            writeText(listFile(dir, pkg), b.append("]}").toString());
            list = readJson(listFile(dir, pkg));
            if (list == null) return null;
        }
        List<Object> items = Json.list(list.get("items"));
        if (items.isEmpty()) return null;
        Map<String, Object> item = Json.object(items.get(pick(items.size(), now, pkg)));
        String path = Json.str(item, "path");
        File target = imageFile(dir, pkg, path);
        if (!target.isFile()) {
            String url = Tmdb.imageUrl("w1280", path);
            if (url == null) return null;
            File part = new File(dir, target.getName() + ".part");
            Tmdb.download(url, part, MAX_IMAGE_BYTES);
            if (!part.renameTo(target)) {
                if (!part.delete()) part.deleteOnExit();
                return null;
            }
            // One image per app, and at most MAX_IMAGES in all.
            deleteOthers(dir, pkg, target);
            trim(dir);
        }
        return new Art(target, Json.str(item, "title"), false);
    }

    private static Map<String, Integer> providers(File dir, Tmdb tmdb, String region, long now) throws Tmdb.Failure {
        File f = new File(dir, "providers-" + safe(region) + ".json");
        Map<String, Object> cached = readJson(f);
        if (cached != null && now - (long) Json.num(cached, "t", 0) <= PROVIDERS_TTL) {
            Map<String, Integer> out = new java.util.HashMap<>();
            for (Map.Entry<String, Object> e : Json.object(cached.get("p")).entrySet()) {
                if (e.getValue() instanceof Double) out.put(e.getKey(), ((Double) e.getValue()).intValue());
            }
            return out;
        }
        Map<String, Integer> all = new java.util.HashMap<>(Tmdb.parseProviders(tmdb.providersJson(Tmdb.TV, region)));
        for (Map.Entry<String, Integer> e : Tmdb.parseProviders(tmdb.providersJson(Tmdb.MOVIE, region)).entrySet()) {
            if (!all.containsKey(e.getKey())) all.put(e.getKey(), e.getValue());
        }
        StringBuilder b = new StringBuilder("{\"t\":").append(now).append(",\"p\":{");
        boolean first = true;
        for (Map.Entry<String, Integer> e : all.entrySet()) {
            if (!first) b.append(',');
            first = false;
            b.append(Json.quote(e.getKey())).append(':').append(e.getValue());
        }
        writeText(f, b.append("}}").toString());
        return all;
    }

    private static void deleteOthers(File dir, String pkg, File keep) {
        File[] files = dir.listFiles();
        if (files == null) return;
        String prefix = "art-" + safe(pkg) + "-";
        for (File f : files) {
            if (f.getName().startsWith(prefix) && !f.equals(keep) && !f.delete()) f.deleteOnExit();
        }
    }

    /** At most MAX_IMAGES backdrops, the least recently fetched out first. */
    static void trim(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        List<File> images = new ArrayList<>();
        for (File f : files) if (f.getName().startsWith("art-") && f.getName().endsWith(".jpg")) images.add(f);
        if (images.size() <= MAX_IMAGES) return;
        Collections.sort(images, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        for (File f : images.subList(0, images.size() - MAX_IMAGES)) {
            if (!f.delete()) f.deleteOnExit();
        }
    }

    /** Clears everything (Settings › Movie Database › Clear Downloaded Artwork). */
    static void clear(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) if (!f.delete()) f.deleteOnExit();
    }

    /** {count, bytes} of the cached backdrops. */
    static long[] usage(File dir) {
        File[] files = dir.listFiles();
        long n = 0, bytes = 0;
        if (files != null) {
            for (File f : files) {
                if (f.getName().startsWith("art-")) {
                    n++;
                    bytes += f.length();
                }
            }
        }
        return new long[]{n, bytes};
    }

    // --------------------------------------------------------------------------------- helpers

    private static String safe(String s) {
        return s.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(
                    (s == null ? "" : s).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(String.format(Locale.ROOT, "%02x", d[i] & 0xff));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(s == null ? 0 : s.hashCode());
        }
    }

    private static Map<String, Object> readJson(File f) {
        if (!f.isFile() || f.length() > 256 * 1024) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            Object o = Json.parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
            return o instanceof Map ? Json.object(o) : null;
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    private static void writeText(File f, String text) {
        File part = new File(f.getParentFile(), f.getName() + ".part");
        try (OutputStream out = new FileOutputStream(part)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            if (!part.delete()) part.deleteOnExit();
            return;
        }
        if (!part.renameTo(f) && !part.delete()) part.deleteOnExit();
    }

    static List<String> aliasPackages() {
        List<String> out = new ArrayList<>();
        for (String[] a : ALIASES) out.add(a[0]);
        return Arrays.asList(out.toArray(new String[0]));
    }
}
