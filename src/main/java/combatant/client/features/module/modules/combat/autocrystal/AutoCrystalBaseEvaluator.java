/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import combatant.client.util.combat.CombatEntityQuery;
import combatant.client.util.world.ExplosionDamageUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Evaluates a hypothetical obsidian support against the current client-world observation. */
public final class AutoCrystalBaseEvaluator {
    private static final double CRYSTAL_MAX_DISTANCE_SQ = 144.0;
    private static final float BASE_MIN_DAMAGE = 1.5f;

    private AutoCrystalBaseEvaluator() {
    }

    /**
     * Tests empty support and immediate crystal cells and rejects entities blocking the support cell.
     * This is a geometric prefilter, not a proof of crystal placement or server acceptance.
     * @param level current client level, or null
     * @param pos proposed obsidian cell, or null
     * @return whether the position qualifies for further evaluation
     */
    public static boolean canEvaluateBaseAt(ClientLevel level, BlockPos pos) {
        if (!AutoCrystalInteractionUtil.usableCell(level, pos) || !AutoCrystalInteractionUtil.usableCell(level, pos.above())) {
            return false;
        }

        if (!level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())) {
            return false;
        }

        return !CombatEntityQuery.isBlocked(level, new AABB(pos));
    }

    /**
     * Evaluates the prospective support, interaction hit and explosion damage using live context.
     * Applies the same health-safety predicate for scanning and execution-time revalidation;
     * an accepted snapshot is not a reservation and must be revalidated before block use.
     * @param context client-thread world and damage policy, or null
     * @param pos proposed obsidian position in world block coordinates
     * @param currentTarget live target in the same level
     * @return an admissible estimate, or null if geometry, context or damage policy rejects it
     */
    public static AutoCrystalBasePlanner.BaseData getBaseData(Context context, BlockPos pos, LivingEntity currentTarget) {
        if (context == null) return null;
        LocalPlayer player = context.player();
        ClientLevel level = context.level();
        if (player == null || level == null || currentTarget == null || pos == null
                || player.level() != level || currentTarget.level() != level || !player.isAlive() || !currentTarget.isAlive()) {
            return null;
        }

        if (!canEvaluateBaseAt(level, pos)) {
            return null;
        }

        Vec3 crystalVec = AutoCrystalInteractionUtil.crystalVec(pos);
        if (context.resolvePredictedPosition(currentTarget, context.predictTicks()).distanceToSqr(crystalVec) > CRYSTAL_MAX_DISTANCE_SQ) {
            return null;
        }

        BlockHitResult interactResult = AutoCrystalInteractionUtil.getObsidianInteractResult(
                level, player, pos, context.placeRange(), context.wallRange(), context.strictInteractions());
        if (interactResult == null) {
            return null;
        }

        float damage = ExplosionDamageUtil.getCrystalDamage(currentTarget, crystalVec, context.predictTicks(), context.ignoreTerrain(), pos);
        float selfDamage = ExplosionDamageUtil.getCrystalDamage(player, crystalVec, context.selfPredictTicks(), context.ignoreTerrain(), pos);
        if (!Float.isFinite(damage) || !Float.isFinite(selfDamage) || selfDamage < 0.0f || damage < BASE_MIN_DAMAGE) {
            return null;
        }
        boolean overrideDamage = context.shouldOverrideMaxSelfDamage(damage, selfDamage);
        if ((selfDamage > context.maxSelfDamage() && !overrideDamage)
                || !context.isSafe(damage, selfDamage, overrideDamage)) {
            return null;
        }

        return new AutoCrystalBasePlanner.BaseData(pos, interactResult, damage, selfDamage, overrideDamage);
    }

    /** Supplies a coherent client-thread observation and the owning module's damage policy. */
    public interface Context {
        LocalPlayer player();

        ClientLevel level();

        Vec3 resolvePredictedPosition(LivingEntity entity, int ticks);

        boolean shouldOverrideMaxSelfDamage(float damage, float selfDamage);

        /** Applies the owning module's health-safety rule to current damage estimates. */
        boolean isSafe(float damage, float selfDamage, boolean overrideDamage);

        /** Effective block interaction reach in blocks. */
        float placeRange();

        default float wallRange() {
            return 0.0f;
        }

        default boolean strictInteractions() {
            return true;
        }

        float maxSelfDamage();

        /** Prediction horizon for the target, in client ticks. */
        int predictTicks();

        /** Prediction horizon for the local player, in client ticks. */
        int selfPredictTicks();

        boolean ignoreTerrain();
    }
}
