/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import combatant.client.config.CommonSetting;

import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.util.target.hud.TargetHudStatus;

import combatant.client.config.values.EnumValue;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.config.values.*;
import combatant.client.features.module.modules.combat.autocrystal.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.config.values.ActionBind;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.WorldTextRenderer;
import combatant.client.render.engine.world.WorldUiPresentationService;
import combatant.client.util.aiming.RestrictedSingleUseAction;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.combat.CombatRotationModeUtil;
import combatant.client.util.combat.ExplosionDamageRules;
import combatant.client.util.combat.CombatBlockUseUtil;
import combatant.client.util.combat.ExplosionRenderUtil;
import combatant.client.util.entity.simulation.PositionExtrapolation;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.player.simulation.PlayerSimulationCache;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.target.TargetManager;
import combatant.client.util.target.TargetingUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import combatant.client.util.combat.AttackUtil;

@ModuleInfo(
        id = "autocrystal",
        displayName = "AutoCrystal",
        aliases = "CrystalAura",
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.ATTACK,
        description = "module.autocrystal.description")
public class AutoCrystal extends Module implements WorldRenderContributions.PostEffectOverlay {

    private static final int ROTATION_PRIORITY = 35;
    private static final int HOTBAR_RESET_TICKS = 2;
    private static final String ACTION_BASE = "base";

    private static final double INTERACT_MARKER_RADIUS = 0.05;
    private static final long DAMAGE_RESET_MS = 1000L;
    private static final int BASE_HOTBAR_RESET_TICKS = 2;
    private static final int CORRECTION_PAUSE_TICKS = 10;
    private static final float BASE_INITIATIVE_MIN_DAMAGE = 1.5f;
    private static final double TEXT_Y_OFFSET = 0.10;
    private static final double TEXT_WORLD_SCALE = 0.025;
    private static final double TEXT_SCALE = 1.0;
    private static final double TEXT_GAP_SCALE = 1.0;
    private static final double TARGET_SEARCH_RANGE = 12.0;

    @CommonSetting("strict_interactions") @SettingId private final BooleanValue strictInteractions = new BooleanValue("strict_interactions", true);
    private final Minecraft mc = Minecraft.getInstance();

    @CommonSetting({"placement.render", "render"}) @SettingId("render") private final BooleanValue renderEnabled =
            new BooleanValue("autocrystalRender", true);
    @CommonSetting({"placement.render_mode", "render_mode"}) @SettingId("render_mode") private final EnumValue<RenderMode> renderMode =
            new EnumValue<>("autocrystalRenderMode", RenderMode.FADE, RenderMode.values());
    @CommonSetting("render_self_damage") @SettingId private final BooleanValue renderSelfDamage = new BooleanValue("autocrystalRenderSelfDamage", true);
    @CommonSetting("render_damage") @SettingId private final BooleanValue drawDamage = new BooleanValue("autocrystalRenderDamage", true);
    @CommonSetting("place") @SettingId private final BooleanValue placeEnabled = new BooleanValue("autocrystalPlace", true);
    @CommonSetting({"placement.delay", "place_delay"}) @SettingId("place_delay") private final NumberValue<Integer> placeDelay =
            new NumberValue<Integer>("autocrystalPlaceDelay", 0, 0, 1000).visibleWhen(placeEnabled::get);
    @CommonSetting("break") @SettingId private final BooleanValue breakEnabled = new BooleanValue("autocrystalBreak", true);
    @CommonSetting({"placement.break_delay", "break_delay", "explode_delay"}) @SettingId("break_delay") private final NumberValue<Integer> breakDelay =
            new NumberValue<Integer>("autocrystalBreakDelay", 0, 0, 1000).visibleWhen(breakEnabled::get);
    @SettingId("instant_break") private final BooleanValue instantBreak =
            new BooleanValue("autocrystalInstantBreak", true).visibleWhen(breakEnabled::get);
    @SettingId("instant_place") private final BooleanValue instantPlace =
            new BooleanValue("autocrystalInstantPlace", true).visibleWhen(placeEnabled::get);
    @CommonSetting({"placement.range", "place_range"}) @SettingId("place_range") private final NumberValue<Float> placeRange =
            new NumberValue<Float>("autocrystalPlaceRange", 5.0f, 1.0f, 6.0f);
    @CommonSetting({"placement.mode", "placement_mode"}) @SettingId("placement_mode") private final EnumValue<AutoCrystalPlacementMode> placementMode =
            new EnumValue<>("autocrystalPlacementMode", AutoCrystalPlacementMode.DEFAULT, AutoCrystalPlacementMode.values()).visibleWhen(placeEnabled::get);
    @CommonSetting({"placement.wall_range", "wall_range"}) @SettingId("wall_range") private final NumberValue<Float> wallRange =
            new NumberValue<Float>("autocrystalWallRange", 5.0f, 0.0f, 6.0f).visibleWhen(() -> placeEnabled.get() && placementMode.get() == AutoCrystalPlacementMode.DEFAULT);
    @CommonSetting({"placement.break_range", "break_range"}) @SettingId("break_range") private final NumberValue<Float> breakRange =
            new NumberValue<Float>("autocrystalBreakRange", 5.0f, 1.0f, 6.0f);
    @CommonSetting({"placement.break_wall_range", "break_wall_range"}) @SettingId("break_wall_range") private final NumberValue<Float> breakWallRange =
            new NumberValue<Float>("autocrystalBreakWallRange", 5.0f, 0.0f, 6.0f);

    @CommonSetting("target") @SettingId("targets") private final TargetFilterValue targetToggles =
            new TargetFilterValue("autocrystalTargets", false);
    @CommonSetting("combat.priority") @SettingId("priority") private final EnumValue<TargetingUtil.TargetPriority> priority =
            new EnumValue<>("autocrystalPriority", TargetingUtil.TargetPriority.DISTANCE, TargetingUtil.TargetPriority.values());
    @CommonSetting("min_damage") @SettingId private final NumberValue<Float> minDamage =
            new NumberValue<Float>("autocrystalMinDamage", 4.0f, 0.0f, 36.0f);
    @CommonSetting("faceplace_health") @SettingId private final NumberValue<Float> faceplaceHealth =
            new NumberValue<Float>("autocrystalFaceplaceHealth", 10.0f, 0.0f, 36.0f);
    @CommonSetting("max_self_damage") @SettingId private final NumberValue<Float> maxSelfDamage =
            new NumberValue<Float>("autocrystalMaxSelfDamage", 8.0f, 0.0f, 36.0f);
    @CommonSetting({"placement.prediction", "predict_ticks"}) @SettingId private final NumberValue<Integer> predictTicks =
            new NumberValue<Integer>("autocrystalPredictTicks", 0, 0, 20);
    @CommonSetting("self_predict_ticks") @SettingId private final NumberValue<Integer> selfPredictTicks =
            new NumberValue<Integer>("autocrystalSelfPredictTicks", 0, 0, 20);
    @SettingId private final BooleanValue ignoreTerrain =
            new BooleanValue("autocrystalIgnoreTerrain", true);
    @CommonSetting("pause_mining") @SettingId("pause_mining") private final BooleanValue pauseMining =
            new BooleanValue("autocrystalPauseMining", false);
    @SettingId("pause_health") private final NumberValue<Float> pauseHealth =
            new NumberValue<Float>("autocrystalPauseHealth", 0.0f, 0.0f, 20.0f);
    @CommonSetting("combat.attack_mode") @SettingId("attack_mode") private final ModeValue attackMode =
            new ModeValue("autocrystalAttackMode", CombatRotationModeUtil.MODE_ROTATIONS, CombatRotationModeUtil.MODE_ROTATIONS, CombatRotationModeUtil.MODE_NO_ROTATIONS);
    @CommonSetting({"placement.movement_correction", "rotation.movement_correction", "movement_correction"}) @SettingId("movement_correction") private final EnumValue<MovementCorrection> movementCorrection =
            new EnumValue<>("autocrystalMovementCorrection", MovementCorrection.SILENT, MovementCorrection.values()).visibleWhen(() -> placeEnabled.get() && usesRotationSettings());
    @CommonSetting("rotation.rotation_reset_ticks") @SettingId("rotation_reset_ticks") private final NumberValue<Integer> rotationResetTicks =
            new NumberValue<Integer>("autocrystalRotationResetTicks", 1, 1, 20).visibleWhen(() -> placeEnabled.get() && usesRotationSettings());
    @CommonSetting("rotation.rotation_reset_threshold") @SettingId("rotation_reset_threshold") private final NumberValue<Float> rotationResetThreshold =
            new NumberValue<Float>("autocrystalRotationResetThreshold", 2.0f, 0.1f, 15.0f).visibleWhen(() -> placeEnabled.get() && usesRotationSettings());
    @CommonSetting("fill_color") @SettingId private final RGBAColorValue fillColor =
            new RGBAColorValue("autocrystalFillColor", "#285A9CFF");
    @CommonSetting("line_color") @SettingId private final RGBAColorValue lineColor =
            new RGBAColorValue("autocrystalLineColor", "#FF9BE4FF");
    @CommonSetting("line_width") @SettingId private final NumberValue<Float> lineWidth =
            new NumberValue<Float>("autocrystalLineWidth", 2.0f, 1.0f, 6.0f);
    @CommonSetting("text_color") @SettingId private final RGBAColorValue textColor =
            new RGBAColorValue("autocrystalTextColor", "#FFFFFFFF");
    @CommonSetting("billboard_size") @SettingId("billboard_size") private final NumberValue<Float> billboardSize = new NumberValue<Float>("autocrystalBillboardSize", 0.72f, 0.35f, 1.50f).visibleWhen(drawDamage::get);
    @CommonSetting("billboard_dynamic_scale") @SettingId("billboard_dynamic_scale") private final BooleanValue billboardDynamicScale = new BooleanValue("autocrystalBillboardDynamicScale", true).visibleWhen(drawDamage::get);
    @CommonSetting("billboard_dynamic_scale_coefficient") @SettingId("billboard_dynamic_scale_coefficient") private final NumberValue<Float> billboardDynamicScaleCoefficient = new NumberValue<Float>("autocrystalBillboardDynamicScaleCoefficient", 0.25f, 0.0f, 1.0f).visibleWhen(() -> drawDamage.get() && billboardDynamicScale.get());
    @CommonSetting("slide_delay") @SettingId private final NumberValue<Integer> slideDelay =
            new NumberValue<Integer>("autocrystalSlideDelay", 200, 1, 1000).visibleWhen(() -> renderMode.get() == RenderMode.SLIDE);
    @CommonSetting("fade_time") @SettingId private final NumberValue<Integer> fadeTime =
            new NumberValue<Integer>("autocrystalFadeTime", 500, 100, 2000).visibleWhen(() -> renderMode.get() == RenderMode.FADE);
    @SettingId private final BooleanValue extrapolationEnabled =
            new BooleanValue("autocrystalRenderExtrapolation", false);
    @SettingId private final RGBAColorValue extrapolationColor =
            new RGBAColorValue("autocrystalExtrapolationColor", "#FFFFFFFF").visibleWhen(extrapolationEnabled::get);
    @SettingId private final NumberValue<Float> extrapolationTicks =
            new NumberValue<Float>("autocrystalExtrapolationTicks", 1.0f, 0.0f, 20.0f).visibleWhen(extrapolationEnabled::get);
    @SettingId private final BooleanValue interactEnabled =
            new BooleanValue("autocrystalRenderInteractVector", true);
    @SettingId private final RGBAColorValue interactColor =
            new RGBAColorValue("autocrystalInteractColor", "#FFFF5555").visibleWhen(interactEnabled::get);
    @BindSetting @SettingId(ACTION_BASE) private final ActionBind baseToggle =
            new ActionBind(new KeyBindValue(ACTION_BASE, "NONE"), BindMode.PRESS)
                    .hudLabel("AutoCrystalBase")
                    .hudToggle(this::isBaseActive);
    @CommonSetting("min_damage") @SettingId("base_min_damage_delta") private final NumberValue<Float> baseMinDamageDelta =
            new NumberValue<Float>("autocrystalBaseMinDamageDelta", 5.0f, 0.0f, 20.0f);
    @CommonSetting({"placement.delay", "place_delay"}) @SettingId("base_place_delay") private final NumberValue<Integer> basePlaceDelay =
            new NumberValue<Integer>("autocrystalBasePlaceDelay", 0, 0, 3000);
    @CommonSetting("calc_delay") @SettingId("base_calc_delay") private final NumberValue<Integer> baseCalcDelay =
            new NumberValue<Integer>("autocrystalBaseCalcDelay", 50, 0, 3000);
    @SettingId("base_notify") private final BooleanValue baseNotify =
            new BooleanValue("autocrystalBaseNotify", true);
    @SettingId("base_disable_no_obby") private final BooleanValue baseDisableNoObby =
            new BooleanValue("autocrystalBaseDisableNoObby", false);

    private final AutoCrystalBasePlanner basePlanner = new AutoCrystalBasePlanner();
    private final AutoCrystalBaseContext baseContext = new AutoCrystalBaseContext();
    private final AutoCrystalPlacementPlanner placementPlanner = new AutoCrystalPlacementPlanner();
    private final AutoCrystalPlacementPlanner.Context placementContext = new AutoCrystalPlacementContext();
    private final Map<BlockPos, Long> renderPositions = new ConcurrentHashMap<>();
    private final AutoCrystalTracker crystalTracker = new AutoCrystalTracker();
    private final AutoCrystalEntityBlocker entityBlocker = new AutoCrystalEntityBlocker();
    /** Mirrors GrimAC DuplicateRotPlace state from the packets that actually leave the client. */
    private final AutoCrystalRotationGuard rotationGuard = new AutoCrystalRotationGuard();
    /** Client tick in which any module sent a block-use packet; one block use per tick. */
    private int lastObservedBlockUseInterval = -1;
    /** Client tick in which any module sent an entity attack or interact packet. */
    private int lastObservedEntityActionInterval = -1;
    private boolean rotationGuardNeedsServerSync = true;

    private LivingEntity target;
    private AutoCrystalPlaceData bestCandidate;
    private AutoCrystalCrystalData bestCrystal;
    private EndCrystal secondaryCrystal;
    private AutoCrystalPlaceData currentData;
    private AutoCrystalBasePlanner.BaseData bestBaseCandidate;
    /** Client-thread identity of the player and level owning plans, queues and tracker state. */
    private LocalPlayer combatPlayer;
    private ClientLevel combatLevel;
    /** Revision of submitted rotation actions; never reset to an earlier value. */
    private long actionRevision;
    private BlockPos renderPos;
    private BlockPos prevRenderPos;
    private BlockPos bestPosition;
    private Vec3 interactVector;
    private int renderTick;
    /** Client ticks seen so far; every packet between two movement packets belongs to one tick. */
    private int interval;
    private int lastActionInterval = -1;
    /** Tick until which plans stay suspended after a server position or rotation correction. */
    private int correctionPauseUntilTick = Integer.MIN_VALUE;
    /** Observed entity identities, not reusable numeric entity IDs; drained on the client thread. */
    private final List<EndCrystal> spawnedCrystals = new ArrayList<>();
    private boolean crystalsRemoved;
    private int renderStartTick;
    private long lastDamageUpdateMs;
    private long lastPlaceMs;
    private long lastBreakMs;
    private long lastBaseCalcMs;
    private long lastBasePlaceMs;
    private float renderDamage;
    private float renderSelfDamageValue;
    private boolean baseActive;
    private long lastDebugStateLogMs;
    private int lastPlaceCandidateCount;
    private int lastPlaceSafeCount;
    private int lastBreakCandidateCount;
    private int lastBreakSafeCount;
    private int lastPlaceSelfDamageRejectCount;
    private int lastBreakSelfDamageRejectCount;
    private int lastBaseCandidateCount;
    private int lastBaseScannedCount;
    private int lastBaseSafeCount;
    private int lastBaseWorthCount;
    private int lastBaseDeltaCount;

    private static void debugLog(String pattern, Object... args) {
    }

    boolean isStrictMode() {
        return strictInteractions.get() || placementMode.get() == AutoCrystalPlacementMode.STRICT;
    }

    float effPlaceRange() {
        double vanillaCap = mc != null && mc.player != null ? mc.player.blockInteractionRange() : Double.POSITIVE_INFINITY;
        return AutoCrystalInteractionUtil.effectiveRange(placeRange.get(), vanillaCap, isStrictMode());
    }

    float effWallRange() {
        double vanillaCap = mc != null && mc.player != null ? mc.player.blockInteractionRange() : Double.POSITIVE_INFINITY;
        return AutoCrystalInteractionUtil.effectiveRange(wallRange.get(), vanillaCap, isStrictMode());
    }

    float effBreakRange() {
        double vanillaCap = mc != null && mc.player != null ? mc.player.entityInteractionRange() : Double.POSITIVE_INFINITY;
        return AutoCrystalInteractionUtil.effectiveRange(breakRange.get(), vanillaCap, isStrictMode());
    }

    float effBreakWallRange() {
        double vanillaCap = mc != null && mc.player != null ? mc.player.entityInteractionRange() : Double.POSITIVE_INFINITY;
        return AutoCrystalInteractionUtil.effectiveRange(breakWallRange.get(), vanillaCap, isStrictMode());
    }

    boolean acted() {
        return isStrictMode() && lastActionInterval == interval;
    }

    /** GrimAC MultiActionsF: a block interaction and an entity interaction never share a tick. One action per tick. */
    void markActed() {
        lastActionInterval = interval;
    }

    // Instant packet callbacks run between ticks. The user explicitly controls whether
    // they are enabled; strict interaction checks separately validate sent rotations.
    private boolean effInstantBreak() {
        return instantBreak.get();
    }

    private boolean effInstantPlace() {
        return instantPlace.get();
    }
    @Override
    public void onEnable() {
        resetVisualState();
        synchronizeRotationGuardReference();
        rotationGuardNeedsServerSync = false;
    }

    @Override
    public void onDisable() {
        resetVisualState();
        spawnedCrystals.clear();
        crystalsRemoved = false;
        crystalTracker.clear();
        lastActionInterval = -1;
        correctionPauseUntilTick = Integer.MIN_VALUE;
        RotationManager.INSTANCE.release(this, false);
        InventorySwap.INSTANCE.releaseHotbar(this);
        TargetManager.clear(this);
    }

    @Override
    public void onTick() {
        if (!syncCombatContext()) return;
        renderTick++;
        if (baseToggle.isPressedOnce()) {
            baseActive = !baseActive;
            ++actionRevision;
            bestBaseCandidate = null;
            lastBaseCalcMs = 0L;
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.state(AutoCrystal.class, NotificationMessage.Kind.STATE, "AutoCrystalBase", baseActive));
        }
        if (isBaseActive() && baseDisableNoObby.get() && mc.player != null && findObsidianHand(mc.player) == null) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AutoCrystal.class, NotificationMessage.Severity.WARNING, "AutoCrystalBase: no obsidian"));
            baseActive = false;
            ++actionRevision;
            bestBaseCandidate = null;
            lastBaseCalcMs = 0L;
            return;
        }
        crystalTracker.tick(mc);
        purgeExpiredRenderPositions();
        if (System.currentTimeMillis() - lastDamageUpdateMs > DAMAGE_RESET_MS && renderPositions.isEmpty()) {
            renderDamage = 0.0f;
            renderSelfDamageValue = 0.0f;
        }
    }

    /** Start of the client tick, before this tick's movement packet: the one safe place for the instant actions. */
    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (mc == null || !mc.isSameThread()) return;
        interval++;
        if (!syncCombatContext()) return;
        flushInstantActions();
    }

    /** Discards world-owned state before vanilla replaces or drops the level. */
    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        if (event != null && event.reason() == WorldChangeEvent.Reason.DISCONNECT) {
            onDisable();
            return;
        }
        resetCombatContext();
    }

    /**
     * Synchronizes world/player identity on the client thread, including same-level respawn.
     * A new context never inherits queued events or plans from the previous context.
     */
    private boolean syncCombatContext() {
        if (!isEnabled() || mc == null || !mc.isSameThread()) return false;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        boolean valid = player != null && level != null && player.level() == level && canAct(player);
        if (!valid) {
            if (combatPlayer != null || combatLevel != null
                    || !spawnedCrystals.isEmpty() || !renderPositions.isEmpty()
                    || crystalsRemoved || target != null) {
                resetCombatContext();
            }
            return false;
        }
        if (combatPlayer != player || combatLevel != level) {
            resetCombatContext();
            combatPlayer = player;
            combatLevel = level;
            rotationGuardNeedsServerSync = true;
        }
        return hasCombatContext();
    }

    private boolean canAct(LocalPlayer player) {
        return mc != null && player != null && mc.level != null && player.level() == mc.level
                && mc.gameMode != null && mc.getConnection() != null && player.isAlive()
                && !player.isRemoved() && !player.isSpectator() && !player.isSleeping();
    }

    private boolean hasCombatContext() {
        return isEnabled() && mc != null && mc.isSameThread() && combatPlayer != null && combatLevel != null
                && combatPlayer == mc.player && combatLevel == mc.level
                && combatPlayer.level() == combatLevel && canAct(combatPlayer);
    }

    private boolean hasLiveTarget() {
        return currentTarget(target)
                && TargetingUtil.matchesFilters(mc, target, targetToggles)
                && TargetingUtil.distanceToEntityBoxSq(combatPlayer.getEyePosition(), target)
                <= TARGET_SEARCH_RANGE * TARGET_SEARCH_RANGE;
    }

    private boolean currentTarget(LivingEntity candidate) {
        return combatLevel != null && candidate != null && candidate.isAlive() && !candidate.isRemoved()
                && candidate.level() == combatLevel && combatLevel.getEntity(candidate.getId()) == candidate
                && Float.isFinite(ExplosionDamageRules.health(candidate));
    }

    /** Invalidates combat state without changing the user-selected base toggle or tick cadence. */
    private void resetCombatContext() {
        boolean keepBase = baseActive;
        resetVisualState();
        baseActive = keepBase;
        lastActionInterval = -1;
        correctionPauseUntilTick = Integer.MIN_VALUE;
        RotationManager.INSTANCE.release(this, false);
        TargetManager.clear(this);
        InventorySwap.INSTANCE.releaseHotbar(this);
        rotationGuardNeedsServerSync = true;
    }

    /**
     * Captures the current plan generation and target for a deferred rotation callback.
     * Replacing the plan, resetting the module or changing the world invalidates it.
     */
    private RestrictedSingleUseAction guardedCombatAction(Runnable action) {
        long revision = actionRevision;
        LivingEntity expectedTarget = target;
        return new RestrictedSingleUseAction(() -> {
            if (hasCombatContext() && revision == actionRevision
                    && target == expectedTarget && hasLiveTarget() && usesRotationSettings()
                    && RotationManager.INSTANCE.ownsActiveRotation(this)) {
                action.run();
            }
        });
    }

    /**
     * A position or rotation correction replaces the server's view without any client packet.
     * Deferred aims, leases and instant-action batches computed from the old view are dropped
     * and the module stays quiet for a short window while the correction settles.
     */
    @EventHandler(priority = -110)
    private void onServerCorrection(PacketEvent.Receive event) {
        if (event == null || event.getPacket() == null || !isEnabled() || mc == null || mc.player == null) return;
        if (!(event.getPacket() instanceof ClientboundPlayerPositionPacket)
                && !(event.getPacket() instanceof ClientboundPlayerRotationPacket)) return;
        LocalPlayer player = mc.player;
        if (combatPlayer != null && combatPlayer != player) return;
        if (combatLevel != null && combatLevel != mc.level) return;
        correctionPauseUntilTick = correctionPauseUntil(player.tickCount, CORRECTION_PAUSE_TICKS);
        ++actionRevision;
        RotationManager.INSTANCE.release(this, false);
        InventorySwap.INSTANCE.releaseHotbar(this);
        spawnedCrystals.clear();
        crystalsRemoved = false;
        bestCandidate = null;
        bestCrystal = null;
        secondaryCrystal = null;
        bestBaseCandidate = null;
        currentData = null;
        bestPosition = null;
        interactVector = null;
        lastObservedBlockUseInterval = -1;
        lastObservedEntityActionInterval = -1;
        // RotationManager resolves the corrected server rotation at priority -100, before this handler.
        synchronizeRotationGuardReference();
    }

    static int correctionPauseUntil(int playerTick, int pauseTicks) {
        return playerTick + Math.max(0, pauseTicks);
    }

    static boolean correctionPauseActive(int playerTick, int pauseUntilTick) {
        return pauseUntilTick != Integer.MIN_VALUE && playerTick < pauseUntilTick;
    }

    /** An open container screen, foreign menu or carried stack makes an action a Grim multi-action. */
    static boolean containerBusy(boolean containerScreenOpen, boolean foreignMenu, boolean cursorCarrying) {
        return containerScreenOpen || foreignMenu || cursorCarrying;
    }

    private boolean pausedAfterCorrection() {
        return combatPlayer != null && correctionPauseActive(combatPlayer.tickCount, correctionPauseUntilTick);
    }

    private boolean pausedByScreen() {
        LocalPlayer player = combatPlayer != null ? combatPlayer : mc != null ? mc.player : null;
        if (player == null) return false;
        Screen screen = ClientScreen.current(mc);
        boolean containerScreen = screen instanceof AbstractContainerScreen<?>;
        boolean foreignMenu = player.containerMenu != null && player.inventoryMenu != null
                && player.containerMenu != player.inventoryMenu;
        boolean cursorCarrying = player.containerMenu != null && !player.containerMenu.getCarried().isEmpty();
        return containerBusy(containerScreen, foreignMenu, cursorCarrying);
    }

    @EventHandler
    private void onPacketReceivePost(PacketEvent.ReceivePost event) {
        if (event == null || event.getPacket() == null || !syncCombatContext()) return;

        if (event.getPacket() instanceof ClientboundAddEntityPacket spawn) {
            if (spawn.getType() != net.minecraft.world.entity.EntityTypes.END_CRYSTAL) {
                return;
            }

            var entity = mc.level.getEntity(spawn.getId());
            if (entity instanceof EndCrystal crystal) {
                crystalTracker.removeAwaitingPositionsNear(crystal);
            }
        }
    }

    /**
     * Observes packet sends after cancellation filters. GrimAC's DuplicateRotPlace check is driven
     * by the rotation deltas of outgoing movement packets and block placements, so tracking the
     * real packets also keeps the guard aligned with placements made by the base planner or other
     * modules between AutoCrystal actions.
     */
    @EventHandler(priority = -20000)
    private void onPacketSend(PacketEvent.Send event) {
        if (event == null || event.isCancelled() || event.getPacket() == null) return;
        Object packet = event.getPacket();
        if (packet instanceof ServerboundMovePlayerPacket move) {
            if (!move.hasRotation()) return;
            rotationGuard.noteRotation(move.getYRot(0.0f));
            return;
        }
        if (packet instanceof ServerboundUseItemOnPacket) {
            rotationGuard.notePlacement();
            lastObservedBlockUseInterval = interval;
            return;
        }
        if (packet instanceof ServerboundAttackPacket || packet instanceof ServerboundInteractPacket) {
            lastObservedEntityActionInterval = interval;
        }
    }

    @EventHandler(priority = 25)
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (event == null || event.getType() != RotationUpdateEvent.Type.PRE) {
            return;
        }

        if (!syncCombatContext()) return;
        synchronizeRotationGuardIfNeeded();
        ++actionRevision;

        if (pausedWhileBusy()) {
            RotationManager.INSTANCE.clear(this);
            return;
        }

        LivingEntity selected = findCombatTarget();
        if (selected != target) {
            secondaryCrystal = null;
            bestBaseCandidate = null;
            lastBaseCalcMs = 0L;
        }
        target = selected;
        TargetManager.publish(this, target, TargetManager.Source.MODULE, 800);
        updateBestPosition();
        updateBestCrystal();
        updateBestBasePosition();
        debugState();

        if (tryBreakCrystal() && (isStrictMode() || usesRotationSettings())) {
            return;
        }

        // Low health only stops new crystals; breaking the ones already out still protects you.
        if (belowPauseHealth()) {
            RotationManager.INSTANCE.clear(this);
            return;
        }

        if (tryPlaceBase()) {
            return;
        }

        if (!placeEnabled.get()) {
            RotationManager.INSTANCE.clear(this);
            return;
        }

        AutoCrystalPlaceData candidate = bestCandidate;
        if (candidate == null) {
            RotationManager.INSTANCE.clear(this);
            return;
        }

        if (!usesRotationSettings()) {
            RotationManager.INSTANCE.clear(this);
            if (hasPlaceDelayElapsed() && !acted() && findCrystalHand(mc.player) != null) {
                tryPlaceCrystal(candidate.pos());
            }
            return;
        }

        AutoCrystalHand crystalHand = findCrystalHand(mc.player);
        if (crystalHand == null) {
            RotationManager.INSTANCE.clear(this);
            return;
        }

        BlockHitResult bestHitResult = candidate.bhr();
        if (bestHitResult == null) {
            RotationManager.INSTANCE.clear(this);
            return;
        }

        Vec3 aimEye = isStrictMode() ? FaceVisibility.serverEyePosition(mc.player) : mc.player.getEyePosition();
        Rotation aim = placementAim(bestHitResult, aimEye);
        if (aim == null) {
            RotationManager.INSTANCE.clear(this);
            return;
        }

        // Keep the aim alive while a valid placement plan exists, including delay/acted ticks.
        // Clearing it here snaps back to the camera and repeats the same yaw delta on the next
        // placement, which GrimAC's DuplicateRotPlace check flags. The guarded callback still
        // enforces delay, acted() and the placement sequence guard.
        RotationTarget rotationTarget = new RotationTarget(
                aim,
                target,
                List.of(),
                rotationResetTicks.get(),
                rotationResetThreshold.get(),
                true,
                movementCorrection.get(),
                guardedCombatAction(() -> tryPlaceCrystal(candidate.pos()))
        );
        RotationManager.INSTANCE.setRotationTarget(rotationTarget, ROTATION_PRIORITY, this);
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (renderer == null || mc == null || !isEnabled() || mc.player == null || mc.level == null
                || mc.player.level() != mc.level || mc.gameMode == null || mc.getConnection() == null) return;

        if (renderEnabled.get()) {
            renderPlacement(renderer, tickDelta);
        }

        if (extrapolationEnabled.get() && target != null && target.level() == mc.level
                && target.isAlive() && !target.isRemoved()) {
            renderExtrapolation(renderer, target);
        }

        if (interactEnabled.get() && interactVector != null) {
            renderInteractVector(renderer, interactVector, interactColor.getArgb());
        }
    }

    public void setRenderCandidate(BlockPos pos, float damage, float selfDamage, Vec3 interactVec) {
        bestPosition = pos;
        interactVector = interactVec;
        renderDamage = Math.max(0.0f, damage);
        renderSelfDamageValue = Math.max(0.0f, selfDamage);
        lastDamageUpdateMs = System.currentTimeMillis();
    }

    public void clearRenderCandidate() {
        bestCandidate = null;
        currentData = null;
        bestPosition = null;
        interactVector = null;
        if (renderPositions.isEmpty()) {
            renderDamage = 0.0f;
            renderSelfDamageValue = 0.0f;
            renderPos = null;
            prevRenderPos = null;
        }
    }

    public void markPlaced(BlockPos pos) {
        if (pos == null) return;
        long now = System.currentTimeMillis();
        if (!pos.equals(renderPos)) {
            renderStartTick = renderTick;
            prevRenderPos = renderPos;
            renderPos = pos;
        }
        renderPositions.put(pos, now);
        lastDamageUpdateMs = now;
    }

    public void markPlaced(BlockPos pos, float damage, float selfDamage, Vec3 interactVec) {
        setRenderCandidate(pos, damage, selfDamage, interactVec);
        markPlaced(pos);
    }

    private void renderPlacement(Renderer3D renderer, float tickDelta) {
        String damageText = buildDamageText();
        if (damageText.isEmpty() && renderPositions.isEmpty() && renderPos == null) {
            return;
        }

        if (renderMode.get() == RenderMode.FADE) {
            renderFade(renderer);
            return;
        }

        BlockPos activePos = renderPositions.isEmpty() ? bestPosition : renderPos;
        if (activePos == null) {
            return;
        }

        if (renderMode.get() == RenderMode.SLIDE) {
            BlockPos slideTo = renderPositions.isEmpty() ? bestPosition : renderPos;
            BlockPos from = prevRenderPos != null ? prevRenderPos : slideTo;
            renderBox(renderer, ExplosionRenderUtil.lerpBox(new AABB(from), new AABB(slideTo), getSlideProgress(tickDelta)), 1.0f);
        } else {
            renderBox(renderer, new AABB(activePos), 1.0f);
        }
    }


    private float getSlideProgress(float tickDelta) {
        float clampedTickDelta = Math.clamp(tickDelta, 0.0f, 1.0f);
        float durationTicks = Math.max(1.0f, slideDelay.get() / 50.0f);
        return Math.clamp((renderTick - renderStartTick + clampedTickDelta) / durationTicks, 0.0f, 1.0f);
    }

    private void renderFade(Renderer3D renderer) {
        long now = System.currentTimeMillis();
        int lifetime = Math.max(1, fadeTime.get());
        List<Map.Entry<BlockPos, Long>> entries = new ArrayList<>(renderPositions.entrySet());
        for (Map.Entry<BlockPos, Long> entry : entries) {
            long age = now - entry.getValue();
            if (age > lifetime) {
                renderPositions.remove(entry.getKey());
                continue;
            }

            float alpha = 1.0f - (age / (float) lifetime);
            renderBox(renderer, new AABB(entry.getKey()), alpha);
        }
    }

    private void renderBox(Renderer3D renderer, AABB box, float alpha) {
        int fillArgb = ExplosionRenderUtil.applyOpacity(fillColor.getArgb(), alpha);
        int lineArgb = ExplosionRenderUtil.applyOpacity(lineColor.getArgb(), alpha);

        ExplosionRenderUtil.addFilledBox(renderer, box, fillArgb);

        float prevWidth = RenderState.lineWidth;
        RenderState.lineWidth = Math.max(0.5f, lineWidth.get());
        try {
            ExplosionRenderUtil.addOutlineBox(renderer, box, lineArgb);
        } finally {
            RenderState.lineWidth = prevWidth;
        }

        if (drawDamage.get()) {
            renderDamageText(renderer, box.getCenter(), alpha);
        }
    }

    private void renderDamageText(Renderer3D renderer, Vec3 anchor, float alpha) {
        double billboardWorldScale = resolveDamageBillboardScale(anchor);
        String mainText = ExplosionRenderUtil.formatDamage(renderDamage);
        if (mainText.isEmpty()) return;

        int mainArgb = ExplosionRenderUtil.applyOpacity(textColor.getArgb(), alpha);
        TextRenderer bold = BuiltinFontCatalog.MONTSERRAT_BOLD.renderer(TextRenderer.get());
        WorldTextRenderer.Options baseOptions = WorldTextRenderer.Options.defaults()
                .withScale(TEXT_SCALE)
                .withWorldScale(billboardWorldScale)
                .withDepthMode(Renderer3D.DepthMode.NONE)
                .withShadow(true)
                .withOffset(0.0, TEXT_Y_OFFSET);

        if (!renderSelfDamage.get()) {
            WorldTextRenderer.drawBillboard(
                    renderer,
                    bold,
                    mainText,
                    anchor,
                    baseOptions.withCentered(true).withColor(new RenderColor(mainArgb))
            );
            return;
        }

        String tailText = " / " + ExplosionRenderUtil.formatDamage(renderSelfDamageValue);
        if (renderSelfDamageValue <= 0.0f) {
            WorldTextRenderer.drawBillboard(
                    renderer,
                    bold,
                    mainText,
                    anchor,
                    baseOptions.withCentered(true).withColor(new RenderColor(mainArgb))
            );
            return;
        }

        TextRenderer medium = BuiltinFontCatalog.MONTSERRAT_MEDIUM.renderer(TextRenderer.get());
        double mainWidth = ExplosionRenderUtil.measureWidth(bold, mainText, TEXT_SCALE);
        double tailWidth = ExplosionRenderUtil.measureWidth(medium, tailText, TEXT_GAP_SCALE);
        double startX = -(mainWidth + tailWidth) * 0.5;

        double drawnMain = WorldTextRenderer.drawBillboard(
                renderer,
                bold,
                mainText,
                anchor,
                baseOptions.withCentered(false)
                        .withOffset(startX, TEXT_Y_OFFSET)
                        .withColor(new RenderColor(mainArgb))
        );

        WorldTextRenderer.drawBillboard(
                renderer,
                medium,
                tailText,
                anchor,
                baseOptions.withCentered(false)
                        .withScale(TEXT_GAP_SCALE)
                        .withOffset(startX + drawnMain, TEXT_Y_OFFSET)
                        .withColor(new RenderColor(mainArgb))
        );
    }

    private void renderExtrapolation(Renderer3D renderer, LivingEntity living) {
        AABB box = PositionExtrapolation.getBestForEntity(living).getBoxInTicks(extrapolationTicks.get());
        int argb = extrapolationColor.getArgb();
        float prevWidth = RenderState.lineWidth;
        RenderState.lineWidth = 1.0f;
        try {
            ExplosionRenderUtil.addOutlineBox(renderer, box, argb);
        } finally {
            RenderState.lineWidth = prevWidth;
        }
    }

    private void renderInteractVector(Renderer3D renderer, Vec3 vec, int argb) {
        AABB box = new AABB(
                vec.x - INTERACT_MARKER_RADIUS,
                vec.y - INTERACT_MARKER_RADIUS,
                vec.z - INTERACT_MARKER_RADIUS,
                vec.x + INTERACT_MARKER_RADIUS,
                vec.y + INTERACT_MARKER_RADIUS,
                vec.z + INTERACT_MARKER_RADIUS
        );
        ExplosionRenderUtil.addFilledBox(renderer, box, ExplosionRenderUtil.applyOpacity(argb, 0.6f));

        float prevWidth = RenderState.lineWidth;
        RenderState.lineWidth = 1.0f;
        try {
            ExplosionRenderUtil.addOutlineBox(renderer, box, argb);
        } finally {
            RenderState.lineWidth = prevWidth;
        }
    }

    private double resolveDamageBillboardScale(Vec3 anchor) {
        double distance = RenderState.cameraPos != null ? RenderState.cameraPos.distanceTo(anchor) : 0.0;
        return WorldUiPresentationService.resolveWorldScale(
                TEXT_WORLD_SCALE,
                distance,
                12.0,
                4.0,
                billboardSize.get(),
                billboardDynamicScale.get(),
                billboardDynamicScaleCoefficient.get()
        );
    }

    private void purgeExpiredRenderPositions() {
        long now = System.currentTimeMillis();
        long lifetime = Math.max(1, fadeTime.get());
        renderPositions.entrySet().removeIf(entry -> now - entry.getValue() > lifetime);
    }

    private void updateBestPosition() {
        if (mc.player == null || mc.level == null || target == null) {
            clearRenderCandidate();
            currentData = null;
            return;
        }

        AutoCrystalPlacementPlanner.PlaceScanResult result = placementPlanner.findBestPlace(
                placementContext,
                target,
                mc.player.getEyePosition(),
                Mth.ceil(effPlaceRange())
        );
        lastPlaceCandidateCount = result.scannedCandidates();
        lastPlaceSelfDamageRejectCount = result.selfDamageRejects();
        lastPlaceSafeCount = result.safeCandidates();
        debugLog("place-candidates total=%d scan=%s", result.safeCandidates(), result.debug());

        AutoCrystalPlaceData best = result.best();
        if (best == null) {
            clearRenderCandidate();
            currentData = null;
            return;
        }

        bestCandidate = best;
        currentData = best;
        setRenderCandidate(best.pos(), best.damage(), best.selfDamage(), best.bhr().getLocation());
    }

    /**
     * Recalculates the optional obsidian-support plan at the configured millisecond interval.
     * A retained candidate is a position hint only; execution must evaluate it again.
     */
    private void updateBestBasePosition() {
        if (!isBaseActive() || !placeEnabled.get() || mc.player == null || mc.level == null || target == null) {
            bestBaseCandidate = null;
            lastBaseCandidateCount = 0;
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastBaseCalcMs < Math.max(0, baseCalcDelay.get())) {
            return;
        }
        lastBaseCalcMs = now;

        if (findObsidianHand(mc.player) == null) {
            bestBaseCandidate = null;
            lastBaseCandidateCount = 0;
            return;
        }

        bestBaseCandidate = basePlanner.findBest(
                baseContext,
                target,
                List.of(mc.player.getEyePosition()),
                Mth.ceil(effPlaceRange()),
                baseMinDamageDelta.get()
        );
        lastBaseScannedCount = basePlanner.lastScanned();
        lastBaseCandidateCount = basePlanner.lastCandidates();
        lastBaseSafeCount = basePlanner.lastSafeCandidates();
        lastBaseWorthCount = basePlanner.lastWorthCandidates();
        lastBaseDeltaCount = basePlanner.lastDeltaCandidates();
    }

    private AutoCrystalBasePlanner.BaseData getBasePlaceData(BlockPos pos, LivingEntity currentTarget) {
        return AutoCrystalBaseEvaluator.getBaseData(baseContext, pos, currentTarget);
    }

    private boolean canEvaluateBaseAt(BlockPos pos) {
        return AutoCrystalBaseEvaluator.canEvaluateBaseAt(mc.level, pos);
    }

    private void updateBestCrystal() {
        if (mc.player == null || mc.level == null || target == null) {
            bestCrystal = null;
            secondaryCrystal = null;
            return;
        }

        if (secondaryCrystal != null) {
            bestCrystal = placementPlanner.attackCandidate(placementContext, target, secondaryCrystal);
            secondaryCrystal = null;
            if (bestCrystal != null) {
                renderDamage = bestCrystal.damage();
                renderSelfDamageValue = bestCrystal.selfDamage();
                lastBreakCandidateCount = lastBreakSafeCount = 1;
                lastBreakSelfDamageRejectCount = 0;
                return;
            }
        }

        AutoCrystalPlacementPlanner.BreakScanResult result = placementPlanner.findBestCrystal(placementContext, target);
        bestCrystal = result.best();
        if (bestCrystal != null) {
            renderDamage = bestCrystal.damage();
            renderSelfDamageValue = bestCrystal.selfDamage();
        }
        lastBreakCandidateCount = result.scannedCandidates();
        lastBreakSafeCount = result.safeCandidates();
        debugLog("break-candidates total=%d", result.safeCandidates());
    }

    private AutoCrystalPlaceValidationResult validatePlaceCrystal(BlockPos pos, boolean calcPhase) {
        if (!AutoCrystalInteractionUtil.usableCell(mc.level, pos)
                || !AutoCrystalInteractionUtil.usableCell(mc.level, pos.above())) {
            return AutoCrystalPlaceValidationResult.INVALID_BASE;
        }

        var state = mc.level.getBlockState(pos);
        if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK)) {
            return AutoCrystalPlaceValidationResult.INVALID_BASE;
        }

        if (!mc.level.isEmptyBlock(pos.above())) {
            return AutoCrystalPlaceValidationResult.BLOCKED_AIR;
        }

        if (calcPhase && crystalTracker.isAwaitingPositionBlocked(mc, pos)) {
            return AutoCrystalPlaceValidationResult.AWAITING_SPAWN;
        }
        if (isPositionBlockedByEntity(pos, calcPhase)) {
            return AutoCrystalPlaceValidationResult.BLOCKED_ENTITY;
        }

        return AutoCrystalPlaceValidationResult.OK;
    }


    private boolean isPositionBlockedByEntity(BlockPos pos, boolean calcPhase) {
        AutoCrystalEntityBlocker.Result result = entityBlocker.check(
                mc.level,
                mc.player,
                pos,
                calcPhase,
                this::isDeadCrystal,
                this::isCrystalBlocked,
                breakEnabled.get() ? this::canAttackCrystal : null
        );
        if (result.secondaryCrystal() != null) {
            secondaryCrystal = result.secondaryCrystal();
        }
        return result.blocked();
    }

    private boolean canAttackCrystal(EndCrystal crystal) {
        return placementPlanner.attackCandidate(placementContext, target, crystal) != null;
    }

    private boolean shouldOverrideMinDamage(LivingEntity currentTarget, float damage) {
        return AutoCrystalDamageRules.shouldOverrideMinDamage(currentTarget, damage, faceplaceHealth.get());
    }

    private boolean isSafe(float selfDamage) {
        return ExplosionDamageRules.withinSelfDamageLimit(
                ExplosionDamageRules.health(mc.player), selfDamage, maxSelfDamage.get());
    }

    private boolean tryBreakCrystal() {
        if (!breakEnabled.get() || !hasBreakDelayElapsed() || acted() || mc.player == null) {
            return false;
        }

        AutoCrystalCrystalData candidate = bestCrystal;
        if (candidate == null || candidate.crystal() == null || !candidate.crystal().isAlive()) {
            debugLog("break-skip reason=no-candidate");
            return false;
        }

        EndCrystal crystal = candidate.crystal();
        if (!usesRotationSettings()) {
            RotationManager.INSTANCE.clear(this);
            attackCrystal(crystal);
            return true;
        }

        Vec3 aimEye = isStrictMode() ? FaceVisibility.serverEyePosition(mc.player) : mc.player.getEyePosition();
        Rotation attackRotation = Rotation.lookingAt(candidate.aim(), aimEye).normalize();
        RotationTarget rotationTarget = new RotationTarget(
                attackRotation,
                crystal,
                List.of(),
                rotationResetTicks.get(),
                rotationResetThreshold.get(),
                true,
                movementCorrection.get(),
                guardedCombatAction(() -> attackCrystal(crystal))
        );
        RotationManager.INSTANCE.setRotationTarget(rotationTarget, ROTATION_PRIORITY, this);
        return true;
    }

    /**
     * Selects or submits one base action. A true return means the base branch owns
     * this iteration, not that an obsidian block was placed.
     */
    private boolean tryPlaceBase() {
        if (!isBaseActive() || !placeEnabled.get() || !hasBasePlaceDelayElapsed() || acted() || mc.player == null) {
            return false;
        }

        AutoCrystalBasePlanner.BaseData candidate = bestBaseCandidate;
        if (candidate == null) {
            return false;
        }

        if (findObsidianHand(mc.player) == null) {
            return false;
        }

        AutoCrystalBasePlanner.BaseData refreshed = getBasePlaceData(candidate.position(), target);
        if (refreshed == null
                || !isWorthBaseDamage(refreshed.damage())
                || !isEnoughBaseDamageDelta(refreshed.damage(), baseMinDamageDelta.get())) {
            return false;
        }

        if (!usesRotationSettings()) {
            RotationManager.INSTANCE.clear(this);
            placeBase(refreshed);
            return true;
        }

        BlockHitResult hit = refreshed.hitResult();
        if (hit == null) return false;
        Vec3 aimEye = isStrictMode() ? FaceVisibility.serverEyePosition(mc.player) : mc.player.getEyePosition();
        Rotation aim = placementAim(hit, aimEye);
        if (aim == null) return false;

        RotationTarget rotationTarget = new RotationTarget(
                aim,
                target,
                List.of(),
                rotationResetTicks.get(),
                rotationResetThreshold.get(),
                true,
                movementCorrection.get(),
                guardedCombatAction(() -> placeBase(refreshed))
        );
        RotationManager.INSTANCE.setRotationTarget(rotationTarget, ROTATION_PRIORITY, this);
        return true;
    }

    /**
     * Revalidates the base plan, live settings and inventory admission before interaction.
     * Local obsidian observation is required for placement presentation; it is not a
     * server acknowledgement. A submitted attempt still occupies the existing cadence.
     */
    private void placeBase(AutoCrystalBasePlanner.BaseData data) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!hasCombatContext() || !hasLiveTarget() || !isBaseActive() || !placeEnabled.get() || data == null) {
            return;
        }
        if (acted() || pausedWhileBusy() || belowPauseHealth()) {
            return;
        }

        AutoCrystalBasePlanner.BaseData refreshed = getBasePlaceData(data.position(), target);
        if (refreshed == null || !hasBasePlaceDelayElapsed()) {
            return;
        }
        if (!isWorthBaseDamage(refreshed.damage())
                || !isEnoughBaseDamageDelta(refreshed.damage(), baseMinDamageDelta.get())) {
            return;
        }

        AutoCrystalHand hand = findObsidianHand(player);
        if (hand == null) {
            return;
        }

        BlockHitResult click = rotationClick(refreshed.hitResult(), isStrictMode());
        if (click == null) return;
        if (placementSequenceBlocked()) return;
        long revision = actionRevision;
        if (!prepareBlockUse(hand, Items.OBSIDIAN, BASE_HOTBAR_RESET_TICKS, revision)) return;

        float damageDelta = refreshed.damage() - getCurrentCrystalDamage();
        markActed();
        boolean accepted = CombatBlockUseUtil.useOn(mc, hand.hand(), click);
        if (actionRevision != revision || mc.player != player || mc.level != level || !isEnabled()) return;
        lastBasePlaceMs = System.currentTimeMillis();
        bestBaseCandidate = null;
        if (!accepted || !level.getBlockState(refreshed.position()).is(Blocks.OBSIDIAN)) return;
        markPlaced(refreshed.position(), refreshed.damage(), refreshed.selfDamage(), click.getLocation());

        if (baseNotify.get()) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AutoCrystal.class, NotificationMessage.Severity.INFO, "AutoCrystalBase placed at X:" + refreshed.position().getX()
                    + " Y:" + refreshed.position().getY()
                    + " Z:" + refreshed.position().getZ()
                    + " +" + ExplosionRenderUtil.formatDamage(damageDelta)));
        }
    }

    /**
     * Attempts ordinary placement after validating the current context and settings.
     * Local non-FAIL block use records an awaiting position, not server acceptance.
     * A submitted interaction occupies the existing cadence even when it fails.
     */
    private void tryPlaceCrystal(BlockPos pos) {
        LocalPlayer player = mc.player;
        if (!hasCombatContext() || !hasLiveTarget() || !placeEnabled.get() || pos == null) {
            debugLog("place-skip reason=invalid-state pos=%s", pos);
            return;
        }

        if (acted() || pausedWhileBusy() || belowPauseHealth()) {
            debugLog("place-skip reason=busy pos=%s", pos);
            return;
        }

        if (!hasPlaceDelayElapsed() || crystalTracker.isAwaitingPositionBlocked(mc, pos)) return;
        AutoCrystalPlaceData placeData = getPlaceData(pos, target);
        if (placeData == null || !isSafe(placeData.selfDamage())) {
            debugLog("place-skip reason=delay-or-invalid pos=%s", pos);
            return;
        }

        if (isPositionBlockedByEntity(pos, false)) {
            debugLog("place-skip reason=blocked-entity pos=%s", pos);
            return;
        }

        AutoCrystalHand hand = findCrystalHand(player);
        if (hand == null) {
            debugLog("place-skip reason=no-crystal-hand");
            return;
        }

        if (placementSequenceBlocked()) {
            debugLog("place-skip reason=sequence-blocked pos=%s", pos);
            return;
        }

        BlockHitResult hitResult = rotationClick(placeData.bhr(), isStrictMode());
        if (hitResult == null) {
            debugLog("place-skip reason=rotation-not-sent pos=%s", pos);
            return;
        }

        long revision = actionRevision;
        if (!prepareBlockUse(hand, Items.END_CRYSTAL, HOTBAR_RESET_TICKS, revision)) return;

        markActed();
        boolean accepted = CombatBlockUseUtil.useOn(mc, hand.hand(), hitResult);
        if (!hasCombatContext() || revision != actionRevision) return;
        lastPlaceMs = System.currentTimeMillis();
        debugLog("place-result pos=%s accepted=%s", pos, accepted);
        if (!accepted) return;
        // A non-FAIL local interaction is an attempt, not a confirmed spawn.
        crystalTracker.addAwaitingPosition(mc, combatLevel, pos.immutable());
        markPlaced(pos, placeData.damage(), placeData.selfDamage(), hitResult.getLocation());
    }

    private boolean actionAllowed(InventoryActionKind kind) {
        return !isStrictMode() || (!PacketWindow.INSTANCE.isPostMovement() && PacketWindow.INSTANCE.actionAllowed(kind));
    }

    /**
     * Attack packets follow the same pre-movement, one-interaction-per-tick ordering as placements in
     * every mode. This costs one tick at most on vanilla and prevents a block-use and an attack
     * from sharing one tick on strict servers even when strict_interactions is off.
     */
    private boolean attackWindowAllowed() {
        return lastObservedBlockUseInterval != interval && lastObservedEntityActionInterval != interval
                && !PacketWindow.INSTANCE.isPostMovement()
                && PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.ATTACK_ENTITY)
                && actionAllowed(InventoryActionKind.ATTACK_ENTITY);
    }

    private boolean prepareBlockUse(AutoCrystalHand hand, Item item, int resetTicks, long revision) {
        if (!actionAllowed(InventoryActionKind.BLOCK_INTERACT)) return false;
        InventorySwap swap = InventorySwap.INSTANCE;
        int slot = hand.hotbarSlot();
        // A deferred lease must survive until the next legal slot window.
        if (slot >= 0 && !swap.leaseHotbar(this, slot, resetTicks)) return false;
        if (hasCombatContext() && revision == actionRevision && hasLiveTarget() && !acted()
                && !pausedWhileBusy() && !belowPauseHealth() && placeEnabled.get()
                && actionAllowed(InventoryActionKind.BLOCK_INTERACT) && swap.attackSlotReady()
                && (slot < 0 || swap.isHotbarLeasedBy(this) && swap.effectiveSelectedSlot() == slot)
                && combatPlayer.getItemInHand(hand.hand()).is(item)) return true;
        if (slot >= 0) swap.releaseHotbar(this);
        return false;
    }

    /**
     * A placement must not repeat the yaw delta of the previous block placement (GrimAC
     * DuplicateRotPlace) and must not follow another module's block use or entity action in the same tick.
     * Same-tick serialization covers GrimAC MultiPlace and Post.
     */
    private boolean placementSequenceBlocked() {
        if (usesRotationSettings() && rotationGuard.wouldFlagPlacement()) return true;
        // One block-use or entity-action packet per client tick across enabled modules.
        return lastObservedBlockUseInterval == interval || lastObservedEntityActionInterval == interval;
    }

    /**
     * Picks the aim for a block placement. When the rotation delta the server would see repeats
     * the previous placed delta, another point on the clicked face (or a small yaw offset) is used
     * so the next rotation packet has a different delta; the actual placement then waits one tick
     * until that rotation is the one the server holds.
     */
    private Rotation placementAim(BlockHitResult planned, Vec3 eye) {
        if (planned == null || eye == null || mc.player == null) return null;
        double range = effPlaceRange();
        Rotation centerAim = Rotation.lookingAt(planned.getLocation(), eye).normalize();
        Rotation preferred = centerAim;
        Rotation varied = CombatRotationModeUtil.variedAim(planned, eye);
        if (varied != null && varied != Rotation.ZERO && placementRayHits(planned, eye, varied, range)) {
            preferred = varied;
        }
        float referenceYaw = referenceServerYaw(mc.player);
        float preferredDelta = AutoCrystalRotationGuard.yawDeltaAbs(referenceYaw, preferred.yaw());
        boolean mustChangeRotation = rotationGuard.wouldFlagPlacement();
        if (!mustChangeRotation && !rotationGuard.wouldFlagRotationDelta(preferredDelta)) {
            return preferred;
        }

        Rotation fallback = null;
        for (Vec3 point : AutoCrystalInteractionUtil.alternativeFaceAims(
                planned.getBlockPos(), planned.getDirection(), planned.getLocation())) {
            Rotation candidate = Rotation.lookingAt(point, eye).normalize();
            float delta = AutoCrystalRotationGuard.yawDeltaAbs(referenceYaw, candidate.yaw());
            if (mustChangeRotation && delta <= AutoCrystalRotationGuard.DUPLICATE_DELTA_EPSILON) continue;
            if (rotationGuard.wouldFlagRotationDelta(delta)) continue;
            if (placementRayHits(planned, eye, candidate, range)) return candidate;
            if (fallback == null) fallback = candidate;
        }
        float[] yawOffsets = {0.5f, -0.5f, 0.9f, -0.9f, 1.4f, -1.4f};
        for (float offset : yawOffsets) {
            Rotation candidate = new Rotation(preferred.yaw() + offset, preferred.pitch(), true);
            float delta = AutoCrystalRotationGuard.yawDeltaAbs(referenceYaw, candidate.yaw());
            if (mustChangeRotation && delta <= AutoCrystalRotationGuard.DUPLICATE_DELTA_EPSILON) continue;
            if (rotationGuard.wouldFlagRotationDelta(delta)) continue;
            if (placementRayHits(planned, eye, candidate, range)) return candidate;
            if (fallback == null) fallback = candidate;
        }
        return fallback != null ? fallback : preferred;
    }

    private boolean placementRayHits(BlockHitResult planned, Vec3 eye, Rotation rotation, double range) {
        if (planned == null || rotation == null || !(range > 0.0)) return false;
        if (!isStrictMode()) {
            return AutoCrystalInteractionUtil.rayHitsBox(eye, rotation.directionVector(),
                    new AABB(planned.getBlockPos()), range);
        }
        LocalPlayer player = mc.player;
        if (player == null) return false;
        Vec3 currentEye = player.getEyePosition();
        Vec3 serverEye = FaceVisibility.serverEyePosition(player);
        return AutoCrystalInteractionUtil.clickRay(player, currentEye, rotation.directionVector(), range,
                planned.getBlockPos(), planned.getDirection()) != null
                && AutoCrystalInteractionUtil.clickRay(player, serverEye, rotation.directionVector(), range,
                planned.getBlockPos(), planned.getDirection()) != null;
    }

    private void synchronizeRotationGuardIfNeeded() {
        if (!rotationGuardNeedsServerSync) return;
        synchronizeRotationGuardReference();
        rotationGuardNeedsServerSync = false;
    }

    private void synchronizeRotationGuardReference() {
        LocalPlayer player = mc != null ? mc.player : null;
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        if (server != null && server != Rotation.ZERO && Float.isFinite(server.yaw())) {
            rotationGuard.synchronizeReference(server.yaw());
            return;
        }
        if (player != null && Float.isFinite(player.getYRot())) {
            rotationGuard.synchronizeReference(player.getYRot());
        }
    }

    private float referenceServerYaw(LocalPlayer player) {
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        if (server != null && server != Rotation.ZERO && Float.isFinite(server.yaw())) return server.yaw();
        if (rotationGuard.hasLastYaw()) return rotationGuard.lastYaw();
        return player != null && Float.isFinite(player.getYRot()) ? player.getYRot() : 0.0f;
    }

    private void attackCrystal(EndCrystal crystal) {
        LocalPlayer player = mc.player;
        if (!hasCombatContext() || !hasLiveTarget() || !breakEnabled.get()
                || crystal == null || crystal.level() != combatLevel
                || combatLevel.getEntity(crystal.getId()) != crystal || mc.getConnection() == null) {
            debugLog("break-skip reason=invalid-state");
            return;
        }

        if (acted() || pausedWhileBusy()) {
            debugLog("break-skip reason=busy id=%d", crystal.getId());
            return;
        }

        if (!hasBreakDelayElapsed() || !crystal.isAlive() || crystal.isRemoved() || !canAttackCrystal(crystal)) {
            debugLog("break-skip reason=delay-or-dead id=%d", crystal.getId());
            return;
        }

        ItemStack weapon = player.getMainHandItem();
        AttackRange weaponRange = isStrictMode() ? weapon.get(DataComponents.ATTACK_RANGE) : null;
        if (!weapon.isItemEnabled(combatLevel.enabledFeatures()) || player.cannotAttackWithItem(weapon, 0)
                || !rotationHitsCrystal(crystal, weaponRange)) {
            debugLog("break-skip reason=reach id=%d", crystal.getId());
            return;
        }

        if (!attackWindowAllowed() || !InventorySwap.INSTANCE.attackSlotReady()) {
            debugLog("break-skip reason=slot-not-ready id=%d", crystal.getId());
            return;
        }

        debugLog("break-attempt id=%d pos=%.2f %.2f %.2f", crystal.getId(), crystal.getX(), crystal.getY(), crystal.getZ());
        long revision = actionRevision;
        markActed();
        mc.gameMode.attack(player, crystal);
        if (!hasCombatContext() || revision != actionRevision) return;
        AttackUtil.swingMainHand(player);
        if (!hasCombatContext() || revision != actionRevision) return;
        lastBreakMs = System.currentTimeMillis();
        crystalTracker.onCrystalAttack(mc, crystal);
        crystalTracker.markNearbyCrystalsDead(mc.level, crystal);
    }

    /**
     * Main thread, right after the client adds a crystal. Acting here would put the hit between the pong of the same
     * packet batch and the next movement packet, which GrimAC's Post check flags, so the hit waits for the tick start.
     */
    public void onCrystalSpawned(EndCrystal crystal) {
        if (!syncCombatContext() || crystal == null || crystal.level() != combatLevel
                || combatLevel.getEntity(crystal.getId()) != crystal) return;
        crystalTracker.removeAwaitingPositionsNear(crystal);
        if (breakEnabled.get() && instantBreak.get()) spawnedCrystals.add(crystal);
    }

    /** Main thread, right after the client removes a crystal: the spot is free again, place into it at the tick start. */
    public void onCrystalsRemoved() {
        if (syncCombatContext() && placeEnabled.get() && instantPlace.get()) crystalsRemoved = true;
    }

    /**
     * Drains the current observation batch on the client thread at tick start.
     * Events are discarded when paused or no longer admissible; they are not retried.
     * A removal observation (including a local optimizer removal) is not a server acknowledgement.
     */
    public void flushInstantActions() {
        if (!syncCombatContext()) return;
        boolean removed = crystalsRemoved;
        crystalsRemoved = false;
        if (spawnedCrystals.isEmpty() && !removed) return;
        List<EndCrystal> spawned = new ArrayList<>(spawnedCrystals);
        spawnedCrystals.clear();
        if (!hasLiveTarget() || pausedWhileBusy()) return;

        long revision = actionRevision;
        if (breakEnabled.get() && instantBreak.get()) {
            for (EndCrystal crystal : spawned) {
                if (!hasCombatContext() || revision != actionRevision || acted()) break;
                if (combatLevel.getEntity(crystal.getId()) == crystal && !isDeadCrystal(crystal.getId())) {
                    attackCrystal(crystal);
                }
            }
        }

        AutoCrystalPlaceData candidate = bestCandidate;
        if (hasCombatContext() && revision == actionRevision && removed && instantPlace.get()
                && placeEnabled.get() && candidate != null && hasLiveTarget() && findCrystalHand(mc.player) != null) {
            tryPlaceCrystal(candidate.pos());
        }
    }

    private boolean rotationHitsCrystal(EndCrystal crystal, AttackRange weaponRange) {
        LocalPlayer player = mc.player;
        if (player == null || crystal == null) return false;
        Vec3 eye = player.getEyePosition();
        double range = effBreakRange();
        if (!(range > 0.0)) return false;
        if (!isStrictMode()) {
            double wallReach = effBreakWallRange();
            if (!usesRotationSettings()) {
                return AutoCrystalInteractionUtil.breakAim(player, crystal, range, wallReach, false) != null;
            }
            Rotation pending = RotationManager.INSTANCE.getCurrentRotation();
            Vec3 direction = pending != null ? pending.directionVector() : player.getLookAngle();
            if (AutoCrystalInteractionUtil.attackHit(player, crystal, eye, direction, range, false) != null) {
                return true;
            }
            double effectiveWallReach = Math.min(range, wallReach);
            return effectiveWallReach > 0.0
                    && AutoCrystalInteractionUtil.rayHitsBox(eye, direction, crystal.getBoundingBox(), effectiveWallReach);
        }
        // Attack packets leave before this tick's movement packet, so the server judges them from
        // the rotation and eye position it already holds. The client aim alone would be illegal.
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        if (server == null || server == Rotation.ZERO
                || !Float.isFinite(server.yaw()) || !Float.isFinite(server.pitch())) {
            return false;
        }
        Vec3 direction = server.directionVector();
        Vec3 sent = FaceVisibility.serverEyePosition(player);
        Vec3 hit = AutoCrystalInteractionUtil.attackHit(player, crystal, eye, direction, range);
        if (hit == null || weaponRange != null && !weaponRange.isInRange(player, hit)) return false;
        return sent.equals(eye) || AutoCrystalInteractionUtil.attackHit(player, crystal, sent, direction, range) != null;
    }

    /** Both views must reach the support when strict. Normal mode honors configured range and wall fallback. */
    private BlockHitResult rotationClick(BlockHitResult planned, boolean requireFace) {
        LocalPlayer player = mc.player;
        if (planned == null || player == null || planned.getBlockPos() == null || planned.getLocation() == null) {
            return null;
        }
        double range = effPlaceRange();
        if (!(range > 0.0)) return null;
        if (!isStrictMode()) {
            Vec3 eye = player.getEyePosition();
            if (eye.distanceToSqr(planned.getLocation()) > range * range) {
                return null;
            }
            if (!usesRotationSettings()) {
                return planned;
            }
            Rotation pending = RotationManager.INSTANCE.getCurrentRotation();
            Vec3 direction = pending != null ? pending.directionVector() : player.getLookAngle();
            return AutoCrystalInteractionUtil.rayHitsBox(eye, direction, new AABB(planned.getBlockPos()), range)
                    ? planned : null;
        }
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        if (server == null || server == Rotation.ZERO) return null;
        Direction face = requireFace ? planned.getDirection() : null;
        Rotation pending = RotationManager.INSTANCE.getCurrentRotation();
        Vec3 direction = pending != null ? pending.directionVector() : player.getLookAngle();
        BlockHitResult current = AutoCrystalInteractionUtil.clickRay(player, player.getEyePosition(),
                direction, range, planned.getBlockPos(), face);
        if (current == null) return null;
        return AutoCrystalInteractionUtil.clickRay(player, FaceVisibility.serverEyePosition(player),
                server.directionVector(), range, current.getBlockPos(), current.getDirection()) != null ? current : null;
    }

    private boolean isCrystalBlocked(int id) {
        return crystalTracker.isCrystalBlocked(mc, id);
    }

    private boolean isDeadCrystal(int id) {
        return crystalTracker.isDeadCrystal(id);
    }

    private AutoCrystalPlaceData getPlaceData(BlockPos pos, LivingEntity currentTarget) {
        return placementPlanner.getPlaceData(placementContext, pos, currentTarget);
    }

    private BlockHitResult getInteractResult(BlockPos pos) {
        return AutoCrystalInteractionUtil.getCrystalInteractResult(
                mc.level,
                mc.player,
                pos,
                placementMode.get(),
                strictInteractions.get(),
                effPlaceRange(),
                effWallRange()
        );
    }

    private AutoCrystalHand findCrystalHand(LocalPlayer player) {
        return AutoCrystalInteractionUtil.findCrystalHand(player);
    }

    private AutoCrystalHand findObsidianHand(LocalPlayer player) {
        return AutoCrystalInteractionUtil.findObsidianHand(player);
    }

    /** Mining, eating, an open container screen or a fresh server correction pauses the crystal loop. */
    private boolean pausedWhileBusy() {
        if (pausedAfterCorrection() || pausedByScreen()) return true;
        if (pauseMining.get() && mc.gameMode.isDestroying()) return true;
        return usingItem();
    }

    // A crystal hit or placement while an item is in use is impossible in vanilla and flags GrimAC MultiActionsA/E.
    private boolean usingItem() {
        return mc.player != null && mc.player.isUsingItem();
    }

    private boolean belowPauseHealth() {
        float floor = pauseHealth.get();
        return floor > 0.0f && mc.player.getHealth() + mc.player.getAbsorptionAmount() < floor;
    }

    private boolean hasPlaceDelayElapsed() {
        return System.currentTimeMillis() - lastPlaceMs >= Math.max(0, placeDelay.get());
    }

    private boolean hasBreakDelayElapsed() {
        return System.currentTimeMillis() - lastBreakMs >= Math.max(0, breakDelay.get());
    }

    private boolean hasBasePlaceDelayElapsed() {
        return System.currentTimeMillis() - lastBasePlaceMs >= Math.max(0, basePlaceDelay.get());
    }

    private long getPlaceDelayRemainingMs() {
        return Math.max(0L, Math.max(0, placeDelay.get()) - (System.currentTimeMillis() - lastPlaceMs));
    }

    private long getBreakDelayRemainingMs() {
        return Math.max(0L, Math.max(0, breakDelay.get()) - (System.currentTimeMillis() - lastBreakMs));
    }

    private long getBasePlaceDelayRemainingMs() {
        return Math.max(0L, Math.max(0, basePlaceDelay.get()) - (System.currentTimeMillis() - lastBasePlaceMs));
    }

    @TargetHudStatus
    public String getTargetHudStatus(LivingEntity hudTarget) {
        if (!isEnabled() || hudTarget == null) {
            return null;
        }
        if (target == null || hudTarget != target) {
            return null;
        }
        if (mc.player == null || mc.level == null) {
            return "Idle";
        }

        if (breakEnabled.get()) {
            AutoCrystalCrystalData crystalData = bestCrystal;
            EndCrystal crystal = crystalData != null ? crystalData.crystal() : null;
            if (crystal != null && crystal.isAlive() && !crystal.isRemoved()) {
                long breakWait = getBreakDelayRemainingMs();
                if (breakWait > 0L) {
                    return "Attack in " + breakWait + "ms";
                }
                return usesRotationSettings() ? "Rotate -> attack" : "Attacking";
            }
            if (lastBreakSelfDamageRejectCount > 0 || (lastBreakCandidateCount > 0 && lastBreakSafeCount <= 0)) {
                return "Self dmg";
            }
        }

        if (placeEnabled.get()) {
            String baseFailureStatus = null;
            if (isBaseActive()) {
                if (findObsidianHand(mc.player) == null) {
                    return "No obsidian";
                }
                if (bestBaseCandidate != null) {
                    long baseWait = getBasePlaceDelayRemainingMs();
                    if (baseWait > 0L) {
                        return "Base in " + baseWait + "ms";
                    }
                    return usesRotationSettings() ? "Rotate -> base" : "Placing base";
                }

                baseFailureStatus = baseStatus();
                if (shouldShowBaseStatus(baseFailureStatus)) {
                    return baseFailureStatus;
                }
            }

            if (findCrystalHand(mc.player) == null) {
                return "No crystals";
            }

            if (bestCandidate != null) {
                long placeWait = getPlaceDelayRemainingMs();
                if (placeWait > 0L) {
                    return "Attack in " + placeWait + "ms";
                }
                return usesRotationSettings() ? "Rotate -> attack" : "Attacking";
            }
            if (lastPlaceSelfDamageRejectCount > 0 || (lastPlaceCandidateCount > 0 && lastPlaceSafeCount <= 0)) {
                return "Self dmg";
            }

            return baseFailureStatus != null ? baseFallbackStatus(baseFailureStatus) : "No place";
        }

        if (breakEnabled.get()) {
            return "No crystal";
        }

        return "Idle";
    }

    private String baseStatus() {
        if (lastBaseScannedCount <= 0) return "No base scan";
        if (lastBaseCandidateCount <= 0) return "No base interact";
        if (lastBaseSafeCount <= 0) return "Base self dmg";
        if (lastBaseWorthCount <= 0) return "Base low dmg";
        if (lastBaseDeltaCount <= 0) return "Base delta";
        return "No base";
    }

    private boolean shouldShowBaseStatus(String status) {
        return !"Base delta".equals(status);
    }

    private String baseFallbackStatus(String status) {
        return "Base delta".equals(status) ? "No place" : status;
    }

    private LivingEntity findCombatTarget() {
        if (mc.player == null || mc.level == null) {
            return null;
        }

        TargetingUtil.TargetingSettings settings = new TargetingUtil.TargetingSettings(
                TARGET_SEARCH_RANGE,
                180.0f,
                targetToggles,
                priority.get()
        );

        for (LivingEntity candidate : TargetingUtil.findTargets(mc, settings)) {
            if (currentTarget(candidate)) return candidate;
        }
        return null;
    }

    private void debugState() {
    }

    private boolean isSpawnNearPendingPlace(ClientboundAddEntityPacket spawn, BlockPos pos) {
        AABB crystalBox = AutoCrystalInteractionUtil.predictedCrystalBox(pos);
        return crystalBox.contains(spawn.getX(), spawn.getY(), spawn.getZ());
    }

    private Vec3 resolvePredictedPosition(LivingEntity entity, int ticks) {
        if (entity == null || ticks <= 0) {
            return entity != null ? entity.position() : Vec3.ZERO;
        }

        if (entity instanceof net.minecraft.world.entity.player.Player player) {
            PlayerSimulationCache.SimulatedPlayerCache simulation =
                    player == mc.player
                            ? PlayerSimulationCache.getSimulationForLocalPlayer()
                            : PlayerSimulationCache.getSimulationForOtherPlayers(player);
            if (simulation != null) {
                var snapshot = simulation.getSnapshotAt(ticks);
                if (snapshot != null) return snapshot.pos();
            }
        }

        return PositionExtrapolation.getBestForEntity(entity).getPositionInTicks(ticks);
    }

    /** Clears world-owned references and observations without resetting the action interval. */
    private void resetVisualState() {
        ++actionRevision;
        combatPlayer = null;
        combatLevel = null;
        spawnedCrystals.clear();
        crystalsRemoved = false;
        target = null;
        bestCandidate = null;
        currentData = null;
        secondaryCrystal = null;
        bestCrystal = null;
        bestBaseCandidate = null;
        renderPos = null;
        prevRenderPos = null;
        bestPosition = null;
        interactVector = null;
        renderTick = 0;
        renderStartTick = 0;
        lastDamageUpdateMs = 0L;
        lastPlaceMs = 0L;
        lastBreakMs = 0L;
        lastBaseCalcMs = 0L;
        lastBasePlaceMs = 0L;
        renderDamage = 0.0f;
        renderSelfDamageValue = 0.0f;
        baseActive = false;
        renderPositions.clear();
        crystalTracker.clear();
        lastPlaceCandidateCount = 0;
        lastPlaceSafeCount = 0;
        lastBreakCandidateCount = 0;
        lastBreakSafeCount = 0;
        lastPlaceSelfDamageRejectCount = 0;
        lastBreakSelfDamageRejectCount = 0;
        lastBaseCandidateCount = 0;
        lastBaseScannedCount = 0;
        lastBaseSafeCount = 0;
        lastBaseWorthCount = 0;
        lastBaseDeltaCount = 0;
        rotationGuard.reset();
        rotationGuardNeedsServerSync = true;
        lastObservedBlockUseInterval = -1;
        lastObservedEntityActionInterval = -1;
    }

    private String buildDamageText() {
        String main = ExplosionRenderUtil.formatDamage(renderDamage);
        if (main.isEmpty()) return "";
        if (!renderSelfDamage.get() || renderSelfDamageValue <= 0.0f) {
            return main;
        }
        return main + " / " + ExplosionRenderUtil.formatDamage(renderSelfDamageValue);
    }

    private float getCurrentCrystalDamage() {
        if (currentData != null) {
            return currentData.damage();
        }
        if (bestCrystal != null) {
            return bestCrystal.damage();
        }
        return 0.0f;
    }

    private boolean hasCurrentCrystalPlan() {
        return currentData != null || bestCrystal != null;
    }

    /** Applies the initiative floor without an existing crystal plan, or the normal damage floor with one. */
    private boolean isWorthBaseDamage(float damage) {
        if (!hasCurrentCrystalPlan()) {
            return shouldOverrideMinDamage(target, damage) || damage >= BASE_INITIATIVE_MIN_DAMAGE;
        }
        return shouldOverrideMinDamage(target, damage) || damage > minDamage.get();
    }

    /** Requires improvement over the selected place/break plan, or the absolute initiative floor without one. */
    private boolean isEnoughBaseDamageDelta(float damage, float minDamageDelta) {
        float delta = Math.max(0.0f, minDamageDelta);
        if (!hasCurrentCrystalPlan()) {
            return damage >= Math.max(BASE_INITIATIVE_MIN_DAMAGE, delta);
        }
        return damage >= getCurrentCrystalDamage() + delta;
    }

    private boolean usesRotationSettings() {
        return CombatRotationModeUtil.usesRotations(attackMode);
    }

    private boolean isBaseActive() {
        return baseActive;
    }

    private final class AutoCrystalBaseContext implements AutoCrystalBasePlanner.Context, AutoCrystalBaseEvaluator.Context {
        @Override
        public boolean canEvaluateBaseAt(BlockPos pos) {
            return AutoCrystal.this.canEvaluateBaseAt(pos);
        }

        @Override
        public AutoCrystalBasePlanner.BaseData getBaseData(BlockPos pos, LivingEntity target) {
            return getBasePlaceData(pos, target);
        }

        @Override
        public boolean isSafe(float selfDamage) {
            return AutoCrystal.this.isSafe(selfDamage);
        }

        @Override
        public boolean hasCurrentCrystalPlan() {
            return AutoCrystal.this.hasCurrentCrystalPlan();
        }

        @Override
        public float currentCrystalDamage() {
            return getCurrentCrystalDamage();
        }

        @Override
        public boolean isWorthBaseDamage(float damage) {
            return AutoCrystal.this.isWorthBaseDamage(damage);
        }

        @Override
        public boolean isEnoughBaseDamageDelta(float damage, float minDamageDelta) {
            return AutoCrystal.this.isEnoughBaseDamageDelta(damage, minDamageDelta);
        }

        @Override
        public LocalPlayer player() {
            return mc.player;
        }

        @Override
        public ClientLevel level() {
            return mc.level;
        }

        @Override
        public Vec3 resolvePredictedPosition(LivingEntity entity, int ticks) {
            return AutoCrystal.this.resolvePredictedPosition(entity, ticks);
        }

        @Override
        public float placeRange() {
            return effPlaceRange();
        }

        @Override
        public float wallRange() {
            return effWallRange();
        }

        @Override
        public boolean strictInteractions() {
            return isStrictMode();
        }

        @Override
        public float maxSelfDamage() {
            return maxSelfDamage.get();
        }

        @Override
        public int predictTicks() {
            return predictTicks.get();
        }

        @Override
        public int selfPredictTicks() {
            return selfPredictTicks.get();
        }

        @Override
        public boolean ignoreTerrain() {
            return ignoreTerrain.get();
        }
    }

    private final class AutoCrystalPlacementContext implements AutoCrystalPlacementPlanner.Context {
        @Override
        public LocalPlayer player() {
            return mc.player;
        }

        @Override
        public Iterable<Entity> entities() {
            return mc.level != null ? mc.level.entitiesForRendering() : List.<Entity>of();
        }

        @Override
        public Vec3 resolvePredictedPosition(LivingEntity entity, int ticks) {
            return AutoCrystal.this.resolvePredictedPosition(entity, ticks);
        }

        @Override
        public AutoCrystalPlaceValidationResult validatePlaceCrystal(BlockPos pos, boolean calcPhase) {
            return AutoCrystal.this.validatePlaceCrystal(pos, calcPhase);
        }

        @Override
        public BlockHitResult getInteractResult(BlockPos pos) {
            return AutoCrystal.this.getInteractResult(pos);
        }

        @Override
        public boolean isDeadCrystal(int id) {
            return AutoCrystal.this.isDeadCrystal(id);
        }

        @Override
        public boolean isCrystalBlocked(int id) {
            return AutoCrystal.this.isCrystalBlocked(id);
        }

        @Override
        public boolean shouldOverrideMinDamage(LivingEntity target, float damage) {
            return AutoCrystal.this.shouldOverrideMinDamage(target, damage);
        }

        @Override
        public boolean isSafe(float selfDamage) {
            return AutoCrystal.this.isSafe(selfDamage);
        }

        @Override
        public float minDamage() {
            return minDamage.get();
        }

        @Override
        public float faceplaceHealth() {
            return faceplaceHealth.get();
        }

        @Override
        public float maxSelfDamage() {
            return maxSelfDamage.get();
        }

        @Override
        public float breakRange() {
            return effBreakRange();
        }

        @Override
        public float breakWallRange() {
            return effBreakWallRange();
        }

        @Override
        public boolean strictInteractions() {
            return isStrictMode();
        }

        @Override
        public int predictTicks() {
            return predictTicks.get();
        }

        @Override
        public int selfPredictTicks() {
            return selfPredictTicks.get();
        }

        @Override
        public boolean ignoreTerrain() {
            return ignoreTerrain.get();
        }
    }

    private enum RenderMode {
        FADE,
        SLIDE,
        DEFAULT
    }

}
