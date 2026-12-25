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
    void cacheIsBoundedAndSupportsReplacingExistingEntries() {
        var cache = new BlockEntityRenderStateCache<String>(2);
        var first = new Object();
        var second = new Object();
        var third = new Object();
        var level = new Object();
        var state = new Object();
        var renderer = new Object();
        cache.put(first, level, state, renderer, "first");
        cache.put(second, level, state, renderer, "second");
        cache.put(first, level, state, renderer, "updated");
        assertEquals("updated", cache.get(first, level, state, renderer));
        assertEquals(2, cache.size());

        cache.put(third, level, state, renderer, "third");
        assertEquals(1, cache.size(), "adding a new entry at capacity clears the bounded cache");
        assertNull(cache.get(first, level, state, renderer));
        assertEquals("third", cache.get(third, level, state, renderer));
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
