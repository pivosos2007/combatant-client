/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autobed;

import combatant.client.features.module.modules.combat.autobed.AutoBedInteractionUtil.BedPair;
import combatant.client.util.combat.CombatBlockSearch;
import combatant.client.util.combat.ExplosionDamageRules;
import combatant.client.util.world.ExplosionDamageUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static combatant.client.features.module.modules.combat.autobed.AutoBedInteractionUtil.finite;

/**
 * Client-thread bed candidate planner. The blast always originates at the head,
 * while either half may supply the interaction hit. Scan diagnostics belong to
 * a single scan; evaluating one deferred candidate does not change them.
 */
public final class AutoBedPlanner {
    private static final float BED_POWER = 5.0f;
    private static final double TARGET_MAX_DISTANCE_SQ = 144.0;
    private static final float MIN_MODELED_DAMAGE = 1.5f;
    private static final int MAX_PLACE_DAMAGE_EVALUATIONS = 64;
    private static final int MAX_EXISTING_DAMAGE_EVALUATIONS = 32;
    private static final double RANGE_MARGIN = 0.95;
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /**
     * Scans local loaded cells and ranks a bounded shortlist of candidate pairs.
     * @param context current module-owned planning context
     * @param target captured target in the same level
     * @param center finite search center in world coordinates
     * @param range horizontal search radius in blocks
     * @return best candidates and diagnostics for this scan only
     */
    public ScanResult scan(Context context, LivingEntity target, Vec3 center, int range) {
        if (!validContext(context, target) || !finite(center)) {
            return new ScanResult(null, null, 0, 0, 0, 0);
        }

        Vec3 predictedTarget = context.resolvePredictedPosition(target, context.predictTicks());
        Vec3 eyes = context.player().getEyePosition();
        if (!finite(predictedTarget) || !finite(eyes)) return new ScanResult(null, null, 0, 0, 0, 0);
        int horizontalRange = Math.max(1, range);
        int verticalRange = Math.min(horizontalRange, 3);

        ScanStats stats = new ScanStats();
        List<CandidateShell> placeShells = new ArrayList<>();
        List<CandidateShell> existingShells = new ArrayList<>();
        Set<BlockPos> seenHeads = new HashSet<>();
        CombatBlockSearch.forEachSphere(center, horizontalRange, verticalRange, (x, y, z) -> {
            BlockPos pos = new BlockPos(x, y, z);
            stats.scanned++;
            BedPair pair = AutoBedInteractionUtil.resolveBedPair(context.level(), pos);
            if (pair != null && seenHeads.add(pair.headPos())) {
                CandidateShell shell = collectShell(context, pair, predictedTarget, eyes, true);
                if (shell != null) existingShells.add(shell);
            }
            for (Direction facing : HORIZONTAL) {
                CandidateShell shell = collectPlaceShell(context, pos, facing, predictedTarget, eyes);
                if (shell != null) placeShells.add(shell);
            }
        });

        Comparator<CandidateShell> byPotential = Comparator
                .comparingDouble(CandidateShell::estimatedDamage)
                .reversed()
                .thenComparingDouble(CandidateShell::targetDistanceSq)
                .thenComparingDouble(CandidateShell::eyeDistanceSq);
        placeShells.sort(byPotential);
        existingShells.sort(byPotential);

        List<AutoBedData> place = evaluateShells(context, target, placeShells, MAX_PLACE_DAMAGE_EVALUATIONS, stats);
        List<AutoBedData> explode = evaluateShells(context, target, existingShells, MAX_EXISTING_DAMAGE_EVALUATIONS, stats);
        AutoBedData bestPlace = ExplosionDamageRules.selectBest(place, target, context.minDamage(), context.faceplaceHealth());
        AutoBedData bestExplode = ExplosionDamageRules.selectBest(explode, target, context.minDamage(), context.faceplaceHealth());
        return new ScanResult(bestPlace, bestExplode, stats.scanned, stats.candidates,
                stats.safeCandidates, stats.selfDamageRejects);
    }

    /**
     * Re-evaluates the same ordered pair using current geometry and damage.
     * @param context current module-owned context
     * @param previous candidate, not an authorization to use cached values
     * @param target captured current target
     * @return a fresh candidate of the same kind or null
     */
    public AutoBedData evaluate(Context context, AutoBedData previous, LivingEntity target) {
        if (previous == null || previous.footPos() == null || previous.headPos() == null
                || previous.facing() == null || !validContext(context, target)) return null;
        if (previous.existingBed()) {
            AutoBedData current = evaluateExisting(context, previous.headPos(), target);
            return current != null && previous.footPos().equals(current.footPos())
                    && previous.headPos().equals(current.headPos()) && previous.facing() == current.facing()
                    ? current : null;
        }
        CandidateShell place = collectPlaceShell(context, previous.footPos(), previous.facing(),
                context.resolvePredictedPosition(target, context.predictTicks()), context.player().getEyePosition());
        return place != null && place.pair().headPos().equals(previous.headPos())
                ? evaluateShell(context, target, place, null) : null;
    }

    /**
     * Evaluates a complete existing bed from either half; its hit may be on the other half.
     * @param context current planning context
     * @param pos one locally observed bed cell
     * @param target captured current target
     * @return a fresh candidate, or null if pair, reach or damage admission fails
     */
    public AutoBedData evaluateExisting(Context context, BlockPos pos, LivingEntity target) {
        if (!validContext(context, target)) return null;
        BedPair pair = AutoBedInteractionUtil.resolveBedPair(context.level(), pos);
        if (pair == null) return null;
        CandidateShell shell = collectShell(context, pair,
                context.resolvePredictedPosition(target, context.predictTicks()), context.player().getEyePosition(), true);
        return evaluateShell(context, target, shell, null);
    }

    private static boolean validContext(Context context, LivingEntity target) {
        if (context == null || context.player() == null || context.level() == null || target == null
                || target != context.target() || !target.isAlive() || target.isRemoved()
                || target.level() != context.level() || context.player().level() != context.level()) return false;
        return Float.isFinite(context.placeRange()) && context.placeRange() >= 0
                && Float.isFinite(context.minDamage()) && Float.isFinite(context.faceplaceHealth())
                && Float.isFinite(context.maxSelfDamage())
                && Float.isFinite(ExplosionDamageRules.health(target))
                && Float.isFinite(ExplosionDamageRules.health(context.player()))
                && finite(context.resolvePredictedPosition(context.player(), context.selfPredictTicks()));
    }

    private CandidateShell collectPlaceShell(Context context, BlockPos footPos, Direction facing,
                                             Vec3 predictedTarget, Vec3 eyes) {
        if (footPos == null || facing == null || !facing.getAxis().isHorizontal()
                || !context.canPlanFacing(facing)) return null;
        BlockPos headPos = footPos.relative(facing);
        if (!AutoBedInteractionUtil.canPlaceBedAt(context.level(), footPos, headPos)) return null;
        return collectShell(context, new BedPair(footPos, headPos, facing), predictedTarget, eyes, false);
    }

    private CandidateShell collectShell(Context context, BedPair pair, Vec3 predictedTarget, Vec3 eyes,
                                        boolean existingBed) {
        if (pair == null || !finite(predictedTarget) || !finite(eyes)) return null;
        Vec3 explosionVec = AutoBedInteractionUtil.bedExplosionVec(pair.headPos());
        double targetDistanceSq = predictedTarget.distanceToSqr(explosionVec);
        if (!Double.isFinite(targetDistanceSq) || targetDistanceSq > TARGET_MAX_DISTANCE_SQ) return null;

        double quickRange = context.placeRange() + RANGE_MARGIN;
        // The clicked half need not be the explosion origin. Exact point and support
        // reach are checked by the interaction helpers after shortlist ranking.
        double eyeDistanceSq = Math.min(eyes.distanceToSqr(Vec3.atCenterOf(pair.footPos())),
                eyes.distanceToSqr(explosionVec));
        if (!Double.isFinite(eyeDistanceSq) || eyeDistanceSq > quickRange * quickRange) return null;

        // This estimate is a ranking hint, not a proven upper bound in the damage model.
        // In particular difficulty can increase the actual damage.
        float estimatedDamage = estimateDamageForRanking(predictedTarget, explosionVec);
        return new CandidateShell(pair, explosionVec, existingBed, targetDistanceSq, eyeDistanceSq, estimatedDamage);
    }

    private List<AutoBedData> evaluateShells(Context context, LivingEntity target, List<CandidateShell> shells,
                                             int maxDamageEvaluations, ScanStats stats) {
        List<AutoBedData> out = new ArrayList<>();
        int count = Math.min(shells.size(), maxDamageEvaluations);
        for (int i = 0; i < count; i++) {
            AutoBedData data = evaluateShell(context, target, shells.get(i), stats);
            if (data != null) out.add(data);
        }
        return out;
    }

    private AutoBedData evaluateShell(Context context, LivingEntity target, CandidateShell shell, ScanStats stats) {
        if (shell == null) return null;
        LocalPlayer player = context.player();
        BedPair pair = shell.pair();
        float damage = ExplosionDamageUtil.getExplosionDamageThroughClearedCells(target, shell.explosionVec(),
                BED_POWER, context.predictTicks(), pair.footPos(), pair.headPos());
        if (!validDamage(damage) || damage < MIN_MODELED_DAMAGE) return null;
        if (!(ExplosionDamageRules.shouldOverrideMinDamage(target, damage, context.faceplaceHealth())
                || damage > context.minDamage())) return null;
        if (stats != null) stats.candidates++;

        float selfDamage = ExplosionDamageUtil.getExplosionDamageThroughClearedCells(player, shell.explosionVec(),
                BED_POWER, context.selfPredictTicks(), pair.footPos(), pair.headPos());
        if (!validDamage(selfDamage)) return null;
        boolean overrideDamage = context.shouldOverrideMaxSelfDamage(damage, selfDamage);
        if (selfDamage > context.maxSelfDamage() && !overrideDamage) {
            if (stats != null) stats.selfDamageRejects++;
            return null;
        }
        if (!context.isSafe(damage, selfDamage, overrideDamage)) return null;

        BlockHitResult placeInteract = null;
        if (!shell.existingBed()) {
            if (context.isBlockedByEntity(pair.footPos(), pair.headPos())) return null;
            placeInteract = context.getPlaceInteractResult(pair.footPos(), pair.headPos());
            if (!AutoBedInteractionUtil.validPlaceHit(context.level(), placeInteract, pair.footPos())) return null;
        }

        BlockHitResult explodeInteract = selectBedHit(player.getEyePosition(), pair.footPos(), pair.headPos(),
                context.getBedInteractResult(pair.footPos()), context.getBedInteractResult(pair.headPos()));
        if (explodeInteract == null) return null;

        if (stats != null) stats.safeCandidates++;
        return new AutoBedData(pair.footPos(), pair.headPos(), pair.facing(), explodeInteract.getBlockPos(),
                placeInteract, explodeInteract, shell.explosionVec(), damage, selfDamage, overrideDamage, shell.existingBed());
    }

    /** Chooses the nearer valid click, preferring the head on a tie; never changes the blast origin. */
    static BlockHitResult selectBedHit(Vec3 eyes, BlockPos foot, BlockPos head,
                                      BlockHitResult footHit, BlockHitResult headHit) {
        if (!finite(eyes)) return null;
        boolean footValid = AutoBedInteractionUtil.validHit(footHit, foot);
        boolean headValid = AutoBedInteractionUtil.validHit(headHit, head);
        if (!footValid) return headValid ? headHit : null;
        if (!headValid) return footHit;
        return eyes.distanceToSqr(footHit.getLocation()) < eyes.distanceToSqr(headHit.getLocation())
                ? footHit : headHit;
    }

    static boolean validDamage(float damage) {
        return Float.isFinite(damage) && damage >= 0.0f;
    }

    private static float estimateDamageForRanking(Vec3 entityPos, Vec3 explosionVec) {
        double explosionDiameter = BED_POWER * 2.0f;
        double distance = Math.sqrt(entityPos.distanceToSqr(explosionVec));
        if (distance > explosionDiameter) return 0.0f;
        double impact = Math.max(0.0, 1.0 - distance / explosionDiameter);
        return (float) (((impact * impact + impact) / 2.0) * 7.0 * explosionDiameter + 1.0);
    }

    /** Supplies live module-owned geometry, target, prediction and damage policy on the client thread. */
    public interface Context {
        LocalPlayer player();
        ClientLevel level();
        LivingEntity target();
        Vec3 resolvePredictedPosition(LivingEntity entity, int ticks);
        BlockHitResult getPlaceInteractResult(BlockPos footPos, BlockPos headPos);
        BlockHitResult getBedInteractResult(BlockPos pos);
        /** Whether the current rotation policy can plan this placement orientation. */
        boolean canPlanFacing(Direction facing);
        boolean isBlockedByEntity(BlockPos footPos, BlockPos headPos);
        boolean shouldOverrideMaxSelfDamage(float damage, float selfDamage);
        boolean isSafe(float damage, float selfDamage, boolean overrideDamage);
        float minDamage();
        float faceplaceHealth();
        float maxSelfDamage();
        int predictTicks();
        int selfPredictTicks();
        float placeRange();
    }

    private record CandidateShell(BedPair pair, Vec3 explosionVec, boolean existingBed,
                                  double targetDistanceSq, double eyeDistanceSq, float estimatedDamage) {
    }

    private static final class ScanStats {
        int scanned;
        int candidates;
        int safeCandidates;
        int selfDamageRejects;
    }

    /** Counts scan traversal, target-damage admission, fully usable candidates and max-self-damage refusals. */
    public record ScanResult(AutoBedData bestPlace, AutoBedData bestExplode, int scanned,
                             int candidates, int safeCandidates, int selfDamageRejects) {
    }
}
