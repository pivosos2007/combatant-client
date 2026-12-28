/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EffectResolutionPolicyTest {
    private static final EffectResolutionPolicy QUARTER =
            new EffectResolutionPolicy(EffectResolutionPolicy.Scale.QUARTER,
                    EffectResolutionPolicy.Reconstruction.DEPTH_AWARE_BILINEAR);
    private static final EffectResolutionPolicy HALF =
            new EffectResolutionPolicy(EffectResolutionPolicy.Scale.HALF,
                    EffectResolutionPolicy.Reconstruction.LINEAR);

    @Test
    void reducedExtentCeilDividesAndNeverCollapsesBelowOnePixel() {
        assertEquals(480, QUARTER.reducedExtent(1920));
        assertEquals(481, QUARTER.reducedExtent(1921));
        assertEquals(1, QUARTER.reducedExtent(1));
        assertEquals(1, QUARTER.reducedExtent(3));
        assertEquals(2, QUARTER.reducedExtent(5));
        assertEquals(2, QUARTER.reducedExtent(8));
        assertEquals(8, HALF.reducedExtent(15));
        assertEquals(15, EffectResolutionPolicy.FULL.reducedExtent(15));
        assertEquals(1, new EffectResolutionPolicy(EffectResolutionPolicy.Scale.EIGHTH,
                EffectResolutionPolicy.Reconstruction.LINEAR).reducedExtent(1));
        assertThrows(IllegalArgumentException.class, () -> QUARTER.reducedExtent(0));
        assertThrows(IllegalArgumentException.class, () -> QUARTER.reducedExtent(-3));
    }

    @Test
    void scaleAndRadiusPreservePhysicalSizeAcrossFractionalRatios() {
        assertEquals(8f / 15f, HALF.reducedScale(15, 8), 1e-6f);
        assertEquals(0.5f, HALF.reducedScale(800, 400), 1e-6f);
        assertEquals(1.0f, EffectResolutionPolicy.FULL.reducedScale(15, 15));
        assertEquals(2.5f, HALF.scaledRadius(5f, 800, 400), 1e-6f);
        assertEquals(5f * 401f / 801f, HALF.scaledRadius(5f, 801, 401), 1e-5f);
        assertEquals(0.0f, HALF.scaledRadius(0f, 800, 400));
        assertThrows(IllegalArgumentException.class, () -> HALF.reducedScale(0, 1));
        assertThrows(IllegalArgumentException.class, () -> HALF.reducedScale(10, 11));
        assertThrows(IllegalArgumentException.class, () -> HALF.scaledRadius(-1f, 800, 400));
        assertThrows(IllegalArgumentException.class, () -> HALF.scaledRadius(Float.NaN, 800, 400));
        assertThrows(IllegalArgumentException.class, () -> HALF.scaledRadius(Float.POSITIVE_INFINITY, 800, 400));
    }

    @Test
    void contractRequiresExplicitReconstructionForReducedTiers() {
        assertFalse(EffectResolutionPolicy.FULL.depthAware());
        assertFalse(HALF.depthAware());
        assertTrue(QUARTER.depthAware());
        assertThrows(IllegalArgumentException.class, () -> new EffectResolutionPolicy(null,
                EffectResolutionPolicy.Reconstruction.LINEAR));
        assertThrows(IllegalArgumentException.class, () -> new EffectResolutionPolicy(
                EffectResolutionPolicy.Scale.HALF, null));
        assertThrows(IllegalArgumentException.class, () -> new EffectResolutionPolicy(
                EffectResolutionPolicy.Scale.FULL, EffectResolutionPolicy.Reconstruction.LINEAR));
        assertThrows(IllegalArgumentException.class, () -> new EffectResolutionPolicy(
                EffectResolutionPolicy.Scale.QUARTER, EffectResolutionPolicy.Reconstruction.NONE));
    }
}
