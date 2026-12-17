/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BreakSpeedUtilTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void missingContextReturnsNoSlotForEitherOverload() {
        assertEquals(-1, BreakSpeedUtil.bestHotbarSlot(null, null, null, null));
        assertEquals(-1, BreakSpeedUtil.bestHotbarSlot(null, null, null, null, false));
        assertEquals(-1, BreakSpeedUtil.bestHotbarSlot(null, null, null, null, true));
    }

    @Test
    void missingPlayerOrWorldReturnsNoSlotEvenWhenHarvestFilterIsRequired() {
        BlockState state = Blocks.DIAMOND_ORE.defaultBlockState();
        assertEquals(-1, BreakSpeedUtil.bestHotbarSlot(null, null, BlockPos.ZERO, state));
        assertEquals(-1, BreakSpeedUtil.bestHotbarSlot(null, null, BlockPos.ZERO, state, false));
        assertEquals(-1, BreakSpeedUtil.bestHotbarSlot(null, null, BlockPos.ZERO, state, true));
    }
}
