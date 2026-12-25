/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.block.scaffold;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import combatant.client.util.aiming.data.Rotation;

public final class ScaffoldPlacementTarget {

    private final BlockPos interactedBlockPos;
    private final BlockPos placedBlockPos;
    private final Direction direction;
    private final Vec3 hitVec;
    private final double minPlacementY;
    private final Rotation rotation;

    public ScaffoldPlacementTarget(
            BlockPos interactedBlockPos,
            BlockPos placedBlockPos,
            Direction direction,
            Vec3 hitVec,
            double minPlacementY,
            Rotation rotation
    ) {
        this.interactedBlockPos = interactedBlockPos;
        this.placedBlockPos = placedBlockPos;
        this.direction = direction;
        this.hitVec = hitVec;
        this.minPlacementY = minPlacementY;
        this.rotation = rotation;
    }

    public BlockPos getInteractedBlockPos() {
        return interactedBlockPos;
    }

    public BlockPos getPlacedBlockPos() {
        return placedBlockPos;
    }

    public Direction getDirection() {
        return direction;
    }

    public Vec3 getHitVec() {
        return hitVec;
    }

    public Rotation getRotation() {
        return rotation;
    }

    public ScaffoldPlacementTarget withRotation(Rotation newRotation) {
        return new ScaffoldPlacementTarget(
                interactedBlockPos,
                placedBlockPos,
                direction,
                hitVec,
                minPlacementY,
                newRotation
        );
    }

    public ScaffoldPlacementTarget withAim(Vec3 newHitVec, Rotation newRotation) {
        return new ScaffoldPlacementTarget(
                interactedBlockPos,
                placedBlockPos,
                direction,
                newHitVec,
                minPlacementY,
                newRotation
        );
    }

    public BlockHitResult toHitResult() {
        return new BlockHitResult(hitVec, direction, interactedBlockPos, false);
    }

    /**
     * Matches the clicked cell, face and minimum face height, not the resulting placement cell.
     * A non-finite hit or a miss cannot identify a valid interaction.
     * @param hitResult observed or synthesized hit, possibly null
     * @return whether the hit satisfies the target's geometric identity
     */
    public boolean matches(BlockHitResult hitResult) {
        if (hitResult == null || hitResult.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                || !interactedBlockPos.equals(hitResult.getBlockPos()) || direction != hitResult.getDirection()) {
            return false;
        }
        Vec3 point = hitResult.getLocation();
        return isFinite(point) && point.y >= minPlacementY;
    }

    /**
     * Rechecks this target against the live level, current item and actual hit immediately before dispatch.
     * Vanilla may replace the clicked block itself or choose its neighbor depending on the item and hit.
     * This is a local placement-context check, not a collision, raycast or server-acceptance guarantee.
     * @param player current local player
     * @param hand execution hand
     * @param stack current stack in that hand
     * @param hitResult hit to be dispatched
     * @return whether the current hit is in range and vanilla resolves it to the intended, replaceable cell
     */
    public boolean canPlaceAt(LocalPlayer player, InteractionHand hand, ItemStack stack, BlockHitResult hitResult) {
        if (player == null || hand == null || stack == null || stack.isEmpty() || !matches(hitResult)) return false;
        var level = player.level();
        if (level == null || !level.isInWorldBounds(interactedBlockPos) || !level.isInWorldBounds(placedBlockPos)) {
            return false;
        }
        double range = player.blockInteractionRange();
        if (!Double.isFinite(range) || range < 0.0
                || !(player.getEyePosition().distanceToSqr(hitResult.getLocation()) <= range * range)) {
            return false;
        }
        if (level.getBlockState(interactedBlockPos).getShape(level, interactedBlockPos, CollisionContext.of(player)).isEmpty()) {
            return false;
        }
        return resolvesPlacementCell(player, hand, stack, hitResult, placedBlockPos);
    }

    /** Checks vanilla's replacement/neighbor decision without imposing the current-eye reach limit. */
    static boolean resolvesPlacementCell(LocalPlayer player, InteractionHand hand, ItemStack stack,
                                         BlockHitResult hitResult, BlockPos expectedCell) {
        var level = player.level();
        if (!isFinite(hitResult.getLocation()) || !level.isInWorldBounds(hitResult.getBlockPos())
                || !level.isInWorldBounds(expectedCell)) return false;
        BlockPlaceContext context = new BlockPlaceContext(player, hand, stack, hitResult);
        return expectedCell.equals(context.getClickedPos()) && context.canPlace();
    }

    private static boolean isFinite(Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }
}
