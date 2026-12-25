/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SchematicDiffTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Schematic fixture() {
        BlockState[] palette = {Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                Blocks.REDSTONE_BLOCK.defaultBlockState(), Blocks.TNT.defaultBlockState()};
        return new Schematic("test", "test", "", "", 3, 2, 2, palette,
                new String[]{"air", "stone", "redstone_block", "tnt"},
                new short[]{1, 0, 0, 2, 0, 1, 0, 0, 3, 0, 1, 0}, 5, 1, List.of());
    }

    @Test
    void snapshotsCannotChangeLiveBandCountsAndResetRetainsInitialTotals() {
        SchematicDiff diff = new SchematicDiff(fixture(), SchematicPlacement.at(BlockPos.ZERO));
        int[] expected = new int[BuildOrder.BANDS];
        for (int cell = 0; cell < diff.cellCount(); cell++) expected[diff.order().cellBand(cell)]++;
        assertArrayEquals(expected, diff.openPerBand());
        assertEquals(5, diff.openTotal());
        int[] snapshot = diff.openPerBand();
        snapshot[0] = 100;
        for (int band = 0; band < BuildOrder.BANDS; band++) {
            assertEquals(expected[band], diff.openInBand(band));
            assertEquals(BuildOrder.openBand(expected, band), diff.openBand(band));
        }
        int revision = diff.revision();
        diff.setFocus(1, 1);
        diff.reset();
        assertArrayEquals(expected, diff.openPerBand());
        assertEquals(revision + 1, diff.revision());
        for (int cell = 0; cell < diff.cellCount(); cell++) assertEquals(SchematicDiff.UNKNOWN, diff.status(cell));
        diff.reset();
        assertArrayEquals(expected, diff.openPerBand());
    }

    @Test
    void compactCellPositionsMatchDenseCoordinatesAcrossTransforms() {
        Schematic schematic = fixture();
        BlockPos origin = new BlockPos(-17, 64, 23);
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        for (Rotation rotation : Rotation.values()) {
            for (Mirror mirror : Mirror.values()) {
                SchematicPlacement placement = new SchematicPlacement(origin, rotation, mirror);
                SchematicDiff diff = new SchematicDiff(schematic, placement);
                for (int cell = 0; cell < diff.cellCount(); cell++) {
                    int index = diff.schematicIndex(cell);
                    BlockPos expected = placement.toWorld(schematic.xOf(index), schematic.yOf(index), schematic.zOf(index));
                    assertSame(scratch, diff.worldPos(cell, scratch));
                    assertEquals(expected, scratch);
                }
            }
        }
    }

    private static Schematic countFixture(short[] blocks, int declaredCount) {
        return new Schematic("count", "count", "", "", 2, 3, 1,
                new BlockState[]{Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState()},
                new String[]{"air", "stone"}, blocks, declaredCount, 1, List.of());
    }

    @Test
    void compactIndexPreservesEmptyLayersAndDenseCellOrder() {
        SchematicDiff diff = new SchematicDiff(countFixture(new short[]{1, 0, 0, 0, 1, 1}, 3),
                SchematicPlacement.at(BlockPos.ZERO));
        assertEquals(3, diff.cellCount());
        assertEquals(3, diff.openTotal());
        assertArrayEquals(new int[]{0, 4, 5}, new int[]{
                diff.schematicIndex(0), diff.schematicIndex(1), diff.schematicIndex(2)});
        assertArrayEquals(new int[]{0, 1, 1, 3}, new int[]{
                diff.layerStart(0), diff.layerStart(1), diff.layerStart(2), diff.layerStart(3)});
        assertEquals(-1, diff.cellOf(2));
    }

    @Test
    void allAirAndFullBoxesUseExactCellCounts() {
        SchematicPlacement placement = SchematicPlacement.at(BlockPos.ZERO);
        SchematicDiff empty = new SchematicDiff(countFixture(new short[6], 0), placement);
        assertEquals(0, empty.cellCount());
        assertEquals(0, empty.layerEnd(2));
        assertEquals(0, empty.openTotal());
        SchematicDiff full = new SchematicDiff(countFixture(new short[]{1, 1, 1, 1, 1, 1}, 6), placement);
        assertEquals(6, full.cellCount());
        assertEquals(6, full.openTotal());
        assertEquals(6, full.layerEnd(2));
        assertEquals(5, full.schematicIndex(5));
    }

    @Test
    void rejectsIncorrectDeclaredCountsBeforeBuildOrderConstruction() {
        SchematicPlacement placement = SchematicPlacement.at(BlockPos.ZERO);
        for (int count : new int[]{-1, 0, 2, 7}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new SchematicDiff(countFixture(new short[]{1, 0, 0, 0, 0, 0}, count), placement));
        }
    }

}
