/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static combatant.client.util.block.scaffold.ScaffoldPlacementOutcome.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ScaffoldPlacementOutcomeTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void failedOrPassedInteractionIsNotPlacement() {
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var item = (BlockItem) Blocks.STONE.asItem();
        for (var result : new InteractionResult[]{null, InteractionResult.PASS, InteractionResult.FAIL}) {
            assertEquals(REJECTED, observe(result, air, stone, item));
        }
    }

    @Test
    void consumedInteractionWithoutCellChangeIsNotPlacement() {
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var item = (BlockItem) Blocks.STONE.asItem();
        assertEquals(CONSUMED, observe(InteractionResult.CONSUME, air, air, item));
        assertEquals(CONSUMED, observe(InteractionResult.SUCCESS, stone, stone, item));
    }

    @Test
    void changedCellMustMatchItemAndNotBeAir() {
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var item = (BlockItem) Blocks.STONE.asItem();
        assertEquals(PLACED, observe(InteractionResult.SUCCESS, air, stone, item));
        assertEquals(CONSUMED, observe(InteractionResult.SUCCESS, air, Blocks.DIRT.defaultBlockState(), item));
        assertEquals(CONSUMED, observe(InteractionResult.SUCCESS, stone, air, item));
    }

    @Test
    void slabStackingIsAChangedStateEvenWhenBlockIdentityIsUnchanged() {
        BlockState bottom = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState doubled = bottom.setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        assertEquals(PLACED, observe(InteractionResult.SUCCESS, bottom, doubled,
                (BlockItem) Blocks.OAK_SLAB.asItem()));
    }

    @Test
    void registeredWallVariantCanMatchTheSameBlockItem() {
        assertEquals(PLACED, observe(InteractionResult.SUCCESS, Blocks.AIR.defaultBlockState(),
                Blocks.OAK_WALL_SIGN.defaultBlockState(), (BlockItem) Blocks.OAK_SIGN.asItem()));
    }

    @Test
    void missingEvidenceIsConservativelyClassifiedAsConsumed() {
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var item = (BlockItem) Blocks.STONE.asItem();
        assertEquals(CONSUMED, observe(InteractionResult.SUCCESS, null, stone, item));
        assertEquals(CONSUMED, observe(InteractionResult.SUCCESS, air, null, item));
        assertEquals(CONSUMED, observe(InteractionResult.SUCCESS, air, stone, null));
    }

    @Test
    void consumedNonPlacementStillOccupiesCadence() {
        var gate = new ScaffoldPlacementGate();
        var air = Blocks.AIR.defaultBlockState();
        var outcome = observe(InteractionResult.CONSUME, air, air, (BlockItem) Blocks.STONE.asItem());
        assertEquals(CONSUMED, outcome);
        assertTrue(gate.isPlacementReady(10, 20.0, 0));
        if (outcome != REJECTED) gate.recordConsumedInteraction(10);
        assertFalse(gate.isPlacementReady(10, 20.0, 0));
        assertTrue(gate.isPlacementReady(11, 20.0, 0));
    }
}
