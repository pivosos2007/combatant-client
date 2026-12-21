/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateComparisonContractTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** The powered opening rule is reference-dependent, even when both states share a cached block. */
    @Test
    void openingExclusionIsDirectional() {
        BlockState closed = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.OPEN, false).setValue(DoorBlock.POWERED, false);
        BlockState poweredOpen = closed.setValue(DoorBlock.OPEN, true).setValue(DoorBlock.POWERED, true);
        assertTrue(StateComparison.matches(closed, poweredOpen));
        assertFalse(StateComparison.matches(poweredOpen, closed));
        assertTrue(StateComparison.matches(closed, poweredOpen));
    }

    /** The batch comparison must agree with the single-property policy in both comparison directions. */
    @Test
    void matchingAgreesWithPropertyPolicyAcrossBlockStates() {
        for (Block block : new Block[]{Blocks.OAK_DOOR, Blocks.LEVER,
                Blocks.REPEATER, Blocks.COMPARATOR, Blocks.STONE}) {
            var states = block.getStateDefinition().getPossibleStates();
            for (BlockState expected : states) {
                for (BlockState actual : states) {
                    boolean matches = true;
                    for (Property<?> property : expected.getProperties()) {
                        if (!StateComparison.ignored(expected, property)
                                && !actual.getValue(property).equals(expected.getValue(property))) {
                            matches = false;
                            break;
                        }
                    }
                    assertEquals(matches, StateComparison.matches(actual, expected));
                }
            }
        }
    }

    @Test
    void identityAndNullFastPathsRemainUnchanged() {
        BlockState stone = Blocks.STONE.defaultBlockState();
        assertTrue(StateComparison.matches(null, null));
        assertTrue(StateComparison.matches(stone, stone));
        assertFalse(StateComparison.matches(stone, null));
        assertFalse(StateComparison.matches(null, stone));
        assertFalse(StateComparison.matches(stone, Blocks.AIR.defaultBlockState()));
    }
}
