/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.combat;

import combatant.client.features.module.modules.combat.AttributeSwap;
import combatant.client.util.click.AttackPressing;
import combatant.client.util.click.AttackPressing.StrikeReadiness;
import combatant.client.util.player.simulation.PlayerSimulationCache;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.IntFunction;

public final class CombatAttackPlanner {
    public static final CombatAttackPlanner INSTANCE = new CombatAttackPlanner();
    public static final int LOOKAHEAD = 10;
    static final double RANGE_MARGIN = 0.15;
    static final double AIRBORNE_RANGE_MARGIN = 0.03;

    private CombatAttackPlanner() {
    }

    public record Plan(int attackTick, boolean critical, boolean startJump) {
        public boolean attackNow() {
            return attackTick == 0 && !startJump;
        }

        public boolean hasAttackWithin(int ticks) {
            return attackTick >= 0 && attackTick <= Math.max(0, ticks);
        }
    }

    record Opportunity(StrikeReadiness readiness, boolean critical, boolean reachable, boolean onGround) { }

    public Plan plan(LocalPlayer player, LivingEntity target, double reach,
                     boolean naturalCritAllowed, boolean ignoreSprint,
                     boolean jumpRequested, boolean autoJump, double forcedJumpMotion) {
        return plan(player, target, reach, naturalCritAllowed, ignoreSprint,
                jumpRequested, autoJump, forcedJumpMotion, false);
    }

    public Plan plan(LocalPlayer player, LivingEntity target, double reach,
                     boolean naturalCritAllowed, boolean ignoreSprint,
                     boolean jumpRequested, boolean autoJump, double forcedJumpMotion,
                     boolean allowApexCrit) {
        AttackPressing pressing = AttackPressing.INSTANCE;
        if (player == null || target == null || !pressing.canHitTarget(target)) {
            return new Plan(-1, false, false);
        }

        StrikeReadiness readiness = pressing.getStrikeReadiness(player, target, 0);
        if (readiness == StrikeReadiness.WAIT && AttributeSwap.shouldBypassAuraCooldownFor(player, target)) {
            readiness = StrikeReadiness.FULL;
        }
        boolean critAllowed = naturalCritAllowed && (!player.isSprinting() || ignoreSprint);
        boolean apexNow = allowApexCrit && player.getDeltaMovement().y <= 0.0 && player.fallDistance == 0.0;
        Opportunity now = new Opportunity(readiness,
                critAllowed && !player.onGround() && (player.fallDistance > 0.0 || apexNow)
                        && AttackPressing.isChargedAt(player, 0), true, player.onGround());
        boolean pursueCritical = critAllowed && (!player.onGround() || jumpRequested || autoJump);
        boolean startJump = player.onGround() && autoJump && !jumpRequested;
        double rangeMargin = effectiveRangeMargin(!player.onGround() || jumpRequested);

        return select(now, pursueCritical, startJump, tick -> {
            var simulation = player.onGround()
                    ? PlayerSimulationCache.getSimulationForLocalPlayerWithForcedJump(forcedJumpMotion)
                    : PlayerSimulationCache.getSimulationForLocalPlayer();
            var snapshot = simulation != null ? simulation.getSnapshotAt(tick) : null;
            if (snapshot == null) return null;
            return new Opportunity(pressing.getStrikeReadiness(player, target, tick),
                    isCriticalSnapshot(snapshot, allowApexCrit) && AttackPressing.isChargedAt(player, tick),
                    inPredictedReach(player, target, snapshot, reach, rangeMargin, tick), snapshot.onGround());
        }, tick -> pressing.getStrikeReadiness(player, target, tick));
    }

    static Plan select(Opportunity now, boolean pursueCritical, boolean startJump,
                       IntFunction<Opportunity> prediction, IntFunction<StrikeReadiness> readiness) {
        if (now.readiness() == StrikeReadiness.SMASH || now.readiness() == StrikeReadiness.FINISHER) {
            return new Plan(0, false, false);
        }
        if (now.critical() && now.readiness().canStrike()) {
            return new Plan(0, true, false);
        }
        if (pursueCritical) {
            for (int tick = 1; tick <= LOOKAHEAD; tick++) {
                Opportunity future = prediction.apply(tick);
                // A missing snapshot or landing ends this trajectory, including a blocked jump.
                if (future == null || future.onGround()) break;
                if (future.critical() && future.reachable() && future.readiness().canStrike()) {
                    return new Plan(tick, true, startJump);
                }
            }
        }
        if (now.readiness().canStrike()) return new Plan(0, false, false);
        for (int tick = 1; tick <= LOOKAHEAD; tick++) {
            if (readiness.apply(tick).canStrike()) return new Plan(tick, false, false);
        }
        return new Plan(-1, false, false);
    }

    static double effectiveRangeMargin(boolean activeJumpOrAirborne) {
        return activeJumpOrAirborne ? AIRBORNE_RANGE_MARGIN : RANGE_MARGIN;
    }

    static boolean isCriticalSnapshot(PlayerSimulationCache.SimulatedPlayerSnapshot snapshot) {
        return isCriticalSnapshot(snapshot, false);
    }

    static boolean isCriticalSnapshot(PlayerSimulationCache.SimulatedPlayerSnapshot snapshot, boolean allowApexCrit) {
        return !snapshot.onGround()
                && (snapshot.fallDistance() > 0.0 || (allowApexCrit && snapshot.velocity().y <= 0.0))
                && !snapshot.motion().touchingWater() && snapshot.motion().lavaHeight() <= 0.0
                && !snapshot.motion().gliding();
    }

    private static boolean inPredictedReach(LocalPlayer player, LivingEntity target,
                                            PlayerSimulationCache.SimulatedPlayerSnapshot snapshot,
                                            double reach, double rangeMargin, int tick) {
        Vec3 eyes = snapshot.pos().add(0.0, player.getEyeHeight(), 0.0);
        AABB box;
        if (target instanceof Player targetPlayer) {
            var targetSimulation = PlayerSimulationCache.getSimulationForOtherPlayers(targetPlayer);
            var targetSnapshot = targetSimulation != null ? targetSimulation.getSnapshotAt(tick) : null;
            if (targetSnapshot == null) return false;
            box = targetSnapshot.motion().bounds();
        } else {
            box = target.getBoundingBox().move(target.getDeltaMovement().scale(Math.min(tick, 3)));
        }
        double dx = Math.max(Math.max(box.minX - eyes.x, 0.0), eyes.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - eyes.y, 0.0), eyes.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - eyes.z, 0.0), eyes.z - box.maxZ);
        return isWithinReach(dx * dx + dy * dy + dz * dz, reach, rangeMargin);
    }

    static boolean isWithinReach(double distSq, double reach, double rangeMargin) {
        double maxReach = Math.max(0.0, reach - rangeMargin);
        return distSq <= maxReach * maxReach;
    }
}
