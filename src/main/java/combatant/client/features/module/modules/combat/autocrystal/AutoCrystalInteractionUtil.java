/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import combatant.client.util.block.interaction.FaceVisibility;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

public final class AutoCrystalInteractionUtil {
    private static final Direction[] FACES = {Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST, Direction.DOWN};

    private AutoCrystalInteractionUtil() {
    }

    public static AABB predictedCrystalBox(BlockPos pos) {
        return new AABB(
                pos.getX(),
                pos.getY() + 1.0,
                pos.getZ(),
                pos.getX() + 1.0,
                pos.getY() + 3.0,
                pos.getZ() + 1.0
        );
    }

    private static Vec3 rayEnd(Vec3 eye, Vec3 direction, double range) {
        if (!isFinite(eye) || !isFinite(direction) || !Double.isFinite(range) || range <= 0) return null;
        double length = direction.length();
        if (!Double.isFinite(length) || length < 1.0e-8) return null;
        return eye.add(direction.scale(range / length));
    }

    public static boolean rayEntersFace(Vec3 eye, Vec3 direction, BlockPos pos, Direction face, double range) {
        Vec3 end = rayEnd(eye, direction, range);
        if (end == null || pos == null || face == null) return false;
        BlockHitResult hit = AABB.clip(List.of(new AABB(0, 0, 0, 1, 1, 1)), eye, end, pos);
        return hit != null && hit.getBlockPos().equals(pos) && hit.getDirection() == face;
    }

    /** Margin the aim keeps inside an entity box so rotation rounding cannot turn a hit into a miss. */
    public static final double AIM_INSET = 0.1;

    /** Whether a ray from {@code eye} along {@code direction} reaches {@code box} within {@code range}. */
    public static boolean rayHitsBox(Vec3 eye, Vec3 direction, AABB box, double range) {
        return firstHit(eye, direction, box, range) != null;
    }

    private static Vec3 firstHit(Vec3 eye, Vec3 direction, AABB box, double range) {
        Vec3 end = rayEnd(eye, direction, range);
        if (end == null || box == null) return null;
        return box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
    }

    /**
     * Validates that a block-interact hit vector is finite, lies within {@code [0, 1]} relative to {@code pos},
     * and sits on the declared {@code face} plane (GrimAC FabricatedPlace / Vulcan BadPackets 5).
     */
    public static boolean isValidHitVecOnFace(BlockPos pos, Direction face, Vec3 hitVec) {
        if (pos == null || face == null || !isFinite(hitVec)) {
            return false;
        }
        double rx = hitVec.x - pos.getX();
        double ry = hitVec.y - pos.getY();
        double rz = hitVec.z - pos.getZ();
        double eps = 1.0E-4;
        if (rx < -eps || rx > 1.0 + eps || ry < -eps || ry > 1.0 + eps || rz < -eps || rz > 1.0 + eps) {
            return false;
        }
        return switch (face) {
            case DOWN -> Math.abs(ry) <= eps;
            case UP -> Math.abs(ry - 1.0) <= eps;
            case NORTH -> Math.abs(rz) <= eps;
            case SOUTH -> Math.abs(rz - 1.0) <= eps;
            case WEST -> Math.abs(rx) <= eps;
            case EAST -> Math.abs(rx - 1.0) <= eps;
        };
    }

    private static boolean isFinite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    public static Vec3 crystalVec(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
    }

    private static final double[] FACE_AIM_OFFSETS = {
            0.05, -0.05, 0.12, -0.12, 0.2, -0.2, 0.28, -0.28, 0.35, -0.35
    };

    /**
     * Candidate aim points on the clicked block face around its center. Shifting the aim point
     * changes the yaw of the placement rotation slightly while still clicking the same face;
     * AutoCrystal uses it to avoid repeating the yaw delta of the previous block placement
     * (GrimAC DuplicateRotPlace).
     */
    public static List<Vec3> alternativeFaceAims(BlockPos pos, Direction face, Vec3 hitVec) {
        List<Vec3> aims = new ArrayList<>();
        if (pos == null || face == null || !isFinite(hitVec)) {
            return aims;
        }
        Vec3 center = faceCenter(pos, face);
        Direction.Axis axis = face.getAxis();
        Vec3 tangentA;
        Vec3 tangentB;
        if (axis == Direction.Axis.X) {
            tangentA = new Vec3(0.0, 1.0, 0.0);
            tangentB = new Vec3(0.0, 0.0, 1.0);
        } else if (axis == Direction.Axis.Y) {
            tangentA = new Vec3(1.0, 0.0, 0.0);
            tangentB = new Vec3(0.0, 0.0, 1.0);
        } else {
            tangentA = new Vec3(1.0, 0.0, 0.0);
            tangentB = new Vec3(0.0, 1.0, 0.0);
        }
        for (double offset : FACE_AIM_OFFSETS) {
            addFaceAim(aims, pos, face, center.add(tangentA.scale(offset)));
            addFaceAim(aims, pos, face, center.add(tangentB.scale(offset)));
            addFaceAim(aims, pos, face, center.add(tangentA.scale(offset * 0.75)).add(tangentB.scale(offset * 0.75)));
            addFaceAim(aims, pos, face, center.add(tangentA.scale(offset * 0.75)).add(tangentB.scale(-offset * 0.75)));
        }
        return aims;
    }

    private static void addFaceAim(List<Vec3> aims, BlockPos pos, Direction face, Vec3 point) {
        if (!isFinite(point) || !isValidHitVecOnFace(pos, face, point)) {
            return;
        }
        for (Vec3 existing : aims) {
            if (existing.distanceToSqr(point) < 1.0E-10) {
                return;
            }
        }
        aims.add(point);
    }

    public static float effectiveRange(float configuredRange, double vanillaInteractionRange, boolean strict) {
        if (!Float.isFinite(configuredRange) || configuredRange <= 0.0f) {
            return 0.0f;
        }
        if (!strict) {
            return configuredRange;
        }
        if (Double.isFinite(vanillaInteractionRange) && vanillaInteractionRange > 0.0) {
            return (float) Math.min(configuredRange, vanillaInteractionRange);
        }
        return 0.0f;
    }

    static Vec3 faceCenter(BlockPos pos, Direction face) {
        return Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
    }

    static Direction bestFaceFrom(Vec3 eye, BlockPos pos) {
        if (!isFinite(eye) || pos == null) {
            return null;
        }
        if (FaceVisibility.isVisibleFrom(eye, pos, Direction.UP)) {
            return Direction.UP;
        }
        Direction best = null;
        double bestDot = 0.0;
        for (Direction face : FACES) {
            if (!FaceVisibility.isVisibleFrom(eye, pos, face)) {
                continue;
            }
            double dist = switch (face) {
                case DOWN -> pos.getY() - eye.y;
                case UP -> eye.y - (pos.getY() + 1.0);
                case NORTH -> pos.getZ() - eye.z;
                case SOUTH -> eye.z - (pos.getZ() + 1.0);
                case WEST -> pos.getX() - eye.x;
                case EAST -> eye.x - (pos.getX() + 1.0);
            };
            if (best == null || dist > bestDot) {
                bestDot = dist;
                best = face;
            }
        }
        return best;
    }

    static BlockHitResult wallFallbackInteract(Vec3 eye, BlockPos pos, float placeRange, float wallRange) {
        if (!isFinite(eye) || pos == null
                || !Float.isFinite(placeRange) || placeRange <= 0.0f
                || !Float.isFinite(wallRange) || wallRange <= 0.0f) {
            return null;
        }
        Direction face = bestFaceFrom(eye, pos);
        if (face == null) {
            face = Direction.UP;
        }
        Vec3 hitVec = faceCenter(pos, face);
        double maxRange = Math.min(placeRange, wallRange);
        return eye.distanceToSqr(hitVec) <= maxRange * maxRange
                ? new BlockHitResult(hitVec, face, pos, false)
                : null;
    }

    static Vec3 wallFallbackBreakAim(Vec3 eye, AABB box, double breakRange, double wallRange) {
        if (!isFinite(eye) || box == null
                || !Double.isFinite(breakRange) || !(breakRange > 0.0)
                || !Double.isFinite(wallRange) || !(wallRange > 0.0)) {
            return null;
        }
        double maxRange = Math.min(breakRange, wallRange);
        if (distanceSqToBox(eye, box) > maxRange * maxRange) {
            return null;
        }
        Vec3 center = box.getCenter();
        if (eye.distanceToSqr(center) <= maxRange * maxRange) {
            return center;
        }
        Vec3 hit = firstHit(eye, center.subtract(eye), box, maxRange);
        if (hit != null) {
            return hit;
        }
        return new Vec3(
                Math.max(box.minX, Math.min(box.maxX, eye.x)),
                Math.max(box.minY, Math.min(box.maxY, eye.y)),
                Math.max(box.minZ, Math.min(box.maxZ, eye.z))
        );
    }

    /** Distance from {@code point} to the nearest point of {@code box}, squared; zero when the point is inside. */
    public static double distanceSqToBox(Vec3 point, AABB box) {
        double dx = Math.max(Math.max(box.minX - point.x, 0.0), point.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - point.y, 0.0), point.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - point.z, 0.0), point.z - box.maxZ);
        return dx * dx + dy * dy + dz * dz;
    }

    public static BlockHitResult getCrystalInteractResult(
            Level level,
            LocalPlayer player,
            BlockPos pos,
            AutoCrystalPlacementMode mode,
            float placeRange,
            float wallRange
    ) {
        return getCrystalInteractResult(level, player, pos, mode, false, placeRange, wallRange);
    }

    public static BlockHitResult getCrystalInteractResult(
            Level level,
            LocalPlayer player,
            BlockPos pos,
            AutoCrystalPlacementMode mode,
            boolean strictInteractions,
            float placeRange,
            float wallRange
    ) {
        if (strictInteractions || mode == AutoCrystalPlacementMode.STRICT) {
            return getStrictInteract(level, player, pos, placeRange);
        }
        return getDefaultInteract(level, player, pos, placeRange, wallRange);
    }

    public static boolean usableCell(Level level, BlockPos pos) {
        return level != null && pos != null && level.isInWorldBounds(pos) && level.hasChunkAt(pos)
                && level.getWorldBorder().isWithinBounds(pos);
    }

    /**
     * Whether right-clicking this support with obsidian places the block instead of opening a
     * menu or toggling the block. Interactive and block-entity supports make a base attempt
     * consume the click without placing, leaving the module convinced it placed obsidian.
     */
    static boolean inertPlacementSupport(BlockState state) {
        if (state == null || state.isAir() || state.canBeReplaced() || state.hasBlockEntity()) return false;
        if (state.is(Blocks.RESPAWN_ANCHOR)
                || state.is(Blocks.CRAFTING_TABLE)
                || state.is(Blocks.NOTE_BLOCK)
                || state.is(Blocks.CARTOGRAPHY_TABLE)
                || state.is(Blocks.SMITHING_TABLE)
                || state.is(Blocks.LOOM)
                || state.is(Blocks.STONECUTTER)
                || state.is(Blocks.GRINDSTONE)
                || state.is(Blocks.ENCHANTING_TABLE)
                || state.is(Blocks.ANVIL)
                || state.is(Blocks.CHIPPED_ANVIL)
                || state.is(Blocks.DAMAGED_ANVIL)
                || state.is(Blocks.TNT)
                || state.is(Blocks.DRAGON_EGG)) {
            return false;
        }
        if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock
                || state.getBlock() instanceof FenceGateBlock || state.getBlock() instanceof ButtonBlock
                || state.getBlock() instanceof LeverBlock || state.getBlock() instanceof DiodeBlock
                || state.getBlock() instanceof CakeBlock || state.getBlock() instanceof CandleCakeBlock
                || state.getBlock() instanceof DragonEggBlock) {
            return false;
        }
        return state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private static BlockHitResult trace(LocalPlayer player, Vec3 eye, Vec3 end) {
        return player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
    }

    private static boolean clearOfEntities(LocalPlayer player, Vec3 eye, Vec3 end, Entity target) {
        return ProjectileUtil.getEntityHitResult(player, eye, end, new AABB(eye, end).inflate(1),
                entity -> entity != target && EntitySelector.CAN_BE_PICKED.test(entity),
                eye.distanceToSqr(end)) == null;
    }

    static boolean matchesClick(BlockHitResult hit, BlockPos pos, Direction face) {
        return hit != null && hit.getType() == HitResult.Type.BLOCK && !hit.isInside() && !hit.isWorldBorderHit()
                && pos.equals(hit.getBlockPos()) && (face == null || hit.getDirection() == face)
                && isFinite(hit.getLocation());
    }

    /** Resolve the actual first outlined block, not just a theoretical unit cube intersection. */
    public static BlockHitResult clickRay(LocalPlayer player, Vec3 eye, Vec3 direction, double range,
                                          BlockPos pos, Direction face) {
        return clickRay(player, eye, direction, range, pos, face, true);
    }

    public static BlockHitResult clickRay(LocalPlayer player, Vec3 eye, Vec3 direction, double range,
                                          BlockPos pos, Direction face, boolean strict) {
        if (player == null || player.level() == null || !usableCell(player.level(), pos)) return null;
        double effective = strict ? Math.min(range, player.blockInteractionRange()) : range;
        Vec3 end = rayEnd(eye, direction, effective);
        if (end == null) return null;
        BlockHitResult hit = trace(player, eye, end);
        if (!matchesClick(hit, pos, face)) return null;
        return !strict || clearOfEntities(player, eye, hit.getLocation(), null) ? hit : null;
    }

    private static BlockHitResult faceHit(LocalPlayer player, BlockPos pos, Direction face, double range) {
        if (!FaceVisibility.isVisible(player, pos, face)) return null;
        Vec3 center = faceCenter(pos, face);
        Vec3 eye = player.getEyePosition();
        Vec3 sent = FaceVisibility.serverEyePosition(player);
        if (eye.distanceToSqr(center) > range * range || sent.distanceToSqr(center) > range * range) return null;
        BlockHitResult hit = clickRay(player, eye, center.subtract(eye), range, pos, face, true);
        if (hit == null || eye.equals(sent)) return hit;
        return clickRay(player, sent, hit.getLocation().subtract(sent), range, pos, face, true) == null ? null : hit;
    }

    private static BlockHitResult nonStrictUnobstructedFaceHit(LocalPlayer player, BlockPos pos, Direction face, double range) {
        Vec3 eye = player.getEyePosition();
        if (!FaceVisibility.isVisibleFrom(eye, pos, face)) return null;
        Vec3 center = faceCenter(pos, face);
        if (eye.distanceToSqr(center) > range * range) return null;
        return clickRay(player, eye, center.subtract(eye), range, pos, face, false);
    }

    public static BlockHitResult getStrictInteract(Level level, LocalPlayer player, BlockPos pos, float placeRange) {
        if (player == null || level == null || player.level() != level
                || !usableCell(level, pos) || !usableCell(level, pos.above())
                || !Float.isFinite(placeRange) || placeRange <= 0.0f) return null;
        for (Direction face : FACES) {
            BlockHitResult hit = faceHit(player, pos, face, placeRange);
            if (hit != null) return hit;
        }
        return null;
    }

    public static BlockHitResult getDefaultInteract(Level level, LocalPlayer player, BlockPos pos,
                                                    float placeRange, float wallRange) {
        if (player == null || level == null || player.level() != level
                || !usableCell(level, pos) || !usableCell(level, pos.above())
                || !Float.isFinite(placeRange) || placeRange <= 0.0f) return null;
        Vec3 eyes = player.getEyePosition();
        Direction preferred = bestFaceFrom(eyes, pos);
        if (preferred != null) {
            BlockHitResult hit = nonStrictUnobstructedFaceHit(player, pos, preferred, placeRange);
            if (hit != null) return hit;
        }
        for (Direction face : FACES) {
            if (face == preferred) continue;
            BlockHitResult hit = nonStrictUnobstructedFaceHit(player, pos, face, placeRange);
            if (hit != null) return hit;
        }
        return wallFallbackInteract(eyes, pos, placeRange, wallRange);
    }

    public static BlockHitResult getObsidianInteractResult(Level level, LocalPlayer player, BlockPos pos, float placeRange) {
        return getObsidianInteractResult(level, player, pos, placeRange, 0.0f, true);
    }

    public static BlockHitResult getObsidianInteractResult(Level level, LocalPlayer player, BlockPos pos,
                                                           float placeRange, float wallRange, boolean strict) {
        if (player == null || level == null || player.level() != level
                || !usableCell(level, pos) || !Float.isFinite(placeRange) || placeRange <= 0.0f) return null;
        if (strict) {
            for (Direction direction : FACES) {
                BlockPos support = pos.relative(direction);
                if (!usableCell(level, support)) continue;
                var state = level.getBlockState(support);
                if (!inertPlacementSupport(state)) continue;
                BlockHitResult hit = faceHit(player, support, direction.getOpposite(), placeRange);
                if (hit != null) return hit;
            }
            return null;
        }

        for (Direction direction : FACES) {
            BlockPos support = pos.relative(direction);
            if (!usableCell(level, support)) continue;
            var state = level.getBlockState(support);
            if (!inertPlacementSupport(state)) continue;
            BlockHitResult hit = nonStrictUnobstructedFaceHit(player, support, direction.getOpposite(), placeRange);
            if (hit != null) return hit;
        }

        if (!Float.isFinite(wallRange) || wallRange <= 0.0f) return null;
        Vec3 eyes = player.getEyePosition();
        double maxWallRangeSq = Math.min(placeRange, wallRange);
        maxWallRangeSq *= maxWallRangeSq;
        for (Direction direction : FACES) {
            BlockPos support = pos.relative(direction);
            if (!usableCell(level, support)) continue;
            var state = level.getBlockState(support);
            if (!inertPlacementSupport(state)) continue;
            Direction face = direction.getOpposite();
            Vec3 center = faceCenter(support, face);
            if (eyes.distanceToSqr(center) <= maxWallRangeSq) {
                return new BlockHitResult(center, face, support, false);
            }
        }
        return null;
    }

    /** Only the segment up to the first box intersection can obstruct an attack. */
    public static Vec3 attackHit(LocalPlayer player, EndCrystal crystal, Vec3 eye, Vec3 direction, double range) {
        return attackHit(player, crystal, eye, direction, range, true);
    }

    public static Vec3 attackHit(LocalPlayer player, EndCrystal crystal, Vec3 eye, Vec3 direction, double range, boolean strict) {
        if (player == null || player.level() == null || crystal == null) return null;
        double effective = strict ? Math.min(range, player.entityInteractionRange()) : range;
        Vec3 hit = firstHit(eye, direction, crystal.getBoundingBox(), effective);
        if (hit == null || hit == eye) return hit;
        if (trace(player, eye, hit).getType() != HitResult.Type.MISS) return null;
        return !strict || clearOfEntities(player, eye, hit, crystal) ? hit : null;
    }

    static Vec3 breakAim(LocalPlayer player, EndCrystal crystal, double range, double wallRange) {
        return breakAim(player, crystal, range, wallRange, true);
    }

    public static Vec3 breakAim(LocalPlayer player, EndCrystal crystal, double range, double wallRange, boolean strict) {
        if (player == null || player.level() == null || crystal == null
                || !Double.isFinite(range) || !(range > 0)) return null;
        AABB box = crystal.getBoundingBox();
        Vec3 now = player.getEyePosition();
        if (!strict) {
            if (distanceSqToBox(now, box) > range * range) return null;
            Vec3 center = box.getCenter();
            if (attackHit(player, crystal, now, center.subtract(now), range, false) != null) return center;
            for (Direction face : FACES) {
                Vec3 sample = center.add(face.getStepX() * (box.getXsize() * 0.5 - AIM_INSET),
                        face.getStepY() * (box.getYsize() * 0.5 - AIM_INSET),
                        face.getStepZ() * (box.getZsize() * 0.5 - AIM_INSET));
                if (attackHit(player, crystal, now, sample.subtract(now), range, false) != null) return sample;
            }
            return wallFallbackBreakAim(now, box, range, wallRange);
        }

        Vec3 eye = FaceVisibility.serverEyePosition(player);
        range = Math.min(range, player.entityInteractionRange());
        if (!(range > 0) || distanceSqToBox(eye, box) > range * range
                || distanceSqToBox(now, box) > range * range) return null;
        Vec3 center = box.getCenter();
        if (clearAim(player, crystal, eye, now, center, range)) return center;
        // For a partly covered crystal, try exposed portions within both configured limits.
        double fallback = Math.min(range, wallRange);
        if (!(fallback > 0)) return null;
        for (Direction face : FACES) {
            Vec3 sample = center.add(face.getStepX() * (box.getXsize() * 0.5 - AIM_INSET),
                    face.getStepY() * (box.getYsize() * 0.5 - AIM_INSET),
                    face.getStepZ() * (box.getZsize() * 0.5 - AIM_INSET));
            if (clearAim(player, crystal, eye, now, sample, fallback)) return sample;
        }
        return null;
    }

    private static boolean clearAim(LocalPlayer player, EndCrystal crystal, Vec3 eye, Vec3 now,
                                    Vec3 sample, double range) {
        Vec3 direction = sample.subtract(eye);
        return attackHit(player, crystal, eye, direction, range) != null
                && (now.equals(eye) || attackHit(player, crystal, now, direction, range) != null);
    }

    public static AutoCrystalHand findCrystalHand(LocalPlayer player) {
        return player == null ? null : findHand(player, Items.END_CRYSTAL);
    }

    public static AutoCrystalHand findObsidianHand(LocalPlayer player) {
        return player == null ? null : findHand(player, Items.OBSIDIAN);
    }

    private static AutoCrystalHand findHand(LocalPlayer player, Item item) {
        if (player.getOffhandItem().is(item)) return new AutoCrystalHand(InteractionHand.OFF_HAND, -1);
        var inventory = player.getInventory();
        int slot = matchingSlot(inventory.getSelectedSlot(), i -> inventory.getItem(i).is(item));
        return slot < 0 ? null : new AutoCrystalHand(InteractionHand.MAIN_HAND, slot);
    }

    static int matchingSlot(int selected, IntPredicate matches) {
        if (selected >= 0 && selected < 9 && matches.test(selected)) return selected;
        for (int slot = 0; slot < 9; slot++) {
            if (slot != selected && matches.test(slot)) return slot;
        }
        return -1;
    }
}
