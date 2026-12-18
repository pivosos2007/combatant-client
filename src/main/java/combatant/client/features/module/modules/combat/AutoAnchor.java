/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.CommonSetting;

import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.util.target.hud.TargetHudStatus;

import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.config.values.*;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.modules.combat.autoanchor.*;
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
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.combat.CombatRotationModeUtil;
import combatant.client.util.combat.CombatEntityQuery;
import combatant.client.util.combat.ExplosionDamageRules;
import combatant.client.util.combat.ExplosionRenderUtil;
import combatant.client.util.combat.RubberHandUseUtil;
import combatant.client.util.item.FoodUtil;
import combatant.client.util.entity.simulation.PositionExtrapolation;
import combatant.client.util.player.inventory.InventorySearchScope;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventorySwapVisibility;
import combatant.client.util.player.simulation.PlayerSimulationCache;
import combatant.client.util.target.TargetManager;
import combatant.client.util.target.TargetingUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
@ModuleInfo(
        id = "autoanchor",
        displayName = "AutoAnchor",
        aliases = {"AnchorAura", "Anchor"},
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.ATTACK,
        description = "module.autoanchor.description")
public class AutoAnchor extends Module implements WorldRenderContributions.PostEffectOverlay {
    private static final int ROTATION_PRIORITY = 34;
    private static final long DAMAGE_RESET_MS = 1000L;
    private static final long PENDING_ANCHOR_PLACE_CONFIRM_TIMEOUT_MS = 2500L;
    private static final long PENDING_ANCHOR_ACTION_CONFIRM_TIMEOUT_MS = 750L;
    private static final double TEXT_Y_OFFSET = 0.10;
    private static final double TEXT_WORLD_SCALE = 0.025;
    private static final double TEXT_SCALE = 1.0;
    private static final double TEXT_GAP_SCALE = 1.0;
    private final Minecraft mc = Minecraft.getInstance();

    @CommonSetting("place") private final BooleanValue placeEnabled = bool("autoanchorPlace", true);
    @CommonSetting("explode") private final BooleanValue explodeEnabled = bool("autoanchorExplode", true);
    @CommonSetting("timing") private final EnumValue<Timing> timing = enumSetting("autoanchorTiming", "timing", Timing.NORMAL);
    @CommonSetting("calc_delay") private final NumberValue<Integer> calcDelay = num("autoanchorCalcDelay", "calc_delay", 100, 0, 500);
    @CommonSetting({"placement.delay", "place_delay"}) private final NumberValue<Integer> placeDelay = num("autoanchorPlaceDelay", "place_delay", 0, 0, 1000);
    @CommonSetting("low_place_delay") private final NumberValue<Integer> lowPlaceDelay = num("autoanchorLowPlaceDelay", "low_place_delay", 550, 0, 1000);
    @CommonSetting({"placement.break_delay", "break_delay", "explode_delay"}) private final NumberValue<Integer> explodeDelay = num("autoanchorExplodeDelay", "explode_delay", 0, 0, 1000);
    @CommonSetting("low_explode_delay") private final NumberValue<Integer> lowExplodeDelay = num("autoanchorLowExplodeDelay", "low_explode_delay", 550, 0, 1000);
    @CommonSetting({"placement.range", "place_range"}) private final NumberValue<Float> placeRange = num("autoanchorPlaceRange", "place_range", 5.0f, 1.0f, 6.0f);
    @CommonSetting({"placement.wall_range", "wall_range"}) private final NumberValue<Float> wallRange = num("autoanchorWallRange", "wall_range", 3.5f, 0.0f, 6.0f);
    @CommonSetting({"placement.mode", "placement_mode"}) private final EnumValue<AutoAnchorPlacementMode> placementMode = enumSetting("autoanchorPlacementMode", "placement_mode", AutoAnchorPlacementMode.DEFAULT, AutoAnchorPlacementMode.values());
    @CommonSetting("air_place") private final BooleanValue airPlace = bool("autoanchorAirPlace", "air_place", false);
    @CommonSetting({"combat.range", "target_range", "range"}) private final NumberValue<Float> targetRange = num("autoanchorTargetRange", "target_range", 10.0f, 1.0f, 15.0f);
    private final TargetFilterValue targetToggles =
            targetFilters("autoanchorTargets", "targets", false);
    @CommonSetting("combat.priority") private final EnumValue<TargetingUtil.TargetPriority> priority = enumSetting("autoanchorPriority", "priority", TargetingUtil.TargetPriority.DISTANCE, TargetingUtil.TargetPriority.values());
    @CommonSetting("min_damage") private final NumberValue<Float> minDamage = num("autoanchorMinDamage", "min_damage", 6.0f, 0.0f, 36.0f);
    @CommonSetting("faceplace_health") private final NumberValue<Float> faceplaceHealth = num("autoanchorFaceplaceHealth", "faceplace_health", 5.0f, 0.0f, 36.0f);
    @CommonSetting("max_self_damage") private final NumberValue<Float> maxSelfDamage = num("autoanchorMaxSelfDamage", "max_self_damage", 10.0f, 0.0f, 36.0f);
    @CommonSetting({"placement.prediction", "predict_ticks"}) private final NumberValue<Integer> predictTicks = num("autoanchorPredictTicks", "predict_ticks", 3, 0, 20);
    @CommonSetting("self_predict_ticks") private final NumberValue<Integer> selfPredictTicks = num("autoanchorSelfPredictTicks", "self_predict_ticks", 3, 0, 20);
    @CommonSetting("unsafe_dimension_only") private final BooleanValue unsafeDimensionOnly = bool("autoanchorUnsafeDimensionOnly", "unsafe_dimension_only", true);
    @CommonSetting("pause_mining") private final BooleanValue pauseMining = bool("autoanchorPauseMining", "pause_mining", true);
    @CommonSetting("pause_eating") private final BooleanValue pauseEating = bool("autoanchorPauseEating", "pause_eating", true);
    @CommonSetting({"player.health_threshold", "pause_health", "health_threshold"}) private final NumberValue<Float> pauseHealth = num("autoanchorPauseHealth", "pause_health", 8.0f, 0.0f, 20.0f);
    @CommonSetting({"inventory.search_scope", "swap_scope"}) private final EnumValue<InventorySearchScope> swapScope = enumSetting("autoanchorSwapScope", "swap_scope", InventorySearchScope.FULL, InventorySearchScope.values());
    @CommonSetting({"inventory.swap_visibility", "swap_visibility"}) private final EnumValue<InventorySwapVisibility> swapVisibility = enumSetting("autoanchorSwapVisibility", "swap_visibility", InventorySwapVisibility.SILENT, InventorySwapVisibility.values());
    @CommonSetting({"inventory.restore_item", "restore_item"}) private final BooleanValue restoreItem = bool("autoanchorRestoreItem", "restore_item", true);
    @CommonSetting("combat.attack_mode") private final ModeValue attackMode = modeSetting("autoanchorAttackMode", "attack_mode", CombatRotationModeUtil.MODE_ROTATIONS, CombatRotationModeUtil.MODE_ROTATIONS, CombatRotationModeUtil.MODE_NO_ROTATIONS);

    @CommonSetting({"placement.movement_correction", "rotation.movement_correction", "movement_correction"}) private final EnumValue<MovementCorrection> movementCorrection = visibleWhen(enumSetting("autoanchorMovementCorrection", "movement_correction", MovementCorrection.SILENT, MovementCorrection.values()), this::usesRotationSettings);
    @CommonSetting("rotation.rotation_reset_ticks") private final NumberValue<Integer> rotationResetTicks = visibleWhen(num("autoanchorRotationResetTicks", "rotation_reset_ticks", 1, 1, 20), this::usesRotationSettings);
    @CommonSetting("rotation.rotation_reset_threshold") private final NumberValue<Float> rotationResetThreshold = visibleWhen(num("autoanchorRotationResetThreshold", "rotation_reset_threshold", 2.0f, 0.1f, 15.0f), this::usesRotationSettings);
    @CommonSetting({"placement.render", "render"}) private final BooleanValue renderEnabled = bool("autoanchorRender", "render", true);
    @CommonSetting({"placement.render_mode", "render_mode"}) private final EnumValue<RenderMode> renderMode = enumSetting("autoanchorRenderMode", "render_mode", RenderMode.FADE, RenderMode.values());
    @CommonSetting("render_self_damage") private final BooleanValue renderSelfDamage = bool("autoanchorRenderSelfDamage", true);
    @CommonSetting("render_damage") private final BooleanValue drawDamage = bool("autoanchorRenderDamage", true);
    @CommonSetting("fill_color") private final RGBAColorValue fillColor = color("autoanchorFillColor", "#5A285AFF");
    @CommonSetting("line_color") private final RGBAColorValue lineColor = color("autoanchorLineColor", "#FFAA55FF");
    @CommonSetting("line_width") private final NumberValue<Float> lineWidth = num("autoanchorLineWidth", 2.0f, 1.0f, 6.0f);
    @CommonSetting("text_color") private final RGBAColorValue textColor = color("autoanchorTextColor", "#FFFFFFFF");
    @CommonSetting("billboard_size") private final NumberValue<Float> billboardSize = visibleWhen(num("autoanchorBillboardSize", "billboard_size", 0.72f, 0.35f, 1.50f),
            drawDamage::get);
    @CommonSetting("billboard_dynamic_scale") private final BooleanValue billboardDynamicScale = visibleWhen(bool("autoanchorBillboardDynamicScale", "billboard_dynamic_scale", true),
            drawDamage::get);
    @CommonSetting("billboard_dynamic_scale_coefficient") private final NumberValue<Float> billboardDynamicScaleCoefficient = visibleWhen(num("autoanchorBillboardDynamicScaleCoefficient", "billboard_dynamic_scale_coefficient", 0.25f, 0.0f, 1.0f),
            () -> drawDamage.get() && billboardDynamicScale.get());
    @CommonSetting("slide_delay") private final NumberValue<Integer> slideDelay = visibleWhen(num("autoanchorSlideDelay", 200, 1, 1000),
            () -> renderMode.get() == RenderMode.SLIDE);
    @CommonSetting("fade_time") private final NumberValue<Integer> fadeTime = visibleWhen(num("autoanchorFadeTime", 500, 100, 2000),
            () -> renderMode.get() == RenderMode.FADE);

    private final AutoAnchorPlanner planner = new AutoAnchorPlanner();
    private final AutoAnchorPlanner.Context plannerContext = new PlannerContext();
    private final Map<BlockPos, Long> renderPositions = new ConcurrentHashMap<>();

    private LivingEntity target;
    private AutoAnchorData bestPlace;
    private AutoAnchorData bestExplode;
    private BlockPos renderPos;
    private BlockPos prevRenderPos;
    private BlockPos bestPosition;
    private int renderTick;
    private int renderStartTick;
    private long lastPlaceMs;
    private long lastExplodeMs;
    private long lastDamageUpdateMs;
    private long lastCalcMs;
    private BlockPos pendingAnchorPos;
    /** Owner-thread identity of the world and player that own the current combat cycle. */
    private LocalPlayer cyclePlayer;
    private ClientLevel cycleLevel;
    /** Invalidates callbacks on cancellation or replacement, including reuse of the same block and phase. */
    private long pendingAnchorRevision;
    private boolean interactionInProgress;
    private PendingAnchorPhase pendingAnchorPhase;
    private long pendingAnchorActionMs;
    private int lastInteractionTick = Integer.MIN_VALUE;
    private float renderDamage;
    private float renderSelfDamageValue;
    private boolean lowDamageMode;
    private int lastScanned;
    private int lastCandidates;
    private int lastSafeCandidates;
    private int lastSelfDamageRejects;

    @Override
    public void onEnable() {
        resetState();
    }

    @Override
    public void onDisable() {
        resetState();
        RotationManager.INSTANCE.clear(this);
        InventorySwap.INSTANCE.releaseHotbar(this);
        TargetManager.clear(this);
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        renderTick++;
        purgeExpiredRenderPositions();
        if (System.currentTimeMillis() - lastDamageUpdateMs > DAMAGE_RESET_MS && renderPositions.isEmpty()) {
            renderDamage = 0.0f;
            renderSelfDamageValue = 0.0f;
        }
    }

    @EventHandler(priority = 24)
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (event.getType() != RotationUpdateEvent.Type.PRE) {
            return;
        }
        if (!isEnabled() || !mc.isSameThread()) return;
        bindCombatContext();
        // Lease expiry may send the slot restore, which must precede this tick's movement packet.
        InventorySwap.INSTANCE.tick();

        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            clearCombatState();
            TargetManager.clear(this);
            return;
        }

        LivingEntity selected = findCombatTarget();
        if (selected != target) {
            clearPendingAnchor();
            RotationManager.INSTANCE.clear(this);
            bestPlace = null;
            bestExplode = null;
            lastCalcMs = 0L;
        }
        target = selected;
        TargetManager.publish(this, target, TargetManager.Source.MODULE, 750);
        updateCandidates();

        if (timing.get() == Timing.NORMAL || timing.get() == Timing.SEQUENTIAL) {
            runCombatCycle();
        }
    }

    /** Clears reservations before Minecraft replaces the world, even without an intervening null level. */
    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        resetState();
        RotationManager.INSTANCE.clear(this);
        InventorySwap.INSTANCE.releaseHotbar(this);
        TargetManager.clear(this);
    }

    /** Rebinds local state when the player is replaced within the same level (for example on respawn). */
    private void bindCombatContext() {
        if (cyclePlayer == mc.player && cycleLevel == mc.level) return;
        resetState();
        cyclePlayer = mc.player;
        cycleLevel = mc.level;
        RotationManager.INSTANCE.clear(this);
        InventorySwap.INSTANCE.releaseHotbar(this);
        TargetManager.clear(this);
    }
    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || mc.player == null || mc.level == null) return;
        if (renderEnabled.get()) {
            renderPlacement(renderer, tickDelta);
        }
    }

    private void updateCandidates() {
        if (target == null || shouldPause()) {
            bestPlace = null;
            bestExplode = null;
            lastCalcMs = 0L;
            return;
        }

        long now = System.currentTimeMillis();
        long delay = Math.max(0, calcDelay.get());
        if (delay > 0L && now - lastCalcMs < delay) {
            return;
        }
        lastCalcMs = now;

        AutoAnchorPlanner.ScanResult result = planner.scan(
                plannerContext,
                target,
                resolvePredictedPosition(target, predictTicks.get()),
                Mth.ceil(effPlaceRange())
        );
        bestPlace = result.bestPlace();
        bestExplode = result.bestExplode();
        lastScanned = result.scanned();
        lastCandidates = result.candidates();
        lastSafeCandidates = result.safeCandidates();
        lastSelfDamageRejects = result.selfDamageRejects();

        AutoAnchorData renderData = bestExplode != null ? bestExplode : bestPlace;
        if (renderData != null) {
            setRenderCandidate(renderData);
            lowDamageMode = !ExplosionDamageRules.shouldOverrideMinDamage(target, renderData.damage(), faceplaceHealth.get())
                    && renderData.damage() < minDamage.get();
        } else if (renderPositions.isEmpty()) {
            bestPosition = null;
        }
    }

    private void runCombatCycle() {
        if (!isEnabled() || !mc.isSameThread()) return;
        if (target == null || !target.isAlive() || target.level() != mc.level || shouldPause()) {
            clearPendingAnchor();
            RotationManager.INSTANCE.clear(this);
            return;
        }

        if (continuePendingAnchorCycle()) {
            return;
        }

        if (explodeEnabled.get() && bestExplode != null && hasExplodeDelayElapsed()) {
            beginPendingAnchor(bestExplode, bestExplode.charges() > 0
                    ? PendingAnchorPhase.DETONATING
                    : PendingAnchorPhase.CHARGING);
            continuePendingAnchorCycle();
            return;
        }

        if (placeEnabled.get() && bestPlace != null && hasPlaceDelayElapsed()) {
            beginPendingAnchor(bestPlace, PendingAnchorPhase.PLACING);
            continuePendingAnchorCycle();
            return;
        }

        RotationManager.INSTANCE.clear(this);
    }

    /**
     * Submits one action for the current reservation. The callback is valid only for
     * the captured player, level, target, phase and revision; replacing the action
     * invalidates the previous callback even if its position and phase are unchanged.
     * Combat mutations are confined to the client thread.
     */
    private void executeWithRotation(AutoAnchorData data, Runnable action) {
        if (data == null || action == null || mc.player == null) return;
        long revision = ++pendingAnchorRevision;
        PendingAnchorPhase phase = pendingAnchorPhase;
        LivingEntity expectedTarget = target;
        Runnable guarded = () -> {
            if (!mc.isSameThread() || interactionInProgress || target != expectedTarget
                    || !matchesPendingAction(revision, data.pos(), phase) || shouldPause()) return;
            if (phase == PendingAnchorPhase.PLACING ? !placeEnabled.get() : !explodeEnabled.get()) return;
            interactionInProgress = true;
            try {
                action.run();
            } finally {
                interactionInProgress = false;
            }
        };
        if (!usesRotationSettings()) {
            RotationManager.INSTANCE.clear(this);
            guarded.run();
            return;
        }

        RotationTarget rotationTarget = new RotationTarget(
                Rotation.lookingAt(data.hitResult().getLocation(), mc.player.getEyePosition()).normalize(),
                target,
                List.of(),
                rotationResetTicks.get(),
                rotationResetThreshold.get(),
                true,
                movementCorrection.get(),
                new RestrictedSingleUseAction(guarded)
        );
        RotationManager.INSTANCE.setRotationTarget(rotationTarget, ROTATION_PRIORITY, this);
    }

    /** Tests reservation identity without treating a render or damage snapshot as authority. */
    private boolean matchesPendingAction(long revision, BlockPos pos, PendingAnchorPhase phase) {
        return isEnabled() && cyclePlayer != null && cyclePlayer == mc.player
                && cycleLevel != null && cycleLevel == mc.level && target != null
                && target.isAlive() && target.level() == cycleLevel
                && revision == pendingAnchorRevision && phase != null && pendingAnchorPhase == phase
                && pos != null && pos.equals(pendingAnchorPos);
    }

    private void placeReservedAnchor(AutoAnchorData data) {
        if (data == null || data.pos() == null || data.existingAnchor() || !hasPlaceDelayElapsed() || shouldPause()) {
            return;
        }
        if (!data.pos().equals(pendingAnchorPos) || pendingAnchorPhase != PendingAnchorPhase.PLACING) {
            return;
        }
        if (target == null) {
            clearPendingAnchor();
            return;
        }

        AutoAnchorData refreshed = planner.evaluate(plannerContext, data.pos(), target);
        if (refreshed == null) {
            clearPendingAnchor();
            return;
        }
        if (refreshed.existingAnchor()) {
            pendingAnchorPhase = refreshed.charges() > 0 ? PendingAnchorPhase.DETONATING : PendingAnchorPhase.CHARGING;
            pendingAnchorActionMs = 0L;
            return;
        }

        if (!canInteractThisTick(refreshed.hitResult())) return;
        long revision = pendingAnchorRevision;
        boolean placed = AutoAnchorActionUtil.placeAnchor(
                mc,
                this,
                refreshed.hitResult(),
                swapScope.get(),
                swapVisibility.get(),
                restoreItem.get()
        );
        if (!placed || !matchesPendingAction(revision, data.pos(), PendingAnchorPhase.PLACING)) return;
        lastInteractionTick = mc.player.tickCount;

        long now = System.currentTimeMillis();
        lastPlaceMs = now;
        pendingAnchorActionMs = now;
        pendingAnchorPhase = PendingAnchorPhase.WAITING_FOR_ANCHOR;
        markPlaced(refreshed);
    }

    /**
     * Advances a reserved cell using observed block state. Waiting phases are local
     * observations with retry deadlines, not authoritative server acknowledgements.
     * @return true while the reservation owns this combat cycle
     */
    private boolean continuePendingAnchorCycle() {
        if (pendingAnchorPos == null || pendingAnchorPhase == null) {
            return false;
        }
        if (mc.player == null || mc.level == null) {
            clearPendingAnchor();
            return false;
        }
        if (shouldPause()) {
            RotationManager.INSTANCE.clear(this);
            return true;
        }

        long now = System.currentTimeMillis();
        BlockState state = mc.level.getBlockState(pendingAnchorPos);
        boolean anchorPresent = state.is(Blocks.RESPAWN_ANCHOR);
        int charges = anchorPresent ? getAnchorCharges(state) : 0;

        if (anchorPresent && (pendingAnchorPhase == PendingAnchorPhase.PLACING
                || pendingAnchorPhase == PendingAnchorPhase.WAITING_FOR_ANCHOR)) {
            pendingAnchorPhase = charges > 0 ? PendingAnchorPhase.DETONATING : PendingAnchorPhase.CHARGING;
            pendingAnchorActionMs = 0L;
        }

        if (!anchorPresent && (pendingAnchorPhase == PendingAnchorPhase.CHARGING
                || pendingAnchorPhase == PendingAnchorPhase.WAITING_FOR_CHARGE
                || pendingAnchorPhase == PendingAnchorPhase.DETONATING
                || pendingAnchorPhase == PendingAnchorPhase.WAITING_FOR_DETONATION)) {
            clearPendingAnchor();
            return false;
        }

        boolean placing = pendingAnchorPhase == PendingAnchorPhase.PLACING
                || pendingAnchorPhase == PendingAnchorPhase.WAITING_FOR_ANCHOR;
        if (placing ? !placeEnabled.get() : !explodeEnabled.get()) {
            clearPendingAnchor();
            RotationManager.INSTANCE.clear(this);
            return false;
        }

        switch (pendingAnchorPhase) {
            case PLACING -> {
                AutoAnchorData data = resolvePendingPlaceData();
                if (data == null) {
                    clearPendingAnchor();
                    return false;
                }
                if (hasPlaceDelayElapsed()) {
                    executeWithRotation(data, () -> placeReservedAnchor(data));
                } else {
                    RotationManager.INSTANCE.clear(this);
                }
                return true;
            }
            case WAITING_FOR_ANCHOR -> {
                if (anchorPresent) {
                    pendingAnchorPhase = charges > 0 ? PendingAnchorPhase.DETONATING : PendingAnchorPhase.CHARGING;
                    pendingAnchorActionMs = 0L;
                    return continuePendingAnchorCycle();
                }
                if (now - pendingAnchorActionMs >= PENDING_ANCHOR_PLACE_CONFIRM_TIMEOUT_MS) {
                    clearPendingAnchor();
                    return false;
                }
                RotationManager.INSTANCE.clear(this);
                return true;
            }
            case CHARGING -> {
                if (!anchorPresent) {
                    clearPendingAnchor();
                    return false;
                }
                AutoAnchorData data = resolvePendingAnchorData(pendingAnchorPos);
                if (data == null) {
                    clearPendingAnchor();
                    RotationManager.INSTANCE.clear(this);
                    return false;
                }
                if (data.charges() > 0) {
                    pendingAnchorPhase = PendingAnchorPhase.DETONATING;
                    pendingAnchorActionMs = 0L;
                    return continuePendingAnchorCycle();
                }
                if (hasExplodeDelayElapsed()) {
                    executeWithRotation(data, () -> chargeReservedAnchor(data));
                } else {
                    RotationManager.INSTANCE.clear(this);
                }
                return true;
            }
            case WAITING_FOR_CHARGE -> {
                if (!anchorPresent) {
                    clearPendingAnchor();
                    return false;
                }
                if (charges > 0) {
                    pendingAnchorPhase = PendingAnchorPhase.DETONATING;
                    pendingAnchorActionMs = 0L;
                    return continuePendingAnchorCycle();
                }
                if (now - pendingAnchorActionMs >= PENDING_ANCHOR_ACTION_CONFIRM_TIMEOUT_MS) {
                    pendingAnchorPhase = PendingAnchorPhase.CHARGING;
                    pendingAnchorActionMs = 0L;
                    return continuePendingAnchorCycle();
                }
                RotationManager.INSTANCE.clear(this);
                return true;
            }
            case DETONATING -> {
                if (!anchorPresent) {
                    clearPendingAnchor();
                    return false;
                }
                AutoAnchorData data = resolvePendingAnchorData(pendingAnchorPos);
                if (data == null) {
                    clearPendingAnchor();
                    RotationManager.INSTANCE.clear(this);
                    return false;
                }
                if (data.charges() <= 0) {
                    pendingAnchorPhase = PendingAnchorPhase.CHARGING;
                    pendingAnchorActionMs = 0L;
                    return continuePendingAnchorCycle();
                }
                if (explodeEnabled.get() && hasExplodeDelayElapsed()) {
                    executeWithRotation(data, () -> detonateReservedAnchor(data));
                } else {
                    RotationManager.INSTANCE.clear(this);
                }
                return true;
            }
            case WAITING_FOR_DETONATION -> {
                if (!anchorPresent) {
                    clearPendingAnchor();
                    return false;
                }
                if (now - pendingAnchorActionMs >= PENDING_ANCHOR_ACTION_CONFIRM_TIMEOUT_MS) {
                    pendingAnchorPhase = PendingAnchorPhase.DETONATING;
                    pendingAnchorActionMs = 0L;
                    return continuePendingAnchorCycle();
                }
                RotationManager.INSTANCE.clear(this);
                return true;
            }
        }
        return true;
    }

    /** Returns a fresh evaluation only; a rejected position cannot reuse cached damage or hit data. */
    private AutoAnchorData resolvePendingPlaceData() {
        if (pendingAnchorPos == null || target == null) return null;
        return planner.evaluate(plannerContext, pendingAnchorPos, target);
    }

    /** Returns a currently safe existing anchor or null; no fallback to previously accepted damage. */
    private AutoAnchorData resolvePendingAnchorData(BlockPos pos) {
        if (pos == null || target == null || mc.player == null || mc.level == null) return null;
        AutoAnchorData evaluated = planner.evaluate(plannerContext, pos, target);
        return evaluated != null && evaluated.existingAnchor() ? evaluated : null;
    }

    private void chargeReservedAnchor(AutoAnchorData data) {
        if (data == null || data.pos() == null || !hasExplodeDelayElapsed() || shouldPause()) return;
        if (!data.pos().equals(pendingAnchorPos) || pendingAnchorPhase != PendingAnchorPhase.CHARGING) return;

        AutoAnchorData refreshed = resolvePendingAnchorData(data.pos());
        if (refreshed == null || refreshed.charges() != 0) return;
        BlockHitResult anchorHit = refreshed.hitResult();
        if (!canInteractThisTick(anchorHit)) return;
        long revision = pendingAnchorRevision;
        boolean charged = AutoAnchorActionUtil.chargeAnchor(
                mc,
                anchorHit,
                swapScope.get(),
                swapVisibility.get(),
                restoreItem.get()
        );
        if (!charged || !matchesPendingAction(revision, data.pos(), PendingAnchorPhase.CHARGING)) return;
        lastInteractionTick = mc.player.tickCount;

        long now = System.currentTimeMillis();
        lastExplodeMs = now;
        pendingAnchorActionMs = now;
        pendingAnchorPhase = PendingAnchorPhase.WAITING_FOR_CHARGE;
        markPlaced(refreshed);
    }

    private void detonateReservedAnchor(AutoAnchorData data) {
        if (data == null || !hasExplodeDelayElapsed() || shouldPause()) return;
        if (!data.pos().equals(pendingAnchorPos) || pendingAnchorPhase != PendingAnchorPhase.DETONATING) return;

        AutoAnchorData refreshed = resolvePendingAnchorData(data.pos());
        if (refreshed == null || refreshed.charges() <= 0) return;
        BlockHitResult anchorHit = refreshed.hitResult();
        if (!canInteractThisTick(anchorHit)) return;
        long revision = pendingAnchorRevision;
        boolean detonated = AutoAnchorActionUtil.detonateAnchor(
                mc,
                anchorHit,
                swapScope.get(),
                swapVisibility.get(),
                restoreItem.get()
        );
        if (!detonated || !matchesPendingAction(revision, data.pos(), PendingAnchorPhase.DETONATING)) return;
        lastInteractionTick = mc.player.tickCount;

        long now = System.currentTimeMillis();
        lastExplodeMs = now;
        pendingAnchorActionMs = now;
        pendingAnchorPhase = PendingAnchorPhase.WAITING_FOR_DETONATION;
        markPlaced(refreshed);
    }

    private void beginPendingAnchor(AutoAnchorData data, PendingAnchorPhase phase) {
        if (data == null || data.pos() == null || phase == null) return;
        if (pendingAnchorPos != null && !pendingAnchorPos.equals(data.pos())) {
            return;
        }
        if (pendingAnchorPos == null) {
            pendingAnchorActionMs = 0L;
        }
        ++pendingAnchorRevision;
        pendingAnchorPos = data.pos().immutable();
        pendingAnchorPhase = phase;
    }


    private int getAnchorCharges(BlockState state) {
        if (state == null || !state.hasProperty(RespawnAnchorBlock.CHARGE)) {
            return 0;
        }
        return state.getValue(RespawnAnchorBlock.CHARGE);
    }

    private void clearPendingAnchor() {
        ++pendingAnchorRevision;
        pendingAnchorPos = null;
        pendingAnchorPhase = null;
        pendingAnchorActionMs = 0L;
    }

    private boolean shouldPause() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return true;
        if (unsafeDimensionOnly.get() && mc.level.dimension() == Level.NETHER) return true;
        if (pauseMining.get() && mc.gameMode.isDestroying()) return true;
        if (mc.player.isUsingItem() && !RubberHandUseUtil.canBypassCurrentUse(mc)) return true;
        return mc.player.getHealth() + mc.player.getAbsorptionAmount() < pauseHealth.get();
    }

    private boolean hasPlaceDelayElapsed() {
        return System.currentTimeMillis() - lastPlaceMs >= Math.max(0, lowDamageMode ? lowPlaceDelay.get() : placeDelay.get());
    }

    private boolean hasExplodeDelayElapsed() {
        return System.currentTimeMillis() - lastExplodeMs >= Math.max(0, lowDamageMode ? lowExplodeDelay.get() : explodeDelay.get());
    }

    private long getPlaceDelayRemainingMs() {
        return Math.max(0L, Math.max(0, lowDamageMode ? lowPlaceDelay.get() : placeDelay.get()) - (System.currentTimeMillis() - lastPlaceMs));
    }

    private long getExplodeDelayRemainingMs() {
        return Math.max(0L, Math.max(0, lowDamageMode ? lowExplodeDelay.get() : explodeDelay.get()) - (System.currentTimeMillis() - lastExplodeMs));
    }

    private void setRenderCandidate(AutoAnchorData data) {
        bestPosition = data.pos();
        renderDamage = Math.max(0.0f, data.damage());
        renderSelfDamageValue = Math.max(0.0f, data.selfDamage());
        lastDamageUpdateMs = System.currentTimeMillis();
    }

    private void markPlaced(AutoAnchorData data) {
        if (data == null || data.pos() == null) return;
        BlockPos pos = data.pos();
        if (!pos.equals(renderPos)) {
            renderStartTick = renderTick;
            prevRenderPos = renderPos;
            renderPos = pos;
        }
        setRenderCandidate(data);
        renderPositions.put(pos, System.currentTimeMillis());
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
        if (activePos == null) return;

        if (renderMode.get() == RenderMode.SLIDE) {
            BlockPos slideTo = renderPositions.isEmpty() ? bestPosition : renderPos;
            BlockPos from = prevRenderPos != null ? prevRenderPos : slideTo;
            renderBox(renderer, ExplosionRenderUtil.lerpBox(new AABB(from), new AABB(slideTo), getSlideProgress(tickDelta)), 1.0f);
        } else {
            renderBox(renderer, new AABB(activePos), 1.0f);
        }
    }

    private float getSlideProgress(float tickDelta) {
        float clampedTickDelta = Mth.clamp(tickDelta, 0.0f, 1.0f);
        float durationTicks = Math.max(1.0f, slideDelay.get() / 50.0f);
        return Mth.clamp((renderTick - renderStartTick + clampedTickDelta) / durationTicks, 0.0f, 1.0f);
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

        if (!renderSelfDamage.get() || renderSelfDamageValue <= 0.0f) {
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

    @TargetHudStatus
    public String getTargetHudStatus(LivingEntity hudTarget) {
        if (!isEnabled() || hudTarget == null || target == null || hudTarget != target) return null;
        if (mc.player == null || mc.level == null) return "Idle";
        if (shouldPause()) return "Paused";
        if (!AutoAnchorActionUtil.hasAnchor(mc, swapScope.get())) return "No anchors";
        if (!AutoAnchorActionUtil.hasGlowstone(mc, swapScope.get())) return "No glowstone";

        if (explodeEnabled.get() && bestExplode != null) {
            long wait = getExplodeDelayRemainingMs();
            if (wait > 0L) return "Explode in " + wait + "ms";
            return usesRotationSettings() ? "Rotate -> anchor" : "Exploding";
        }
        if (placeEnabled.get() && bestPlace != null) {
            long wait = getPlaceDelayRemainingMs();
            if (wait > 0L) return "Anchor in " + wait + "ms";
            return usesRotationSettings() ? "Rotate -> anchor" : "Placing anchor";
        }
        if (lastSelfDamageRejects > 0 || (lastCandidates > 0 && lastSafeCandidates <= 0)) return "Self dmg";
        if (lastScanned <= 0) return "No scan";
        return "No anchor";
    }

    private LivingEntity findCombatTarget() {
        if (mc.player == null || mc.level == null) return null;
        TargetingUtil.TargetingSettings settings = new TargetingUtil.TargetingSettings(
                targetRange.get(),
                180.0f,
                targetToggles,
                priority.get()
        );
        return TargetingUtil.findBestTarget(mc, settings);
    }

    private Vec3 resolvePredictedPosition(LivingEntity entity, int ticks) {
        if (entity == null || ticks <= 0) {
            return entity != null ? entity.position() : Vec3.ZERO;
        }
        if (entity instanceof Player player) {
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

    private boolean shouldOverrideMaxSelfDamage(float damage, float selfDamage) {
        return ExplosionDamageRules.shouldOverrideMaxSelfDamage(
                mc.player,
                target,
                damage,
                selfDamage,
                maxSelfDamage.get()
        );
    }

    private boolean isSafe(float damage, float selfDamage, boolean overrideDamage) {
        return ExplosionDamageRules.isSafe(mc.player, selfDamage, overrideDamage);
    }

    private BlockHitResult getInteractResult(BlockPos pos, boolean existingAnchor) {
        return AutoAnchorInteractionUtil.getInteractResult(
                mc.level,
                mc.player,
                pos,
                existingAnchor,
                effAirPlace(),
                placementMode.get(),
                effPlaceRange(),
                effWallRange()
        );
    }


    /** The place range, capped slightly inside the block interaction range the server measures clicks against. */
    private float effPlaceRange() {
        if (mc.player == null) return placeRange.get();
        float cap = Math.max(1.0f, (float) (mc.player.blockInteractionRange() - 0.15));
        return Math.min(placeRange.get(), cap);
    }

    private float effWallRange() {
        return Math.min(wallRange.get(), effPlaceRange());
    }

    private boolean effAirPlace() {
        return airPlace.get();
    }

    private boolean effUsesRotations() {
        return CombatRotationModeUtil.usesRotations(attackMode);
    }

    private boolean usesRotationSettings() {
        return effUsesRotations();
    }
    /**
     * One block interaction per tick, and only while the rotation the server has received hits the clicked block
     * (Grim RotationPlace/MultiPlace) from the side of the clicked face (Grim PositionPlace).
     */
    private boolean canInteractThisTick(BlockHitResult hit) {
        if (mc.player == null || hit == null) return false;
        if (mc.player.tickCount < lastInteractionTick) {
            lastInteractionTick = Integer.MIN_VALUE;
        }
        if (lastInteractionTick == mc.player.tickCount) return false;
        if (!BlockInteractionPipeline.serverLookMeetsCube(mc.player, hit.getBlockPos(), effPlaceRange())) return false;
        return FaceVisibility.isVisible(mc.player, hit.getBlockPos(), hit.getDirection());
    }

    private String buildDamageText() {
        String main = ExplosionRenderUtil.formatDamage(renderDamage);
        if (main.isEmpty()) return "";
        if (!renderSelfDamage.get() || renderSelfDamageValue <= 0.0f) return main;
        return main + " / " + ExplosionRenderUtil.formatDamage(renderSelfDamageValue);
    }

    private void clearCombatState() {
        target = null;
        bestPlace = null;
        bestExplode = null;
        bestPosition = null;
        clearPendingAnchor();
        lastInteractionTick = Integer.MIN_VALUE;
        RotationManager.INSTANCE.clear(this);
        InventorySwap.INSTANCE.releaseHotbar(this);
        lastScanned = 0;
        lastCandidates = 0;
        lastSafeCandidates = 0;
        lastSelfDamageRejects = 0;
    }

    private void resetState() {
        cyclePlayer = null;
        cycleLevel = null;
        target = null;
        bestPlace = null;
        bestExplode = null;
        renderPos = null;
        prevRenderPos = null;
        bestPosition = null;
        renderTick = 0;
        renderStartTick = 0;
        lastPlaceMs = 0L;
        lastExplodeMs = 0L;
        lastDamageUpdateMs = 0L;
        lastCalcMs = 0L;
        lastInteractionTick = Integer.MIN_VALUE;
        clearPendingAnchor();
        renderDamage = 0.0f;
        renderSelfDamageValue = 0.0f;
        lowDamageMode = false;
        renderPositions.clear();
        lastScanned = 0;
        lastCandidates = 0;
        lastSafeCandidates = 0;
        lastSelfDamageRejects = 0;
    }

    private final class PlannerContext implements AutoAnchorPlanner.Context {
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
            return AutoAnchor.this.resolvePredictedPosition(entity, ticks);
        }

        @Override
        public BlockHitResult getInteractResult(BlockPos pos, boolean existingAnchor) {
            return AutoAnchor.this.getInteractResult(pos, existingAnchor);
        }

        @Override
        public boolean isBlockedByEntity(BlockPos pos) {
            return CombatEntityQuery.isBlocked(mc.level, new AABB(pos));
        }

        @Override
        public boolean shouldOverrideMaxSelfDamage(float damage, float selfDamage) {
            return AutoAnchor.this.shouldOverrideMaxSelfDamage(damage, selfDamage);
        }

        @Override
        public boolean isSafe(float damage, float selfDamage, boolean overrideDamage) {
            return AutoAnchor.this.isSafe(damage, selfDamage, overrideDamage);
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
        public int predictTicks() {
            return predictTicks.get();
        }

        @Override
        public int selfPredictTicks() {
            return selfPredictTicks.get();
        }

        @Override
        public boolean allowAirPlace() {
            return effAirPlace();
        }

        @Override
        public float placeRange() {
            return effPlaceRange();
        }
    }

    private enum Timing {
        NORMAL,
        SEQUENTIAL
    }

    private enum PendingAnchorPhase {
        PLACING,
        WAITING_FOR_ANCHOR,
        CHARGING,
        WAITING_FOR_CHARGE,
        DETONATING,
        WAITING_FOR_DETONATION
    }

    private enum RenderMode {
        FADE,
        SLIDE,
        DEFAULT
    }
}
