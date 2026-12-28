/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NoDelayPacketTimingTest {
    @Test
    void fastUseWindowRejectsPostMoveAndActionConflictTicks() {
        assertTrue(NoDelay.fastUseWindowAvailable(false, true));
        assertFalse(NoDelay.fastUseWindowAvailable(true, true));
        assertFalse(NoDelay.fastUseWindowAvailable(false, false));
    }

    @Test
    void fastUseTimerOnlyAdvancesForAnAcceptedUse() {
        assertTrue(NoDelay.fastUseConsumesAction(InteractionResult.CONSUME));
        assertTrue(NoDelay.fastUseConsumesAction(InteractionResult.SUCCESS));
        assertFalse(NoDelay.fastUseConsumesAction(InteractionResult.FAIL));
        assertFalse(NoDelay.fastUseConsumesAction(InteractionResult.PASS));
        assertFalse(NoDelay.fastUseConsumesAction(null));
    }

    @Test
    void fastBreakSkipsUsingItemScreensAndQueuedDigPackets() {
        assertTrue(NoDelay.fastBreakTimingAllowed(false, false, false));
        assertFalse(NoDelay.fastBreakTimingAllowed(true, false, false));
        assertFalse(NoDelay.fastBreakTimingAllowed(false, true, false));
        assertFalse(NoDelay.fastBreakTimingAllowed(false, false, true));
    }

    @Test
    void breakingDirectionPrefersRecordedStartFaceOverDriftedCrosshair() {
        BlockPos target = new BlockPos(4, 64, -2);
        BlockHitResult drifted = new BlockHitResult(new Vec3(4.5, 65.0, -1.5), Direction.UP, target, false);
        assertEquals(Direction.NORTH,
                NoDelay.resolveBreakingDirection(target, target, Direction.NORTH, drifted));
        assertEquals(Direction.UP,
                NoDelay.resolveBreakingDirection(target, null, null, drifted));
        assertNull(NoDelay.resolveBreakingDirection(target, null, null,
                new BlockHitResult(Vec3.ZERO, Direction.DOWN, target.above(), false)));
        assertNull(NoDelay.resolveBreakingDirection(null, target, Direction.NORTH, drifted));
    }
}
