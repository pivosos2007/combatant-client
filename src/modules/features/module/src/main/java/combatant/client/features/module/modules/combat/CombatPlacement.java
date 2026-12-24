/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.combat;

import combatant.client.config.values.TargetFilterFlag;
import combatant.client.config.values.TargetFilterValue;
import combatant.client.features.module.modules.combat.surround.ShellBlocks;
import combatant.client.features.module.modules.combat.surround.SurroundPlanner;
import combatant.client.features.module.modules.combat.surround.SurroundPlanner.Pos;
import combatant.client.util.target.TargetManager;
import combatant.client.util.target.TargetingUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

final class CombatPlacement {
    private CombatPlacement() {
    }

    static Player target(Minecraft mc, double range, TargetFilterValue filters) {
        if (mc == null || mc.player == null || mc.level == null || filters == null) return null;
        var settings = new TargetingUtil.TargetingSettings(range, 180.0F, filters, TargetingUtil.TargetPriority.DISTANCE);
        List<LivingEntity> eligible = TargetingUtil.findTargets(mc, settings);
        if (eligible.isEmpty()) return null;
        LivingEntity preferred = TargetManager.getTarget(false);
        if (preferred instanceof Player player && eligible.contains(player)) return player;
        for (LivingEntity entity : eligible) {
            if (entity instanceof Player player) return player;
        }
        return null;
    }

    static boolean stillEligible(Minecraft mc, Player target, double range, TargetFilterValue filters) {
        if (mc == null || mc.player == null || mc.level == null || mc.getConnection() == null || filters == null) {
            return false;
        }
        if (!mc.player.isAlive() || mc.player.isRemoved() || mc.player.isSpectator()) {
            return false;
        }
        if (!TargetingUtil.isValidRange(range)) {
            return false;
        }
        return target != null && target.level() == mc.level
                && TargetingUtil.matchesFilters(mc, target, filters)
                && !mc.player.isUsingItem()
                && (!filters.get(TargetFilterFlag.VISIBLE_ONLY) || mc.player.hasLineOfSight(target))
                && TargetingUtil.distanceToEntityBoxSq(mc.player.getEyePosition(), target) <= range * range;
    }

    static BlockPos predictedFeet(Player target, double ticks) {
        if (target == null) return BlockPos.ZERO;
        double safeTicks = Double.isFinite(ticks) ? Math.max(0.0, ticks) : 0.0;
        Vec3 velocity = target.getDeltaMovement();
        double vx = velocity != null && Double.isFinite(velocity.x) ? velocity.x : 0.0;
        double vy = velocity != null && Double.isFinite(velocity.y) ? velocity.y : 0.0;
        double vz = velocity != null && Double.isFinite(velocity.z) ? velocity.z : 0.0;
        return BlockPos.containing(target.getX() + vx * safeTicks, target.getY() + vy * safeTicks,
                target.getZ() + vz * safeTicks);
    }

    static boolean webCell(BlockPos pos, BlockPos feet, boolean head, AABB self) {
        return (pos.equals(feet) || head && pos.equals(feet.above())) && !self.intersects(new AABB(pos));
    }

    static boolean isWebCellActiveForTarget(BlockPos pos, Player target, double predictTicks,
                                            boolean head, AABB self) {
        if (pos == null || target == null || self == null) return false;
        if (self.intersects(new AABB(pos))) return false;
        BlockPos predicted = predictedFeet(target, predictTicks);
        if (webCell(pos, predicted, head, self)) return true;

        int targetY = predicted.getY();
        int liveY = target.getBlockY();
        boolean yMatches = pos.getY() == targetY || pos.getY() == liveY
                || (head && (pos.getY() == targetY + 1 || pos.getY() == liveY + 1));
        if (!yMatches) return false;

        double safeTicks = Double.isFinite(predictTicks) ? Math.max(0.0, predictTicks) : 0.0;
        Vec3 velocity = target.getDeltaMovement();
        double vx = velocity != null && Double.isFinite(velocity.x) ? velocity.x : 0.0;
        double vy = velocity != null && Double.isFinite(velocity.y) ? velocity.y : 0.0;
        double vz = velocity != null && Double.isFinite(velocity.z) ? velocity.z : 0.0;
        AABB liveBox = target.getBoundingBox().inflate(0.2, 0.1, 0.2);
        AABB predictedBox = liveBox.move(vx * safeTicks, vy * safeTicks, vz * safeTicks);
        AABB cell = new AABB(pos);
        return liveBox.intersects(cell) || predictedBox.intersects(cell);
    }

    static boolean isWithinTrapFootprint(Player target, BlockPos plannedFeet, double predictTicks) {
        if (target == null || plannedFeet == null) return false;
        if (plannedFeet.equals(predictedFeet(target, predictTicks))) return true;
        double safeTicks = Double.isFinite(predictTicks) ? Math.max(0.0, predictTicks) : 0.0;
        Vec3 velocity = target.getDeltaMovement();
        double vx = velocity != null && Double.isFinite(velocity.x) ? velocity.x : 0.0;
        double vy = velocity != null && Double.isFinite(velocity.y) ? velocity.y : 0.0;
        double vz = velocity != null && Double.isFinite(velocity.z) ? velocity.z : 0.0;
        AABB anchor = new AABB(plannedFeet).inflate(0.2, 0.35, 0.2);
        AABB liveBox = target.getBoundingBox();
        AABB predictedBox = liveBox.move(vx * safeTicks, vy * safeTicks, vz * safeTicks);
        return anchor.intersects(liveBox) || anchor.intersects(predictedBox);
    }

    static List<BlockPos> trap(BlockPos feet, AutoTrap.TrapMode mode, Predicate<Pos> replaceable) {
        Set<Pos> footprint = Set.of(new Pos(feet.getX(), feet.getY(), feet.getZ()));
        Set<Pos> wanted = switch (mode) {
            case FULL -> SurroundPlanner.shell(footprint, false, true, true);
            case TOP -> SurroundPlanner.trap(footprint, false, false);
            case SIDES -> {
                Set<Pos> sides = new LinkedHashSet<>();
                for (Pos side : SurroundPlanner.sides(footprint)) sides.add(side.above());
                yield sides;
            }
        };
        return ShellBlocks.toBlockPos(SurroundPlanner.order(wanted, replaceable,
                SurroundPlanner.bodyCells(footprint), true));
    }
}
