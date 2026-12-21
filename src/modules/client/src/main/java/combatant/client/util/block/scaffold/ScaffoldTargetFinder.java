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
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.data.Rotation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiPredicate;

public enum ScaffoldTargetFinder {
    ;

    public static ScaffoldPlacementTarget findTarget(LocalPlayer player, BlockPos targetPos, ItemStack stack) {
        return findTarget(player, targetPos, stack, List.of(BlockPos.ZERO), null, false, null, null);
    }

    public static ScaffoldPlacementTarget findTarget(
            LocalPlayer player,
            BlockPos targetPos,
            ItemStack stack,
            List<BlockPos> offsets,
            Comparator<BlockPos> comparator,
            boolean considerFacingAwayFaces
    ) {
        return findTarget(player, targetPos, stack, offsets, comparator, considerFacingAwayFaces, null, null);
    }

    public static ScaffoldPlacementTarget findTarget(
            LocalPlayer player,
            BlockPos targetPos,
            ItemStack stack,
            List<BlockPos> offsets,
            Comparator<BlockPos> comparator,
            boolean considerFacingAwayFaces,
            ScaffoldFacePositionFactory facePositionFactory
    ) {
        return findTarget(
                player,
                targetPos,
                stack,
                offsets,
                comparator,
                considerFacingAwayFaces,
                facePositionFactory,
                null
        );
    }

    public static ScaffoldPlacementTarget findTarget(
            LocalPlayer player,
            BlockPos targetPos,
            ItemStack stack,
            List<BlockPos> offsets,
            Comparator<BlockPos> comparator,
            boolean considerFacingAwayFaces,
            ScaffoldFacePositionFactory facePositionFactory,
            Vec3 placementEyePos
    ) {
        return findTarget(player, targetPos, stack, offsets, comparator, considerFacingAwayFaces,
                facePositionFactory, placementEyePos, null);
    }

    /**
     * @param faceFilter support faces the caller allows (support position, clicked face); null allows every face
     *                   the facing-away rule leaves
     */
    public static ScaffoldPlacementTarget findTarget(
            LocalPlayer player,
            BlockPos targetPos,
            ItemStack stack,
            List<BlockPos> offsets,
            Comparator<BlockPos> comparator,
            boolean considerFacingAwayFaces,
            ScaffoldFacePositionFactory facePositionFactory,
            Vec3 placementEyePos,
            BiPredicate<BlockPos, Direction> faceFilter
    ) {
        if (player == null || player.level() == null || targetPos == null || stack == null || stack.isEmpty()) return null;
        var level = player.level();
        if (!level.isInWorldBounds(targetPos) || isBlockSolid(level.getBlockState(targetPos), player, targetPos)) {
            return null;
        }

        Rotation baseRotation = RotationManager.INSTANCE.getServerRotation();
        Vec3 eyePos = placementEyePos != null
                ? placementEyePos
                : player.position().add(0.0, player.getEyeHeight(player.getPose()), 0.0);
        boolean preferUpperHalf = ScaffoldBlockItemSelection.shouldPreferUpperHalf(stack);
        InteractionHand hand = stack == player.getOffhandItem() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        List<BlockPos> investigationTargets = buildInvestigationTargets(targetPos, offsets, comparator);

        for (BlockPos placementPos : investigationTargets) {
            if (!level.isInWorldBounds(placementPos)) continue;
            BlockState stateToInvestigate = level.getBlockState(placementPos);
            if (isBlockSolid(stateToInvestigate, player, placementPos)) {
                continue;
            }

            TargetMode targetMode = (stateToInvestigate.isAir() || !stateToInvestigate.getFluidState().isEmpty())
                    ? TargetMode.PLACE_AT_NEIGHBOR
                    : TargetMode.REPLACE_EXISTING_BLOCK;
            ScaffoldPlacementTarget target = findBestTargetPlan(
                    player, hand, stack, placementPos, targetMode, eyePos, baseRotation,
                    considerFacingAwayFaces, faceFilter, preferUpperHalf, facePositionFactory
            );
            if (target != null) return target;
        }

        return null;
    }

    /**
     * Ranks viable support faces by their center rotation. Empty shapes, unusable hit points
     * and vanilla contexts resolving to a different cell cannot suppress another valid face.
     * The predicted eye remains a planning input; reach is checked against the real eye at dispatch.
     */
    private static ScaffoldPlacementTarget findBestTargetPlan(
            LocalPlayer player,
            InteractionHand hand,
            ItemStack stack,
            BlockPos placementPos,
            TargetMode targetMode,
            Vec3 eyePos,
            Rotation baseRotation,
            boolean considerFacingAwayFaces,
            BiPredicate<BlockPos, Direction> faceFilter,
            boolean preferUpperHalf,
            ScaffoldFacePositionFactory facePositionFactory
    ) {
        ScaffoldPlacementTarget bestPlan = null;
        float bestAngle = Float.MAX_VALUE;
        var world = player.level();
        var collisionContext = CollisionContext.of(player);

        for (Direction direction : Direction.values()) {
            BlockPos interactedPos = switch (targetMode) {
                case PLACE_AT_NEIGHBOR -> placementPos.relative(direction.getOpposite());
                case REPLACE_EXISTING_BLOCK -> placementPos;
            };
            if (!world.isInWorldBounds(interactedPos)) continue;
            BlockState supportState = world.getBlockState(interactedPos);
            if (targetMode == TargetMode.PLACE_AT_NEIGHBOR && supportState.canBeReplaced()) continue;

            var supportShape = supportState.getShape(world, interactedPos, CollisionContext.of(player));
            if (supportShape.isEmpty()) continue;
            AABB supportBounds = supportShape.bounds().move(interactedPos);
            Vec3 targetPositionOnBlock = centerOfFace(supportBounds, direction);

            if (!considerFacingAwayFaces
                    && ScaffoldPlacementGeometry.outwardDistance(eyePos, direction, supportBounds) * -1.0 > 0.0) {
                continue;
            }
            if (faceFilter != null && !faceFilter.test(interactedPos, direction)) continue;

            Rotation targetRotation = Rotation.lookingAt(targetPositionOnBlock, eyePos).normalize();
            float angle = baseRotation.angleTo(targetRotation);
            if (!(angle < bestAngle)) continue;

            var shape = supportState.getShape(world, interactedPos, collisionContext);
            if (shape.isEmpty()) continue;
            PointOnFace pointOnFace = findTargetPointOnFace(
                    shape.toAabbs(), interactedPos, direction, preferUpperHalf, facePositionFactory);
            if (pointOnFace == null) continue;

            Vec3 hitVec = pointOnFace.point;
            var hit = new BlockHitResult(hitVec, direction, interactedPos, false);
            if (!ScaffoldPlacementTarget.resolvesPlacementCell(player, hand, stack, hit, placementPos)) continue;

            bestAngle = angle;
            bestPlan = new ScaffoldPlacementTarget(
                    interactedPos.immutable(), placementPos.immutable(), direction, hitVec,
                    pointOnFace.face.minY(), Rotation.lookingAt(hitVec, eyePos).normalize());
        }

        return bestPlan;
    }

    private static PointOnFace findTargetPointOnFace(
            List<AABB> boxes,
            BlockPos interactedPos,
            Direction direction,
            boolean preferUpperHalf,
            ScaffoldFacePositionFactory facePositionFactory
    ) {
        PointOnFace best = null;
        double bestDirectionalDistance = Double.NEGATIVE_INFINITY;
        double bestY = Double.NEGATIVE_INFINITY;

        for (AABB box : boxes) {
            ScaffoldFacePositionFactory.Face face = ScaffoldFacePositionFactory.Face.fromBox(box.move(
                    interactedPos.getX(),
                    interactedPos.getY(),
                    interactedPos.getZ()
            ), direction);

            ScaffoldFacePositionFactory.Face searchFace = face;
            if (preferUpperHalf && face.maxY() - interactedPos.getY() >= 0.9) {
                ScaffoldFacePositionFactory.Face truncated = face.truncateMinY(interactedPos.getY() + 0.6);
                if (truncated != null) {
                    searchFace = truncated;
                }
            }

            Vec3 point = facePositionFactory != null
                    ? facePositionFactory.producePoint(searchFace)
                    : searchFace.center();
            if (point == null) continue;

            double directionalDistance = directionalSupportDistance(point, direction, interactedPos);
            if (directionalDistance > bestDirectionalDistance
                    || (Math.abs(directionalDistance - bestDirectionalDistance) < 1.0E-7 && point.y > bestY)) {
                bestDirectionalDistance = directionalDistance;
                bestY = point.y;
                best = new PointOnFace(face, point);
            }
        }

        return best;
    }

    private static List<BlockPos> buildInvestigationTargets(BlockPos targetPos, List<BlockPos> offsets, Comparator<BlockPos> comparator) {
        List<BlockPos> candidates = new ArrayList<>();
        if (offsets == null || offsets.isEmpty()) {
            candidates.add(targetPos);
        } else {
            for (BlockPos offset : offsets) {
                candidates.add(targetPos.offset(offset));
            }
        }

        if (comparator != null) {
            candidates.sort((a, b) -> comparator.compare(b, a));
        }
        return candidates;
    }

    private static boolean isBlockSolid(BlockState state, LocalPlayer player, BlockPos pos) {
        return state != null
                && player != null
                && player.level() != null
                && state.isFaceSturdy(player.level(), pos, Direction.UP, SupportType.CENTER);
    }

    private static boolean canBeReplacedWith(
            LocalPlayer player,
            BlockPos pos,
            ItemStack stack,
            BlockState state
    ) {
        if (player == null || stack == null || state == null) {
            return false;
        }

        BlockPlaceContext context = new BlockPlaceContext(
                player.level(),
                player,
                InteractionHand.MAIN_HAND,
                stack,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)
        );
        return state.canBeReplaced(context);
    }

    private static Vec3 centerOfFace(AABB bounds, Direction side) {
        double cx = (bounds.minX + bounds.maxX) * 0.5;
        double cy = (bounds.minY + bounds.maxY) * 0.5;
        double cz = (bounds.minZ + bounds.maxZ) * 0.5;
        if (side == Direction.DOWN) return new Vec3(cx, bounds.minY, cz);
        if (side == Direction.UP) return new Vec3(cx, bounds.maxY, cz);
        if (side == Direction.NORTH) return new Vec3(cx, cy, bounds.minZ);
        if (side == Direction.SOUTH) return new Vec3(cx, cy, bounds.maxZ);
        if (side == Direction.WEST) return new Vec3(bounds.minX, cy, cz);
        return new Vec3(bounds.maxX, cy, cz);
    }

    private static double directionalSupportDistance(Vec3 point, Direction direction) {
        return directionalSupportDistance(point, direction, BlockPos.ZERO);
    }

    private static double directionalSupportDistance(Vec3 point, Direction direction, BlockPos origin) {
        Vec3 centered = point.subtract(origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5);
        Vec3 directionVector = new Vec3(direction.getStepX(), direction.getStepY(), direction.getStepZ());
        Vec3 projected = new Vec3(
                centered.x * directionVector.x,
                centered.y * directionVector.y,
                centered.z * directionVector.z
        );
        return projected.lengthSqr();
    }

    private enum TargetMode {
        PLACE_AT_NEIGHBOR,
        REPLACE_EXISTING_BLOCK
    }

    private record PointOnFace(ScaffoldFacePositionFactory.Face face, Vec3 point) {
    }

}
