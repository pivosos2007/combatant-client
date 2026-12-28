/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StepMotionTest {
    @Test
    void onlyExtraHeightWithinTheConfiguredLimitNeedsAssistance() {
        assertFalse(Step.needsAssistance(0.5625, 0.6, 1.0));
        assertFalse(Step.needsAssistance(1.0, 1.0, 1.5));
        assertFalse(Step.needsAssistance(1.25, 0.6, 1.0));
        assertTrue(Step.needsAssistance(1.0, 0.6, 1.0));
    }

    @Test
    void stepRequiresAnActualLaunchAndStopsAtLanding() {
        assertFalse(Step.stepInProgress(0, true, 0.0));
        assertFalse(Step.stepInProgress(0, false, -0.08));
        assertTrue(Step.stepInProgress(0, false, 0.33));
        assertTrue(Step.stepInProgress(2, false, 0.0));
        assertFalse(Step.stepInProgress(2, true, -0.08));
    }

    @Test
    void onlyLocalMotionOrRepositioningInterruptsTheStep() {
        var motion = new ClientboundSetEntityMotionPacket(7, new Vec3(0, -0.15, 0));
        assertTrue(StepMotion.interrupted(motion, 7));
        assertFalse(StepMotion.interrupted(motion, 8));
        var correction = new ClientboundPlayerPositionPacket(3,
                new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, 0, 0), Set.of());
        assertTrue(StepMotion.interrupted(correction, 8));
    }

    @Test
    void reverseStepRequiresGroundContactAfterJoiningOrAnInterruption() {
        var drop = new ReverseStep.DropState();
        assertFalse(drop.falling(false, -0.2, false));
        assertFalse(drop.falling(true, -0.0784, false));
        assertFalse(drop.falling(false, 0.0, false));
        assertTrue(drop.falling(false, -0.0784, false));
        assertTrue(drop.falling(false, -0.15, false));
        drop.interrupt();
        assertFalse(drop.falling(true, 0.0, false));
        assertFalse(drop.falling(false, -0.23, false));
        assertFalse(drop.falling(true, 0.0, false));
        assertTrue(drop.falling(false, -0.0784, false));
    }

    @Test
    void aSmallUpwardImpulseOrDamageProtectsTheWholeDescent() {
        var drop = new ReverseStep.DropState();
        drop.falling(true, 0.0, false);
        assertFalse(drop.falling(false, 0.01, false));
        assertFalse(drop.falling(false, -0.12, false));
        drop.falling(true, 0.0, false);
        assertFalse(drop.falling(false, -0.08, true));
        assertFalse(drop.falling(false, -0.15, false));
    }

    @Test
    void stepArcDistributesHorizontalTravelAcrossTheRise() {
        Vec3 before = new Vec3(1.0, 64.0, 2.0);
        Vec3 after = new Vec3(1.4, 65.0, 2.2);

        Vec3 half = StepMotion.arcPoint(before, after, 0.5, 1.0);
        assertEquals(1.2, half.x, 1.0E-9);
        assertEquals(64.5, half.y, 1.0E-9);
        assertEquals(2.1, half.z, 1.0E-9);

        Vec3 top = StepMotion.arcPoint(before, after, 1.0, 1.0);
        assertEquals(1.4, top.x, 1.0E-9);
        assertEquals(65.0, top.y, 1.0E-9);
        assertEquals(2.2, top.z, 1.0E-9);

        Vec3 clamped = StepMotion.arcPoint(before, after, 1.5, 1.0);
        assertEquals(after.x, clamped.x, 1.0E-9);
        assertEquals(65.5, clamped.y, 1.0E-9);
        assertEquals(after.z, clamped.z, 1.0E-9);

        assertSame(before, StepMotion.arcPoint(before, after, Double.NaN, 1.0));
        Vec3 flat = StepMotion.arcPoint(before, after, 0.0, 0.0);
        assertEquals(after.x, flat.x, 1.0E-9);
        assertEquals(before.y, flat.y, 1.0E-9);
        assertEquals(after.z, flat.z, 1.0E-9);
    }
}
