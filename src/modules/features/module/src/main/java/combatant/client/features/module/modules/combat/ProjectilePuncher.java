/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;

import combatant.client.util.aiming.features.processors.RotationProcessor;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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

    private static final BooleanGroupValue.Member PROJECTILE_FIREBALL = BooleanGroupValue.Member.of("fireball", true);
    private static final BooleanGroupValue.Member PROJECTILE_SHULKER_BULLET = BooleanGroupValue.Member.of("shulker_bullet", true);
    private static final BooleanGroupValue.Member PROJECTILE_WIND_CHARGE = BooleanGroupValue.Member.of("wind_charge", false);
    private static final BooleanGroupValue.Member PROJECTILE_BREEZE_WIND_CHARGE = BooleanGroupValue.Member.of("breeze_wind_charge", false);
    private static final int ROTATION_PRIORITY = 10;
    private final Minecraft mc = Minecraft.getInstance();
    @CommonSetting({"combat.range", "target_range", "range"}) @SettingId("range") private final NumberValue<Double> range =
            new NumberValue<Double>("projectilePuncherRange", 3.0, 2.0, 6.0);
    @CommonSetting("combat.wall_range") @SettingId("wall_range") private final NumberValue<Double> wallRange =
            new NumberValue<Double>("projectilePuncherWallRange", 0.0, 0.0, 6.0);
    @CommonSetting("items.projectiles") @SettingId("projectiles") private final BooleanGroupValue projectiles =
            new BooleanGroupValue("projectilePuncherProjectiles", projectileDefaults());
    @CommonSetting({"interaction.ignore_open_inventory", "ignore_open_inventory"}) @SettingId("ignore_open_inventory") private final BooleanValue ignoreOpenInventory =
            new BooleanValue("projectilePuncherIgnoreOpenInventory", true);
    @CommonSetting("combat.raycast") @SettingId("raycast") private final EnumValue<KillAura.RaycastMode> raycast =
            new EnumValue<>("projectilePuncherRaycast", KillAura.RaycastMode.STRICT, KillAura.RaycastMode.values());
    @CommonSetting("rotation.rotation_timing") @SettingId("rotation_timing") private final EnumValue<KillAura.RotationTiming> rotationTiming =
            new EnumValue<>("projectilePuncherRotationTiming", KillAura.RotationTiming.NORMAL, KillAura.RotationTiming.values());
    @CommonSetting("rotation.movement_correction") @SettingId("movement_correction") private final EnumValue<MovementCorrection> movementCorrection =
            new EnumValue<>("projectilePuncherMovementCorrection", MovementCorrection.STRICT, MovementCorrection.values());
    @CommonSetting("rotation.rotation_mode") @SettingId("rotation_mode") private final EnumValue<KillAura.AngleSmoothMode> rotationMode =
            new EnumValue<>("projectilePuncherRotationMode", KillAura.AngleSmoothMode.SMART, KillAura.AngleSmoothMode.values());
    @CommonSetting("rotation.rotation_reset_ticks") @SettingId("rotation_reset_ticks") private final NumberValue<Integer> rotationResetTicks =
            new NumberValue<Integer>("projectilePuncherRotationResetTicks", 2, 1, 20);
    @CommonSetting("rotation.rotation_reset_threshold") @SettingId("rotation_reset_threshold") private final NumberValue<Float> rotationResetThreshold =
            new NumberValue<Float>("projectilePuncherRotationResetThreshold", 2.0f, 0.1f, 15.0f);
    @CommonSetting("rotation.rotation_through_walls") @SettingId("rotation_through_walls") private final BooleanValue rotationThroughWalls =
            new BooleanValue("projectilePuncherRotationThroughWalls", false);
    @SettingId("predict_ticks") private final NumberValue<Integer> predictTicks =
            new NumberValue<Integer>("projectilePuncherPredictTicks", 1, 0, 5);
    @CommonSetting("combat.cps_min") @SettingId("cps_min") private final NumberValue<Integer> cpsMin =
            new NumberValue<Integer>("projectilePuncherCpsMin", 20, 1, 20);
    @CommonSetting("combat.cps_max") @SettingId("cps_max") private final NumberValue<Integer> cpsMax =
            new NumberValue<Integer>("projectilePuncherCpsMax", 20, 1, 20);
    private final ClickScheduler clicker = new ClickScheduler(cpsMin.get(), cpsMax.get());
    @CommonSetting("rotation.anglesmooth.horizontal_min") @SettingId("linear_horizontal_min") private final NumberValue<Float> linearHorMin =
            new NumberValue<Float>("projectilePuncherLinearHorizontalMin", 180f, 0f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.LINEAR);
    @CommonSetting("rotation.anglesmooth.horizontal_max") @SettingId("linear_horizontal_max") private final NumberValue<Float> linearHorMax =
            new NumberValue<Float>("projectilePuncherLinearHorizontalMax", 180f, 0f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.LINEAR);
    @CommonSetting("rotation.anglesmooth.vertical_min") @SettingId("linear_vertical_min") private final NumberValue<Float> linearVertMin =
            new NumberValue<Float>("projectilePuncherLinearVerticalMin", 180f, 0f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.LINEAR);
    @CommonSetting("rotation.anglesmooth.vertical_max") @SettingId("linear_vertical_max") private final NumberValue<Float> linearVertMax =
            new NumberValue<Float>("projectilePuncherLinearVerticalMax", 180f, 0f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.LINEAR);
    @CommonSetting("rotation.anglesmooth.horizontal_min") @SettingId("sigmoid_horizontal_min") private final NumberValue<Float> sigmoidHorMin =
            new NumberValue<Float>("projectilePuncherSigmoidHorizontalMin", 180f, 0f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.horizontal_max") @SettingId("sigmoid_horizontal_max") private final NumberValue<Float> sigmoidHorMax =
            new NumberValue<Float>("projectilePuncherSigmoidHorizontalMax", 180f, 0f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.vertical_min") @SettingId("sigmoid_vertical_min") private final NumberValue<Float> sigmoidVertMin =
            new NumberValue<Float>("projectilePuncherSigmoidVerticalMin", 180f, 0f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.vertical_max") @SettingId("sigmoid_vertical_max") private final NumberValue<Float> sigmoidVertMax =
            new NumberValue<Float>("projectilePuncherSigmoidVerticalMax", 180f, 0f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.steepness") @SettingId("sigmoid_steepness") private final NumberValue<Float> sigmoidSteepness =
            new NumberValue<Float>("projectilePuncherSigmoidSteepness", 10f, 0f, 20f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.midpoint") @SettingId("sigmoid_midpoint") private final NumberValue<Float> sigmoidMidpoint =
            new NumberValue<Float>("projectilePuncherSigmoidMidpoint", 0.3f, 0f, 1f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SIGMOID);
    @CommonSetting("rotation.anglesmooth.yaw_min") @SettingId("smart_yaw_min") private final NumberValue<Float> smartYawMin =
            new NumberValue<Float>("projectilePuncherSmartYawMin", 70f, 1f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.yaw_max") @SettingId("smart_yaw_max") private final NumberValue<Float> smartYawMax =
            new NumberValue<Float>("projectilePuncherSmartYawMax", 95f, 1f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.pitch_min") @SettingId("smart_pitch_min") private final NumberValue<Float> smartPitchMin =
            new NumberValue<Float>("projectilePuncherSmartPitchMin", 45f, 1f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.pitch_max") @SettingId("smart_pitch_max") private final NumberValue<Float> smartPitchMax =
            new NumberValue<Float>("projectilePuncherSmartPitchMax", 70f, 1f, 180f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.snap_threshold") @SettingId("smart_snap_threshold") private final NumberValue<Float> smartSnapThreshold =
            new NumberValue<Float>("projectilePuncherSmartSnapThreshold", 1.2f, 0.05f, 10.0f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.jitter_yaw") @SettingId("smart_jitter_yaw") private final NumberValue<Float> smartJitterYaw =
            new NumberValue<Float>("projectilePuncherSmartJitterYaw", 0.8f, 0.0f, 6.0f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.jitter_pitch") @SettingId("smart_jitter_pitch") private final NumberValue<Float> smartJitterPitch =
            new NumberValue<Float>("projectilePuncherSmartJitterPitch", 0.4f, 0.0f, 4.0f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.decelerate_enabled") @SettingId("smart_decelerate_enabled") private final BooleanValue smartDecelerateEnabled =
            new BooleanValue("projectilePuncherSmartDecelerateEnabled", true).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART);
    @CommonSetting("rotation.anglesmooth.decelerate_angle") @SettingId("smart_decelerate_angle") private final NumberValue<Float> smartDecelerateAngle =
            new NumberValue<Float>("projectilePuncherSmartDecelerateAngle", 35.0f, 1.0f, 120.0f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART && smartDecelerateEnabled.get());
    @CommonSetting("rotation.anglesmooth.decelerate_min_factor") @SettingId("smart_decelerate_min_factor") private final NumberValue<Float> smartDecelerateMinFactor =
            new NumberValue<Float>("projectilePuncherSmartDecelerateMinFactor", 0.22f, 0.05f, 1.0f).visibleWhen(() -> rotationMode.get() == KillAura.AngleSmoothMode.SMART && smartDecelerateEnabled.get());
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

    private static List<BooleanGroupValue.Member> projectileDefaults() {
        return List.of(PROJECTILE_FIREBALL, PROJECTILE_SHULKER_BULLET, PROJECTILE_WIND_CHARGE, PROJECTILE_BREEZE_WIND_CHARGE);
    }

    private static Vec3 clampToBox(Vec3 point, AABB box) {
        return new Vec3(
                Math.clamp(point.x, box.minX, box.maxX),
                Math.clamp(point.y, box.minY, box.maxY),
                Math.clamp(point.z, box.minZ, box.maxZ)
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
