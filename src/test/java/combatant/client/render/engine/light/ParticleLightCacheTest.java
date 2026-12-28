/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.light;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ParticleLightCacheTest {
    @Test
    void lookupUsesOneLevelScopedEntryPerPosition() {
        var cache = new ParticleLightCache();
        Object level = new Object();
        assertEquals(ParticleLightCache.MISSING, cache.get(level, 42L));
        cache.put(level, 42L, 0x00F000F0);
        assertEquals(0x00F000F0, cache.get(level, 42L));
        cache.put(level, 42L, 0x00100020);
        assertEquals(0x00100020, cache.get(level, 42L));
        assertEquals(1, cache.size());
    }

    @Test
    void zeroValuesAreCachedAndLookupDoesNotConfuseMissing() {
        var cache = new ParticleLightCache();
        Object level = new Object();
        cache.put(level, 7L, 0);
        assertEquals(0, cache.get(level, 7L));
        assertEquals(ParticleLightCache.MISSING, cache.get(level, 8L));
    }

    @Test
    void levelChangeAndClearInvalidateEntries() {
        var cache = new ParticleLightCache();
        Object first = new Object();
        Object second = new Object();
        cache.put(first, 1L, 11);
        cache.put(first, 2L, 22);
        assertEquals(11, cache.get(first, 1L));
        assertEquals(ParticleLightCache.MISSING, cache.get(second, 1L));
        cache.put(second, 1L, 33);
        assertEquals(33, cache.get(second, 1L));
        assertEquals(1, cache.size());
        cache.clear();
        assertEquals(ParticleLightCache.MISSING, cache.get(second, 1L));
        assertEquals(0, cache.size());
    }

    @Test
    void updatingAtCapacityDoesNotEvictOtherEntries() {
        var cache = new ParticleLightCache(2);
        Object level = new Object();
        cache.put(level, 1L, 10);
        cache.put(level, 2L, 20);
        cache.put(level, 2L, 21);
        assertEquals(10, cache.get(level, 1L));
        assertEquals(21, cache.get(level, 2L));
        assertEquals(2, cache.size());
    }

    @Test
    void boundedCacheClearsInsteadOfGrowingPastCapacity() {
        var cache = new ParticleLightCache(2);
        Object level = new Object();
        cache.put(level, 1L, 10);
        cache.put(level, 2L, 20);
        assertEquals(10, cache.get(level, 1L));
        cache.put(level, 3L, 30);
        assertEquals(ParticleLightCache.MISSING, cache.get(level, 1L));
        assertEquals(30, cache.get(level, 3L));
        assertEquals(1, cache.size());
        cache.put(level, 2L, 21);
        cache.put(level, 2L, 22);
        assertEquals(22, cache.get(level, 2L));
        assertEquals(2, cache.size());
    }
}
