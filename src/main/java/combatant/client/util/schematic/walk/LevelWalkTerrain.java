/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic.walk;

import combatant.client.util.world.observation.ClientWorldView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The client world as a {@link WalkTerrain}: classifies block states into walk cells and fills a
 * {@link TerrainCache} a whole chunk section at a time straight from the section palette.
 *
 * <p>Reads {@code Minecraft.getInstance().level} at call time, so one instance survives world changes (clear the
 * cache that wraps it when the level changes). Client thread only.</p>
 */
public final class LevelWalkTerrain implements TerrainCache.SectionSource {

    /** Detached capture sentinel, not a WalkTerrain classification. */
    public static final byte DETACHED_UNSUPPORTED = -1;

    /** Reused scratch only within a single bulk classification; tags may change between calls. */
    private final Map<BlockState, Byte> stateClasses = new IdentityHashMap<>();
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    @Override
    public byte cell(int x, int y, int z) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return WalkTerrain.UNKNOWN;
        probe.set(x, y, z);
        return classify(level, probe);
    }

    @Override
    public void fillSection(int sectionX, int sectionY, int sectionZ, byte[] out) {
        fillSection(sectionX, sectionY, sectionZ, out, false);
    }

    /** Owner-thread capture; false means the array must not be published to a detached search. */
    public boolean fillDetachedSection(int sectionX, int sectionY, int sectionZ, byte[] out) {
        return fillSection(sectionX, sectionY, sectionZ, out, true);
    }

    private boolean fillSection(int sectionX, int sectionY, int sectionZ, byte[] out, boolean detached) {
        if (out.length != 4096) throw new IllegalArgumentException("Expected one walk section");
        ClientLevel level = Minecraft.getInstance().level;
        int baseY = sectionY << 4;
        if (level == null || baseY >= level.getMaxY() || baseY + 15 < level.getMinY()) {
            Arrays.fill(out, WalkTerrain.UNKNOWN);
            return true;
        }
        if (detached && level.isDebug()) return false;
        var view = ClientWorldView.of(level);
        var blocks = view.blocks();
        if (baseY >= level.getMinY() && baseY + 15 < level.getMaxY()
                && blocks.isAirSection(sectionX, sectionY, sectionZ)) {
            Arrays.fill(out, WalkTerrain.OPEN);
            return true;
        }
        Arrays.fill(out, WalkTerrain.UNKNOWN);
        stateClasses.clear();
        try {
            blocks.visitSection(SectionPos.asLong(sectionX, sectionY, sectionZ), state -> true, (x, y, z, state) -> {
                int index = (y & 15) << 8 | (z & 15) << 4 | (x & 15);
                if (detached && state.getBlock().hasDynamicShape()) {
                    out[index] = DETACHED_UNSUPPORTED;
                } else {
                    at.set(x, y, z);
                    out[index] = classifyCached(view, level, at, state);
                }
                return true;
            });
        } finally {
            stateClasses.clear();
        }
        return true;
    }

    private byte classifyCached(ClientWorldView view, ClientLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock().hasDynamicShape()) return classifyDynamic(view, level, pos, state);
        Byte known = stateClasses.get(state);
        if (known != null) return known;
        byte value = classify(level, pos, state);
        stateClasses.put(state, value);
        return value;
    }

    /** The walk cell class of the block at pos; unloaded and out-of-world positions are UNKNOWN. */
    public static byte classify(ClientLevel level, BlockPos pos) {
        if (pos.getY() < level.getMinY() || pos.getY() >= level.getMaxY()) return WalkTerrain.UNKNOWN;
        var view = ClientWorldView.of(level);
        if (!view.isBlockKnown(pos)) return WalkTerrain.UNKNOWN;
        var state = level.getBlockState(pos);
        return state.getBlock().hasDynamicShape() ? classifyDynamic(view, level, pos, state) : classify(level, pos, state);
    }

    private static byte classifyDynamic(ClientWorldView view, ClientLevel level, BlockPos pos, BlockState state) {
        // Dynamic shapes may depend on immediate neighbors. Do not classify using a placeholder
        // for an unloaded neighboring chunk. This remains a coarse navigation classification.
        for (int x = (pos.getX() - 1) >> 4; x <= (pos.getX() + 1) >> 4; x++) {
            for (int z = (pos.getZ() - 1) >> 4; z <= (pos.getZ() + 1) >> 4; z++) {
                if (!view.isChunkLoaded(x, z)) return WalkTerrain.UNKNOWN;
            }
        }
        return classify(level, pos, state);
    }

    private static byte classify(ClientLevel level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (isDangerous(block)) return WalkTerrain.DANGER;
        FluidState fluid = state.getFluidState();
        boolean water = !fluid.isEmpty();
        if (water && !fluid.is(FluidTags.WATER)) return WalkTerrain.DANGER;
        if (block == Blocks.COBWEB) return WalkTerrain.WEB;
        if (state.is(BlockTags.CLIMBABLE)) return WalkTerrain.CLIMB;
        if (block instanceof DoorBlock) return state.getValue(DoorBlock.OPEN) ? WalkTerrain.OPEN : WalkTerrain.SOLID;
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) return water ? WalkTerrain.WATER : WalkTerrain.OPEN;
        double top = shape.max(Direction.Axis.Y);
        if (top > 1.0) return WalkTerrain.UNKNOWN;
        if (top < 0.2) return water ? WalkTerrain.WATER : WalkTerrain.OPEN;
        // The feet cell is floor(y + 0.5): floors under half a block keep the feet in this cell, the rest lift
        // them into the cell above.
        if (top < 0.5 - 1.0e-6) return WalkTerrain.RAISED;
        if (top <= 0.5 + 1.0e-6) return WalkTerrain.STEP;
        if (block.getSpeedFactor() < 1.0f) return WalkTerrain.SLOW;
        if (block.getFriction() > 0.6f) return WalkTerrain.ICE;
        return WalkTerrain.SOLID;
    }

    private static boolean isDangerous(Block block) {
        return block instanceof BaseFireBlock
                || block == Blocks.MAGMA_BLOCK
                || block == Blocks.CACTUS
                || block == Blocks.CAMPFIRE
                || block == Blocks.SOUL_CAMPFIRE
                || block == Blocks.SWEET_BERRY_BUSH
                || block == Blocks.POWDER_SNOW
                || block == Blocks.WITHER_ROSE
                || block == Blocks.POINTED_DRIPSTONE;
    }
}
