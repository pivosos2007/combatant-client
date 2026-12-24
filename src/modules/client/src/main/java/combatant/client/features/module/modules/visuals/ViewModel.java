/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingPicker;
import combatant.client.config.SettingId;
import combatant.client.config.values.PickerMode;

import combatant.client.features.gui.preview.WorldRequiredVisualPreview;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.gui.preview.VisualPreviewRuntime;
import combatant.client.features.hmi_recode.HoldMyItems;
import combatant.client.features.playeranimator.PlayerAnimator;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.FastFps;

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
    private static final String SETTING_ANIM_MODE = "anim_mode";
    private static final String SETTING_ANIM_SPEED = "anim_speed";
    private static final String SETTING_ANIM_STRENGTH = "anim_strength";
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
    public final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_MODE) private final ModeValue mode = new ModeValue("mode", MODE_BASIC, MODE_BASIC, MODE_HMI);
    @SettingId(SETTING_LIQUID_OFFSET_Z) public final NumberValue<Float> liquidOffsetZ =
            new NumberValue<Float>("liquid_offset_z", 0.0f, -2.0f, 2.0f).visibleWhen(this::isBasicMode);
    /* -----------------------------
     * MINI ITEMS
     * ----------------------------- */
    @SettingId(SETTING_MINI_ALL) private final BooleanValue miniAll =
            new BooleanValue("mini_all_items", false);
    @SettingId(SETTING_MINI_ITEMS) @SettingPicker(PickerMode.ITEMS) private final ItemIdSetValue miniItems =
            new ItemIdSetValue("mini_items").visibleWhen(() -> !miniAll.get());
    @SettingId(SETTING_MINI_SCALE) private final NumberValue<Float> miniScale =
            new NumberValue<Float>("mini_scale", 0.65f, 0.05f, 2.0f);
    /* -----------------------------
     * OFFSETS
     * ----------------------------- */
    @SettingId(SETTING_SWING_ENABLED) private final BooleanValue swingEnabled =
            new BooleanValue("swing_enabled", true).visibleWhen(this::isBasicMode);
    @SettingId(SETTING_SWING_OFFSET_X) public final NumberValue<Float> swingX = new NumberValue<Float>("swing_offset_x", 0f, -2f, 2f).visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_SWING_OFFSET_Y) public final NumberValue<Float> swingY = new NumberValue<Float>("swing_offset_y", 0f, -2f, 2f).visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_SWING_OFFSET_Z) public final NumberValue<Float> swingZ = new NumberValue<Float>("swing_offset_z", 0f, -2f, 2f).visibleWhen(() -> isBasicMode() && swingEnabled.get());
    /* -----------------------------
     * ANIMATION SYSTEM
     * ----------------------------- */
    @SettingId(SETTING_ANIM_MODE) public final ModeValue animMode = new ModeValue("anim_mode", "Smooth", "Back", "Smooth Down", "Block", "Smooth", "Swipe Back", "Block Down", "New", "7", "Forward", "Glide", "Tap", "Blocking", "Touch", "Slant", "Spin", "Helicopter", "Stab", "Circle", "Wave", "360 Swing", "SmoothVanilla", "SwipeBackDown", "Vanilla", "Flip", "Side", "Overhead", "Hammer", "Chop", "Arc", "Double", "Shake", "Shove", "Slash", "Thrust").visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_ANIM_SPEED) public final NumberValue<Float> animSpeed = new NumberValue<Float>("anim_speed", 1.0f, 0.1f, 4.0f).visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_ANIM_STRENGTH) public final NumberValue<Float> animStrength = new NumberValue<Float>("anim_strength", 5.0f, 0.1f, 10.0f).visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_ANIM_SPIN_ENABLED) public final BooleanValue continuousSpin = new BooleanValue("anim_spin_enabled", false).visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_ANIM_SPIN_SPEED) public final NumberValue<Float> spinSpeed =
            new NumberValue<Float>("anim_spin_speed", 1.0f, 0.1f, 15.0f).visibleWhen(() -> isBasicMode() && swingEnabled.get() && continuousSpin.get());
    @SettingId(SETTING_ANIM_SPIN_AXIS) public final ModeValue spinAxis =
            new ModeValue("anim_spin_axis", "Y", "X", "Y", "Z").visibleWhen(() -> isBasicMode() && swingEnabled.get() && continuousSpin.get());
    @SettingId(SETTING_EQUIP_LOWERING) public final NumberValue<Float> equipLowering = new NumberValue<Float>("equip_lowering_factor", 1.0f, 0.0f, 2.0f).visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_SWING_ALL) private final BooleanValue swingAll = new BooleanValue("swing_all_items", true).visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_SWING_ITEMS) @SettingPicker(PickerMode.ITEMS) private final ItemIdSetValue swingItems =
            new ItemIdSetValue("swing_items").visibleWhen(() -> isBasicMode() && swingEnabled.get() && !swingAll.get());
    @SettingId(SETTING_ROTATION_BYPASS_ITEMS) @SettingPicker(PickerMode.ITEMS) private final ItemIdSetValue rotationBypassItems =
            new ItemIdSetValue("rotation_bypass_items").visibleWhen(() -> isBasicMode() && swingEnabled.get());
    @SettingId(SETTING_SMOOTH_RUN_LOWERING) private final BooleanValue smoothRunLowering =
            new BooleanValue("smooth_run_lowering", false).visibleWhen(this::isBasicMode);
    @SettingId(SETTING_SMOOTH_RUN_LOWERING_AMOUNT) private final NumberValue<Float> smoothRunLoweringAmount =
            new NumberValue<Float>("smooth_run_lowering_amount", 0.20f, 0.0f, 1.0f).visibleWhen(() -> isBasicMode() && smoothRunLowering.get());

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

    private float currentSpin = 0.0f;
    private boolean hmiBackendActive;
    private boolean playerRigBackendActive;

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
            currentSpin = (currentSpin + dt * 60.0f * spinSpeed.get() * 0.5f) % 360.0f;
        }
    }

    public boolean shouldRenderHmiHoldingHands() {
        return isHmiModeActive() && hmiRenderHoldingHands.get();
    }

    public void applyHmiBaseOffset(PoseStack matrices) {
        if (!isHmiModeActive()) return;
        matrices.translate(hmiOffsetX.get(), hmiOffsetY.get(), hmiOffsetZ.get());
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
        return smoothRunLoweringAmount.get();
    }


    /* --------------------------------------------
     * Item checks
     * -------------------------------------------- */

    /** Registry id of the stack's item; memoised because hand rendering asks for it several times a frame. */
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
     * MINI SCALE
     * -------------------------------------------- */

    public void applyMini(PoseStack ms, ItemStack st) {
        if (!shouldScale(st)) return;
        float sc = miniScale.get();
        ms.scale(sc, sc, sc);
    }


    /* --------------------------------------------
     * SWING ANIMATIONS (custom baked)
     * -------------------------------------------- */

    private final SwingCycle leftSwing = new SwingCycle();
    private final SwingCycle rightSwing = new SwingCycle();

    public void applyHeldPose(LivingEntity.SwingDescription swing, float progress, float partialTick,
                              PoseStack matrices, HumanoidArm arm) {
        if (mc == null || mc.player == null) return;
        SwingCycle cycle = arm == HumanoidArm.RIGHT ? rightSwing : leftSwing;
        float phase = cycle.sample(swing, swing == null ? 0 : swing.durationTicks(), progress,
                mc.player.tickCount + (double) partialTick);
        applySwingPose(animMode.get(), phase, animStrength.get(), continuousSpin.get(),
                spinAxis.get(), currentSpin, matrices, arm);
    }

    // Vanilla clears the description before recovery ends and permits a new swing halfway through.
    // Keep one pending arc, driven by game time so extra render passes never advance it.
    static final class SwingCycle {
        private Object lastSwing;
        private double start;
        private int duration;
        private int queued;

        void reset() {
            lastSwing = null;
            duration = queued = 0;
        }

        float sample(Object swing, int ticks, float progress, double now) {
            if (now < start) reset();
            if (duration > 0 && now >= start + duration) {
                start += duration;
                duration = queued;
                queued = 0;
                if (now >= start + duration) duration = 0;
            }
            if (swing != null && swing != lastSwing && ticks > 0) {
                if (duration == 0) {
                    start = now - Math.clamp(progress, 0.0f, 1.0f) * ticks;
                    duration = ticks;
                } else {
                    queued = ticks;
                }
            }
            lastSwing = swing;
            return duration == 0 ? 0.0f : (float) ((now - start) / duration);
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

    static void applySwingPose(String mode, float swingProg, float power, boolean applySpin,
                               String spinAxisName, float spinDegrees, PoseStack ms, HumanoidArm arm) {
        float dir = arm == HumanoidArm.RIGHT ? 1.0f : -1.0f;
        float progress = Math.clamp(swingProg, 0.0f, 1.0f);
        float anim = Mth.sin(progress * (float) Math.PI);
        float sin1 = Mth.sin(progress * progress * (float) Math.PI);
        float sin2 = Mth.sin(Mth.sqrt(progress) * (float) Math.PI);
        float scale = 1.0f;

        switch (mode) {
            case "SmoothVanilla": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, -0.2f * anim, 0.0);
                ms.rotateDegrees(Axis.XP, -90.0f * anim);
                break;
            }

            case "SwipeBackDown": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.1, -0.1);
                ms.rotateDegrees(Axis.YP, 60.0f * dir);
                ms.rotateDegrees(Axis.ZP, -60.0f * dir);
                ms.translate(0.0, -0.3f * anim, 0.0);
                break;
            }

            case "Swipe Back": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.1, -0.1);
                ms.rotateDegrees(Axis.YP, 60.0f * dir);
                ms.rotateDegrees(Axis.ZP, -60.0f * dir);
                ms.rotateDegrees(Axis.YP, sin2 * sin1 * -5.0f * dir);
                ms.rotateDegrees(Axis.XP, -10.0f - power * 10.0f * anim);
                ms.rotateDegrees(Axis.XP, -60.0f);
                break;
            }

            case "New": {
                ms.scale(scale * (1.0f + 0.1f * sin2), scale, scale);
                ms.translate(0.2 * dir, 0.1, -0.2);
                ms.rotateDegrees(Axis.XP, 60.0f);
                float swingAngle = -120.0f - power * 10.0f * anim;
                ms.rotateDegrees(Axis.XP, swingAngle);
                ms.rotateDegrees(Axis.YP, 30.0f * sin2 * dir);
                ms.rotateDegrees(Axis.ZP, 15.0f * sin2 * dir);
                if (progress > 0.8f) {
                    ms.rotateDegrees(Axis.XP, newModeEndPitch(progress));
                }
                break;
            }

            case "Block Down": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.1, -0.1);
                ms.translate(0.5 * dir, -0.1, 0.0);
                ms.rotateDegrees(Axis.XP, sin2 * -9.0f);
                ms.translate(-0.5 * dir, 0.1, 0.0);
                ms.translate(0.5 * dir, -0.1, 0.0);
                ms.rotateDegrees(Axis.YP, sin2 * -18.0f * dir);
                ms.translate(-0.5 * dir, 0.1, 0.0);
                ms.rotateDegrees(Axis.YP, 50.0f * dir);
                ms.rotateDegrees(Axis.XP, -90.0f);
                ms.rotateDegrees(Axis.YP, 50.0f * dir);
                break;
            }

            case "Back": {
                ms.scale(scale, scale, scale);
                ms.translate(0.4 * dir, 0.1, -0.5);
                ms.rotateDegrees(Axis.YP, 90.0f * dir);
                ms.rotateDegrees(Axis.ZP, -60.0f * dir);
                ms.rotateDegrees(Axis.XP, -90.0f - power * 10.0f * anim);
                break;
            }

            case "7": {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.YP, 15.0f * anim * dir);
                ms.rotateDegrees(Axis.ZP, -50.0f * anim * dir);
                ms.rotateDegrees(Axis.XP, (-10.0f - power) * anim);
                break;
            }

            case "Block": {
                ms.scale(scale, scale, scale);
                ms.translate(0.4 * dir, 0.0, -0.5);
                ms.rotateDegrees(Axis.YP, 90.0f * dir);
                ms.rotateDegrees(Axis.ZP, -30.0f * dir);
                ms.rotateDegrees(Axis.XP, -90.0f - power * 10.0f * anim);
                break;
            }

            case "Forward": {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.XP, -90.0f);
                ms.rotateDegrees(Axis.ZP, 90.0f * dir);
                ms.rotateDegrees(Axis.XP, -1.35f);
                ms.rotateDegrees(Axis.YP, 90.0f * dir);
                ms.rotateDegrees(Axis.XP, 50.0f);
                ms.rotateDegrees(Axis.YP, -30.0f * dir);
                ms.translate(0.2 * dir, 0.5, 1.3);
                ms.translate(0.9f * anim * dir, 0.2f + 0.35f * anim, 0.3f * anim);
                ms.rotateDegrees(Axis.YP, anim * 50.0f * dir);
                ms.rotateDegrees(Axis.ZP, anim * -20.0f * dir);
                break;
            }

            case "Glide": {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.XP, -90.0f);
                ms.rotateDegrees(Axis.ZP, 90.0f * dir);
                ms.rotateDegrees(Axis.XP, -1.35f);
                ms.rotateDegrees(Axis.YP, 90.0f * dir);
                ms.rotateDegrees(Axis.XP, 50.0f);
                ms.rotateDegrees(Axis.YP, -30.0f * dir);
                ms.translate(0.2 * dir, 0.5, 1.3);
                ms.translate(0.0, 0.7f * anim + 0.2, -0.7f * anim);
                ms.rotateDegrees(Axis.XP, anim * -70.0f);
                break;
            }

            case "Tap": {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.XP, -60.0f);
                ms.rotateDegrees(Axis.ZP, 60.0f * dir);
                ms.rotateDegrees(Axis.XP, -0.9f);
                ms.rotateDegrees(Axis.YP, 60.0f * dir);
                ms.translate(0.6 * dir, 0.0, 1.0);
                ms.translate(0.4f * anim * dir, 0.0, 0.0);
                break;
            }

            case "Blocking": {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.XP, -90.0f);
                ms.rotateDegrees(Axis.ZP, 90.0f * dir);
                ms.rotateDegrees(Axis.YP, 40.0f * dir);
                ms.rotateDegrees(Axis.ZP, -20.0f * dir);
                ms.translate(0.0, 0.3, 0.9);
                ms.translate(0.0, 0.6f * anim, -0.6f * anim);
                ms.rotateDegrees(Axis.XP, anim * -45.0f);
                break;
            }

            case "Touch": {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.XP, -90.0f);
                ms.rotateDegrees(Axis.ZP, 90.0f * dir);
                ms.rotateDegrees(Axis.XP, -1.35f);
                ms.rotateDegrees(Axis.YP, 90.0f * dir);
                ms.translate(-0.3 * dir, 0.0, 1.3);
                ms.translate(0.0, 0.0, 0.2f * anim);
                ms.rotateDegrees(Axis.XP, anim * 15.0f);
                break;
            }

            case "Slant": {
                ms.scale(scale, scale, scale);
                float rotate = 35.0f;
                ms.translate(0.0, 0.0, -0.3f * anim);
                ms.rotateDegrees(Axis.XP, anim * -rotate);
                ms.rotateDegrees(Axis.ZP, anim * rotate * dir);
                break;
            }

            case "Spin": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.1, -0.2);
                ms.rotateDegrees(Axis.YP, anim * 360.0f * power * dir);
                ms.rotateDegrees(Axis.XP, 45.0f);
                break;
            }

            case "Helicopter": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, -0.2f * anim, 0.0);
                float rotation = anim * 360.0f * power;
                ms.rotateDegrees(Axis.ZP, rotation * dir);
                ms.translate(0.0, 0.3f * anim, 0.0);
                break;
            }

            case "Stab": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.0, -0.5f * anim * power);
                ms.rotateDegrees(Axis.XP, -90.0f);
                break;
            }

            case "Circle": {
                ms.scale(scale, scale, scale);
                float circleProgress = progress * 2.0f * (float) Math.PI;
                ms.translate(Math.sin(circleProgress) * 0.5f * power * anim * dir, Math.cos(circleProgress) * 0.3f * power * anim, 0.0);
                ms.rotateDegrees(Axis.ZP, anim * 180.0f * dir);
                break;
            }

            case "Wave": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, Math.sin(progress * Math.PI * 2.0f) * 0.3 * power, 0.0);
                ms.rotateDegrees(Axis.XP, -90.0f + anim * 45.0f * power);
                break;
            }

            case "360 Swing": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.1, -0.1);
                ms.rotateDegrees(Axis.XP, anim * 360.0f * power);
                break;
            }

            case "Vanilla": {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.XP, -90.0f * anim);
                break;
            }

            case "Flip": {
                ms.scale(scale, scale, scale);
                float angle = anim * 180.0f * power;
                ms.rotateDegrees(Axis.ZP, angle * dir);
                ms.translate(0.0, 0.0, -0.3f * anim);
                break;
            }

            case "Side": {
                ms.scale(scale, scale, scale);
                ms.translate(0.4f * anim * dir, 0.0, -0.2f * anim);
                ms.rotateDegrees(Axis.YP, -60.0f * anim * dir);
                break;
            }

            case "Overhead": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.5, 0.0);
                ms.rotateDegrees(Axis.XP, -150.0f * anim);
                break;
            }

            case "Hammer": {
                ms.scale(scale, scale, scale);
                ms.translate(0.3 * dir, 0.3, -0.3);
                ms.rotateDegrees(Axis.ZP, 30.0f * dir);
                ms.rotateDegrees(Axis.XP, -120.0f * anim);
                break;
            }

            case "Chop": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, -0.2f * anim, -0.3f * anim);
                ms.rotateDegrees(Axis.XP, -90.0f * anim);
                break;
            }

            case "Arc": {
                ms.scale(scale, scale, scale);
                float a = anim * 90.0f;
                ms.rotateDegrees(Axis.YP, a * dir);
                ms.rotateDegrees(Axis.XP, -a);
                break;
            }

            case "Double": {
                ms.scale(scale, scale, scale);
                float d = anim * 720.0f;
                ms.rotateDegrees(Axis.XP, d);
                break;
            }

            case "Shake": {
                ms.scale(scale, scale, scale);
                float s = Mth.sin(progress * (float) Math.PI * 5.0f) * 3.0f * power * anim;
                ms.rotateDegrees(Axis.ZP, s * dir);
                break;
            }

            case "Shove": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.0, -0.6f * anim);
                break;
            }

            case "Slash": {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.YP, 90.0f * dir);
                ms.rotateDegrees(Axis.XP, -120.0f * anim);
                break;
            }

            case "Thrust": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, 0.0, -1.0f * anim);
                break;
            }

            case "Smooth Down": {
                ms.scale(scale, scale, scale);
                ms.translate(0.0, -0.1f * anim, 0.0);
                float down = Mth.sin(progress * (float) Math.PI) * -65.0f * power;
                ms.rotateDegrees(Axis.XP, down);
                break;
            }

            case "Smooth": {
                ms.scale(scale, scale, scale);
                float strength = power / 5.0f;
                ms.translate(-0.18f * sin2 * strength * dir, -0.14f * anim * strength, -0.22f * sin2 * strength);
                ms.rotateDegrees(Axis.YP, (45.0f * sin2 - 15.0f * sin1) * strength * dir);
                ms.rotateDegrees(Axis.ZP, (-25.0f * sin2) * strength * dir);
                ms.rotateDegrees(Axis.XP, (-65.0f * anim + 15.0f * sin1) * strength);
                break;
            }

            default: {
                ms.scale(scale, scale, scale);
                ms.rotateDegrees(Axis.XP, -90.0f * anim * power * 0.35f);
            }
        }

        if (applySpin) {
            switch (spinAxisName) {
                case "X" -> ms.rotateDegrees(Axis.XP, spinDegrees);
                case "Z" -> ms.rotateDegrees(Axis.ZP, spinDegrees * dir);
                default -> ms.rotateDegrees(Axis.YP, spinDegrees * dir);
            }
        }
    }
}
