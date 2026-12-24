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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.world.entity.player.Input;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.LightmapModifyEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.screen.ClientScreen;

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
    private CameraType prevPerspective;
    private LocalPlayer owner;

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

    public static Input sanitizeCameraInput() {
        return Input.EMPTY;
    }

    public boolean isCameraActive() {
        if (!isEnabled() || owner == null) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player == owner && mc.level == owner.level() && mc.getCameraEntity() == owner
                && mc.getConnection() == owner.connection && owner.connection.getConnection().isConnected()
                && !owner.isDeadOrDying();
    }

    @Override
    public boolean isEnabled() {
        return super.isEnabled() && owner != null;
    }

    public boolean isCameraInput() {
        return cameraInput && isCameraActive();
    }


    @Override
    public void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        owner = mc != null ? mc.player : null;
        if (!isCameraActive()) {
            owner = null;
            setEnabled(false);
            if (mc != null && isLifecycleEnabled()) {
                mc.execute(() -> {
                    if (isLifecycleEnabled() && !isCameraActive()) {
                        setEnabled(false);
                    }
                });
            }
            return;
        }

        cameraInput = true;
        speedScale = 1.0;
        prevPerspective = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);

        camYaw = mc.player.getYRot();
        camPitch = mc.player.getXRot();

        camPos = owner.getEyePosition();
        camPosPrev = camPos;
    }

    @Override
    public void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (prevPerspective != null) {
            mc.options.setCameraType(prevPerspective);
        }
        prevPerspective = null;
        owner = null;
        cameraInput = true;
        speedScale = 1.0;
        camPos = camPosPrev = Vec3.ZERO;
        camYaw = camPitch = 0.0f;
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        var packet = event.getPacket();
        if (packet instanceof ClientboundPlayerPositionPacket || packet instanceof ClientboundPlayerRotationPacket
                || packet instanceof ClientboundMoveVehiclePacket || packet instanceof ClientboundRespawnPacket
                || packet instanceof ClientboundSetCameraPacket) {
            setEnabled(false);
        }
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isCameraActive()) {
            setEnabled(false);
            return;
        }
        if (toggleInputBind.isPressedOnce()) {
            cameraInput = !cameraInput;
            notifyInputMode(cameraInput);
        }
        tickCameraMovement();
    }

    private void notifyInputMode(boolean cameraInput) {
        String msg = I18n.get(cameraInput ? "notification.freecam.input.camera"
                : freezePlayer() ? "notification.freecam.input.look" : "notification.freecam.input.player");

        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(Freecam.class, NotificationMessage.Severity.INFO, msg));
    }

    public boolean freezePlayer() {
        // Camera controls never double as player movement. In player mode the
        // freeze option allows looking around but keeps movement keys neutral.
        return isCameraActive() && (cameraInput || toggles.get(OPTION_FREEZE_PLAYER));
    }

    @EventHandler
    private void onInteractionBlock(InteractionBlockEvent event) {
        if (isCameraActive() && !allowInteract()) event.cancel();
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
        return isCameraActive() && toggles.get(OPTION_USE_FULLBRIGHT);
    }

    @EventHandler
    private void onLightmapState(LightmapModifyEvent event) {
        if (useFullBright()) {
            event.raiseMinimumLight(1.0f);
        }
    }

    private void tickCameraMovement() {
        camPosPrev = camPos;
        if (!cameraInput || ClientScreen.current() != null) return;

        var o = Minecraft.getInstance().options;
        int forward = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
        int strafe = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
        int vertical = (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0);
        double speed = hSpeed() * (o.keySprint.isDown() ? sprintMultiplier.get() : 1.0);
        camPos = cameraStep(camPos, camYaw, forward, strafe, vertical, speed, vSpeed());
    }

    static Vec3 cameraStep(Vec3 pos, float yaw, int forward, int strafe, int vertical,
                           double horizontalSpeed, double verticalSpeed) {
        if (forward == 0 && strafe == 0) {
            return vertical == 0 ? pos : pos.add(0, vertical * verticalSpeed, 0);
        }
        double radians = Math.toRadians(yaw);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        double scale = horizontalSpeed / Math.sqrt(forward * forward + strafe * strafe);
        return pos.add((strafe * cos - forward * sin) * scale, vertical * verticalSpeed,
                (forward * cos + strafe * sin) * scale);
    }

    public Vec3 getCameraPos(float tickDelta) {
        if (camPosPrev == camPos) return camPos;
        return camPosPrev.lerp(camPos, Math.clamp(tickDelta, 0.0f, 1.0f));
    }

    public double hSpeed() {
        return horizontalSpeed.get() * speedScale;
    }

    public double vSpeed() {
        return verticalSpeed.get() * speedScale;
    }

    /** Mouse wheel while the camera moves: faster or slower, shown as a short notice. Returns true when used. */
    public boolean onScroll(double vertical) {
        if (!isCameraInput() || !scrollSpeed.get() || vertical == 0.0) return false;
        speedScale = Math.clamp(speedScale * (vertical > 0.0 ? 1.15 : 1.0 / 1.15), 0.1, 10.0);
        NotificationChannels.upsert(ClientNotificationChannel.class, NotificationKey.SPEED, NotificationMessage.message(Freecam.class, NotificationMessage.Severity.INFO, I18n.get("notification.freecam.speed", String.format("%.1f", speedScale))));
        return true;
    }

    private enum NotificationKey { SPEED }
}
