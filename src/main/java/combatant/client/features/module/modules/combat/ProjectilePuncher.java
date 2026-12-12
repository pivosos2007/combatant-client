/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;


import combatant.client.config.CommonSetting;
import combatant.client.util.aiming.features.processors.RotationProcessor;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.data.RotationWithVector;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.aiming.features.processors.anglesmooth.AngleSmooth;
import combatant.client.util.aiming.features.processors.anglesmooth.impl.LinearAngleSmooth;
import combatant.client.util.aiming.features.processors.anglesmooth.impl.SigmoidAngleSmooth;
import combatant.client.util.aiming.features.processors.anglesmooth.impl.SmartAngleSmooth;
import combatant.client.util.aiming.features.processors.anglesmooth.impl.SpookyAngleSmooth;
import combatant.client.util.aiming.preference.LeastDifferencePreference;
import combatant.client.util.aiming.preference.RotationPreference;
import combatant.client.util.aiming.raytrace.RotationRaytrace;
import combatant.client.util.click.ClickScheduler;
import combatant.client.util.raycast.RaycastUtil;
import combatant.client.util.target.TargetingUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import combatant.client.util.combat.AttackUtil;

@ModuleInfo(
        id = "projectilepuncher",
        displayName = "ProjectilePuncher",
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.PROTECT,
        description = "module.projectilepuncher.description")
public final class ProjectilePuncher extends Module {

    private static final String PROJECTILE_FIREBALL = "fireball";
    private static final String PROJECTILE_SHULKER_BULLET = "shulker_bullet";
    private static final String PROJECTILE_WIND_CHARGE = "wind_charge";
    private static final String PROJECTILE_BREEZE_WIND_CHARGE = "breeze_wind_charge";
    private static final int ROTATION_PRIORITY = 10;
    private final Minecraft mc = Minecraft.getInstance();
    @CommonSetting({"combat.range", "target_range", "range"})
    private final NumberValue<Double> range =
            num("projectilePuncherRange", "range", 3.0, 2.0, 6.0);
    @CommonSetting("combat.wall_range")
    private final NumberValue<Double> wallRange =
            num("projectilePuncherWallRange", "wall_range", 0.0, 0.0, 6.0);
    @CommonSetting("items.projectiles")
    private final OptionGroupValue projectiles =
            group(
                            "projectilePuncherProjectiles",
                            "projectiles",
                            projectileDefaults()
                    );
    @CommonSetting({"interaction.ignore_open_inventory", "ignore_open_inventory"})
    private final BooleanValue ignoreOpenInventory =
            bool("projectilePuncherIgnoreOpenInventory", "ignore_open_inventory", true);
    @CommonSetting("combat.raycast")
    private final EnumValue<KillAura.RaycastMode> raycast =
            enumSetting("projectilePuncherRaycast", "raycast", KillAura.RaycastMode.STRICT, KillAura.RaycastMode.values());
    @CommonSetting("rotation.rotation_timing")
    private final EnumValue<KillAura.RotationTiming> rotationTiming =
            enumSetting("projectilePuncherRotationTiming", "rotation_timing", KillAura.RotationTiming.NORMAL, KillAura.RotationTiming.values());
    @CommonSetting("rotation.movement_correction")
    private final EnumValue<MovementCorrection> movementCorrection =
            enumSetting("projectilePuncherMovementCorrection", "movement_correction", MovementCorrection.STRICT, MovementCorrection.values());
    @CommonSetting("rotation.rotation_mode")
    private final EnumValue<KillAura.AngleSmoothMode> rotationMode =
            enumSetting("projectilePuncherRotationMode", "rotation_mode", KillAura.AngleSmoothMode.SMART, KillAura.AngleSmoothMode.values());
    @CommonSetting("rotation.rotation_reset_ticks")
    private final NumberValue<Integer> rotationResetTicks =
            num("projectilePuncherRotationResetTicks", "rotation_reset_ticks", 2, 1, 20);
    @CommonSetting("rotation.rotation_reset_threshold")
    private final NumberValue<Float> rotationResetThreshold =
            num("projectilePuncherRotationResetThreshold", "rotation_reset_threshold", 2.0f, 0.1f, 15.0f);
    @CommonSetting("rotation.rotation_through_walls")
    private final BooleanValue rotationThroughWalls =
            bool("projectilePuncherRotationThroughWalls", "rotation_through_walls", false);
    private final NumberValue<Integer> predictTicks =
            num(
                    "projectilePuncherPredictTicks",
                    "predict_ticks",
                    1,
                    0,
                    5
            );
    @CommonSetting("combat.cps_min")
    private final NumberValue<Integer> cpsMin =
            num("projectilePuncherCpsMin", "cps_min", 20, 1, 20);
    @CommonSetting("combat.cps_max")
    private final NumberValue<Integer> cpsMax =
            num("projectilePuncherCpsMax", "cps_max", 20, 1, 20);
    private final ClickScheduler clicker = new ClickScheduler(cpsMin.get(), cpsMax.get());
    @CommonSetting("rotation.anglesmooth.horizontal_min")
    private final NumberValue<Float> linearHorMin =
            visibleWhen(num("projectilePuncherLinearHorizontalMin", "linear_horizontal_min", 180f, 0f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.LINEAR);
    @CommonSetting("rotation.anglesmooth.horizontal_max")
    private final NumberValue<Float> linearHorMax =
            visibleWhen(num("projectilePuncherLinearHorizontalMax", "linear_horizontal_max", 180f, 0f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.LINEAR);
    @CommonSetting("rotation.anglesmooth.vertical_min")
    private final NumberValue<Float> linearVertMin =
            visibleWhen(num("projectilePuncherLinearVerticalMin", "linear_vertical_min", 180f, 0f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.LINEAR);
    @CommonSetting("rotation.anglesmooth.vertical_max")
    private final NumberValue<Float> linearVertMax =
            visibleWhen(num("projectilePuncherLinearVerticalMax", "linear_vertical_max", 180f, 0f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.LINEAR);
    @CommonSetting("rotation.anglesmooth.horizontal_min")
    private final NumberValue<Float> sigmoidHorMin =
            visibleWhen(num("projectilePuncherSigmoidHorizontalMin", "sigmoid_horizontal_min", 180f, 0f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.horizontal_max")
    private final NumberValue<Float> sigmoidHorMax =
            visibleWhen(num("projectilePuncherSigmoidHorizontalMax", "sigmoid_horizontal_max", 180f, 0f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.vertical_min")
    private final NumberValue<Float> sigmoidVertMin =
            visibleWhen(num("projectilePuncherSigmoidVerticalMin", "sigmoid_vertical_min", 180f, 0f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.vertical_max")
    private final NumberValue<Float> sigmoidVertMax =
            visibleWhen(num("projectilePuncherSigmoidVerticalMax", "sigmoid_vertical_max", 180f, 0f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.steepness")
    private final NumberValue<Float> sigmoidSteepness =
            visibleWhen(num("projectilePuncherSigmoidSteepness", "sigmoid_steepness", 10f, 0f, 20f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.midpoint")
    private final NumberValue<Float> sigmoidMidpoint =
            visibleWhen(num("projectilePuncherSigmoidMidpoint", "sigmoid_midpoint", 0.3f, 0f, 1f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.yaw_min")
    private final NumberValue<Float> smartYawMin =
            visibleWhen(num("projectilePuncherSmartYawMin", "smart_yaw_min", 70f, 1f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.yaw_max")
    private final NumberValue<Float> smartYawMax =
            visibleWhen(num("projectilePuncherSmartYawMax", "smart_yaw_max", 95f, 1f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.pitch_min")
    private final NumberValue<Float> smartPitchMin =
            visibleWhen(num("projectilePuncherSmartPitchMin", "smart_pitch_min", 45f, 1f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.pitch_max")
    private final NumberValue<Float> smartPitchMax =
            visibleWhen(num("projectilePuncherSmartPitchMax", "smart_pitch_max", 70f, 1f, 180f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.snap_threshold")
    private final NumberValue<Float> smartSnapThreshold =
            visibleWhen(num("projectilePuncherSmartSnapThreshold", "smart_snap_threshold", 1.2f, 0.05f, 10.0f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.jitter_yaw")
    private final NumberValue<Float> smartJitterYaw =
            visibleWhen(num("projectilePuncherSmartJitterYaw", "smart_jitter_yaw", 0.8f, 0.0f, 6.0f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.jitter_pitch")
    private final NumberValue<Float> smartJitterPitch =
            visibleWhen(num("projectilePuncherSmartJitterPitch", "smart_jitter_pitch", 0.4f, 0.0f, 4.0f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.decelerate_enabled")
    private final BooleanValue smartDecelerateEnabled =
            visibleWhen(bool("projectilePuncherSmartDecelerateEnabled", "smart_decelerate_enabled", true), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.decelerate_angle")
    private final NumberValue<Float> smartDecelerateAngle =
            visibleWhen(num("projectilePuncherSmartDecelerateAngle", "smart_decelerate_angle", 35.0f, 1.0f, 120.0f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART && smartDecelerateEnabled.get());
    @CommonSetting("rotation.anglesmooth.decelerate_min_factor")
    private final NumberValue<Float> smartDecelerateMinFactor =
            visibleWhen(num("projectilePuncherSmartDecelerateMinFactor", "smart_decelerate_min_factor", 0.22f, 0.05f, 1.0f), () -> rotationMode.get() == KillAura.AngleSmoothMode.SMART && smartDecelerateEnabled.get());
    private final LinearAngleSmooth linearSmooth = new LinearAngleSmooth(
            linearHorMin, linearHorMax, linearVertMin, linearVertMax
    );
    private final SigmoidAngleSmooth sigmoidSmooth = new SigmoidAngleSmooth(
            sigmoidHorMin, sigmoidHorMax, sigmoidVertMin, sigmoidVertMax,
            sigmoidSteepness, sigmoidMidpoint
    );
    private final SmartAngleSmooth smartSmooth = new SmartAngleSmooth(
            smartYawMin, smartYawMax, smartPitchMin, smartPitchMax,
            smartSnapThreshold, smartJitterYaw, smartJitterPitch,
            smartDecelerateEnabled, smartDecelerateAngle, smartDecelerateMinFactor
    );
    private final SpookyAngleSmooth spookySmooth = new SpookyAngleSmooth();
    private Entity currentTarget;
    private Vec3 lastAimPoint;
    private int lastAimEntityId = -1;
    private Rotation lastRotation;
    private int lastRotationTick = -1;
    private int lastAttackExecutionAge = -1;
    private boolean rotationReleased = true;

    private static Map<String, Boolean> projectileDefaults() {
        Map<String, Boolean> defaults = new LinkedHashMap<>();
        defaults.put(PROJECTILE_FIREBALL, true);
        defaults.put(PROJECTILE_SHULKER_BULLET, true);
        defaults.put(PROJECTILE_WIND_CHARGE, false);
        defaults.put(PROJECTILE_BREEZE_WIND_CHARGE, false);
        return defaults;
    }

    private static Vec3 clampToBox(Vec3 point, AABB box) {
        return new Vec3(
                Mth.clamp(point.x, box.minX, box.maxX),
                Mth.clamp(point.y, box.minY, box.maxY),
                Mth.clamp(point.z, box.minZ, box.maxZ)
        );
    }

    @Override
    public void onEnable() {
        clicker.reset();
        currentTarget = null;
        lastRotation = null;
        lastRotationTick = -1;
        lastAttackExecutionAge = -1;
        rotationReleased = true;
    }

    @Override
    public void onDisable() {
        clearTargetImmediate();
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            clearTargetImmediate();
        }
    }

    @EventHandler(priority = ROTATION_PRIORITY)
    public void onRotationUpdate(RotationUpdateEvent event) {
        if (!isEnabled()) return;
        if (mc.player == null || mc.level == null) {
            clearTargetImmediate();
            return;
        }

        if (event.getType() == RotationUpdateEvent.Type.POST) {
            tryAttackPost();
            return;
        }
        if (event.getType() != RotationUpdateEvent.Type.PRE) return;

        clicker.setCps(cpsMin.get(), cpsMax.get());
        clicker.tick();

        List<Entity> candidates = findCandidates();
        for (Entity entity : candidates) {
            if (processTarget(entity, range.get().floatValue(), wallRange.get().floatValue())) {
                currentTarget = entity;
                return;
            }
        }

        clearTarget();
    }

    private void tryAttackPost() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (mc.player.tickCount == lastAttackExecutionAge) {
            return;
        }

        Entity target = currentTarget;
        if (target == null || target.isRemoved()) return;
        if (!isInRange(target)) return;

        Rotation rotation = resolveAttackRotation(target);
        if (rotation == null) {
            clearTarget();
            return;
        }
        if (!passesRaycast(target, rotation.yaw(), rotation.pitch())) {
            return;
        }

        int clickCount = clicker.getClicksAt(0);
        if (clickCount <= 0) return;

        lastAttackExecutionAge = mc.player.tickCount;
        for (int i = 0; i < clickCount; i++) {
            if (target.isRemoved()) {
                break;
            }
            mc.gameMode.attack(mc.player, target);
            AttackUtil.swingMainHand(mc.player);
        }
    }

    private List<Entity> findCandidates() {
        double searchRange = Math.max(range.get(), wallRange.get()) + 8.0;
        List<Entity> candidates = mc.level.getEntities(
                mc.player,
                mc.player.getBoundingBox().inflate(searchRange),
                this::isSupportedProjectile
        );

        candidates.removeIf(entity -> !shouldAttack(entity));
        candidates.sort(Comparator.comparingDouble(this::predictedDistanceSq));
        return candidates;
    }

    private boolean processTarget(Entity target, float range, float wallsRange) {
        RotationWithVector rotation = findRotation(target, range, wallsRange);
        if (rotation == null) return false;

        lastRotation = rotation.rotation();
        lastRotationTick = mc.player != null ? mc.player.tickCount : -1;
        rotationReleased = false;

        KillAura.RotationTiming timing = rotationTiming.get();
        int rotTicks = calculateTicks(rotation.rotation());

        if (timing == KillAura.RotationTiming.SNAP && !clicker.willClickAt(Math.max(1, rotTicks))) {
            return true;
        }

        RotationTarget plan = buildRotationTarget(rotation.rotation(), target);
        RotationManager.INSTANCE.setRotationTarget(plan, ROTATION_PRIORITY, this);
        return true;
    }

    private Rotation resolveAttackRotation(Entity target) {
        if (mc.player == null) return null;

        Rotation rotation;
        KillAura.RotationTiming timing = rotationTiming.get();
        if (timing == KillAura.RotationTiming.ON_TICK) {
            rotation = lastRotationTick == mc.player.tickCount ? lastRotation : null;
            if (rotation == null) {
                RotationWithVector rot = findRotation(target, range.get().floatValue(), wallRange.get().floatValue());
                rotation = rot != null ? rot.rotation() : null;
                if (rotation == null) {
                    return null;
                }
            }
        } else {
            Rotation current = RotationManager.INSTANCE.getCurrentRotation();
            rotation = current != null ? current : new Rotation(mc.player.getYRot(), mc.player.getXRot(), true);
        }

        return rotation.normalize();
    }

    private boolean passesRaycast(Entity target, float yaw, float pitch) {
        KillAura.RaycastMode mode = raycast.get();
        if (mode == KillAura.RaycastMode.NONE) return true;

        double maxRange = range.get();
        if (mode == KillAura.RaycastMode.THROUGH_WALLS) {
            return RaycastUtil.isLookingAtEntity(mc.player, target, yaw, pitch, maxRange, wallRange.get()) != null;
        }

        return RaycastUtil.isLookingAtEntity(mc.player, target, yaw, pitch, maxRange, 0.0) != null;
    }

    private boolean isInRange(Entity target) {
        return TargetingUtil.distanceToEntityBoxSq(mc.player.getEyePosition(), target) <= range.get() * range.get();
    }

    private RotationWithVector findRotation(Entity target, float range, float wallsRange) {
        if (mc.player == null) return null;

        Vec3 eyes = mc.player.getEyePosition();
        AABB targetBox = predictBox(target);
        RotationPreference preference = lastAimEntityId == target.getId() && lastAimPoint != null
                ? LeastDifferencePreference.leastDifferenceToLastPoint(eyes, lastAimPoint)
                : LeastDifferencePreference.LEAST_DISTANCE_TO_CURRENT_ROTATION;

        RotationWithVector rot = RotationRaytrace.raytraceBox(
                eyes,
                targetBox,
                range,
                wallsRange,
                RotationRaytrace.OUTLINE_VISIBILITY,
                preference,
                true
        );

        if (rot == null && rotationThroughWalls.get()) {
            rot = RotationRaytrace.raytraceBox(
                    eyes,
                    targetBox,
                    range,
                    range,
                    RotationRaytrace.OUTLINE_VISIBILITY,
                    preference,
                    true
            );
        }

        if (rot != null) {
            rot = stabilizeRotationResult(target, eyes, targetBox, rot);
            lastAimPoint = rot.vec();
            lastAimEntityId = target.getId();
        }

        return rot;
    }

    private RotationWithVector stabilizeRotationResult(Entity target, Vec3 eyes, AABB targetBox, RotationWithVector rotation) {
        if (target == null || eyes == null || targetBox == null || rotation == null) {
            return rotation;
        }

        Vec3 stablePoint = rotation.vec();
        if (lastAimEntityId == target.getId() && lastAimPoint != null) {
            Vec3 previousPoint = clampToBox(lastAimPoint, targetBox);
            double distance = previousPoint.distanceTo(stablePoint);
            double blend = distance > 0.50 ? 0.55 : distance > 0.20 ? 0.35 : 0.20;
            stablePoint = new Vec3(
                    Mth.lerp(blend, previousPoint.x, stablePoint.x),
                    Mth.lerp(blend, previousPoint.y, stablePoint.y),
                    Mth.lerp(blend, previousPoint.z, stablePoint.z)
            );
            stablePoint = clampToBox(stablePoint, targetBox);
        }

        Rotation stableRotation = Rotation.lookingAt(stablePoint, eyes).normalize();
        return new RotationWithVector(stableRotation, stablePoint);
    }

    private AABB predictBox(Entity entity) {
        int ticks = Math.max(0, predictTicks.get());
        if (ticks <= 0) {
            return entity.getBoundingBox();
        }

        return entity.getBoundingBox().move(entity.getDeltaMovement().scale(ticks));
    }

    private double predictedDistanceSq(Entity entity) {
        return TargetingUtil.distanceToBoxSq(mc.player.getEyePosition(), predictBox(entity));
    }

    private boolean shouldAttack(Entity entity) {
        Vec3 velocity = entity.getDeltaMovement();
        if (velocity.lengthSqr() < 1.0E-7) {
            return false;
        }

        Vec3 entityPos = entity.position();
        Vec3 vecToPlayer = mc.player.getBoundingBox().getCenter().subtract(entityPos);
        double dot = vecToPlayer.dot(velocity);
        boolean movingTowardsPlayer = dot > 0.5 * velocity.length() * vecToPlayer.length();

        AABB extendedHitbox = mc.player.getBoundingBox().inflate(entity.getBoundingBox().getXsize() * 0.5);
        boolean touchesHitbox = extendedHitbox.clip(entityPos, entityPos.add(velocity.scale(20.0))).isPresent();
        boolean willHitPlayer = !extendedHitbox.contains(entityPos) && touchesHitbox;

        if (!movingTowardsPlayer && !willHitPlayer) {
            return false;
        }

        return predictedDistanceSq(entity) <= range.get() * range.get();
    }

    private boolean isSupportedProjectile(Entity entity) {
        if (entity == null || entity.isRemoved()) return false;
        EntityType<?> type = entity.getType();
        if (type == net.minecraft.world.entity.EntityTypes.FIREBALL) {
            return projectiles.get(PROJECTILE_FIREBALL);
        }
        if (type == net.minecraft.world.entity.EntityTypes.SHULKER_BULLET) {
            return projectiles.get(PROJECTILE_SHULKER_BULLET);
        }
        if (type == net.minecraft.world.entity.EntityTypes.WIND_CHARGE) {
            return projectiles.get(PROJECTILE_WIND_CHARGE);
        }
        if (type == net.minecraft.world.entity.EntityTypes.BREEZE_WIND_CHARGE) {
            return projectiles.get(PROJECTILE_BREEZE_WIND_CHARGE);
        }
        return false;
    }

    private RotationTarget buildRotationTarget(Rotation rotation, Entity target) {
        List<RotationProcessor> processors = new ArrayList<>();
        AngleSmooth smooth = selectAngleSmooth();
        if (smooth != null) {
            processors.add(smooth);
        }

        return new RotationTarget(
                rotation,
                target,
                processors,
                rotationResetTicks.get(),
                rotationResetThreshold.get(),
                !ignoreOpenInventory.get(),
                movementCorrection.get(),
                null
        );
    }

    private int calculateTicks(Rotation rotation) {
        AngleSmooth smooth = selectAngleSmooth();
        if (smooth == null) return 0;
        Rotation base = RotationManager.INSTANCE.getServerRotation();
        if (base == null) return 0;
        return smooth.calculateTicks(base, rotation);
    }

    private AngleSmooth selectAngleSmooth() {
        return switch (rotationMode.get()) {
            case LINEAR -> linearSmooth;
            case SIGMOID -> sigmoidSmooth;
            case SMART -> smartSmooth;
            case SPOOKY -> spookySmooth;
            case NONE -> null;
        };
    }

    private void clearTarget() {
        currentTarget = null;
        lastAttackExecutionAge = -1;
        clearRotationState(true);
    }

    private void clearTargetImmediate() {
        currentTarget = null;
        lastAttackExecutionAge = -1;
        clearRotationState(false);
    }

    private void clearRotationState(boolean smoothReturn) {
        if (smoothReturn && rotationReleased) {
            return;
        }

        RotationManager.INSTANCE.release(this, smoothReturn);
        lastAimPoint = null;
        lastAimEntityId = -1;
        lastRotation = null;
        lastRotationTick = -1;
        rotationReleased = true;
    }
}
