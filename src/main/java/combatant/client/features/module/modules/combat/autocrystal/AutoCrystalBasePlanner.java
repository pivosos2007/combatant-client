/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import combatant.client.util.combat.ExplosionDamageCandidate;
import combatant.client.util.combat.ExplosionDamageRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Ranks hypothetical obsidian support cells for one target and one client-thread scan.
 * The result is a damage estimate and interaction hint, not an accepted placement.
 * Counters describe the most recent invocation; instances are not thread-safe.
 */
public final class AutoCrystalBasePlanner {
    private int lastScanned;
    private int lastCandidates;
    private int lastSafeCandidates;
    private int lastWorthCandidates;
    private int lastDeltaCandidates;

    /**
     * Visits the union of inclusive block-coordinate cubes centered on the supplied positions.
     * Each cell is counted once; geometry, evaluation, safety, worth and damage delta
     * are tested in that order. No world mutation or item interaction is performed here.
     * @param context caller-supplied evaluation and policy for the active observation
     * @param target entity for which damage is estimated
     * @param centers search origins in world coordinates; null elements are skipped
     * @param range nonnegative cube half-width in blocks
     * @param minDamageDelta required improvement passed to the context, in health points
     * @return selected support snapshot, or null when no candidate qualifies
     */
    public BaseData findBest(Context context, LivingEntity target, List<Vec3> centers, int range, float minDamageDelta) {
        lastScanned = 0;
        lastCandidates = 0;
        lastSafeCandidates = 0;
        lastWorthCandidates = 0;
        lastDeltaCandidates = 0;
        if (context == null || target == null || centers == null || centers.isEmpty() || range < 0) return null;

        List<BaseData> candidates = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        for (Vec3 center : centers) {
            if (center == null) continue;
            BlockPos origin = BlockPos.containing(center);
            for (int x = origin.getX() - range; x <= origin.getX() + range; x++) {
                for (int y = origin.getY() - range; y <= origin.getY() + range; y++) {
                    for (int z = origin.getZ() - range; z <= origin.getZ() + range; z++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        if (!visited.add(pos)) continue;
                        lastScanned++;
                        if (!context.canEvaluateBaseAt(pos)) continue;

                        BaseData data = context.getBaseData(pos, target);
                        if (data == null || !AutoCrystalDamageRules.validEstimate(data.damage(), data.selfDamage())) continue;
                        lastCandidates++;
                        if (!context.isSafe(data.selfDamage())) continue;
                        lastSafeCandidates++;
                        if (!context.isWorthBaseDamage(data.damage())) continue;
                        lastWorthCandidates++;
                        if (!context.isEnoughBaseDamageDelta(data.damage(), minDamageDelta)) continue;
                        lastDeltaCandidates++;
                        candidates.add(data);
                    }
                }
            }
        }

        return AutoCrystalSelectionUtil.rank(candidates, data -> true, 0f, ExplosionDamageRules.health(target));
    }

    public int lastScanned() {
        return lastScanned;
    }

    public int lastCandidates() {
        return lastCandidates;
    }

    public int lastSafeCandidates() {
        return lastSafeCandidates;
    }

    public int lastWorthCandidates() {
        return lastWorthCandidates;
    }

    public int lastDeltaCandidates() {
        return lastDeltaCandidates;
    }

    /** Evaluation and thresholds for a single scan; callers must preserve a coherent target and world. */
    public interface Context {
        boolean canEvaluateBaseAt(BlockPos pos);

        BaseData getBaseData(BlockPos pos, LivingEntity target);

        boolean isSafe(float selfDamage);

        boolean hasCurrentCrystalPlan();

        float currentCrystalDamage();

        boolean isWorthBaseDamage(float damage);

        boolean isEnoughBaseDamageDelta(float damage, float minDamageDelta);
    }

    /**
     * Snapshot of a possible support placement and the predicted explosion damage if used.
     * @param position intended obsidian cell in world coordinates
     * @param hitResult proposed block interaction, which may become invalid before execution
     * @param damage estimated target damage in health points
     * @param selfDamage estimated local-player damage in health points
     */
    public record BaseData(
            BlockPos position,
            BlockHitResult hitResult,
            float damage,
            float selfDamage
    ) implements ExplosionDamageCandidate {
    }
}
