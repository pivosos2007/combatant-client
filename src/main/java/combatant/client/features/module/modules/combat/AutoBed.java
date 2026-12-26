/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.SettingId;
import combatant.client.config.CommonSetting;
import combatant.client.config.model.Reason;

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
import combatant.client.features.module.modules.combat.autobed.*;
import combatant.client.features.module.modules.combat.autobed.AutoBedTiming.Phase;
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
import combatant.client.util.combat.CombatBlockUseUtil;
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
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import static combatant.client.features.module.modules.combat.autobed.AutoBedTiming.UNSET_MS;
import static combatant.client.features.module.modules.combat.autobed.AutoBedTiming.elapsedMs;
import static combatant.client.features.module.modules.combat.autobed.AutoBedTiming.nowMs;
import static combatant.client.features.module.modules.combat.autobed.AutoBedTiming.remainingMs;

@ModuleInfo(
        id = "autobed",
        displayName = "AutoBed",
        aliases = {"BedAura", "Bed"},
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.ATTACK,
        description = "module.autobed.description")
public class AutoBed extends Module implements WorldRenderContributions.PostEffectOverlay {
    private static final int ROTATION_PRIORITY = 33;
    private static final long DAMAGE_RESET_MS = 1000L;
    private static final double TEXT_Y_OFFSET = 0.10;
    private static final double TEXT_WORLD_SCALE = 0.025;
    private static final double TEXT_SCALE = 1.0;
    private static final double TEXT_GAP_SCALE = 1.0;

    @CommonSetting("strict_interactions") @SettingId private final BooleanValue strictInteractions = new BooleanValue("strict_interactions", true);
    private final Minecraft mc = Minecraft.getInstance();

    @CommonSetting("place") @SettingId("place") private final BooleanValue placeEnabled = new BooleanValue("autobedPlace", true);
    @CommonSetting("explode") @SettingId("explode") private final BooleanValue explodeEnabled = new BooleanValue("autobedExplode", true);
    @SettingId("instant_explode") private final BooleanValue instantExplode = new BooleanValue("autobedInstantExplode", true);
    @CommonSetting("timing") @SettingId("timing") private final EnumValue<Timing> timing = new EnumValue<>("autobedTiming", Timing.NORMAL, Timing.values());
    @CommonSetting("calc_delay") @SettingId("calc_delay") private final NumberValue<Integer> calcDelay = new NumberValue<Integer>("autobedCalcDelay", 100, 0, 500);
    @CommonSetting({"placement.delay", "place_delay"}) @SettingId("place_delay") private final NumberValue<Integer> placeDelay = new NumberValue<Integer>("autobedPlaceDelay", 0, 0, 1000);
    @CommonSetting("low_place_delay") @SettingId("low_place_delay") private final NumberValue<Integer> lowPlaceDelay = new NumberValue<Integer>("autobedLowPlaceDelay", 550, 0, 1000);
    @CommonSetting({"placement.break_delay", "break_delay", "explode_delay"}) @SettingId("explode_delay") private final NumberValue<Integer> explodeDelay = new NumberValue<Integer>("autobedExplodeDelay", 0, 0, 1000);
    @CommonSetting("low_explode_delay") @SettingId("low_explode_delay") private final NumberValue<Integer> lowExplodeDelay = new NumberValue<Integer>("autobedLowExplodeDelay", 550, 0, 1000);
    @CommonSetting({"placement.range", "place_range"}) @SettingId("place_range") private final NumberValue<Float> placeRange = new NumberValue<Float>("autobedPlaceRange", 5.0f, 1.0f, 6.0f);
    @CommonSetting({"placement.wall_range", "wall_range"}) @SettingId("wall_range") private final NumberValue<Float> wallRange = new NumberValue<Float>("autobedWallRange", 3.5f, 0.0f, 6.0f);
    @CommonSetting({"placement.mode", "placement_mode"}) @SettingId("placement_mode") private final EnumValue<AutoBedPlacementMode> placementMode = new EnumValue<>("autobedPlacementMode", AutoBedPlacementMode.DEFAULT, AutoBedPlacementMode.values());
    @CommonSetting({"combat.range", "target_range", "range"}) @SettingId("target_range") private final NumberValue<Float> targetRange = new NumberValue<Float>("autobedTargetRange", 10.0f, 1.0f, 15.0f);
    @CommonSetting("target") @SettingId("targets") private final TargetFilterValue targetToggles =
            new TargetFilterValue("autobedTargets", false);
    @CommonSetting("combat.priority") @SettingId("priority") private final EnumValue<TargetingUtil.TargetPriority> priority = new EnumValue<>("autobedPriority", TargetingUtil.TargetPriority.DISTANCE, TargetingUtil.TargetPriority.values());
    @CommonSetting("min_damage") @SettingId("min_damage") private final NumberValue<Float> minDamage = new NumberValue<Float>("autobedMinDamage", 6.0f, 0.0f, 36.0f);
    @CommonSetting("faceplace_health") @SettingId("faceplace_health") private final NumberValue<Float> faceplaceHealth = new NumberValue<Float>("autobedFaceplaceHealth", 5.0f, 0.0f, 36.0f);
    @CommonSetting("max_self_damage") @SettingId("max_self_damage") private final NumberValue<Float> maxSelfDamage = new NumberValue<Float>("autobedMaxSelfDamage", 10.0f, 0.0f, 36.0f);
    @CommonSetting({"placement.prediction", "predict_ticks"}) @SettingId("predict_ticks") private final NumberValue<Integer> predictTicks = new NumberValue<Integer>("autobedPredictTicks", 3, 0, 20);
    @CommonSetting("self_predict_ticks") @SettingId("self_predict_ticks") private final NumberValue<Integer> selfPredictTicks = new NumberValue<Integer>("autobedSelfPredictTicks", 3, 0, 20);
    @CommonSetting("pause_mining") @SettingId("pause_mining") private final BooleanValue pauseMining = new BooleanValue("autobedPauseMining", true);
    @CommonSetting("pause_eating") @SettingId("pause_eating") private final BooleanValue pauseEating = new BooleanValue("autobedPauseEating", true);
    @CommonSetting({"player.health_threshold", "pause_health", "health_threshold"}) @SettingId("pause_health") private final NumberValue<Float> pauseHealth = new NumberValue<Float>("autobedPauseHealth", 8.0f, 0.0f, 20.0f);
    @CommonSetting({"inventory.search_scope", "swap_scope"}) @SettingId("swap_scope") private final EnumValue<InventorySearchScope> swapScope = new EnumValue<>("autobedSwapScope", InventorySearchScope.FULL, InventorySearchScope.values());
    @CommonSetting({"inventory.swap_visibility", "swap_visibility"}) @SettingId("swap_visibility") private final EnumValue<InventorySwapVisibility> swapVisibility = new EnumValue<>("autobedSwapVisibility", InventorySwapVisibility.SILENT, InventorySwapVisibility.values());
    @CommonSetting({"inventory.restore_item", "restore_item"}) @SettingId("restore_item") private final BooleanValue restoreItem = new BooleanValue("autobedRestoreItem", true);
    @CommonSetting("combat.attack_mode") @SettingId("attack_mode") private final ModeValue attackMode = new ModeValue("autobedAttackMode", CombatRotationModeUtil.MODE_ROTATIONS, CombatRotationModeUtil.MODE_ROTATIONS, CombatRotationModeUtil.MODE_NO_ROTATIONS);

    @CommonSetting({"placement.movement_correction", "rotation.movement_correction", "movement_correction"}) @SettingId("movement_correction") private final EnumValue<MovementCorrection> movementCorrection = new EnumValue<>("autobedMovementCorrection", MovementCorrection.SILENT, MovementCorrection.values()).visibleWhen(this::usesRotationSettings);
    @CommonSetting("rotation.rotation_reset_ticks") @SettingId("rotation_reset_ticks") private final NumberValue<Integer> rotationResetTicks = new NumberValue<Integer>("autobedRotationResetTicks", 1, 1, 20).visibleWhen(this::usesRotationSettings);
    @CommonSetting("rotation.rotation_reset_threshold") @SettingId("rotation_reset_threshold") private final NumberValue<Float> rotationResetThreshold = new NumberValue<Float>("autobedRotationResetThreshold", 2.0f, 0.1f, 15.0f).visibleWhen(this::usesRotationSettings);
    @CommonSetting({"placement.render", "render"}) @SettingId("render") private final BooleanValue renderEnabled = new BooleanValue("autobedRender", true);
    @CommonSetting({"placement.render_mode", "render_mode"}) @SettingId("render_mode") private final EnumValue<RenderMode> renderMode = new EnumValue<>("autobedRenderMode", RenderMode.FADE, RenderMode.values()).visibleWhen(renderEnabled::get);
    @CommonSetting("render_self_damage") @SettingId("render_self_damage") private final BooleanValue renderSelfDamage = new BooleanValue("autobedRenderSelfDamage", true).visibleWhen(() -> renderEnabled.get() && this.drawDamage.get());
    @CommonSetting("render_damage") @SettingId("render_damage") private final BooleanValue drawDamage = new BooleanValue("autobedRenderDamage", true).visibleWhen(renderEnabled::get);
    @CommonSetting("fill_color") @SettingId private final RGBAColorValue fillColor = new RGBAColorValue("autobedFillColor", "#5A285AFF").visibleWhen(renderEnabled::get);
    @CommonSetting("line_color") @SettingId private final RGBAColorValue lineColor = new RGBAColorValue("autobedLineColor", "#FFAA55FF").visibleWhen(renderEnabled::get);
    @CommonSetting("line_width") @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("autobedLineWidth", 2.0f, 1.0f, 6.0f).visibleWhen(renderEnabled::get);
    @CommonSetting("text_color") @SettingId private final RGBAColorValue textColor = new RGBAColorValue("autobedTextColor", "#FFFFFFFF").visibleWhen(() -> renderEnabled.get() && drawDamage.get());
    @CommonSetting("billboard_size") @SettingId("billboard_size") private final NumberValue<Float> billboardSize = new NumberValue<Float>("autobedBillboardSize", 0.72f, 0.35f, 1.50f).visibleWhen(() -> renderEnabled.get() && drawDamage.get());
    @CommonSetting("billboard_dynamic_scale") @SettingId("billboard_dynamic_scale") private final BooleanValue billboardDynamicScale = new BooleanValue("autobedBillboardDynamicScale", true).visibleWhen(() -> renderEnabled.get() && drawDamage.get());
    @CommonSetting("billboard_dynamic_scale_coefficient") @SettingId("billboard_dynamic_scale_coefficient") private final NumberValue<Float> billboardDynamicScaleCoefficient = new NumberValue<Float>("autobedBillboardDynamicScaleCoefficient", 0.25f, 0.0f, 1.0f).visibleWhen(() -> renderEnabled.get() && drawDamage.get() && billboardDynamicScale.get());
    @CommonSetting("slide_delay") @SettingId("slide_delay") private final NumberValue<Integer> slideDelay = new NumberValue<Integer>("autobedSlideDelay", 200, 1, 1000).visibleWhen(() -> renderEnabled.get() && renderMode.get() == RenderMode.SLIDE);
    @CommonSetting("fade_time") @SettingId("fade_time") private final NumberValue<Integer> fadeTime = new NumberValue<Integer>("autobedFadeTime", 500, 100, 2000).visibleWhen(() -> renderEnabled.get() && renderMode.get() == RenderMode.FADE);

    private final AutoBedPlanner planner = new AutoBedPlanner();
    private final AutoBedPlanner.Context plannerContext = new PlannerContext();
    private final Map<BlockPos, Long> renderPositions = new ConcurrentHashMap<>();

    private LivingEntity target;
    private AutoBedData bestPlace;
    private AutoBedData bestExplode;
    private BlockPos renderFootPos;
    private BlockPos renderHeadPos;
    private BlockPos prevRenderFootPos;
    private BlockPos prevRenderHeadPos;
    private BlockPos bestFootPos;
    private BlockPos bestHeadPos;
    private int renderTick;
    private int renderStartTick;
    /** Monotonic time of the last admitted use, independent of local consumption. */
    private long lastPlaceAttemptMs = UNSET_MS;
    private long lastExplodeAttemptMs = UNSET_MS;
    private long lastDamageUpdateMs = UNSET_MS;
    private long lastCalcMs = UNSET_MS;
    /** Client-thread identity of the context owning plans and pending observations. */
    private LocalPlayer combatPlayer;
    private ClientLevel combatLevel;
    /** Invalidates submitted actions on replacement, cancellation or context reset. */
    private long actionRevision;
    private boolean interactionInProgress;
    private AutoBedData pendingBedData;
    /** Only the placement observation phase permits adoption of an overlapping pair. */
    private Phase pendingBedPhase = Phase.NONE;
    /** Start of the current observation wait; unset in active phases. */
    private long pendingBedPhaseSinceMs = UNSET_MS;
    private int lastInteractionTick = Integer.MIN_VALUE;
    private float renderDamage;
    private float renderSelfDamageValue;
    private boolean lowDamageMode;
    private int lastScanned;
    private int lastCandidates;
    private int lastSafeCandidates;
    private int lastSelfDamageRejects;
    private String disabledReason;

    @Override
    protected Reason getUnavailabilityReason() {
        if (mc != null && mc.level != null && !isExplosiveBedDimension(mc.level)) {
            return Reason.of("combatant.error.module.autobed.nether_end_only");
        }
        return null;
    }

    @Override
    public void onEnable() {
        resetState();
    }

    @Override
    public void onDisable() {
        resetState();
        RotationManager.INSTANCE.release(this, false);
        InventorySwap.INSTANCE.releaseHotbar(this);
        TargetManager.clear(this);
    }

    @Override
    public void onTick() {
        if (!bindCombatContext()) return;
        renderTick++;
        purgeExpiredRenderPositions();
        if (elapsedMs(nowMs(), lastDamageUpdateMs) > DAMAGE_RESET_MS && renderPositions.isEmpty()) {
            renderDamage = 0.0f;
            renderSelfDamageValue = 0.0f;
        }
    }

    @EventHandler(priority = 23)
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (event.getType() != RotationUpdateEvent.Type.PRE) return;
        if (!bindCombatContext()) return;

        LivingEntity selected = findCombatTarget();
        if (selected != target) {
            clearPendingBed();
            cancelRotation();
            bestPlace = null;
            bestExplode = null;
            lastCalcMs = UNSET_MS;
        }
        target = selected;
        TargetManager.publish(this, target, TargetManager.Source.MODULE, 700);
        updateCandidates();

        // In SEQUENTIAL mode the previous POST request can execute after this PRE.
        if (!hasLiveTarget() || shouldPause()) {
            clearPendingBed();
            cancelRotation();
            return;
        }
        if (timing.get() == Timing.NORMAL) {
            runCombatCycle();
        }
    }

    @EventHandler(priority = -23)
    private void onRotationUpdatePost(RotationUpdateEvent event) {
        if (event.getType() != RotationUpdateEvent.Type.POST) return;
        if (timing.get() != Timing.SEQUENTIAL || !bindCombatContext()) return;
        runCombatCycle();
    }

    /** Discards world-owned references before vanilla replaces or drops the current level. */
    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        resetCombatContext();
    }

    /**
     * Binds a usable player/level pair on the client thread. Same-level respawn
     * is a new context; no previous reservation or scan result survives it.
     *
     * @return whether the module can use the current game context
     */
    private boolean bindCombatContext() {
        if (!isEnabled() || !mc.isSameThread()) return false;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        boolean valid = player != null && level != null && player.level() == level
                && mc.gameMode != null && isExplosiveBedDimension(level);
        if (!valid) {
            if (combatPlayer != null || combatLevel != null) resetCombatContext();
            disabledReason = level != null && !isExplosiveBedDimension(level) ? "Wrong dimension" : null;
            return false;
        }
        if (combatPlayer != player || combatLevel != level) {
            resetCombatContext();
            combatPlayer = player;
            combatLevel = level;
        }
        disabledReason = null;
        return true;
    }

    private boolean hasCombatContext() {
        return isEnabled() && mc.isSameThread() && combatPlayer != null && combatLevel != null
                && combatPlayer == mc.player && combatLevel == mc.level
                && combatPlayer.level() == combatLevel && mc.gameMode != null
                && isExplosiveBedDimension(combatLevel);
    }

    private boolean hasLiveTarget() {
        return target != null && target.isAlive() && !target.isRemoved() && target.level() == combatLevel;
    }

    /** Invalidates callbacks as well as clearing the shared rotation request. */
    private void cancelRotation() {
        ++actionRevision;
        RotationManager.INSTANCE.clear(this);
    }

    private void resetCombatContext() {
        resetState();
        RotationManager.INSTANCE.release(this, false);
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
            lastCalcMs = UNSET_MS;
            return;
        }

        long now = nowMs();
        long delay = Math.max(0, calcDelay.get());
        if (elapsedMs(now, lastCalcMs) < delay) {
            return;
        }
        lastCalcMs = now;

        AutoBedPlanner.ScanResult result = planner.scan(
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

        AutoBedData renderData = bestExplode != null ? bestExplode : bestPlace;
        if (renderData != null) {
            setRenderCandidate(renderData);
            lowDamageMode = !ExplosionDamageRules.shouldOverrideMinDamage(target, renderData.damage(), faceplaceHealth.get())
                    && renderData.damage() < minDamage.get();
        } else if (renderPositions.isEmpty()) {
            bestFootPos = null;
            bestHeadPos = null;
        }
    }

    private void runCombatCycle() {
        if (!hasCombatContext() || interactionInProgress) return;
        if (!hasLiveTarget() || shouldPause()) {
            clearPendingBed();
            cancelRotation();
            return;
        }

        if (continuePendingBedCycle()) return;

        AutoBedData explode = bestExplode;
        if (explodeEnabled.get() && explode != null && hasExplodeDelayElapsed()) {
            executeWithRotation(explode, false, () -> explodeBed(explode));
            return;
        }

        AutoBedData place = bestPlace;
        if (placeEnabled.get() && place != null && hasPlaceDelayElapsed()) {
            executeWithRotation(place, true, () -> placeBed(place));
            return;
        }

        cancelRotation();
    }

    /**
     * Captures one action and its owner context, never a mutable candidate field.
     * A later plan, phase cancellation, target change or context reset invalidates it.
     * SEQUENTIAL requests remain eligible until the following rotation resolution.
     */
    private void executeWithRotation(AutoBedData data, boolean placing, Runnable action) {
        if (data == null || action == null || !hasCombatContext() || !hasLiveTarget()) return;
        long revision = ++actionRevision;
        LivingEntity expectedTarget = target;
        Timing expectedTiming = timing.get();
        boolean expectedRotations = usesRotationSettings();
        Runnable guarded = () -> {
            if (!hasCombatContext() || !hasLiveTarget() || interactionInProgress
                    || actionRevision != revision || target != expectedTarget
                    || timing.get() != expectedTiming || usesRotationSettings() != expectedRotations
                    || shouldPause() || (placing ? !placeEnabled.get() : !explodeEnabled.get())) return;
            interactionInProgress = true;
            try {
                action.run();
            } finally {
                interactionInProgress = false;
            }
        };
        if (!expectedRotations) {
            RotationManager.INSTANCE.clear(this);
            guarded.run();
            return;
        }

        Rotation rotation = rotationFor(data, placing);
        RotationTarget rotationTarget = new RotationTarget(
                rotation,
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

    private Rotation rotationFor(AutoBedData data, boolean placing) {
        BlockHitResult hit = placing ? data.placeHitResult() : data.explodeHitResult();
        Vec3 point = hit != null ? hit.getLocation() : data.explosionVec();
        Rotation look = Rotation.lookingAt(point, mc.player.getEyePosition());
        if (placing) {
            Rotation base = new Rotation(AutoBedInteractionUtil.yawForFacing(data.facing()), look.pitch());
            Rotation varied = CombatRotationModeUtil.varyAimRotation(base).normalize();
            return keepsPlacementAim(data, hit, varied) ? varied : base.normalize();
        }
        Rotation varied = CombatRotationModeUtil.varyAimRotation(look).normalize();
        return keepsBlockAim(hit, varied) ? varied : look.normalize();
    }

    /** The varied yaw must still map to the planned bed facing and hit the clicked block. */
    private boolean keepsPlacementAim(AutoBedData data, BlockHitResult hit, Rotation rotation) {
        if (data == null || data.facing() == null || hit == null || rotation == null) return false;
        if (Direction.fromYRot(rotation.yaw()) != data.facing()) return false;
        return BlockInteractionPipeline.rayMeetsCube(FaceVisibility.serverEyePosition(mc.player), rotation,
                hit.getBlockPos(), effPlaceRange());
    }

    private boolean keepsBlockAim(BlockHitResult hit, Rotation rotation) {
        if (hit == null || rotation == null) return false;
        return BlockInteractionPipeline.rayMeetsCube(FaceVisibility.serverEyePosition(mc.player), rotation,
                hit.getBlockPos(), effPlaceRange());
    }

    private void placeBed(AutoBedData data) {
        if (!hasCombatContext() || !hasLiveTarget() || !placeEnabled.get()
                || data == null || data.existingBed() || !hasPlaceDelayElapsed() || shouldPause()) return;
        AutoBedData refreshed = planner.evaluate(plannerContext, data, target);
        if (refreshed == null || refreshed.existingBed() || !sameBedPair(data, refreshed)) {
            clearPendingBedIfMatches(data);
            return;
        }

        if (!passesInteractionGate(refreshed.placeHitResult())) return;
        long revision = actionRevision;
        var gameMode = mc.gameMode;
        var connection = mc.getConnection();
        AutoBedActionUtil.Outcome outcome = AutoBedActionUtil.placeBed(
                mc,
                this,
                refreshed.placeHitResult(),
                swapScope.get(),
                swapVisibility.get(),
                restoreItem.get(),
                finalAdmission(refreshed, true)
        );
        if (!hasCombatContext() || revision != actionRevision
                || mc.gameMode != gameMode || mc.getConnection() != connection) return;
        if (outcome != AutoBedActionUtil.Outcome.CONSUMED) {
            clearPendingBedIfMatches(refreshed);
            return;
        }
        setPendingBed(refreshed, Phase.WAITING_FOR_PLACEMENT);
        markPlaced(refreshed);
    }

    private void explodeBed(AutoBedData data) {
        if (!hasCombatContext() || !hasLiveTarget() || !explodeEnabled.get()
                || data == null || !hasExplodeDelayElapsed() || shouldPause()) return;
        AutoBedData refreshed = planner.evaluate(plannerContext, data, target);
        if (refreshed == null || !refreshed.existingBed() || !sameBedPair(data, refreshed)) {
            clearPendingBedIfMatches(data);
            return;
        }

        if (!passesInteractionGate(refreshed.explodeHitResult())) return;
        setPendingBed(refreshed, Phase.READY);
        tryDetonate(refreshed);
    }

    /**
     * Advances one reservation using observations made on the client thread.
     * Expired placement waits cannot adopt a late overlapping pair. A consumed
     * detonation waits for disappearance or its retry deadline without repeating
     * the damage evaluation until a new action can be considered.
     *
     * @return whether the reservation still owns this combat cycle
     */
    private boolean continuePendingBedCycle() {
        if (pendingBedData == null) return false;
        if (mc.player == null || mc.level == null) {
            clearPendingBed();
            return false;
        }

        BlockPos bedPos = findPendingBedInteractPos();
        Phase next = pendingBedPhase.advance(bedPos != null, elapsedMs(nowMs(), pendingBedPhaseSinceMs));
        if (next == Phase.NONE) {
            clearPendingBed();
            return false;
        }
        if (next != pendingBedPhase) {
            pendingBedPhase = next;
            pendingBedPhaseSinceMs = UNSET_MS;
        }
        if (bedPos == null || pendingBedPhase == Phase.WAITING_FOR_EXPLOSION) {
            cancelRotation();
            return true;
        }

        AutoBedData pendingData = resolvePendingBedData(bedPos);
        if (pendingBedPhase == Phase.WAITING_FOR_PLACEMENT
                && pendingBedPhase.advance(true, elapsedMs(nowMs(), pendingBedPhaseSinceMs)) == Phase.NONE) {
            clearPendingBed();
            return false;
        }
        if (pendingData == null) {
            if (pendingBedPhase == Phase.WAITING_FOR_PLACEMENT) {
                cancelRotation();
                return true;
            }
            clearPendingBed();
            return false;
        }

        pendingBedData = pendingData;
        if (pendingBedPhase == Phase.WAITING_FOR_PLACEMENT) {
            pendingBedPhase = pendingBedPhase.acceptObservation();
            pendingBedPhaseSinceMs = UNSET_MS;
        }
        if (!explodeEnabled.get()) {
            clearPendingBed();
            return false;
        }

        if (hasPendingExplodeDelayElapsed()) {
            executeWithRotation(pendingData, false, () -> detonatePendingBed(pendingData));
            return true;
        }

        cancelRotation();
        return true;
    }

    /** Re-evaluates the exact observed pair before using a deferred detonation plan. */
    private void detonatePendingBed(AutoBedData data) {
        if (!hasCombatContext() || !hasLiveTarget() || !explodeEnabled.get()
                || data == null || !sameBedPair(data, pendingBedData)
                || !hasPendingExplodeDelayElapsed() || shouldPause()) return;
        AutoBedData refreshed = planner.evaluate(plannerContext, data, target);
        if (refreshed == null || !refreshed.existingBed() || !sameBedPair(data, refreshed)
                || refreshed.explodeHitResult() == null) {
            clearPendingBedIfMatches(data);
            return;
        }

        if (!passesInteractionGate(refreshed.explodeHitResult())) return;
        tryDetonate(refreshed);
    }

    /** Submits the already evaluated pair; final admission still evaluates it after selection. */
    private void tryDetonate(AutoBedData refreshed) {
        long revision = actionRevision;
        var gameMode = mc.gameMode;
        var connection = mc.getConnection();
        AutoBedActionUtil.Outcome outcome = AutoBedActionUtil.explodeBed(
                mc,
                this,
                refreshed.explodeHitResult(),
                swapScope.get(),
                swapVisibility.get(),
                restoreItem.get(),
                finalAdmission(refreshed, false)
        );
        if (!hasCombatContext() || revision != actionRevision
                || mc.gameMode != gameMode || mc.getConnection() != connection
                || outcome != AutoBedActionUtil.Outcome.CONSUMED) return;

        pendingBedPhase = Phase.WAITING_FOR_EXPLOSION;
        pendingBedPhaseSinceMs = nowMs();
        markPlaced(refreshed);
    }

    /**
     * Repeats caller-owned admission after inventory selection and item-use release.
     * The hit passed to inventory cannot be substituted by a later evaluation.
     * A granted admission occupies this tick and starts its configured cooldown
     * even if vanilla returns PASS or FAIL. The local observation wait starts
     * only on consumption; an admitted first detonation spends InstantExplode.
     */
    private Predicate<InteractionHand> finalAdmission(AutoBedData planned, boolean placing) {
        long revision = actionRevision;
        LivingEntity expectedTarget = target;
        Timing expectedTiming = timing.get();
        boolean expectedRotations = usesRotationSettings();
        BlockHitResult hit = placing ? planned.placeHitResult() : planned.explodeHitResult();
        return hand -> {
            if (!hasCombatContext() || !hasLiveTarget() || !interactionInProgress
                    || actionRevision != revision || target != expectedTarget
                    || timing.get() != expectedTiming || usesRotationSettings() != expectedRotations
                    || shouldPause() || !passesInteractionGate(hit)) return false;
            if (placing) {
                if (!placeEnabled.get() || !hasPlaceDelayElapsed()) return false;
            } else if (!explodeEnabled.get() || !hasPendingExplodeDelayElapsed()
                    || !sameBedPair(planned, pendingBedData)) {
                return false;
            }

            AutoBedData current = planner.evaluate(plannerContext, planned, expectedTarget);
            if (!sameBedPair(planned, current) || current.existingBed() != planned.existingBed()) return false;
            BlockHitResult currentHit = placing ? current.placeHitResult() : current.explodeHitResult();
            if (currentHit == null || !hit.getBlockPos().equals(currentHit.getBlockPos())
                    || hit.getDirection() != currentHit.getDirection()
                    || !hit.getLocation().equals(currentHit.getLocation())) return false;

            if (placing && !AutoBedInteractionUtil.validPlacementContext(combatPlayer, hand, hit,
                    planned.footPos(), planned.headPos(), planned.facing(), trackedPlacementFacing())) return false;
            if (!CombatBlockUseUtil.admitBlockInteraction(mc)) return false;

            lastInteractionTick = combatPlayer.tickCount;
            long admittedAt = nowMs();
            if (placing) {
                lastPlaceAttemptMs = admittedAt;
            } else {
                lastExplodeAttemptMs = admittedAt;
                pendingBedPhase = pendingBedPhase.afterExplosionAdmission();
            }
            return true;
        };
    }

    /** Checks strict cadence and visibility without reserving an interaction. */
    private boolean passesInteractionGate(BlockHitResult hit) {
        if (hit == null) return false;
        return !strictInteractions.get() || (lastInteractionTick != combatPlayer.tickCount
                && CombatRotationModeUtil.canClickBlock(combatPlayer, hit, effPlaceRange(), usesRotationSettings()));
    }

    private AutoBedData resolvePendingBedData(BlockPos bedPos) {
        if (pendingBedData == null || bedPos == null || !hasCombatContext()) return null;
        AutoBedData evaluated = planner.evaluateExisting(plannerContext, bedPos, target);
        if (evaluated == null) return null;
        if (sameBedPair(pendingBedData, evaluated)) return evaluated;
        return pendingBedPhase == Phase.WAITING_FOR_PLACEMENT
                && overlapsPendingBed(evaluated.footPos(), evaluated.headPos()) ? evaluated : null;
    }

    private BlockPos findPendingBedInteractPos() {
        if (pendingBedData == null || mc.level == null) {
            return null;
        }

        BlockPos preferred = pendingBedData.interactPos();
        if (isPendingBedBlock(preferred)) return preferred;
        if (isPendingBedBlock(pendingBedData.footPos())) return pendingBedData.footPos();
        if (isPendingBedBlock(pendingBedData.headPos())) return pendingBedData.headPos();

        return findBedTouchingPendingPlacement();
    }

    private BlockPos findBedTouchingPendingPlacement() {
        if (pendingBedData == null || mc.level == null || pendingBedPhase != Phase.WAITING_FOR_PLACEMENT) return null;
        BlockPos foot = pendingBedData.footPos();
        BlockPos head = pendingBedData.headPos();

        BlockPos direct = findBedAtOrAdjacent(foot);
        if (direct != null) return direct;
        return findBedAtOrAdjacent(head);
    }

    private BlockPos findBedAtOrAdjacent(BlockPos origin) {
        if (origin == null || mc.level == null) return null;
        if (isAdoptablePendingBedBlock(origin)) return origin;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos pos = origin.relative(direction);
            if (isAdoptablePendingBedBlock(pos)) {
                return pos;
            }
        }
        return null;
    }

    private boolean isPendingBedBlock(BlockPos pos) {
        if (pendingBedData == null) return false;
        var pair = AutoBedInteractionUtil.resolveBedPair(mc.level, pos);
        if (pair == null) return false;
        if (positionsEqual(pair.footPos(), pendingBedData.footPos())
                && positionsEqual(pair.headPos(), pendingBedData.headPos())
                && pair.facing() == pendingBedData.facing()) return true;
        return pendingBedPhase == Phase.WAITING_FOR_PLACEMENT
                && overlapsPendingBed(pair.footPos(), pair.headPos());
    }

    private boolean isAdoptablePendingBedBlock(BlockPos pos) {
        if (pendingBedData == null) return false;
        var pair = AutoBedInteractionUtil.resolveBedPair(mc.level, pos);
        return pair != null && overlapsPendingBed(pair.footPos(), pair.headPos());
    }

    private boolean overlapsPendingBed(BlockPos footPos, BlockPos headPos) {
        if (pendingBedData == null) return false;
        return positionsEqual(footPos, pendingBedData.footPos())
                || positionsEqual(footPos, pendingBedData.headPos())
                || positionsEqual(headPos, pendingBedData.footPos())
                || positionsEqual(headPos, pendingBedData.headPos());
    }

    private boolean positionsEqual(BlockPos first, BlockPos second) {
        return first != null && first.equals(second);
    }

    /** Tests the ordered foot/head pair and facing, independent of the selected hit. */
    private static boolean sameBedPair(AutoBedData first, AutoBedData second) {
        return first != null && second != null && first.footPos() != null && first.headPos() != null
                && first.footPos().equals(second.footPos()) && first.headPos().equals(second.headPos())
                && first.facing() == second.facing();
    }

    /** Establishes a new pair reservation, not an extension of a previous wait. */
    private void setPendingBed(AutoBedData data, Phase phase) {
        if (data == null) {
            clearPendingBed();
            return;
        }
        ++actionRevision;
        pendingBedData = data;
        pendingBedPhase = phase;
        pendingBedPhaseSinceMs = phase.isWaiting() ? nowMs() : UNSET_MS;
    }

    private void clearPendingBedIfMatches(AutoBedData data) {
        if (data == null || pendingBedData == null) return;
        if (sameBedPair(data, pendingBedData)) {
            clearPendingBed();
        }
    }

    /** Cancels a reservation without refunding the current tick's interaction cadence. */
    private void clearPendingBed() {
        AutoBedData previous = pendingBedData;
        ++actionRevision;
        pendingBedData = null;
        pendingBedPhase = Phase.NONE;
        pendingBedPhaseSinceMs = UNSET_MS;
        if (previous != null) {
            if (sameBedPair(previous, bestPlace)) bestPlace = null;
            if (sameBedPair(previous, bestExplode)) bestExplode = null;
            lastCalcMs = UNSET_MS;
        }
    }

    private boolean shouldPause() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return true;
        if (CombatBlockUseUtil.containerBusy(mc)) return true;
        if (!isExplosiveBedDimension(mc.level)) {
            disabledReason = "Wrong dimension";
            return true;
        }
        disabledReason = null;
        if (pauseMining.get() && mc.gameMode.isDestroying()) return true;
        if (pauseEating.get()
                && mc.player.isUsingItem()
                && FoodUtil.isFood(mc.player.getUseItem())
                && !RubberHandUseUtil.canBypassCurrentUse(mc)) return true;
        return mc.player.getHealth() + mc.player.getAbsorptionAmount() < pauseHealth.get();
    }

    private boolean isExplosiveBedDimension(ClientLevel level) {
        return level != null && (level.dimension() == Level.NETHER || level.dimension() == Level.END);
    }

    private boolean hasPlaceDelayElapsed() {
        return getPlaceDelayRemainingMs() == 0L;
    }

    private boolean hasExplodeDelayElapsed() {
        return getExplodeDelayRemainingMs() == 0L;
    }

    private boolean hasPendingExplodeDelayElapsed() {
        return pendingBedPhase.canExplode() && getPendingExplodeDelayRemainingMs() == 0L;
    }

    private long getPlaceDelayRemainingMs() {
        return remainingMs(nowMs(), lastPlaceAttemptMs, lowDamageMode ? lowPlaceDelay.get() : placeDelay.get());
    }

    private long getExplodeDelayRemainingMs() {
        return remainingMs(nowMs(), lastExplodeAttemptMs, lowDamageMode ? lowExplodeDelay.get() : explodeDelay.get());
    }

    private long getPendingExplodeDelayRemainingMs() {
        return pendingBedPhase.bypassesExplosionDelay(effInstantExplode()) ? 0L : getExplodeDelayRemainingMs();
    }

    private void setRenderCandidate(AutoBedData data) {
        bestFootPos = data.footPos();
        bestHeadPos = data.headPos();
        renderDamage = Math.max(0.0f, data.damage());
        renderSelfDamageValue = Math.max(0.0f, data.selfDamage());
        lastDamageUpdateMs = nowMs();
    }

    private void markPlaced(AutoBedData data) {
        if (data == null || data.footPos() == null || data.headPos() == null) return;
        if (!data.footPos().equals(renderFootPos) || !data.headPos().equals(renderHeadPos)) {
            renderStartTick = renderTick;
            prevRenderFootPos = renderFootPos;
            prevRenderHeadPos = renderHeadPos;
            renderFootPos = data.footPos();
            renderHeadPos = data.headPos();
        }
        setRenderCandidate(data);
        long now = nowMs();
        renderPositions.put(data.footPos(), now);
        renderPositions.put(data.headPos(), now);
    }

    private void renderPlacement(Renderer3D renderer, float tickDelta) {
        String damageText = buildDamageText();
        if (damageText.isEmpty() && renderPositions.isEmpty() && renderFootPos == null) {
            return;
        }

        if (renderMode.get() == RenderMode.FADE) {
            renderFade(renderer);
            return;
        }

        BlockPos activeFoot = renderPositions.isEmpty() ? bestFootPos : renderFootPos;
        BlockPos activeHead = renderPositions.isEmpty() ? bestHeadPos : renderHeadPos;
        if (activeFoot == null || activeHead == null) return;

        if (renderMode.get() == RenderMode.SLIDE) {
            BlockPos slideFoot = renderPositions.isEmpty() ? bestFootPos : renderFootPos;
            BlockPos slideHead = renderPositions.isEmpty() ? bestHeadPos : renderHeadPos;
            BlockPos fromFoot = prevRenderFootPos != null ? prevRenderFootPos : slideFoot;
            BlockPos fromHead = prevRenderHeadPos != null ? prevRenderHeadPos : slideHead;
            renderBox(renderer, ExplosionRenderUtil.lerpBox(bedBox(fromFoot, fromHead), bedBox(slideFoot, slideHead), getSlideProgress(tickDelta)), 1.0f);
        } else {
            renderBox(renderer, bedBox(activeFoot, activeHead), 1.0f);
        }
    }

    private AABB bedBox(BlockPos foot, BlockPos head) {
        return new AABB(foot).minmax(new AABB(head));
    }

    private float getSlideProgress(float tickDelta) {
        float clampedTickDelta = Math.clamp(tickDelta, 0.0f, 1.0f);
        float durationTicks = Math.max(1.0f, slideDelay.get() / 50.0f);
        return Math.clamp((renderTick - renderStartTick + clampedTickDelta) / durationTicks, 0.0f, 1.0f);
    }

    private void renderFade(Renderer3D renderer) {
        long now = nowMs();
        int lifetime = Math.max(1, fadeTime.get());
        List<Map.Entry<BlockPos, Long>> entries = new ArrayList<>(renderPositions.entrySet());
        for (Map.Entry<BlockPos, Long> entry : entries) {
            long age = elapsedMs(now, entry.getValue());
            if (age > lifetime) {
                renderPositions.remove(entry.getKey(), entry.getValue());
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
        long now = nowMs();
        long lifetime = Math.max(1, fadeTime.get());
        renderPositions.entrySet().removeIf(entry -> elapsedMs(now, entry.getValue()) > lifetime);
    }

    @TargetHudStatus
    public String getTargetHudStatus(LivingEntity hudTarget) {
        if (!isEnabled()) return null;
        if (disabledReason != null) return disabledReason;
        if (hudTarget == null || target == null || hudTarget != target) return null;
        if (mc.player == null || mc.level == null) return "Idle";
        if (!isExplosiveBedDimension(mc.level)) return "Wrong dimension";
        if (shouldPause()) return "Paused";
        if (!AutoBedActionUtil.hasBed(mc, swapScope.get())) return "No beds";

        if (pendingBedData != null) {
            if (pendingBedPhase == Phase.WAITING_FOR_EXPLOSION) return "Confirming bed";
            if (pendingBedPhase.canExplode() && findPendingBedInteractPos() != null) {
                long wait = getPendingExplodeDelayRemainingMs();
                if (wait > 0L) return "Bed in " + wait + "ms";
                return usesRotationSettings() ? "Rotate -> bed" : "Exploding bed";
            }
            return "Waiting bed";
        }
        if (explodeEnabled.get() && bestExplode != null) {
            long wait = getExplodeDelayRemainingMs();
            if (wait > 0L) return "Bed in " + wait + "ms";
            return usesRotationSettings() ? "Rotate -> bed" : "Exploding bed";
        }
        if (placeEnabled.get() && bestPlace != null) {
            long wait = getPlaceDelayRemainingMs();
            if (wait > 0L) return "Bed in " + wait + "ms";
            return usesRotationSettings() ? "Rotate -> bed" : "Placing bed";
        }
        if (lastSelfDamageRejects > 0 || (lastCandidates > 0 && lastSafeCandidates <= 0)) return "Self dmg";
        if (lastScanned <= 0) return "No scan";
        return "No bed";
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

    private BlockHitResult getPlaceInteractResult(BlockPos footPos, BlockPos headPos) {
        return AutoBedInteractionUtil.getPlaceSupportInteract(
                mc.level,
                mc.player,
                footPos,
                headPos,
                placementMode.get(),
                effPlaceRange(),
                effWallRange()
        );
    }

    private BlockHitResult getBedInteractResult(BlockPos pos) {
        return AutoBedInteractionUtil.getBedInteractResult(
                mc.level,
                mc.player,
                pos,
                placementMode.get(),
                effPlaceRange(),
                effWallRange()
        );
    }

    private float effPlaceRange() {
        return mc.player == null ? placeRange.get() : Math.min(placeRange.get(), (float) mc.player.blockInteractionRange());
    }

    private float effWallRange() {
        return wallRange.get();
    }

    private boolean effInstantExplode() {
        return instantExplode.get();
    }

    private boolean effUsesRotations() {
        return CombatRotationModeUtil.usesRotations(attackMode);
    }

    private boolean usesRotationSettings() {
        return effUsesRotations();
    }

    /** Direction inferred from the last tracked server rotation, not camera yaw or an ACK. */
    private Direction trackedPlacementFacing() {
        Rotation rotation = RotationManager.INSTANCE.getServerRotation();
        return rotation == null || rotation == Rotation.ZERO || !Float.isFinite(rotation.yaw())
                ? null : Direction.fromYRot(rotation.yaw());
    }


    private String buildDamageText() {
        String main = ExplosionRenderUtil.formatDamage(renderDamage);
        if (main.isEmpty()) return "";
        if (!renderSelfDamage.get() || renderSelfDamageValue <= 0.0f) return main;
        return main + " / " + ExplosionRenderUtil.formatDamage(renderSelfDamageValue);
    }

    private void resetState() {
        combatPlayer = null;
        combatLevel = null;
        lastInteractionTick = Integer.MIN_VALUE;
        target = null;
        bestPlace = null;
        bestExplode = null;
        renderFootPos = null;
        renderHeadPos = null;
        prevRenderFootPos = null;
        prevRenderHeadPos = null;
        bestFootPos = null;
        bestHeadPos = null;
        renderTick = 0;
        renderStartTick = 0;
        lastPlaceAttemptMs = UNSET_MS;
        lastExplodeAttemptMs = UNSET_MS;
        lastDamageUpdateMs = UNSET_MS;
        lastCalcMs = UNSET_MS;
        clearPendingBed();
        renderDamage = 0.0f;
        renderSelfDamageValue = 0.0f;
        lowDamageMode = false;
        renderPositions.clear();
        lastScanned = 0;
        lastCandidates = 0;
        lastSafeCandidates = 0;
        lastSelfDamageRejects = 0;
        disabledReason = null;
    }

    private final class PlannerContext implements AutoBedPlanner.Context {
        @Override
        public LocalPlayer player() {
            return mc.player;
        }

        @Override
        public ClientLevel level() {
            return mc.level;
        }

        @Override
        public LivingEntity target() {
            return AutoBed.this.target;
        }

        @Override
        public Vec3 resolvePredictedPosition(LivingEntity entity, int ticks) {
            return AutoBed.this.resolvePredictedPosition(entity, ticks);
        }

        @Override
        public BlockHitResult getPlaceInteractResult(BlockPos footPos, BlockPos headPos) {
            return AutoBed.this.getPlaceInteractResult(footPos, headPos);
        }

        @Override
        public BlockHitResult getBedInteractResult(BlockPos pos) {
            return AutoBed.this.getBedInteractResult(pos);
        }

        @Override
        public boolean canPlanFacing(Direction facing) {
            return usesRotationSettings() || facing == trackedPlacementFacing();
        }

        @Override
        public boolean isBlockedByEntity(BlockPos footPos, BlockPos headPos) {
            return CombatEntityQuery.isBlocked(mc.level, new AABB(footPos).minmax(new AABB(headPos)));
        }

        @Override
        public boolean shouldOverrideMaxSelfDamage(float damage, float selfDamage) {
            return AutoBed.this.shouldOverrideMaxSelfDamage(damage, selfDamage);
        }

        @Override
        public boolean isSafe(float damage, float selfDamage, boolean overrideDamage) {
            return AutoBed.this.isSafe(damage, selfDamage, overrideDamage);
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
        public float placeRange() {
            return effPlaceRange();
        }
    }

    private enum Timing {
        NORMAL,
        SEQUENTIAL
    }

    private enum RenderMode {
        FADE,
        SLIDE,
        DEFAULT
    }
}
