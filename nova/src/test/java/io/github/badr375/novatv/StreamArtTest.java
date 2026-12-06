package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

public class StreamArtTest {
    private static Map<String, Integer> providers() {
        String body = "{\"results\":[{\"provider_id\":8,\"provider_name\":\"Netflix\"},"
                + "{\"provider_id\":119,\"provider_name\":\"Amazon Prime Video\"},"
                + "{\"provider_id\":337,\"provider_name\":\"Disney Plus\"},"
                + "{\"provider_id\":15,\"provider_name\":\"Hulu\"},"
                + "{\"provider_id\":192,\"provider_name\":\"YouTube\"},"
                + "{\"provider_id\":350,\"provider_name\":\"Apple TV+\"}]}";
        return Tmdb.parseProviders(body);
    }

    @Test
    public void appsMatchTheirStreamingService() {
        Map<String, Integer> p = providers();
        assertEquals(8, StreamArt.match("com.netflix.ninja", "Netflix", p));
        assertEquals("by package, whatever the label", 119,
                StreamArt.match("com.amazon.amazonvideo.livingroom", "Prime Video", p));
        assertEquals("Disney+ is Disney Plus", 337, StreamArt.match("com.disney.disneyplus", "Disney+", p));
        assertEquals(350, StreamArt.match("com.apple.atve.androidtv.appletv", "Apple TV", p));
        assertEquals("by label for apps NovaTV does not know", 15, StreamArt.match("x.y.hulu", "Hulu", p));
        assertEquals(192, StreamArt.match("com.google.android.youtube.tv", "YouTube", p));
        assertEquals("not a streaming service", -1, StreamArt.match("com.android.tv.settings", "Settings", p));
        assertEquals("too short to guess", -1, StreamArt.match("a.b", "TV", p));
    }

    @Test
    public void namesAreNormalised() {
        assertEquals("disneyplus", Tmdb.normalise("Disney+"));
        assertEquals("appletvplus", Tmdb.normalise("Apple TV Plus"));
        assertEquals("", Tmdb.normalise(null));
    }

    @Test
    public void picksAreSteadyForADayAndDifferPerApp() {
        long day = 20000L * StreamArt.DAY;
        int a = StreamArt.pick(12, day + 1000, "com.netflix.ninja");
        assertEquals("the same all day", a, StreamArt.pick(12, day + StreamArt.DAY - 1, "com.netflix.ninja"));
        assertEquals("the next one tomorrow", (a + 1) % 12, StreamArt.pick(12, day + StreamArt.DAY, "com.netflix.ninja"));
        assertEquals(-1, StreamArt.pick(0, day, "x"));
        assertEquals("IS", StreamArt.region(new Locale("is", "IS")));
        assertEquals("US", StreamArt.region(new Locale("en")));
    }

    private static void write(File f, String text) throws Exception {
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    public void cacheIsReadWithoutNetworkAndKnowsWhenItIsOld() throws Exception {
        File dir = Files.createTempDirectory("stream").toFile();
        long now = 30000L * StreamArt.DAY + 5000;
        String pkg = "com.netflix.ninja";
        assertNull(StreamArt.cached(dir, pkg, now));
        assertTrue("nothing cached: ask", StreamArt.wanted(dir, pkg, now));
        write(new File(dir, "list-" + pkg + ".json"), "{\"t\":" + now + ",\"region\":\"IS\",\"items\":["
                + "{\"title\":\"One\",\"path\":\"/a.jpg\"},{\"title\":\"Two\",\"path\":\"/b.jpg\"}]}");
        assertNull("no image yet", StreamArt.cached(dir, pkg, now));
        assertTrue(StreamArt.wanted(dir, pkg, now));
        int i = StreamArt.pick(2, now, pkg);
        String path = i == 0 ? "/a.jpg" : "/b.jpg";
        write(new File(dir, "art-" + pkg + "-" + StreamArt.hash(path) + ".jpg"), "x");
        StreamArt.Art art = StreamArt.cached(dir, pkg, now);
        assertNotNull(art);
        assertEquals(i == 0 ? "One" : "Two", art.title);
        assertFalse(art.stale);
        assertFalse("fresh: no request", StreamArt.wanted(dir, pkg, now));
        StreamArt.Art tomorrow = StreamArt.cached(dir, pkg, now + StreamArt.DAY);
        assertNotNull("yesterday's image until today's arrives", tomorrow);
        assertTrue(tomorrow.stale);
        assertTrue(StreamArt.wanted(dir, pkg, now + StreamArt.DAY));
        long[] u = StreamArt.usage(dir);
        assertEquals(1, u[0]);
        StreamArt.clear(dir);
        assertEquals(0, StreamArt.usage(dir)[0]);
        dir.delete();
    }

    @Test
    public void appsThatAreNotServicesAreAskedOnlyWeekly() throws Exception {
        File dir = Files.createTempDirectory("stream").toFile();
        long now = 30000L * StreamArt.DAY;
        write(new File(dir, "list-com.example.json"), "{\"t\":" + now + ",\"region\":\"US\",\"items\":[]}");
        assertFalse(StreamArt.wanted(dir, "com.example", now + 3 * StreamArt.DAY));
        assertTrue(StreamArt.wanted(dir, "com.example", now + 8 * StreamArt.DAY));
        StreamArt.clear(dir);
        dir.delete();
    }

    @Test
    public void imagesAreBounded() throws Exception {
        File dir = Files.createTempDirectory("stream").toFile();
        for (int i = 0; i < StreamArt.MAX_IMAGES + 6; i++) {
            File f = new File(dir, "art-p" + i + "-x.jpg");
            write(f, "x");
            assertTrue(f.setLastModified(1000000L + i * 1000L));
        }
        StreamArt.trim(dir);
        assertEquals(StreamArt.MAX_IMAGES, dir.listFiles().length);
        assertFalse("the oldest went first", new File(dir, "art-p0-x.jpg").exists());
        StreamArt.clear(dir);
        dir.delete();
    }

    @Test
    public void neighboursGetDifferentScenesThatChangeDaily() {
        Set<String> seen = new HashSet<>();
        for (int pos = 0; pos < ShelfOptions.SCENES.size(); pos++) seen.add(ShelfOptions.sceneFor(pos, 100, "x"));
        assertEquals("every app on screen has its own scene", ShelfOptions.SCENES.size(), seen.size());
        assertFalse(ShelfOptions.sceneFor(0, 100, "x").equals(ShelfOptions.sceneFor(0, 101, "x")));
        assertTrue(ShelfOptions.SCENES.contains(ShelfOptions.sceneFor(-1, 5, "com.unknown")));
        assertEquals("Slot Canyon", ShelfOptions.sceneName("slotcanyon"));
        assertEquals("Summit", ShelfOptions.sceneName("summit"));
    }

    @Test
    public void everySceneIsBundledSmallAndCredited() throws Exception {
        File assets = new File("src/main/assets/shelf");
        if (!assets.isDirectory()) assets = new File("nova/src/main/assets/shelf");
        File credits = new File(assets, "../../../../SCENERY-CREDITS.md");
        assertTrue(assets.getAbsolutePath(), assets.isDirectory());
        String text = new String(Files.readAllBytes(credits.toPath()), StandardCharsets.UTF_8);
        long total = 0;
        for (String s : ShelfOptions.SCENES) {
            File f = new File(assets, s + ".webp");
            assertTrue(s, f.isFile());
            total += f.length();
            assertTrue(s + " is credited", text.contains("`" + s + ".webp`"));
        }
        assertEquals("no stray files", ShelfOptions.SCENES.size(), assets.listFiles().length);
        assertTrue("scenery stays under 2 MB", total < 2L * 1024 * 1024);
    }
}
