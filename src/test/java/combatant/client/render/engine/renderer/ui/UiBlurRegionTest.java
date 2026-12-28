/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.ui.geometry.UiRect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiBlurRegionTest {
    @Test
    void primitiveScaleMatchesScaleToForLevelGrid() {
        UiBlurRegion[] regions = {
                new UiBlurRegion(10, 12, 30, 20),
                new UiBlurRegion(1, 0, 1, 1),
                new UiBlurRegion(1_000_000_000, 0, 1_500_000_000, 1),
                new UiBlurRegion(0, 0, 1920, 1080)
        };
        int[] out = new int[4];
        for (UiBlurRegion region : regions) {
            for (int full : new int[]{1920, 1919, 801, 7}) {
                for (int target : new int[]{960, 801, 201, 3, 1}) {
                    UiBlurRegion expected = region.scaleTo(full, full, target, target);
                    region.scaleInto(full, full, target, target, out);
                    assertEquals(expected.x(), out[0]);
                    assertEquals(expected.y(), out[1]);
                    assertEquals(expected.width(), out[2]);
                    assertEquals(expected.height(), out[3]);
                }
            }
        }
        assertThrows(IllegalArgumentException.class, () -> regions[0].scaleInto(100, 100, 50, 50, new int[3]));
        assertThrows(IllegalArgumentException.class, () -> regions[0].scaleInto(100, 100, 50, 50, null));
    }
    @Test
    void topLeftLogicalBoundsMapToPaddedBottomLeftPixels() {
        UiRect bounds = new UiRect(20, 30, 100, 40);
        assertEquals(new UiBlurRegion(35, 455, 210, 90),
                UiBlurRegion.fromLogicalBounds(bounds, 800, 600, 400, 300, 1, 1f));
    }

    @Test
    void veryLargeFiniteBoundsAreClippedBeforeIntegerNarrowing() {
        UiRect bounds = new UiRect(-3_000_000_000f, 20, 3_000_000_256f, 30);
        assertEquals(new UiBlurRegion(0, 545, 261, 40),
                UiBlurRegion.fromLogicalBounds(bounds, 800, 600, 800, 600, 1, 1f));
        assertEquals(UiBlurRegion.full(800, 600),
                UiBlurRegion.fromLogicalBounds(new UiRect(20, 30, 100, 40), 800, 600, 800, 600, 8, Float.MAX_VALUE));
    }

    @Test
    void invalidProjectedBoundsRequestFullRegion() {
        for (UiRect bounds : new UiRect[]{null, new UiRect(Float.NaN, 0, 10, 10),
                new UiRect(0, Float.POSITIVE_INFINITY, 10, 10), new UiRect(0, 0, -1, 10)}) {
            assertEquals(UiBlurRegion.full(800, 600),
                    UiBlurRegion.fromLogicalBounds(bounds, 800, 600, 800, 600, 1, 1f));
        }
    }

    @Test
    void fineFootprintOnOddNonUniformViewportCoversThreeSigmaSupport() {
        UiRect bounds = new UiRect(10, 20, 100, 40);
        double sigma = 12.0;
        var region = UiBlurRegion.fromLogicalBounds(bounds, 1919, 1079, 960f, 540f, 1, (float) (3.0 * sigma));
        double scaleX = 1919.0 / 960.0, scaleY = 1079.0 / 540.0;
        double padding = Math.ceil((3.0 * sigma + .5) + 3.0);
        int left = (int) Math.clamp(Math.floor(10.0 * scaleX) - padding, 0.0, 1919);
        int top = (int) Math.clamp(Math.floor(20.0 * scaleY) - padding, 0.0, 1079);
        int right = (int) Math.clamp(Math.ceil(110.0 * scaleX) + padding, 0.0, 1919);
        int bottom = (int) Math.clamp(Math.ceil(60.0 * scaleY) + padding, 0.0, 1079);
        assertEquals(new UiBlurRegion(left, 1079 - bottom, right - left, bottom - top), region);
    }

    @Test
    void containmentAndMergeDoNotWrapAtIntegerLimits() {
        var large = new UiBlurRegion(0, 0, Integer.MAX_VALUE, Integer.MAX_VALUE);
        assertEquals(large, large.mergeNearby(large));
        var outside = new UiBlurRegion(Integer.MAX_VALUE - 4, 0, 8, 1);
        assertFalse(large.contains(outside));
        assertEquals(large, large.mergeNearby(outside));
        assertEquals(new UiBlurRegion(50, 0, 50, 1),
                new UiBlurRegion(1_000_000_000, 0, 1_500_000_000, 1)
                        .scaleTo(2_000_000_000, 1, 100, 1));
    }
}
