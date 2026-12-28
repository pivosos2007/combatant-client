/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.visibility;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class VisibilityCullingPolicyTest {
    @Test
    void validBoxRejectsNullNonFiniteAndInvertedBounds() {
        assertTrue(VisibilityCullingPolicy.validBox(new AABB(0, 0, 0, 1, 1, 1)));
        assertTrue(VisibilityCullingPolicy.validBox(new AABB(1, 1, 1, 1, 1, 1)));
        assertFalse(VisibilityCullingPolicy.validBox(null));
        assertFalse(VisibilityCullingPolicy.validBox(new AABB(Double.NaN, 0, 0, 1, 1, 1)));
        assertFalse(VisibilityCullingPolicy.validBox(new AABB(0, 0, 0, Double.POSITIVE_INFINITY, 1, 1)));
    }

    @Test
    void velocityExpansionFollowsDirectionAndClampsAtTenBlocks() {
        AABB box = new AABB(0, 0, 0, 1, 1, 1);
        AABB moved = VisibilityCullingPolicy.expandVelocity(box, 1.0, -1.0, 0.0);
        assertEquals(0.0, moved.minX, 1e-9);
        assertEquals(6.0, moved.maxX, 1e-9);
        assertEquals(-5.0, moved.minY, 1e-9);
        assertEquals(1.0, moved.maxY, 1e-9);
        assertEquals(0.0, moved.minZ, 1e-9);
        assertEquals(1.0, moved.maxZ, 1e-9);

        AABB clamped = VisibilityCullingPolicy.expandVelocity(box, 100.0, -100.0, Double.NaN);
        assertEquals(box, clamped);
        AABB clampedY = VisibilityCullingPolicy.expandVelocity(box, 100.0, -100.0, 2.0);
        assertEquals(11.0, clampedY.maxX, 1e-9);
        assertEquals(-10.0, clampedY.minY, 1e-9);
        assertEquals(11.0, clampedY.maxZ, 1e-9);
    }

    @Test
    void cameraCellQuantizesPositiveAndNegativePositionsConsistently() {
        AABB positive = VisibilityCullingPolicy.cameraCell(new Vec3(0.6, 0.5, 0.0));
        assertEquals(0.5, positive.minX, 1e-9);
        assertEquals(0.5, positive.minY, 1e-9);
        assertEquals(0.0, positive.minZ, 1e-9);
        assertEquals(1.0, positive.maxX, 1e-9);

        AABB negative = VisibilityCullingPolicy.cameraCell(new Vec3(-0.1, -0.5, -1.0));
        assertEquals(-0.5, negative.minX, 1e-9);
        assertEquals(-0.5, negative.minY, 1e-9);
        assertEquals(-1.0, negative.minZ, 1e-9);
        assertEquals(0.0, negative.maxX, 1e-9);
        assertEquals(null, VisibilityCullingPolicy.cameraCell(new Vec3(Double.NaN, 0, 0)));
    }

    @Test
    void sizeDistanceAndEligibilityGuardsMatchConfiguredBounds() {
        AABB small = new AABB(5, 0, 0, 5.6, 1.8, 0.6);
        AABB huge = new AABB(0, 0, 0, 51, 1, 1);
        Vec3 camera = new Vec3(0, 0, 0);
        assertFalse(VisibilityCullingPolicy.boxExceedsLimit(small, 50));
        assertTrue(VisibilityCullingPolicy.boxExceedsLimit(huge, 50));
        assertFalse(VisibilityCullingPolicy.beyondTraceDistance(small, camera, 128));
        assertTrue(VisibilityCullingPolicy.beyondTraceDistance(
                new AABB(129, 0, 0, 130, 1, 1), camera, 128));
        assertTrue(VisibilityCullingPolicy.eligibleForOcclusionQuery(small, camera, 128));
        assertFalse(VisibilityCullingPolicy.eligibleForOcclusionQuery(huge, camera, 128));
        assertFalse(VisibilityCullingPolicy.eligibleForOcclusionQuery(small, null, 128));
        assertFalse(VisibilityCullingPolicy.eligibleForOcclusionQuery(small, camera, 4));
    }

    @Test
    void everyOcclusionExemptionFlagIsHonored() {
        assertTrue(VisibilityCullingPolicy.immuneToOcclusion(true, false, false, false, false, false, false, false));
        assertTrue(VisibilityCullingPolicy.immuneToOcclusion(false, true, false, false, false, false, false, false));
        assertTrue(VisibilityCullingPolicy.immuneToOcclusion(false, false, true, false, false, false, false, false));
        assertTrue(VisibilityCullingPolicy.immuneToOcclusion(false, false, false, true, false, false, false, false));
        assertTrue(VisibilityCullingPolicy.immuneToOcclusion(false, false, false, false, true, false, false, false));
        assertTrue(VisibilityCullingPolicy.immuneToOcclusion(false, false, false, false, false, true, false, false));
        assertTrue(VisibilityCullingPolicy.immuneToOcclusion(false, false, false, false, false, false, true, false));
        assertTrue(VisibilityCullingPolicy.immuneToOcclusion(false, false, false, false, false, false, false, true));
        assertFalse(VisibilityCullingPolicy.immuneToOcclusion(false, false, false, false, false, false, false, false));
    }

    @Test
    void everyTickCullingGuardIsHonored() {
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(true, false, false, false, false, false, false, false, false, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, true, false, false, false, false, false, false, false, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, false, true, false, false, false, false, false, false, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, false, false, true, false, false, false, false, false, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, false, false, false, true, false, false, false, false, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, false, false, false, false, true, false, false, false, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, false, false, false, false, false, true, false, false, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, false, false, false, false, false, false, true, false, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, false, false, false, false, false, false, false, true, true));
        assertTrue(VisibilityCullingPolicy.immuneToTickCulling(false, false, false, false, false, false, false, false, false, false));
        assertFalse(VisibilityCullingPolicy.immuneToTickCulling(false, false, false, false, false,
                false, false, false, false, true));
    }
}
