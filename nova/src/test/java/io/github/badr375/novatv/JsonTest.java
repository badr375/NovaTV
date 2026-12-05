package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Map;

import org.junit.Test;

public class JsonTest {
    @Test
    public void readsObjectsArraysAndEscapes() {
        Map<String, Object> m = Json.object(Json.parse(
                "{\"a\":1.5,\"b\":[true,false,null],\"c\":\"x\\\"y\\u00e9\\n\",\"d\":{}}"));
        assertEquals(1.5, Json.num(m, "a", 0), 0);
        List<Object> b = Json.list(m.get("b"));
        assertEquals(3, b.size());
        assertEquals(Boolean.TRUE, b.get(0));
        assertNull(b.get(2));
        assertEquals("x\"yé\n", Json.str(m, "c"));
        assertTrue(Json.object(m.get("d")).isEmpty());
        assertNull(Json.str(m, "missing"));
    }

    @Test
    public void rejectsMalformedAndHostileInput() {
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 100; i++) deep.append('[');
        for (String bad : new String[]{"", "{", "{\"a\":}", "[1,]", "\"\u0001\"", "{} x", "nul", deep.toString()}) {
            try {
                Json.parse(bad);
                fail(bad);
            } catch (IllegalArgumentException expected) {
                // fine
            }
        }
    }

    @Test
    public void quotesSafelyForPages() {
        assertEquals("\"a\\\"b\\\\c\\n\\u003c/script\\u003e\"", Json.quote("a\"b\\c\n</script>"));
        assertEquals("x", Json.str(Json.object(Json.parse("{\"k\":" + Json.quote("x") + "}")), "k"));
    }
}
