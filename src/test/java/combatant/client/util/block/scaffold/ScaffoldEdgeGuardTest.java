/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ScaffoldEdgeGuardTest {
    @Test
    void unsafeEdgeRemainsProtectedWithoutAnyPlacement() {
        for (int tick = 0; tick < 40; tick++) {
            assertTrue(ScaffoldEdgeGuard.needsSneak(new Vec3(0.2, 0, 0), (x, z) -> x < 0.1));
        }
        assertFalse(ScaffoldEdgeGuard.needsSneak(new Vec3(0.2, 0, 0), (x, z) -> true));
    }

    @Test
    void releasedKeysDoNotEraseMomentum() {
        Vec3 step = ScaffoldEdgeGuard.projectedStep(new Vec3(0.2, -0.08, 0), 0, 0.1,
                false, false, false, false);
        assertEquals(0.2, step.x, 1e-9);
        assertTrue(ScaffoldEdgeGuard.needsSneak(step, (x, z) -> x < 0.1));
        assertFalse(ScaffoldEdgeGuard.needsSneak(Vec3.ZERO, (x, z) -> false));
    }

    @Test
    void lateralDirectionMatchesVanillaAtCardinalYaws() {
        Vec3 left = ScaffoldEdgeGuard.projectedStep(Vec3.ZERO, 0, 0.1, false, false, true, false);
        Vec3 right = ScaffoldEdgeGuard.projectedStep(Vec3.ZERO, 0, 0.1, false, false, false, true);
        Vec3 turned = ScaffoldEdgeGuard.projectedStep(Vec3.ZERO, 90, 0.1, false, false, true, false);
        assertEquals(0.1, left.x, 1e-9);
        assertEquals(-0.1, right.x, 1e-9);
        assertEquals(0.1, turned.z, 1e-9);
        assertFalse(ScaffoldEdgeGuard.needsSneak(turned, (x, z) -> x == 0.0));
        assertTrue(ScaffoldEdgeGuard.needsSneak(left, (x, z) -> x <= 0.1));
        assertFalse(ScaffoldEdgeGuard.needsSneak(right, (x, z) -> x <= 0.1));
    }

    @Test
    void diagonalMovementIsNormalizedAndChecksCombinedSupport() {
        Vec3 step = ScaffoldEdgeGuard.projectedStep(Vec3.ZERO, 0, 0.2, true, false, true, false);
        assertEquals(0.2, Math.hypot(step.x, step.z), 1e-9);
        assertTrue(ScaffoldEdgeGuard.needsSneak(step, (x, z) -> x == 0 || z == 0));
        Vec3 clipped = ScaffoldEdgeGuard.clipStep(step, (x, z) -> x == 0 || z == 0);
        assertTrue(clipped.x == 0 || clipped.z == 0);
    }

    @Test
    void clipRetainsSupportedMotionAndVerticalComponent() {
        Vec3 step = new Vec3(0.2, -0.08, 0.1);
        Vec3 supported = ScaffoldEdgeGuard.clipStep(step, (x, z) -> true);
        assertEquals(step.x, supported.x, 0);
        assertEquals(step.z, supported.z, 0);
        Vec3 clipped = ScaffoldEdgeGuard.clipStep(step, (x, z) -> x <= 0.11);
        assertEquals(0.1, clipped.x, 1e-9);
        assertEquals(step.z, clipped.z, 1e-9);
        assertEquals(step.y, clipped.y, 0);
    }

    @Test
    void extremePreviewIsBounded() {
        int[] calls = {0};
        Vec3 step = ScaffoldEdgeGuard.clipStep(new Vec3(1000, -0.08, 0), (x, z) -> {
            calls[0]++;
            return false;
        });
        assertTrue(calls[0] <= 65);
        assertEquals(0, step.x, 0);
        assertEquals(-0.08, step.y, 0);
        assertTrue(ScaffoldEdgeGuard.needsSneak(new Vec3(Double.NaN, 0, 0), (x, z) -> true));
    }

    @Test
    void sidewaysStrafeStepTriggersEdgeSneakWhenLateralSupportEnds() {
        // Facing +Z (yaw 0): pressing left (A) moves +X, pressing right (D) moves -X.
        Vec3 leftStep = ScaffoldEdgeGuard.projectedStep(Vec3.ZERO, 0.0f, 0.2, false, false, true, false);
        assertTrue(leftStep.x > 0.15);
        assertEquals(0.0, leftStep.z, 1e-9);
        assertTrue(ScaffoldEdgeGuard.needsSneak(leftStep, (x, z) -> x <= 0.05));
        assertFalse(ScaffoldEdgeGuard.needsSneak(leftStep, (x, z) -> true));

        Vec3 rightStep = ScaffoldEdgeGuard.projectedStep(Vec3.ZERO, 0.0f, 0.2, false, false, false, true);
        assertTrue(rightStep.x < -0.15);
        assertTrue(ScaffoldEdgeGuard.needsSneak(rightStep, (x, z) -> x >= -0.05));
    }
}
