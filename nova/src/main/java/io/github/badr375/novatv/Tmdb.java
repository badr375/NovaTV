package io.github.badr375.novatv;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The Movie Database (TMDB), used only when the person has turned it on and given NovaTV their own API Read Access
 * Token (or v3 API key). Calls are made only while they search or download a backdrop: nothing runs in the background.
 * HTTPS only; the token travels in a header (or the key as a parameter of an HTTPS URL) and is never logged. Pure
 * Java, so parsing is unit-tested.
 *
 * <p>Attribution, as TMDB requires: "This product uses the TMDB API but is not endorsed or certified by TMDB."
 */
final class Tmdb {
    static final String API = "https://api.themoviedb.org/3";
    static final String IMAGES = "https://image.tmdb.org/t/p/";
    static final String MOVIE = "movie";
    static final String TV = "tv";

    private static final Pattern IMAGE_PATH = Pattern.compile("^/[A-Za-z0-9_-]+\\.(jpg|jpeg|png|webp)$");
    private static final Pattern V3_KEY = Pattern.compile("^[0-9a-fA-F]{32}$");
    private static final long MAX_JSON = 2L * 1024 * 1024;

    /** A failure with a message to show. */
    static final class Failure extends Exception {
        final int kind;

        static final int OFFLINE = 1;
        static final int TOKEN = 2;
        static final int SERVER = 3;

        Failure(int kind) {
            super(kind == TOKEN ? "token" : kind == OFFLINE ? "offline" : "server");
            this.kind = kind;
        }
    }

    static final class Result {
        final String type;
        final long id;
        final String title;
        final String year;
        final String overview;
        final String backdrop;

        Result(String type, long id, String title, String year, String overview, String backdrop) {
            this.type = type;
            this.id = id;
            this.title = title;
            this.year = year;
            this.overview = overview;
            this.backdrop = backdrop;
        }
    }

    static final class Backdrop {
        final String path;
        final int width;
        final int height;

        Backdrop(String path, int width, int height) {
            this.path = path;
            this.width = width;
            this.height = height;
        }
    }

    static final class Details {
        final List<String> genres;
        final int minutes;
        final List<Backdrop> backdrops;

        Details(List<String> genres, int minutes, List<Backdrop> backdrops) {
            this.genres = genres;
            this.minutes = minutes;
            this.backdrops = backdrops;
        }
    }

    private final String credential;
    private final String language;

    /** {@code credential}: a v4 API Read Access Token, or a 32-character v3 API key. */
    Tmdb(String credential, String language) {
        this.credential = credential == null ? "" : credential.trim();
        this.language = language == null || language.isEmpty() ? "en-US" : language;
    }

    static boolean looksValid(String credential) {
        if (credential == null) return false;
        String c = credential.trim();
        return V3_KEY.matcher(c).matches() || (c.length() >= 40 && c.length() <= 2048 && c.matches("[A-Za-z0-9._-]+"));
    }

    /** "•••• 3f9a": the end of a credential, for showing that one is set. */
    static String masked(String credential) {
        if (credential == null || credential.length() < 8) return "";
        return "•••• •••• " + credential.substring(credential.length() - 4);
    }

    List<Result> search(String query, String type) throws Failure {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return Collections.emptyList();
        if (q.length() > 120) q = q.substring(0, 120);
        String path = "/search/" + (TV.equals(type) ? TV : MOVIE) + "?include_adult=false&page=1&query=" + enc(q)
                + "&language=" + enc(language);
        return parseResults(get(path), TV.equals(type) ? TV : MOVIE);
    }

    Details details(Result r) throws Failure {
        String lang = language.length() >= 2 ? language.substring(0, 2) : "en";
        String path = "/" + (TV.equals(r.type) ? TV : MOVIE) + "/" + r.id + "?append_to_response=images"
                + "&include_image_language=" + enc(lang + ",null,en") + "&language=" + enc(language);
        return parseDetails(get(path));
    }

    /**
     * The streaming services TMDB knows in {@code region} (data from JustWatch), for movies or TV: the raw answer,
     * cached by the caller for a week.
     */
    String providersJson(String type, String region) throws Failure {
        return get("/watch/providers/" + (TV.equals(type) ? TV : MOVIE) + "?watch_region=" + enc(region)
                + "&language=" + enc(language));
    }

    /**
     * The most popular titles that {@code provider} streams in {@code region} (subscription, free or with ads), one
     * page, adult titles excluded. Availability data from JustWatch.
     */
    List<Result> discover(String type, int provider, String region) throws Failure {
        String t = TV.equals(type) ? TV : MOVIE;
        String path = "/discover/" + t + "?include_adult=false&page=1&sort_by=popularity.desc&watch_region="
                + enc(region) + "&with_watch_providers=" + provider + "&with_watch_monetization_types="
                + enc("flatrate|free|ads") + "&language=" + enc(language);
        return parseResults(get(path), t);
    }

    /** Provider names, normalised ({@link #normalise}), to their ids. */
    static java.util.Map<String, Integer> parseProviders(String body) {
        java.util.Map<String, Integer> out = new java.util.HashMap<>();
        for (Object o : Json.list(Json.object(Json.parse(body)).get("results"))) {
            Map<String, Object> m = Json.object(o);
            String name = Json.str(m, "provider_name");
            double id = Json.num(m, "provider_id", -1);
            if (name == null || id <= 0) continue;
            String key = normalise(name);
            if (!key.isEmpty() && !out.containsKey(key)) out.put(key, (int) id);
        }
        return out;
    }

    /** "Disney+" and "Disney Plus" alike: lower case letters and digits only, "+" spelt "plus". */
    static String normalise(String name) {
        if (name == null) return "";
        String n = name.toLowerCase(Locale.ROOT).replace("+", "plus");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) b.append(c);
        }
        return b.toString();
    }

    static String imageUrl(String size, String path) {
        if (path == null || !IMAGE_PATH.matcher(path).matches()) return null;
        return IMAGES + size + path;
    }

    // ---------------------------------------------------------------------------------------- parsing

    static List<Result> parseResults(String body, String type) {
        List<Result> out = new ArrayList<>();
        Map<String, Object> root = Json.object(Json.parse(body));
        for (Object o : Json.list(root.get("results"))) {
            Map<String, Object> m = Json.object(o);
            double id = Json.num(m, "id", -1);
            if (id <= 0) continue;
            String title = Json.str(m, TV.equals(type) ? "name" : "title");
            if (title == null || title.trim().isEmpty()) continue;
            String date = Json.str(m, TV.equals(type) ? "first_air_date" : "release_date");
            String year = date != null && date.length() >= 4 ? date.substring(0, 4) : "";
            String backdrop = Json.str(m, "backdrop_path");
            if (backdrop != null && !IMAGE_PATH.matcher(backdrop).matches()) backdrop = null;
            String overview = Json.str(m, "overview");
            out.add(new Result(type, (long) id, title.trim(), year, overview == null ? "" : overview.trim(), backdrop));
            if (out.size() >= 20) break;
        }
        return out;
    }

    static Details parseDetails(String body) {
        Map<String, Object> root = Json.object(Json.parse(body));
        List<String> genres = new ArrayList<>();
        for (Object g : Json.list(root.get("genres"))) {
            String n = Json.str(Json.object(g), "name");
            if (n != null && genres.size() < 3) genres.add(n);
        }
        int minutes = (int) Json.num(root, "runtime", 0);
        if (minutes == 0) {
            List<Object> ep = Json.list(root.get("episode_run_time"));
            if (!ep.isEmpty() && ep.get(0) instanceof Double) minutes = ((Double) ep.get(0)).intValue();
        }
        List<Backdrop> list = new ArrayList<>();
        final List<Double> votes = new ArrayList<>();
        final List<Boolean> textless = new ArrayList<>();
        for (Object b : Json.list(Json.object(root.get("images")).get("backdrops"))) {
            Map<String, Object> m = Json.object(b);
            String path = Json.str(m, "file_path");
            if (path == null || !IMAGE_PATH.matcher(path).matches()) continue;
            int w = (int) Json.num(m, "width", 0), h = (int) Json.num(m, "height", 0);
            if (w <= 0 || h <= 0) continue;
            list.add(new Backdrop(path, w, h));
            votes.add(Json.num(m, "vote_average", 0));
            textless.add(m.get("iso_639_1") == null);
        }
        // Text-free backdrops first (titles would clash with the Top Shelf title), then the best rated.
        List<Integer> order = new ArrayList<>();
        for (int k = 0; k < list.size(); k++) order.add(k);
        Collections.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                if (!textless.get(a).equals(textless.get(b))) return textless.get(a) ? -1 : 1;
                return Double.compare(votes.get(b), votes.get(a));
            }
        });
        List<Backdrop> sorted = new ArrayList<>();
        for (int k : order) {
            if (sorted.size() >= 20) break;
            sorted.add(list.get(k));
        }
        return new Details(genres, minutes, sorted);
    }

    /** "2010 · Animation, Fantasy · 15 min". */
    static String meta(Result r, Details d) {
        StringBuilder b = new StringBuilder();
        if (r.year != null && !r.year.isEmpty()) b.append(r.year);
        if (d != null && !d.genres.isEmpty()) {
            if (b.length() > 0) b.append(" · ");
            for (int k = 0; k < d.genres.size(); k++) {
                if (k > 0) b.append(", ");
                b.append(d.genres.get(k));
            }
        }
        if (d != null && d.minutes > 0) {
            if (b.length() > 0) b.append(" · ");
            b.append(d.minutes).append(" min");
        }
        return b.toString();
    }

    // ---------------------------------------------------------------------------------------- network

    private String get(String pathAndQuery) throws Failure {
        if (credential.isEmpty()) throw new Failure(Failure.TOKEN);
        boolean v3 = V3_KEY.matcher(credential).matches();
        String url = API + pathAndQuery + (v3 ? "&api_key=" + credential : "");
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept", "application/json");
            if (!v3) c.setRequestProperty("Authorization", "Bearer " + credential);
            int status = c.getResponseCode();
            if (status == 401 || status == 403) throw new Failure(Failure.TOKEN);
            if (status != 200) throw new Failure(Failure.SERVER);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_JSON) throw new Failure(Failure.SERVER);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new Failure(Failure.OFFLINE);
        } catch (IllegalArgumentException e) {
            throw new Failure(Failure.SERVER);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Downloads an image (only from TMDB's image host) to {@code out}, at most {@code max} bytes. */
    static void download(String url, File out, long max) throws Failure {
        if (url == null || !url.startsWith(IMAGES)) throw new Failure(Failure.SERVER);
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(false);
            if (c.getResponseCode() != 200) throw new Failure(Failure.SERVER);
            long total = 0;
            try (InputStream in = c.getInputStream(); OutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > max) throw new Failure(Failure.SERVER);
                    os.write(buf, 0, n);
                }
            }
            if (total == 0) throw new Failure(Failure.SERVER);
        } catch (IOException e) {
            throw new Failure(Failure.OFFLINE);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return "";
        }
    }

    static String languageTag(Locale l) {
        String lang = l.getLanguage();
        String country = l.getCountry();
        if (lang == null || lang.isEmpty()) return "en-US";
        return country == null || country.isEmpty() ? lang : lang + "-" + country;
    }
}
