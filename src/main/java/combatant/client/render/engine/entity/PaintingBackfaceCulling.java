/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.function.Function;

/**
 * Conservative per-cell wall occlusion test for painting back faces. A cell's back face is
 * hidden only when the block directly behind it occludes and exposes a full-block face toward
 * the painting. Unknown or vertical orientations fail open. Geometry adapted from MoreCulling
 * (GPL-3.0-only).
 */
public final class PaintingBackfaceCulling {
    private PaintingBackfaceCulling() {
    }

    public static boolean shouldHideBack(BlockState behindState, Direction facing) {
        if (behindState == null || facing == null || facing.getAxis().isVertical()) return false;
        if (!behindState.canOcclude()) return false;
        return behindState.getFaceOcclusionShape(facing) == Shapes.block();
    }

    @FunctionalInterface
    public interface StateSampler {
        net.minecraft.world.level.block.state.BlockState stateAt(int x, int y, int z);
    }

    public static boolean[] computeHiddenBackFaces(Direction facing, double entityX, double entityY, double entityZ,
                                                   int blockX, int blockZ, int width, int height,
                                                   Function<BlockPos, BlockState> stateAt) {
        if (stateAt == null) return new boolean[0];
        return computeHiddenBackFaces(facing, entityX, entityY, entityZ, blockX, blockZ,
                width, height, (x, y, z) -> stateAt.apply(new BlockPos(x, y, z)), null);
    }

    /**
     * Writes the per-cell wall mask into {@code destination} when it already has the exact
     * size, avoiding a new array per extraction frame. The sampler may receive primitive
     * coordinates and can reuse its own mutable cursor.
     */
    public static boolean[] computeHiddenBackFaces(Direction facing, double entityX, double entityY, double entityZ,
                                                   int blockX, int blockZ, int width, int height,
                                                   StateSampler stateAt, boolean[] destination) {
        if (facing == null || facing.getAxis().isVertical() || width <= 0 || height <= 0 || stateAt == null) {
            return new boolean[0];
        }
        int cellCount = width * height;
        boolean[] hidden = destination != null && destination.length == cellCount
                ? destination : new boolean[cellCount];
        float halfW = -width / 2.0f;
        float halfH = -height / 2.0f;
        for (int y = 0; y < height; y++) {
            int cellY = Mth.floor(entityY + (y + halfH + 0.5f));
            for (int x = 0; x < width; x++) {
                float cx = x + halfW + 0.5f;
                int cellX = blockX;
                int cellZ = blockZ;
                switch (facing) {
                    case NORTH -> cellX = Mth.floor(entityX + cx);
                    case WEST -> cellZ = Mth.floor(entityZ - cx);
                    case SOUTH -> cellX = Mth.floor(entityX - cx);
                    case EAST -> cellZ = Mth.floor(entityZ + cx);
                    default -> {
                        return new boolean[0];
                    }
                }
                Direction opposite = facing.getOpposite();
                hidden[x + y * width] = shouldHideBack(
                        stateAt.stateAt(cellX + opposite.getStepX(),
                                cellY + opposite.getStepY(),
                                cellZ + opposite.getStepZ()),
                        facing);
            }
        }
        return hidden;
    }

    public static boolean hasHidden(boolean[] hidden) {
        if (hidden == null) return false;
        for (boolean value : hidden) {
            if (value) return true;
        }
        return false;
    }
}
