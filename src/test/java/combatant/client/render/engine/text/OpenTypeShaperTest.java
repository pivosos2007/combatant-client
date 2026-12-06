/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import org.junit.jupiter.api.Test;
import java.awt.Font;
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
            ShapingFrameCache.endFrame();
            ShapingFrameCache.beginFrame();
            try (var promoted = SHAPER.shape("same string"); var empty = SHAPER.shape("")) {
                assertTrue(promoted.glyphCount() > 0);
                assertEquals(1, ShapingFrameCache.snapshot().promotions());
                assertEquals(0.0, empty.advance());
                assertEquals(0, empty.glyphCount());
            }
        } finally {
            ShapingFrameCache.release();
        }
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
    void supplementaryCharacterRemainsOneTextCluster() {
        try (var layout = SHAPER.shape("A\ud83d\ude00B")) {
            for (int i = 0; i < layout.glyphCount(); i++) {
                assertNotEquals(2, layout.cluster(i), "glyph must not start within surrogate pair");
            }
        }
    }
}
