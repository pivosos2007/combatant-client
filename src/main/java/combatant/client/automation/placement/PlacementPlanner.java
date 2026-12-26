/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.automation.placement;

import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.block.scaffold.ScaffoldPlacementTarget;
import combatant.client.util.block.scaffold.ScaffoldTargetFinder;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Chooses which queued cells can be placed now and on which support face. Reads the world but
 * keeps no state: the caller owns the inaccessible set, which this class only adds to.
 */
public final class PlacementPlanner {

    private static final List<BlockPos> NO_OFFSETS = List.of(BlockPos.ZERO);

    private PlacementPlanner() {
    }

    /**
     * Plans up to {@code max} targets in queue order.
     *
     * @param inaccessible cells to skip; occupied cells are added to it
     */
    public static List<PlacementTarget> plan(LocalPlayer player,
                                             Iterable<BlockPos> queue,
                                             Set<BlockPos> inaccessible,
                                             PlacementSlot slot,
                                             PlacementConstraints constraints,
                                             int max, Predicate<BlockPos> allowed) {
        List<PlacementTarget> targets = new ArrayList<>(Math.max(1, max));
        if (player == null || slot == null || slot.stack().isEmpty()) return targets;
        for (BlockPos pos : queue) {
            if (targets.size() >= max) break;
            if (inaccessible != null && inaccessible.contains(pos) || allowed != null && !allowed.test(pos)) continue;
            PlacementTarget target = planOne(player, pos, slot, constraints, inaccessible, allowed);
            if (target != null) targets.add(target);
        }
        return targets;
    }

    /** The target for one cell, or null when it is blocked, unreachable or has no support. */
    public static PlacementTarget planOne(LocalPlayer player,
                                          BlockPos pos,
                                          PlacementSlot slot,
                                          PlacementConstraints constraints,
                                          Set<BlockPos> inaccessible) {
        if (inaccessible != null && inaccessible.contains(pos)) return null;
        return planOne(player, pos, slot, constraints, inaccessible, null);
    }

    private static PlacementTarget planOne(LocalPlayer player, BlockPos pos, PlacementSlot slot,
                                            PlacementConstraints constraints, Set<BlockPos> inaccessible,
                                            Predicate<BlockPos> allowed) {
        if (isBlocked(player, pos, constraints.ignoreEntityCollision())) {
            if (inaccessible != null) inaccessible.add(pos);
            return null;
        }
        ScaffoldPlacementTarget support = findSupport(player, pos, slot.stack(), constraints);
        if (support == null) return null;
        BlockPos cell = pos.immutable();
        return new PlacementTarget(cell, support, slot, false,
                allowed == null ? null : (p, rotation, hit) -> allowed.test(cell));
    }

    /**
     * A fresh, reachable support for a cell that is still free; null when none exists now.
     * Unlike {@link #planOne} this never judges the cell itself.
     */
    public static ScaffoldPlacementTarget findSupport(LocalPlayer player,
                                                      BlockPos pos,
                                                      ItemStack stack,
                                                      PlacementConstraints constraints) {
        if (player == null || player.level() == null || pos == null || stack == null || stack.isEmpty() || constraints == null) {
            return null;
        }
        Vec3 eyes = player.getEyePosition();
        boolean strict = constraints.strict();

        // Pass 1: Try all visible, unobstructed faces first (always preferred, strict or non-strict).
        int rejectedFaces = 0;
        while (true) {
            int excluded = rejectedFaces;
            ScaffoldPlacementTarget support = ScaffoldTargetFinder.findTarget(
                    player, pos, stack, NO_OFFSETS, null, false, null, null,
                    (block, face) -> (excluded & (1 << face.ordinal())) == 0
                            && usableCell(player, block)
                            && (strict
                                    ? FaceVisibility.isVisible(player, block, face)
                                    : FaceVisibility.isVisibleFrom(eyes, block, face)));
            if (support == null) break;
            if (PlacementExecutor.validateSupportForPlanning(player, support, constraints, false)) {
                return support;
            }
            rejectedFaces |= 1 << support.getDirection().ordinal();
        }

        // Pass 2: In non-strict mode with wallRange > 0, fall back to through-wall faces within wallRange.
        if (!strict && constraints.wallRange() > 0.0) {
            for (boolean considerAway : new boolean[]{false, true}) {
                int wallRejected = 0;
                while (true) {
                    int excluded = wallRejected;
                    ScaffoldPlacementTarget support = ScaffoldTargetFinder.findTarget(
                            player, pos, stack, NO_OFFSETS, null, considerAway, null, null,
                            (block, face) -> (excluded & (1 << face.ordinal())) == 0
                                    && usableCell(player, block));
                    if (support == null) break;
                    if (PlacementExecutor.validateSupportForPlanning(player, support, constraints, true)) {
                        return support;
                    }
                    wallRejected |= 1 << support.getDirection().ordinal();
                }
            }
        }
        return null;
    }

    /** Whether an already chosen support remains valid for {@code pos} without flipping faces mid-rotation. */
    public static boolean isSupportValid(LocalPlayer player,
                                         BlockPos pos,
                                         ScaffoldPlacementTarget support,
                                         ItemStack stack,
                                         PlacementConstraints constraints) {
        InteractionHand hand = player != null && stack == player.getOffhandItem()
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        return isSupportValid(player, pos, support, stack, hand, constraints);
    }

    /** Whether an already chosen support remains valid for {@code pos} using the specified {@code hand}. */
    public static boolean isSupportValid(LocalPlayer player,
                                         BlockPos pos,
                                         ScaffoldPlacementTarget support,
                                         ItemStack stack,
                                         InteractionHand hand,
                                         PlacementConstraints constraints) {
        if (player == null || player.level() == null || pos == null || support == null
                || stack == null || stack.isEmpty() || hand == null || constraints == null) {
            return false;
        }
        if (!pos.equals(support.getPlacedBlockPos())) return false;
        BlockPos interacted = support.getInteractedBlockPos();
        if (!usableCell(player, interacted) || player.level().getBlockState(interacted).canBeReplaced()) {
            return false;
        }
        if (!support.canPlaceAt(player, hand, stack, support.toHitResult()) && constraints.strict()) {
            return false;
        }
        boolean allowWall = !constraints.strict() && constraints.wallRange() > 0.0;
        return PlacementExecutor.validateSupportForPlanning(player, support, constraints, allowWall);
    }

    static boolean usableCell(LocalPlayer player, BlockPos pos) {
        var level = player.level();
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    /** Occupied by a block that does not yield, or (unless ignored) by a pickable entity. */
    public static boolean isBlocked(LocalPlayer player, BlockPos pos, boolean ignoreEntityCollision) {
        if (!usableCell(player, pos) || !player.level().getBlockState(pos).canBeReplaced()) return true;
        if (ignoreEntityCollision) return false;
        AABB cell = new AABB(pos);
        return player.getBoundingBox().intersects(cell) || !player.level().getEntities(player, cell,
                entity -> !entity.isRemoved() && !entity.isSpectator() && entity.isPickable()).isEmpty();
    }

    /** Whether clicking this block opens or toggles it instead of placing against it. */
    public static boolean needsSneak(LocalPlayer player, ScaffoldPlacementTarget support) {
        return isInteractable(player.level().getBlockState(support.getInteractedBlockPos()));
    }

    public static boolean isInteractable(BlockState state) {
        if (state == null) return false;
        Block block = state.getBlock();
        return block instanceof BedBlock
                || block instanceof ButtonBlock
                || block instanceof LeverBlock
                || block instanceof DoorBlock
                || block instanceof TrapDoorBlock
                || block instanceof FenceGateBlock
                || block instanceof ChestBlock
                || block instanceof BarrelBlock
                || block instanceof EnderChestBlock
                || block instanceof RespawnAnchorBlock
                || block instanceof CraftingTableBlock
                || block instanceof AbstractFurnaceBlock
                || block instanceof BrewingStandBlock
                || block instanceof EnchantingTableBlock
                || block instanceof AnvilBlock
                || block instanceof LoomBlock
                || block instanceof CartographyTableBlock
                || block instanceof SmithingTableBlock
                || block instanceof StonecutterBlock
                || block instanceof GrindstoneBlock
                || block instanceof BeaconBlock
                || block instanceof NoteBlock;
    }
}
