/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiRetainedLayerCacheTest {
    @Test
    void lookupRequiresMatchingKeyRevisionAndDamageCoverage() {
        var cache = new UiRetainedLayerCache<String, String>(2);
        var layer = cache.claim("backdrop", 7L);
        cache.complete(layer, new NativeDrawScissor(10, 20, 40, 30), "blurred");
        assertEquals("blurred", cache.lookup("backdrop", 7L, new NativeDrawScissor(20, 25, 10, 10)).value());
        assertSame(layer, cache.lookup("backdrop", 7L, new NativeDrawScissor(20, 25, 10, 10)));
        assertNull(cache.lookup("backdrop", 7L, new NativeDrawScissor(0, 0, 100, 100)));
        assertNull(cache.lookup("backdrop", 8L, new NativeDrawScissor(20, 25, 10, 10)));
        assertNull(cache.lookup("other", 7L, new NativeDrawScissor(20, 25, 10, 10)));

        cache.markDamaged(layer, new NativeDrawScissor(10, 50, 40, 20));
        assertNotNull(cache.lookup("backdrop", 7L, new NativeDrawScissor(10, 20, 40, 50)));
        assertNull(cache.lookup("backdrop", 7L, new NativeDrawScissor(0, 0, 100, 100)));
        var redo = cache.claim("backdrop", 7L);
        assertSame(layer, redo);
        assertNull(cache.lookup("backdrop", 7L, new NativeDrawScissor(20, 25, 10, 10)),
                "claim before rewriting must invalidate prior coverage");
    }

    @Test
    void revisionChangeResetsDamageAndValueForSameKey() {
        var cache = new UiRetainedLayerCache<String, String>(2);
        var first = cache.claim("layer", 1L);
        cache.complete(first, new NativeDrawScissor(0, 0, 50, 50), "first");
        var second = cache.claim("layer", 2L);
        assertSame(first, second, "same key reuses the retained slot");
        assertNull(cache.lookup("layer", 2L, new NativeDrawScissor(0, 0, 50, 50)));
        cache.complete(second, new NativeDrawScissor(0, 0, 50, 50), "second");
        assertEquals("second", cache.lookup("layer", 2L, new NativeDrawScissor(0, 0, 50, 50)).value());
        assertNull(cache.lookup("layer", 1L, new NativeDrawScissor(0, 0, 50, 50)));
    }

    @Test
    void boundedCacheEvictsLeastRecentlyUsedLayerAndKeepsSlotIdentity() {
        var cache = new UiRetainedLayerCache<String, String>(2);
        var a = cache.claim("a", 1L);
        cache.complete(a, new NativeDrawScissor(0, 0, 10, 10), "va");
        var b = cache.claim("b", 1L);
        cache.complete(b, new NativeDrawScissor(0, 0, 10, 10), "vb");
        assertNotNull(cache.lookup("a", 1L, new NativeDrawScissor(0, 0, 10, 10)));
        var c = cache.claim("c", 1L);
        assertSame(b, c, "evicted slot is reused for the new key");
        cache.complete(c, new NativeDrawScissor(0, 0, 10, 10), "vc");
        assertEquals(2, cache.size());
        assertNull(cache.lookup("b", 1L, new NativeDrawScissor(0, 0, 10, 10)));
        assertEquals("va", cache.lookup("a", 1L, new NativeDrawScissor(0, 0, 10, 10)).value());
        assertEquals("vc", cache.lookup("c", 1L, new NativeDrawScissor(0, 0, 10, 10)).value());
        assertTrue(a.slot() != c.slot());
    }

    @Test
    void primitiveDamageLookupUsesProbeMatcherAndCoverage() {
        var cache = new UiRetainedLayerCache<String, String>(2);
        var layer = cache.claim("backdrop", 7L);
        cache.complete(layer, new NativeDrawScissor(10, 20, 40, 30), "blurred");
        assertSame(layer, cache.lookup(7L, 20, 25, 10, 10, key -> key.equals("backdrop")));
        assertNull(cache.lookup(7L, 20, 25, 10, 10, key -> key.equals("other")));
        assertNull(cache.lookup(8L, 20, 25, 10, 10, key -> key.equals("backdrop")));
        assertNull(cache.lookup(7L, 0, 0, 100, 100, key -> key.equals("backdrop")));
        assertNull(cache.lookup(7L, 20, 25, 10, 10, null));
        assertNotNull(cache.lookup(7L, 0, 0, 0, 0, key -> key.equals("backdrop")));
    }

    @Test
    void clearAndDamageUnionRejectUnknownCoverage() {
        var cache = new UiRetainedLayerCache<String, String>(2);
        var layer = cache.claim("x", 4L);
        cache.complete(layer, null, "value");
        assertNull(cache.lookup("x", 4L, new NativeDrawScissor(0, 0, 1, 1)));
        cache.markDamaged(layer, new NativeDrawScissor(0, 0, 4, 4));
        assertNotNull(cache.lookup("x", 4L, new NativeDrawScissor(1, 1, 2, 2)));
        assertTrue(UiRetainedLayerCache.covers(null, new NativeDrawScissor(0, 0, 1, 1)) == false);
        assertTrue(UiRetainedLayerCache.covers(new NativeDrawScissor(0, 0, 4, 4),
                new NativeDrawScissor(0, 0, 0, 0)));
        cache.clear();
        assertTrue(cache.size() == 0);
        assertNull(cache.lookup("x", 4L, new NativeDrawScissor(0, 0, 1, 1)));
        assertThrows(IllegalArgumentException.class, () -> new UiRetainedLayerCache<String, String>(0));
    }
}
