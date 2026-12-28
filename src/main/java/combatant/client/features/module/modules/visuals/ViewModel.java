/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingPicker;
import combatant.client.config.SettingId;
import combatant.client.config.model.MutationResult;
import combatant.client.config.values.PickerMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.gui.preview.VisualPreviewRuntime;
import combatant.client.features.gui.preview.WorldRequiredVisualPreview;
import combatant.client.features.hmi_recode.HoldMyItems;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.playeranimator.PlayerAnimator;
import combatant.client.util.FastFps;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

@ModuleInfo(id = "viewmodel", displayName = "ViewModel", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.viewmodel.description")
public class ViewModel extends Module {
    private static final String SETTING_MODE = "mode";
    private static final String MODE_BASIC = "Basic";
    private static final String MODE_HMI = "HMI";
    private static final String SETTING_MINI_ALL = "mini_all_items";
    private static final String SETTING_MINI_ITEMS = "mini_items";
    private static final String SETTING_MINI_SCALE = "mini_scale";
    private static final String SETTING_SWING_ENABLED = "swing_enabled";
    private static final String SETTING_SWING_ALL = "swing_all_items";
    private static final String SETTING_SWING_ITEMS = "swing_items";
    private static final String SETTING_ROTATION_BYPASS_ITEMS = "rotation_bypass_items";
    private static final String SETTING_SWING_OFFSET_X = "swing_offset_x";
    private static final String SETTING_SWING_OFFSET_Y = "swing_offset_y";
    private static final String SETTING_SWING_OFFSET_Z = "swing_offset_z";
    private static final String SETTING_LIQUID_OFFSET_Z = "liquid_offset_z";
    private static final String SETTING_ANIM_PROFILE = "anim_profile";
    private static final String SETTING_ANIM_MODE = "anim_mode";
    private static final String SETTING_ANIM_SPEED = "anim_speed";
    private static final String SETTING_ANIM_STRENGTH = "anim_strength";
    private static final String SETTING_ANIM_CURVE = "anim_curve";
    private static final String SETTING_ANIM_ROTATION_SCALE = "anim_rotation_scale";
    private static final String SETTING_ANIM_TRANSLATION_SCALE = "anim_translation_scale";
    private static final String SETTING_ANIM_FOLLOW_THROUGH = "anim_follow_through";
    private static final String SETTING_ANIM_OFFHAND_STRENGTH = "anim_offhand_strength";
    private static final String SETTING_ANIM_ACCENT = "anim_accent";
    private static final String SETTING_ANIM_SPIN_ENABLED = "anim_spin_enabled";
    private static final String SETTING_ANIM_SPIN_SPEED = "anim_spin_speed";
    private static final String SETTING_ANIM_SPIN_AXIS = "anim_spin_axis";
    private static final String SETTING_EQUIP_LOWERING = "equip_lowering_factor";
    private static final String SETTING_SMOOTH_RUN_LOWERING = "smooth_run_lowering";
    private static final String SETTING_SMOOTH_RUN_LOWERING_AMOUNT = "smooth_run_lowering_amount";
    private static final String SETTING_HMI_RENDER_HOLDING_HANDS = "hmi_render_holding_hands";
    private static final String SETTING_HMI_OFFSET_X = "hmi_offset_x";
    private static final String SETTING_HMI_OFFSET_Y = "hmi_offset_y";
    private static final String SETTING_HMI_OFFSET_Z = "hmi_offset_z";
    private static final String SETTING_HMI_SWING_STYLE = "hmi_swing_style";
    private static final String SETTING_HMI_SWING_STRENGTH = "hmi_swing_strength";
    private static final String SETTING_HMI_SWORD_SWING_STRENGTH = "hmi_sword_swing_strength";
    private static final String SETTING_HMI_OFFHAND_SWING_STRENGTH = "hmi_offhand_swing_strength";
    private static final String SETTING_HMI_MOVEMENT_STRENGTH = "hmi_movement_strength";
    private static final String SETTING_HMI_LOOK_STRENGTH = "hmi_look_strength";
    private static final String SETTING_HMI_SWITCH_STRENGTH = "hmi_switch_strength";
    private static final String SETTING_HMI_USE_STRENGTH = "hmi_use_strength";
    private static final String SETTING_HMI_IMPACT_STRENGTH = "hmi_impact_strength";
    private static final String SETTING_PLAYER_RIG = "player_rig";
    private static final String SETTING_PLAYER_RIG_STYLE = "player_rig_style";
    private static final String SETTING_PLAYER_RIG_STRENGTH = "player_rig_strength";

    private static final String PROFILE_CUSTOM = "Custom";
    private static final String PROFILE_BALANCED = "Balanced";
    private static final String PROFILE_COMPETITIVE = "Competitive";
    private static final String PROFILE_CINEMATIC = "Cinematic";
    private static final String PROFILE_MINIMAL = "Minimal";
    private static final String CURVE_SMOOTH = "Smooth";
    private static final String CURVE_SNAPPY = "Snappy";
    private static final String CURVE_LINEAR = "Linear";
    private static final String CURVE_OVERSHOOT = "Overshoot";
    private static final String CURVE_CUBIC = "Cubic";
    private static final float DEFAULT_ANIM_POWER = 5.0f;
    private static final float DEFAULT_FOLLOW_THROUGH = 0.5f;
    private static final float DEFAULT_ACCENT = 0.25f;
    private static final String DEFAULT_CURVE = CURVE_SMOOTH;
    private static final String[] ANIM_MODE_OPTIONS = {
            "Back", "Smooth Down", "Block", "Smooth", "Swipe Back", "Block Down", "New", "7",
            "Forward", "Glide", "Tap", "Blocking", "Touch", "Slant", "Spin", "Helicopter", "Stab",
            "Circle", "Wave", "360 Swing", "SmoothVanilla", "SwipeBackDown", "Vanilla", "Flip", "Side",
            "Overhead", "Hammer", "Chop", "Arc", "Double", "Shake", "Shove", "Slash", "Thrust",
            "Fluid Arc", "Feather Flick", "Heavy Cleave", "Snap Slash", "Pendulum", "Orbit Twist"
    };

    public final Minecraft mc = Minecraft.getInstance();

    /* -----------------------------
     * MODE + MINI ITEMS
     * ----------------------------- */
    @SettingId(SETTING_MODE) private final ModeValue mode = new ModeValue("mode", MODE_BASIC, MODE_BASIC, MODE_HMI);
    @SettingId(SETTING_MINI_ALL) private final BooleanValue miniAll =
            new BooleanValue("mini_all_items", false);
    @SettingId(SETTING_MINI_ITEMS) @SettingPicker(PickerMode.ITEMS) private final ItemIdSetValue miniItems =
            new ItemIdSetValue("mini_items").visibleWhen(() -> !miniAll.get());
    @SettingId(SETTING_MINI_SCALE) private final NumberValue<Float> miniScale =
            new NumberValue<Float>("mini_scale", 0.65f, 0.05f, 2.0f).visibleWhen(this::isMiniScaleRelevant);

    /* -----------------------------
     * HAND POSITION / OFFSETS
     * ----------------------------- */
    @SettingId(SETTING_LIQUID_OFFSET_Z) public final NumberValue<Float> liquidOffsetZ =
            new NumberValue<Float>("liquid_offset_z", 0.0f, -2.0f, 2.0f).visibleWhen(this::isBasicMode);
    @SettingId(SETTING_SWING_ENABLED) private final BooleanValue swingEnabled =
            new BooleanValue("swing_enabled", true).visibleWhen(this::isBasicMode);
    @SettingId(SETTING_SWING_OFFSET_X) public final NumberValue<Float> swingX =
            new NumberValue<Float>("swing_offset_x", 0f, -2f, 2f).visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_SWING_OFFSET_Y) public final NumberValue<Float> swingY =
            new NumberValue<Float>("swing_offset_y", 0f, -2f, 2f).visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_SWING_OFFSET_Z) public final NumberValue<Float> swingZ =
            new NumberValue<Float>("swing_offset_z", 0f, -2f, 2f).visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_EQUIP_LOWERING) public final NumberValue<Float> equipLowering =
            new NumberValue<Float>("equip_lowering_factor", 1.0f, 0.0f, 2.0f).visibleWhen(this::isBasicMode);
    @SettingId(SETTING_SMOOTH_RUN_LOWERING) private final BooleanValue smoothRunLowering =
            new BooleanValue("smooth_run_lowering", false).visibleWhen(this::isBasicMode);
    @SettingId(SETTING_SMOOTH_RUN_LOWERING_AMOUNT) private final NumberValue<Float> smoothRunLoweringAmount =
            new NumberValue<Float>("smooth_run_lowering_amount", 0.20f, 0.0f, 1.0f)
                    .visibleWhen(() -> isBasicMode() && smoothRunLowering.get());

    /* -----------------------------
     * SWING ANIMATION
     * ----------------------------- */
    @SettingId(SETTING_SWING_ALL) private final BooleanValue swingAll =
            new BooleanValue("swing_all_items", true).visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_SWING_ITEMS) @SettingPicker(PickerMode.ITEMS) private final ItemIdSetValue swingItems =
            new ItemIdSetValue("swing_items").visibleWhen(() -> isBasicSwingActive() && !swingAll.get());
    @SettingId(SETTING_ROTATION_BYPASS_ITEMS) @SettingPicker(PickerMode.ITEMS) private final ItemIdSetValue rotationBypassItems =
            new ItemIdSetValue("rotation_bypass_items").visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_PROFILE) public final ModeValue animProfile =
            new PresetModeValue(SETTING_ANIM_PROFILE, PROFILE_CUSTOM, PROFILE_CUSTOM, PROFILE_BALANCED,
                    PROFILE_COMPETITIVE, PROFILE_CINEMATIC, PROFILE_MINIMAL)
                    .visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_MODE) public final ModeValue animMode =
            new TuningModeValue(SETTING_ANIM_MODE, "Smooth", ANIM_MODE_OPTIONS)
                    .visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_SPEED) public final NumberValue<Float> animSpeed =
            new TuningNumberValue(SETTING_ANIM_SPEED, 1.0f, 0.1f, 4.0f).visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_STRENGTH) public final NumberValue<Float> animStrength =
            new TuningNumberValue(SETTING_ANIM_STRENGTH, 5.0f, 0.1f, 10.0f).visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_CURVE) public final ModeValue animCurve =
            new TuningModeValue(SETTING_ANIM_CURVE, CURVE_SMOOTH, CURVE_SMOOTH, CURVE_SNAPPY,
                    CURVE_LINEAR, CURVE_OVERSHOOT, CURVE_CUBIC).visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_ROTATION_SCALE) public final NumberValue<Float> animRotationScale =
            new TuningNumberValue(SETTING_ANIM_ROTATION_SCALE, 1.0f, 0.0f, 2.0f)
                    .visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_TRANSLATION_SCALE) public final NumberValue<Float> animTranslationScale =
            new TuningNumberValue(SETTING_ANIM_TRANSLATION_SCALE, 1.0f, 0.0f, 2.0f)
                    .visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_FOLLOW_THROUGH) public final NumberValue<Float> animFollowThrough =
            new TuningNumberValue(SETTING_ANIM_FOLLOW_THROUGH, DEFAULT_FOLLOW_THROUGH, 0.0f, 2.0f)
                    .visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_OFFHAND_STRENGTH) public final NumberValue<Float> animOffhandStrength =
            new TuningNumberValue(SETTING_ANIM_OFFHAND_STRENGTH, 1.0f, 0.0f, 2.0f)
                    .visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_ACCENT) public final NumberValue<Float> animAccent =
            new TuningNumberValue(SETTING_ANIM_ACCENT, DEFAULT_ACCENT, 0.0f, 2.0f)
                    .visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_SPIN_ENABLED) public final BooleanValue continuousSpin =
            new BooleanValue("anim_spin_enabled", false).visibleWhen(this::isBasicSwingActive);
    @SettingId(SETTING_ANIM_SPIN_SPEED) public final NumberValue<Float> spinSpeed =
            new NumberValue<Float>("anim_spin_speed", 1.0f, 0.1f, 15.0f)
                    .visibleWhen(() -> isBasicSwingActive() && continuousSpin.get());
    @SettingId(SETTING_ANIM_SPIN_AXIS) public final ModeValue spinAxis =
            new ModeValue("anim_spin_axis", "Y", "X", "Y", "Z")
                    .visibleWhen(() -> isBasicSwingActive() && continuousSpin.get());

    /* -----------------------------
     * HMI COMPOSITION / MOTION
     * ----------------------------- */
    @SettingId(SETTING_HMI_RENDER_HOLDING_HANDS) private final BooleanValue hmiRenderHoldingHands =
            new BooleanValue("hmi_render_holding_hands", true).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_OFFSET_X) private final NumberValue<Float> hmiOffsetX =
            new NumberValue<Float>("hmi_offset_x", 0.0f, -2.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_OFFSET_Y) private final NumberValue<Float> hmiOffsetY =
            new NumberValue<Float>("hmi_offset_y", -0.18f, -2.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_OFFSET_Z) private final NumberValue<Float> hmiOffsetZ =
            new NumberValue<Float>("hmi_offset_z", 0.0f, -2.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_SWING_STYLE) private final ModeValue hmiSwingStyle = new ModeValue("hmi_swing_style", "HMI", "HMI", "Swipe Back", "Swipe Back Down", "Smooth", "Smooth Vanilla", "Back", "Overhead", "Chop", "Arc", "Stab", "Slash", "Thrust").visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_SWING_STRENGTH) private final NumberValue<Float> hmiSwingStrength =
            new NumberValue<Float>("hmi_swing_strength", 1.0f, 0.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_SWORD_SWING_STRENGTH) private final NumberValue<Float> hmiSwordSwingStrength =
            new NumberValue<Float>("hmi_sword_swing_strength", 0.80f, 0.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_OFFHAND_SWING_STRENGTH) private final NumberValue<Float> hmiOffhandSwingStrength =
            new NumberValue<Float>("hmi_offhand_swing_strength", 0.85f, 0.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_MOVEMENT_STRENGTH) private final NumberValue<Float> hmiMovementStrength =
            new NumberValue<Float>("hmi_movement_strength", 1.0f, 0.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_LOOK_STRENGTH) private final NumberValue<Float> hmiLookStrength =
            new NumberValue<Float>("hmi_look_strength", 1.0f, 0.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_SWITCH_STRENGTH) private final NumberValue<Float> hmiSwitchStrength =
            new NumberValue<Float>("hmi_switch_strength", 1.0f, 0.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_USE_STRENGTH) private final NumberValue<Float> hmiUseStrength =
            new NumberValue<Float>("hmi_use_strength", 1.0f, 0.0f, 2.0f).visibleWhen(this::isHmiModeActive);
    @SettingId(SETTING_HMI_IMPACT_STRENGTH) private final NumberValue<Float> hmiImpactStrength =
            new NumberValue<Float>("hmi_impact_strength", 0.85f, 0.0f, 2.0f).visibleWhen(this::isHmiModeActive);

    /* -----------------------------
     * THIRD-PERSON ANATOMICAL RIG
     * ----------------------------- */
    @SettingId(SETTING_PLAYER_RIG) private final BooleanValue playerRig = new BooleanValue("player_rig", false);
    @SettingId(SETTING_PLAYER_RIG_STYLE) private final ModeValue playerRigStyle = new ModeValue("player_rig_style", "Hybrid", "Hybrid", "Smooth", "Combat").visibleWhen(playerRig::get);
    @SettingId(SETTING_PLAYER_RIG_STRENGTH) private final NumberValue<Float> playerRigStrength = new NumberValue<Float>("player_rig_strength", 1.0f, 0.0f, 2.0f).visibleWhen(playerRig::get);

    private boolean applyingPreset;
    private float currentSpin = 0.0f;
    private boolean hmiBackendActive;
    private boolean playerRigBackendActive;
    private final SwingCycle leftSwing = new SwingCycle();
    private final SwingCycle rightSwing = new SwingCycle();

    /* --------------------------------------------
     * Dependent tuning values
     * -------------------------------------------- */
    private final class TuningNumberValue extends NumberValue<Float> {
        TuningNumberValue(String name, float def, float min, float max) {
            super(name, def, min, max);
        }

        @Override
        public MutationResult mutate(Float candidate) {
            MutationResult result = super.mutate(candidate);
            if (result.isApplied()) markTuningCustom();
            return result;
        }
    }

    private final class TuningModeValue extends ModeValue {
        TuningModeValue(String name, String def, String... options) {
            super(name, def, options);
        }

        @Override
        public MutationResult set(String candidate) {
            MutationResult result = super.set(candidate);
            if (result.isApplied()) markTuningCustom();
            return result;
        }
    }

    private final class PresetModeValue extends ModeValue {
        PresetModeValue(String name, String def, String... options) {
            super(name, def, options);
        }

        @Override
        public MutationResult set(String candidate) {
            boolean wasApplying = applyingPreset;
            MutationResult result = super.set(candidate);
            if (result.isApplied() && !wasApplying) applyProfile(get());
            return result;
        }
    }

    private void markTuningCustom() {
        if (applyingPreset || PROFILE_CUSTOM.equals(animProfile.get())) return;
        applyingPreset = true;
        try {
            animProfile.set(PROFILE_CUSTOM);
        } finally {
            applyingPreset = false;
        }
    }

    private void applyProfile(String profile) {
        if (profile == null || PROFILE_CUSTOM.equals(profile)) return;
        applyingPreset = true;
        try {
            switch (profile) {
                case PROFILE_BALANCED -> setAnimationProfile("Smooth", 1.0f, 5.0f, CURVE_SMOOTH,
                        1.0f, 1.0f, 0.5f, 1.0f, 0.25f);
                case PROFILE_COMPETITIVE -> setAnimationProfile("Snap Slash", 1.35f, 4.0f, CURVE_SNAPPY,
                        0.9f, 0.85f, 0.35f, 0.9f, 0.15f);
                case PROFILE_CINEMATIC -> setAnimationProfile("Fluid Arc", 0.9f, 6.5f, CURVE_CUBIC,
                        1.15f, 1.1f, 1.1f, 1.0f, 0.6f);
                case PROFILE_MINIMAL -> setAnimationProfile("Smooth", 1.0f, 2.5f, CURVE_LINEAR,
                        0.55f, 0.5f, 0.0f, 0.75f, 0.0f);
                default -> {
                }
            }
        } finally {
            applyingPreset = false;
        }
    }

    private void setAnimationProfile(String mode, float speed, float strength, String curve,
                                     float rotationScale, float translationScale, float followThrough,
                                     float offhandStrength, float accent) {
        animMode.set(mode);
        animSpeed.set(speed);
        animStrength.set(strength);
        animCurve.set(curve);
        animRotationScale.set(rotationScale);
        animTranslationScale.set(translationScale);
        animFollowThrough.set(followThrough);
        animOffhandStrength.set(offhandStrength);
        animAccent.set(accent);
    }

    /* --------------------------------------------
     * Backend lifecycle
     * -------------------------------------------- */
    public boolean isBasicModeActive() {
        return isActiveForHandRender() && isBasicMode();
    }

    public boolean isHmiModeActive() {
        return isActiveForHandRender() && MODE_HMI.equals(mode.get());
    }

    public boolean isActiveForHandRender() {
        return WorldRequiredVisualPreview.available()
                && (isEnabled() || VisualPreviewRuntime.isPreviewingModule("viewmodel"));
    }

    private boolean isBasicMode() {
        return MODE_BASIC.equals(mode.get());
    }

    private boolean isBasicSwingActive() {
        return isBasicMode() && swingEnabled.get();
    }

    private boolean isMiniScaleRelevant() {
        return miniAll.get() || !miniItems.get().isEmpty();
    }

    private void syncBackend() {
        boolean shouldUseHmi = isHmiModeActive();
        if (shouldUseHmi != hmiBackendActive) {
            if (shouldUseHmi) {
                HoldMyItems.activate();
                hmiBackendActive = true;
            } else {
                HoldMyItems.deactivate();
                hmiBackendActive = false;
            }
        }

        boolean shouldUsePlayerRig = isPlayerRigActive();
        if (shouldUsePlayerRig != playerRigBackendActive) {
            playerRigBackendActive = shouldUsePlayerRig;
            if (shouldUsePlayerRig) PlayerAnimator.invalidateScripts();
            else PlayerAnimator.close();
        }
    }

    public void syncHmiBackendForRender() {
        syncBackend();
    }

    public void onHmiResourceReload() {
        if (!isHmiModeActive()) return;
        syncBackend();
        HoldMyItems.invalidateScripts();
    }

    public boolean beginHmiReplayPass() {
        if (!isHmiModeActive()) return false;
        syncBackend();
        return HoldMyItems.beginReplayPass();
    }

    public void endHmiReplayPass() {
        HoldMyItems.endReplayPass();
    }

    public void shutdownHmiBackend() {
        if (!hmiBackendActive) return;
        hmiBackendActive = false;
        HoldMyItems.deactivate();
    }

    public boolean isPlayerRigActive() {
        return isEnabled() && playerRig.get();
    }

    public String playerRigStyle() {
        return playerRigStyle.get();
    }

    public float playerRigStrength() {
        return playerRigStrength.get();
    }

    public void shutdownPlayerRigBackend() {
        if (!playerRigBackendActive) return;
        playerRigBackendActive = false;
        PlayerAnimator.close();
    }

    @Override
    public void onEnable() {
        syncBackend();
    }

    @Override
    public void onDisable() {
        leftSwing.reset();
        rightSwing.reset();
        currentSpin = 0.0f;
        shutdownHmiBackend();
        shutdownPlayerRigBackend();
    }

    @Override
    public void onTick() {
        syncBackend();
    }

    @Override
    public void onFrame(float tickDelta) {
        syncBackend();
        if (isBasicModeActive() && swingEnabled.get() && continuousSpin.get()) {
            float dt = Math.max(0.0f, FastFps.frameTiming().frameDeltaSeconds());
            float speed = clampFinite(spinSpeed.get(), 1.0f, 0.0f, 15.0f);
            if (Float.isFinite(dt) && dt > 0.0f) {
                float next = currentSpin + dt * 60.0f * speed * 0.5f;
                currentSpin = Float.isFinite(next) ? next % 360.0f : 0.0f;
                if (currentSpin < 0.0f) currentSpin += 360.0f;
            }
        }
    }

    public boolean shouldRenderHmiHoldingHands() {
        return isHmiModeActive() && hmiRenderHoldingHands.get();
    }

    public void applyHmiBaseOffset(PoseStack matrices) {
        if (!isHmiModeActive() || matrices == null) return;
        matrices.translate(
                clampFinite(hmiOffsetX.get(), 0.0f, -2.0f, 2.0f),
                clampFinite(hmiOffsetY.get(), -0.18f, -2.0f, 2.0f),
                clampFinite(hmiOffsetZ.get(), 0.0f, -2.0f, 2.0f));
    }

    public boolean usesNativeHmiSwing() {
        return "HMI".equals(hmiSwingStyle.get());
    }

    public HoldMyItems.MotionSettings hmiMotionSettings() {
        return new HoldMyItems.MotionSettings(
                hmiSwingStrength.get(),
                hmiSwordSwingStrength.get(),
                hmiOffhandSwingStrength.get(),
                hmiMovementStrength.get(),
                hmiLookStrength.get(),
                hmiSwitchStrength.get(),
                hmiUseStrength.get(),
                hmiImpactStrength.get(),
                !usesNativeHmiSwing(),
                hmiSwingStyle.get()
        );
    }

    public boolean smoothRunLoweringEnabled() {
        return isBasicModeActive() && smoothRunLowering.get();
    }

    public float getSmoothRunLoweringAmount() {
        return clampFinite(smoothRunLoweringAmount.get(), 0.20f, 0.0f, 1.0f);
    }

    /* --------------------------------------------
     * Item checks
     * -------------------------------------------- */
    private static String itemId(ItemStack st) {
        var item = st.getItem();
        String id = ITEM_IDS.get(item);
        if (id == null) {
            id = BuiltInRegistries.ITEM.getKey(item).toString();
            ITEM_IDS.put(item, id);
        }
        return id;
    }

    private static final java.util.Map<net.minecraft.world.item.Item, String> ITEM_IDS =
            new java.util.IdentityHashMap<>();

    public boolean shouldScale(ItemStack st) {
        if (!isActiveForHandRender()) return false;
        if (miniAll.get()) return true;
        if (st == null || st.isEmpty()) return false;
        String id = itemId(st);
        return miniItems.get().contains(id);
    }

    public boolean isSwingEnabled() {
        return swingEnabled.get();
    }

    public int scaleSwingDuration(int originalTicks) {
        return scaleSwingDuration(originalTicks, animSpeed.get());
    }

    static int scaleSwingDuration(int originalTicks, float speed) {
        if (originalTicks <= 0 || !Float.isFinite(speed) || speed <= 0.0f) {
            return originalTicks;
        }
        return Math.max(1, Math.round(originalTicks / speed));
    }

    static float newModeEndPitch(float progress) {
        return progress > 0.8f ? 10.0f * Mth.sin((progress - 0.8f) / 0.2f * (float) Math.PI) : 0.0f;
    }

    public static boolean isHandAtRest(AvatarRenderState avatar, InteractionHand hand, int remainingUseTicks) {
        return avatar != null && !avatar.isAutoSpinAttack
                && !(avatar.isUsingItem && remainingUseTicks > 0 && avatar.useItemHand == hand)
                && (avatar.currentSwing == null || avatar.currentSwing.hand() != hand);
    }

    public boolean shouldSwing(ItemStack st) {
        if (!isBasicModeActive()) return false;
        return shouldSwingItem(st);
    }

    boolean shouldSwingItem(ItemStack st) {
        if (!isBasicMode()) return false;
        if (!swingEnabled.get()) return false;
        if (swingAll.get()) return true;
        if (st == null || st.isEmpty()) return false;
        String id = itemId(st);
        return swingItems.get().contains(id);
    }

    public boolean shouldBypassRotationTransform(ItemStack st) {
        if (!isBasicModeActive()) return false;
        if (st == null || st.isEmpty()) return false;
        String id = itemId(st);
        return rotationBypassItems.get().contains(id);
    }

    /* --------------------------------------------
     * Hand offsets / equip lowering / mini scale
     * -------------------------------------------- */
    public void applyBasicHandOffsets(PoseStack matrices, boolean inLiquid) {
        if (matrices == null || !isBasicModeActive()) return;
        applyBasicHandOffsets(matrices, inLiquid, swingEnabled.get(),
                swingX.get(), swingY.get(), swingZ.get(), liquidOffsetZ.get());
    }

    static void applyBasicHandOffsets(PoseStack matrices, boolean inLiquid, boolean swingEnabled,
                                      float x, float y, float z, float liquidZ) {
        if (matrices == null) return;
        float offsetX = 0.0f;
        float offsetY = 0.0f;
        float offsetZ = 0.0f;
        if (swingEnabled) {
            offsetX = clampFinite(x, 0.0f, -2.0f, 2.0f);
            offsetY = clampFinite(y, 0.0f, -2.0f, 2.0f);
            offsetZ = clampFinite(z, 0.0f, -2.0f, 2.0f);
        }
        if (inLiquid) {
            offsetZ += clampFinite(liquidZ, 0.0f, -2.0f, 2.0f);
        }
        if (offsetX != 0.0f || offsetY != 0.0f || offsetZ != 0.0f) {
            matrices.translate(offsetX, offsetY, offsetZ);
        }
    }

    public float applyEquipLowering(float equipProgress) {
        if (!isBasicModeActive()) return equipProgress;
        return scaleEquipProgress(equipProgress, equipLowering.get());
    }

    static float scaleEquipProgress(float equipProgress, float factor) {
        if (!Float.isFinite(equipProgress)) return 0.0f;
        float safeFactor = clampFinite(factor, 1.0f, 0.0f, 2.0f);
        return Math.clamp(equipProgress * safeFactor, 0.0f, 2.0f);
    }

    public void applyMini(PoseStack ms, ItemStack st) {
        if (ms == null || !shouldScale(st)) return;
        float sc = clampFinite(miniScale.get(), 0.65f, 0.05f, 2.0f);
        ms.scale(sc, sc, sc);
    }

    /* --------------------------------------------
     * SWING ANIMATIONS (revamped phase-shaped engine)
     * -------------------------------------------- */
    public void applyHeldPose(LivingEntity.SwingDescription swing, float progress, float partialTick,
                              PoseStack matrices, HumanoidArm arm) {
        if (mc == null || mc.player == null || matrices == null || arm == null) return;
        InteractionHand hand = arm == mc.player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        LivingEntity.SwingDescription active = swing != null && swing.hand() == hand ? swing : null;
        SwingCycle cycle = arm == HumanoidArm.RIGHT ? rightSwing : leftSwing;
        int durationTicks = active != null ? active.durationTicks() : 0;
        float safePartialTick = Float.isFinite(partialTick) ? partialTick : 0.0f;
        float phase = cycle.sample(active, durationTicks, progress,
                mc.player.tickCount + (double) safePartialTick);
        boolean offhand = hand == InteractionHand.OFF_HAND;
        applySwingPose(matrices, arm, new PoseRequest(
                animMode.get(), phase, animStrength.get(), continuousSpin.get(), spinAxis.get(),
                currentSpin, poseConfig(), offhand));
    }

    PoseConfig poseConfig() {
        return new PoseConfig(animCurve.get(), animRotationScale.get(), animTranslationScale.get(),
                animFollowThrough.get(), animOffhandStrength.get(), animAccent.get());
    }

    // Vanilla clears the description before recovery ends and permits a new swing halfway through.
    // Arcs are sequenced by game time so extra render passes never advance them, and rapid re-swings
    // queue behind the active arc instead of snapping or truncating it.
    static final class SwingCycle {
        private static final int MAX_QUEUED_ARCS = 4;
        private final int[] queuedDurations = new int[MAX_QUEUED_ARCS];
        private int queuedHead;
        private int queuedCount;
        private Object lastSwing;
        private double start;
        private int duration;

        void reset() {
            lastSwing = null;
            start = 0.0;
            duration = 0;
            queuedHead = 0;
            queuedCount = 0;
        }

        private void enqueue(int ticks) {
            if (ticks <= 0) return;
            if (queuedCount == MAX_QUEUED_ARCS) {
                queuedHead = (queuedHead + 1) % MAX_QUEUED_ARCS;
                queuedCount--;
            }
            queuedDurations[(queuedHead + queuedCount) % MAX_QUEUED_ARCS] = ticks;
            queuedCount++;
        }

        private int dequeue() {
            if (queuedCount == 0) return 0;
            int next = queuedDurations[queuedHead];
            queuedDurations[queuedHead] = 0;
            queuedHead = (queuedHead + 1) % MAX_QUEUED_ARCS;
            queuedCount--;
            return next;
        }

        float sample(Object swing, int ticks, float progress, double now) {
            if (!Double.isFinite(now)) now = 0.0;
            if (now < start) reset();
            if (duration > 0) {
                while (duration > 0 && now >= start + duration) {
                    start += duration;
                    duration = dequeue();
                }
            }
            if (swing != null && swing != lastSwing && ticks > 0) {
                if (duration == 0) {
                    float safeProgress = Float.isFinite(progress) ? Math.clamp(progress, 0.0f, 1.0f) : 0.0f;
                    start = now - safeProgress * ticks;
                    duration = ticks;
                } else {
                    enqueue(ticks);
                }
            }
            lastSwing = swing;
            if (duration == 0) return 0.0f;
            float raw = (float) ((now - start) / duration);
            if (!Float.isFinite(raw)) return 0.0f;
            return Math.clamp(raw, 0.0f, 1.0f);
        }
    }

    public void applySwingAnimation(float swingProg, PoseStack ms, HumanoidArm arm, ItemStack st) {
        if (mc == null || mc.player == null || st == null) return;
        if (!shouldSwing(st)) return;

        InteractionHand hand = arm == mc.player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        LivingEntity.SwingDescription currentSwing = mc.player.getCurrentSwing();
        LivingEntity.SwingDescription active = currentSwing != null && currentSwing.hand() == hand ? currentSwing : null;
        var deltaTracker = mc.getDeltaTracker();
        float partialTick = deltaTracker != null ? deltaTracker.getGameTimeDeltaPartialTick(false) : 0.0f;
        applyHeldPose(active, swingProg, partialTick, ms, arm);
    }

    record PoseConfig(String curve, float rotationScale, float translationScale, float followThrough,
                      float offhandStrength, float accent) {
        static final PoseConfig DEFAULT = new PoseConfig(DEFAULT_CURVE, 1.0f, 1.0f,
                DEFAULT_FOLLOW_THROUGH, 1.0f, DEFAULT_ACCENT);

        PoseConfig {
            curve = normalizeCurve(curve);
            rotationScale = clampFinite(rotationScale, 1.0f, 0.0f, 2.0f);
            translationScale = clampFinite(translationScale, 1.0f, 0.0f, 2.0f);
            followThrough = clampFinite(followThrough, DEFAULT_FOLLOW_THROUGH, 0.0f, 2.0f);
            offhandStrength = clampFinite(offhandStrength, 1.0f, 0.0f, 2.0f);
            accent = clampFinite(accent, DEFAULT_ACCENT, 0.0f, 2.0f);
        }
    }

    record PoseRequest(String mode, float progress, float power, boolean applySpin,
                       String spinAxis, float spinDegrees, PoseConfig config, boolean offhand) {
        PoseRequest {
            if (config == null) config = PoseConfig.DEFAULT;
        }
    }

    static void applySwingPose(PoseStack ms, HumanoidArm arm, PoseRequest request) {
        if (ms == null || request == null) return;
        HumanoidArm safeArm = arm == null ? HumanoidArm.RIGHT : arm;
        PoseConfig config = request.config();
        float dir = safeArm == HumanoidArm.RIGHT ? 1.0f : -1.0f;
        float progress = Float.isFinite(request.progress()) ? Math.clamp(request.progress(), 0.0f, 1.0f) : 0.0f;
        float power = Float.isFinite(request.power()) ? request.power() : DEFAULT_ANIM_POWER;
        float strength = Math.clamp(power / DEFAULT_ANIM_POWER, 0.0f, 2.0f);
        Shape shape = shapeFor(progress, config.curve(), config.followThrough());
        PoseBuilder b = new PoseBuilder(ms, strength, dir, config, request.offhand());
        float anim = shape.anim();
        float lead = shape.lead();
        float lag = shape.lag();
        String modeName = request.mode() == null ? "" : request.mode();

        switch (modeName) {
            case "SmoothVanilla" -> {
                b.translate(0.0f, -0.2f * anim, 0.0f);
                b.rotateX(-90.0f * anim);
            }
            case "SwipeBackDown" -> {
                b.translate(0.0f, 0.1f, -0.1f);
                b.rotateY(60.0f);
                b.rotateZ(-60.0f);
                b.translate(0.0f, -0.3f * anim, 0.0f);
            }
            case "Swipe Back" -> {
                b.translate(0.0f, 0.1f, -0.1f);
                b.rotateY(60.0f);
                b.rotateZ(-60.0f);
                b.rotateY(-5.0f * lead * lag);
                b.rotateX(-10.0f);
                b.rotateX(-34.0f * anim);
                b.rotateX(-60.0f);
            }
            case "New" -> {
                b.translate(0.2f, 0.1f, -0.2f);
                b.rotateX(60.0f);
                b.rotateX(-120.0f - 32.0f * anim);
                b.rotateY(30.0f * lead);
                b.rotateZ(15.0f * lead);
                float endPitch = newModeEndPitch(progress);
                if (endPitch != 0.0f) b.rotateX(endPitch);
            }
            case "Block Down" -> {
                b.translate(0.0f, 0.1f, -0.1f);
                b.translate(0.5f, -0.1f, 0.0f);
                b.rotateX(-9.0f * lead);
                b.translate(-0.5f, 0.1f, 0.0f);
                b.translate(0.5f, -0.1f, 0.0f);
                b.rotateY(-18.0f * lead);
                b.translate(-0.5f, 0.1f, 0.0f);
                b.rotateY(50.0f);
                b.rotateX(-90.0f);
                b.rotateY(50.0f);
            }
            case "Back" -> {
                b.translate(0.4f, 0.1f, -0.5f);
                b.rotateY(90.0f);
                b.rotateZ(-60.0f);
                b.rotateX(-90.0f - 34.0f * anim);
            }
            case "7" -> {
                b.rotateY(15.0f * anim);
                b.rotateZ(-50.0f * anim);
                b.rotateX(-20.0f * anim);
            }
            case "Block" -> {
                b.translate(0.4f, 0.0f, -0.5f);
                b.rotateY(90.0f);
                b.rotateZ(-30.0f);
                b.rotateX(-90.0f - 34.0f * anim);
            }
            case "Forward" -> {
                b.rotateX(-90.0f);
                b.rotateZ(90.0f);
                b.rotateX(-1.35f);
                b.rotateY(90.0f);
                b.rotateX(50.0f);
                b.rotateY(-30.0f);
                b.translate(0.2f, 0.7f, 1.3f);
                b.translate(0.9f * anim, 0.35f * anim, 0.3f * anim);
                b.rotateY(50.0f * anim);
                b.rotateZ(-20.0f * anim);
            }
            case "Glide" -> {
                b.rotateX(-90.0f);
                b.rotateZ(90.0f);
                b.rotateX(-1.35f);
                b.rotateY(90.0f);
                b.rotateX(50.0f);
                b.rotateY(-30.0f);
                b.translate(0.2f, 0.7f, 1.3f);
                b.translate(0.0f, 0.7f * anim, -0.7f * anim);
                b.rotateX(-70.0f * anim);
            }
            case "Tap" -> {
                b.rotateX(-60.0f);
                b.rotateZ(60.0f);
                b.rotateX(-0.9f);
                b.rotateY(60.0f);
                b.translate(0.6f, 0.0f, 1.0f);
                b.translate(0.4f * anim, 0.0f, 0.0f);
            }
            case "Blocking" -> {
                b.rotateX(-90.0f);
                b.rotateZ(90.0f);
                b.rotateY(40.0f);
                b.rotateZ(-20.0f);
                b.translate(0.0f, 0.3f, 0.9f);
                b.translate(0.0f, 0.6f * anim, -0.6f * anim);
                b.rotateX(-45.0f * anim);
            }
            case "Touch" -> {
                b.rotateX(-90.0f);
                b.rotateZ(90.0f);
                b.rotateX(-1.35f);
                b.rotateY(90.0f);
                b.translate(-0.3f, 0.0f, 1.3f);
                b.translate(0.0f, 0.0f, 0.2f * anim);
                b.rotateX(15.0f * anim);
            }
            case "Slant" -> {
                b.translate(0.0f, 0.0f, -0.3f * anim);
                b.rotateX(-35.0f * anim);
                b.rotateZ(35.0f * anim);
            }
            case "Spin" -> {
                b.translate(0.0f, 0.1f, -0.2f);
                b.rotateY(360.0f * anim);
                b.rotateX(45.0f);
            }
            case "Helicopter" -> {
                b.translate(0.0f, -0.2f * anim, 0.0f);
                b.rotateZ(360.0f * anim);
                b.translate(0.0f, 0.3f * anim, 0.0f);
            }
            case "Stab" -> {
                b.translate(0.0f, 0.0f, -0.6f * anim);
                b.rotateX(-90.0f);
            }
            case "Circle" -> {
                float circle = shape.phase() * 2.0f * (float) Math.PI;
                b.translate((float) Math.sin(circle) * 0.5f * anim,
                        (float) Math.cos(circle) * 0.3f * anim, 0.0f);
                b.rotateZ(180.0f * anim);
            }
            case "Wave" -> {
                float phaseAngle = shape.phase() * 2.0f * (float) Math.PI;
                float vertical = progress <= 0.0f || progress >= 1.0f ? 0.0f : (float) Math.sin(phaseAngle);
                b.translate(0.0f, vertical * 0.3f * anim, 0.0f);
                b.rotateX(-90.0f);
                b.rotateX(45.0f * anim);
            }
            case "360 Swing" -> {
                b.translate(0.0f, 0.1f, -0.1f);
                b.rotateX(360.0f * anim);
            }
            case "Vanilla" -> b.rotateX(-90.0f * anim);
            case "Flip" -> {
                b.rotateZ(180.0f * anim);
                b.translate(0.0f, 0.0f, -0.3f * anim);
            }
            case "Side" -> {
                b.translate(0.4f * anim, 0.0f, -0.2f * anim);
                b.rotateY(-60.0f * anim);
            }
            case "Overhead" -> {
                b.translate(0.0f, 0.5f, 0.0f);
                b.rotateX(-150.0f * anim);
            }
            case "Hammer" -> {
                b.translate(0.3f, 0.3f, -0.3f);
                b.rotateZ(30.0f);
                b.rotateX(-120.0f * anim);
            }
            case "Chop" -> {
                b.translate(0.0f, -0.2f * anim, -0.3f * anim);
                b.rotateX(-90.0f * anim);
            }
            case "Arc" -> {
                b.rotateY(90.0f * anim);
                b.rotateX(-90.0f * anim);
            }
            case "Double" -> b.rotateX(720.0f * anim);
            case "Shake" -> {
                float shake = Mth.sin(shape.phase() * (float) Math.PI * 5.0f) * 6.0f * anim;
                b.rotateZ(shake);
            }
            case "Shove" -> b.translate(0.0f, 0.0f, -0.6f * anim);
            case "Slash" -> {
                b.rotateY(90.0f);
                b.rotateX(-120.0f * anim);
            }
            case "Thrust" -> b.translate(0.0f, 0.0f, -1.0f * anim);
            case "Smooth Down" -> {
                b.translate(0.0f, -0.1f * anim, 0.0f);
                b.rotateX(-65.0f * anim);
            }
            case "Smooth" -> {
                b.translate(-0.18f * lead, -0.14f * anim, -0.22f * lead);
                b.rotateY(45.0f * lead - 15.0f * lag);
                b.rotateZ(-25.0f * lead);
                b.rotateX(-65.0f * anim + 15.0f * lag);
            }
            case "Fluid Arc" -> {
                b.translate(-0.34f * anim, 0.08f * lead - 0.12f * anim, -0.30f * anim);
                b.rotateY(78.0f * anim);
                b.rotateZ(14.0f * lead - 22.0f * lag);
                b.rotateX(-52.0f * anim - 16.0f * lead * lag);
            }
            case "Feather Flick" -> {
                b.translate(-0.12f * lead, 0.10f * lead, -0.16f * lead);
                b.rotateX(-48.0f * lead - 12.0f * anim);
                b.rotateZ(-30.0f * lead);
                b.rotateY(22.0f * lead);
            }
            case "Heavy Cleave" -> {
                b.translate(-0.22f * lead, 0.28f * anim, -0.48f * anim);
                b.rotateY(55.0f * anim);
                b.rotateZ(-46.0f * anim + 22.0f * lag);
                b.rotateX(-85.0f * anim - 30.0f * lag);
            }
            case "Snap Slash" -> {
                b.translate(-0.26f * lead, 0.10f * anim - 0.16f * lag, -0.34f * lead);
                b.rotateZ(-72.0f * lead + 24.0f * lag);
                b.rotateY(42.0f * lead);
                b.rotateX(-60.0f * lead - 22.0f * anim);
            }
            case "Pendulum" -> {
                b.rotateZ(68.0f * anim);
                b.translate(0.24f * anim, -0.20f * anim, -0.18f * anim);
                b.rotateY(28.0f * lag);
                b.rotateX(-26.0f * anim);
            }
            case "Orbit Twist" -> {
                boolean atRest = progress <= 0.0f || progress >= 1.0f;
                float phaseAngle = shape.phase() * 2.0f * (float) Math.PI;
                float orbit = atRest ? 0.0f : (float) Math.sin(phaseAngle);
                float loop = atRest ? 0.0f : 0.5f * (1.0f - (float) Math.cos(phaseAngle));
                b.translate(0.30f * orbit, 0.20f * loop, -0.26f * loop);
                b.rotateY(60.0f * orbit);
                b.rotateZ(34.0f * orbit);
                b.rotateX(-58.0f * loop - 22.0f * anim);
            }
            default -> b.rotateX(-90.0f * anim);
        }

        float accentGain = config.accent() * b.effectiveStrength() * shape.pulse();
        if (accentGain != 0.0f && Float.isFinite(accentGain)) {
            ms.translate(0.0f, 0.0f, -0.09f * accentGain * config.translationScale());
            ms.rotateDegrees(Axis.XP, -10.0f * accentGain * config.rotationScale());
        }

        if (request.applySpin()) {
            applySpin(ms, request.spinAxis(), request.spinDegrees(), dir);
        }
    }

    static void applySwingPose(String mode, float swingProg, float power, boolean applySpin,
                               String spinAxisName, float spinDegrees, PoseStack ms, HumanoidArm arm) {
        applySwingPose(ms, arm, new PoseRequest(mode, swingProg, power, applySpin,
                spinAxisName, spinDegrees, PoseConfig.DEFAULT, false));
    }

    private static void applySpin(PoseStack ms, String spinAxisName, float spinDegrees, float dir) {
        if (!Float.isFinite(spinDegrees) || spinDegrees == 0.0f) return;
        String axis = spinAxisName == null ? "Y" : spinAxisName.trim();
        if ("X".equalsIgnoreCase(axis)) {
            ms.rotateDegrees(Axis.XP, spinDegrees);
        } else if ("Z".equalsIgnoreCase(axis)) {
            ms.rotateDegrees(Axis.ZP, spinDegrees * dir);
        } else {
            ms.rotateDegrees(Axis.YP, spinDegrees * dir);
        }
    }

    private record Shape(float phase, float anim, float lead, float lag, float pulse) {
    }

    private static Shape shapeFor(float progress, String curve, float followThrough) {
        float p = Float.isFinite(progress) ? Math.clamp(progress, 0.0f, 1.0f) : 0.0f;
        if (p <= 0.0f || p >= 1.0f) return new Shape(p, 0.0f, 0.0f, 0.0f, 0.0f);
        float t = easePhase(p, curve);
        float ft = clampFinite(followThrough, DEFAULT_FOLLOW_THROUGH, 0.0f, 2.0f);
        float wave = Mth.sin(t * (float) Math.PI);
        float lead = Mth.sin(easeOutQuad(t) * (float) Math.PI);
        float lag = Mth.sin(easeInQuad(t) * (float) Math.PI);
        float anim = wave + 0.25f * ft * (lag - lead);
        if (!Float.isFinite(t) || !Float.isFinite(anim) || !Float.isFinite(lead) || !Float.isFinite(lag)) {
            return new Shape(0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        }
        return new Shape(t, anim, lead, lag, anim * anim * anim);
    }

    private static float easePhase(float p, String curve) {
        if (!(p > 0.0f)) return 0.0f;
        if (p >= 1.0f) return 1.0f;
        String canonical = normalizeCurve(curve);
        return switch (canonical) {
            case CURVE_SNAPPY -> 1.0f - (1.0f - p) * (1.0f - p) * (1.0f - p);
            case CURVE_LINEAR -> p;
            case CURVE_OVERSHOOT -> {
                final float c1 = 1.70158f;
                final float c3 = c1 + 1.0f;
                float u = p - 1.0f;
                yield 1.0f + c3 * u * u * u + c1 * u * u;
            }
            case CURVE_CUBIC -> p < 0.5f
                    ? 4.0f * p * p * p
                    : 1.0f - (float) Math.pow(-2.0f * p + 2.0f, 3.0) / 2.0f;
            default -> p * p * (3.0f - 2.0f * p);
        };
    }

    private static float easeOutQuad(float t) {
        return 1.0f - (1.0f - t) * (1.0f - t);
    }

    private static float easeInQuad(float t) {
        return t * t;
    }

    private static String normalizeCurve(String curve) {
        if (curve == null) return DEFAULT_CURVE;
        String trimmed = curve.trim();
        if (trimmed.equalsIgnoreCase(CURVE_SNAPPY)) return CURVE_SNAPPY;
        if (trimmed.equalsIgnoreCase(CURVE_LINEAR)) return CURVE_LINEAR;
        if (trimmed.equalsIgnoreCase(CURVE_OVERSHOOT)) return CURVE_OVERSHOOT;
        if (trimmed.equalsIgnoreCase(CURVE_CUBIC)) return CURVE_CUBIC;
        if (trimmed.equalsIgnoreCase(CURVE_SMOOTH)) return CURVE_SMOOTH;
        return DEFAULT_CURVE;
    }

    static float clampFinite(float value, float fallback, float min, float max) {
        if (!Float.isFinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }

    private static final class PoseBuilder {
        private final PoseStack ms;
        private final float strength;
        private final float dir;
        private final float rotationScale;
        private final float translationScale;

        PoseBuilder(PoseStack ms, float strength, float dir, PoseConfig config, boolean offhand) {
            this.ms = ms;
            float offhandMultiplier = offhand ? config.offhandStrength() : 1.0f;
            this.strength = strength * offhandMultiplier;
            this.dir = dir;
            this.rotationScale = config.rotationScale();
            this.translationScale = config.translationScale();
        }

        float effectiveStrength() {
            return strength;
        }

        void translate(float x, float y, float z) {
            float k = strength * translationScale;
            if (k == 0.0f) return;
            float tx = x * dir * k;
            float ty = y * k;
            float tz = z * k;
            if (tx != 0.0f || ty != 0.0f || tz != 0.0f) ms.translate(tx, ty, tz);
        }

        void rotateX(float degrees) {
            float angle = degrees * strength * rotationScale;
            if (angle != 0.0f && Float.isFinite(angle)) ms.rotateDegrees(Axis.XP, angle);
        }

        void rotateY(float degrees) {
            float angle = degrees * strength * rotationScale * dir;
            if (angle != 0.0f && Float.isFinite(angle)) ms.rotateDegrees(Axis.YP, angle);
        }

        void rotateZ(float degrees) {
            float angle = degrees * strength * rotationScale * dir;
            if (angle != 0.0f && Float.isFinite(angle)) ms.rotateDegrees(Axis.ZP, angle);
        }
    }
}
