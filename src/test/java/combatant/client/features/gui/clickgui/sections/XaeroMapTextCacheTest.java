/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class XaeroMapTextCacheTest {

    @Test
    void cachesByKeyAndFallbackAndInvalidatesOnGenerationChange() {
        AtomicInteger generation = new AtomicInteger(3);
        AtomicInteger lookups = new AtomicInteger();
        XaeroMapTextCache cache = new XaeroMapTextCache(generation::get, (key, fallback) -> {
            lookups.incrementAndGet();
            return fallback + "#" + key;
        });

        assertEquals("A#title", cache.tr("title", "A"));
        assertEquals("A#title", cache.tr("title", "A"));
        assertEquals(1, lookups.get());
        assertEquals(1, cache.size());
        assertEquals(3L, cache.generation());

        assertEquals("B#title", cache.tr("title", "B"));
        assertEquals(2, lookups.get());
        assertEquals(1, cache.size());

        generation.set(4);
        assertEquals("A#title", cache.tr("title", "A"));
        assertEquals(3, lookups.get());
        assertEquals(4L, cache.generation());
    }

    @Test
    void evictsLeastRecentlyUsedWhenAboveCapacity() {
        AtomicInteger lookups = new AtomicInteger();
        XaeroMapTextCache cache = new XaeroMapTextCache(() -> 1L, (key, fallback) -> {
            lookups.incrementAndGet();
            return fallback;
        }, 3);

        cache.tr("a", "A");
        cache.tr("b", "B");
        cache.tr("c", "C");
        assertEquals("A", cache.tr("a", "A"));
        cache.tr("d", "D");
        assertEquals(3, cache.size());
        assertEquals(4, lookups.get());

        cache.tr("a", "A");
        assertEquals(4, lookups.get());
        cache.tr("b", "B");
        assertEquals(5, lookups.get());
    }

    @Test
    void handlesNullKeysFallbacksAndNullTranslator() {
        AtomicInteger lookups = new AtomicInteger();
        XaeroMapTextCache cache = new XaeroMapTextCache(null, (key, fallback) -> {
            lookups.incrementAndGet();
            return fallback;
        });
        assertEquals("fallback", cache.tr(null, "fallback"));
        assertEquals("", cache.tr(null, null));
        assertEquals(0, lookups.get());

        XaeroMapTextCache passthrough = new XaeroMapTextCache(() -> 0L, null);
        assertEquals("fallback", passthrough.tr("missing", "fallback"));
        assertEquals("", passthrough.tr("missing", null));
        passthrough.clear();
        assertEquals(0, passthrough.size());
    }
}
