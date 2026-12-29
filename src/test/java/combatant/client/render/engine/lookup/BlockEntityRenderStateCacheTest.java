/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.lookup;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class BlockEntityRenderStateCacheTest {
    @Test
    void reusesStateOnlyForIdenticalEntityLevelBlockStateAndRenderer() {
        var cache = new BlockEntityRenderStateCache<String>();
        var entity = new Object();
        var level = new Object();
        var blockState = new Object();
        var renderer = new Object();
        cache.put(entity, level, blockState, renderer, "cached");

        assertEquals("cached", cache.get(entity, level, blockState, renderer));
        assertNull(cache.get(entity, new Object(), blockState, renderer));
        assertTrue(cache.isEmpty(), "metadata mismatch must remove the stale entry");
        cache.put(entity, level, blockState, renderer, "cached");
        assertNull(cache.get(entity, level, new Object(), renderer));
        assertTrue(cache.isEmpty());
        cache.put(entity, level, blockState, renderer, "cached");
        assertNull(cache.get(entity, level, blockState, new Object()));
        assertTrue(cache.isEmpty());
    }

    @Test
    void clearInvalidatesAllEntriesAndBumpsGeneration() {
        var cache = new BlockEntityRenderStateCache<String>();
        var entity = new Object();
        long generation = cache.generation();
        cache.put(entity, new Object(), new Object(), new Object(), "cached");
        cache.clear();
        assertTrue(cache.isEmpty());
        assertTrue(cache.generation() > generation);
        assertNull(cache.get(entity, null, null, null));
    }

    @Test
    void cacheIsBoundedAndEvictsLeastRecentlyUsedEntries() {
        var cache = new BlockEntityRenderStateCache<String>(2);
        var first = new Object();
        var second = new Object();
        var third = new Object();
        var level = new Object();
        var state = new Object();
        var renderer = new Object();
        cache.put(first, level, state, renderer, "first");
        cache.put(second, level, state, renderer, "second");
        // Updating the first entry touches it, making second the LRU entry.
        cache.put(first, level, state, renderer, "updated");
        assertEquals("updated", cache.get(first, level, state, renderer));
        assertEquals(2, cache.size());

        cache.put(third, level, state, renderer, "third");
        assertEquals(2, cache.size(), "adding a new entry at capacity evicts only the LRU entry");
        assertNull(cache.get(second, level, state, renderer));
        assertEquals("updated", cache.get(first, level, state, renderer));
        assertEquals("third", cache.get(third, level, state, renderer));

        // A get refreshes recency too, so adding a new key now evicts first instead.
        cache.get(third, level, state, renderer);
        cache.put(second, level, state, renderer, "second-again");
        assertEquals(2, cache.size());
        assertNull(cache.get(first, level, state, renderer));
        assertEquals("third", cache.get(third, level, state, renderer));
        assertEquals("second-again", cache.get(second, level, state, renderer));
    }

    @Test
    void defaultCapacityHandlesDenseBlockEntityScenesAndStaysBounded() {
        var cache = new BlockEntityRenderStateCache<Object>();
        var level = new Object();
        var blockState = new Object();
        var renderer = new Object();
        int capacity = BlockEntityRenderStateCache.DEFAULT_MAX_ENTRIES;
        Object[] entities = new Object[capacity + 1];
        for (int i = 0; i < capacity; i++) {
            entities[i] = new Object();
            cache.put(entities[i], level, blockState, renderer, "state-" + i);
        }
        assertEquals(capacity, cache.size());
        assertEquals("state-0", cache.get(entities[0], level, blockState, renderer));
        entities[capacity] = new Object();
        cache.put(entities[capacity], level, blockState, renderer, "overflow");
        assertEquals(capacity, cache.size());
        assertNull(cache.get(entities[1], level, blockState, renderer));
        assertEquals("overflow", cache.get(entities[capacity], level, blockState, renderer));
    }

    @Test
    void recyclesEvictedAndStaleEntriesWithoutGrowingPoolBeyondCapacity() {
        var cache = new BlockEntityRenderStateCache<String>(2);
        var first = new Object();
        var second = new Object();
        var third = new Object();
        var level = new Object();
        var otherLevel = new Object();
        var blockState = new Object();
        var renderer = new Object();

        cache.put(first, level, blockState, renderer, "first");
        cache.put(second, level, blockState, renderer, "second");
        assertEquals(0, cache.pooledEntries());

        assertNull(cache.get(first, otherLevel, blockState, renderer));
        assertEquals(1, cache.pooledEntries());
        assertEquals(1, cache.size());

        cache.put(third, level, blockState, renderer, "third");
        assertEquals(0, cache.pooledEntries());
        assertEquals(2, cache.size());

        cache.put(first, level, blockState, renderer, "first-again");
        assertEquals(0, cache.pooledEntries());
        assertEquals(2, cache.size());
        assertNull(cache.get(second, level, blockState, renderer));
        assertEquals(2, cache.size());

        assertNull(cache.get(third, level, otherLevel, renderer));
        assertEquals(1, cache.pooledEntries());
        cache.clear();
        assertEquals(1, cache.pooledEntries());
        assertEquals(0, cache.size());

        cache.put(first, level, blockState, renderer, "reused");
        assertEquals(0, cache.pooledEntries());
        assertEquals("reused", cache.get(first, level, blockState, renderer));
    }

    @Test
    void ignoresInvalidInputsAndNeverCachesNullState() {
        var cache = new BlockEntityRenderStateCache<String>();
        var entity = new Object();
        assertNull(cache.get(null, new Object(), new Object(), new Object()));
        cache.put(null, new Object(), new Object(), new Object(), "ignored");
        cache.put(entity, new Object(), new Object(), new Object(), null);
        assertTrue(cache.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new BlockEntityRenderStateCache<String>(0));
    }
}
