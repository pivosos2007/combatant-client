/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Regression coverage for primitive material aggregation and in-place phase propagation. */
class SchematicDataOptimizationTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aggregatesDifferentStatesOfTheSameItemWithoutMutatingHistogram() {
        BlockState[] palette = {
                Blocks.AIR.defaultBlockState(),
                Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM),
                Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE),
                Blocks.STONE.defaultBlockState(),
                Blocks.WATER.defaultBlockState()
        };
        Schematic schematic = new Schematic("materials", "materials", "", "", 6, 1, 1,
                palette, new String[]{"air", "slab", "double", "stone", "water"},
                new short[]{1, 1, 2, 2, 3, 4}, 6, 1, List.of());
        int[] histogram = {0, 2, 2, 1, 1};
        List<SchematicMaterials.Entry> expected = List.of(
                new SchematicMaterials.Entry(Items.OAK_SLAB, 6),
                new SchematicMaterials.Entry(Items.STONE, 1));
        assertEquals(expected, SchematicMaterials.materials(schematic, histogram));
        assertEquals(expected, SchematicMaterials.materials(schematic, histogram));
        assertArrayEquals(new int[]{0, 2, 2, 1, 1}, histogram);
    }

    @Test
    void propagatesThroughLongChainsAndAlreadyOrderedDependencies() {
        int width = 65;
        BlockState[] palette = {
                Blocks.AIR.defaultBlockState(),
                Blocks.OBSERVER.defaultBlockState().setValue(ObserverBlock.FACING, Direction.EAST),
                Blocks.STONE.defaultBlockState(),
                Blocks.OBSERVER.defaultBlockState().setValue(ObserverBlock.FACING, Direction.WEST)
        };
        short[] blocks = new short[width];
        Arrays.fill(blocks, (short) 1);
        blocks[width - 2] = 2;
        blocks[width - 1] = 3;
        Schematic schematic = new Schematic("chain", "chain", "", "", width, 1, 1,
                palette, new String[]{"air", "east", "stone", "west"},
                blocks, width, 1, List.of());
        int[] cells = new int[width];
        for (int i = 0; i < width; i++) cells[i] = i;
        BuildOrder order = BuildOrder.compute(schematic, cells);
        assertEquals(width, order.cellCount());
        for (int i = 0; i < width - 3; i++) {
            assertEquals(i + 1, order.dependency(i));
            assertEquals(RedstoneRules.SETTLED_OBSERVER, order.order(i));
        }
        assertEquals(RedstoneRules.MECHANISM, order.order(width - 3));
        assertEquals(RedstoneRules.SUPPORT, order.order(width - 2));
        assertEquals(width - 2, order.dependency(width - 1));
        assertEquals(RedstoneRules.MECHANISM, order.order(width - 1));
    }
}
