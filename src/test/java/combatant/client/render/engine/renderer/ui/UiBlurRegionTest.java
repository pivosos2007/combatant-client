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
