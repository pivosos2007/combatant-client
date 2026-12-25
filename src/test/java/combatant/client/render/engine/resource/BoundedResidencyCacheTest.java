/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.resource;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class BoundedResidencyCacheTest {
    @Test
    void reusesIdentityKeysAndEvictsLeastRecentlyUsedEntry() {
        BoundedResidencyCache<String, String> cache = new BoundedResidencyCache<>(2);
        List<String> retired = new ArrayList<>();
        AtomicInteger loads = new AtomicInteger();

        String first = new String("mesh");
        String second = new String("mesh");
        assertEquals("mesh-1", cache.acquire(first, key -> "mesh-" + loads.incrementAndGet(), retired::add, value -> true));
        assertEquals("mesh-2", cache.acquire(second, key -> "mesh-" + loads.incrementAndGet(), retired::add, value -> true),
                "equal but non-identical keys are distinct residents");
        assertEquals(2, cache.size());

        assertEquals("mesh-1", cache.acquire(first, key -> "mesh-" + loads.incrementAndGet(), retired::add, value -> true));
        assertEquals(2, loads.get(), "identity hit must not call the loader");
        assertEquals(List.of("mesh-2", "mesh-1"), cache.values(), "hit refreshes LRU order");

        String third = new String("third");
        assertEquals("mesh-3", cache.acquire(third, key -> "mesh-" + loads.incrementAndGet(), retired::add, value -> true));
        assertEquals(List.of("mesh-2"), retired, "oldest entry is handed to the retirer on capacity eviction");
        assertFalse(cache.containsKey(second));
        assertTrue(cache.containsKey(first));
        assertTrue(cache.containsKey(third));
        assertEquals(2, cache.size());
        assertEquals(new BoundedResidencyCache.Stats(2, 2, 1, 3, 3, 1, 0), cache.stats());
    }

    @Test
    void loaderFailureDoesNotEvictValidResidents() {
        BoundedResidencyCache<Object, String> cache = new BoundedResidencyCache<>(2);
        Object first = new Object();
        Object second = new Object();
        Object third = new Object();
        List<String> retired = new ArrayList<>();
        assertNotNull(cache.acquire(first, key -> "one", retired::add, value -> true));
        assertNotNull(cache.acquire(second, key -> "two", retired::add, value -> true));

        assertThrows(IllegalStateException.class, () -> cache.acquire(third, key -> {
            throw new IllegalStateException("upload failed");
        }, retired::add, value -> true));
        assertTrue(cache.containsKey(first));
        assertTrue(cache.containsKey(second));
        assertFalse(cache.containsKey(third));
        assertTrue(retired.isEmpty());
        assertEquals(List.of("one", "two"), cache.values());

        assertEquals("three", cache.acquire(third, key -> "three", retired::add, value -> true));
        assertEquals(List.of("one"), retired, "the LRU entry is evicted only after a successful load");
        assertFalse(cache.containsKey(first));
        assertEquals(4, cache.stats().misses());
        assertEquals(3, cache.stats().creations());
        assertEquals(1, cache.stats().evictions());
    }

    @Test
    void unusableEntryIsRetiredAndReplacedWithoutDuplicates() {
        BoundedResidencyCache<Object, MutableResident> cache = new BoundedResidencyCache<>(2);
        Object key = new Object();
        List<MutableResident> retired = new ArrayList<>();
        MutableResident first = cache.acquire(key, ignored -> new MutableResident("first"),
                retired::add, MutableResident::isLive);
        assertNotNull(first);
        first.closed = true;

        MutableResident replacement = cache.acquire(key, ignored -> new MutableResident("replacement"),
                retired::add, MutableResident::isLive);
        assertNotNull(replacement);
        assertSame(replacement, cache.peek(key));
        assertEquals(List.of(first), retired);
        assertEquals(1, cache.size());
        assertEquals(1, cache.stats().evictions());
        assertEquals(2, cache.stats().creations());
        assertEquals(0, cache.stats().hits());

        // A loader returning null leaves the cache unchanged.
        assertNull(cache.acquire(new Object(), key2 -> null, retired::add, value -> true));
        assertEquals(1, cache.size());
    }

    @Test
    void removeAndClearRetireAllValuesEvenWhenOneReleaseFails() {
        BoundedResidencyCache<String, String> cache = new BoundedResidencyCache<>(4);
        List<String> retired = new ArrayList<>();
        for (String key : List.of("a", "b", "c")) {
            assertNotNull(cache.acquire(key, k -> k.toUpperCase(), retired::add, value -> true));
        }
        assertTrue(cache.remove("b", retired::add));
        assertEquals(List.of("B"), retired);
        assertFalse(cache.remove("b", retired::add));
        assertFalse(cache.remove(null, retired::add));
        assertFalse(cache.containsKey("b"));

        List<String> cleared = new ArrayList<>();
        RuntimeException failure = assertThrows(IllegalStateException.class, () -> cache.clear(value -> {
            cleared.add(value);
            if ("A".equals(value)) throw new IllegalStateException("first");
            if ("C".equals(value)) throw new IllegalArgumentException("second");
        }));
        assertEquals("first", failure.getMessage());
        assertEquals(1, failure.getSuppressed().length);
        assertInstanceOf(IllegalArgumentException.class, failure.getSuppressed()[0]);
        assertEquals(List.of("A", "C"), cleared);
        assertEquals(0, cache.size());
        assertTrue(cache.values().isEmpty());
        assertEquals(1, cache.stats().invalidations());

        // Clearing an already empty cache does not count another invalidation.
        cache.clear(value -> fail("empty clear must not invoke retirer"));
        assertEquals(1, cache.stats().invalidations());

        String recreated = cache.acquire("a", key -> "A2", retired::add, value -> true);
        assertEquals("A2", recreated);
        assertEquals(1, cache.size());
        assertEquals("A2", cache.peek("a"));
    }

    @Test
    void rejectsInvalidInputs() {
        assertThrows(IllegalArgumentException.class, () -> new BoundedResidencyCache<String, String>(0));
        BoundedResidencyCache<String, String> cache = new BoundedResidencyCache<>(1);
        assertThrows(NullPointerException.class, () -> cache.acquire(null, key -> "v", value -> { }, value -> true));
        assertThrows(NullPointerException.class, () -> cache.acquire("k", null, value -> { }, value -> true));
        assertThrows(NullPointerException.class, () -> cache.acquire("k", key -> "v", null, value -> true));
        assertThrows(NullPointerException.class, () -> cache.acquire("k", key -> "v", value -> { }, null));
        assertThrows(NullPointerException.class, () -> cache.clear(null));
        assertEquals(0, cache.size());
    }

    private static final class MutableResident {
        final String name;
        boolean closed;

        MutableResident(String name) {
            this.name = name;
        }

        boolean isLive() {
            return !closed;
        }

        @Override
        public String toString() {
            return name;
        }
    }
}
