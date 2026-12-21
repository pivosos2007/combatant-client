/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.TargetFilterValue;
import combatant.client.config.values.TargetFilterFlag;
import java.util.Map;
import combatant.client.config.CommonSetting;

import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.KeybindIsPressedEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.events.impl.TotemActivationEvent;
import combatant.client.config.values.ActionBind;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleListInfoProvider;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.modules.combat.instacart.InstaCartPlanner;
import combatant.client.util.FastFps;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.aiming.features.processors.anglesmooth.impl.LinearAngleSmooth;
import combatant.client.util.block.interaction.BlockAimResolver;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import combatant.client.util.combat.ExplosionDamageRules;
import combatant.client.util.entity.simulation.PositionExtrapolation;
import combatant.client.util.item.EnchantUtil;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySearchScope;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventorySwapRequest;
import combatant.client.util.player.inventory.InventorySwapVisibility;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.player.inventory.SlotResult;
import combatant.client.util.projectile.ProjectileAimSolver;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.target.TargetManager;
import combatant.client.util.target.TargetingUtil;
import combatant.client.util.world.ExplosionDamageUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

@ModuleInfo(id = "instacart", displayName = "InstaCart", aliases = {"CartBomb"},
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.ATTACK,
        description = "module.instacart.description")
public final class InstaCart extends Module implements WorldRenderContributions.PostEffectOverlay {
    private static final BooleanGroupValue.Member OPTION_BOW = BooleanGroupValue.Member.of("bow", true);
    private static final BooleanGroupValue.Member OPTION_CROSSBOW = BooleanGroupValue.Member.of("crossbow", true);
    private static final BooleanGroupValue.Member OPTION_CART_AURA = BooleanGroupValue.Member.of("cart_aura", false);
    private static final double CART_REACH = 4.5;
    private static final double MIN_BOW_DISTANCE_SQ = 4.0;
    private static final int ROTATION_PRIORITY = 65;
    private static final int TIMEOUT_TICKS = 45;
    private static final int MAX_RELEASE_HOLD_TICKS = 4;
    private static final double SPEED_MARGIN = 0.25;

    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("modes") private final BooleanGroupValue modes = new BooleanGroupValue("instaCartModes", modeDefaults());
    @SettingId("max_distance") private final NumberValue<Double> maxDistance = new NumberValue<Double>("instaCartMaxDistance", 4.5, 2.0, 6.0).visibleWhen(this::isBow);
    @SettingId("start_delay") private final NumberValue<Integer> startDelay = new NumberValue<Integer>("instaCartStartDelay", 25, 0, 300).visibleWhen(this::isBow);
    @BindSetting @SettingId("active_bind") private final ActionBind activeBind = new ActionBind(new KeyBindValue("instaCartActiveBind", "NONE"), BindMode.PRESS);
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("instaCartDelay", 25, 0, 300);
    @SettingId("swap_back") private final BooleanValue swapBack = new BooleanValue("instaCartSwapBack", true);
    @SettingId("refill") private final BooleanValue refill = new BooleanValue("instaCartRefill", false);
    @SettingId("refill_slot") private final NumberValue<Integer> refillSlot = new NumberValue<Integer>("instaCartRefillSlot", 9, 1, 9).visibleWhen(refill::get);
    @SettingId("cart_aura_delay") private final NumberValue<Integer> cartAuraDelay = new NumberValue<Integer>("instaCartCartAuraDelay", 0, 0, 20).visibleWhen(this::isAura);
    @SettingId("totem_check") private final BooleanValue totemCheck = new BooleanValue("instaCartTotemCheck", true).visibleWhen(this::isAura);
    @SettingId("aura_trigger") private final EnumValue<AuraTrigger> auraTrigger = new EnumValue<>("instaCartAuraTrigger", AuraTrigger.TOTEM_POP, AuraTrigger.values()).visibleWhen(this::isAura);
    @SettingId("target_range") private final NumberValue<Double> targetRange = new NumberValue<Double>("instaCartTargetRange", 6.0, 2.0, 10.0).visibleWhen(this::isAura);
    @CommonSetting({"combat.fov", "target_fov", "fov"}) @SettingId("fov") private final NumberValue<Float> fov = new NumberValue<Float>("instaCartFov", 180f, 30f, 180f).visibleWhen(this::isAura);
    @CommonSetting("combat.priority") @SettingId("priority") private final EnumValue<TargetingUtil.TargetPriority> priority = new EnumValue<>("instaCartPriority", TargetingUtil.TargetPriority.DISTANCE, TargetingUtil.TargetPriority.values()).visibleWhen(this::isAura);
    @CommonSetting("target") @SettingId("targets") private final TargetFilterValue targets = targetDefaults().build("instaCartTargets").visibleWhen(this::isAura);
    @SettingId("self_protection") private final BooleanValue selfProtection = new BooleanValue("instaCartSelfProtection", true);
    @SettingId("max_self_damage") private final NumberValue<Float> maxSelfDamage = new NumberValue<Float>("instaCartMaxSelfDamage", 8f, 0f, 36f).visibleWhen(selfProtection::get);
    @SettingId("min_damage") private final NumberValue<Float> minDamage = new NumberValue<Float>("instaCartMinDamage", 4f, 0f, 36f).visibleWhen(this::isAura);
    @SettingId("self_predict_ticks") private final NumberValue<Integer> selfPredictTicks = new NumberValue<Integer>("instaCartSelfPredictTicks", 2, 0, 10).visibleWhen(selfProtection::get);
    @SettingId("predict_ticks") private final NumberValue<Integer> predictTicks = new NumberValue<Integer>("instaCartPredictTicks", 2, 0, 10).visibleWhen(this::isAura);
    @SettingId("correction_angle") private final NumberValue<Float> correctionAngle = new NumberValue<Float>("instaCartCorrectionAngle", 12f, 0f, 45f).visibleWhen(() -> isBow() || isCrossbow());
    @SettingId("render") private final BooleanValue render = new BooleanValue("instaCartRender", true);
    @SettingId("rotation_mode") private final EnumValue<AimMode> rotationMode = new EnumValue<>("instaCartRotationMode", AimMode.SNAP, AimMode.values());
    @SettingId("movement_correction") private final EnumValue<MovementCorrection> movementCorrection = new EnumValue<>("instaCartMovementCorrection", MovementCorrection.SILENT, MovementCorrection.values());
    @SettingId("rotation_speed") private final NumberValue<Float> rotationSpeed = new NumberValue<Float>("instaCartRotationSpeed", 90f, 5f, 180f).visibleWhen(() -> rotationMode.get() == AimMode.LINEAR);
    private final LinearAngleSmooth linear = new LinearAngleSmooth(rotationSpeed, rotationSpeed, rotationSpeed, rotationSpeed);

    private static List<BooleanGroupValue.Member> modeDefaults() {
        return List.of(OPTION_BOW, OPTION_CROSSBOW, OPTION_CART_AURA);
    }

    private static TargetFilterValue.Builder targetDefaults() {
        return TargetFilterValue.builder(false)
                .defaultTo(TargetFilterFlag.PLAYERS_ONLY, true)
                .defaultTo(TargetFilterFlag.IGNORE_FRIENDS, true)
                .defaultTo(TargetFilterFlag.IGNORE_STAFF, true)
                .defaultTo(TargetFilterFlag.IGNORE_MARKED, true);
    }

    private enum Mode { BOW, CROSSBOW, CART_AURA }
    private enum AuraTrigger { TOTEM_POP, CONTINUOUS }
    private enum AimMode { SNAP, LINEAR }
    private enum Stage { IDLE, RAIL, WAIT_RAIL, CART, WAIT_CART, IGNITE, WAIT_FIRE, SHOOT }

    private record Plan(BlockPos support, BlockPos ignitionSupport, boolean flame, UUID targetId, double speed) { }

    private Stage stage = Stage.IDLE;
    private ClientLevel activeLevel;
    private UUID activePlayer;
    private Plan plan;
    private Mode activeMode;
    private int startedAtTick;
    private int bowImpactDeadline = Integer.MAX_VALUE;
    private int stageAtTick;
    private int bowUseTicks;
    private int lastActionTick = Integer.MIN_VALUE;
    private long nextActionNanos;
    private Rotation requestedRotation;
    private Stage requestedStage;
    private int originalSlot = -1;
    private record Candidate(Plan plan, Rotation aim, float damage, float selfDamage, double score) { }
    private record Preview(ClientLevel level, Mode mode, Candidate candidate) { }
    private ClientLevel renderedLevel;
    private Vec3 renderedSite;
    private Mode renderedMode;
    private volatile Preview preview;
    private volatile Preview auraPreview;
    private int auraPreviewTick = Integer.MIN_VALUE;
    private record Recovery(ClientLevel level, Plan plan, int expires) { }
    private Recovery recovery;
    private int nextRecoveryTick;
    private Candidate lockedShot;
    private int releaseHoldTick = -1;
    private boolean releaseAuthorized;
    private LivingEntity auraSelection;
    private Player pendingPop;
    private ClientLevel popLevel;
    private int popTick;
    private Rotation releaseCamera;
    private Rotation crossbowAim;
    private int previewTick = Integer.MIN_VALUE;

    public InstaCart() {
        activeBind.visibleWhen(this::isCrossbow);
    }

    @ModuleListInfoProvider
    private String moduleListDetail() {
        List<String> enabled = new ArrayList<>();
        if (isBow()) enabled.add("Bow");
        if (isCrossbow()) enabled.add("Crossbow");
        if (isAura()) enabled.add("Cart Aura");
        return String.join(" / ", enabled);
    }

    @Override
    public void onEnable() {
        reset();
        recovery = null;
        while (activeBind.isPressedOnce()) { }
    }

    @Override
    public void onDisable() {
        reset();
        recovery = null;
        clearRenderSite();
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled()) return;
        if (!worldReady()) {
            if (stage != Stage.IDLE) abort();
            else reset();
            recovery = null;
            return;
        }

        LocalPlayer player = mc.player;
        if (!player.isAlive() || player.isSpectator()) {
            if (stage != Stage.IDLE) abort();
            else reset();
            recovery = null;
            return;
        }
        if (stage == Stage.IDLE && releaseHoldTick >= 0 && (!isBow() || ClientScreen.current(mc) != null)) clearBowHold();
        if (player.isUsingItem() && player.getUseItem().is(Items.BOW)) {
            bowUseTicks = player.getTicksUsingItem();
        }

        boolean manualPressed = activeBind.isPressedOnce() && isCrossbow();
        if (stage == Stage.IDLE) {
            if (manualPressed) startCrossbow(null);
            if (stage != Stage.IDLE) return;
            updatePreview();
            if (player.isUsingItem()) return;
            if (resumeAura()) return;
            if (isAura() && auraTrigger.get() == AuraTrigger.TOTEM_POP) processPendingPop();
            else clearPendingPop();
            if (stage != Stage.IDLE) return;
            if (isAura() && auraTrigger.get() == AuraTrigger.CONTINUOUS && !player.isUsingItem()
                    && auraSelection != null && auraPreview != null && auraPreview.candidate() != null
                    && (!totemCheck.get() || !ExplosionDamageRules.holdsTotem(auraSelection))) {
                startCrossbow(auraSelection);
            }
            if (stage != Stage.IDLE) return;
            if (!player.isUsingItem() && (releaseHoldTick >= 0 || releaseAuthorized)) clearBowHold();
            refillHotbar();
            return;
        }
        if (!modeEnabled(activeMode) || mc.level != activeLevel || !player.getUUID().equals(activePlayer)
                || player.containerMenu != player.inventoryMenu || ClientScreen.current(mc) != null) {
            abort();
            return;
        }
        if (activeMode == Mode.BOW && stage != Stage.WAIT_CART && player.tickCount >= bowImpactDeadline) {
            abort();
            return;
        }
        if (player.tickCount - startedAtTick > TIMEOUT_TICKS) {
            abort();
            return;
        }
        if (plan.targetId() != null && !targetStillValid(plan.targetId())) {
            abort();
            return;
        }
        if (plan.targetId() != null) {
            TargetManager.publish(this, resolveTarget(plan.targetId()), TargetManager.Source.MODULE, 150);
        }
        if (!safeAt(plan.support(), plan.speed())) {
            abort();
            return;
        }
        if (!hasCart(plan.support().above()) && !damageStillValid(plan)) {
            abort();
            return;
        }
        if (System.nanoTime() < nextActionNanos) return;
        if (stage == Stage.WAIT_RAIL) {
            if (isRail(plan.support().above())) {
                enter(Stage.CART);
            } else if (player.tickCount - stageAtTick > 5) {
                enter(Stage.RAIL);
            } else return;
        }
        if (stage == Stage.WAIT_CART) {
            if (hasCart(plan.support().above())) {
                if (activeMode == Mode.BOW) finish();
                else enter(plan.flame() ? Stage.SHOOT : Stage.IGNITE);
            } else if (player.tickCount - stageAtTick > 6) {
                enter(Stage.CART);
            } else return;
            if (stage == Stage.IDLE) return;
        }
        if (stage == Stage.RAIL && isRail(plan.support().above())) {
            enter(Stage.CART);
        }
        if (stage == Stage.CART && hasCart(plan.support().above())) {
            if (activeMode == Mode.BOW) finish();
            else enter(plan.flame() ? Stage.SHOOT : Stage.IGNITE);
            if (stage == Stage.IDLE) return;
        }
        if (stage == Stage.WAIT_FIRE) {
            if (plan.ignitionSupport() != null && mc.level.getBlockState(plan.ignitionSupport().above()).is(Blocks.FIRE)) {
                enter(Stage.SHOOT);
            } else if (player.tickCount - stageAtTick > 5) {
                enter(Stage.IGNITE);
            } else return;
        }
        if (stage == Stage.IGNITE && plan.ignitionSupport() != null
                && mc.level.getBlockState(plan.ignitionSupport().above()).is(Blocks.FIRE)) {
            enter(Stage.SHOOT);
        }
        if (player.isUsingItem() || player.tickCount == lastActionTick) {
            return;
        }
        if (requestedStage != stage || requestedRotation == null || !rotationReady()) {
            return;
        }
        if (performStage()) {
            lastActionTick = player.tickCount;
            nextActionNanos = System.nanoTime() + delay.get() * 1_000_000L;
            switch (stage) {
                case RAIL -> enter(Stage.WAIT_RAIL);
                case CART -> enter(Stage.WAIT_CART);
                case IGNITE -> enter(Stage.WAIT_FIRE);
                case SHOOT -> finish();
                default -> { }
            }
        }
    }

    @EventHandler
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (!isEnabled() || event.getType() != RotationUpdateEvent.Type.PRE || !worldReady()) return;
        if (stage == Stage.IDLE) {
            if (isBow() && lockedShot != null && releaseHoldTick >= 0 && mc.player.isUsingItem()) {
                requestRotation(lockedShot.aim(), InstaCartPlanner.cartBox(mc.level,
                        lockedShot.plan().support().above()).getCenter());
            }
            return;
        }
        if (stage == Stage.WAIT_RAIL || stage == Stage.WAIT_CART || stage == Stage.WAIT_FIRE) return;
        if (stage == Stage.SHOOT) {
            MinecartTNT cart = cartAt(plan.support().above());
            SlotResult crossbow = loadedCrossbow();
            if (cart == null || !crossbow.found()) {
                abort();
                return;
            }
            var shot = crossbowShot(crossbow.stack(), cart.getBoundingBox(), cart, crossbowAim,
                    plan.ignitionSupport() == null ? null : plan.ignitionSupport().above());
            if (shot == null || !safeAt(plan.support(), shot.impactSpeed() + SPEED_MARGIN)) {
                requestedStage = null;
                requestedRotation = null;
                return;
            }
            crossbowAim = shot.rotation().normalize();
            requestedRotation = crossbowAim;
            requestedStage = stage;
            requestRotation(crossbowAim, cart.getBoundingBox().getCenter());
            return;
        }
        Vec3 aim = switch (stage) {
            case RAIL -> supportAimPoint(plan.support());
            case CART -> railAimPoint(plan.support().above());
            case IGNITE -> plan.ignitionSupport() == null ? null
                    : supportAimPoint(plan.ignitionSupport());
            default -> null;
        };
        if (aim == null) {
            requestedStage = null;
            requestedRotation = null;
            return;
        }
        requestedRotation = Rotation.lookingAt(aim, mc.player.getEyePosition()).normalize();
        requestedStage = stage;
        requestRotation(requestedRotation, aim);
    }

    private void requestRotation(Rotation angle, Vec3 aim) {
        RotationTarget rotation = new RotationTarget(angle, null, aim,
                rotationMode.get() == AimMode.LINEAR ? List.of(linear) : List.of(),
                3, 4.0f, true, movementCorrection.get(), null);
        RotationManager.INSTANCE.setRotationTarget(rotation, ROTATION_PRIORITY, this);

    }

    @EventHandler(priority = 100)
    private void onUseKey(KeybindIsPressedEvent event) {
        if (!isEnabled() || !isBow() || !worldReady() || stage != Stage.IDLE
                || event.getKeyBinding() != mc.options.keyUse || !mc.player.isUsingItem()
                || !mc.player.getUseItem().is(Items.BOW) || !mc.player.getMainHandItem().is(Items.BOW)
                || ClientScreen.current(mc) != null) return;
        if (event.isPressed()) {
            if (releaseHoldTick >= 0) clearBowHold();
            return;
        }
        if (releaseAuthorized) return;
        int ticks = mc.player.getTicksUsingItem();
        if (lockedShot == null) {
            Preview snapshot = preview;
            Candidate candidate = snapshot != null && snapshot.level() == mc.level && snapshot.mode() == Mode.BOW ? snapshot.candidate() : null;
            if (candidate == null || candidate.aim() == null || previewTick < mc.player.tickCount - 1
                    || cameraRotation().angleTo(candidate.aim()) > correctionAngle.get()
                    || !damageStillValid(candidate.plan())) return;
            lockedShot = candidate;
            releaseCamera = cameraRotation();
            releaseHoldTick = mc.player.tickCount;
        }
        if (mc.player.tickCount - releaseHoldTick >= MAX_RELEASE_HOLD_TICKS
                || !safeAt(lockedShot.plan().support(), lockedShot.plan().speed())) {
            clearBowHold();
            releaseAuthorized = true;
            return;
        }
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        if (server != null && RotationManager.INSTANCE.ownsActiveRotation(this)
                && validateBow(lockedShot.plan().support(), ticks, server)) {
            releaseAuthorized = true;
            return;
        }
        var solution = ProjectileAimSolver.forBox(mc.level, mc.player,
                InstaCartPlanner.cartBox(mc.level, lockedShot.plan().support().above()), ticks,
                null, true, minimumFlight(lockedShot.plan().support()), lockedShot.aim());
        if (solution == null || releaseCamera.angleTo(solution.rotation()) > correctionAngle.get()
                || !safeAt(lockedShot.plan().support(), solution.impactSpeed() + SPEED_MARGIN)) {
            clearBowHold();
            releaseAuthorized = true;
            return;
        }
        Plan old = lockedShot.plan();
        Plan updated = new Plan(old.support(), null, true, old.targetId(), solution.impactSpeed() + SPEED_MARGIN);
        lockedShot = new Candidate(updated, solution.rotation().normalize(),
                lockedShot.damage(), selfDamageAt(InstaCartPlanner.cartBox(mc.level, old.support().above()).getCenter(), updated.speed()),
                lockedShot.score());
        event.setPressed(true);
    }

    @EventHandler
    private void onBowReleased(PacketEvent.SendPost event) {
        if (!isEnabled() || !isBow() || !worldReady() || stage != Stage.IDLE) return;
        if (!(event.getPacket() instanceof ServerboundPlayerActionPacket packet)
                || packet.getAction() != ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) return;
        if (!mc.player.getMainHandItem().is(Items.BOW)) {
            clearBowHold();
            return;
        }
        Candidate shot = lockedShot;
        if (shot == null && preview != null && preview.level() == mc.level && preview.mode() == Mode.BOW
                && previewTick >= mc.player.tickCount - 1) shot = preview.candidate();
        int ticks = Math.max(bowUseTicks, mc.player.getTicksUsingItem());
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        clearBowHold();
        bowUseTicks = 0;
        if (server == null) return;
        ProjectileAimSolver.Solution actual = null;
        if (shot != null && usableSupport(shot.plan().support()) && hasCartItem() && !occupied(shot.plan().support().above())) {
            actual = ProjectileAimSolver.validateBoxShot(mc.level, mc.player,
                    InstaCartPlanner.cartBox(mc.level, shot.plan().support().above()), ticks, null, true,
                    server, minimumFlight(shot.plan().support()));
        }
        if (actual == null || !safeAt(shot.plan().support(), actual.impactSpeed() + SPEED_MARGIN)) {
            var flight = ProjectileAimSolver.traceBow(mc.level, mc.player, ticks, server);
            shot = bowCandidate(ticks, null, flight, server);
            if (shot != null) {
                actual = ProjectileAimSolver.validateBoxShot(mc.level, mc.player,
                        InstaCartPlanner.cartBox(mc.level, shot.plan().support().above()), ticks, null, true,
                        server, minimumFlight(shot.plan().support()));
            } else actual = null;
        }
        if (actual == null || !safeAt(shot.plan().support(), actual.impactSpeed() + SPEED_MARGIN)) {
            return;
        }
        Plan old = shot.plan();
        start(new Plan(old.support(), null, true, old.targetId(), actual.impactSpeed() + SPEED_MARGIN),
                Mode.BOW, startDelay.get());
        if (stage != Stage.IDLE) bowImpactDeadline = mc.player.tickCount + actual.impactTicks();
    }

    private void clearBowHold() {
        lockedShot = null;
        releaseHoldTick = -1;
        releaseAuthorized = false;
        releaseCamera = null;
        if (stage == Stage.IDLE) RotationManager.INSTANCE.release(this);
    }

    @EventHandler
    private void onTotemPop(TotemActivationEvent event) {
        if (!isEnabled() || !isAura() || auraTrigger.get() != AuraTrigger.TOTEM_POP
                || !worldReady() || stage != Stage.IDLE || event.isLocal()) return;
        Player target = event.getPlayer();
        if (!eligible(target) || !findTargets().contains(target)) return;
        pendingPop = target;
        popLevel = mc.level;
        popTick = mc.player.tickCount;
    }

    private void processPendingPop() {
        if (pendingPop == null) return;
        if (popLevel != mc.level || mc.player.tickCount - popTick > 10 || !eligible(pendingPop)) {
            clearPendingPop();
            return;
        }
        if (mc.player.tickCount <= popTick || totemCheck.get() && ExplosionDamageRules.holdsTotem(pendingPop)) return;
        startCrossbow(pendingPop);
        if (stage != Stage.IDLE) clearPendingPop();
    }

    private void clearPendingPop() {
        pendingPop = null;
        popLevel = null;
    }

    private void startCrossbow(LivingEntity target) {
        if (!worldReady() || stage != Stage.IDLE || ClientScreen.current(mc) != null
                || mc.player.isUsingItem() || mc.player.containerMenu != mc.player.inventoryMenu) {
            return;
        }
        Mode requestedMode = target == null ? Mode.CROSSBOW : Mode.CART_AURA;
        if (!modeEnabled(requestedMode)) return;
        if (target != null && (!eligible(target) || !findTargets().contains(target)
                || totemCheck.get() && ExplosionDamageRules.holdsTotem(target))) {
            return;
        }
        Preview previous = target == null ? preview : auraPreview;
        Candidate candidate = crossbowCandidate(target, previous == null || previous.level() != mc.level
                || previous.mode() != requestedMode ? null : previous.candidate());
        if (candidate == null) return;
        if (target == null) {
            auraSelection = null;
            TargetManager.clear(this);
        }
        crossbowAim = candidate.aim();
        start(candidate.plan(), requestedMode, target == null ? 0 : cartAuraDelay.get() * 50);
    }

    private void start(Plan next, Mode nextMode, int startDelayMs) {
        if (stage != Stage.IDLE || next == null) return;
        plan = next;
        activeMode = nextMode;
        activeLevel = mc.level;
        activePlayer = mc.player.getUUID();
        originalSlot = InventorySwap.INSTANCE.clientSelectedSlot();
        startedAtTick = mc.player.tickCount;
        bowImpactDeadline = Integer.MAX_VALUE;
        lastActionTick = Integer.MIN_VALUE;
        if (nextMode != Mode.BOW && hasCart(next.support().above())) {
            enter(next.flame() ? Stage.SHOOT : Stage.IGNITE);
        } else enter(isRail(next.support().above()) ? Stage.CART : Stage.RAIL);
        nextActionNanos = System.nanoTime() + startDelayMs * 1_000_000L;
    }

    private void enter(Stage next) {
        stage = next;
        stageAtTick = mc.player == null ? 0 : mc.player.tickCount;
        requestedStage = null;
        requestedRotation = null;
    }

    private boolean performStage() {
        if (mc.player == null || mc.level == null || mc.gameMode == null || plan == null) return false;
        return switch (stage) {
            case RAIL -> {
                if (!usableSupport(plan.support())) yield false;
                yield useBlock(InstaCart::isRailItem, alignedHit(plan.support(), Direction.UP));
            }
            case CART -> {
                if (!isRail(plan.support().above()) || occupied(plan.support().above())) yield false;
                BlockPos rail = plan.support().above();
                yield useBlock(s -> s.is(Items.TNT_MINECART), alignedHit(rail, null));
            }
            case IGNITE -> {
                BlockPos support = plan.ignitionSupport();
                if (support == null || !mc.level.getBlockState(support).isSolidRender()
                        || !mc.level.getBlockState(support.above()).canBeReplaced()) yield false;
                yield useBlock(s -> s.is(Items.FLINT_AND_STEEL), alignedHit(support, Direction.UP));
            }
            case SHOOT -> {
                MinecartTNT cart = cartAt(plan.support().above());
                SlotResult crossbow = loadedCrossbow();
                if (cart == null || !crossbow.found()) yield false;
                if (!plan.flame() && (plan.ignitionSupport() == null
                        || !mc.level.getBlockState(plan.ignitionSupport().above()).is(Blocks.FIRE))) yield false;
                var shot = checkedCrossbowShot(crossbow.stack(), cart.getBoundingBox(), cart,
                        RotationManager.INSTANCE.getCurrentRotation(), plan.flame() ? null : plan.ignitionSupport().above());
                if (shot == null || !safeAt(plan.support(), shot.impactSpeed() + SPEED_MARGIN)) {
                    yield false;
                }
                yield useItem(InstaCart::isChargedCrossbow);
            }
            default -> false;
        };
    }

    private boolean useBlock(Predicate<ItemStack> predicate, BlockHitResult hit) {
        if (hit == null || !canReach(hit.getLocation())) {
            return false;
        }
        boolean[] interacted = {false};
        InventorySwapRequest request = InventorySwapRequest.builder(predicate, () -> {
                    if (mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
                        interacted[0] = true;
                        mc.player.swing(InteractionHand.MAIN_HAND,
                                mc.player.getMainHandItem().getInteractAnimation(), false);
                    }
                })
                .scope(InventorySearchScope.HOTBAR)
                .visibility(InventorySwapVisibility.NORMAL)
                .restore(false)
                .actionKind(InventoryActionKind.BLOCK_INTERACT)
                .build();
        boolean executed = InventorySwap.INSTANCE.execute(request, this);
        return executed && interacted[0];
    }

    private boolean useItem(Predicate<ItemStack> predicate) {
        boolean[] interacted = {false};
        InventorySwapRequest request = InventorySwapRequest.builder(predicate, () -> {
                    if (InventorySwap.INSTANCE.useItem(InteractionHand.MAIN_HAND).consumesAction()) {
                        interacted[0] = true;
                        mc.player.swing(InteractionHand.MAIN_HAND,
                                mc.player.getMainHandItem().getInteractAnimation(), false);
                    }
                })
                .scope(InventorySearchScope.HOTBAR)
                .visibility(InventorySwapVisibility.NORMAL)
                .restore(false)
                .actionKind(InventoryActionKind.USE_ITEM)
                .build();
        boolean executed = InventorySwap.INSTANCE.execute(request, this);
        return executed && interacted[0];
    }

    private boolean rotationReady() {
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        Rotation current = RotationManager.INSTANCE.getCurrentRotation();
        return requestedRotation != null && server != null && current != null && RotationManager.INSTANCE.ownsActiveRotation(this)
                && server.approximatelyEquals(requestedRotation, stage == Stage.SHOOT ? 1.0f : 4.0f)
                && current.approximatelyEquals(requestedRotation, stage == Stage.SHOOT ? 1.0f : 4.0f)
                && PacketWindow.INSTANCE.actionAllowed(stage == Stage.SHOOT
                ? InventoryActionKind.USE_ITEM : InventoryActionKind.BLOCK_INTERACT);
    }

    private void refillHotbar() {
        if (!refill.get() || ClientScreen.current(mc) != null || mc.player == null
                || mc.player.isUsingItem()
                || mc.player.containerMenu != mc.player.inventoryMenu) return;
        if (InventorySwap.INSTANCE.hasQueuedInventoryAction(this, InventoryActionKind.INVENTORY_CLICK)) return;
        int targetSlot = refillSlot.get() - 1;
        if (mc.player.getInventory().getItem(targetSlot).is(Items.TNT_MINECART)) return;
        SlotResult source = InventorySwap.INSTANCE.findInventory(s -> s.is(Items.TNT_MINECART));
        if (!source.found()) return;
        int sourceScreen = InventorySwap.mapInventoryToScreenSlot(source.slot());
        int targetScreen = InventorySwap.mapHotbarToScreenSlot(targetSlot);
        if (sourceScreen < 0 || targetScreen < 0) return;
        InventorySwap.INSTANCE.swapScreenSlots(sourceScreen, targetScreen, this,
                () -> isEnabled() && refill.get() && refillSlot.get() - 1 == targetSlot
                        && stage == Stage.IDLE && mc.player != null
                        && ClientScreen.current(mc) == null && !mc.player.isUsingItem()
                        && mc.player.containerMenu == mc.player.inventoryMenu
                        && mc.player.getInventory().getItem(source.slot()).is(Items.TNT_MINECART)
                        && !mc.player.getInventory().getItem(targetSlot).is(Items.TNT_MINECART),
                ignored -> { });
    }

    private BlockPos cartSupport(BlockPos hit) {
        BlockState state = mc.level.getBlockState(hit);
        return state.is(BlockTags.RAILS) || state.canBeReplaced() ? hit.below() : hit;
    }

    private boolean usableSupport(BlockPos support) {
        if (support == null || mc.level == null || mc.player == null) return false;
        BlockState above = mc.level.getBlockState(support.above());
        if (!(above.canBeReplaced() || above.is(BlockTags.RAILS))) return false;
        if (!above.is(BlockTags.RAILS) && (!Blocks.RAIL.defaultBlockState().canSurvive(mc.level, support.above())
                || !mc.level.isUnobstructed(Blocks.RAIL.defaultBlockState(), support.above(),
                CollisionContext.placementContext(mc.player)))) return false;
        boolean existingRail = above.is(BlockTags.RAILS);
        Vec3 top = existingRail ? railAimPoint(support.above()) : supportAimPoint(support);
        if (top == null || !canReach(top)) return false;
        if (existingRail) return true;
        boolean rail = InventorySwap.INSTANCE.findHotbar(InstaCart::isRailItem).found();
        return rail;
    }

    private List<LivingEntity> findTargets() {
        return TargetingUtil.findTargets(mc, new TargetingUtil.TargetingSettings(
                targetRange.get(), fov.get(), targets, priority.get()));
    }

    private void updatePreview() {
        if (ClientScreen.current(mc) != null || mc.player.containerMenu != mc.player.inventoryMenu) {
            preview = null;
            auraPreview = null;
            auraSelection = null;
            TargetManager.clear(this);
            return;
        }
        int tick = mc.player.tickCount;
        boolean drawingBow = isBow() && mc.player.isUsingItem() && mc.player.getUseItem().is(Items.BOW)
                && mc.player.getMainHandItem().is(Items.BOW);
        Mode manualMode = drawingBow ? Mode.BOW : isCrossbow() && !mc.player.isUsingItem()
                && isChargedCrossbow(mc.player.getMainHandItem()) ? Mode.CROSSBOW : null;
        if (manualMode == null) preview = null;
        else if (preview == null || preview.level() != mc.level || preview.mode() != manualMode || tick != previewTick) {
            previewTick = tick;
            Candidate previous = preview != null && preview.level() == mc.level && preview.mode() == manualMode ? preview.candidate() : null;
            Candidate candidate;
            if (drawingBow) {
                int ticks = mc.player.getTicksUsingItem();
                var flight = ProjectileAimSolver.traceBow(mc.level, mc.player, ticks, cameraRotation());
                candidate = lockedShot != null ? lockedShot : bowCandidate(ticks, previous, flight, null);
            } else {
                candidate = crossbowCandidate(null, previous);
            }
            preview = new Preview(mc.level, manualMode, candidate);
        }
        if (!isAura() || drawingBow || mc.player.isUsingItem()) {
            auraPreview = null;
            auraSelection = null;
            TargetManager.clear(this);
            return;
        }
        if (auraPreview != null && auraPreview.level() == mc.level && tick >= auraPreviewTick && tick - auraPreviewTick < 3) return;
        auraPreviewTick = tick;
        Candidate previous = auraPreview != null && auraPreview.level() == mc.level ? auraPreview.candidate() : null;
        Candidate best = null;
        Candidate retained = null;
        List<LivingEntity> candidates = findTargets();
        SlotResult weapon = loadedCrossbow();
        if (weapon.found()) {
            boolean flame = EnchantUtil.level(mc.level, Enchantments.FLAME, weapon.stack()) > 0;
            for (int i = 0; i < candidates.size(); i++) {
                LivingEntity target = candidates.get(i);
                if (auraTrigger.get() == AuraTrigger.CONTINUOUS && totemCheck.get() && ExplosionDamageRules.holdsTotem(target)) continue;
                Candidate candidate = crossbowCandidate(target, previous, weapon.stack(), flame);
                if (candidate == null) continue;
                candidate = new Candidate(candidate.plan(), candidate.aim(), candidate.damage(), candidate.selfDamage(), candidate.score() - i * 0.75);
                if (best == null || candidate.score() > best.score()) best = candidate;
                if (previous != null && Objects.equals(previous.plan().targetId(), candidate.plan().targetId())) retained = candidate;
            }
        }
        Candidate candidate = stable(best, retained);
        auraSelection = candidate == null ? null : resolveTarget(candidate.plan().targetId());
        TargetManager.publish(this, auraSelection, TargetManager.Source.MODULE, 150);
        auraPreview = new Preview(mc.level, Mode.CART_AURA, candidate);
    }

    private Rotation cameraRotation() {
        return new Rotation(mc.player.getYRot(), mc.player.getXRot());
    }

    private BlockPos crosshairSupport() {
        Vec3 eye = mc.player.getEyePosition();
        HitResult hit = mc.level.clip(new ClipContext(eye, eye.add(mc.player.getLookAngle().scale(CART_REACH)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                ? cartSupport(block.getBlockPos()) : null;
    }

    private Candidate bowCandidate(int ticks, Candidate previous, ProjectileAimSolver.FlightTrace trace, Rotation fixedAim) {
        if (trace == null) return null;
        if (!hasCartItem()) return null;
        if (EnchantUtil.level(mc.level, Enchantments.FLAME, mc.player.getMainHandItem()) <= 0) return null;
        Vec3 eye = mc.player.getEyePosition();
        double range = Math.min(maxDistance.get(), CART_REACH);
        Set<BlockPos> sites = new LinkedHashSet<>();
        BlockPos origin = trace.block() == null ? null : cartSupport(trace.block());
        if (origin != null && eye.distanceToSqr(Vec3.atCenterOf(origin.above())) <= (range + 1.0) * (range + 1.0)) {
            addSites(sites, origin, 1, 1);
        } else origin = null;
        List<Vec3> path = trace.points();
        if (path.size() < 2) {
            Rotation direction = fixedAim == null ? cameraRotation() : fixedAim;
            path = List.of(eye, eye.add(direction.directionVector().scale(range)));
        }
        Vec3 nearest = null;
        for (int i = 1; i < path.size(); i++) {
            Vec3 from = path.get(i - 1), to = path.get(i);
            if (from.distanceToSqr(eye) > (range + 4.0) * (range + 4.0)) continue;
            int samples = Math.max(1, (int) Math.ceil(from.distanceTo(to) / 0.75));
            for (int j = 0; j <= samples; j++) {
                Vec3 point = from.lerp(to, j / (double) samples);
                double distance = eye.distanceToSqr(point);
                if (distance < 1.0 || distance > (range + 1.0) * (range + 1.0)) continue;
                addSites(sites, BlockPos.containing(point).below(), 1, 1);
                if (nearest == null || Math.abs(distance - range * range) < Math.abs(eye.distanceToSqr(nearest) - range * range)) nearest = point;
            }
        }
        if (origin == null && nearest != null) origin = BlockPos.containing(nearest).below();
        if (origin == null) return null;
        Candidate best = null;
        Candidate retained = null;
        Rotation camera = cameraRotation();
        for (BlockPos support : sites) {
            double distance = eye.distanceToSqr(Vec3.atCenterOf(support.above()));
            if (distance < MIN_BOW_DISTANCE_SQ || distance > maxDistance.get() * maxDistance.get()) continue;
            if (!usableSupport(support)) continue;
            if (occupied(support.above())) continue;
            AABB box = InstaCartPlanner.cartBox(mc.level, support.above());
            Rotation aim = fixedAim;
            if (aim == null) {
                if (camera.angleTo(Rotation.lookingAt(box.getCenter(), eye)) > correctionAngle.get() + 25f) continue;
                Rotation preferred = previous != null && previous.plan().support().equals(support) ? previous.aim() : camera;
                var shot = ProjectileAimSolver.forBox(mc.level, mc.player, box, ticks, null, true, minimumFlight(support), preferred);
                if (shot == null) continue;
                aim = shot.rotation().normalize();
                if (camera.angleTo(aim) > correctionAngle.get() && !preferred.equals(camera)) {
                    shot = ProjectileAimSolver.forBox(mc.level, mc.player, box, ticks, null, true, minimumFlight(support), camera);
                    if (shot != null) aim = shot.rotation().normalize();
                }
                if (camera.angleTo(aim) > correctionAngle.get()) continue;
            }
            var checked = ProjectileAimSolver.validateBoxShot(mc.level, mc.player, box, ticks, null, true, aim, minimumFlight(support));
            if (checked == null) continue;
            double speed = checked.impactSpeed() + SPEED_MARGIN;
            Candidate candidate = score(new Plan(support.immutable(), null, true, null, speed), aim, null, null, origin, speed);
            if (candidate == null) continue;
            if (best == null || candidate.score() > best.score()) best = candidate;
            if (previous != null && previous.plan().support().equals(support)) retained = candidate;
        }
        return stable(best, retained);
    }

    private void addSites(Set<BlockPos> sites, BlockPos center, int radius, int height) {
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) for (int y = -height; y <= height; y++) {
            sites.add(center.offset(x, y, z).immutable());
        }
    }

    private Candidate crossbowCandidate(LivingEntity target, Candidate previous) {
        SlotResult crossbow = loadedCrossbow();
        if (!crossbow.found()) return null;
        return crossbowCandidate(target, previous, crossbow.stack(), EnchantUtil.level(mc.level, Enchantments.FLAME, crossbow.stack()) > 0);
    }

    private Candidate crossbowCandidate(LivingEntity target, Candidate previous, ItemStack weapon, boolean flame) {
        boolean manual = target == null;
        Vec3 eye = mc.player.getEyePosition();
        double range = Math.min(CART_REACH, mc.player.blockInteractionRange());
        Vec3 feet = manual ? null : targetFeet(target);
        BlockPos origin = manual ? crosshairSupport() : BlockPos.containing(feet).below();
        BlockPos hitSupport = manual ? origin : null;
        Rotation view = cameraRotation();
        if (origin == null) origin = BlockPos.containing(eye.add(view.directionVector().scale(range))).below();
        Candidate best = null;
        Candidate retained = null;
        Set<BlockPos> sites = new LinkedHashSet<>();
        if (manual) {
            addSites(sites, origin, 2, 1);
            for (double d = 1.0; d <= range; d += 0.75) {
                addSites(sites, BlockPos.containing(eye.add(view.directionVector().scale(d))).below(), 1, 1);
            }
        } else {
            addSites(sites, origin, 4, 3);
            addSites(sites, target.blockPosition().below(), 3, 2);
        }
        if (previous != null && Objects.equals(previous.plan().targetId(), target == null ? null : target.getUUID())) {
            sites.add(previous.plan().support());
        }
        for (BlockPos support : sites) {
            Vec3 top = Vec3.atBottomCenterOf(support.above());
            if (eye.distanceToSqr(top) > (range + 0.8) * (range + 0.8)) continue;
            if (!manual && top.distanceToSqr(feet) > 25.0 && top.distanceToSqr(target.position()) > 25.0) continue;
            if (manual && !support.equals(hitSupport)) {
                Rotation place = Rotation.lookingAt(top, eye);
                Rotation shoot = Rotation.lookingAt(Vec3.atCenterOf(support.above()), eye);
                if (Math.min(view.angleTo(place), view.angleTo(shoot)) > correctionAngle.get()) continue;
            }
            Candidate candidate = crossbowAt(target, feet, weapon, flame, origin, support);
            if (candidate == null) continue;
            if (best == null || candidate.score() > best.score()) best = candidate;
            if (previous != null && previous.plan().support().equals(support)
                    && Objects.equals(previous.plan().targetId(), candidate.plan().targetId())) retained = candidate;
        }
        return stable(best, retained);
    }

    private Vec3 targetFeet(LivingEntity target) {
        AABB box = PositionExtrapolation.getBestForEntity(target).getBoxInTicks(predictTicks.get());
        return new Vec3(box.getCenter().x, box.minY, box.getCenter().z);
    }

    private Candidate crossbowAt(LivingEntity target, Vec3 feet, ItemStack weapon, boolean flame, BlockPos origin, BlockPos support) {
        BlockState rail = mc.level.getBlockState(support.above());
        if (!rail.canBeReplaced() && !rail.is(BlockTags.RAILS)) return null;
        MinecartTNT cart = rail.is(BlockTags.RAILS) ? cartAt(support.above()) : null;
        if (cart == null && !usableSupport(support)) return null;
        if (cart == null && occupied(support.above())) return null;
        if (cart == null && !hasCartItem()) return null;
        AABB box = cart == null ? InstaCartPlanner.cartBox(mc.level, support.above()) : cart.getBoundingBox();
        Rotation direct = Rotation.lookingAt(box.getCenter(), mc.player.getEyePosition()).normalize();
        Rotation preferred = target == null ? direct : Rotation.lookingAt(feet, mc.player.getEyePosition()).normalize();
        var shot = flame ? crossbowShot(weapon, box, cart, preferred, null) : null;
        if (flame && shot == null && target != null) shot = crossbowShot(weapon, box, cart, direct, null);
        if (flame && shot == null) return null;
        BlockPos fire = null;
        if (!flame) {
            Ignition ignition = findIgnition(support, weapon, box, cart, preferred);
            if (ignition == null) return null;
            fire = ignition.support();
            shot = ignition.shot();
        }
        double speed = shot.impactSpeed() + SPEED_MARGIN;
        Candidate candidate = score(new Plan(support.immutable(), fire, flame,
                target == null ? null : target.getUUID(), speed), shot.rotation(), target, feet, origin, speed);
        return candidate;
    }

    private Candidate score(Plan plan, Rotation aim, LivingEntity target, Vec3 feet, BlockPos origin, double speed) {
        MinecartTNT cart = cartAt(plan.support().above());
        Vec3 center = (cart == null ? InstaCartPlanner.cartBox(mc.level, plan.support().above()) : cart.getBoundingBox()).getCenter();
        float self = selfDamageAt(center, speed);
        if (!safeDamage(self)) return null;
        float damage = target == null ? 0 : ExplosionDamageUtil.getExplosionDamage(target, center, 4f, predictTicks.get(), false);
        if (target != null && damage < minDamage.get()) return null;
        double distance = Vec3.atCenterOf(origin).distanceToSqr(Vec3.atCenterOf(plan.support()));
        double score;
        if (target == null) {
            score = -distance * 1.5 - self * 0.1 - cameraRotation().angleTo(aim) * 0.08;
        } else {
            Rotation targetAim = Rotation.lookingAt(feet, mc.player.getEyePosition());
            score = damage - self * 0.25 - center.distanceTo(feet) * 1.5 - targetAim.angleTo(aim) * 0.08;
        }
        if (cart != null) score += 4.0;
        return new Candidate(plan, aim, damage, self, score);
    }

    private Candidate stable(Candidate best, Candidate retained) {
        return retained != null && (best == null || best.score() < retained.score() + 1.0) ? retained : best;
    }

    private boolean hasCartItem() {
        return InventorySwap.INSTANCE.findHotbar(s -> s.is(Items.TNT_MINECART)).found();
    }

    private boolean safeAt(BlockPos support, double speed) {
        if (!selfProtection.get()) return true;
        MinecartTNT cart = cartAt(support.above());
        Vec3 center = (cart == null ? InstaCartPlanner.cartBox(mc.level, support.above()) : cart.getBoundingBox()).getCenter();
        float damage = selfDamageAt(center, speed);
        return safeDamage(damage);
    }

    private boolean safeDamage(float damage) {
        return !selfProtection.get() || (maxSelfDamage.get() == 0f || damage <= maxSelfDamage.get())
                && ExplosionDamageRules.isSafe(mc.player, damage, false);
    }

    private float selfDamageAt(Vec3 center, double speed) {
        float current = InstaCartPlanner.estimatedSelfDamage(mc.player, center, speed, 0);
        if (selfPredictTicks.get() == 0) return current;
        return Math.max(current, InstaCartPlanner.estimatedSelfDamage(mc.player, center, speed, selfPredictTicks.get()));
    }

    private int minimumFlight(BlockPos support) {
        int interval = Math.max(1, (delay.get() + 49) / 50);
        return Math.max(1, (startDelay.get() + 49) / 50) + (isRail(support.above()) ? 1 : Math.max(2, interval + 1) + 1);
    }

    private boolean validateBow(BlockPos support, int ticks, Rotation rotation) {
        return usableSupport(support) && hasCartItem() && !occupied(support.above())
                && ProjectileAimSolver.validateBoxShot(mc.level, mc.player,
                InstaCartPlanner.cartBox(mc.level, support.above()), ticks, null, true,
                rotation, minimumFlight(support)) != null;
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || !render.get() || !worldReady() || ClientScreen.current(mc) != null
                || !mc.player.isAlive() || mc.player.isSpectator() || mc.player.containerMenu != mc.player.inventoryMenu) {
            clearRenderSite();
            return;
        }
        Plan displayed = null;
        Mode displayedMode = null;
        boolean active = stage != Stage.IDLE;
        if (active && mc.level == activeLevel && modeEnabled(activeMode)) {
            displayed = plan;
            displayedMode = activeMode;
        } else if (!active) {
            Preview manual = preview;
            Preview aura = auraPreview;
            boolean drawingBow = isBow() && mc.player.isUsingItem() && mc.player.getUseItem().is(Items.BOW);
            if (manual != null && manual.level() == mc.level && modeEnabled(manual.mode()) && manual.candidate() != null
                    && mc.player.tickCount - previewTick <= 1
                    && (manual.mode() == Mode.BOW ? drawingBow : !mc.player.isUsingItem() && isChargedCrossbow(mc.player.getMainHandItem()))) {
                displayed = manual.candidate().plan();
                displayedMode = manual.mode();
            } else if (!mc.player.isUsingItem() && isAura() && aura != null && aura.level() == mc.level
                    && aura.candidate() != null && mc.player.tickCount - auraPreviewTick <= 3
                    && (auraTrigger.get() == AuraTrigger.CONTINUOUS || pendingPop != null
                    && pendingPop.getUUID().equals(aura.candidate().plan().targetId()))
                    && auraSelection != null && (!totemCheck.get() || !ExplosionDamageRules.holdsTotem(auraSelection))) {
                displayed = aura.candidate().plan();
                displayedMode = Mode.CART_AURA;
            }
        }
        if (displayed == null) {
            clearRenderSite();
            return;
        }
        Vec3 site = Vec3.atBottomCenterOf(displayed.support().above()).add(0, 0.015, 0);
        if (renderedSite == null || renderedLevel != mc.level || renderedMode != displayedMode) renderedSite = site;
        else renderedSite = renderedSite.lerp(site, 1.0 - Math.exp(-18.0 * Math.max(0.0, FastFps.frameTiming().frameDeltaSeconds())));
        renderedLevel = mc.level;
        renderedMode = displayedMode;
        double x = renderedSite.x, y = renderedSite.y, z = renderedSite.z;
        int g = active ? 175 : 219, b = active ? 255 : 136;
        depthRenderer.quad(x - 0.5, y, z - 0.5, x - 0.5, y, z + 0.5,
                x + 0.5, y, z + 0.5, x + 0.5, y, z - 0.5, 104, g, b, 120);
    }

    private void clearRenderSite() {
        renderedSite = null;
        renderedLevel = null;
        renderedMode = null;
    }

    private List<Vec3> truncatePath(List<Vec3> points, AABB box) {
        for (int i = 1; i < points.size(); i++) {
            var hit = box.clip(points.get(i - 1), points.get(i));
            if (hit.isPresent()) {
                var clipped = new ArrayList<>(points.subList(0, i));
                clipped.add(hit.get());
                return List.copyOf(clipped);
            }
        }
        return points;
    }

    private record Ignition(BlockPos support, ProjectileAimSolver.Solution shot) { }

    private Ignition findIgnition(BlockPos support, ItemStack crossbow, AABB box, Entity cart, Rotation aim) {
        Ignition best = null;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos candidate = support.relative(direction);
            if (!mc.level.getBlockState(candidate).isSolidRender()) continue;
            BlockState fire = mc.level.getBlockState(candidate.above());
            if (!fire.canBeReplaced() && !fire.is(Blocks.FIRE)) continue;
            if (!fire.is(Blocks.FIRE) && !InventorySwap.INSTANCE.findHotbar(s -> s.is(Items.FLINT_AND_STEEL)).found()) continue;
            if (!fire.is(Blocks.FIRE) && !Blocks.FIRE.defaultBlockState().canSurvive(mc.level, candidate.above())) continue;
            if (!fire.is(Blocks.FIRE) && supportAimPoint(candidate) == null) continue;
            var shot = crossbowShot(crossbow, box, cart, aim, candidate.above());
            if (shot != null && (best == null || aim.angleTo(shot.rotation()) < aim.angleTo(best.shot().rotation()))) {
                best = new Ignition(candidate.immutable(), shot);
            }
        }
        return best;
    }

    private ProjectileAimSolver.Solution crossbowShot(ItemStack crossbow, AABB box, Entity cart,
                                                       Rotation preferred, BlockPos fire) {
        if (preferred == null) preferred = Rotation.lookingAt(box.getCenter(), mc.player.getEyePosition());
        var solved = ProjectileAimSolver.forCrossbowBox(mc.level, mc.player, crossbow, box, cart, preferred);
        if (solved != null) {
            var checked = checkedCrossbowShot(crossbow, box, cart, solved.rotation(), fire);
            if (checked != null) return checked;
        }
        Vec3 eye = mc.player.getEyePosition().add(0, -0.1, 0);
        Vec3 center = box.getCenter();
        ProjectileAimSolver.Solution best = null;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = -1; y <= 1; y++) {
            Vec3 point = center.add(x * (box.maxX - box.minX) * 0.3,
                    y * (box.maxY - box.minY) * 0.3, z * (box.maxZ - box.minZ) * 0.3);
            var checked = checkedCrossbowShot(crossbow, box, cart, Rotation.lookingAt(point, eye), fire);
            if (checked != null && (best == null || preferred.angleTo(checked.rotation()) < preferred.angleTo(best.rotation()))) {
                best = checked;
            }
        }
        return best;
    }

    private ProjectileAimSolver.Solution checkedCrossbowShot(ItemStack crossbow, AABB box, Entity cart,
                                                              Rotation aim, BlockPos fire) {
        if (aim == null) return null;
        var shot = ProjectileAimSolver.validateCrossbowBox(mc.level, mc.player, crossbow, box, cart, aim.normalize());
        return shot != null && (fire == null || crossesFire(crossbow, shot.rotation(), box, cart, fire)) ? shot : null;
    }

    private boolean crossesFire(ItemStack crossbow, Rotation aim, AABB cartBox, Entity cart, BlockPos fire) {
        var trace = ProjectileAimSolver.traceCrossbow(mc.level, mc.player, crossbow, aim, cart);
        return trace != null && pathCrosses(truncatePath(trace.points(), cartBox), fire);
    }

    private boolean pathCrosses(List<Vec3> path, BlockPos cell) {
        AABB box = new AABB(cell);
        for (int i = 1; i < path.size(); i++) {
            if (box.contains(path.get(i - 1)) || box.clip(path.get(i - 1), path.get(i)).isPresent()) return true;
        }
        return false;
    }

    private LivingEntity resolveTarget(UUID uuid) {
        if (uuid == null || mc.level == null) return null;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity target && target.getUUID().equals(uuid)) return target;
        }
        return null;
    }

    private boolean targetStillValid(UUID uuid) {
        LivingEntity target = resolveTarget(uuid);
        return eligible(target) && TargetingUtil.distanceToEntityBoxSq(mc.player.getEyePosition(), target) <= targetRange.get() * targetRange.get();
    }

    private boolean damageStillValid(Plan plan) {
        if (plan.targetId() == null) return true;
        LivingEntity target = resolveTarget(plan.targetId());
        return target != null && ExplosionDamageUtil.getExplosionDamage(target,
                InstaCartPlanner.cartBox(mc.level, plan.support().above()).getCenter(), 4f, predictTicks.get(), false) >= minDamage.get();
    }

    private boolean eligible(LivingEntity target) {
        return target != null && TargetingUtil.matchesFilters(mc, target, targets);
    }

    private MinecartTNT cartAt(BlockPos rail) {
        return mc.level.getEntitiesOfClass(MinecartTNT.class, new AABB(rail).inflate(0.2, 0.6, 0.2),
                cart -> cart.isAlive() && cart.blockPosition().equals(rail)).stream().findFirst().orElse(null);
    }

    private boolean hasCart(BlockPos rail) {
        return cartAt(rail) != null;
    }

    private boolean occupied(BlockPos rail) {
        return !mc.level.getEntitiesOfClass(AbstractMinecart.class, new AABB(rail).inflate(0.2, 0.6, 0.2),
                cart -> cart.isAlive() && cart.blockPosition().equals(rail)).isEmpty();
    }

    private SlotResult loadedCrossbow() {
        return InventorySwap.INSTANCE.findHotbar(InstaCart::isChargedCrossbow);
    }

    private static boolean isChargedCrossbow(ItemStack stack) {
        var charged = stack.get(DataComponents.CHARGED_PROJECTILES);
        return stack.is(Items.CROSSBOW) && charged != null && !charged.isEmpty()
                && charged.itemCopies().noneMatch(projectile -> projectile.is(Items.FIREWORK_ROCKET));
    }

    private static boolean isRailItem(ItemStack stack) {
        return stack.is(Items.RAIL) || stack.is(Items.POWERED_RAIL)
                || stack.is(Items.DETECTOR_RAIL) || stack.is(Items.ACTIVATOR_RAIL);
    }

    private boolean isRail(BlockPos pos) {
        return mc.level.getBlockState(pos).is(BlockTags.RAILS);
    }

    private boolean canReach(Vec3 location) {
        if (mc.player == null) return false;
        double reach = Math.min(CART_REACH, mc.player.blockInteractionRange());
        return BlockInteractionPipeline.pointWithinReach(mc.player, location, reach);
    }

    private Vec3 supportAimPoint(BlockPos support) {
        if (!FaceVisibility.isVisible(mc.player, support, Direction.UP)) return null;
        double range = Math.min(CART_REACH, mc.player.blockInteractionRange());
        Vec3 center = Vec3.atBottomCenterOf(support.above());
        Rotation aim = Rotation.lookingAt(center, mc.player.getEyePosition());
        BlockHitResult hit = BlockInteractionPipeline.trace(mc.player, aim, range);
        if (matchesHit(hit, support, Direction.UP) && canReach(hit.getLocation())) return hit.getLocation();
        var resolved = BlockAimResolver.resolve(mc.player, mc.level, support, Direction.UP, range, null);
        return resolved != null && resolved.face() == Direction.UP && canReach(resolved.point()) ? resolved.point() : null;
    }

    private Vec3 railAimPoint(BlockPos rail) {
        double range = Math.min(CART_REACH, mc.player.blockInteractionRange());
        Vec3 center = Vec3.atBottomCenterOf(rail).add(0, 0.0625, 0);
        Rotation aim = Rotation.lookingAt(center, mc.player.getEyePosition());
        BlockHitResult hit = BlockInteractionPipeline.trace(mc.player, aim, range);
        if (matchesHit(hit, rail, null)) return hit.getLocation();
        var resolved = BlockAimResolver.resolve(mc.player, mc.level, rail, Direction.UP, range, null);
        return resolved == null ? null : resolved.point();
    }

    private BlockHitResult alignedHit(BlockPos block, Direction face) {
        double range = Math.min(CART_REACH, mc.player.blockInteractionRange());
        RotationManager rotations = RotationManager.INSTANCE;
        BlockHitResult serverHit = BlockInteractionPipeline.trace(mc.player, FaceVisibility.serverEyePosition(mc.player),
                rotations.getServerRotation(), range);
        BlockHitResult currentHit = BlockInteractionPipeline.trace(mc.player, rotations.getCurrentRotation(), range);
        if (!matchesHit(serverHit, block, face) || !matchesHit(currentHit, block, face)) return null;
        return serverHit;
    }

    private boolean matchesHit(BlockHitResult hit, BlockPos block, Direction face) {
        return hit != null && hit.getType() == HitResult.Type.BLOCK && block.equals(hit.getBlockPos())
                && (face == null || hit.getDirection() == face);
    }

    private boolean worldReady() {
        return mc.player != null && mc.level != null && mc.gameMode != null && mc.getConnection() != null;
    }

    private boolean isAura() {
        return modes.get(OPTION_CART_AURA);
    }

    private boolean isBow() {
        return modes.get(OPTION_BOW);
    }

    private boolean isCrossbow() {
        return modes.get(OPTION_CROSSBOW);
    }

    private boolean modeEnabled(Mode mode) {
        return mode != null && switch (mode) {
            case BOW -> isBow();
            case CROSSBOW -> isCrossbow();
            case CART_AURA -> isAura();
        };
    }

    private void abort() {
        if (plan != null && activeMode == Mode.CART_AURA && mc.level == activeLevel && mc.player != null
                && (stage == Stage.WAIT_CART || hasCart(plan.support().above()))) {
            if (recovery == null || !recovery.plan().support().equals(plan.support())) {
                recovery = new Recovery(activeLevel, plan, mc.player.tickCount + 100);
            }
            nextRecoveryTick = mc.player.tickCount + 5;
        }
        reset();
    }

    private boolean resumeAura() {
        if (recovery == null) return false;
        if (!isAura() || recovery.level() != mc.level || mc.player.tickCount > recovery.expires()) {
            recovery = null;
            return false;
        }
        if (mc.player.tickCount < nextRecoveryTick) return true;
        nextRecoveryTick = mc.player.tickCount + 5;
        Plan pending = recovery.plan();
        if (!hasCart(pending.support().above())) {
            if (recovery.expires() - mc.player.tickCount > 85) return true;
            recovery = null;
            return false;
        }
        LivingEntity target = resolveTarget(pending.targetId());
        if (!targetStillValid(pending.targetId())) {
            recovery = null;
            return false;
        }
        if (totemCheck.get() && ExplosionDamageRules.holdsTotem(target)) {
            return true;
        }
        SlotResult weapon = loadedCrossbow();
        if (!weapon.found()) {
            return true;
        }
        boolean flame = EnchantUtil.level(mc.level, Enchantments.FLAME, weapon.stack()) > 0;
        Candidate candidate = crossbowAt(target, targetFeet(target), weapon.stack(), flame, pending.support(), pending.support());
        if (candidate != null) {
            crossbowAim = candidate.aim();
            start(candidate.plan(), Mode.CART_AURA, 0);
        }
        return true;
    }

    private void finish() {
        if (recovery != null && plan != null && recovery.plan().support().equals(plan.support())) recovery = null;
        LivingEntity previousTarget = auraSelection;
        reset();
        if (isAura() && eligible(previousTarget)) auraSelection = previousTarget;
    }

    private void reset() {
        if (swapBack.get() && originalSlot >= 0 && worldReady() && mc.level == activeLevel
                && mc.player.getUUID().equals(activePlayer)) {
            InventorySwap.INSTANCE.restoreHotbar(originalSlot);
        }
        RotationManager.INSTANCE.release(this);
        stage = Stage.IDLE;
        plan = null;
        activeMode = null;
        activeLevel = null;
        activePlayer = null;
        requestedRotation = null;
        requestedStage = null;
        bowUseTicks = 0;
        bowImpactDeadline = Integer.MAX_VALUE;
        originalSlot = -1;
        nextActionNanos = 0L;
        preview = null;
        auraPreview = null;
        previewTick = Integer.MIN_VALUE;
        auraPreviewTick = Integer.MIN_VALUE;
        lockedShot = null;
        releaseHoldTick = -1;
        releaseAuthorized = false;
        releaseCamera = null;
        crossbowAim = null;
        auraSelection = null;
        clearPendingPop();
        TargetManager.clear(this);
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
    }
}
