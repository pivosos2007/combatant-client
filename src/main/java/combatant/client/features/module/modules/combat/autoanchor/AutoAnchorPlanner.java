/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autoanchor;

import combatant.client.util.combat.CombatBlockSearch;
import combatant.client.util.combat.ExplosionDamageRules;
import combatant.client.util.world.ExplosionDamageUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Client-thread planner for respawn-anchor interactions. Scanning is a bounded,
 * approximate shortlist search, not an exhaustive damage optimum. A returned
 * candidate describes a local observation, not permission to interact later.
 * Call {@link #evaluate} again before execution in the same live context.
 * Instances are not thread-safe; only completed scans publish diagnostic totals.
 */
public final class AutoAnchorPlanner {
    /** Vanilla anchor explosion power; the damage model uses twice this value as its radius. */
    public static final float ANCHOR_POWER = 5.0f;
    private static final double TARGET_MAX_DISTANCE_SQ = 144.0;
    private static final float MIN_MODELED_DAMAGE = 1.5f;
    private static final int MAX_PLACE_DAMAGE_EVALUATIONS = 64;
    private static final int MAX_EXISTING_DAMAGE_EVALUATIONS = 32;
    private static final double SUPPORT_RANGE_MARGIN = 0.95;

    private static final ScanResult EMPTY_SCAN = new ScanResult(null, null, 0, 0, 0, 0);
    private ScanResult lastScan = EMPTY_SCAN;

    /**
     * Searches cell centers inside a sphere, with a vertical offset capped at three blocks.
     * Ranks placement and existing-anchor shells independently, then evaluates at most
     * 64 and 32 shells respectively. Invalid contexts publish an empty scan. A thrown
     * evaluation leaves the preceding completed scan's counters intact.
     *
     * @param context live client-thread providers for the current world and settings
     * @param target live entity in that world
     * @param center sphere center in world coordinates (blocks)
     * @param range horizontal radius in blocks, clamped to at least one; caller bounds it
     * @return the selected candidates and diagnostics for this scan only
     */
    public ScanResult scan(Context context, LivingEntity target, Vec3 center, int range) {
        if (!validContext(context, target) || !finitePosition(center)) {
            return lastScan = EMPTY_SCAN;
        }

        Vec3 predictedTarget = context.resolvePredictedPosition(target, context.predictTicks());
        Vec3 eyes = context.player().getEyePosition();
        if (!finitePosition(predictedTarget) || !finitePosition(eyes)) return lastScan = EMPTY_SCAN;
        ScanCounts counts = new ScanCounts();
        int horizontalRange = Math.max(1, range);
        int verticalRange = Math.min(horizontalRange, 3);

        List<CandidateShell> placeShells = new ArrayList<>();
        List<CandidateShell> existingShells = new ArrayList<>();
        CombatBlockSearch.forEachSphere(center, horizontalRange, verticalRange, (x, y, z) -> {
            BlockPos pos = new BlockPos(x, y, z);
            counts.scanned++;
            CandidateShell shell = collectShell(
                    context,
                    pos,
                    AutoAnchorInteractionUtil.anchorVec(pos),
                    predictedTarget,
                    eyes
            );
            if (shell == null) return;
            if (shell.existingAnchor()) {
                existingShells.add(shell);
            } else {
                placeShells.add(shell);
            }
        });

        Comparator<CandidateShell> byPotential = Comparator
                .comparingDouble(CandidateShell::estimatedDamage)
                .reversed()
                .thenComparingDouble(CandidateShell::targetDistanceSq)
                .thenComparingDouble(CandidateShell::eyeDistanceSq);
        placeShells.sort(byPotential);
        existingShells.sort(byPotential);

        List<AutoAnchorData> place = evaluateShells(context, target, placeShells, MAX_PLACE_DAMAGE_EVALUATIONS, counts);
        List<AutoAnchorData> explode = evaluateShells(context, target, existingShells, MAX_EXISTING_DAMAGE_EVALUATIONS, counts);

        AutoAnchorData bestPlace = ExplosionDamageRules.selectBest(
                place,
                target,
                context.minDamage(),
                context.faceplaceHealth()
        );
        AutoAnchorData bestExplode = ExplosionDamageRules.selectBest(
                explode,
                target,
                context.minDamage(),
                context.faceplaceHealth()
        );
        return lastScan = new ScanResult(bestPlace, bestExplode, counts.scanned, counts.candidates,
                counts.safeCandidates, counts.selfDamageRejects);
    }

    /**
     * Re-evaluates one cell against the current context without changing scan diagnostics.
     * No shortlist budget or approximate damage threshold is applied to this cell.
     *
     * @param context live client-thread providers
     * @param pos intended anchor cell, not necessarily the clicked support block
     * @param target live entity in the same world
     * @return a fresh locally admissible candidate, or null if rejected
     */
    public AutoAnchorData evaluate(Context context, BlockPos pos, LivingEntity target) {
        if (!validContext(context, target) || pos == null) {
            return null;
        }

        Vec3 predictedTarget = context.resolvePredictedPosition(target, context.predictTicks());
        CandidateShell shell = collectShell(
                context,
                pos,
                AutoAnchorInteractionUtil.anchorVec(pos),
                predictedTarget,
                context.player().getEyePosition()
        );
        return evaluateShell(context, target, shell, null);
    }

    /** Rejects invalid or cross-world entity references before prediction or world access. */
    private static boolean validContext(Context context, LivingEntity target) {
        if (context == null || target == null || !target.isAlive() || target.isRemoved()) return false;
        ClientLevel level = context.level();
        LocalPlayer player = context.player();
        return level != null && player != null && player.level() == level && target.level() == level
                && player.isAlive() && !player.isRemoved();
    }

    /**
     * @param pos world point in blocks, possibly null
     * @return whether all three coordinates are finite
     */
    static boolean finitePosition(Vec3 pos) {
        return pos != null && Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z);
    }

    /**
     * @param damage modeled damage in health points
     * @return whether the quantity is finite and nonnegative
     */
    static boolean validDamage(float damage) {
        return Float.isFinite(damage) && damage >= 0.0f;
    }

    /** Cheap geometry and block-state gates; the damage estimate is a ranking hint only. */
    private CandidateShell collectShell(Context context,
                                        BlockPos pos,
                                        Vec3 anchorVec,
                                        Vec3 predictedTarget,
                                        Vec3 eyes) {
        LocalPlayer player = context.player();
        ClientLevel level = context.level();
        if (player == null || level == null || pos == null || !finitePosition(anchorVec)
                || !finitePosition(predictedTarget) || !finitePosition(eyes)) {
            return null;
        }
        if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) {
            return null;
        }

        double targetDistanceSq = predictedTarget.distanceToSqr(anchorVec);
        if (targetDistanceSq > TARGET_MAX_DISTANCE_SQ) {
            return null;
        }

        float range = context.placeRange();
        if (!Float.isFinite(range) || range < 0.0f) return null;
        double quickRange = range + SUPPORT_RANGE_MARGIN;
        double eyeDistanceSq = eyes.distanceToSqr(anchorVec);
        if (eyeDistanceSq > quickRange * quickRange) {
            return null;
        }

        // This estimate omits difficulty, armor, exposure and exact predicted geometry.
        // It is not a proven upper bound on the final damage (notably on Hard).
        float estimatedDamage = estimatePreArmorDamage(predictedTarget, anchorVec);

        BlockState state = level.getBlockState(pos);
        boolean existingAnchor = state.is(Blocks.RESPAWN_ANCHOR);
        int charges = existingAnchor && state.hasProperty(RespawnAnchorBlock.CHARGE)
                ? state.getValue(RespawnAnchorBlock.CHARGE)
                : 0;

        if (!existingAnchor) {
            if (!state.canBeReplaced()) {
                return null;
            }
            if (!context.allowAirPlace() && !AutoAnchorInteractionUtil.hasSolidPlaceSupport(level, pos)) {
                return null;
            }
        }

        return new CandidateShell(pos, anchorVec, existingAnchor, charges, targetDistanceSq, eyeDistanceSq, estimatedDamage);
    }

    private List<AutoAnchorData> evaluateShells(Context context,
                                                LivingEntity target,
                                                List<CandidateShell> shells,
                                                int maxDamageEvaluations,
                                                ScanCounts counts) {
        List<AutoAnchorData> out = new ArrayList<>();
        if (shells == null || shells.isEmpty()) return out;

        int evaluated = 0;
        int limit = Math.max(1, maxDamageEvaluations);
        for (CandidateShell shell : shells) {
            if (shell == null) continue;
            if (evaluated++ >= limit) break;

            AutoAnchorData data = evaluateShell(context, target, shell, counts);
            if (data == null) continue;
            out.add(data);
        }
        return out;
    }

    /** Applies the actual damage model, safety rules and interaction geometry to one shell. */
    private AutoAnchorData evaluateShell(Context context, LivingEntity target, CandidateShell shell, ScanCounts counts) {
        if (context == null || target == null || shell == null) {
            return null;
        }
        LocalPlayer player = context.player();
        if (player == null) {
            return null;
        }

        // An existing anchor removes itself before exploding, so it must not shield anyone from its own blast.
        BlockPos cleared = shell.existingAnchor() ? shell.pos() : null;
        float damage = ExplosionDamageUtil.getExplosionDamageThroughClearedCell(
                target,
                shell.anchorVec(),
                ANCHOR_POWER,
                context.predictTicks(),
                cleared
        );
        if (!validDamage(damage) || damage < MIN_MODELED_DAMAGE) {
            return null;
        }
        if (!(ExplosionDamageRules.shouldOverrideMinDamage(target, damage, context.faceplaceHealth())
                || damage > context.minDamage())) {
            return null;
        }
        if (counts != null) counts.candidates++;

        float selfDamage = ExplosionDamageUtil.getExplosionDamageThroughClearedCell(
                player,
                shell.anchorVec(),
                ANCHOR_POWER,
                context.selfPredictTicks(),
                cleared
        );
        if (!validDamage(selfDamage)) {
            if (counts != null) counts.selfDamageRejects++;
            return null;
        }
        boolean overrideDamage = context.shouldOverrideMaxSelfDamage(damage, selfDamage);
        if ((selfDamage > context.maxSelfDamage() && !overrideDamage)
                || !context.isSafe(damage, selfDamage, overrideDamage)) {
            if (counts != null) counts.selfDamageRejects++;
            return null;
        }

        if (!shell.existingAnchor() && context.isBlockedByEntity(shell.pos())) {
            return null;
        }

        BlockHitResult interact = context.getInteractResult(shell.pos(), shell.existingAnchor());
        if (!matchesIntendedCell(shell.pos(), interact, shell.existingAnchor() || context.allowAirPlace())) {
            return null;
        }
        ClientLevel level = context.level();
        if (level == null || !level.isInWorldBounds(interact.getBlockPos())
                || !level.hasChunkAt(interact.getBlockPos())) return null;

        if (counts != null) counts.safeCandidates++;
        return new AutoAnchorData(
                shell.pos(),
                interact,
                damage,
                selfDamage,
                overrideDamage,
                shell.existingAnchor(),
                shell.charges()
        );
    }

    /**
     * Checks the planner's geometric hit contract without claiming vanilla placement success.
     * Direct clicks address the intended cell; support clicks address an adjacent cell whose
     * clicked face points into the intended cell.
     *
     * @param pos intended anchor cell
     * @param hit proposed block hit, possibly null
     * @param direct whether the interaction clicks the intended cell itself
     * @return whether the hit is finite, is a block hit and resolves the intended cell geometrically
     */
    static boolean matchesIntendedCell(BlockPos pos, BlockHitResult hit, boolean direct) {
        if (pos == null || hit == null || hit.getType() != HitResult.Type.BLOCK
                || hit.getBlockPos() == null || hit.getDirection() == null
                || !finitePosition(hit.getLocation())) return false;
        return direct ? pos.equals(hit.getBlockPos())
                : pos.equals(hit.getBlockPos().relative(hit.getDirection()));
    }

    /** Approximate pre-armor score used only to order shells; not a damage guarantee. */
    private static float estimatePreArmorDamage(Vec3 entityPos, Vec3 anchorVec) {
        if (entityPos == null || anchorVec == null) return 0.0f;
        double explosionDiameter = ANCHOR_POWER * 2.0;
        double distance = Math.max(0.0, Math.sqrt(entityPos.distanceToSqr(anchorVec)) - 1.5);
        if (distance > explosionDiameter) return 0.0f;

        double distanceDecay = 1.0 - distance / explosionDiameter;
        return (float) (((distanceDecay * distanceDecay + distanceDecay) / 2.0) * 7.0 * explosionDiameter + 1.0);
    }

    /** @return number of visited cells in the last completed scan */
    public int lastScanned() {
        return lastScan.scanned();
    }

    /** @return number of evaluated shells passing the target-damage gates */
    public int lastCandidates() {
        return lastScan.candidates();
    }

    /** @return number of candidates passing safety and interaction geometry */
    public int lastSafeCandidates() {
        return lastScan.safeCandidates();
    }

    /** @return number of target-qualified shells rejected by self-damage or safety checks */
    public int lastSelfDamageRejects() {
        return lastScan.selfDamageRejects();
    }

    /** Live providers consulted synchronously by the client-thread planner. */
    public interface Context {
        /** @return current local player, or null */
        LocalPlayer player();

        /** @return current client level, or null */
        ClientLevel level();

        /**
         * @param entity entity in the current level
         * @param ticks prediction horizon in client ticks
         * @return predicted world position in blocks
         */
        Vec3 resolvePredictedPosition(LivingEntity entity, int ticks);

        /**
         * @param pos intended anchor cell
         * @param existingAnchor whether the cell already contains an anchor
         * @return interaction hit for the cell or null when unavailable
         */
        BlockHitResult getInteractResult(BlockPos pos, boolean existingAnchor);

        /**
         * @param pos intended anchor cell
         * @return whether an entity prevents placement there
         */
        boolean isBlockedByEntity(BlockPos pos);

        /**
         * @param damage modeled target damage in health points
         * @param selfDamage modeled local-player damage in health points
         * @return whether the configured self-damage exception applies
         */
        boolean shouldOverrideMaxSelfDamage(float damage, float selfDamage);

        /**
         * @param damage modeled target damage in health points
         * @param selfDamage modeled local-player damage in health points
         * @param overrideDamage whether the self-damage exception applies
         * @return whether the modeled damage is permitted by the health/safety policy
         */
        boolean isSafe(float damage, float selfDamage, boolean overrideDamage);

        /** @return whether a supportless click may be planned */
        boolean allowAirPlace();

        /** @return effective block-interaction range in blocks */
        float placeRange();

        /** @return configured target-damage threshold in health points */
        float minDamage();

        /** @return faceplace health threshold in health points */
        float faceplaceHealth();

        /** @return configured self-damage limit in health points */
        float maxSelfDamage();

        /** @return target prediction horizon in client ticks */
        int predictTicks();

        /** @return local-player prediction horizon in client ticks */
        int selfPredictTicks();
    }

    /** Mutable counters scoped to one scan; a single-cell evaluation has no counter sink. */
    private static final class ScanCounts {
        private int scanned;
        private int candidates;
        private int safeCandidates;
        private int selfDamageRejects;
    }

    /** Local block observation and ranking score, without an admitted interaction. */
    private record CandidateShell(
            BlockPos pos,
            Vec3 anchorVec,
            boolean existingAnchor,
            int charges,
            double targetDistanceSq,
            double eyeDistanceSq,
            float estimatedDamage
    ) {
    }

    /**
     * Immutable summary of one completed shortlist scan.
     *
     * @param bestPlace selected new-anchor candidate, or null
     * @param bestExplode selected existing-anchor candidate (charged or uncharged), or null
     * @param scanned visited cell count before shell filtering
     * @param candidates evaluated shells passing the target-damage gates
     * @param safeCandidates candidates passing both self-damage safety and interaction geometry
     * @param selfDamageRejects target-qualified shells rejected for invalid self-damage, limit or safety
     */
    public record ScanResult(
            AutoAnchorData bestPlace,
            AutoAnchorData bestExplode,
            int scanned,
            int candidates,
            int safeCandidates,
            int selfDamageRejects
    ) {
    }
}
