/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.values.ActionBind;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import combatant.client.events.impl.InteractionBlockEvent;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.LightmapModifyEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.entity.FreecamEntity;

import java.util.Map;

@ModuleInfo(id = "freecam", displayName = "Freecam", aliases = {"camera", "spectator"}, category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.freecam.description")
public class Freecam extends Module {
    private static final BooleanGroupValue.Member OPTION_FREEZE_PLAYER = BooleanGroupValue.Member.of("Freeze player", true);
    private static final BooleanGroupValue.Member OPTION_ALLOW_INTERACT = BooleanGroupValue.Member.of("Allow interact", false);
    private static final BooleanGroupValue.Member OPTION_RENDER_HAND = BooleanGroupValue.Member.of("Render hand", false);
    private static final BooleanGroupValue.Member OPTION_DISABLE_ON_DAMAGE = BooleanGroupValue.Member.of("Disable on damage", true);
    private static final BooleanGroupValue.Member OPTION_USE_FULLBRIGHT = BooleanGroupValue.Member.of("Use FullBright", false);

    private static final String SETTING_TOGGLES = "toggles";
    private static final String SETTING_HORIZONTAL_SPEED = "horizontal_speed";
    private static final String SETTING_VERTICAL_SPEED = "vertical_speed";
    private static final String SETTING_TOGGLE_INPUT = "toggle_input";
    @SettingId(SETTING_TOGGLES) private final BooleanGroupValue toggles = new BooleanGroupValue("freecamToggles", List.of(OPTION_FREEZE_PLAYER, OPTION_ALLOW_INTERACT, OPTION_RENDER_HAND, OPTION_DISABLE_ON_DAMAGE, OPTION_USE_FULLBRIGHT));
    @SettingId(SETTING_HORIZONTAL_SPEED) private final NumberValue<Double> horizontalSpeed =
            new NumberValue<Double>("horizontalSpeed", 0.8, 0.1, 5.0);
    @SettingId(SETTING_VERTICAL_SPEED) private final NumberValue<Double> verticalSpeed =
            new NumberValue<Double>("verticalSpeed", 0.8, 0.1, 5.0);
    @SettingId("sprint_multiplier") private final NumberValue<Double> sprintMultiplier =
            new NumberValue<Double>("freecamSprintMultiplier", 2.0, 1.0, 5.0);
    @SettingId("scroll_speed") private final BooleanValue scrollSpeed = new BooleanValue("freecamScrollSpeed", false);
    private double speedScale = 1.0;
    public CameraType prevPerspective;
    public FreecamEntity camEntity;

    public float camYaw;
    public float camPitch;

    public Vec3 camPos = Vec3.ZERO;
    public Vec3 camPosPrev = Vec3.ZERO;
    private boolean cameraInput = true;

    @SettingId(SETTING_TOGGLE_INPUT) @BindSetting private final combatant.client.config.values.ActionBind toggleInputBind =
            new ActionBind(new KeyBindValue(SETTING_TOGGLE_INPUT, "H"), BindMode.PRESS).hudToggle(() -> !cameraInput);

    {
        toggleBind.set(combatant.client.input.InputKeyCatalog.parseValidChord("F4"));
    }

    public static net.minecraft.world.entity.player.Input sanitizeCameraInput() {
        return new net.minecraft.world.entity.player.Input(false, false, false, false, false, false, false);
    }

    public boolean isCameraInput() {
        return cameraInput;
    }


    @Override
    public void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            toggle();
            return;
        }

        cameraInput = true;
        speedScale = 1.0;
        prevPerspective = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);

        camYaw = mc.player.getYRot();
        camPitch = mc.player.getXRot();

        camPos = new Vec3(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
        camPosPrev = camPos;

        camEntity = new FreecamEntity(mc.level);
        syncCameraEntity(camPos, camPos);
        mc.setCameraEntity(camEntity);
    }

    @Override
    public void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (prevPerspective != null) {
            mc.options.setCameraType(prevPerspective);
        }
        if (mc.player != null && mc.getCameraEntity() == camEntity) {
            mc.setCameraEntity(mc.player);
        }
        camEntity = null;
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (toggleInputBind.isPressedOnce()) {
            cameraInput = !cameraInput;
            notifyInputMode(cameraInput);
        }
        tickCameraMovement();
    }

    private void notifyInputMode(boolean cameraInput) {
        String msg = cameraInput
                ? "Freecam input: Camera"
                : "Freecam input: Player";

        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(Freecam.class, NotificationMessage.Severity.INFO, msg));
    }

    public boolean freezePlayer() {
        return isEnabled() && toggles.get(OPTION_FREEZE_PLAYER);
    }

    @EventHandler
    private void onInteractionBlock(InteractionBlockEvent event) {
        if (!allowInteract()) event.cancel();
    }

    public boolean allowInteract() {
        return isEnabled() && toggles.get(OPTION_ALLOW_INTERACT);
    }

    public boolean renderHand() {
        return toggles.get(OPTION_RENDER_HAND);
    }

    public boolean disableOnDamage() {
        return toggles.get(OPTION_DISABLE_ON_DAMAGE);
    }

    public boolean useFullBright() {
        return isEnabled() && toggles.get(OPTION_USE_FULLBRIGHT);
    }

    @EventHandler
    private void onLightmapState(LightmapModifyEvent event) {
        if (useFullBright()) {
            event.raiseMinimumLight(1.0f);
        }
    }

    private void tickCameraMovement() {
        if (camEntity == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return;

        camPosPrev = camPos;
        if (!cameraInput) {
            syncCameraEntity(camPos, camPosPrev);
            return;
        }

        var o = mc.options;

        double forward = 0;
        double strafe = 0;
        double vertical = 0;

        if (o.keyUp.isDown()) forward += 1;
        if (o.keyDown.isDown()) forward -= 1;

        if (o.keyLeft.isDown()) strafe += 1;
        if (o.keyRight.isDown()) strafe -= 1;

        if (o.keyJump.isDown()) vertical += 1;
        if (o.keyShift.isDown()) vertical -= 1;

        if (forward == 0 && strafe == 0 && vertical == 0) {
            syncCameraEntity(camPos, camPosPrev);
            return;
        }

        double yawRad = Math.toRadians(camYaw);

        Vec3 forwardVec = new Vec3(
                -Math.sin(yawRad),
                0,
                Math.cos(yawRad)
        );

        Vec3 rightVec = new Vec3(
                Math.cos(yawRad),
                0,
                Math.sin(yawRad)
        );

        Vec3 move = Vec3.ZERO
                .add(forwardVec.scale(forward))
                .add(rightVec.scale(strafe));

        if (move.lengthSqr() != 0) {
            double speed = hSpeed();
            if (o.keySprint.isDown()) speed *= sprintMultiplier.get();
            move = move.normalize().scale(speed);
        }

        move = move.add(0, vertical * vSpeed(), 0);

        camPos = camPos.add(move);
        syncCameraEntity(camPos, camPosPrev);
    }

    public Vec3 getCameraPos(float tickDelta) {
        float t = Math.clamp(tickDelta, 0.0f, 1.0f);
        return new Vec3(
                Mth.lerp(t, camPosPrev.x, camPos.x),
                Mth.lerp(t, camPosPrev.y, camPos.y),
                Mth.lerp(t, camPosPrev.z, camPos.z)
        );
    }

    public void syncCameraEntity(Vec3 current, Vec3 previous) {
        if (camEntity == null) return;

        camEntity.xo = previous.x;
        camEntity.yo = previous.y;
        camEntity.zo = previous.z;
        camEntity.xOld = previous.x;
        camEntity.yOld = previous.y;
        camEntity.zOld = previous.z;
        camEntity.absSnapTo(current.x, current.y, current.z);
        camEntity.setYRot(camYaw);
        camEntity.setXRot(camPitch);
        camEntity.setDeltaMovement(Vec3.ZERO);
    }

    public double hSpeed() {
        return horizontalSpeed.get() * speedScale;
    }

    public double vSpeed() {
        return verticalSpeed.get() * speedScale;
    }

    /** Mouse wheel while the camera moves: faster or slower, shown as a short notice. Returns true when used. */
    public boolean onScroll(double vertical) {
        if (!isEnabled() || !scrollSpeed.get() || !cameraInput || vertical == 0.0) return false;
        speedScale = Math.clamp(speedScale * (vertical > 0.0 ? 1.15 : 1.0 / 1.15), 0.1, 10.0);
        NotificationChannels.upsert(ClientNotificationChannel.class, NotificationKey.SPEED, NotificationMessage.message(Freecam.class, NotificationMessage.Severity.INFO, I18n.get("notification.freecam.speed", String.format("%.1f", speedScale))));
        return true;
    }

    private enum NotificationKey { SPEED }
}
