/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.automation.placement;

import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.scaffold.ScaffoldPlacementTarget;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlacementExecutorTest {
    private static final BlockPos FLOOR = new BlockPos(0, 63, 0);
    private static final Vec3 POINT = new Vec3(0.5, 64, 0.5);
    private static final ScaffoldPlacementTarget SUPPORT = new ScaffoldPlacementTarget(
            FLOOR, FLOOR.above(), Direction.UP, POINT, 64, null);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void neitherMissNorInterveningBlockNorDifferentFaceCanStandInForTheSupport() {
        Vec3 eyes = POINT.add(0, 2, 0);
        assertTrue(PlacementExecutor.validHit(SUPPORT, SUPPORT.toHitResult(), eyes, eyes, 3, 4.5));
        assertFalse(PlacementExecutor.validHit(SUPPORT, BlockHitResult.miss(POINT, Direction.UP, FLOOR), eyes, eyes, 3, 4.5));
        assertFalse(PlacementExecutor.validHit(SUPPORT,
                new BlockHitResult(POINT, Direction.UP, FLOOR, true), eyes, eyes, 3, 4.5));
        assertFalse(PlacementExecutor.validHit(SUPPORT,
                new BlockHitResult(POINT.add(0, 1, 0), Direction.UP, FLOOR.above(), false), eyes, eyes, 3, 4.5));
        assertFalse(PlacementExecutor.validHit(SUPPORT,
                new BlockHitResult(POINT, Direction.EAST, FLOOR, false), eyes, eyes, 3, 4.5));
    }

    @Test
    void actualHitMustBeWithinBothReachLimitsFromBothEyePositions() {
        Vec3 near = POINT.add(0, 2, 0);
        Vec3 edge = POINT.add(0, 4.5, 0);
        Vec3 far = POINT.add(0, 4.51, 0);
        BlockHitResult hit = SUPPORT.toHitResult();
        assertTrue(PlacementExecutor.validHit(SUPPORT, hit, edge, near, 6, 4.5));
        assertFalse(PlacementExecutor.validHit(SUPPORT, hit, near, far, 6, 4.5));
        assertFalse(PlacementExecutor.validHit(SUPPORT, hit, far, near, 6, 4.5));
        assertFalse(PlacementExecutor.validHit(SUPPORT, hit, edge, near, 4, 6));
        assertFalse(PlacementExecutor.validHit(SUPPORT, hit, near, near, 6, Double.NaN));
    }

    @Test
    void constraintsDefaultToStrictAndSupportExplicitNonStrictMode() {
        PlacementConstraints defaultStrict = new PlacementConstraints(
                4.5, 3.0, PlacementRotationMode.NORMAL, MovementCorrection.SILENT,
                true, 1, 0, 0, true, 0);
        assertTrue(defaultStrict.strict());

        PlacementConstraints nonStrict = new PlacementConstraints(
                5.0, 3.0, PlacementRotationMode.NO_ROTATION, MovementCorrection.OFF,
                false, 1, 0, 0, true, 0, false);
        assertFalse(nonStrict.strict());
        assertEquals(5.0, nonStrict.range());
        assertEquals(3.0, nonStrict.wallRange());
    }

    @Test
    void pipelineHotbarLeaseGuardAndValidationFailClosedWithoutWorld() {
        Object owner = new Object();
        assertTrue(BlockInteractionPipeline.INSTANCE.ensureHotbarLeased(owner, InteractionHand.OFF_HAND, -1, 0),
                "Offhand placements never require a hotbar lease");
        assertFalse(BlockInteractionPipeline.INSTANCE.ensureHotbarLeased(owner, InteractionHand.MAIN_HAND, 0, 0),
                "Main-hand lease must fail closed without a player/connection");
        assertFalse(BlockInteractionPipeline.INSTANCE.ensureHotbarLeased(null, InteractionHand.MAIN_HAND, 0, 0));
        assertEquals(InteractionResult.FAIL, BlockInteractionPipeline.INSTANCE.useOnBlock(
                owner, null, InteractionHand.MAIN_HAND, 0, 0, SUPPORT.toHitResult(), true));

        PlacementConstraints strict = new PlacementConstraints(
                4.5, 3.0, PlacementRotationMode.NORMAL, MovementCorrection.SILENT,
                true, 1, 0, 0, true, 0, true);
        assertFalse(PlacementExecutor.validateSupportForPlanning(null, SUPPORT, strict, false));
        assertFalse(PlacementPlanner.isSupportValid(null, FLOOR.above(), SUPPORT,
                net.minecraft.world.item.ItemStack.EMPTY, strict));
        assertNull(PlacementPlanner.findSupport(null, FLOOR.above(),
                net.minecraft.world.item.ItemStack.EMPTY, strict));
    }

    @Test
    void nudgeHelpersFailClosedWithoutPlayerOrWorld() {
        assertNull(PlacementExecutor.nudgeRotation(null, null, null, null));
        assertNull(PlacementExecutor.aimRotation(null, null, null));
        assertFalse(PlacementExecutor.rotationHits(null, null, null, null));
        assertFalse(PlacementExecutor.aimValidFor(null, null, null, null));
    }
}
