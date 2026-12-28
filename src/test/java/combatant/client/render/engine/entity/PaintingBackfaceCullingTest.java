/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.entity;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PaintingBackfaceCullingTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void fullWallFacingPaintingHidesBackFace() {
        assertTrue(PaintingBackfaceCulling.shouldHideBack(Blocks.STONE.defaultBlockState(), Direction.NORTH));
        assertTrue(PaintingBackfaceCulling.shouldHideBack(Blocks.STONE.defaultBlockState(), Direction.EAST));
    }

    @Test
    void airGlassAndPartialFacesStayVisible() {
        assertFalse(PaintingBackfaceCulling.shouldHideBack(Blocks.AIR.defaultBlockState(), Direction.NORTH));
        assertFalse(PaintingBackfaceCulling.shouldHideBack(Blocks.GLASS.defaultBlockState(), Direction.NORTH));
        assertFalse(PaintingBackfaceCulling.shouldHideBack(Blocks.STONE_SLAB.defaultBlockState(), Direction.NORTH));
        assertFalse(PaintingBackfaceCulling.shouldHideBack(Blocks.STONE.defaultBlockState(), null));
        assertFalse(PaintingBackfaceCulling.shouldHideBack(Blocks.STONE.defaultBlockState(), Direction.UP));
        assertFalse(PaintingBackfaceCulling.shouldHideBack(null, Direction.NORTH));
    }

    @Test
    void northFacingMaskUsesPerCellWallPositions() {
        List<BlockPos> requested = new ArrayList<>();
        boolean[] hidden = PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.NORTH, 10.5, 64.0, 10.0, 10, 10, 2, 1, pos -> {
                    requested.add(pos);
                    return pos.getZ() == 11 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
                });

        assertEquals(List.of(new BlockPos(10, 64, 11), new BlockPos(11, 64, 11)), requested);
        assertTrue(PaintingBackfaceCulling.hasHidden(hidden));
        assertTrue(hidden[0]);
        assertTrue(hidden[1]);
    }

    @Test
    void mixedOcclusionMarksOnlyCoveredCell() {
        boolean[] hidden = PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.NORTH, 10.5, 64.0, 10.0, 10, 10, 2, 1, pos ->
                        pos.getX() == 10 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());

        assertEquals(2, hidden.length);
        assertTrue(hidden[0]);
        assertFalse(hidden[1]);
    }

    @Test
    void horizontalDirectionsProbeOppositeWallSide() {
        assertProbe(Direction.NORTH, new BlockPos(10, 64, 11));
        assertProbe(Direction.SOUTH, new BlockPos(10, 64, 9));
        assertProbe(Direction.WEST, new BlockPos(11, 64, 10));
        assertProbe(Direction.EAST, new BlockPos(9, 64, 10));
    }

    @Test
    void integerSamplerReusesDestinationArrayAcrossRecomputation() {
        boolean[] first = PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.NORTH, 10.5, 64.0, 10.0, 10, 10, 2, 2,
                (x, y, z) -> Blocks.STONE.defaultBlockState(), null);
        assertEquals(4, first.length);
        assertTrue(first[0] && first[1] && first[2] && first[3]);

        boolean[] reused = PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.NORTH, 10.5, 64.0, 10.0, 10, 10, 2, 2,
                (x, y, z) -> x == 11 ? Blocks.STONE.defaultBlockState()
                        : Blocks.AIR.defaultBlockState(), first);
        assertSame(first, reused);
        assertFalse(reused[0] || reused[2]);
        assertTrue(reused[1] && reused[3]);

        boolean[] resized = PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.NORTH, 10.5, 64.0, 10.0, 10, 10, 1, 1,
                (x, y, z) -> Blocks.STONE.defaultBlockState(), reused);
        assertNotSame(first, resized);
        assertEquals(1, resized.length);
        assertTrue(resized[0]);
    }

    @Test
    void invalidOrVerticalGeometryFailsOpen() {
        var state = (java.util.function.Function<BlockPos, net.minecraft.world.level.block.state.BlockState>)
                pos -> Blocks.STONE.defaultBlockState();
        assertEquals(0, PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.UP, 0, 0, 0, 0, 0, 1, 1, state).length);
        assertEquals(0, PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.DOWN, 0, 0, 0, 0, 0, 1, 1, state).length);
        assertEquals(0, PaintingBackfaceCulling.computeHiddenBackFaces(
                null, 0, 0, 0, 0, 0, 1, 1, state).length);
        assertEquals(0, PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.NORTH, 0, 0, 0, 0, 0, 0, 1, state).length);
        assertEquals(0, PaintingBackfaceCulling.computeHiddenBackFaces(
                Direction.NORTH, 0, 0, 0, 0, 0, 1, 1, null).length);
        assertFalse(PaintingBackfaceCulling.hasHidden(null));
        assertFalse(PaintingBackfaceCulling.hasHidden(new boolean[]{false, false}));
        assertTrue(PaintingBackfaceCulling.hasHidden(new boolean[]{false, true}));
    }

    private static void assertProbe(Direction facing, BlockPos expectedBehind) {
        List<BlockPos> requested = new ArrayList<>();
        boolean[] hidden = PaintingBackfaceCulling.computeHiddenBackFaces(
                facing, 10.5, 64.0, 10.5, 10, 10, 1, 1, pos -> {
                    requested.add(pos);
                    return Blocks.STONE.defaultBlockState();
                });
        assertEquals(List.of(expectedBehind), requested);
        assertEquals(1, hidden.length);
        assertTrue(hidden[0]);
    }
}
