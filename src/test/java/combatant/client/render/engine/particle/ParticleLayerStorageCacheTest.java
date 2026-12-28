/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.particle;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

final class ParticleLayerStorageCacheTest {
    @Test
    void repeatedLayerInstanceReusesStorageWithoutMapLookup() {
        ParticleLayerStorageCache<Object, String> cache = new ParticleLayerStorageCache<>();
        CountingMap map = new CountingMap();
        Function<Object, String> factory = key -> "storage-" + map.calls;
        Object opaque = new Object();
        Object translucent = new Object();

        String first = cache.get(opaque, map, factory);
        String second = cache.get(opaque, map, factory);
        assertEquals(1, map.calls);
        assertSame(first, second);
        assertEquals("storage-1", first);

        String other = cache.get(translucent, map, factory);
        assertEquals(2, map.calls);
        assertNotSame(first, other);
        assertSame(other, cache.get(translucent, map, factory));
        assertEquals(2, map.calls);

        // Interleaving layers must keep both storages cached instead of thrashing one slot.
        assertSame(first, cache.get(opaque, map, factory));
        assertEquals(2, map.calls);
        assertSame(other, cache.get(translucent, map, factory));
        assertEquals(2, map.calls);
        assertSame(first, cache.get(opaque, map, factory));
        assertEquals(2, map.calls);
    }

    @Test
    void cacheIsBoundedAndEvictsInRoundRobinOrder() {
        ParticleLayerStorageCache<Object, String> cache = new ParticleLayerStorageCache<>(2);
        CountingMap map = new CountingMap();
        Function<Object, String> factory = key -> "storage-" + map.calls;
        Object first = new Object();
        Object second = new Object();
        Object third = new Object();

        assertSame(cache.get(first, map, factory), cache.get(first, map, factory));
        assertSame(cache.get(second, map, factory), cache.get(second, map, factory));
        assertEquals(2, map.calls);
        assertEquals(2, cache.capacity());
        assertEquals(2, cache.size());

        cache.get(third, map, factory);
        assertEquals(3, map.calls);
        assertEquals(2, cache.size());
        // third replaced first; second and third remain cached without map access.
        cache.get(second, map, factory);
        cache.get(third, map, factory);
        assertEquals(3, map.calls);
        // A miss after eviction reuses the round-robin slot instead of growing.
        cache.get(first, map, factory);
        assertEquals(4, map.calls);
        assertEquals(2, cache.size());
    }

    @Test
    void nullKeyIsCachedAndInvalidCapacityIsRejected() {
        ParticleLayerStorageCache<Object, String> cache = new ParticleLayerStorageCache<>(2);
        CountingMap map = new CountingMap();
        Function<Object, String> factory = key -> "null-key";
        assertSame(cache.get(null, map, factory), cache.get(null, map, factory));
        assertEquals(1, map.calls);
        assertEquals(1, cache.size());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new ParticleLayerStorageCache<Object, String>(0));
    }

    @Test
    void uncachedNullResultsAndDistinctKeysDoNotMaskLookups() {
        ParticleLayerStorageCache<Object, String> cache = new ParticleLayerStorageCache<>();
        CountingMap map = new CountingMap();
        Object first = new Object();
        Object second = new Object();
        Function<Object, String> nullFactory = key -> null;
        assertNull(cache.get(first, map, nullFactory));
        assertNull(cache.get(first, map, nullFactory));
        assertEquals(2, map.calls);

        Function<Object, String> factory = key -> (key == first) ? "first" : "second";
        assertEquals("first", cache.get(first, map, factory));
        assertEquals(3, map.calls);
        assertEquals("first", cache.get(first, map, factory));
        assertEquals(3, map.calls);
        assertEquals("second", cache.get(second, map, factory));
        assertEquals(4, map.calls);
    }

    private static final class CountingMap extends HashMap<Object, String> {
        int calls;

        @Override
        public String computeIfAbsent(Object key, Function<? super Object, ? extends String> mappingFunction) {
            calls++;
            return super.computeIfAbsent(key, mappingFunction);
        }
    }
}
