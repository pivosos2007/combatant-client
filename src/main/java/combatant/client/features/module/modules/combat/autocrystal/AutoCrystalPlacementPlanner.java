/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import combatant.client.util.world.ExplosionDamageUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class AutoCrystalPlacementPlanner {
    private static final double CRYSTAL_MAX_DISTANCE_SQ = 144.0;

    public PlaceScanResult findBestPlace(Context context, LivingEntity target, Vec3 center, int range) {
        AutoCrystalPlaceScanDebug debug = new AutoCrystalPlaceScanDebug();
        if (context == null || target == null || center == null || range < 0) {
            return new PlaceScanResult(null, 0, 0, 0, debug);
        }
        List<AutoCrystalPlaceData> scannedCandidates = getPossibleBlocks(context, target, center, range, debug);
        List<AutoCrystalPlaceData> candidates = scannedCandidates.stream()
                .filter(data -> context.isSafe(data.damage(), data.selfDamage(), data.overrideDamage()))
                .toList();
        AutoCrystalPlaceData best = candidates.isEmpty()
                ? null
                : AutoCrystalSelectionUtil.selectBest(candidates, target, context.minDamage(), context.faceplaceHealth());
        return new PlaceScanResult(
                best,
                scannedCandidates.size(),
                candidates.size(),
                debug.selfDamageRejects(),
                debug
        );
    }

    public BreakScanResult findBestCrystal(Context context, LivingEntity target) {
        if (context == null || target == null) {
            return new BreakScanResult(null, 0, 0);
        }
        List<AutoCrystalCrystalData> scannedCandidates = getPossibleCrystals(context, target);
        List<AutoCrystalCrystalData> candidates = scannedCandidates.stream()
                .filter(data -> context.isSafe(data.damage(), data.selfDamage(), data.overrideDamage()))
                .toList();
        AutoCrystalCrystalData best = candidates.isEmpty()
                ? null
                : AutoCrystalSelectionUtil.selectBest(candidates, target, context.minDamage(), context.faceplaceHealth());
        return new BreakScanResult(best, scannedCandidates.size(), candidates.size());
    }

    public AutoCrystalPlaceData getPlaceData(Context context, BlockPos pos, LivingEntity currentTarget) {
        Vec3 predictedTarget = context != null && currentTarget != null
                ? context.resolvePredictedPosition(currentTarget, context.predictTicks())
                : null;
        return getPlaceData(context, pos, currentTarget, predictedTarget, new AutoCrystalPlaceScanDebug());
    }

    private AutoCrystalCrystalData evaluateCrystal(Context context, LivingEntity currentTarget, EndCrystal crystal) {
        if (context == null) return null;
        LocalPlayer player = context.player();
        if (player == null || currentTarget == null || crystal == null || !crystal.isAlive() || crystal.isRemoved()
                || player.level() == null || crystal.level() != player.level() || currentTarget.level() != player.level()
                || player.level().getEntity(crystal.getId()) != crystal
                || !crystal.isPickable() || !crystal.isAttackable() || crystal.isInvulnerable()
                || !AutoCrystalInteractionUtil.usableCell(player.level(), crystal.blockPosition())
                || context.isDeadCrystal(crystal.getId()) || context.isCrystalBlocked(crystal.getId())) return null;
        Vec3 aim = AutoCrystalInteractionUtil.breakAim(
                player, crystal, context.breakRange(), context.breakWallRange(), context.strictInteractions());
        if (aim == null) return null;

        Vec3 crystalPos = crystal.position();
        float damage = ExplosionDamageUtil.getCrystalDamage(currentTarget, crystalPos, context.predictTicks(), context.ignoreTerrain());
        float selfDamage = ExplosionDamageUtil.getCrystalDamage(player, crystalPos, context.selfPredictTicks(), context.ignoreTerrain());
        if (!Float.isFinite(damage) || !Float.isFinite(selfDamage) || selfDamage < 0) return null;
        boolean overrideDamage = context.shouldOverrideMaxSelfDamage(damage, selfDamage);
        return new AutoCrystalCrystalData(crystal, aim, damage, selfDamage, overrideDamage);
    }

    public AutoCrystalCrystalData attackCandidate(Context context, LivingEntity currentTarget, EndCrystal crystal) {
        AutoCrystalCrystalData data = evaluateCrystal(context, currentTarget, crystal);
        if (data == null || !(context.shouldOverrideMinDamage(currentTarget, data.damage()) || data.damage() > context.minDamage())
                || data.selfDamage() > context.maxSelfDamage() && !data.overrideDamage()
                || !context.isSafe(data.damage(), data.selfDamage(), data.overrideDamage())) return null;
        return data;
    }

    private List<AutoCrystalPlaceData> getPossibleBlocks(
            Context context,
            LivingEntity currentTarget,
            Vec3 center,
            int range,
            AutoCrystalPlaceScanDebug debug
    ) {
        List<AutoCrystalPlaceData> blocks = new ArrayList<>();
        if (context.player() == null || currentTarget == null || center == null) {
            return blocks;
        }

        Vec3 predictedTarget = context.resolvePredictedPosition(currentTarget, context.predictTicks());
        int minX = Mth.floor(center.x - range);
        int minY = Mth.floor(center.y - range);
        int minZ = Mth.floor(center.z - range);
        int maxX = Mth.floor(center.x + range);
        int maxY = Mth.floor(center.y + range);
        int maxZ = Mth.floor(center.z + range);
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    AutoCrystalPlaceData data = getPlaceData(
                            context,
                            new BlockPos(x, y, z),
                            currentTarget,
                            predictedTarget,
                            debug
                    );
                    if (data != null) {
                        blocks.add(data);
                        debug.recordOk();
                    }
                }
            }
        }

        return blocks;
    }

    private List<AutoCrystalCrystalData> getPossibleCrystals(Context context, LivingEntity currentTarget) {
        List<AutoCrystalCrystalData> crystals = new ArrayList<>();
        LocalPlayer player = context.player();
        if (player == null || currentTarget == null) {
            return crystals;
        }

        for (Entity entity : context.entities()) {
            if (!(entity instanceof EndCrystal crystal)) continue;
            AutoCrystalCrystalData data = evaluateCrystal(context, currentTarget, crystal);
            if (data == null) {
                continue;
            }
            if (data.selfDamage() > context.maxSelfDamage() && !data.overrideDamage()) {
                continue;
            }

            crystals.add(data);
        }

        return crystals;
    }

    private AutoCrystalPlaceData getPlaceData(
            Context context,
            BlockPos pos,
            LivingEntity currentTarget,
            Vec3 predictedTarget,
            AutoCrystalPlaceScanDebug debug
    ) {
        LocalPlayer player = context != null ? context.player() : null;
        if (player == null || currentTarget == null || pos == null
                || player.level() == null || currentTarget.level() != player.level()) {
            return null;
        }

        Vec3 crystalVec = AutoCrystalInteractionUtil.crystalVec(pos);
        if (predictedTarget == null || predictedTarget.distanceToSqr(crystalVec) > CRYSTAL_MAX_DISTANCE_SQ) {
            debug.recordTargetDistance();
            return null;
        }

        AutoCrystalPlaceValidationResult placeValidation = context.validatePlaceCrystal(pos, true);
        if (placeValidation != AutoCrystalPlaceValidationResult.OK) {
            debug.recordPlaceValidation(placeValidation);
            return null;
        }

        BlockHitResult interactResult = context.getInteractResult(pos);
        if (interactResult == null) {
            debug.recordInteractFail();
            return null;
        }

        float damage = ExplosionDamageUtil.getCrystalDamage(currentTarget, crystalVec, context.predictTicks(), context.ignoreTerrain());
        float selfDamage = ExplosionDamageUtil.getCrystalDamage(player, crystalVec, context.selfPredictTicks(), context.ignoreTerrain());
        if (!Float.isFinite(damage) || !Float.isFinite(selfDamage) || selfDamage < 0) return null;
        if (debug.recordRawDamage(pos, damage, selfDamage)) {
            // The detailed exposure trace repeats the expensive ray sampling. It is useful
            // only for the highest raw-damage candidate shown in diagnostics, not for every
            // valid block in the scan cube.
            debug.recordRawDamageDebug(ExplosionDamageUtil.debugCrystalDamage(
                    currentTarget,
                    crystalVec,
                    context.predictTicks(),
                    context.ignoreTerrain()
            ));
        }
        boolean overrideDamage = context.shouldOverrideMaxSelfDamage(damage, selfDamage);
        if (!(context.shouldOverrideMinDamage(currentTarget, damage) || damage > context.minDamage())) {
            debug.recordDamageReject();
            return null;
        }
        if (selfDamage > context.maxSelfDamage() && !overrideDamage) {
            debug.recordSelfDamageReject();
            return null;
        }

        return new AutoCrystalPlaceData(pos, interactResult, damage, selfDamage, overrideDamage);
    }

    public interface Context {
        LocalPlayer player();

        Iterable<Entity> entities();

        Vec3 resolvePredictedPosition(LivingEntity entity, int ticks);

        AutoCrystalPlaceValidationResult validatePlaceCrystal(BlockPos pos, boolean calcPhase);

        BlockHitResult getInteractResult(BlockPos pos);

        boolean isDeadCrystal(int id);

        boolean isCrystalBlocked(int id);

        boolean shouldOverrideMinDamage(LivingEntity target, float damage);

        boolean shouldOverrideMaxSelfDamage(float damage, float selfDamage);

        boolean isSafe(float damage, float selfDamage, boolean overrideDamage);

        float minDamage();

        float faceplaceHealth();

        float maxSelfDamage();

        float breakRange();

        float breakWallRange();

        default boolean strictInteractions() {
            return true;
        }

        int predictTicks();

        int selfPredictTicks();

        boolean ignoreTerrain();
    }

    public record PlaceScanResult(
            AutoCrystalPlaceData best,
            int scannedCandidates,
            int safeCandidates,
            int selfDamageRejects,
            AutoCrystalPlaceScanDebug debug
    ) {
    }

    public record BreakScanResult(
            AutoCrystalCrystalData best,
            int scannedCandidates,
            int safeCandidates
    ) {
    }
}
