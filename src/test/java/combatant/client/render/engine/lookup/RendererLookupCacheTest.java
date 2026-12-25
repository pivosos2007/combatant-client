/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.lookup;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RendererLookupCacheTest {
    @Test
    void repeatedLookupsReuseRendererWithoutTouchingSourceMap() {
        var lookup = new RendererLookupCache<Object, Object>();
        var source = new CountingMap();
        Object key = new Object();
        Object renderer = new Object();
        source.put(key, renderer);
        source.gets = 0;

        assertEquals(renderer, lookup.get(key, source));
        assertEquals(1, source.gets);
        assertEquals(renderer, lookup.get(key, source));
        assertEquals(1, source.gets);
    }

    @Test
    void missingRenderersAreCachedWithOtherKeys() {
        var lookup = new RendererLookupCache<Object, Object>();
        var source = new CountingMap();
        Object key = new Object();
        Object other = new Object();
        Object renderer = new Object();
        source.put(key, null);
        source.put(other, renderer);
        source.gets = 0;

        assertNull(lookup.get(key, source));
        assertNull(lookup.get(key, source));
        assertEquals(1, source.gets);

        assertEquals(renderer, lookup.get(other, source));
        assertEquals(2, source.gets);
        assertEquals(2, lookup.size());
    }

    @Test
    void sourceReplacementSizeChangeAndClearInvalidateEntries() {
        var lookup = new RendererLookupCache<Object, Object>();
        var source = new CountingMap();
        Object key = new Object();
        source.put(key, new Object());
        source.gets = 0;
        lookup.get(key, source);
        lookup.get(key, source);
        assertEquals(1, source.gets);

        source.put(new Object(), new Object());
        lookup.get(key, source);
        assertEquals(2, source.gets);

        var replacement = new CountingMap();
        replacement.put(key, new Object());
        lookup.get(key, replacement);
        assertEquals(1, replacement.gets);
        lookup.get(key, replacement);
        assertEquals(1, replacement.gets);

        lookup.clear();
        lookup.get(key, replacement);
        assertEquals(2, replacement.gets);
        assertEquals(1, lookup.size());
    }

    @Test
    void cacheIsBoundedAndSupportsNullSource() {
        var lookup = new RendererLookupCache<Object, Object>(2);
        var source = new CountingMap();
        Object first = new Object();
        Object second = new Object();
        Object third = new Object();
        source.put(first, new Object());
        source.put(second, new Object());
        source.put(third, new Object());

        lookup.get(first, source);
        lookup.get(second, source);
        assertEquals(2, lookup.size());
        lookup.get(third, source);
        assertEquals(1, lookup.size());
        assertTrue(source.gets >= 3);

        assertNull(lookup.get(first, null));
        assertNull(lookup.get(null, source));
    }

    private static final class CountingMap extends HashMap<Object, Object> {
        int gets;

        @Override
        public Object get(Object key) {
            gets++;
            return super.get(key);
        }
    }
}
