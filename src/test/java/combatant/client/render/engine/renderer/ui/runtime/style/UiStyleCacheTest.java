/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.style;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiStyleCacheTest {
    @Test
    void repeatedClassHitsDoNotCreateAnotherParsedStyle() {
        UiStyleCache cache = new UiStyleCache();
        UiStyle first = cache.resolve("p-2");
        assertSame(first, cache.resolve("p-2"));
        assertEquals(1, cache.misses());
        assertEquals(1, cache.hits());
    }

    @Test
    void themeChangeWithSameVersionInvalidatesParsedStyles() {
        UiTheme original = UiThemeRegistry.current();
        try {
            UiStyleCache cache = new UiStyleCache();
            UiThemeRegistry.setCurrent(new UiTheme("one", 7));
            cache.resolve("p-2");
            cache.resolve("p-2");
            UiThemeRegistry.setCurrent(new UiTheme("two", 7));
            cache.resolve("p-2");
            assertEquals(2, cache.misses());
            assertEquals(1, cache.hits());

            cache.clear();
            cache.resolve("p-2");
            assertEquals(1, cache.misses());
            assertEquals(0, cache.hits());
        } finally {
            UiThemeRegistry.setCurrent(original);
        }
    }

    @Test
    void evictsLeastRecentlyUsedEntriesAtMaxCapacity() {
        UiStyleCache cache = new UiStyleCache(2);
        cache.resolve("p-1");
        cache.resolve("p-2");
        assertEquals(2, cache.misses());
        assertEquals(0, cache.hits());

        // Touch "p-1" so "p-2" becomes the eldest entry.
        cache.resolve("p-1");
        assertEquals(1, cache.hits());

        // Adding "p-3" evicts "p-2", keeping "p-1".
        cache.resolve("p-3");
        assertEquals(3, cache.misses());
        cache.resolve("p-1");
        assertEquals(2, cache.hits());

        // "p-2" was evicted, so resolving it misses again.
        cache.resolve("p-2");
        assertEquals(4, cache.misses());
    }
}
