/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.combat.CombatRotationModeUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cross-module compatibility rules for the combat auto modules: consecutive placements must not
 * repeat the same preceding yaw delta (GrimAC DuplicateRotPlace) while every varied aim still hits
 * the clicked block and keeps the bed facing quadrant.
 */
class AutoCompatibilityTest {
    private static final Vec3 EYES = new Vec3(0.5, 65.62, 0.5);
    private static final Rotation CAMERA = new Rotation(12.0f, 0.0f);
    private static final BlockPos SUPPORT = new BlockPos(0, 64, 2);
    private static final BlockHitResult SUPPORT_HIT = new BlockHitResult(
            new Vec3(0.5, 65.0, 2.5), Direction.UP, SUPPORT, false);
    private static final BlockPos FLOOR = new BlockPos(0, 64, 0);
    private static final BlockHitResult FLOOR_HIT = new BlockHitResult(
            new Vec3(0.5, 65.0, 0.6), Direction.UP, FLOOR, false);

    private static float yawDeltaFromCamera(Rotation rotation) {
        return Math.abs(RotationUtil.angleDifference(rotation.yaw(), CAMERA.yaw()));
    }

    @Test
    void consecutivePlacementsNeverRepeatThePrecedingYawDelta() {
        Rotation base = Rotation.lookingAt(SUPPORT_HIT.getLocation(), EYES);
        float lastDelta = Float.NaN;
        for (int placement = 0; placement < 20; placement++) {
            Rotation aim = CombatRotationModeUtil.variedAim(SUPPORT_HIT, EYES);
            assertTrue(BlockInteractionPipeline.rayMeetsCube(EYES, aim, SUPPORT, 4.5),
                    "the varied aim must still hit the clicked block cube");
            assertTrue(Math.abs(RotationUtil.angleDifference(aim.yaw(), base.yaw())) <= 2.5f,
                    "the variation must stay inside the aimed face");
            float delta = yawDeltaFromCamera(aim);
            if (!Float.isNaN(lastDelta)) {
                assertTrue(Math.abs(delta - lastDelta) > 0.0001f,
                        "GrimAC DuplicateRotPlace flags equal yaw deltas above 2 degrees");
            }
            lastDelta = delta;
            CombatRotationModeUtil.noteBlockInteractionAdmitted();
        }
    }

    @Test
    void steepDownwardAimStillVariesTheYawDelta() {
        Rotation unvaried = Rotation.lookingAt(FLOOR_HIT.getLocation(), EYES).normalize();
        assertTrue(unvaried.pitch() < -45.0f, "fixture must model the steep downward placement aim");
        float lastDelta = Float.NaN;
        for (int placement = 0; placement < 12; placement++) {
            Rotation aim = CombatRotationModeUtil.variedAim(FLOOR_HIT, EYES);
            assertTrue(BlockInteractionPipeline.rayMeetsCube(EYES, aim, FLOOR, 4.5));
            float delta = yawDeltaFromCamera(aim);
            if (!Float.isNaN(lastDelta)) {
                assertTrue(Math.abs(delta - lastDelta) > 0.0001f);
            }
            lastDelta = delta;
            CombatRotationModeUtil.noteBlockInteractionAdmitted();
        }
    }

    @Test
    void sameYawDeltaWithDifferentPitchStillVaries() {
        BlockHitResult low = new BlockHitResult(new Vec3(0.5, 65.0, 0.6), Direction.UP,
                new BlockPos(0, 64, 0), false);
        BlockHitResult high = new BlockHitResult(new Vec3(0.5, 67.0, 4.6), Direction.UP,
                new BlockPos(0, 66, 4), false);
        Rotation unvariedLow = Rotation.lookingAt(low.getLocation(), EYES);
        Rotation unvariedHigh = Rotation.lookingAt(high.getLocation(), EYES);
        assertTrue(Math.abs(unvariedLow.pitch() - unvariedHigh.pitch()) > 20.0f,
                "fixture must model the differing pitch deltas from the flag log");
        assertEquals(0.0f, RotationUtil.angleDifference(unvariedLow.yaw(), unvariedHigh.yaw()), 0.01f);
        Rotation first = CombatRotationModeUtil.variedAim(low, EYES);
        CombatRotationModeUtil.noteBlockInteractionAdmitted();
        Rotation second = CombatRotationModeUtil.variedAim(high, EYES);
        float firstDelta = yawDeltaFromCamera(first);
        float secondDelta = yawDeltaFromCamera(second);
        assertTrue(Math.abs(firstDelta - secondDelta) > 0.0001f,
                "yaw delta must differ even when the pitch delta changes between placements");
    }

    @Test
    void aimVariationIsStableUntilThePlacementIsAdmitted() {
        Rotation first = CombatRotationModeUtil.variedAim(SUPPORT_HIT, EYES);
        Rotation again = CombatRotationModeUtil.variedAim(SUPPORT_HIT, EYES);
        assertEquals(first.yaw(), again.yaw(), 0.0f);
        assertEquals(first.pitch(), again.pitch(), 0.0f);
        CombatRotationModeUtil.noteBlockInteractionAdmitted();
        Rotation next = CombatRotationModeUtil.variedAim(SUPPORT_HIT, EYES);
        assertNotEquals(first.yaw(), next.yaw());
        assertNotEquals(first, next);
    }

    @Test
    void cardinalBedYawVariationStaysInsideItsFacingQuadrant() {
        float[] cardinals = {0.0f, 90.0f, -90.0f, 180.0f};
        for (float yaw : cardinals) {
            Direction facing = Direction.fromYRot(yaw);
            for (int attempt = 0; attempt < 12; attempt++) {
                Rotation varied = CombatRotationModeUtil
                        .varyAimRotation(new Rotation(yaw, -30.0f))
                        .normalize();
                assertEquals(facing, Direction.fromYRot(varied.yaw()));
                assertTrue(Math.abs(RotationUtil.angleDifference(varied.yaw(), yaw)) <= 2.5f);
                CombatRotationModeUtil.noteBlockInteractionAdmitted();
            }
        }
    }

    @Test
    void aimVariationHandlesNullAndNonFiniteInput() {
        assertNull(CombatRotationModeUtil.varyAimRotation(null));
        Rotation nonFinite = new Rotation(Float.NaN, 10.0f);
        assertSame(nonFinite, CombatRotationModeUtil.varyAimRotation(nonFinite));
        assertEquals(Rotation.ZERO, CombatRotationModeUtil.variedAim(null, EYES));
        Rotation base = new Rotation(35.0f, 10.0f);
        Rotation varied = CombatRotationModeUtil.varyAimRotation(base);
        assertEquals(base.pitch(), varied.pitch(), 0.0f);
        assertTrue(Math.abs(varied.yaw() - base.yaw()) < 2.0f);
    }
}
