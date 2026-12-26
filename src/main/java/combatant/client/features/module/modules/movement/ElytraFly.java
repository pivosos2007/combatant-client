/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;
import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import combatant.client.config.CommonSetting;

import combatant.client.events.impl.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.ActionBind;
import combatant.client.features.gui.hud.gauges.GaugeConnect;
import combatant.client.features.gui.hud.gauges.GaugeRegistry;
import combatant.client.events.EventHandler;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.combat.ElytraTarget;
import combatant.client.util.player.ElytraRecastUtil;
import combatant.client.util.player.ElytraImpactDamageUtil;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.player.ElytraFlightPhysics;
import combatant.client.util.pvp.client.CooldownsState;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.combat.SprintController;
import combatant.client.util.player.MovementUtil;
import combatant.client.util.player.inventory.FireworkUseController;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.player.inventory.InventorySwap;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@ModuleInfo(id = "elytrafly", displayName = "ElytraFly", aliases = {"elytra", "efly", "elytraflight"}, category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.RAGE,
        description = "module.elytrafly.description")
public class ElytraFly extends Module {

    private static final int FIREWORK_ROTATION_PRIORITY = 8;
    private static final int ROTATION_EVENT_PRIORITY = 60;

    private static final double GRAVITY_COMPENSATION = 0.008;
    private static final double NATURAL_LIFT_FACTOR = 0.005;
    private static final float MAX_PITCH_ANGLE = 90.0f;
    private static final float MAX_DIVE_SPEED_MULTIPLIER = 1.2f;
    private static final float DIVE_SPEED_REDUCTION = 0.01f;
    private static final float MIN_ACCELERATION_THRESHOLD = 0.01f;
    private static final float DECELERATION_FACTOR = 0.98f;
    private static final float SPEED_EFFECT_MULTIPLIER = 0.1f;
    private static final double PITCH_REDUCTION_FACTOR = 0.3;
    private static final double GROUND_PENALTY_FACTOR = 0.8;
    private static final double NEAR_GROUND_HORIZONTAL_BOOST = 1.3;
    private static final double NEAR_GROUND_VERTICAL_REDUCTION = 0.3;
    private static final float DIVE_THRESHOLD_ANGLE = 15.0f;
    private static final double DIVE_BOOST_MULTIPLIER = 2.0;
    private static final double PACKET_START_COLLISION_XZ_CONTRACT = 0.25;
    private static final double PACKET_START_COLLISION_Y_OFFSET = -0.3;
    private static final int SHARED_FLAGS_DATA_ID = 0;
    private static final int POSE_DATA_ID = 6;
    private static final int FALL_FLYING_FLAG_BIT = 1 << 7;
    private static final double GRIM_OPEN_AIR_CLEARANCE = 8.0;
    private static final double GRIM_START_ALTITUDE_MARGIN = 1.0;
    private static final double GRIM_PITCH_DEADBAND = 0.05;
    private static final float GRIM_SPEED_PITCH_GAIN = 120.0f;
    private static final float GRIM_CLIMB_PITCH_FACTOR = 0.625f;
    private static final float GRIM_CRUISE_CLIMB_FACTOR = 0.5f;
    private static final float GRIM_CRUISE_DIVE_PITCH = 5.0f;
    private static final double GRIM_CRUISE_LOW_ALTITUDE = -0.5;
    private static final double GRIM_CRUISE_HIGH_ALTITUDE = 1.5;
    // Vanilla level glide settles near 30.2 b/s, so a target at or below that cannot accelerate.
    private static final double GRIM_MIN_CRUISE_TARGET_BPS = 40.0;
    private static final float GRIM_SPEED_TRIM_STEP = 4.0f;
    private static final float GRIM_SPEED_PROPORTIONAL_GAIN = 60.0f;
    private static final float GRIM_SPEED_INTEGRAL_GAIN = 3.0f;
    private static final double GRIM_ROCKET_KICK_SPEED = 1.60;
    private static final double GRIM_ROCKET_KICK_MARGIN = 0.05;
    // 18 blocks keeps the recovery cycle short and comfortable while still reaching the 40 b/s target.
    private static final double GRIM_CRUISE_RECOVER_DROP = 18.0;
    private static final double GRIM_CRUISE_RECOVER_LOW_CLEARANCE_DROP = 4.0;
    private static final double GRIM_CRUISE_CLEARANCE_SCAN = 24.0;
    private static final double GRIM_CRUISE_RECOVER_TOP = 0.0;
    private static final float GRIM_RECOVERY_CLIMB_FACTOR = 0.375f;
    private static final float GRIM_TERRAIN_DIVE_PITCH = 8.0f;
    static final float GRIM_BOUNCE_PITCH = 75.0f;
    private static final float GRIM_BOUNCE_PITCH_STEP = 18.0f;
    private static final float GRIM_PITCH_COMMAND_STEP = 6.0f;
    private static final float GRIM_MANUAL_PITCH_COMMAND_STEP = 10.0f;
    private static final float SETTLE_YAW_TOLERANCE = 6.0f;
    private static final float SETTLE_PITCH_TOLERANCE = 6.0f;
    private static final float CONTROL_HOLD_VELOCITY_GAIN = 18.0f;
    private static final float CONTROL_HOLD_ALTITUDE_GAIN = 3.0f;
    private static final float CONTROL_TERRAIN_FLARE_PITCH = 10.0f;
    private static final double CONTROL_TERRAIN_FLARE_CLEARANCE = 4.0;
    private static final int FIREWORK_PREP_TIMEOUT_TICKS = 10;
    private static final double VULCAN_HORIZONTAL_CAP = 4.13;
    private static final double VULCAN_ASCENT_CAP = 1.435;
    private static final double VULCAN_BURST_ACCELERATION = 0.16;
    private static final double VULCAN_CRUISE_ACCELERATION = 0.022;
    // Type G requires >0.031 horizontal gain; leave room for displacement rounding.
    private static final double VULCAN_G_ACCELERATION_CAP = 0.028;
    private static final double VULCAN_G_MIN_SPEED = 0.645;
    private static final int VULCAN_RECAST_STABILIZATION_TICKS = 6;
    private static final int CONTROL_FIREWORK_COOLDOWN = 5;
    @SettingId public final BooleanValue noCrash = new BooleanValue("elytrafly_no_crash", false);
    private final Minecraft mc = Minecraft.getInstance();
    @CommonSetting("mode") @SettingId private final EnumValue<Mode> mode = new EnumValue<>("elytrafly_mode", Mode.FIREWORK, Mode.values());
    @SettingId private final BooleanValue instantStart = new BooleanValue("elytrafly_instant_start", false);
    @SettingId private final BooleanValue instantStop = new BooleanValue("elytrafly_instant_stop", false);
    @SettingId private final BooleanValue speedEnabled =
            new BooleanValue("elytrafly_speed", true).visibleWhen(() -> mode.get() == Mode.STATIC);
    @SettingId private final NumberValue<Float> verticalSpeed =
            new NumberValue<Float>("elytrafly_speed_vertical", 0.0f, 0.0f, 5.0f).visibleWhen(() -> mode.get() == Mode.STATIC && speedEnabled.get());
    @SettingId private final NumberValue<Float> horizontalSpeed =
            new NumberValue<Float>("elytrafly_speed_horizontal", 0.0f, 0.0f, 8.0f).visibleWhen(() -> mode.get() == Mode.STATIC && speedEnabled.get());
    @SettingId private final BooleanValue notInFluid = new BooleanValue("elytrafly_not_in_fluid", false);
    @SettingId private final BooleanValue durabilityExploit = new BooleanValue("elytrafly_durability_exploit", false).visibleWhen(() -> false);
    @SettingId private final BooleanValue staticDurabilityExploitNotWhileNoMove =
            new BooleanValue("elytrafly_static_durability_exploit_not_while_no_move", false).visibleWhen(() -> false);
    @SettingId private final BooleanValue staticGlide =
            new BooleanValue("elytrafly_static_glide", false).visibleWhen(() -> mode.get() == Mode.STATIC);
    @SettingId private final NumberValue<Float> staticVerticalGlide =
            new NumberValue<Float>("elytrafly_static_glide_vertical", 0.01f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.STATIC && staticGlide.get());
    @SettingId private final NumberValue<Float> staticHorizontalGlide =
            new NumberValue<Float>("elytrafly_static_glide_horizontal", 0.0f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.STATIC && staticGlide.get());
    private boolean isVulcanMode() {
        return mode.get() == Mode.VULCAN_297;
    }

    @BindSetting @SettingId("vulcan_boost_key") private final ActionBind vulcanBoostKey = new ActionBind(new KeyBindValue("elytrafly_vulcan_boost_key", "NONE"), BindMode.HOLD)
            .visibleWhen(this::isVulcanMode)
            .withExecutionGate(() -> isEnabled() && isVulcanMode());
    private boolean isControlOrGrimMode() {
        Mode current = mode.get();
        return current == Mode.CONTROL || current == Mode.GRIM;
    }

    @SettingId private final BooleanValue waterDragReduction = new BooleanValue("elytrafly_water_drag_reduction", false).visibleWhen(this::isVulcanMode);
    @SettingId private final NumberValue<Float> boostSpeed =
            new NumberValue<Float>("elytrafly_boost_speed", 0.018f, 0.001f, 2.0f).visibleWhen(() -> mode.get() == Mode.BOOST);
    @SettingId private final NumberValue<Float> boostAcceleration =
            new NumberValue<Float>("elytrafly_boost_acceleration", 0.018f, 0.001f, 0.1f).visibleWhen(() -> mode.get() == Mode.BOOST);
    @SettingId private final BooleanValue boostAutoBoost =
            new BooleanValue("elytrafly_boost_auto_boost", true).visibleWhen(() -> mode.get() == Mode.BOOST);
    @SettingId private final NumberValue<Float> boostVerticalControl =
            new NumberValue<Float>("elytrafly_boost_vertical_control", 0.0f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.BOOST);
    @SettingId private final BooleanValue boostSmartGround =
            new BooleanValue("elytrafly_boost_smart_ground", true).visibleWhen(() -> mode.get() == Mode.BOOST);
    @SettingId private final NumberValue<Float> boostGroundDistance =
            new NumberValue<Float>("elytrafly_boost_ground_distance", 3.0f, 1.5f, 7.0f).visibleWhen(() -> mode.get() == Mode.BOOST && boostSmartGround.get());
    @SettingId private final BooleanValue boostDiveMechanics =
            new BooleanValue("elytrafly_boost_dive_mechanics", false).visibleWhen(() -> mode.get() == Mode.BOOST);
    @SettingId private final NumberValue<Float> boostDiveAcceleration =
            new NumberValue<Float>("elytrafly_boost_dive_acceleration", 0.05f, 0.01f, 0.1f).visibleWhen(() -> mode.get() == Mode.BOOST && boostDiveMechanics.get());
    @SettingId private final NumberValue<Float> boostDiveEfficiency =
            new NumberValue<Float>("elytrafly_boost_dive_efficiency", 0.8f, 0.4f, 1.5f).visibleWhen(() -> mode.get() == Mode.BOOST && boostDiveMechanics.get());
    @SettingId private final BooleanValue fireworkConsiderInventory =
            new BooleanValue("elytrafly_firework_consider_inventory", false).visibleWhen(() -> mode.get() == Mode.FIREWORK || isControlOrGrimMode());
    @SettingId private final NumberValue<Float> controlSpeedTarget =
            new NumberValue<Float>("elytrafly_control_speed_target", 30.0f, 10.0f, 80.0f).visibleWhen(this::isControlOrGrimMode);
    @SettingId private final NumberValue<Float> controlClimbPitch =
            new NumberValue<Float>("elytrafly_control_climb_pitch", 40.0f, 5.0f, 80.0f).visibleWhen(this::isControlOrGrimMode);
    @SettingId private final NumberValue<Float> controlDivePitch =
            new NumberValue<Float>("elytrafly_control_dive_pitch", 35.0f, 5.0f, 80.0f).visibleWhen(this::isControlOrGrimMode);
    @SettingId private final NumberValue<Float> controlTurnSpeed =
            new NumberValue<Float>("elytrafly_control_turn_speed", 12.0f, 1.0f, 60.0f).visibleWhen(this::isControlOrGrimMode);
    @SettingId private final BooleanValue controlHoldAltitude =
            new BooleanValue("elytrafly_control_hold_altitude", true).visibleWhen(this::isControlOrGrimMode);
    @SettingId private final NumberValue<Float> controlMinSpeed =
            new NumberValue<Float>("elytrafly_control_min_speed", 18.0f, 5.0f, 60.0f).visibleWhen(this::isControlOrGrimMode);
    @SettingId private final BooleanValue controlAutoFirework =
            new BooleanValue("elytrafly_control_auto_firework", true).visibleWhen(this::isControlOrGrimMode);
    @SettingId private final NumberValue<Integer> fireworkCooldownMin =
            new NumberValue<Integer>("elytrafly_firework_cooldown_min", 20, 0, 300).visibleWhen(() -> mode.get() == Mode.FIREWORK);
    @SettingId private final NumberValue<Integer> fireworkCooldownMax =
            new NumberValue<Integer>("elytrafly_firework_cooldown_max", 20, 0, 300).visibleWhen(() -> mode.get() == Mode.FIREWORK);
    @SettingId private final BooleanValue aimFirework =
            new BooleanValue("elytrafly_firework_silent_rotation", false).visibleWhen(() -> mode.get() == Mode.FIREWORK);
    @SettingId private final NumberValue<Float> fireworkPitch =
            new NumberValue<Float>("elytrafly_firework_pitch", 0.0f, -90.0f, 90.0f).visibleWhen(() -> mode.get() == Mode.FIREWORK && aimFirework.get());
    @SettingId private final BooleanValue fireworkVelocityControl =
            new BooleanValue("elytrafly_firework_velocity_control", false).visibleWhen(() -> false);
    @SettingId private final NumberValue<Float> fireworkVelocityFactor =
            new NumberValue<Float>("elytrafly_firework_velocity_factor", 1.0f, 0.0f, 20.0f).visibleWhen(() -> false);
    @SettingId private final BooleanValue packetAutoStart =
            new BooleanValue("elytrafly_packet_auto_start", true).visibleWhen(() -> mode.get() == Mode.PACKET);
    @SettingId private final EnumValue<PacketSubMode> packetSubMode =
            new EnumValue<>("elytrafly_packet_sub_mode", PacketSubMode.NORMAL, PacketSubMode.values()).visibleWhen(() -> mode.get() == Mode.PACKET);
    @SettingId private final BooleanValue packetCancelCorrections =
            new BooleanValue("elytrafly_packet_cancel_corrections", false).visibleWhen(() -> mode.get() == Mode.PACKET);
    private boolean needsToRestart;
    private Mode lastMode = mode.get();
    private float currentAcceleration;
    private float currentDiveSpeed;
    private boolean cachedGroundCheck;
    private int groundCheckCooldown;
    private int fireworkSkipTicks;
    private Mode queuedFireworkMode;
    private boolean pendingFireworkSlotPrep;
    private int pendingFireworkSlotPrepTicks;
    private int fireworkPendingSelectTarget = -1;
    private int preFireworkClientSlot = -1;
    private int preparedFireworkSlot = -1;
    private int lastPacketStartTick = Integer.MIN_VALUE;
    private boolean controlActive;
    private boolean controlHolding;
    private float controlHeading;
    private double controlHoldY;
    private final GrimGlideState grimGlideState = new GrimGlideState();
    private final VulcanBuffer vulcanLimit = new VulcanBuffer(1.0, 0.25);
    private final VulcanBuffer vulcanAcceleration = new VulcanBuffer(6.0, 0.125);
    private final VulcanBuffer vulcanRapidAcceleration = new VulcanBuffer(3.0, 0.1);
    private final VulcanBuffer vulcanAscendingAcceleration = new VulcanBuffer(4.0, 0.1);
    private final VulcanBuffer vulcanAscent = new VulcanBuffer(4.0, 0.1);
    private final VulcanBuffer vulcanStall = new VulcanBuffer(8.0, 0.125);
    private final VulcanBuffer vulcanHorizontalPattern = new VulcanBuffer(4.0, 0.1);
    private final VulcanBuffer vulcanVerticalPattern = new VulcanBuffer(4.0, 0.1);
    private double vulcanLastX;
    private double vulcanLastY;
    private double vulcanLastZ;
    private double vulcanLastSpeed = Double.NaN;
    private double vulcanLastVertical = Double.NaN;
    private int vulcanLastTick = Integer.MIN_VALUE;
    private int vulcanFlyingTicks;
    private double vulcanProjectedLimit;
    private double vulcanProjectedAcceleration;
    private double vulcanProjectedAscent;
    private double vulcanProjectedMotion;
    private double vulcanProjectedRapid;
    private double vulcanProjectedAscending;
    private int vulcanCorrectionCooldown;
    private int vulcanLastGlideTick = Integer.MIN_VALUE;

    {
        toggleBind.set(combatant.client.input.InputKeyCatalog.parseValidChord("LEFT_ALT+L"));
    }

    @Override
    public void onEnable() {
        resetRuntimeState();
        lastMode = mode.get();
    }

    @Override
    public void onDisable() {
        vulcanLastGlideTick = Integer.MIN_VALUE;
        GaugeRegistry.removeOwner("elytrafly");
        RotationManager.INSTANCE.clear(this);
        restorePreFireworkSlot();
        InventorySwap.INSTANCE.releaseHotbar(this);
        resetRuntimeState();
    }

    @EventHandler(priority = -10)
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled()) return;
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null || mc.getConnection() == null
                || !player.isFallFlying() || shouldNotOperate(player) || shouldStopOperating(player)) {
            cancelPendingFireworkSlotPrep();
            return;
        }

        if (!pendingFireworkSlotPrep) return;
        Mode currentMode = mode.get();
        boolean modeSupported = currentMode == Mode.GRIM || currentMode == Mode.CONTROL || currentMode == Mode.FIREWORK;
        if (currentMode == Mode.GRIM && !controlAutoFirework.get()) {
            cancelPendingFireworkSlotPrep();
            return;
        }
        boolean usable = modeSupported && shouldUseFirework(player);
        boolean gateBlocked = currentMode == Mode.GRIM
                && (!RotationManager.INSTANCE.ownsActiveRotation(this)
                || !PacketWindow.INSTANCE.slotChangeAllowed());
        FireworkPrepAction action = fireworkPrepAction(
                ++pendingFireworkSlotPrepTicks, modeSupported, usable, gateBlocked);
        if (action == FireworkPrepAction.CANCEL) {
            cancelPendingFireworkSlotPrep();
            return;
        }

        boolean offhandRocket = player.getOffhandItem().is(Items.FIREWORK_ROCKET);
        int targetSlot = offhandRocket
                ? InventorySwap.INSTANCE.clientSelectedSlot()
                : findHotbarFireworkSlot(player);
        if (targetSlot < 0) {
            cancelPendingFireworkSlotPrep();
            return;
        }

        // A deferred firework switch may already have reached the server while the raw client slot is still old;
        // remember the original slot before anything confirms or consumes the deferred request.
        int deferredOrigin = offhandRocket ? -1 : InventorySwap.INSTANCE.deferredSelectOriginSlot(targetSlot);
        if (!offhandRocket && preFireworkClientSlot < 0 && deferredOrigin >= 0 && deferredOrigin != targetSlot) {
            preFireworkClientSlot = deferredOrigin;
            preparedFireworkSlot = targetSlot;
        }
        if (action == FireworkPrepAction.WAIT) {
            if (!offhandRocket && InventorySwap.INSTANCE.pendingSelectSlot() == targetSlot) {
                fireworkPendingSelectTarget = targetSlot;
            }
            return;
        }

        int currentClientSlot = InventorySwap.INSTANCE.clientSelectedSlot();
        if (InventorySwap.INSTANCE.selectHotbar(targetSlot, this)) {
            int restoreFrom = offhandRocket ? -1
                    : currentClientSlot != targetSlot ? currentClientSlot : deferredOrigin;
            if (!offhandRocket && preFireworkClientSlot < 0
                    && restoreFrom >= 0 && restoreFrom != targetSlot) {
                preFireworkClientSlot = restoreFrom;
                preparedFireworkSlot = targetSlot;
            }
            if (!offhandRocket) fireworkPendingSelectTarget = -1;
            pendingFireworkSlotPrep = false;
            pendingFireworkSlotPrepTicks = 0;
        } else if (!offhandRocket && InventorySwap.INSTANCE.pendingSelectSlot() == targetSlot) {
            fireworkPendingSelectTarget = targetSlot;
        }
    }

    @Override
    public void onTick() {
        GaugeRegistry.updateAnnotated("elytrafly", this);
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null) {
            RotationManager.INSTANCE.clear(this);
            restorePreFireworkSlot();
            resetRuntimeState();
            return;
        }

        syncModeChange();
        tickFireworkCooldown();
        if (!vulcanMotionActive(player) && vulcanLastTick != Integer.MIN_VALUE) {
            resetVulcanState();
        }

        if (shouldNotOperate(player) || shouldStopOperating(player)) {
            ElytraRecastUtil.INSTANCE.reset(this);
            RotationManager.INSTANCE.release(this);
            restorePreFireworkSlot();
            resetModeState(mode.get());
            return;
        }

        if (player.isFallFlying()) {
            ElytraRecastUtil.INSTANCE.reset(this);
            if (preFireworkClientSlot >= 0 && queuedFireworkMode == null && !pendingFireworkSlotPrep) {
                restorePreFireworkSlot();
            }
            if (mode.get() == Mode.BOOST) applyBoostTick(player);
            return;
        }

        queuedFireworkMode = null;
        pendingFireworkSlotPrep = false;
        pendingFireworkSlotPrepTicks = 0;
        restorePreFireworkSlot();
        controlActive = false;
        controlHolding = false;
        grimGlideState.reset();
        RotationManager.INSTANCE.release(this);
        Mode currentMode = mode.get();
        if (currentMode == Mode.BOOST) resetBoostState();
        if (currentMode != Mode.PACKET) {
            if (ElytraRecastUtil.INSTANCE.isOwnedByOther(this)) {
                return;
            }
            boolean autoStart = currentMode == Mode.GRIM;
            boolean jumpPressed = mc.options != null && mc.options.keyJump.isDown();
            boolean manualFlightStart = (currentMode == Mode.CONTROL || currentMode == Mode.FIREWORK)
                    && (instantStart.get() || jumpPressed);
            if (autoStart && !player.onGround() && !player.isFallFlying()
                    && !shouldUseFirework(player) && hasGroundBelow(player, GRIM_OPEN_AIR_CLEARANCE)
                    && canPacketStartGliding(player) && player.tickCount != lastPacketStartTick
                    && isMovingHorizontally()) {
                player.startFallFlying();
                sendStartGlidingPacket(player);
                lastPacketStartTick = player.tickCount;
                ElytraRecastUtil.INSTANCE.reset(this);
            } else if (autoStart || manualFlightStart || (instantStart.get() && jumpPressed)) {
                boolean requireJump = !autoStart && !instantStart.get();
                ElytraRecastUtil.INSTANCE.request(this, player, recastModeFor(currentMode), requireJump, false, 0, autoStart);
            } else {
                ElytraRecastUtil.INSTANCE.reset(this);
            }
        } else {
            ElytraRecastUtil.INSTANCE.reset(this);
        }
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        RotationManager.INSTANCE.clear(this);
        preFireworkClientSlot = -1;
        resetRuntimeState();
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null) return;
        if (event.getType() != MoverType.SELF) return;
        if (!isEnabled() || !player.isFallFlying() || shouldNotOperate(player) || shouldStopOperating(player)) return;

        switch (mode.get()) {
            case STATIC -> applyStaticMove(event, player);
            case BOOST -> applyBoostMove(event, player);
            default -> {
            }
        }
    }

    @EventHandler(priority = ROTATION_EVENT_PRIORITY)
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (event.getType() != RotationUpdateEvent.Type.PRE) return;
        queuedFireworkMode = null;
        LocalPlayer player = mc != null ? mc.player : null;
        if (!isEnabled() || player == null || mc.level == null) {
            controlActive = false;
            controlHolding = false;
            cancelPendingFireworkSlotPrep();
            RotationManager.INSTANCE.clear(this);
            return;
        }
        Mode currentMode = mode.get();
        if (!player.isFallFlying() || shouldNotOperate(player) || shouldStopOperating(player)) {
            if (currentMode == Mode.GRIM && !shouldNotOperate(player) && !shouldStopOperating(player)
                    && isGrimBounceWithoutFireworksActive(player)) {
                applyGrimBouncePreAim(player);
                return;
            }
            controlActive = false;
            controlHolding = false;
            cancelPendingFireworkSlotPrep();
            RotationManager.INSTANCE.release(this);
            return;
        }
        if (currentMode == Mode.CONTROL) {
            applyControl(player);
            return;
        }
        if (currentMode == Mode.GRIM) {
            applyGrimFlight(player);
            return;
        }
        controlActive = false;
        controlHolding = false;
        if (currentMode == Mode.FIREWORK && shouldUseFirework(player)) {
            if (aimFirework.get()) {
                applyFireworkAim(player);
            } else {
                RotationManager.INSTANCE.release(this);
                queuedFireworkMode = Mode.FIREWORK;
            }
            return;
        }
        RotationManager.INSTANCE.release(this);
    }

    private void queueSilentRotation(float yaw, float pitch, int priority, int resetTicks) {
        Rotation rotation = new Rotation(yaw, Math.clamp(pitch, -90.0f, 90.0f), false);
        RotationTarget plan = new RotationTarget(
                rotation,
                null,
                List.of(),
                Math.max(2, resetTicks),
                0.5f,
                false,
                MovementCorrection.SILENT,
                null
        );
        RotationManager.INSTANCE.setRotationTarget(plan, priority, this);
    }

    private Rotation resolveSilentBaseRotation(LocalPlayer player) {
        Rotation current = RotationManager.INSTANCE.ownsActiveRotation(this)
                ? RotationManager.INSTANCE.getCurrentRotation()
                : null;
        if (current != null) return current;
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        if (server != null && server != Rotation.ZERO) return server;
        return new Rotation(player.getYRot(), player.getXRot(), true);
    }

    private void applyFireworkAim(LocalPlayer player) {
        Rotation base = resolveSilentBaseRotation(player);
        float targetYaw = player.getYRot();
        float targetPitch = Math.clamp(fireworkPitch.get(), -90.0f, 90.0f);

        ThreadLocalRandom random = ThreadLocalRandom.current();
        float step = 12.0f * (0.85f + 0.3f * random.nextFloat());
        float yawDiff = RotationUtil.angleDifference(targetYaw, base.yaw());
        float pitchDiff = targetPitch - base.pitch();
        float yawStep = Math.clamp(yawDiff, -step, step);
        float pitchStep = Math.clamp(pitchDiff, -step, step);
        float yawRemaining = yawDiff - yawStep;
        float pitchRemaining = pitchDiff - pitchStep;

        float newYaw = base.yaw() + yawStep;
        float newPitch = base.pitch() + pitchStep;
        if (Math.abs(yawRemaining) < 1.0f && Math.abs(pitchRemaining) < 1.0f) {
            float yawJitter = (random.nextFloat() - 0.5f) * 0.5f;
            float pitchJitter = (random.nextFloat() - 0.5f) * 0.4f;
            if (Math.abs(yawJitter) < 0.05f) {
                yawJitter = Math.copySign(0.12f, random.nextBoolean() ? 1.0f : -1.0f);
            }
            if (Math.abs(pitchJitter) < 0.04f) {
                pitchJitter = Math.copySign(0.10f, random.nextBoolean() ? 1.0f : -1.0f);
            }
            newYaw += yawJitter;
            newPitch += pitchJitter;
        }
        newPitch = Math.clamp(newPitch, -90.0f, 90.0f);

        queueSilentRotation(newYaw, newPitch, FIREWORK_ROTATION_PRIORITY, 3);
        if (Math.abs(yawRemaining) <= 10.0f && Math.abs(pitchRemaining) <= 1.0f) {
            queuedFireworkMode = Mode.FIREWORK;
        }
    }

    public boolean shouldNotOperate() {
        return mc == null || mc.player == null || shouldNotOperate(mc.player);
    }

    @GaugeConnect(id = "speed", labelKey = "hud.gauges.elytrafly.speed",
            readiness = GaugeRegistry.Readiness.CONTINUOUS, hideAfterMillis = 1100)
    private GaugeRegistry.Sample vulcanSpeedGauge() {
        return vulcanGauge(Math.max(vulcanLimit.used, vulcanProjectedLimit), vulcanLimit.limit);
    }

    @GaugeConnect(id = "acceleration", labelKey = "hud.gauges.elytrafly.acceleration",
            readiness = GaugeRegistry.Readiness.CONTINUOUS, hideAfterMillis = 1100)
    private GaugeRegistry.Sample vulcanAccelerationGauge() {
        return vulcanGauge(Math.max(Math.max(
                        Math.max(vulcanAcceleration.used, vulcanProjectedAcceleration) / vulcanAcceleration.limit,
                        Math.max(vulcanRapidAcceleration.used, vulcanProjectedRapid) / vulcanRapidAcceleration.limit),
                        Math.max(vulcanAscendingAcceleration.used, vulcanProjectedAscending) / vulcanAscendingAcceleration.limit), 1.0D);
    }

    @GaugeConnect(id = "vertical", labelKey = "hud.gauges.elytrafly.vertical",
            readiness = GaugeRegistry.Readiness.CONTINUOUS, hideAfterMillis = 1100)
    private GaugeRegistry.Sample vulcanVerticalGauge() {
        return vulcanGauge(Math.max(Math.max(vulcanAscent.used, vulcanProjectedAscent) / vulcanAscent.limit,
                Math.max(vulcanVerticalPattern.used / vulcanVerticalPattern.limit,
                        vulcanStall.used / vulcanStall.limit)), 1.0D);
    }

    private GaugeRegistry.Sample vulcanGauge(double used, double max) {
        boolean active = isEnabled() && mode.get() == Mode.VULCAN_297
                && mc != null && mc.player != null && vulcanMotionActive(mc.player);
        float fill = (float) (1.0 - Math.clamp(used / max, 0.0, 1.0));
        return new GaugeRegistry.Sample(fill, true,
                active, GaugeRegistry.Flow.DRAIN, "");
    }

    private static boolean vulcanMotionActive(LocalPlayer player) {
        return player != null && player.isFallFlying()
                && ElytraRecastUtil.isElytraUsable(player.getItemBySlot(EquipmentSlot.CHEST));
    }

    public Vec3 predictTargetingPos(LocalPlayer player) {
        if (player == null) {
            return Vec3.ZERO;
        }

        return player.position().add(player.getDeltaMovement());
    }

    private boolean shouldNotOperate(LocalPlayer player) {
        if (player == null || mc == null || mc.player != player || mc.level == null || mc.level != player.level()
                || mc.getConnection() == null || mc.options == null || player.input == null
                || player != mc.getCameraEntity() || ClientScreen.current(mc) != null
                || !player.isAlive() || player.isRemoved() || player.isSpectator() || player.isSleeping()
                || player.isPassenger() || player.getAbilities().flying || player.hasEffect(MobEffects.LEVITATION)
                || !ElytraRecastUtil.isElytraUsable(player.getItemBySlot(EquipmentSlot.CHEST))) return true;
        ElytraTarget target = Modules.get(ElytraTarget.class);
        return target != null && target.isControllingFlight();
    }

    private void applyStaticMove(PlayerMoveEvent event, LocalPlayer player) {
        Vec3 movement = event.getMovement();
        if (movement == null) return;

        boolean useSpeed = speedEnabled.get();
        if (useSpeed && MovementUtil.isMoving()) {
            event.setMovement(applyStrafe(movement, player, horizontalSpeed.get(), 1.0));
        } else {
            double glideX = 0.0;
            double glideZ = 0.0;
            if (staticGlide.get()) {
                double len = Math.hypot(movement.x, movement.z);
                if (len > 1.0E-6) {
                    glideX = movement.x / len * staticHorizontalGlide.get();
                    glideZ = movement.z / len * staticHorizontalGlide.get();
                }
            }
            event.setMovement(new Vec3(glideX, movement.y, glideZ));
        }

        Vec3 updated = event.getMovement();
        if (updated == null) return;

        double newY;
        if (mc.options.keyJump.isDown() && useSpeed) {
            newY = verticalSpeed.get();
        } else if (mc.options.keyShift.isDown() && useSpeed) {
            newY = -verticalSpeed.get();
        } else {
            newY = staticGlide.get() ? -staticVerticalGlide.get() : 0.0;
        }

        event.setMovement(new Vec3(updated.x, newY, updated.z));
    }

    private void applyBoostTick(LocalPlayer player) {
        boolean nearGround = isNearGround(player);
        float divePullUpBoost = handleDiveMechanics(player);
        boolean shouldBoost = mc.options.keyJump.isDown()
                || boostAutoBoost.get()
                || divePullUpBoost > 0.0f;

        handleBoostAcceleration(shouldBoost);

        if (MovementUtil.isMoving()) {
            double speed = calculateEffectiveBoostSpeed(player, nearGround);
            player.setDeltaMovement(applyStrafe(player.getDeltaMovement(), player, speed, 1.0));
        }
    }

    private void applyBoostMove(PlayerMoveEvent event, LocalPlayer player) {
        Vec3 movement = event.getMovement();
        if (movement == null) return;

        boolean nearGround = isNearGround(player);
        double divePullUpBoost = player.getXRot() < 0.0f && currentDiveSpeed > 0.0f
                ? (-player.getXRot() / MAX_PITCH_ANGLE) * boostDiveEfficiency.get() * currentDiveSpeed * SPEED_EFFECT_MULTIPLIER
                : 0.0;

        if (currentAcceleration > 0.0f || currentDiveSpeed > 0.0f) {
            movement = movement.add(calculateBoostVector(player, nearGround, divePullUpBoost));
        }

        double newY = calculateBoostVerticalMovement(movement, divePullUpBoost);
        event.setMovement(new Vec3(movement.x, newY, movement.z));
    }

    private boolean canPacketStartGliding(LocalPlayer player) {
        if (player == null || mc == null || mc.level == null) return false;
        if (player.onGround() || player.isFallFlying() || isInLiquid(player)
                || player.onClimbable() || player.isAutoSpinAttack()) return false;
        if (player.getDeltaMovement().y >= 0.0 || PacketWindow.INSTANCE.isPostMovement()) return false;

        var collisionBox = player.getBoundingBox()
                .inflate(-PACKET_START_COLLISION_XZ_CONTRACT, 0.0, -PACKET_START_COLLISION_XZ_CONTRACT)
                .move(0.0, PACKET_START_COLLISION_Y_OFFSET, 0.0);
        return !mc.level.getBlockCollisions(player, collisionBox).iterator().hasNext();
    }

    /** Use silent rotation so vanilla elytra physics turn the heading into flight without snapping the camera. */
    private void applyControl(LocalPlayer player) {
        Rotation base = resolveSilentBaseRotation(player);
        Vec3 velocity = player.getDeltaMovement();
        double speed = velocity.length();
        double targetSpeed = controlSpeedTarget.get() / 20.0;
        double minSpeed = controlMinSpeed.get() / 20.0;
        boolean climb = mc.options.keyJump.isDown() && !mc.options.keyShift.isDown();
        boolean dive = mc.options.keyShift.isDown() && !mc.options.keyJump.isDown();

        if (!controlActive) {
            controlActive = true;
            controlHolding = false;
            controlHeading = base.yaw();
        }

        float forward = (mc.options.keyUp.isDown() ? 1.0f : 0.0f) - (mc.options.keyDown.isDown() ? 1.0f : 0.0f);
        float strafe = (mc.options.keyRight.isDown() ? 1.0f : 0.0f) - (mc.options.keyLeft.isDown() ? 1.0f : 0.0f);
        if (forward != 0.0f || strafe != 0.0f) {
            controlHeading = player.getYRot() + (float) Math.toDegrees(Math.atan2(strafe, forward));
        }

        float up = controlClimbPitch.get();
        float down = controlDivePitch.get();
        // Climbing trades speed for height: fade the climb out near stall speed so we never hang below flying speed.
        float climbGuard = (float) Math.clamp((speed - 0.5 * minSpeed) / (0.5 * minSpeed), 0.25, 1.0);
        float maxUp = up * climbGuard;

        float desiredPitch;
        boolean belowHoldAltitude = false;
        if (climb) {
            controlHolding = false;
            desiredPitch = -maxUp;
        } else if (dive) {
            controlHolding = false;
            desiredPitch = down;
        } else if (controlHoldAltitude.get()) {
            if (!controlHolding) {
                controlHolding = true;
                controlHoldY = player.getY();
            }
            double altitudeError = controlHoldY - player.getY();
            belowHoldAltitude = altitudeError > 1.0;
            desiredPitch = computeControlHoldPitch(velocity.y, altitudeError, maxUp, down);
            boolean groundNear = hasGroundBelow(player, GRIM_OPEN_AIR_CLEARANCE);
            boolean veryClose = groundNear && hasGroundBelow(player, CONTROL_TERRAIN_FLARE_CLEARANCE);
            desiredPitch = applyControlTerrainPitchGuard(
                    desiredPitch, groundNear, veryClose, velocity.y, maxUp);
        } else {
            controlHolding = false;
            desiredPitch = computeControlSpeedPitch(speed, targetSpeed, maxUp, down);
        }

        Rotation next = stepSilentRotationComfort(base, controlHeading, desiredPitch,
                controlTurnSpeed.get(), clampComfortPitchStep(controlTurnSpeed.get()));
        float yawRemaining = RotationUtil.angleDifference(controlHeading, next.yaw());
        float pitchRemaining = desiredPitch - next.pitch();

        queueSilentRotation(next.yaw(), next.pitch(), FIREWORK_ROTATION_PRIORITY, 2);

        boolean settled = Math.abs(yawRemaining) <= SETTLE_YAW_TOLERANCE
                && Math.abs(pitchRemaining) <= SETTLE_PITCH_TOLERANCE;
        if (controlAutoFirework.get() && settled
                && needsBoost(speed, minSpeed, targetSpeed, climb || belowHoldAltitude, dive)
                && shouldUseFirework(player)) {
            queuedFireworkMode = Mode.CONTROL;
        }
    }

    /** Steer through vanilla glide physics, cruising on gentle pitch with auto-fireworks and cycling otherwise. */
    private void applyGrimFlight(LocalPlayer player) {
        Rotation base = resolveSilentBaseRotation(player);
        Vec3 velocity = player.getDeltaMovement();
        double horizontalSpeed = velocity.horizontalDistance();
        double targetSpeed = grimTargetSpeed(controlSpeedTarget.get()) / 20.0;
        double minSpeed = controlMinSpeed.get() / 20.0;
        boolean climb = mc.options.keyJump.isDown() && !mc.options.keyShift.isDown();
        boolean dive = mc.options.keyShift.isDown() && !mc.options.keyJump.isDown();

        if (!controlActive) {
            controlActive = true;
            controlHolding = false;
            controlHeading = base.yaw();
            controlHoldY = player.getY() + GRIM_START_ALTITUDE_MARGIN;
            grimGlideState.reset();
            grimGlideState.pitchCommand = Float.isFinite(base.pitch()) ? base.pitch() : 0.0f;
        }

        float forward = (mc.options.keyUp.isDown() ? 1.0f : 0.0f) - (mc.options.keyDown.isDown() ? 1.0f : 0.0f);
        float strafe = (mc.options.keyRight.isDown() ? 1.0f : 0.0f) - (mc.options.keyLeft.isDown() ? 1.0f : 0.0f);
        if (forward != 0.0f || strafe != 0.0f) {
            controlHeading = player.getYRot() + (float) Math.toDegrees(Math.atan2(strafe, forward));
        }

        float maxUp = controlClimbPitch.get();
        float down = controlDivePitch.get();
        boolean openAir = !hasGroundBelow(player, GRIM_OPEN_AIR_CLEARANCE);
        boolean nearTerrain = openAir && hasGroundBelow(player, GRIM_CRUISE_CLEARANCE_SCAN);
        double altitudeError = player.getY() - controlHoldY;
        boolean autoFirework = controlAutoFirework.get();
        boolean altitudeHold = controlHoldAltitude.get();
        var boost = FireworkUseController.INSTANCE.getBoostState(player);
        boolean boosting = boost.active() || boost.awaitingSpawn();
        boolean canLaunch = shouldUseFirework(player);
        boolean rocketAvailable = boosting || canLaunch;
        boolean manualInput = climb || dive;
        double recoverDrop = nearTerrain
                ? GRIM_CRUISE_RECOVER_LOW_CLEARANCE_DROP : GRIM_CRUISE_RECOVER_DROP;
        boolean recovering = updateGrimRocketRecovery(
                grimGlideState,
                autoFirework && altitudeHold,
                rocketAvailable,
                boosting,
                openAir,
                manualInput,
                altitudeError,
                recoverDrop,
                GRIM_CRUISE_RECOVER_TOP
        );

        float rawDesiredPitch;
        if (climb) {
            grimGlideState.phase = GrimGlidePhase.CLIMB;
            grimGlideState.speedPitchTrim = 0.0;
            rawDesiredPitch = -maxUp;
        } else if (dive) {
            grimGlideState.phase = GrimGlidePhase.DIVE;
            grimGlideState.speedPitchTrim = 0.0;
            rawDesiredPitch = down;
        } else if (!openAir) {
            // Near ground: hold level when rockets are available; pitch down to 75 deg for Grim no-firework bounce acceleration.
            grimGlideState.speedPitchTrim = 0.0;
            rawDesiredPitch = grimBouncePitch(rocketAvailable);
            grimGlideState.phase = rawDesiredPitch > GRIM_PITCH_DEADBAND ? GrimGlidePhase.DIVE : GrimGlidePhase.LEVEL;
        } else if (recovering) {
            // Climb with rockets back to the hold altitude, then level to shed upward momentum.
            grimGlideState.phase = GrimGlidePhase.CLIMB;
            grimGlideState.speedPitchTrim = 0.0;
            rawDesiredPitch = boosting && altitudeError >= GRIM_CRUISE_RECOVER_TOP
                    ? 0.0f : -maxUp * GRIM_RECOVERY_CLIMB_FACTOR;
        } else if (boosting) {
            // Hold level while the rocket adds thrust; diving against it only slows the craft.
            grimGlideState.phase = GrimGlidePhase.LEVEL;
            grimGlideState.speedPitchTrim = 0.0;
            rawDesiredPitch = 0.0f;
        } else {
            rawDesiredPitch = computeGrimSpeedPitch(
                    grimGlideState,
                    horizontalSpeed,
                    minSpeed,
                    targetSpeed,
                    maxUp,
                    down
            );
            grimGlideState.phase = rawDesiredPitch > GRIM_PITCH_DEADBAND ? GrimGlidePhase.DIVE
                    : rawDesiredPitch < -GRIM_PITCH_DEADBAND ? GrimGlidePhase.CLIMB : GrimGlidePhase.LEVEL;
        }
        if (!manualInput && openAir && nearTerrain && rawDesiredPitch > GRIM_TERRAIN_DIVE_PITCH) {
            rawDesiredPitch = GRIM_TERRAIN_DIVE_PITCH;
        }

        boolean grimNoRocketBounce = !manualInput && !openAir && !rocketAvailable;
        float commandStep = manualInput ? GRIM_MANUAL_PITCH_COMMAND_STEP
                : grimNoRocketBounce ? GRIM_BOUNCE_PITCH_STEP : GRIM_PITCH_COMMAND_STEP;
        float desiredPitch = grimNoRocketBounce
                ? stepBouncePitchCommand(grimGlideState, rawDesiredPitch, GRIM_BOUNCE_PITCH_STEP)
                : smoothGrimPitchCommand(grimGlideState, rawDesiredPitch, commandStep);

        if (noCrash.get() && mc.level != null && player.level() != null
                && velocity.horizontalDistanceSqr() > 0.09) {
            Vec3 projected = ElytraFlightPhysics.glide(velocity, new Rotation(controlHeading, desiredPitch, true), 0.08);
            Vec3 clipped = ElytraImpactDamageUtil.allowedMovement(player, player.getBoundingBox(), projected);
            if (clipped != null && ElytraImpactDamageUtil.projectedDamage(projected, clipped) > 0.0f) {
                desiredPitch = Math.min(desiredPitch, -Math.min(maxUp, 25.0f));
                grimGlideState.pitchCommand = desiredPitch;
            }
        }

        float pitchTurnStep = grimNoRocketBounce
                ? Math.max(GRIM_BOUNCE_PITCH_STEP, clampComfortPitchStep(controlTurnSpeed.get()))
                : clampComfortPitchStep(controlTurnSpeed.get());
        Rotation next = stepSilentRotationComfort(base, controlHeading, desiredPitch,
                controlTurnSpeed.get(), pitchTurnStep);
        float yawRemaining = RotationUtil.angleDifference(controlHeading, next.yaw());
        float pitchRemaining = rawDesiredPitch - next.pitch();

        queueSilentRotation(next.yaw(), next.pitch(), FIREWORK_ROTATION_PRIORITY, 2);

        boolean settled = Math.abs(yawRemaining) <= SETTLE_YAW_TOLERANCE
                && Math.abs(pitchRemaining) <= SETTLE_PITCH_TOLERANCE;
        if (wantsGrimFirework(autoFirework, openAir, climb, dive, recovering, boosting, settled,
                canLaunch, horizontalSpeed, targetSpeed, altitudeError, GRIM_CRUISE_RECOVER_TOP)) {
            queuedFireworkMode = Mode.GRIM;
        }
    }

    static float grimBouncePitch(boolean rocketAvailable) {
        return rocketAvailable ? 0.0f : GRIM_BOUNCE_PITCH;
    }

    private static float stepBouncePitchCommand(GrimGlideState state, float targetPitch, float maxStep) {
        float safeTarget = Float.isFinite(targetPitch) ? Math.clamp(targetPitch, -90.0f, 90.0f) : GRIM_BOUNCE_PITCH;
        if (state == null) return safeTarget;
        if (!Double.isFinite(state.pitchCommand)) {
            state.pitchCommand = safeTarget;
            return safeTarget;
        }
        double delta = Math.clamp((double) safeTarget - state.pitchCommand, -maxStep, maxStep);
        state.pitchCommand = Math.clamp(state.pitchCommand + delta, -90.0, 90.0);
        return (float) state.pitchCommand;
    }

    private boolean isMovingHorizontally() {
        if (mc == null || mc.options == null) return false;
        boolean fwd = mc.options.keyUp.isDown() != mc.options.keyDown.isDown();
        boolean str = mc.options.keyLeft.isDown() != mc.options.keyRight.isDown();
        return (fwd || str) && !mc.options.keyShift.isDown();
    }

    private boolean isGrimBounceWithoutFireworksActive(LocalPlayer player) {
        if (player == null || !isMovingHorizontally() || isInLiquid(player)
                || player.onClimbable() || player.isAutoSpinAttack()
                || !hasGroundBelow(player, GRIM_OPEN_AIR_CLEARANCE)) {
            return false;
        }
        var boost = FireworkUseController.INSTANCE.getBoostState(player);
        return !boost.active() && !boost.awaitingSpawn() && !shouldUseFirework(player);
    }

    private void applyGrimBouncePreAim(LocalPlayer player) {
        Rotation base = RotationManager.INSTANCE.getCurrentRotation();
        if (base == null || base.equals(Rotation.ZERO)) {
            base = new Rotation(player.getYRot(), player.getXRot(), true);
        }
        float forward = (mc.options.keyUp.isDown() ? 1.0f : 0.0f) - (mc.options.keyDown.isDown() ? 1.0f : 0.0f);
        float strafe = (mc.options.keyRight.isDown() ? 1.0f : 0.0f) - (mc.options.keyLeft.isDown() ? 1.0f : 0.0f);
        if (forward != 0.0f || strafe != 0.0f) {
            controlHeading = player.getYRot() + (float) Math.toDegrees(Math.atan2(strafe, forward));
        } else if (!controlActive) {
            controlHeading = base.yaw();
        }
        float desiredPitch = stepBouncePitchCommand(grimGlideState, GRIM_BOUNCE_PITCH, GRIM_BOUNCE_PITCH_STEP);
        float pitchStep = Math.max(GRIM_BOUNCE_PITCH_STEP, clampComfortPitchStep(controlTurnSpeed.get()));
        Rotation next = stepSilentRotationComfort(base, controlHeading, desiredPitch, controlTurnSpeed.get(), pitchStep);
        queueSilentRotation(next.yaw(), next.pitch(), FIREWORK_ROTATION_PRIORITY, 2);
    }

    static double grimTargetSpeed(double configuredBps) {
        double safe = Double.isFinite(configuredBps) && configuredBps > 0.0
                ? configuredBps : GRIM_MIN_CRUISE_TARGET_BPS;
        return Math.max(safe, GRIM_MIN_CRUISE_TARGET_BPS);
    }

    static boolean updateGrimRocketRecovery(
            GrimGlideState state,
            boolean autoFirework,
            boolean rocketAvailable,
            boolean boosting,
            boolean openAir,
            boolean manualInput,
            double altitudeError,
            double recoverDrop,
            double recoverTop
    ) {
        if (state == null) return false;
        if (!autoFirework || manualInput || !openAir) {
            state.rocketRecovering = false;
            return false;
        }
        if (!state.rocketRecovering) {
            if (rocketAvailable && altitudeError <= -recoverDrop) {
                state.rocketRecovering = true;
            }
        } else if (!boosting && (altitudeError >= recoverTop || !rocketAvailable)) {
            state.rocketRecovering = false;
        }
        return state.rocketRecovering;
    }

    static float computeGrimSpeedPitch(
            GrimGlideState state,
            double horizontalSpeed,
            double minSpeed,
            double targetSpeed,
            float maxUp,
            float down
    ) {
        if (state == null || !Double.isFinite(horizontalSpeed) || !Double.isFinite(targetSpeed)
                || targetSpeed <= 0.0) return 0.0f;
        double speedError = targetSpeed - horizontalSpeed;
        float minPitch = -Math.max(0.0f, maxUp) * GRIM_CLIMB_PITCH_FACTOR;
        float maxDown = Math.max(0.0f, down);
        double trimFloor = horizontalSpeed > Math.min(minSpeed, targetSpeed) ? minPitch : 0.0;
        // Conditional integration keeps the trim from creeping (and the pitch from buzzing) inside the deadband.
        boolean withinDeadband = Math.abs(speedError) <= GRIM_PITCH_DEADBAND;
        float trimStep = withinDeadband ? 0.0f
                : Math.clamp((float) speedError * GRIM_SPEED_INTEGRAL_GAIN,
                        -GRIM_SPEED_TRIM_STEP, GRIM_SPEED_TRIM_STEP);
        state.speedPitchTrim = Math.clamp(state.speedPitchTrim + trimStep, trimFloor, maxDown);
        if (withinDeadband && Math.abs(state.speedPitchTrim) <= 0.5) {
            return 0.0f;
        }
        float desired = (float) (state.speedPitchTrim + speedError * GRIM_SPEED_PROPORTIONAL_GAIN);
        return Float.isFinite(desired) ? Math.clamp(desired, minPitch, maxDown) : 0.0f;
    }

    static float smoothGrimPitchCommand(GrimGlideState state, float targetPitch, float maxStep) {
        float safeTarget = Float.isFinite(targetPitch) ? Math.clamp(targetPitch, -90.0f, 90.0f) : 0.0f;
        if (state == null) return safeTarget;
        float limit = Float.isFinite(maxStep) ? Math.clamp(maxStep, 0.1f, 12.0f) : GRIM_PITCH_COMMAND_STEP;
        if (!Double.isFinite(state.pitchCommand)) {
            state.pitchCommand = safeTarget;
            return safeTarget;
        }
        double delta = Math.clamp((double) safeTarget - state.pitchCommand, -limit, limit);
        double next = Math.clamp(state.pitchCommand + delta, -90.0, 90.0);
        state.pitchCommand = Double.isFinite(next) ? next : safeTarget;
        return (float) state.pitchCommand;
    }

    static float computeControlHoldPitch(double verticalVelocity, double altitudeError, float maxUp, float down) {
        if (!Double.isFinite(verticalVelocity) || !Double.isFinite(altitudeError)) return 0.0f;
        float desired = (float) (verticalVelocity * CONTROL_HOLD_VELOCITY_GAIN - altitudeError * CONTROL_HOLD_ALTITUDE_GAIN);
        if (!Float.isFinite(desired)) return 0.0f;
        return Math.clamp(desired, -Math.max(0.0f, maxUp), Math.max(0.0f, down));
    }

    static float applyControlTerrainPitchGuard(float desiredPitch, boolean groundNear, boolean veryClose,
                                               double verticalVelocity, float maxUp) {
        float guarded = Float.isFinite(desiredPitch) ? desiredPitch : 0.0f;
        if (!groundNear) return guarded;
        guarded = Math.min(guarded, 0.0f);
        if (veryClose && Double.isFinite(verticalVelocity) && verticalVelocity < 0.0) {
            guarded = Math.min(guarded, -Math.min(Math.max(0.0f, maxUp), CONTROL_TERRAIN_FLARE_PITCH));
        }
        return guarded;
    }

    static float computeControlSpeedPitch(double speed, double targetSpeed, float maxUp, float down) {
        if (!Double.isFinite(speed) || !Double.isFinite(targetSpeed) || targetSpeed <= 0.0) return 0.0f;
        float desired = (float) ((targetSpeed - speed) / targetSpeed * 60.0);
        if (!Float.isFinite(desired)) return 0.0f;
        return Math.clamp(desired, -Math.max(0.0f, maxUp), Math.max(0.0f, down));
    }

    static boolean wantsGrimFirework(
            boolean autoFirework,
            boolean openAir,
            boolean climb,
            boolean dive,
            boolean recovering,
            boolean boosting,
            boolean settled,
            boolean canLaunch,
            double horizontalSpeed,
            double targetSpeed,
            double altitudeError,
            double recoverTop
    ) {
        if (!autoFirework || !settled || dive || !canLaunch) return false;
        if (climb) return horizontalSpeed < targetSpeed;
        if (recovering) return altitudeError < recoverTop;
        if (!openAir) return horizontalSpeed < targetSpeed;
        if (boosting) return false;
        double kickSpeed = Math.min(targetSpeed - GRIM_ROCKET_KICK_MARGIN, GRIM_ROCKET_KICK_SPEED);
        return horizontalSpeed < kickSpeed;
    }

    static float computeGrimCruisePitch(double altitudeError, float maxUp) {
        if (altitudeError < GRIM_CRUISE_LOW_ALTITUDE) {
            return -maxUp * GRIM_CRUISE_CLIMB_FACTOR;
        }
        if (altitudeError > GRIM_CRUISE_HIGH_ALTITUDE) {
            return GRIM_CRUISE_DIVE_PITCH;
        }
        return 0.0f;
    }

    private boolean hasGroundBelow(LocalPlayer player, double clearance) {
        if (player == null || mc == null || mc.level == null) return false;
        return mc.level.getBlockCollisions(
                player,
                player.getBoundingBox().expandTowards(0.0, -clearance, 0.0)
        ).iterator().hasNext();
    }

    static Rotation stepSilentRotation(Rotation base, float targetYaw, float targetPitch, float turnSpeed) {
        return stepSilentRotationComfort(base, targetYaw, targetPitch, turnSpeed, 12.0f);
    }

    static Rotation stepSilentRotationComfort(Rotation base, float targetYaw, float targetPitch,
                                               float turnSpeed, float pitchLimit) {
        // Keep the pitch transition independent of steering speed. RotationManager quantizes once.
        float baseYaw = base != null && Float.isFinite(base.yaw()) ? base.yaw() : 0.0f;
        float basePitch = base != null && Float.isFinite(base.pitch())
                ? Math.clamp(base.pitch(), -90.0f, 90.0f) : 0.0f;
        float safeYaw = Float.isFinite(targetYaw) ? targetYaw : baseYaw;
        float safePitch = Float.isFinite(targetPitch) ? Math.clamp(targetPitch, -90.0f, 90.0f) : basePitch;
        float yawLimit = Float.isFinite(turnSpeed) ? Math.clamp(turnSpeed, 0.1f, 90.0f) : 12.0f;
        float pitchStepLimit = Float.isFinite(pitchLimit) ? Math.clamp(pitchLimit, 0.1f, 12.0f) : 8.0f;
        float yawStep = Math.clamp(RotationUtil.angleDifference(safeYaw, baseYaw), -yawLimit, yawLimit);
        float pitchStep = Math.clamp(safePitch - basePitch, -pitchStepLimit, pitchStepLimit);
        float newYaw = baseYaw + yawStep;
        if (!Float.isFinite(newYaw)) newYaw = baseYaw;
        float newPitch = Math.clamp(basePitch + pitchStep, -90.0f, 90.0f);
        if (!Float.isFinite(newPitch)) newPitch = basePitch;
        return new Rotation(newYaw, newPitch, false);
    }

    static float clampComfortPitchStep(float turnSpeed) {
        return Float.isFinite(turnSpeed) ? Math.clamp(turnSpeed * 0.65f, 2.0f, 8.0f) : 8.0f;
    }

    static float computeGrimTargetPitch(
            GrimGlideState state,
            double horizontalSpeed,
            double altitudeError,
            boolean openAir,
            boolean climb,
            boolean dive,
            float maxUp,
            float down,
            double targetSpeed,
            double minSpeed
    ) {
        if (climb) {
            state.phase = GrimGlidePhase.CLIMB;
            return -maxUp;
        }
        if (dive) {
            state.phase = GrimGlidePhase.DIVE;
            return down;
        }
        if (!openAir) {
            // Near ground: stay level so vanilla glide lift and speed are preserved for bounce flight.
            state.phase = GrimGlidePhase.LEVEL;
            return 0.0f;
        }

        // Trade altitude for speed when slow, and bleed excess speed back into lift when fast.
        // Without rockets energy still decays, so hold a steady glide speed rather than diving forever.
        double lowSpeed = Math.min(minSpeed, targetSpeed);
        double speedError = targetSpeed - horizontalSpeed;
        if (speedError > GRIM_PITCH_DEADBAND) {
            state.phase = GrimGlidePhase.DIVE;
            return (float) Math.min(down, speedError * GRIM_SPEED_PITCH_GAIN);
        }
        if (speedError < -GRIM_PITCH_DEADBAND && horizontalSpeed > lowSpeed) {
            state.phase = GrimGlidePhase.CLIMB;
            return (float) Math.max(-maxUp * GRIM_CLIMB_PITCH_FACTOR, speedError * GRIM_SPEED_PITCH_GAIN);
        }
        state.phase = GrimGlidePhase.LEVEL;
        return 0.0f;
    }

    enum GrimGlidePhase {
        DIVE,
        CLIMB,
        LEVEL
    }

    static final class GrimGlideState {
        GrimGlidePhase phase;
        double speedPitchTrim;
        double pitchCommand = Double.NaN;
        boolean rocketRecovering;

        void reset() {
            phase = null;
            speedPitchTrim = 0.0;
            pitchCommand = Double.NaN;
            rocketRecovering = false;
        }
    }

    enum FireworkPrepAction {
        WAIT,
        PROCEED,
        CANCEL
    }

    static ElytraRecastUtil.Mode recastModeFor(Mode mode) {
        return mode == Mode.CONTROL || mode == Mode.FIREWORK || mode == Mode.GRIM
                ? ElytraRecastUtil.Mode.GRIM
                : ElytraRecastUtil.Mode.NORMAL;
    }

    static boolean needsBoost(double speed, double minSpeed, double targetSpeed, boolean ascending, boolean diving) {
        return !diving && speed < (ascending ? targetSpeed : Math.min(minSpeed, targetSpeed));
    }

    private int findHotbarFireworkSlot(LocalPlayer player) {
        if (player == null) return -1;
        int current = InventorySwap.INSTANCE.clientSelectedSlot();
        if (current >= 0 && current < 9 && player.getInventory().getItem(current).is(Items.FIREWORK_ROCKET)) {
            return current;
        }
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.FIREWORK_ROCKET)) {
                return i;
            }
        }
        return -1;
    }

    private boolean shouldPrepareHotbarFirework(LocalPlayer player) {
        if (player == null || mc == null || mc.gameMode == null || !player.isFallFlying()) return false;
        if (player.getOffhandItem().is(Items.FIREWORK_ROCKET)) {
            return InventorySwap.INSTANCE.serverSelectedSlot() != InventorySwap.INSTANCE.clientSelectedSlot();
        }
        return findHotbarFireworkSlot(player) >= 0;
    }

    static boolean shouldRestoreSlot(int original, int prepared, int selected) {
        return original >= 0 && prepared >= 0 && selected == prepared;
    }

    static FireworkPrepAction fireworkPrepAction(int elapsedTicks, boolean modeSupported,
                                                 boolean usable, boolean gateBlocked) {
        if (!modeSupported || !usable) return FireworkPrepAction.CANCEL;
        if (elapsedTicks > FIREWORK_PREP_TIMEOUT_TICKS) return FireworkPrepAction.CANCEL;
        if (gateBlocked) return FireworkPrepAction.WAIT;
        return FireworkPrepAction.PROCEED;
    }

    private void cancelPendingFireworkSlotPrep() {
        pendingFireworkSlotPrep = false;
        pendingFireworkSlotPrepTicks = 0;
        restorePreFireworkSlot();
    }

    private void restorePreFireworkSlot() {
        int pendingSelectTarget = fireworkPendingSelectTarget;
        fireworkPendingSelectTarget = -1;
        if (preFireworkClientSlot >= 0) {
            int slotToRestore = preFireworkClientSlot;
            int prepared = preparedFireworkSlot;
            preFireworkClientSlot = -1;
            preparedFireworkSlot = -1;
            if (mc != null && mc.player != null && mc.getConnection() != null
                    && shouldRestoreSlot(slotToRestore, prepared, InventorySwap.INSTANCE.effectiveSelectedSlot())) {
                InventorySwap.INSTANCE.restoreHotbar(slotToRestore);
            }
        }
        if (pendingSelectTarget >= 0 && InventorySwap.INSTANCE.pendingSelectSlot() == pendingSelectTarget) {
            int origin = InventorySwap.INSTANCE.deferredSelectOriginSlot(pendingSelectTarget);
            if (origin >= 0 && InventorySwap.INSTANCE.effectiveSelectedSlot() == pendingSelectTarget) {
                InventorySwap.INSTANCE.restoreHotbar(origin);
            } else {
                InventorySwap.INSTANCE.cancelPendingSelectSlot(pendingSelectTarget);
            }
        }
    }

    private boolean shouldUseFirework(LocalPlayer player) {
        if (!player.isFallFlying() || player.onGround() || isInLiquid(player) || player.isUsingItem()
                || fireworkSkipTicks > 0 || mc.gameMode == null || player.containerMenu != player.inventoryMenu
                || !FireworkUseController.INSTANCE.canPassCooldown(CONTROL_FIREWORK_COOLDOWN)
                || CooldownsState.MANAGER.isInPvp() && CooldownsState.MANAGER.isCooling(Items.FIREWORK_ROCKET)) return false;
        ElytraTarget target = Modules.get(ElytraTarget.class);
        if (target != null && target.isManagingFireworks()) return false;

        ItemStack rocket = player.getOffhandItem();
        if (!rocket.is(Items.FIREWORK_ROCKET)) rocket = player.getMainHandItem();
        if (!rocket.is(Items.FIREWORK_ROCKET)) {
            int max = fireworkConsiderInventory.get() ? 36 : 9;
            for (int i = 0; i < max; i++) {
                rocket = player.getInventory().getItem(i);
                if (rocket.is(Items.FIREWORK_ROCKET)) break;
            }
        }
        if (!rocket.is(Items.FIREWORK_ROCKET) || player.getCooldowns().isOnCooldown(rocket)) return false;
        var boost = FireworkUseController.INSTANCE.getBoostState(player);
        return !boost.active() && !boost.awaitingSpawn();
    }

    @EventHandler(priority = -1000)
    private void onSyncFirework(EventSync event) {
        Mode queued = queuedFireworkMode;
        queuedFireworkMode = null;
        if (queued == null || !isEnabled() || event == null || event.isCancelled() || queued != mode.get()) {
            restorePreFireworkSlot();
            return;
        }
        LocalPlayer player = mc != null ? mc.player : null;
        if (player != null) {
            launchFirework(player, queued, event);
        } else {
            restorePreFireworkSlot();
        }
    }

    static boolean canLaunchWithRotation(boolean aimed, Rotation current, EventSync event, boolean owned) {
        if (event == null || event.isCancelled() || !Float.isFinite(event.getYaw())
                || !Float.isFinite(event.getPitch()) || Math.abs(event.getPitch()) > 90.0f) return false;
        if (!aimed) return current == null && !event.hasRotationOverride();
        return owned && current != null && event.isSilentRotation()
                && current.yaw() == event.getYaw() && current.pitch() == event.getPitch();
    }

    static boolean fireworkWindowOpen(Mode mode) {
        return mode == Mode.GRIM ? PacketWindow.INSTANCE.slotChangeAllowed() : !PacketWindow.INSTANCE.isPostMovement();
    }

    private void launchFirework(LocalPlayer player, Mode queued, EventSync event) {
        if (!isEnabled() || player != mc.player || queued != mode.get()
                || shouldNotOperate(player) || shouldStopOperating(player)) {
            restorePreFireworkSlot();
            return;
        }
        Rotation current = RotationManager.INSTANCE.getCurrentRotation();
        boolean aimed = queued != Mode.FIREWORK || aimFirework.get();
        if (!fireworkWindowOpen(queued)
                || !canLaunchWithRotation(aimed, current, event,
                        RotationManager.INSTANCE.ownsActiveRotation(this))) {
            restorePreFireworkSlot();
            return;
        }
        if (!shouldUseFirework(player)) {
            restorePreFireworkSlot();
            return;
        }
        float launchYaw = queued == Mode.GRIM
                ? RotationManager.INSTANCE.resolvePacketYaw(event.getYaw()) : event.getYaw();
        if (!Float.isFinite(launchYaw)) {
            restorePreFireworkSlot();
            return;
        }
        float launchPitch = Math.clamp(event.getPitch(), -90.0f, 90.0f);
        if (noCrash.get()) {
            Vec3 boost = ElytraFlightPhysics.rocket(player.getDeltaMovement(),
                    new Rotation(launchYaw, launchPitch, true));
            Vec3 clipped = ElytraImpactDamageUtil.allowedMovement(player, player.getBoundingBox(), boost);
            if (clipped == null || ElytraImpactDamageUtil.projectedDamage(boost, clipped) > 0.0f) {
                restorePreFireworkSlot();
                return;
            }
        }
        if (FireworkUseController.INSTANCE.use(launchYaw, launchPitch,
                fireworkConsiderInventory.get(), true, true, CONTROL_FIREWORK_COOLDOWN, true)) {
            fireworkSkipTicks = (queued == Mode.CONTROL || queued == Mode.GRIM)
                    ? CONTROL_FIREWORK_COOLDOWN
                    : randomFireworkCooldown();
            pendingFireworkSlotPrep = false;
            pendingFireworkSlotPrepTicks = 0;
            restorePreFireworkSlot();
            return;
        }
        restorePreFireworkSlot();
        if (shouldPrepareHotbarFirework(player)) {
            pendingFireworkSlotPrep = true;
            pendingFireworkSlotPrepTicks = 0;
        } else {
            pendingFireworkSlotPrep = false;
            pendingFireworkSlotPrepTicks = 0;
        }
    }

    @EventHandler(priority = 20)
    private void onSyncPacketMode(EventSync event) {
        if (!isEnabled() || mode.get() != Mode.PACKET || event.isCancelled()) return;

        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null || mc.getConnection() == null
                || shouldNotOperate(player) || shouldStopOperating(player)) return;

        boolean started = false;
        if (packetAutoStart.get() && !player.isFallFlying() && canPacketStartGliding(player)
                && player.tickCount != lastPacketStartTick) {
            player.startFallFlying();
            sendStartGlidingPacket(player);
            lastPacketStartTick = player.tickCount;
            started = true;
        }

        if (packetSubMode.get() == PacketSubMode.MOTION
                && player.isFallFlying()
                && !started
                && player.tickCount % 3 != 0) {
            event.cancel();
        }
    }

    private void sendStartGlidingPacket(LocalPlayer player) {
        if (player == null || mc == null || mc.getConnection() == null) return;
        mc.getConnection().send(new ServerboundPlayerCommandPacket(
                player,
                ServerboundPlayerCommandPacket.Action.START_FALL_FLYING
        ));
    }

    static boolean isFallFlyingResetPacket(List<SynchedEntityData.DataValue<?>> packedItems) {
        if (packedItems == null || packedItems.isEmpty()) return false;
        boolean clearsFallFlying = false;
        for (SynchedEntityData.DataValue<?> item : packedItems) {
            if (item == null) continue;
            if (item.id() == SHARED_FLAGS_DATA_ID && item.value() instanceof Byte flags) {
                if ((flags & FALL_FLYING_FLAG_BIT) == 0) {
                    clearsFallFlying = true;
                    continue;
                }
                return false;
            }
            if (item.id() == POSE_DATA_ID && item.value() instanceof Pose pose && pose != Pose.FALL_FLYING) {
                continue;
            }
            return false;
        }
        return clearsFallFlying;
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!isEnabled()) return;
        if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
            RotationManager.INSTANCE.clear(this);
            ElytraRecastUtil.INSTANCE.reset(this);
            grimGlideState.reset();
            resetBoostState();
            queuedFireworkMode = null;
            pendingFireworkSlotPrep = false;
            restorePreFireworkSlot();
            controlActive = false;
            controlHolding = false;
            if (isVulcanMode()) {
                vulcanCorrectionCooldown = 30;
                vulcanLastTick = Integer.MIN_VALUE;
            }
            return;
        }
        LocalPlayer player = mc != null ? mc.player : null;
        if (mode.get() != Mode.PACKET || !packetCancelCorrections.get()
                || shouldNotOperate(player) || shouldStopOperating(player)) return;
        if (event.getPacket() instanceof ClientboundSetEntityDataPacket(
                int id, List<SynchedEntityData.DataValue<?>> packedItems
        )
                && id == player.getId()
                && player.isFallFlying()
                && isFallFlyingResetPacket(packedItems)) {
            event.cancel();
        }
    }

    @EventHandler(priority = -1000)
    private void onMovementInput(MovementInputEvent event) {
        if (!isEnabled()) return;
        LocalPlayer player = mc != null ? mc.player : null;
        if (shouldNotOperate(player) || shouldStopOperating(player)) {
            ElytraRecastUtil.INSTANCE.reset(this);
            return;
        }
        if (mode.get() == Mode.GRIM && !ElytraRecastUtil.INSTANCE.isOwnedByOther(this)
                && !isInLiquid(player) && !player.onClimbable() && !player.isAutoSpinAttack()) {
            // Apply bounce input before the recast so its press edge opens the glider even while ascending.
            applyGrimBounceInput(
                    event,
                    player.isFallFlying(),
                    player.onGround(),
                    player.getDeltaMovement().y,
                    player.isUsingItem() || SprintController.INSTANCE.isSprintBlocked()
            );
        }
        ElytraRecastUtil.INSTANCE.handleMovementInput(this, event);
    }

    static void applyGrimBounceInput(MovementInputEvent event, boolean fallFlying, boolean onGround,
                                     double verticalVelocity, boolean sprintBlocked) {
        if (event == null) return;
        if (event.isForward() && !event.isBackward() && !event.isSneak() && !sprintBlocked) {
            event.setSprint(true);
        }
        boolean movingHorizontally = !event.isSneak()
                && (event.isForward() != event.isBackward() || event.isLeft() != event.isRight());
        if (onGround) {
            if (movingHorizontally) {
                event.setJump(true);
            }
        } else if (!fallFlying && verticalVelocity >= 0.0) {
            // Release jump on ascent; the recast sequence presses it again for a fresh START_FALL_FLYING edge.
            event.setJump(false);
        }
    }

    @EventHandler
    private void onSprintControl(SprintControlEvent event) {
        if (!isEnabled() || mode.get() != Mode.GRIM) return;
        if (event.getSource() != SprintControlEvent.Source.INPUT
                && event.getSource() != SprintControlEvent.Source.MOVEMENT_TICK) {
            return;
        }
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null || shouldNotOperate(player) || shouldStopOperating(player)) return;
        if (event.getForward() > 1.0E-5F && !player.isShiftKeyDown()
                && !player.isUsingItem() && !isInLiquid(player) && !SprintController.INSTANCE.isSprintBlocked()) {
            event.setSprint(true);
        }
    }

    private Vec3 applyStrafe(Vec3 currentVelocity, LocalPlayer player, double speed, double strength) {
        if (player == null || player.input == null) return currentVelocity;

        Vec2 input = player.input.getMoveVector();
        Vec3 movementInput = new Vec3(input.x, 0.0, input.y);
        return MovementUtil.withStrafe(currentVelocity, movementInput, resolveMovementYaw(player), speed, strength);
    }

    private float resolveMovementYaw(LocalPlayer player) {
        Rotation rotation = RotationManager.INSTANCE.getCurrentRotation();
        var rotationTarget = RotationManager.INSTANCE.getActiveRotationTarget();
        if (rotation != null && rotationTarget != null && rotationTarget.movementCorrection != MovementCorrection.OFF) {
            return rotation.yaw();
        }
        return player.getYRot();
    }

    @EventHandler
    private void onWaterTravel(PlayerWaterTravelEvent event) {
        LocalPlayer player = event.getPlayer();
        if (!isEnabled() || mode.get() != Mode.VULCAN_297 || !waterDragReduction.get()
                || shouldNotOperate(player) || shouldStopOperating(player)) return;
        if (!player.isFallFlying() && (vulcanLastGlideTick == Integer.MIN_VALUE
                || player.tickCount - vulcanLastGlideTick > 2)) return;
        Vec3 incoming = event.getIncomingVelocity();
        Vec3 current = event.getVelocity();
        if (incoming == null || current == null) return;
        double before = Math.hypot(incoming.x, incoming.z);
        double after = Math.hypot(current.x, current.z);
        if (before <= 0.02D || after <= 1.0E-6D || !Double.isFinite(before) || !Double.isFinite(after)) return;
        if (incoming.x * current.x + incoming.z * current.z <= 0.0D) return;
        double target = Math.min(VULCAN_HORIZONTAL_CAP, Math.max(after, before * 0.99D));
        if (target <= after) return;
        double recovered = Math.min(target, after + 0.13D);
        double factor = recovered / after;
        event.setVelocity(new Vec3(current.x * factor, current.y, current.z * factor));
    }

    private Vec3 resolveDirectionVector(LocalPlayer player) {
        Rotation rotation = RotationManager.INSTANCE.getCurrentRotation();
        var rotationTarget = RotationManager.INSTANCE.getActiveRotationTarget();
        if (rotation != null && rotationTarget != null && rotationTarget.movementCorrection != MovementCorrection.OFF) {
            return rotation.directionVector();
        }
        return player.getViewVector(1.0f);
    }

    @EventHandler
    private void onElytraTravel(ElytraTravelEvent event) {
        LocalPlayer player = event.getPlayer();
        if (!isEnabled() || mode.get() != Mode.VULCAN_297 || mc == null || mc.player != player
                || !vulcanMotionActive(player) || shouldNotOperate(player) || shouldStopOperating(player)) return;

        int tick = player.tickCount;
        boolean alreadyProcessed = vulcanLastTick == tick;
        if (!alreadyProcessed) {
            if (vulcanLastTick != Integer.MIN_VALUE && tick != vulcanLastTick + 1)
                resetVulcanState();
            sampleVulcanTravel(player, tick);
        }

        Vec3 velocity = event.getVelocity();
        if (velocity == null || !Double.isFinite(velocity.x)
                || !Double.isFinite(velocity.y) || !Double.isFinite(velocity.z)) return;

        vulcanLastGlideTick = tick;
        // The vanilla elytra physics runs before this event. A dive can push an already
        // boosted velocity over Vulcan's X/Z limit even when our own boost was capped.
        double incomingHorizontal = Math.hypot(velocity.x, velocity.z);
        if (incomingHorizontal > VULCAN_HORIZONTAL_CAP) {
            double factor = VULCAN_HORIZONTAL_CAP / incomingHorizontal;
            velocity = new Vec3(velocity.x * factor, velocity.y, velocity.z * factor);
        }
        // Do not quantize Y to hundredths: Elytra M treats that as a snapped motion pattern.
        if (velocity.y > VULCAN_ASCENT_CAP && player.getXRot() > -20.0F) {
            velocity = new Vec3(velocity.x, VULCAN_ASCENT_CAP, velocity.z);
        }
        // On the first gliding tick no previous movement sample exists. Do not issue
        // a full 0.16/t boost on top of the transition from grounded movement.
        // During the next ticks also constrain vanilla's horizontal gain: Type G
        // reads the final displacement, not just ElytraFly's added acceleration.
        if (vulcanFlyingTicks > 0 && vulcanFlyingTicks <= VULCAN_RECAST_STABILIZATION_TICKS
                && Double.isFinite(vulcanLastSpeed) && velocity.y > -0.5D) {
            double horizontal = Math.hypot(velocity.x, velocity.z);
            double safeHorizontal = Math.max(VULCAN_G_MIN_SPEED,
                    vulcanLastSpeed + VULCAN_G_ACCELERATION_CAP);
            if (horizontal > safeHorizontal && horizontal > 0.0D) {
                double factor = safeHorizontal / horizontal;
                velocity = new Vec3(velocity.x * factor, velocity.y, velocity.z * factor);
            }
        }
        event.setVelocity(velocity);
        if (alreadyProcessed || player.onGround() || vulcanFlyingTicks == 0
                || !Double.isFinite(vulcanLastSpeed)) return;

        // Server corrections suspend additional acceleration, not the safety limits.
        if (vulcanCorrectionCooldown > 0) {
            vulcanCorrectionCooldown--;
            return;
        }
        boolean bound = !vulcanBoostKey.isNone();
        boolean pressed = bound && vulcanBoostKey.isHeld();
        Vec3 direction = resolveVulcanDirection(player);
        if (direction.lengthSqr() <= 1.0E-6D && pressed) {
            Vec3 look = resolveDirectionVector(player);
            double length = Math.hypot(look.x, look.z);
            if (length > 1.0E-6D) direction = new Vec3(look.x / length, 0.0D, look.z / length);
        }
        if (direction.lengthSqr() <= 1.0E-6D) {
            double length = Math.hypot(velocity.x, velocity.z);
            if (length > 0.1D) direction = new Vec3(velocity.x / length, 0.0D, velocity.z / length);
        }
        double speed = Math.hypot(velocity.x, velocity.z);
        double previous = vulcanLastSpeed;
        if (direction.lengthSqr() > 1.0E-6D && speed < VULCAN_HORIZONTAL_CAP) {
            boolean ascending = velocity.y > 0.0D;
            boolean burst = !ascending && (!bound || pressed);
            double amount = ascending ? 0.0D
                    : burst ? VULCAN_BURST_ACCELERATION : VULCAN_CRUISE_ACCELERATION;
            if (amount > 0.0D) {
                double low = 0.0D;
                double high = amount;
                for (int i = 0; i < 15; i++) {
                    double mid = (low + high) * 0.5D;
                    Vec3 candidate = velocity.add(direction.scale(mid));
                    double projected = Math.hypot(candidate.x, candidate.z);
                    double gain = projected - previous;
                    boolean c = vulcanFlyingTicks > 3 && gain > 0.035D && velocity.y > -0.6D;
                    boolean g = gain > VULCAN_G_ACCELERATION_CAP
                            && velocity.y > -0.5D && projected > 0.65D;
                    boolean k = vulcanFlyingTicks > 5 && velocity.y > 0.0D
                            && gain > 0.005D && projected > 0.3D;
                    boolean allowed = projected <= VULCAN_HORIZONTAL_CAP
                            && !k
                            && !g
                            && (!c || vulcanAcceleration.used + 1.0D <= vulcanAcceleration.limit - 0.35D);
                    if (allowed) low = mid;
                    else high = mid;
                }
                if (low > 1.0E-5D) {
                    Vec3 boosted = velocity.add(direction.scale(low));
                    double projected = Math.hypot(boosted.x, boosted.z);
                    if (projected > speed + 1.0E-6D) {
                        double gain = projected - previous;
                        boolean c = vulcanFlyingTicks > 3 && gain > 0.035D && velocity.y > -0.6D;
                        boolean g = gain > VULCAN_G_ACCELERATION_CAP
                                && velocity.y > -0.5D && projected > 0.65D;
                        velocity = boosted;
                        vulcanProjectedLimit = vulcanLimit.used;
                        vulcanProjectedAcceleration = Math.min(vulcanAcceleration.limit,
                                vulcanAcceleration.used + (c ? 1.0D : 0.0D));
                        vulcanProjectedRapid = Math.min(vulcanRapidAcceleration.limit,
                                vulcanRapidAcceleration.used + (g ? 1.0D : 0.0D));
                        vulcanProjectedAscending = vulcanAscendingAcceleration.used;
                        vulcanProjectedAscent = vulcanAscent.used;
                        vulcanProjectedMotion = vulcanHorizontalPattern.used;
                    }
                }
            }
        }
        event.setVelocity(velocity);
    }

    /** Only cancel the blocked velocity components when vanilla predicts actual wall damage.
     * The event runs after other ElytraFly velocity modifiers; this is not mixin policy.
     */
    @EventHandler(priority = -1000)
    private void onCrashProtection(ElytraTravelEvent event) {
        LocalPlayer player = event.getPlayer();
        if (!isEnabled() || !noCrash.get() || shouldNotOperate(player) || shouldStopOperating(player) || !player.isFallFlying()
                || mode.get() == Mode.CONTROL || mode.get() == Mode.FIREWORK || mode.get() == Mode.GRIM) return;
        Vec3 movement = event.getVelocity();
        if (movement == null || movement.horizontalDistanceSqr() <= 0.09) return;
        Vec3 clipped = ElytraImpactDamageUtil.allowedMovement(player, player.getBoundingBox(), movement);
        if (clipped == null || ElytraImpactDamageUtil.projectedDamage(movement, clipped) <= 0.0f) return;

        Vec3 safe = ElytraImpactDamageUtil.postCollisionVelocity(movement, clipped);
        event.setVelocity(new Vec3(safe.x, movement.y, safe.z));
    }

    private void sampleVulcanTravel(LocalPlayer player, int tick) {
        vulcanProjectedLimit = 0.0D;
        vulcanProjectedAcceleration = 0.0D;
        vulcanProjectedAscent = 0.0D;
        vulcanProjectedMotion = 0.0D;
        vulcanProjectedRapid = 0.0D;
        vulcanProjectedAscending = 0.0D;
        if (vulcanLastTick != Integer.MIN_VALUE && tick == vulcanLastTick + 1) {
            double speed = Math.hypot(player.getX() - vulcanLastX, player.getZ() - vulcanLastZ);
            double vertical = player.getY() - vulcanLastY;
            if (Double.isFinite(speed) && Double.isFinite(vertical)) {
                double acceleration = Double.isNaN(vulcanLastSpeed) ? 0.0 : speed - vulcanLastSpeed;
                double verticalChange = Double.isNaN(vulcanLastVertical)
                        ? 1.0 : Math.abs(vertical - vulcanLastVertical);
                vulcanFlyingTicks++;
                vulcanLimit.record(speed > 4.25);
                vulcanAcceleration.record(vulcanFlyingTicks > 3 && acceleration > 0.035 && vertical > -0.6);
                vulcanRapidAcceleration.record(acceleration > 0.031 && vertical > -0.5 && speed > 0.65);
                vulcanAscendingAcceleration.record(vulcanFlyingTicks > 5
                        && vertical > 0.0 && acceleration > 0.005 && speed > 0.3);
                vulcanAscent.record(vertical > 1.45 && player.getXRot() > -20.0f);
                vulcanStall.record(vulcanFlyingTicks > 5 && vulcanFlyingTicks < 400
                        && speed > 1.0 && Math.abs(acceleration) < 1.0E-10 && verticalChange < 1.0E-10);
                vulcanHorizontalPattern.record(speed > 0.1 && speed % 0.1 != 0.0
                        && (0.1 % (speed % 0.1)) < 1.0E-8);
                vulcanVerticalPattern.record(Math.abs(vertical) > 0.01
                        && vertical % 0.01 != 0.0 && (0.01 % (vertical % 0.01)) < 1.0E-8);
                vulcanLastSpeed = speed;
                vulcanLastVertical = vertical;
            }
        } else {
            vulcanFlyingTicks = 0;
            vulcanLastSpeed = Double.NaN;
            vulcanLastVertical = Double.NaN;
        }
        vulcanLastX = player.getX();
        vulcanLastY = player.getY();
        vulcanLastZ = player.getZ();
        vulcanLastTick = tick;
    }

    private Vec3 resolveVulcanDirection(LocalPlayer player) {
        if (player.input == null) return Vec3.ZERO;
        Vec2 movement = player.input.getMoveVector();
        double forward = movement.y;
        double sideways = movement.x;
        double length = Math.hypot(sideways, forward);
        if (length < 1.0E-4) return Vec3.ZERO;
        double yaw = Math.toRadians(resolveMovementYaw(player));
        double x = -Math.sin(yaw) * forward + Math.cos(yaw) * sideways;
        double z = Math.cos(yaw) * forward + Math.sin(yaw) * sideways;
        return new Vec3(x / length, 0.0, z / length);
    }

    private void resetVulcanState() {
        vulcanLimit.reset();
        vulcanAcceleration.reset();
        vulcanRapidAcceleration.reset();
        vulcanAscendingAcceleration.reset();
        vulcanAscent.reset();
        vulcanStall.reset();
        vulcanHorizontalPattern.reset();
        vulcanVerticalPattern.reset();
        vulcanLastTick = Integer.MIN_VALUE;
        vulcanLastSpeed = Double.NaN;
        vulcanLastVertical = Double.NaN;
        vulcanFlyingTicks = 0;
        vulcanProjectedLimit = 0.0D;
        vulcanProjectedAcceleration = 0.0D;
        vulcanProjectedAscent = 0.0D;
        vulcanProjectedMotion = 0.0D;
        vulcanProjectedRapid = 0.0D;
        vulcanProjectedAscending = 0.0D;
        vulcanCorrectionCooldown = 0;
        vulcanLastGlideTick = Integer.MIN_VALUE;
    }

    private static final class VulcanBuffer {
        private final double limit;
        private final double decay;
        private double used;

        private VulcanBuffer(double limit, double decay) {
            this.limit = limit;
            this.decay = decay;
        }

        private void record(boolean violation) {
            used = violation ? Math.min(limit + 1.0, used + 1.0)
                    : Math.max(0.0, used - decay);
        }

        private void reset() {
            used = 0.0;
        }
    }

    private boolean isNearGround(LocalPlayer player) {
        if (!boostSmartGround.get()) return false;

        groundCheckCooldown--;
        if (groundCheckCooldown <= 0) {
            cachedGroundCheck = mc.level.getBlockCollisions(
                    player,
                    player.getBoundingBox().move(0.0, -boostGroundDistance.get(), 0.0)
            ).iterator().hasNext();
            groundCheckCooldown = 3;
        }

        return cachedGroundCheck;
    }

    private float handleDiveMechanics(LocalPlayer player) {
        if (!boostDiveMechanics.get()) {
            currentDiveSpeed = Math.max(0.0f, currentDiveSpeed - DIVE_SPEED_REDUCTION);
            return 0.0f;
        }

        float oldDiveSpeed = currentDiveSpeed;
        if (player.getXRot() > DIVE_THRESHOLD_ANGLE) {
            float diveFactor = Math.min(player.getXRot() / MAX_PITCH_ANGLE, 1.0f);
            currentDiveSpeed = Math.min(
                    currentDiveSpeed + boostDiveAcceleration.get() * diveFactor,
                    MAX_DIVE_SPEED_MULTIPLIER
            );
            return 0.0f;
        }

        currentDiveSpeed = Math.max(0.0f, currentDiveSpeed - DIVE_SPEED_REDUCTION);

        if (player.getXRot() < 0.0f && oldDiveSpeed > 0.0f) {
            return oldDiveSpeed * (-player.getXRot() / MAX_PITCH_ANGLE) * boostDiveEfficiency.get();
        }

        return 0.0f;
    }

    private void handleBoostAcceleration(boolean shouldBoost) {
        float maxSpeed = boostSpeed.get();
        // Guard against zero or negative boost speed to prevent division by zero resulting in NaN/Infinity motion.
        if (maxSpeed <= 0.0f) {
            currentAcceleration = 0.0f;
            return;
        }

        if (shouldBoost && currentAcceleration < maxSpeed) {
            currentAcceleration = Math.min(
                    currentAcceleration + boostAcceleration.get() * (1.0f - currentAcceleration / maxSpeed),
                    maxSpeed
            );
            return;
        }

        if (!shouldBoost && currentAcceleration > 0.0f) {
            float accelerated = currentAcceleration * (DECELERATION_FACTOR - boostAcceleration.get());
            currentAcceleration = accelerated >= MIN_ACCELERATION_THRESHOLD ? accelerated : 0.0f;
        }
    }

    private double calculateEffectiveBoostSpeed(LocalPlayer player, boolean nearGround) {
        double baseSpeed = horizontalSpeed.get();
        double pitchReduction = player.getXRot() < 0.0f
                ? Math.abs(player.getXRot() / MAX_PITCH_ANGLE) * PITCH_REDUCTION_FACTOR
                : 0.0;
        double speedBonus = currentDiveSpeed + getSpeedEffectAmplifier(player) * SPEED_EFFECT_MULTIPLIER;
        double groundMultiplier = nearGround ? GROUND_PENALTY_FACTOR : 1.0;
        return baseSpeed * (1.0 - pitchReduction + speedBonus) * groundMultiplier;
    }

    private Vec3 calculateBoostVector(LocalPlayer player, boolean nearGround, double divePullUpBoost) {
        Vec3 look = resolveDirectionVector(player);
        double boostFactor = currentAcceleration
                + (player.getXRot() > 0.0f ? currentDiveSpeed : divePullUpBoost * DIVE_BOOST_MULTIPLIER);

        if (nearGround) {
            Vec3 scaled = new Vec3(
                    look.x * NEAR_GROUND_HORIZONTAL_BOOST,
                    look.y * NEAR_GROUND_VERTICAL_REDUCTION,
                    look.z * NEAR_GROUND_HORIZONTAL_BOOST
            );
            double len = scaled.length();
            return len > 1.0E-6 ? scaled.scale(boostFactor / len) : Vec3.ZERO;
        }

        return look.scale(boostFactor);
    }

    private double calculateBoostVerticalMovement(Vec3 movement, double divePullUpBoost) {
        double horizontal = Math.hypot(movement.x, movement.z);
        double naturalLift = horizontal * NATURAL_LIFT_FACTOR;
        double manualVertical = verticalSpeed.get() * boostVerticalControl.get();
        double baseY = movement.y - GRAVITY_COMPENSATION + naturalLift + divePullUpBoost;

        if (mc.options.keyJump.isDown() && !mc.options.keyShift.isDown()) {
            return movement.y + manualVertical + divePullUpBoost;
        }
        if (mc.options.keyShift.isDown() && !mc.options.keyJump.isDown()) {
            return movement.y - manualVertical;
        }
        return baseY;
    }

    private double getSpeedEffectAmplifier(LocalPlayer player) {
        var effect = player.getEffect(MobEffects.SPEED);
        return effect == null ? 0.0 : effect.getAmplifier() + 1.0;
    }

    private int randomFireworkCooldown() {
        int min = Math.min(fireworkCooldownMin.get(), fireworkCooldownMax.get());
        int max = Math.max(fireworkCooldownMin.get(), fireworkCooldownMax.get());
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    private boolean isInLiquid(LocalPlayer player) {
        return player != null && (player.isInWater() || player.isInLava());
    }

    private boolean shouldStopOperating(LocalPlayer player) {
        if (player == null) return false;
        return instantStop.get() && mc.options.keyShift.isDown() && player.onGround()
                || notInFluid.get() && isInLiquid(player);
    }

    private void tickFireworkCooldown() {
        if (fireworkSkipTicks > 0) {
            fireworkSkipTicks--;
        }
    }

    private void syncModeChange() {
        Mode current = mode.get();
        if (current == lastMode) {
            return;
        }

        RotationManager.INSTANCE.release(this);
        restorePreFireworkSlot();
        resetModeState(lastMode);
        ElytraRecastUtil.INSTANCE.reset(this);
        lastMode = current;
    }

    private void resetRuntimeState() {
        resetBoostState();
        fireworkSkipTicks = 0;
        pendingFireworkSlotPrep = false;
        pendingFireworkSlotPrepTicks = 0;
        fireworkPendingSelectTarget = -1;
        preFireworkClientSlot = -1;
        preparedFireworkSlot = -1;
        lastPacketStartTick = Integer.MIN_VALUE;
        controlActive = false;
        controlHolding = false;
        grimGlideState.reset();
        queuedFireworkMode = null;
        ElytraRecastUtil.INSTANCE.reset(this);
        resetVulcanState();
    }

    private void resetModeState(Mode currentMode) {
        if (currentMode == Mode.VULCAN_297) {
            resetVulcanState();
            GaugeRegistry.removeOwner("elytrafly");
        }
        if (currentMode == Mode.BOOST) {
            resetBoostState();
        }
        if (currentMode == Mode.FIREWORK || currentMode == Mode.CONTROL || currentMode == Mode.GRIM) {
            fireworkSkipTicks = 0;
            queuedFireworkMode = null;
            pendingFireworkSlotPrep = false;
            pendingFireworkSlotPrepTicks = 0;
        }
        if (currentMode == Mode.CONTROL || currentMode == Mode.GRIM) {
            controlActive = false;
            controlHolding = false;
            grimGlideState.reset();
        }
        if (currentMode == Mode.PACKET) {
            lastPacketStartTick = Integer.MIN_VALUE;
        }
    }

    private void resetBoostState() {
        currentAcceleration = 0.0f;
        currentDiveSpeed = 0.0f;
        cachedGroundCheck = false;
        groundCheckCooldown = 0;
    }

    public enum Mode implements EnumValue.AliasProvider {
        STATIC,
        VULCAN_297 {
            @Override
            public List<String> aliases() {
                return List.of("vanilla", "vulcan");
            }
        },
        BOOST,
        FIREWORK,
        CONTROL,
        GRIM,
        PACKET
    }

    public enum PacketSubMode {
        NORMAL,
        MOTION
    }
}
