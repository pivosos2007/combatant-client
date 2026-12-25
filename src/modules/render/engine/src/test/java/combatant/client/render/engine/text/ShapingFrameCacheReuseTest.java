/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class ShapingFrameCacheReuseTest {
    private static final OpenTypeShaper FACE = OpenTypeShaper.fromFont(new Font("Dialog", Font.PLAIN, 12));

    @Test
    void expiredFaceIsDroppedAndItsClearedGlyphMapIsReused() throws ReflectiveOperationException {
        ShapingFrameCache.release();
        try {
            ShapingFrameCache.beginFrame();
            ShapingFrameCache.putGlyphId(FACE, 'A', 42);
            var storageField = ShapingFrameCache.class.getDeclaredField("storage");
            storageField.setAccessible(true);
            Object storage = storageField.get(null);
            var current = storage.getClass().getDeclaredField("currentGlyphIds");
            var previous = storage.getClass().getDeclaredField("previousGlyphIds");
            current.setAccessible(true);
            previous.setAccessible(true);
            Object original = ((Map<?, ?>) current.get(storage)).get(FACE);
            assertNotNull(original);
            ShapingFrameCache.endFrame();

            ShapingFrameCache.beginFrame();
            assertSame(original, ((Map<?, ?>) previous.get(storage)).get(FACE));
            ShapingFrameCache.endFrame();

            ShapingFrameCache.beginFrame();
            assertFalse(((Map<?, ?>) previous.get(storage)).containsKey(FACE));
            assertFalse(((Map<?, ?>) current.get(storage)).containsKey(FACE));
            var replacement = OpenTypeShaper.fromFont(new Font("Dialog", Font.BOLD, 14));
            ShapingFrameCache.putGlyphId(replacement, 'B', 43);
            assertSame(original, ((Map<?, ?>) current.get(storage)).get(replacement));
            assertEquals(Integer.MIN_VALUE, ShapingFrameCache.cachedGlyphId(replacement, 'A'));
            assertEquals(43, ShapingFrameCache.cachedGlyphId(replacement, 'B'));
        } finally {
            ShapingFrameCache.release();
        }
    }

    @Test
    void glyphIdCacheReusesValueAcrossFramesWithoutReResolving() {
        ShapingFrameCache.release();
        try {
            ShapingFrameCache.beginFrame();
            int first = FACE.glyphId('A');
            assertTrue(first > 0);
            AtomicInteger calls = new AtomicInteger();
            assertEquals(first, ShapingFrameCache.glyphId(FACE, 'A', () -> {
                calls.incrementAndGet();
                return -99;
            }));
            assertEquals(0, calls.get());
            ShapingFrameCache.endFrame();

            // Next frame promotes from previousGlyphIds -> currentGlyphIds without invoking resolver.
            ShapingFrameCache.beginFrame();
            assertEquals(first, ShapingFrameCache.glyphId(FACE, 'A', () -> {
                calls.incrementAndGet();
                return -99;
            }));
            assertEquals(0, calls.get());
            assertEquals(first, FACE.glyphId('A'));
            ShapingFrameCache.endFrame();

            // Frame 3: 'A' stays warm, and missing code point is cached as -1 (not Integer.MIN_VALUE).
            ShapingFrameCache.beginFrame();
            assertEquals(first, ShapingFrameCache.glyphId(FACE, 'A', () -> {
                calls.incrementAndGet();
                return -99;
            }));
            assertEquals(0, calls.get());
            int missing = ShapingFrameCache.glyphId(FACE, 0x10FFFF, () -> {
                calls.incrementAndGet();
                return -1;
            });
            assertEquals(-1, missing);
            assertEquals(1, calls.get());
            assertEquals(-1, ShapingFrameCache.glyphId(FACE, 0x10FFFF, () -> {
                calls.incrementAndGet();
                return -2;
            }));
            assertEquals(1, calls.get());
            ShapingFrameCache.endFrame();
        } finally {
            ShapingFrameCache.release();
        }
    }

    @Test
    void shapingFrameCacheRetainsRecentLayoutsAndEvictsAfterIdleFrame() {
        ShapingFrameCache.release();
        try {
            ShapingFrameCache.beginFrame();
            try (var run = FACE.shape("cache-test")) {
                assertTrue(run.glyphCount() > 0);
                assertEquals(1, ShapingFrameCache.snapshot().misses());
            }
            ShapingFrameCache.endFrame();

            ShapingFrameCache.beginFrame();
            try (var run = FACE.shape("cache-test")) {
                assertTrue(run.glyphCount() > 0);
                var snap = ShapingFrameCache.snapshot();
                assertEquals(1, snap.hits());
                assertEquals(1, snap.promotions());
            }
            ShapingFrameCache.endFrame();

            // One frame without touching "cache-test" keeps it for frame+1, two idle frames evict it.
            ShapingFrameCache.beginFrame();
            ShapingFrameCache.endFrame();
            ShapingFrameCache.beginFrame();
            try (var run = FACE.shape("cache-test")) {
                assertTrue(run.glyphCount() > 0);
                assertEquals(1, ShapingFrameCache.snapshot().misses());
            }
            ShapingFrameCache.endFrame();
        } finally {
            ShapingFrameCache.release();
        }
    }
}
