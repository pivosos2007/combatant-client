/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autobed;

import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Bed-specific local block validation and click geometry. No method confirms server placement. */
public final class AutoBedInteractionUtil {
    private AutoBedInteractionUtil() {
    }

    /** Returns the vanilla detonation origin, independent of which half is clicked. */
    public static Vec3 bedExplosionVec(BlockPos headPos) {
        return Vec3.atCenterOf(headPos);
    }

    public static Vec3 bedPairCenter(BlockPos footPos, BlockPos headPos) {
        return Vec3.atCenterOf(footPos).add(Vec3.atCenterOf(headPos)).scale(0.5);
    }

    public static boolean isBedBlock(BlockState state) {
        return state != null && state.is(BlockTags.BEDS) && state.getBlock() instanceof BedBlock
                && state.hasProperty(BedBlock.PART) && state.hasProperty(HorizontalDirectionalBlock.FACING);
    }

    /** A locally validated ordered pair, not evidence of its placement provenance. */
    public record BedPair(BlockPos footPos, BlockPos headPos, Direction facing) {
    }

    /** Checks world bounds, border and loaded chunk before reading a block state. */
    static boolean usableCell(Level level, BlockPos pos) {
        return level != null && pos != null && level.isInWorldBounds(pos)
                && level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    /**
     * Resolves either half to a complete same-block, opposite-part, identically
     * facing pair. A partial chunk observation or inconsistent pair grants no
     * detonation permission.
     * @param level current local world
     * @param pos either bed half
     * @return the ordered pair, or null if either half cannot be validated
     */
    public static BedPair resolveBedPair(Level level, BlockPos pos) {
        if (!usableCell(level, pos)) return null;
        BlockState state = level.getBlockState(pos);
        if (!isBedBlock(state)) return null;
        Direction facing = bedFacing(state);
        BedPart part = bedPart(state);
        if (facing == null || !facing.getAxis().isHorizontal() || part == null) return null;
        BlockPos foot = part == BedPart.FOOT ? pos.immutable() : pos.relative(facing.getOpposite());
        BlockPos head = foot.relative(facing);
        BlockPos other = part == BedPart.FOOT ? head : foot;
        if (!usableCell(level, other)) return null;
        BlockState otherState = level.getBlockState(other);
        if (!isBedBlock(otherState) || otherState.getBlock() != state.getBlock()
                || bedFacing(otherState) != facing
                || bedPart(otherState) != (part == BedPart.FOOT ? BedPart.HEAD : BedPart.FOOT)) return null;
        return new BedPair(foot, head, facing);
    }

    /** Tests a finite hit addressed to the specified unit cell. */
    static boolean validHit(BlockHitResult hit, BlockPos pos) {
        if (hit == null || pos == null || hit.getType() != HitResult.Type.BLOCK
                || hit.isWorldBorderHit() || hit.getDirection() == null || !pos.equals(hit.getBlockPos())) return false;
        Vec3 point = hit.getLocation();
        if (!finite(point)) return false;
        double epsilon = 1.0e-6;
        return point.x >= pos.getX() - epsilon && point.x <= pos.getX() + 1.0 + epsilon
                && point.y >= pos.getY() - epsilon && point.y <= pos.getY() + 1.0 + epsilon
                && point.z >= pos.getZ() - epsilon && point.z <= pos.getZ() + 1.0 + epsilon;
    }

    static boolean finite(Vec3 point) {
        return point != null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }

    /** A placement click must address a loaded support with its face pointing to the foot. */
    static boolean validPlaceHit(Level level, BlockHitResult hit, BlockPos foot) {
        return hit != null && validHit(hit, hit.getBlockPos())
                && isSolidSupport(level, hit.getBlockPos())
                && hit.getBlockPos().relative(hit.getDirection()).equals(foot);
    }

    /**
     * Rechecks the actual selected bed item and local vanilla placement context.
     * The server-facing direction is supplied separately because silent rotation
     * need not change the local player's camera direction.
     * @param player current local player
     * @param hand selected bed hand
     * @param hit previously evaluated placement hit
     * @param foot ordered foot position
     * @param head ordered head position
     * @param facing planned bed direction
     * @param serverFacing direction derived from the tracked server rotation
     * @return whether the selected item, hit and pair still satisfy this local placement contract
     */
    public static boolean validPlacementContext(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                                BlockPos foot, BlockPos head, Direction facing,
                                                Direction serverFacing) {
        if (player == null || hand == null || facing == null || !facing.getAxis().isHorizontal()
                || facing != serverFacing || !canPlaceBedAt(player.level(), foot, head)
                || !foot.relative(facing).equals(head) || !validPlaceHit(player.level(), hit, foot)) return false;
        ItemStack stack = player.getItemInHand(hand);
        if (!isBed(stack)) return false;
        BlockPlaceContext placement = new BlockPlaceContext(player, hand, stack, hit);
        return foot.equals(placement.getClickedPos()) && placement.canPlace()
                && player.level().getBlockState(head).canBeReplaced(placement);
    }

    public static boolean canPlaceBedAt(Level level, BlockPos footPos, BlockPos headPos) {
        if (!usableCell(level, footPos) || !usableCell(level, headPos)) return false;
        if (!level.getBlockState(footPos).canBeReplaced()) return false;
        if (!level.getBlockState(headPos).canBeReplaced()) return false;
        // Vanilla BedBlock placement only requires the second half to be replaceable/border-valid.
        // The actual clicked support only has to resolve BlockPlaceContext#getClickedPos() to the foot block.
        return hasPlaceSupport(level, footPos);
    }

    public static boolean hasBedSupport(Level level, BlockPos pos) {
        return hasPlaceSupport(level, pos);
    }

    public static boolean hasPlaceSupport(Level level, BlockPos placePos) {
        if (level == null || placePos == null) return false;
        for (Direction face : Direction.values()) {
            BlockPos support = placePos.relative(face.getOpposite());
            if (isSolidSupport(level, support)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSolidSupport(Level level, BlockPos support) {
        if (!usableCell(level, support)) return false;
        BlockState state = level.getBlockState(support);
        return !state.isAir() && !state.canBeReplaced() && !state.getCollisionShape(level, support).isEmpty();
    }

    public static BlockPos resolveOtherPart(BlockState state, BlockPos pos) {
        if (state == null || pos == null || !isBedBlock(state)) return null;
        Direction facing = bedFacing(state);
        if (facing == null) return null;
        BedPart part = bedPart(state);
        if (part == null) return null;
        if (part == BedPart.HEAD) {
            return pos.relative(facing.getOpposite());
        }
        return pos.relative(facing);
    }

    public static BlockPos resolveFootPos(BlockState state, BlockPos pos) {
        if (state == null || pos == null || !isBedBlock(state)) return null;
        Direction facing = bedFacing(state);
        if (facing == null) return null;
        BedPart part = bedPart(state);
        return part == null ? null : part == BedPart.HEAD ? pos.relative(facing.getOpposite()) : pos;
    }

    public static BlockPos resolveHeadPos(BlockState state, BlockPos pos) {
        if (state == null || pos == null || !isBedBlock(state)) return null;
        Direction facing = bedFacing(state);
        if (facing == null) return null;
        BedPart part = bedPart(state);
        return part == null ? null : part == BedPart.HEAD ? pos : pos.relative(facing);
    }

    public static Direction bedFacing(BlockState state) {
        return state != null && state.hasProperty(HorizontalDirectionalBlock.FACING)
                ? state.getValue(HorizontalDirectionalBlock.FACING) : null;
    }

    public static BedPart bedPart(BlockState state) {
        return state != null && state.hasProperty(BedBlock.PART) ? state.getValue(BedBlock.PART) : null;
    }

    public static BlockHitResult getBedInteractResult(Level level,
                                                      LocalPlayer player,
                                                      BlockPos pos,
                                                      AutoBedPlacementMode mode,
                                                      float range,
                                                      float wallRange) {
        if (!usableCell(level, pos) || player == null || player.level() != level || mode == null
                || !Float.isFinite(range) || range < 0 || !Float.isFinite(wallRange) || wallRange < 0) return null;
        if (mode == AutoBedPlacementMode.STRICT) {
            return getStrictBlockInteract(level, player, pos, range, wallRange);
        }
        if (mode == AutoBedPlacementMode.LEGIT) {
            return getLegitBlockInteract(level, player, pos, range, wallRange);
        }
        return getDefaultBlockInteract(level, player, pos, range, wallRange);
    }

    public static BlockHitResult getPlaceSupportInteract(Level level,
                                                         LocalPlayer player,
                                                         BlockPos footPos,
                                                         BlockPos headPos,
                                                         AutoBedPlacementMode mode,
                                                         float range,
                                                         float wallRange) {
        if (!usableCell(level, footPos) || !usableCell(level, headPos) || player == null
                || player.level() != level || mode == null || !Float.isFinite(range) || range < 0
                || !Float.isFinite(wallRange) || wallRange < 0) return null;

        // BedItem derives the bed FOOT from BlockPlaceContext#getClickedPos().
        // Clicking any solid neighbour face that points into footPos is valid, so beds can be placed from
        // a single side/top support block. The head half only has to be replaceable and unobstructed.
        return getBestFootPlacementInteract(level, player, footPos, mode, range, wallRange);
    }

    private static BlockHitResult getBestFootPlacementInteract(Level level,
                                                               LocalPlayer player,
                                                               BlockPos placePos,
                                                               AutoBedPlacementMode mode,
                                                               float range,
                                                               float wallRange) {
        Vec3 eyes = player.getEyePosition();
        double bestDistance = Double.MAX_VALUE;
        BlockHitResult best = null;
        for (Direction face : Direction.values()) {
            BlockPos support = placePos.relative(face.getOpposite());
            if (!isSolidSupport(level, support)) continue;
            BlockHitResult hit = mode == AutoBedPlacementMode.LEGIT
                    ? getBestSupportFacePoint(level, player, support, face, range, wallRange)
                    : getSupportFaceCenter(level, player, support, face, range, wallRange);
            if (hit == null) continue;
            double distanceSq = eyes.distanceToSqr(hit.getLocation());
            if (distanceSq < bestDistance) {
                bestDistance = distanceSq;
                best = hit;
            }
        }
        return best;
    }

    public static float yawForFacing(Direction facing) {
        if (facing == null) return 0.0f;
        return switch (facing) {
            case SOUTH -> 0.0f;
            case WEST -> 90.0f;
            case NORTH -> 180.0f;
            case EAST -> -90.0f;
            default -> 0.0f;
        };
    }

    public static BlockHitResult getDefaultBlockInteract(Level level,
                                                         LocalPlayer player,
                                                         BlockPos pos,
                                                         float range,
                                                         float wallRange) {
        if (level == null || player == null || pos == null) return null;
        // The face centre of the face the server-known eyes and the current eyes both look at.
        Direction side = FaceVisibility.bestFace(player, pos);
        if (side == null) return null;
        return getSupportFaceCenter(level, player, pos, side, range, wallRange);
    }

    public static BlockHitResult getStrictBlockInteract(Level level,
                                                        LocalPlayer player,
                                                        BlockPos pos,
                                                        float range,
                                                        float wallRange) {
        if (level == null || player == null || pos == null) return null;

        Vec3 eyes = player.getEyePosition();
        double bestDistance = Double.MAX_VALUE;
        BlockHitResult best = null;
        for (Direction direction : Direction.values()) {
            BlockHitResult candidate = getSupportFaceCenter(level, player, pos, direction, range, wallRange);
            if (candidate == null) continue;
            double distanceSq = eyes.distanceToSqr(candidate.getLocation());
            if (distanceSq < bestDistance) {
                bestDistance = distanceSq;
                best = candidate;
            }
        }
        return best;
    }

    public static BlockHitResult getLegitBlockInteract(Level level,
                                                       LocalPlayer player,
                                                       BlockPos pos,
                                                       float range,
                                                       float wallRange) {
        if (level == null || player == null || pos == null) return null;

        Vec3 eyes = player.getEyePosition();
        double bestDistance = Double.MAX_VALUE;
        BlockHitResult best = null;
        for (Direction face : Direction.values()) {
            BlockHitResult candidate = getBestSupportFacePoint(level, player, pos, face, range, wallRange);
            if (candidate == null) continue;
            double distanceSq = eyes.distanceToSqr(candidate.getLocation());
            if (distanceSq < bestDistance) {
                bestDistance = distanceSq;
                best = candidate;
            }
        }
        return best;
    }

    private static BlockHitResult getSupportFaceCenter(Level level,
                                                       LocalPlayer player,
                                                       BlockPos support,
                                                       Direction face,
                                                       float range,
                                                       float wallRange) {
        if (!FaceVisibility.isVisible(player, support, face)) return null;
        Vec3 eyes = player.getEyePosition();
        Vec3 normal = Vec3.atLowerCornerOf(face.getUnitVec3i());
        Vec3 hitVec = Vec3.atCenterOf(support).add(normal.scale(0.5));
        double distanceSq = eyes.distanceToSqr(hitVec);
        if (!BlockInteractionPipeline.pointWithinReach(player, hitVec, range)) return null;
        if (!isVisibleOrWithinWallRange(level, player, eyes, hitVec, support, distanceSq, wallRange)) return null;
        return new BlockHitResult(hitVec, face, support, false);
    }

    private static BlockHitResult getBestSupportFacePoint(Level level,
                                                          LocalPlayer player,
                                                          BlockPos support,
                                                          Direction face,
                                                          float range,
                                                          float wallRange) {
        if (!FaceVisibility.isVisible(player, support, face)) return null;
        Vec3 eyes = player.getEyePosition();
        double bestDistance = Double.MAX_VALUE;
        Vec3 bestPoint = null;
        for (float a = 0.2f; a <= 0.8f; a += 0.3f) {
            for (float b = 0.2f; b <= 0.8f; b += 0.3f) {
                Vec3 point = pointOnFace(support, face, a, b);
                double distanceSq = eyes.distanceToSqr(point);
                if (!BlockInteractionPipeline.pointWithinReach(player, point, range)) continue;
                if (!isVisibleOrWithinWallRange(level, player, eyes, point, support, distanceSq, wallRange)) continue;
                if (distanceSq < bestDistance) {
                    bestDistance = distanceSq;
                    bestPoint = point;
                }
            }
        }
        return bestPoint == null ? null : new BlockHitResult(bestPoint, face, support, false);
    }

    private static Vec3 pointOnFace(BlockPos pos, Direction face, float a, float b) {
        double x = pos.getX();
        double y = pos.getY();
        double z = pos.getZ();
        return switch (face) {
            case DOWN -> new Vec3(x + a, y, z + b);
            case UP -> new Vec3(x + a, y + 1.0, z + b);
            case NORTH -> new Vec3(x + a, y + b, z);
            case SOUTH -> new Vec3(x + a, y + b, z + 1.0);
            case WEST -> new Vec3(x, y + a, z + b);
            case EAST -> new Vec3(x + 1.0, y + a, z + b);
        };
    }

    private static boolean isVisibleOrWithinWallRange(Level level,
                                                      LocalPlayer player,
                                                      Vec3 eyes,
                                                      Vec3 point,
                                                      BlockPos expectedBlock,
                                                      double distanceSq,
                                                      float wallRange) {
        BlockHitResult wall = level.clip(new ClipContext(
                eyes,
                point,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));
        if (wall == null || wall.getType() != HitResult.Type.BLOCK || expectedBlock.equals(wall.getBlockPos())) {
            return true;
        }
        return distanceSq <= wallRange * wallRange;
    }

    public static InteractionHand heldBedHand(LocalPlayer player) {
        if (player == null) return null;
        if (isBed(player.getOffhandItem())) return InteractionHand.OFF_HAND;
        if (isBed(player.getMainHandItem())) return InteractionHand.MAIN_HAND;
        return null;
    }

    public static InteractionHand heldDetonatorHand(LocalPlayer player) {
        if (player == null) return null;
        if (!isBed(player.getMainHandItem())) return InteractionHand.MAIN_HAND;
        if (!isBed(player.getOffhandItem())) return InteractionHand.OFF_HAND;
        return null;
    }

    public static boolean isBed(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(ItemTags.BEDS);
    }

    public static boolean isDetonator(ItemStack stack) {
        return stack == null || stack.isEmpty() || !stack.is(ItemTags.BEDS);
    }
}
