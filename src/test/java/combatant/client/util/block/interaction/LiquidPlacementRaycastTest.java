/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.block.interaction;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class LiquidPlacementRaycastTest {
    private static final Vec3 EYES = new Vec3(.5, .6, .5);
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final AABB PLAYER = new AABB(.2, -.8, .2, .8, .8, .8);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void underwaterRayFindsFirstSolidFaceThroughWater() {
        FakeLevel level = waterColumn();
        level.set(2, Blocks.STONE.defaultBlockState());
        level.set(4, Blocks.STONE.defaultBlockState());

        BlockHitResult hit = trace(level, 4.4);
        assertBlock(hit, 2);
        assertEquals(Direction.NORTH, hit.getDirection());
        assertEquals(2.0, hit.getLocation().z, 1e-6);
        assertFalse(hit.isInside());
    }

    @Test
    void unobstructedWaterUsesConfiguredDistanceInsteadOfEyeCell() {
        FakeLevel level = waterColumn();
        assertBlock(trace(level, 2.2), 2);
        assertBlock(trace(level, 4.2), 4);
    }

    @Test
    void blockBeyondRangeDoesNotBecomeTarget() {
        FakeLevel level = waterColumn();
        level.set(4, Blocks.STONE.defaultBlockState());
        assertBlock(trace(level, 2.2), 2);
    }

    @Test
    void submergedRayEndingInAirDoesNotCreateAirPlaceTarget() {
        FakeLevel level = new FakeLevel();
        level.set(0, Blocks.WATER.defaultBlockState());
        assertEquals(HitResult.Type.MISS, trace(level, 3.2).getType());
    }

    @Test
    void terminalWaterCellIntersectingPlayerIsRejected() {
        FakeLevel level = waterColumn();
        AABB swimmingPlayer = new AABB(.2, 0, .2, .8, .8, 1.8);
        BlockHitResult hit = LiquidPlacementRaycast.trace(level, EYES, FORWARD, .7,
                CollisionContext.empty(), swimmingPlayer);
        assertEquals(HitResult.Type.MISS, hit.getType());
    }

    @Test
    void shortRayInsideEyeCellIsRejected() {
        assertEquals(HitResult.Type.MISS, trace(waterColumn(), .2).getType());
    }

    @Test
    void waterloggedBlockKeepsItsVanillaOutlineHit() {
        FakeLevel level = waterColumn();
        level.set(2, Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        Vec3 lowEyes = new Vec3(.5, .25, .5);
        BlockHitResult hit = LiquidPlacementRaycast.trace(level, lowEyes, FORWARD, 4.2,
                CollisionContext.empty(), PLAYER);
        assertBlock(hit, 2);
        assertEquals(Direction.NORTH, hit.getDirection());
    }

    @Test
    void outlineRayFindsBlocksWithoutCollision() {
        FakeLevel level = waterColumn();
        level.set(2, Blocks.KELP.defaultBlockState());
        BlockHitResult hit = LiquidPlacementRaycast.trace(level, new Vec3(.5, .25, .5), FORWARD, 4.2,
                CollisionContext.empty(), PLAYER);
        assertBlock(hit, 2);
    }

    @Test
    void rayAboveKelpOutlineContinuesToTerminalFluid() {
        FakeLevel level = waterColumn();
        level.set(2, Blocks.KELP.defaultBlockState());
        assertBlock(trace(level, 4.2), 4);
    }

    @Test
    void outsideWaterStillSelectsFirstLiquidSurface() {
        FakeLevel level = new FakeLevel();
        level.set(2, Blocks.WATER.defaultBlockState());
        level.set(4, Blocks.STONE.defaultBlockState());
        assertBlock(trace(level, 4.2), 2);
    }

    @Test
    void nearerSolidOccludesLiquidSurface() {
        FakeLevel level = new FakeLevel();
        level.set(1, Blocks.STONE.defaultBlockState());
        level.set(3, Blocks.WATER.defaultBlockState());
        assertBlock(trace(level, 4.2), 1);
    }

    @Test
    void submergedLavaUsesSameTargetRules() {
        FakeLevel level = new FakeLevel();
        for (int z = 0; z < 6; z++) level.set(z, Blocks.LAVA.defaultBlockState());
        assertBlock(trace(level, 3.2), 3);
    }

    @Test
    void emergingRayDoesNotSelectWaterBelowItsEndpoint() {
        FakeLevel level = waterColumn();
        Vec3 direction = new Vec3(0, .1, 1).normalize();
        BlockHitResult hit = LiquidPlacementRaycast.trace(level, EYES, direction, 3.5,
                CollisionContext.empty(), PLAYER);
        assertEquals(HitResult.Type.MISS, hit.getType());
    }

    private static BlockHitResult trace(FakeLevel level, double range) {
        return LiquidPlacementRaycast.trace(level, EYES, FORWARD, range, CollisionContext.empty(), PLAYER);
    }

    private static void assertBlock(BlockHitResult hit, int z) {
        assertEquals(HitResult.Type.BLOCK, hit.getType());
        assertEquals(new BlockPos(0, 0, z), hit.getBlockPos());
    }

    private static FakeLevel waterColumn() {
        FakeLevel level = new FakeLevel();
        for (int z = 0; z < 6; z++) level.set(z, Blocks.WATER.defaultBlockState());
        return level;
    }

    private static final class FakeLevel implements BlockGetter {
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();

        void set(int z, BlockState state) { blocks.put(new BlockPos(0, 0, z), state); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public int getHeight() { return 384; }
        @Override public int getMinY() { return -64; }
    }
}
