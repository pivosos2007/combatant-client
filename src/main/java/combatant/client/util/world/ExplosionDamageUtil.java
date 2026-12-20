/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import combatant.client.util.entity.simulation.PositionExtrapolation;
import combatant.client.util.player.effect.StatusEffectAccess;
import combatant.client.util.player.simulation.PlayerSimulationCache;

public enum ExplosionDamageUtil {
    ;

    private static final float CRYSTAL_POWER = 6.0f;
    private static final int MAX_EXPOSURE_TOTAL_SAMPLES = 384;
    private static final int MIN_CAPPED_SAMPLES_PER_AXIS = 2;
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };

    public static float getCrystalDamage(LivingEntity entity,
                                         Vec3 explosionPos,
                                         int predictedTicks,
                                         boolean ignoreTerrain) {
        return getExplosionDamage(entity, explosionPos, CRYSTAL_POWER, predictedTicks, ignoreTerrain);
    }

    public static float getCrystalDamage(LivingEntity entity,
                                         Vec3 explosionPos,
                                         int predictedTicks,
                                         boolean ignoreTerrain,
                                         BlockPos ghostObsidianPos) {
        return getExplosionDamage(entity, explosionPos, CRYSTAL_POWER, predictedTicks, ignoreTerrain, ghostObsidianPos);
    }

    public static DamageDebug debugCrystalDamage(LivingEntity entity,
                                                 Vec3 explosionPos,
                                                 int predictedTicks,
                                                 boolean ignoreTerrain) {
        return calculateExplosionDamage(entity, explosionPos, CRYSTAL_POWER, predictedTicks, ignoreTerrain, null, null, null);
    }

    public static DamageDebug debugCrystalDamage(LivingEntity entity,
                                                 Vec3 explosionPos,
                                                 int predictedTicks,
                                                 boolean ignoreTerrain,
                                                 BlockPos ghostObsidianPos) {
        return calculateExplosionDamage(entity, explosionPos, CRYSTAL_POWER, predictedTicks, ignoreTerrain, ghostObsidianPos, null, null);
    }

    public static float getExplosionDamage(LivingEntity entity,
                                           Vec3 explosionPos,
                                           float power,
                                           int predictedTicks,
                                           boolean ignoreTerrain) {
        return calculateExplosionDamage(entity, explosionPos, power, predictedTicks, ignoreTerrain, null, null, null).finalDamage();
    }

    public static float getExplosionDamage(LivingEntity entity,
                                           Vec3 explosionPos,
                                           float power,
                                           int predictedTicks,
                                           boolean ignoreTerrain,
                                           BlockPos ghostObsidianPos) {
        return calculateExplosionDamage(entity, explosionPos, power, predictedTicks, ignoreTerrain, ghostObsidianPos, null, null).finalDamage();
    }

    /** Client-thread batch for one observation; do not retain across ticks or entity mutations. */
    public static final class CrystalDamageQuery {
        private final LivingEntity entity;
        private final AABB box;
        private final Vec3 distanceOrigin;
        private final boolean ignoreTerrain;

        private CrystalDamageQuery(LivingEntity entity, int predictedTicks, boolean ignoreTerrain) {
            this.entity = entity;
            this.box = getPredictedBox(entity, predictedTicks);
            this.distanceOrigin = predictedTicks <= 0 ? entity.position() : predictedFeet(box);
            this.ignoreTerrain = ignoreTerrain;
        }

        /** Returns zero when the unoccluded damage cannot reach the requested threshold. */
        public float damageWithCutoff(Vec3 explosionPos, double minimumDamage) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || entity.level() != mc.level || entity.isInvulnerable()
                    || explosionPos == null || !isFiniteVec3(explosionPos)) return 0.0f;
            return calculatePreparedDamage(entity, explosionPos, CRYSTAL_POWER, box,
                    distanceOrigin.distanceToSqr(explosionPos), ignoreTerrain, null, null, null, minimumDamage, false).finalDamage();
        }
    }

    public static CrystalDamageQuery prepareCrystalDamage(LivingEntity entity, int predictedTicks, boolean ignoreTerrain) {
        return new CrystalDamageQuery(entity, predictedTicks, ignoreTerrain);
    }

    private static DamageDebug calculateExplosionDamage(LivingEntity entity,
                                                        Vec3 explosionPos,
                                                        float power,
                                                        int predictedTicks,
                                                        boolean ignoreTerrain,
                                                        BlockPos ghostObsidianPos,
                                                        BlockPos clearedFirst, BlockPos clearedSecond) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || entity == null || explosionPos == null)
            return emptyDebug("null", null, 0.0);
        if (entity.isInvulnerable()) return emptyDebug("invulnerable", entity.getBoundingBox(), 0.0);
        if (!Float.isFinite(power) || power <= 0.0f || !isFiniteVec3(explosionPos)) {
            return emptyDebug("invalid", entity.getBoundingBox(), 0.0);
        }

        AABB box = getPredictedBox(entity, predictedTicks);
        return calculatePreparedDamage(entity, explosionPos, power, box,
                getExposureDistanceSq(entity, box, explosionPos, predictedTicks), ignoreTerrain,
                ghostObsidianPos, clearedFirst, clearedSecond, 0.0, true);
    }

    private static DamageDebug calculatePreparedDamage(LivingEntity entity, Vec3 explosionPos,
                                                        float power, AABB box, double distanceToExplosionSq,
                                                        boolean ignoreTerrain, BlockPos ghostObsidianPos,
                                                        BlockPos clearedFirst, BlockPos clearedSecond,
                                                        double minimumDamage, boolean debug) {
        if (!Float.isFinite(power) || power <= 0.0f
                || !isFiniteVec3(explosionPos) || !isFiniteBox(box)
                || !Double.isFinite(distanceToExplosionSq) || distanceToExplosionSq < 0.0) {
            return emptyDebug("invalid", box, Double.isFinite(distanceToExplosionSq) ? distanceToExplosionSq : 0.0);
        }
        if (!intersectsExplosionRange(explosionPos, box, power)) {
            return emptyDebug("range_box", box, entity.distanceToSqr(explosionPos));
        }

        double explosionDiameter = power * 2.0f;
        if (distanceToExplosionSq > explosionDiameter * explosionDiameter) {
            return new DamageDebug("distance", 0.0f, 1.0, 0.0, 0.0f, 0.0f, 0.0f, 0.0f, distanceToExplosionSq, box, 0, 0, null, null, null, false, false);
        }

        double distanceDecay = 1.0 - (Math.sqrt(distanceToExplosionSq) / explosionDiameter);
        if (!Double.isFinite(distanceDecay) || distanceDecay < 0.0) {
            return emptyDebug("distance", box, distanceToExplosionSq);
        }
        if (minimumDamage > 0.0) {
            // The cutoff must remain an upper bound even for nonstandard effect amplifiers.
            var resistance = StatusEffectAccess.get(entity, MobEffects.RESISTANCE);
            if (entity.getArmorValue() >= 0 && (resistance == null
                    || resistance.getAmplifier() >= 0 && resistance.getAmplifier() < Integer.MAX_VALUE / 5)
                    && applyDifficulty(rawDamage(distanceDecay, explosionDiameter)) < minimumDamage) {
                return emptyDebug("below_threshold", box, distanceToExplosionSq);
            }
        }
        ExposureDebug exposureDebug = getExposure(entity, explosionPos, box, ignoreTerrain, ghostObsidianPos, clearedFirst, clearedSecond, debug);
        float exposure = exposureDebug.exposure();
        double impact = exposure * distanceDecay;
        if (!Double.isFinite(impact) || impact < 0.0) {
            return new DamageDebug(
                    "impact",
                    exposure,
                    distanceDecay,
                    impact,
                    0.0f,
                    0.0f,
                    0.0f,
                    0.0f,
                    distanceToExplosionSq,
                    box,
                    exposureDebug.clearRays(),
                    exposureDebug.totalRays(),
                    exposureDebug.blockerSample(),
                    exposureDebug.blockerPos(),
                    exposureDebug.blockerBlock(),
                    exposureDebug.blockerAtSampleCell(),
                    exposureDebug.blockerAtExplosionCell()
            );
        }

        float preDamage = rawDamage(impact, explosionDiameter);
        float difficultyDamage = applyDifficulty(preDamage);
        float armorDamage = applyArmorReduction(entity, difficultyDamage);
        float resistanceDamage = applyResistanceReduction(entity, armorDamage);
        float finalDamage = Math.max(applyProtectionReduction(entity, resistanceDamage), 0.0f);
        return new DamageDebug(
                "ok",
                exposure,
                distanceDecay,
                impact,
                preDamage,
                armorDamage,
                resistanceDamage,
                finalDamage,
                distanceToExplosionSq,
                box,
                exposureDebug.clearRays(),
                exposureDebug.totalRays(),
                exposureDebug.blockerSample(),
                exposureDebug.blockerPos(),
                exposureDebug.blockerBlock(),
                exposureDebug.blockerAtSampleCell(),
                exposureDebug.blockerAtExplosionCell()
        );
    }

    static float rawDamage(double impact, double diameter) {
        if (!Double.isFinite(impact) || !Double.isFinite(diameter) || impact < 0.0 || diameter <= 0.0) {
            return 0.0f;
        }
        double raw = ((impact * impact + impact) / 2.0) * 7.0 * diameter + 1.0;
        return raw <= Float.MAX_VALUE ? (float) raw : 0.0f;
    }

    private static boolean isFiniteVec3(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static boolean isFiniteBox(AABB box) {
        return box != null
                && Double.isFinite(box.minX) && Double.isFinite(box.minY) && Double.isFinite(box.minZ)
                && Double.isFinite(box.maxX) && Double.isFinite(box.maxY) && Double.isFinite(box.maxZ);
    }

    private static boolean intersectsExplosionRange(Vec3 explosionPos, AABB box, float power) {
        if (!isFiniteVec3(explosionPos) || !isFiniteBox(box) || !Float.isFinite(power) || power <= 0.0f) {
            return false;
        }
        double maxDist = power * 2.0;
        return new AABB(
                Mth.floor(explosionPos.x - maxDist - 1.0),
                Mth.floor(explosionPos.y - maxDist - 1.0),
                Mth.floor(explosionPos.z - maxDist - 1.0),
                Mth.floor(explosionPos.x + maxDist + 1.0),
                Mth.floor(explosionPos.y + maxDist + 1.0),
                Mth.floor(explosionPos.z + maxDist + 1.0)
        ).intersects(box);
    }

    static Vec3 predictedFeet(AABB box) {
        return new Vec3((box.minX + box.maxX) * 0.5, box.minY, (box.minZ + box.maxZ) * 0.5);
    }

    private static double getExposureDistanceSq(LivingEntity entity, AABB box, Vec3 explosionPos, int predictedTicks) {
        if (predictedTicks <= 0) {
            return entity.distanceToSqr(explosionPos);
        }

        return predictedFeet(box).distanceToSqr(explosionPos);
    }

    private static AABB getPredictedBox(LivingEntity entity, int predictedTicks) {
        if (entity == null) {
            return AABB.unitCubeFromLowerCorner(Vec3.ZERO);
        }

        if (predictedTicks <= 0) {
            return entity.getBoundingBox();
        }

        if (entity instanceof Player player) {
            PlayerSimulationCache.SimulatedPlayerCache simulation = resolveSimulation(player);
            if (simulation != null) {
                PlayerSimulationCache.SimulatedPlayerSnapshot snapshot = simulation.getSnapshotAt(predictedTicks);
                if (snapshot != null) return snapshot.motion().bounds();
            }
        }

        return PositionExtrapolation.getBestForEntity(entity).getBoxInTicks(predictedTicks);
    }

    private static PlayerSimulationCache.SimulatedPlayerCache resolveSimulation(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && player == mc.player) {
            return PlayerSimulationCache.getSimulationForLocalPlayer();
        }
        return PlayerSimulationCache.getSimulationForOtherPlayers(player);
    }

    private static DamageDebug emptyDebug(String reason, AABB box, double distanceSq) {
        return new DamageDebug(reason, 0.0f, 0.0, 0.0, 0.0f, 0.0f, 0.0f, 0.0f, distanceSq, box, 0, 0, null, null, null, false, false);
    }

    private static ExposureDebug getExposure(LivingEntity entity, Vec3 source, AABB box,
                                             boolean ignoreTerrain, BlockPos ghostObsidianPos,
                                             BlockPos clearedFirst, BlockPos clearedSecond, boolean debug) {
        return getExposureToExplosion(entity, source, box, ignoreTerrain ? 600.0f : null,
                ghostObsidianPos, clearedFirst, clearedSecond, debug);
    }

    private static ExposureDebug getExposureToExplosion(LivingEntity entity, Vec3 source, AABB box,
                                                        Float maxBlastResistance, BlockPos ghostObsidianPos,
                                                        BlockPos clearedFirst, BlockPos clearedSecond, boolean debug) {
        if (!isFiniteVec3(source) || !isFiniteBox(box)) {
            return new ExposureDebug(0.0f, 0, 0, null, null, null, false, false);
        }
        double sizeX = box.maxX - box.minX;
        double sizeY = box.maxY - box.minY;
        double sizeZ = box.maxZ - box.minZ;
        if (!Double.isFinite(sizeX) || !Double.isFinite(sizeY) || !Double.isFinite(sizeZ)
                || sizeX < 0.0 || sizeY < 0.0 || sizeZ < 0.0) {
            return new ExposureDebug(0.0f, 0, 0, null, null, null, false, false);
        }
        double stepX = 1.0 / (sizeX * 2.0 + 1.0);
        double stepY = 1.0 / (sizeY * 2.0 + 1.0);
        double stepZ = 1.0 / (sizeZ * 2.0 + 1.0);
        double offsetX = (1.0 - Math.floor(1.0 / stepX) * stepX) / 2.0;
        double offsetZ = (1.0 - Math.floor(1.0 / stepZ) * stepZ) / 2.0;

        if (!Double.isFinite(stepX) || !Double.isFinite(stepY) || !Double.isFinite(stepZ)
                || stepX <= 0.0 || stepY <= 0.0 || stepZ <= 0.0) {
            return new ExposureDebug(0.0f, 0, 0, null, null, null, false, false);
        }

        int sampleCountX = estimateSampleCount(sizeX);
        int sampleCountY = estimateSampleCount(sizeY);
        int sampleCountZ = estimateSampleCount(sizeZ);
        long estimatedTotalSamples = estimateTotalSamples(sampleCountX, sampleCountY, sampleCountZ);

        if (estimatedTotalSamples > MAX_EXPOSURE_TOTAL_SAMPLES) {
            return getExposureToExplosionCapped(
                    entity,
                    source,
                    box,
                    maxBlastResistance,
                    sampleCountX,
                    sampleCountY,
                    sampleCountZ,
                    estimatedTotalSamples,
                    ghostObsidianPos, clearedFirst, clearedSecond, debug
            );
        }

        net.minecraft.world.phys.shapes.CollisionContext shapeContext = net.minecraft.world.phys.shapes.CollisionContext.withPosition(entity, box.minY);
        int hits = 0;
        int total = 0;
        Vec3 firstBlockedSample = null;
        BlockPos firstBlockedPos = null;
        String firstBlockedBlock = null;
        boolean blockedAtSampleCell = false;
        boolean blockedAtExplosionCell = false;

        for (double x = 0.0; x <= 1.0; x += stepX) {
            for (double y = 0.0; y <= 1.0; y += stepY) {
                for (double z = 0.0; z <= 1.0; z += stepZ) {
                    double sampleX = Mth.lerp(x, box.minX, box.maxX);
                    double sampleY = Mth.lerp(y, box.minY, box.maxY);
                    double sampleZ = Mth.lerp(z, box.minZ, box.maxZ);
                    Vec3 sample = new Vec3(sampleX + offsetX, sampleY, sampleZ + offsetZ);
                    BlockHitResult hitResult = raycast(new ClipContext(
                            sample,
                            source,
                            ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE,
                            shapeContext
                    ), maxBlastResistance, ghostObsidianPos, clearedFirst, clearedSecond);
                    if (hitResult.getType() == HitResult.Type.MISS) {
                        hits++;
                    } else if (debug && firstBlockedPos == null) {
                        firstBlockedSample = sample;
                        firstBlockedPos = hitResult.getBlockPos();
                        firstBlockedBlock = getBlockDebugName(hitResult.getBlockPos(), ghostObsidianPos);
                        blockedAtSampleCell = hitResult.getBlockPos().equals(BlockPos.containing(sample));
                        blockedAtExplosionCell = hitResult.getBlockPos().equals(BlockPos.containing(source));
                    }
                    total++;
                }
            }
        }

        return new ExposureDebug(
                total <= 0 ? 0.0f : (float) hits / (float) total,
                hits,
                total,
                firstBlockedSample,
                firstBlockedPos,
                firstBlockedBlock,
                blockedAtSampleCell,
                blockedAtExplosionCell
        );
    }

    private static ExposureDebug getExposureToExplosionCapped(LivingEntity entity,
                                                              Vec3 source,
                                                              AABB box,
                                                              Float maxBlastResistance,
                                                              int baseCountX,
                                                              int baseCountY,
                                                              int baseCountZ,
                                                              long estimatedTotalSamples,
                                                              BlockPos ghostObsidianPos,
                                                              BlockPos clearedFirst, BlockPos clearedSecond,
                                                              boolean debug) {
        int sampleCountX = baseCountX;
        int sampleCountY = baseCountY;
        int sampleCountZ = baseCountZ;

        double scale = Math.cbrt((double) MAX_EXPOSURE_TOTAL_SAMPLES / (double) Math.max(1L, estimatedTotalSamples));
        sampleCountX = clampSampleCount((int) Math.round(sampleCountX * scale), baseCountX);
        sampleCountY = clampSampleCount((int) Math.round(sampleCountY * scale), baseCountY);
        sampleCountZ = clampSampleCount((int) Math.round(sampleCountZ * scale), baseCountZ);

        // Jump each axis straight to its cap; decrementing one step per iteration
        // takes millions of passes for extreme base counts.
        sampleCountX = capAxisCount(sampleCountX, sampleCountY, sampleCountZ);
        sampleCountY = capAxisCount(sampleCountY, sampleCountX, sampleCountZ);
        sampleCountZ = capAxisCount(sampleCountZ, sampleCountX, sampleCountY);

        while (estimateTotalSamples(sampleCountX, sampleCountY, sampleCountZ) > MAX_EXPOSURE_TOTAL_SAMPLES) {
            if (sampleCountX >= sampleCountY && sampleCountX >= sampleCountZ && sampleCountX > MIN_CAPPED_SAMPLES_PER_AXIS) {
                sampleCountX--;
            } else if (sampleCountY >= sampleCountZ && sampleCountY > MIN_CAPPED_SAMPLES_PER_AXIS) {
                sampleCountY--;
            } else if (sampleCountZ > MIN_CAPPED_SAMPLES_PER_AXIS) {
                sampleCountZ--;
            } else {
                break;
            }
        }

        net.minecraft.world.phys.shapes.CollisionContext shapeContext = net.minecraft.world.phys.shapes.CollisionContext.withPosition(entity, box.minY);
        int hits = 0;
        int total = 0;
        Vec3 firstBlockedSample = null;
        BlockPos firstBlockedPos = null;
        String firstBlockedBlock = null;
        boolean blockedAtSampleCell = false;
        boolean blockedAtExplosionCell = false;

        for (int x = 0; x < sampleCountX; x++) {
            for (int y = 0; y < sampleCountY; y++) {
                for (int z = 0; z < sampleCountZ; z++) {
                    Vec3 sample = new Vec3(
                            sampleCoordinate(box.minX, box.maxX, x, sampleCountX),
                            sampleCoordinate(box.minY, box.maxY, y, sampleCountY),
                            sampleCoordinate(box.minZ, box.maxZ, z, sampleCountZ)
                    );

                    BlockHitResult hitResult = raycast(new ClipContext(
                            sample,
                            source,
                            ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE,
                            shapeContext
                    ), maxBlastResistance, ghostObsidianPos, clearedFirst, clearedSecond);
                    if (hitResult.getType() == HitResult.Type.MISS) {
                        hits++;
                    } else if (debug && firstBlockedPos == null) {
                        firstBlockedSample = sample;
                        firstBlockedPos = hitResult.getBlockPos();
                        firstBlockedBlock = getBlockDebugName(hitResult.getBlockPos(), ghostObsidianPos);
                        blockedAtSampleCell = hitResult.getBlockPos().equals(BlockPos.containing(sample));
                        blockedAtExplosionCell = hitResult.getBlockPos().equals(BlockPos.containing(source));
                    }
                    total++;
                }
            }
        }

        return new ExposureDebug(
                total <= 0 ? 0.0f : (float) hits / (float) total,
                hits,
                total,
                firstBlockedSample,
                firstBlockedPos,
                firstBlockedBlock,
                blockedAtSampleCell,
                blockedAtExplosionCell
        );
    }

    static int estimateSampleCount(double size) {
        if (!Double.isFinite(size) || size <= 0.0) {
            return 2;
        }
        double samples = Math.floor(size * 2.0 + 1.0) + 1.0;
        if (!Double.isFinite(samples) || samples >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return Math.max(2, (int) samples);
    }

    static long estimateTotalSamples(int countX, int countY, int countZ) {
        if (countX <= 0 || countY <= 0 || countZ <= 0) {
            return 0L;
        }
        if (countX > Long.MAX_VALUE / countY) {
            return Long.MAX_VALUE;
        }
        long xy = (long) countX * countY;
        if (xy > Long.MAX_VALUE / countZ) {
            return Long.MAX_VALUE;
        }
        return xy * countZ;
    }

    private static int clampSampleCount(int proposed, int original) {
        return Math.max(MIN_CAPPED_SAMPLES_PER_AXIS, Math.min(original, proposed));
    }

    private static int capAxisCount(int axisCount, int otherCountA, int otherCountB) {
        long otherProduct = estimateTotalSamples(1, otherCountA, otherCountB);
        if (otherProduct <= 0L) {
            return axisCount;
        }
        long allowed = MAX_EXPOSURE_TOTAL_SAMPLES / otherProduct;
        if (allowed >= axisCount) {
            return axisCount;
        }
        return (int) Math.max(MIN_CAPPED_SAMPLES_PER_AXIS, allowed);
    }

    private static double sampleCoordinate(double min, double max, int index, int total) {
        if (total <= 1) {
            return min * 0.5 + max * 0.5;
        }
        double t = (index + 0.5) / total;
        return Mth.lerp(t, min, max);
    }

    /**
     * Models an explosion after removal of one cell, without mutating the local world.
     * @param entity damage recipient
     * @param explosionPos blast origin
     * @param power explosion power
     * @param predictedTicks prediction horizon in client ticks
     * @param cleared cell treated as empty for exposure rays, or null
     * @return modeled damage
     */
    public static float getExplosionDamageThroughClearedCell(LivingEntity entity,
                                                             Vec3 explosionPos,
                                                             float power,
                                                             int predictedTicks,
                                                             BlockPos cleared) {
        return getExplosionDamageThroughClearedCells(entity, explosionPos, power, predictedTicks, cleared, null);
    }

    /**
     * Models exposure after up to two cells have been removed, as for both
     * halves of an exploding bed. The exclusions belong to this calculation;
     * callers do not mutate a shared raycast override or the world.
     * @param entity damage recipient
     * @param explosionPos blast origin
     * @param power explosion power
     * @param predictedTicks prediction horizon in client ticks
     * @param clearedFirst first empty cell, or null
     * @param clearedSecond second empty cell, or null
     * @return modeled damage with excluded block/fluid shapes
     */
    public static float getExplosionDamageThroughClearedCells(LivingEntity entity, Vec3 explosionPos,
                                                              float power, int predictedTicks,
                                                              BlockPos clearedFirst, BlockPos clearedSecond) {
        return calculateExplosionDamage(entity, explosionPos, power, predictedTicks, false,
                null, clearedFirst, clearedSecond).finalDamage();
    }

    private static BlockHitResult raycast(ClipContext context, Float maxBlastResistance,
                                          BlockPos ghostObsidianPos, BlockPos clearedFirst, BlockPos clearedSecond) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            return BlockHitResult.miss(context.getTo(), Direction.getApproximateNearest(0.0, 0.0, 1.0), BlockPos.containing(context.getTo()));
        }

        return BlockGetter.traverseBlocks(context.getFrom(), context.getTo(), context, (innerContext, blockPos) -> {
            boolean ghostBlock = ghostObsidianPos != null && blockPos.equals(ghostObsidianPos);
            boolean cleared = (clearedFirst != null && blockPos.equals(clearedFirst))
                    || (clearedSecond != null && blockPos.equals(clearedSecond));
            var state = ghostBlock
                    ? net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState()
                    : cleared ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                    : mc.level.getBlockState(blockPos);
            var fluidState = ghostBlock || cleared
                    ? Fluids.EMPTY.defaultFluidState()
                    : mc.level.getFluidState(blockPos);
            if (maxBlastResistance != null && state.getBlock().getExplosionResistance() < maxBlastResistance) {
                state = net.minecraft.world.level.block.Blocks.VOID_AIR.defaultBlockState();
            }
            if (maxBlastResistance != null && fluidState.getExplosionResistance() < maxBlastResistance) {
                fluidState = Fluids.EMPTY.defaultFluidState();
            }

            Vec3 start = innerContext.getFrom();
            Vec3 end = innerContext.getTo();
            var blockShape = innerContext.getBlockShape(state, mc.level, blockPos);
            var blockHit = mc.level.clipWithInteractionOverride(start, end, blockPos, blockShape, state);
            var fluidShape = innerContext.getFluidShape(fluidState, mc.level, blockPos);
            var fluidHit = fluidShape.clip(start, end, blockPos);
            double blockDistance = blockHit == null ? Double.MAX_VALUE : start.distanceToSqr(blockHit.getLocation());
            double fluidDistance = fluidHit == null ? Double.MAX_VALUE : start.distanceToSqr(fluidHit.getLocation());
            return blockDistance <= fluidDistance ? blockHit : fluidHit;
        }, innerContext -> {
            Vec3 diff = innerContext.getFrom().subtract(innerContext.getTo());
            return BlockHitResult.miss(innerContext.getTo(), Direction.getApproximateNearest(diff.x, diff.y, diff.z), BlockPos.containing(innerContext.getTo()));
        });
    }

    private static String getBlockDebugName(BlockPos pos, BlockPos ghostObsidianPos) {
        Minecraft mc = Minecraft.getInstance();
        if (ghostObsidianPos != null && ghostObsidianPos.equals(pos)) {
            return BuiltInRegistries.BLOCK.getKey(net.minecraft.world.level.block.Blocks.OBSIDIAN).toString();
        }
        if (mc == null || mc.level == null || pos == null) {
            return null;
        }
        return BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock()).toString();
    }

    private static float applyDifficulty(float damage) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return damage;

        return switch (mc.level.getDifficulty()) {
            case EASY -> Math.min(damage / 2.0f + 1.0f, damage);
            case HARD -> damage * 1.5f;
            default -> damage;
        };
    }

    private static float applyArmorReduction(LivingEntity entity, float damage) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return damage;

        DamageSource source = Explosion.getDefaultDamageSource(mc.level, mc.player);
        float armor = entity.getArmorValue();
        float toughness = (float) entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        return CombatRules.getDamageAfterAbsorb(entity, damage, source, armor, toughness);
    }

    private static float applyResistanceReduction(LivingEntity entity, float damage) {
        MobEffectInstance resistance = StatusEffectAccess.get(entity, MobEffects.RESISTANCE);
        if (resistance == null) return damage;
        int reduced = 25 - (resistance.getAmplifier() + 1) * 5;
        return Math.max(damage * reduced / 25.0f, 0.0f);
    }

    private static float applyProtectionReduction(LivingEntity entity, float damage) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || damage <= 0.0f) return Math.max(damage, 0.0f);
        float protection = getProtectionAmount(entity);
        return protection > 0.0f ? CombatRules.getDamageAfterMagicAbsorb(damage, protection) : damage;
    }

    private static float getProtectionAmount(LivingEntity entity) {
        float total = 0.0f;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            total += getProtectionAmount(entity.getItemBySlot(slot));
        }
        return total;
    }

    private static float getProtectionAmount(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || stack == null || stack.isEmpty()) return 0.0f;
        return getEnchantmentLevel(Enchantments.BLAST_PROTECTION, stack) * 2.0f
                + getEnchantmentLevel(Enchantments.PROTECTION, stack);
    }

    private static int getEnchantmentLevel(ResourceKey<Enchantment> key, ItemStack stack) {
        Holder<Enchantment> entry = getEnchantmentEntry(key);
        return entry != null ? EnchantmentHelper.getItemEnchantmentLevel(entry, stack) : 0;
    }

    private static Holder<Enchantment> getEnchantmentEntry(ResourceKey<Enchantment> key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || key == null) return null;

        Registry<Enchantment> registry = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Enchantment enchantment = registry.getValue(key);
        return enchantment != null ? registry.wrapAsHolder(enchantment) : null;
    }

    public record DamageDebug(
            String reason,
            float exposure,
            double distanceFactor,
            double impact,
            float preDamage,
            float postArmorDamage,
            float postResistanceDamage,
            float finalDamage,
            double distanceSq,
            AABB box,
            int clearRays,
            int totalRays,
            Vec3 blockerSample,
            BlockPos blockerPos,
            String blockerBlock,
            boolean blockerAtSampleCell,
            boolean blockerAtExplosionCell
    ) {
    }

    private record ExposureDebug(
            float exposure,
            int clearRays,
            int totalRays,
            Vec3 blockerSample,
            BlockPos blockerPos,
            String blockerBlock,
            boolean blockerAtSampleCell,
            boolean blockerAtExplosionCell
    ) {
    }
}
