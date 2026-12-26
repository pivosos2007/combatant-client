/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.movement;

import combatant.client.config.SettingId;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.combat.KillAura;
import combatant.client.automation.actions.MovementKeys;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.combat.SprintController;
import combatant.client.util.player.navigation.OrbitNavigator;

import java.util.concurrent.ThreadLocalRandom;

@ModuleInfo(
        id = "targetstrafe",
        displayName = "TargetStrafe",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.RAGE,
        description = "module.targetstrafe.description")
public final class TargetStrafe extends Module {
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId private final EnumValue<StrafeMode> mode =
            new EnumValue<>("mode", StrafeMode.MATRIX, StrafeMode.MATRIX, StrafeMode.GRIM);
    @SettingId private final EnumValue<PointType> grimPointType =
            new EnumValue<>("grim_point_type", PointType.CUBE, PointType.CUBE, PointType.CENTER, PointType.CIRCLE).visibleWhen(this::isGrimMode);
    @SettingId private final NumberValue<Float> grimRadius =
            new NumberValue<Float>("grim_radius", 0.87f, 0.1f, 1.5f).visibleWhen(this::usesGrimRadius);
    @SettingId private final EnumValue<PointType> matrixPointType =
            new EnumValue<>("matrix_point_type", PointType.CIRCLE, PointType.CUBE, PointType.CIRCLE).visibleWhen(this::isMatrixMode);
    @SettingId private final NumberValue<Float> radius =
            new NumberValue<Float>("radius", 2.5f, 0.1f, 7.0f).visibleWhen(this::isMatrixMode);
    @SettingId private final NumberValue<Float> speed =
            new NumberValue<Float>("speed", 0.3f, 0.1f, 1.0f).visibleWhen(this::isMatrixMode);
    @SettingId private final BooleanValue autoJump = new BooleanValue("auto_jump", true);
    @SettingId private final BooleanValue inFrontOfTarget = new BooleanValue("in_front_of_target", false);
    @SettingId private final EnumValue<DirectionMode> directionMode =
            new EnumValue<>("direction_mode", DirectionMode.CLOCKWISE, DirectionMode.CLOCKWISE, DirectionMode.COUNTERCLOCKWISE, DirectionMode.RANDOM);

    private final OrbitNavigator navigator = new OrbitNavigator();
    private LivingEntity lastDirectionTarget;
    private DirectionMode lastDirectionMode;
    private int randomDirection = 1;

    @Override
    public void onEnable() {
        navigator.reset();
        lastDirectionTarget = null;
        lastDirectionMode = null;
    }

    @Override
    public void onDisable() {
        navigator.reset();
        lastDirectionTarget = null;
    }

    @EventHandler(priority = Integer.MAX_VALUE)
    private void onWorldChange(WorldChangeEvent event) {
        navigator.reset();
        lastDirectionTarget = null;
        lastDirectionMode = null;
    }

    @EventHandler
    private void onTick(GameTickEvent event) {
        if (!isEnabled()) return;
        LocalPlayer player = mc.player;
        LivingEntity target = currentTarget();
        if (player == null || mc.level == null || target == null || !target.isAlive()) {
            navigator.reset();
            return;
        }
        if (isManualControlRequested()) {
            navigator.reset();
            return;
        }

        PointType type = isMatrixMode() ? matrixPointType.get() : grimPointType.get();
        if (!isMatrixMode()) return;
        navigator.update(player, target, radius.get(),
                resolveDirectionMultiplier(target), inFrontOfTarget.get(),
                type == PointType.CUBE, type == PointType.CENTER, autoJump.get(), speed.get());
        Vec3 direction = navigator.direction(player);
        if (direction == null) {
            return;
        }
        boolean jump = autoJump.get() && navigator.needsJump(player);
        boolean trapped = navigator.isTrapped();
        boolean hop = autoJump.get() && player.onGround() && !trapped;
        if ((jump || hop) && player.onGround()) player.jumpFromGround();

        double velocity = speed.get();
        Vec3 horizontal = direction.scale(velocity);
        player.setDeltaMovement(horizontal.x, player.getDeltaMovement().y, horizontal.z);
        float yaw = (float) Math.toDegrees(Math.atan2(horizontal.z, horizontal.x)) - 90.0f;
        float angleDiff = Mth.wrapDegrees(yaw - resolveControlYaw());
        boolean sneaking = player.isShiftKeyDown() || player.isCrouching()
                || player.isVisuallyCrawling();
        SprintController.INSTANCE.requestStartSprinting(mc, player,
                velocity > 0.01 && hasForwardMovement(angleDiff) && !sneaking);
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        if (!isEnabled() || !isGrimMode()) return;
        LocalPlayer player = mc.player;
        LivingEntity target = currentTarget();
        if (player == null || mc.level == null || target == null || !target.isAlive()) return;
        if (isManualControlRequested() || event.isForward() || event.isBackward()
                || event.isLeft() || event.isRight() || event.isJump() || event.isSneak()) {
            navigator.reset();
            return;
        }

        PointType type = grimPointType.get();
        navigator.update(player, target, grimRadius.get(), resolveDirectionMultiplier(target),
                inFrontOfTarget.get(), type == PointType.CUBE,
                type == PointType.CENTER, autoJump.get(), 0.42);
        Vec3 direction = navigator.direction(player);
        if (direction == null) {
            return;
        }
        float controlYaw = resolveControlYaw();
        int keys = MovementKeys.keysToward(controlYaw, direction.x, direction.z);
        boolean jump = autoJump.get() && player.onGround() && navigator.needsJump(player);
        boolean trapped = navigator.isTrapped();
        // Diagonal WASD discretization can enter an unsafe cell; test a single-axis alternative.
        int safeKeys = chooseSafeKeys(player, controlYaw, keys, direction);
        if (safeKeys == 0) {
            if (jump) event.setJump(true);
            return;
        }
        keys = safeKeys;
        KillAura aura = Modules.get(KillAura.class);
        boolean smartCritControlsJump = aura != null && aura.controlsGrimStrafeJump(target);
        // Only Grim clear-ground hopping yields to Smart critical timing; obstacle jumps remain enabled.
        boolean hop = autoJump.get() && player.onGround() && !trapped && !smartCritControlsJump;
        event.setForward((keys & MovementKeys.FORWARD) != 0);
        event.setBackward((keys & MovementKeys.BACKWARD) != 0);
        event.setLeft((keys & MovementKeys.LEFT) != 0);
        event.setRight((keys & MovementKeys.RIGHT) != 0);
        event.setJump(event.isJump() || jump || hop);
        boolean sneaking = event.isSneak() || player.isShiftKeyDown()
                || player.isCrouching() || player.isVisuallyCrawling();
        event.setSprint(shouldSprintForMovement(
                keys,
                sneaking,
                SprintController.INSTANCE.isSprintBlocked()
        ));
    }

    static boolean shouldSprintForMovement(int keys, boolean sneaking, boolean sprintBlocked) {
        return (keys & MovementKeys.FORWARD) != 0 && !sneaking && !sprintBlocked;
    }

    private int chooseSafeKeys(LocalPlayer player, float yaw, int intended, Vec3 desired) {
        if (intended == 0) return 0;
        Vec3 motion = motionFromKeys(yaw, intended);
        if (navigator.safeMotion(player, motion.scale(0.36))) return intended;
        int longitudinal = intended & (MovementKeys.FORWARD | MovementKeys.BACKWARD);
        int lateral = intended & (MovementKeys.LEFT | MovementKeys.RIGHT);
        int chosen = 0;
        double alignment = 0.50;
        for (int candidate : new int[]{longitudinal, lateral}) {
            if (candidate == 0 || candidate == intended) continue;
            Vec3 vector = motionFromKeys(yaw, candidate);
            double dot = vector.x * desired.x + vector.z * desired.z;
            if (dot > alignment && navigator.safeMotion(player, vector.scale(0.36))) {
                alignment = dot;
                chosen = candidate;
            }
        }
        return chosen;
    }

    private static Vec3 motionFromKeys(float yaw, int keys) {
        double forward = ((keys & MovementKeys.FORWARD) != 0 ? 1.0 : 0.0)
                - ((keys & MovementKeys.BACKWARD) != 0 ? 1.0 : 0.0);
        double sideways = ((keys & MovementKeys.LEFT) != 0 ? 1.0 : 0.0)
                - ((keys & MovementKeys.RIGHT) != 0 ? 1.0 : 0.0);
        double angle = Math.toRadians(yaw);
        Vec3 vector = new Vec3(-Math.sin(angle) * forward + Math.cos(angle) * sideways,
                0.0, Math.cos(angle) * forward + Math.sin(angle) * sideways);
        return vector.lengthSqr() > 1.0e-6 ? vector.normalize() : Vec3.ZERO;
    }

    private LivingEntity currentTarget() {
        KillAura aura = Modules.get(KillAura.class);
        return aura != null && aura.isEnabled() ? aura.getCurrentTarget() : null;
    }

    public boolean shouldDisableAuraFreeCorrection() {
        return isEnabled() && isGrimMode() && !isManualControlRequested()
                && currentTarget() != null && navigator.direction(mc.player) != null;
    }

    private int resolveDirectionMultiplier(LivingEntity target) {
        DirectionMode setting = directionMode.get();
        if (lastDirectionTarget != target || lastDirectionMode != setting) {
            lastDirectionTarget = target;
            lastDirectionMode = setting;
            randomDirection = ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
        }
        return switch (setting) {
            case CLOCKWISE -> 1;
            case COUNTERCLOCKWISE -> -1;
            case RANDOM -> randomDirection;
        };
    }

    private static float resolveControlYaw() {
        // Movement keys are resolved by the same movement rotation used for velocity conversion.
        var rotation = RotationManager.INSTANCE.getMovementRotation();
        if (rotation != null) return rotation.yaw();
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? 0.0f : player.getYRot();
    }

    private static boolean hasForwardMovement(float angleDiff) {
        return angleDiff > -67.5f && angleDiff < 67.5f;
    }

    /** Manual keyboard input takes precedence over path-generated movement. */
    private boolean isManualControlRequested() {
        return mc.options != null && (mc.options.keyUp.isDown()
                || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown()
                || mc.options.keyRight.isDown() || mc.options.keyJump.isDown()
                || mc.options.keyShift.isDown());
    }

    private StrafeMode effectiveMode() {
        return mode.get();
    }

    private boolean isMatrixMode() { return effectiveMode() == StrafeMode.MATRIX; }
    private boolean isGrimMode() { return effectiveMode() == StrafeMode.GRIM; }
    private boolean usesGrimRadius() {
        return isGrimMode() && grimPointType.get() != PointType.CENTER;
    }

    @Getter @RequiredArgsConstructor
    private enum StrafeMode implements EnumValue.IdProvider {
        MATRIX("Matrix"), GRIM("Grim");
        private final String id;
    @Override
    public String id() {
        return id;
    }
    }

    @Getter @RequiredArgsConstructor
    private enum PointType implements EnumValue.IdProvider {
        CUBE("Cube"), CENTER("Center"), CIRCLE("Circle");
        private final String id;
    @Override
    public String id() {
        return id;
    }
    }

    @Getter @RequiredArgsConstructor
    private enum DirectionMode implements EnumValue.IdProvider {
        CLOCKWISE("Clockwise"), COUNTERCLOCKWISE("Counterclockwise"), RANDOM("Random");
        private final String id;
    @Override
    public String id() {
        return id;
    }
    }
}
