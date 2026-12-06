package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import org.junit.Test;

public class IconsTest {
    @Test
    public void everyIconParses() throws Exception {
        int count = 0;
        for (Field f : Icons.class.getDeclaredFields()) {
            if (f.getType() != String[].class || !Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            String[] spec = (String[]) f.get(null);
            assertEquals(f.getName(), 3, spec.length);
            assertTrue(f.getName(), spec[0] != null || spec[1] != null);
            if (spec[0] != null) assertTrue(f.getName(), SvgPath.parse(spec[0]).length > 0);
            if (spec[1] != null) assertTrue(f.getName(), SvgPath.parse(spec[1]).length > 0);
            Float.parseFloat(spec[2]);
            count++;
        }
        assertTrue(count > 40);
    }
}
