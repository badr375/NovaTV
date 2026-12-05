package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class TmdbTest {
    @Test
    public void parsesMovieAndTvResults() {
        String movies = "{\"page\":1,\"results\":[{\"id\":45745,\"title\":\"Sintel\",\"release_date\":\"2010-09-27\","
                + "\"overview\":\"A lonely young woman.\",\"backdrop_path\":\"/abc123.jpg\"},"
                + "{\"id\":0,\"title\":\"skipped\"},{\"id\":5,\"title\":\"Bad path\",\"backdrop_path\":\"/../x.jpg\"}]}";
        List<Tmdb.Result> r = Tmdb.parseResults(movies, Tmdb.MOVIE);
        assertEquals(2, r.size());
        assertEquals("Sintel", r.get(0).title);
        assertEquals("2010", r.get(0).year);
        assertEquals("/abc123.jpg", r.get(0).backdrop);
        assertNull("paths are checked before they become URLs", r.get(1).backdrop);
        List<Tmdb.Result> tv = Tmdb.parseResults("{\"results\":[{\"id\":7,\"name\":\"Show\",\"first_air_date\":\"\"}]}",
                Tmdb.TV);
        assertEquals("Show", tv.get(0).title);
        assertEquals("", tv.get(0).year);
    }

    @Test
    public void detailsPutTextFreeBackdropsFirst() {
        String body = "{\"runtime\":15,\"genres\":[{\"name\":\"Animation\"},{\"name\":\"Fantasy\"}],"
                + "\"images\":{\"backdrops\":["
                + "{\"file_path\":\"/en.jpg\",\"width\":1920,\"height\":1080,\"iso_639_1\":\"en\",\"vote_average\":9},"
                + "{\"file_path\":\"/plain.jpg\",\"width\":3840,\"height\":2160,\"iso_639_1\":null,\"vote_average\":5},"
                + "{\"file_path\":\"/best.jpg\",\"width\":3840,\"height\":2160,\"iso_639_1\":null,\"vote_average\":6}]}}";
        Tmdb.Details d = Tmdb.parseDetails(body);
        assertEquals(3, d.backdrops.size());
        assertEquals("/best.jpg", d.backdrops.get(0).path);
        assertEquals("/plain.jpg", d.backdrops.get(1).path);
        assertEquals("/en.jpg", d.backdrops.get(2).path);
        Tmdb.Result r = new Tmdb.Result(Tmdb.MOVIE, 1, "Sintel", "2010", "", null);
        assertEquals("2010 · Animation, Fantasy · 15 min", Tmdb.meta(r, d));
    }

    @Test
    public void imageUrlsOnlyForImagePaths() {
        assertEquals("https://image.tmdb.org/t/p/original/abc.jpg", Tmdb.imageUrl("original", "/abc.jpg"));
        assertNull(Tmdb.imageUrl("w780", "https://evil.example/x.jpg"));
        assertNull(Tmdb.imageUrl("w780", "/a/../b.jpg"));
        assertNull(Tmdb.imageUrl("w780", null));
    }

    @Test
    public void credentialsAreCheckedAndMasked() {
        assertTrue(Tmdb.looksValid("0123456789abcdef0123456789abcdef"));
        assertTrue(Tmdb.looksValid("eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiIxMjMifQ.abcdefghijklmnopqrstuvwxyz0123"));
        assertFalse(Tmdb.looksValid("short"));
        assertFalse(Tmdb.looksValid("has spaces in it and is long enough to pass the length test"));
        String masked = Tmdb.masked("0123456789abcdef0123456789ab3f9a");
        assertTrue(masked.endsWith("3f9a"));
        assertFalse(masked.contains("0123"));
    }
}
