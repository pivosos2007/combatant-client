/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ScaffoldPlacementHistoryTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void detectsAnEarlierRollbackEvenWhenTheLatestPlacementSurvives() {
        var history = new ScaffoldPlacementHistory();
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var first = new BlockPos(0, 64, 0);
        var latest = new BlockPos(1, 64, 0);
        history.record(first, air, stone);
        history.record(latest, air, stone);
        Map<BlockPos, BlockState> world = new HashMap<>(Map.of(first, stone, latest, stone));
        assertEquals(null, history.firstInvalid(world::get));
        world.put(first, air);
        assertEquals(first, history.firstInvalid(world::get));
        assertEquals(first, history.firstInvalid(world::get)); // Reconciliation does not consume evidence.
    }

    @Test
    void replacementWithADifferentNonAirBlockInvalidatesTheObservation() {
        var history = new ScaffoldPlacementHistory();
        var pos = new BlockPos(0, 64, 0);
        history.record(pos, Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState());
        assertEquals(pos, history.firstInvalid(p -> Blocks.DIRT.defaultBlockState()));
        assertEquals(pos, history.firstInvalid(p -> null));
    }

    @Test
    void sameBlockRollbackToThePreviousStateIsDetected() {
        var history = new ScaffoldPlacementHistory();
        var pos = new BlockPos(0, 64, 0);
        var bottom = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        var doubled = bottom.setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        history.record(pos, bottom, doubled);
        assertEquals(null, history.firstInvalid(p -> doubled));
        assertEquals(pos, history.firstInvalid(p -> bottom));
    }

    @Test
    void unrelatedSameBlockStateChangesDoNotInvalidateTheObservation() {
        var history = new ScaffoldPlacementHistory();
        var pos = new BlockPos(0, 64, 0);
        var bottom = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        var top = bottom.setValue(SlabBlock.TYPE, SlabType.TOP);
        history.record(pos, Blocks.AIR.defaultBlockState(), bottom);
        assertEquals(null, history.firstInvalid(p -> top));
    }

    @Test
    void repeatedCellReplacesTheOlderObservation() {
        var history = new ScaffoldPlacementHistory();
        var pos = new BlockPos(0, 64, 0);
        var stone = Blocks.STONE.defaultBlockState();
        var dirt = Blocks.DIRT.defaultBlockState();
        history.record(pos, Blocks.AIR.defaultBlockState(), stone);
        history.record(pos, stone, dirt);
        assertEquals(null, history.firstInvalid(p -> dirt));
        assertEquals(pos, history.firstInvalid(p -> stone));
    }

    @Test
    void historyEvictsOldestDistinctCellAndRetainsRefreshedCell() {
        var history = new ScaffoldPlacementHistory();
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        for (int i = 0; i < ScaffoldPlacementHistory.CAPACITY; i++) {
            history.record(new BlockPos(i, 64, 0), air, stone);
        }
        var retained = new BlockPos(0, 64, 0);
        var evicted = new BlockPos(1, 64, 0);
        history.record(retained, air, stone);
        history.record(new BlockPos(ScaffoldPlacementHistory.CAPACITY, 64, 0), air, stone);
        assertEquals(null, history.firstInvalid(p -> p.equals(evicted) ? air : stone));
        assertEquals(retained, history.firstInvalid(p -> p.equals(retained) ? air : stone));
    }

    @Test
    void historyDoesNotRetainMutablePositionsAndClearDiscardsAllObservations() {
        var history = new ScaffoldPlacementHistory();
        var pos = new BlockPos.MutableBlockPos(1, 64, 0);
        history.record(pos, Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState());
        pos.set(100, 64, 0);
        assertEquals(new BlockPos(1, 64, 0), history.firstInvalid(p -> Blocks.AIR.defaultBlockState()));
        history.clear();
        assertEquals(null, history.firstInvalid(p -> { throw new AssertionError("cleared history queried the world"); }));
    }
}
