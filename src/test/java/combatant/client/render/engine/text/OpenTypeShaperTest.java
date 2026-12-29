/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import combatant.client.render.engine.memory.OffHeapPageArena;
import org.junit.jupiter.api.Test;
import java.awt.Font;
import java.lang.foreign.ValueLayout;
import static org.junit.jupiter.api.Assertions.*;

class OpenTypeShaperTest {
    private static final OpenTypeShaper SHAPER = OpenTypeShaper.fromFont(new Font("Dialog", Font.PLAIN, 12));

    @Test
    void widthsAndPositionsAreFiniteAndInEmUnits() {
        try (var result = SHAPER.shape("AV office")) {
            assertTrue(result.advance() > 0.0 && result.advance() < 15.0);
            assertTrue(result.glyphCount() > 0);
            for (int i = 0; i < result.glyphCount(); i++) {
                assertTrue(Double.isFinite(result.x(i)));
                assertTrue(Double.isFinite(result.y(i)));
                assertTrue(result.glyphId(i) >= 0);
            }
        }
    }

    @Test
    void bidiRunsRetainAbsoluteUtf16ClusterOffsets() {
        String text = "abc \u0633\u0644\u0627\u0645 def";
        try (var result = SHAPER.shape(text)) {
            assertTrue(result.glyphCount() > 6);
            boolean foundArabic = false;
            for (int i = 0; i < result.glyphCount(); i++) {
                assertTrue(result.cluster(i) >= 0 && result.cluster(i) < text.length());
                if (result.cluster(i) >= 4 && result.cluster(i) < 8) {
                    foundArabic = true;
                    assertTrue(Character.UnicodeScript.of(result.codePoint(i)) == Character.UnicodeScript.ARABIC);
                }
            }
            assertTrue(foundArabic);
        }
    }

    @Test
    void bidiPositionsReferToDistinctLogicalClusters() {
        String text = "abc \u05e9\u05dc\u05d5\u05dd xyz";
        try (var run = SHAPER.shape(text)) {
            java.util.Set<Integer> logicalOffsets = new java.util.HashSet<>();
            for (int i = 0; i < run.glyphCount(); i++) {
                if (run.cluster(i) >= 4 && run.cluster(i) < 8) {
                    logicalOffsets.add(run.cluster(i));
                    assertEquals(text.codePointCount(0, run.cluster(i)), run.codePointIndex(i));
                    assertEquals(text.codePointAt(run.cluster(i)), run.codePoint(i));
                }
            }
            assertTrue(logicalOffsets.size() >= 2, "visual RTL glyph indices must not all map to the first character");
        }
    }

    @Test
    void ligatureColorsTrackLogicalCodepointIndices() {
        try (var layout = SHAPER.shape("office")) {
            for (int i = 0; i < layout.glyphCount(); i++) {
                assertEquals("office".codePointCount(0, layout.cluster(i)), layout.codePointIndex(i));
            }
        }
    }

    @Test
    void caretGeometryUsesFullRunAdvanceAndGraphemeBoundaries() {
        String text = "AV office a\u0301";
        RuntimeTextLayout.CaretLayout layout;
        try (var run = SHAPER.shape(text)) {
            layout = RuntimeTextLayout.shapedCarets(run, 18);
            assertEquals(run.advance() * 18, layout.width(), 0.0001);
        }
        assertEquals(0f, layout.position(0));
        assertEquals(layout.width(), layout.position(text.length()), 0.0001);
        int combining = text.length() - 2;
        assertEquals(layout.position(combining), layout.position(combining + 1));
        assertEquals(text.length(), layout.hit(layout.width() + 1).offset());
    }

    @Test
    void rtlCaretGeometryUsesVisualClusterOrder() {
        String text = "\u05e9\u05dc\u05d5\u05dd";
        try (var run = SHAPER.shape(text)) {
            var layout = RuntimeTextLayout.shapedCarets(run, 18);
            assertEquals(layout.width(), layout.position(0), 0.0001);
            assertEquals(0f, layout.position(text.length()), 0.0001);
            assertEquals(text.length(), layout.hit(-1).offset());
        }
    }

    @Test
    void mixedDirectionBoundaryRetainsClickAffinity() {
        String text = "abc \u05e9\u05dc\u05d5\u05dd";
        try (var run = SHAPER.shape(text)) {
            var layout = RuntimeTextLayout.shapedCarets(run, 18);
            assertNotEquals(layout.position(4, false), layout.position(4, true));
            var hit = layout.hit(layout.position(4, true) - 0.01f);
            assertEquals(4, hit.offset());
            assertTrue(hit.leadingAffinity());
            assertEquals(layout.position(4, true), layout.position(hit.offset(), hit.leadingAffinity()));
        }
    }

    @Test
    void glyphIdLookupUsesFrameCacheAndPrivateScopeWithoutSupplierAllocation() {
        ShapingFrameCache.beginFrame();
        try {
            int glyph = SHAPER.glyphId('A');
            assertTrue(glyph > 0);
            assertEquals(glyph, SHAPER.glyphId('A'));
            assertEquals(-1, SHAPER.glyphId(Integer.MAX_VALUE));
            assertEquals(-1, SHAPER.glyphId(Integer.MAX_VALUE));
            TextCacheScope.runWithoutSharedCaches(() -> assertEquals(glyph, SHAPER.glyphId('A')));
        } finally {
            ShapingFrameCache.release();
        }
    }

    @Test
    void repeatedTextReturnsCachedImmutableLayout() {
        ShapingFrameCache.beginFrame();
        try {
            try (var first = SHAPER.shape("same string"); var second = SHAPER.shape("same string")) {
                assertEquals(first.glyphCount(), second.glyphCount());
                assertEquals(first.advance(), second.advance());
                assertEquals(1, ShapingFrameCache.snapshot().hits());
                for (int i = 0; i < first.glyphCount(); i++) {
                    assertEquals(first.glyphId(i), second.glyphId(i));
                    assertEquals(first.x(i), second.x(i));
                }
            }
            long allocated = ShapingFrameCache.snapshot().usedBytes();
            long reserved = ShapingFrameCache.snapshot().reservedBytes();
            ShapingFrameCache.endFrame();
            ShapingFrameCache.beginFrame();
            try (var promoted = SHAPER.shape("same string"); var empty = SHAPER.shape("")) {
                assertTrue(promoted.glyphCount() > 0);
                assertEquals(1, ShapingFrameCache.snapshot().promotions());
                assertEquals(allocated, ShapingFrameCache.snapshot().usedBytes());
                assertEquals(reserved, ShapingFrameCache.snapshot().reservedBytes());
                assertEquals(0, ShapingFrameCache.snapshot().previousRetainedBytes());
                assertEquals(0.0, empty.advance());
                assertEquals(0, empty.glyphCount());
            }
        } finally {
            ShapingFrameCache.release();
        }
    }

    @Test
    void privateTextDoesNotEnterOrReadSharedShapingCaches() {
        ShapingFrameCache.beginFrame();
        try {
            String publicText = "public text";
            String privateText = "private editor draft";
            try (var run = SHAPER.shape(publicText)) {
                assertTrue(run.advance() > 0);
            }
            var before = ShapingFrameCache.snapshot();
            TextCacheScope.runWithoutSharedCaches(() -> {
                assertFalse(TextCacheScope.sharedCachesAllowed());
                try (var first = SHAPER.shape(privateText);
                     var second = SHAPER.shape(privateText);
                     var alreadyCached = SHAPER.shape(publicText)) {
                    assertEquals(first.advance(), second.advance());
                    assertTrue(alreadyCached.advance() > 0);
                }
                assertEquals(before, ShapingFrameCache.snapshot());
            });
            assertTrue(TextCacheScope.sharedCachesAllowed());
            assertEquals(before, ShapingFrameCache.snapshot());
            try (var run = SHAPER.shape(publicText)) {
                assertEquals(before.hits() + 1, ShapingFrameCache.snapshot().hits());
            }
            try (var run = SHAPER.shape(privateText)) {
                assertEquals(before.misses() + 1, ShapingFrameCache.snapshot().misses());
            }
        } finally {
            ShapingFrameCache.release();
        }
    }

    @Test
    void privateCacheScopeRestoresAdmissionAfterNestedFailure() {
        assertTrue(TextCacheScope.sharedCachesAllowed());
        TextCacheScope.runWithoutSharedCaches(() -> {
            assertFalse(TextCacheScope.sharedCachesAllowed());
            assertThrows(IllegalStateException.class, () ->
                    TextCacheScope.runWithoutSharedCaches(() -> {
                        assertFalse(TextCacheScope.sharedCachesAllowed());
                        throw new IllegalStateException("test failure");
                    }));
            assertFalse(TextCacheScope.sharedCachesAllowed());
            assertEquals(42, TextCacheScope.withoutSharedCaches(() -> 42).intValue());
        });
        assertTrue(TextCacheScope.sharedCachesAllowed());
    }

    @Test
    void liveLeaseSurvivesGenerationRetirementAndRejectsUseAfterClose() {
        ShapingFrameCache.beginFrame();
        var held = SHAPER.shape("held run");
        try {
            int first = held.glyphId(0);
            ShapingFrameCache.endFrame();
            ShapingFrameCache.beginFrame();
            ShapingFrameCache.endFrame();
            ShapingFrameCache.beginFrame();
            assertEquals(first, held.glyphId(0));
            assertTrue(ShapingFrameCache.snapshot().retiredPinnedBytes() > 0);
            held.close();
            assertEquals(0, ShapingFrameCache.snapshot().retiredPinnedBytes());
            assertThrows(IllegalStateException.class, () -> held.glyphId(0));
        } finally {
            held.close();
            ShapingFrameCache.release();
        }
    }

    @Test
    void largeRunSpillsThenInformsNextReservation() {
        String text = "a".repeat(256);
        ShapingFrameCache.beginFrame();
        try {
            long firstBudget = ShapingFrameCache.snapshot().budgetBytes();
            try (var run = SHAPER.shape(text)) {
                assertEquals(text.length(), run.glyphCount());
                assertTrue(ShapingFrameCache.snapshot().spillRequestedBytes() > firstBudget);
                assertTrue(ShapingFrameCache.snapshot().reservedBytes() <= firstBudget);
            }
            ShapingFrameCache.endFrame();
            ShapingFrameCache.beginFrame();
            assertTrue(ShapingFrameCache.snapshot().budgetBytes() > firstBudget);
            try (var run = SHAPER.shape(text)) {
                assertEquals(text.length(), run.glyphCount());
                assertEquals(0, ShapingFrameCache.snapshot().spillRequestedBytes());
            }
        } finally {
            ShapingFrameCache.release();
        }
    }

    @Test
    void retiredRangeStaysPinnedUntilLeaseClosesEvenOnShutdown() {
        ShapingFrameCache.beginFrame();
        var held = SHAPER.shape("held run");
        try {
            int first = held.glyphId(0);
            long used = ShapingFrameCache.snapshot().usedBytes();
            ShapingFrameCache.release();
            assertEquals(used, ShapingFrameCache.snapshot().retiredPinnedBytes());
            assertEquals(first, held.glyphId(0));
            held.close();
            assertEquals(0, ShapingFrameCache.snapshot().usedBytes());
            assertEquals(0, ShapingFrameCache.snapshot().reservedBytes());
        } finally {
            held.close();
            ShapingFrameCache.release();
        }
    }

    @Test
    void nativePageCoalescesFreedRangesAndPreservesLiveNeighbors() {
        try (var arena = new OffHeapPageArena()) {
            long budget = OffHeapPageArena.roundedCapacity(1);
            try (var a = arena.tryAllocate(48, budget);
                 var b = arena.tryAllocate(96, budget);
                 var c = arena.tryAllocate(48, budget)) {
                long start = a.segment().address();
                c.segment().set(ValueLayout.JAVA_LONG, 0, 123L);
                a.close();
                b.close();
                try (var combined = arena.tryAllocate(144, budget)) {
                    assertNotNull(combined);
                    assertEquals(start, combined.segment().address());
                    assertEquals(192, arena.usedBytes());
                    arena.trim(0);
                    assertEquals(budget, arena.reservedBytes());
                    assertEquals(123L, c.segment().get(ValueLayout.JAVA_LONG, 0));
                }
            }
            assertEquals(0, arena.usedBytes());
            arena.trim(0);
            assertEquals(0, arena.reservedBytes());
        }
    }

    @Test
    void supplementaryCharacterRemainsOneTextCluster() {
        try (var layout = SHAPER.shape("A\ud83d\ude00B")) {
            for (int i = 0; i < layout.glyphCount(); i++) {
                assertNotEquals(2, layout.cluster(i), "glyph must not start within surrogate pair");
            }
        }
    }
}
