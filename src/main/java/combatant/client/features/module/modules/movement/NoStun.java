/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;
import java.util.ArrayList;
import java.util.Comparator;
import combatant.client.config.SettingId;
import java.util.List;
import java.util.function.Predicate;
import combatant.client.automation.ActionPriority;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.events.impl.SlimeStepEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.EventCollision;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.ItemUseInputMultiplierEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.PlayerJumpEvent;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.gui.hud.gauges.GaugeRegistry;
import combatant.client.features.gui.hud.gauges.GaugeConnect;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.Freecam;
import combatant.client.mixins.accessors.ClientLevelAccessor;
import combatant.client.mixins.accessors.EntityAccessor;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.interaction.BlockAimResolver;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.combat.AttackUtil;
import combatant.client.util.item.FoodUtil;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.player.BreakSpeedUtil;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.phys.BlockHitResult;


@ModuleInfo(
        id = "nostun",
        displayName = "NoStun",
        aliases = {"NoWeb"},
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.BASIC,
        description = "module.nostun.description")
public class NoStun extends Module {
    @EventHandler
    private void onSlimeStep(SlimeStepEvent event) {
        if (event != null && isEnabled() && isEnvBlockEnabled(ENV_SLIME)) {
            event.cancel();
        }
    }


    private static final float DEFAULT_SLIPPERINESS = 0.6F;
    private static final float DEFAULT_VELOCITY_MULTIPLIER = 1.0F;
    private static final double VULCAN_297_WEB_BUFFER_MAX = 7.0;
    private static final double VULCAN_297_WEB_BUFFER_DECAY = 0.15;
    private static final double VULCAN_297_WEB_FULL_COST = 1.0;
    private static final double VULCAN_297_SPEED_E_BUFFER_MAX = 2.0;
    private static final double VULCAN_297_SPEED_E_BUFFER_DECAY = 0.025;
    private static final int VULCAN_297_SLOWNESS_JUMP_WINDOW_TICKS = 5;
    private static final double VULCAN_297_SLOWNESS_EXEMPT_RATIO = 1.0;
    private static final double GRIM_WEB_BOX_DEFLATE = 1.0E-4;
    private static final double GRIM_WEB_BOX_INFLATE = 0.05;
    private static final int GRIM_WEB_BREAK_DELAY_PROTECTION_TICKS = 10;
    private static final int GRIM_WEB_ROTATION_PRIORITY = ActionPriority.UTILITY;
    private static final int WEB_DELAY_TOOL_LEASE_TICKS = 3;
    private static final Identifier SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID = Identifier.withDefaultNamespace("effect.slowness");
    private static final String SETTING_MODE = "mode";
    private static final String SETTING_FUNCTIONS = "functions";
    private static final String SETTING_ENV_BLOCKS = "env_blocks";
    private static final String SETTING_DEBUFFS = "debuffs";
    private static final String SETTING_EAT_SPEED = "eat_speed";
    private static final String SETTING_VULCAN_WEB_RATIO = "vulcan297_web_ratio";
    private static final String SETTING_VULCAN_SOUL_RATIO = "vulcan297_soul_sand_ratio";
    private static final String SETTING_WEB_DELAY_BUDGET = "web_delay_budget_ms";
    private static final BooleanGroupValue.Member FN_USE_SPEED = BooleanGroupValue.Member.of("use_speed", true);
    private static final BooleanGroupValue.Member FN_ENV_BLOCKS = BooleanGroupValue.Member.of("env_blocks", true);
    private static final BooleanGroupValue.Member FN_NO_HURT_STUN = BooleanGroupValue.Member.of("no_hurt_stun", true);
    private static final BooleanGroupValue.Member FN_DEBUFFS = BooleanGroupValue.Member.of("debuffs", true);
    private static final BooleanGroupValue.Member ENV_WEB = BooleanGroupValue.Member.of("web", true);
    private static final BooleanGroupValue.Member ENV_HONEY = BooleanGroupValue.Member.of("honey", true);
    private static final BooleanGroupValue.Member ENV_SLIME = BooleanGroupValue.Member.of("slime", true);
    private static final BooleanGroupValue.Member ENV_SOUL = BooleanGroupValue.Member.of("soul_sand", true);
    private static final BooleanGroupValue.Member ENV_BERRY = BooleanGroupValue.Member.of("sweet_berry", true);
    private static final BooleanGroupValue.Member DEBUFF_SLOWNESS = BooleanGroupValue.Member.of("slowness", true);
    private static final BooleanGroupValue.Member DEBUFF_BLINDNESS = BooleanGroupValue.Member.of("blindness", true);
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_MODE) private final EnumValue<Mode> mode =
            new EnumValue<>("noStunMode", Mode.NORMAL, Mode.values());
    @SettingId(SETTING_FUNCTIONS) private final BooleanGroupValue functions =
            new BooleanGroupValue("noStunFunctions", defaultFunctions());
    @SettingId(SETTING_ENV_BLOCKS) private final BooleanGroupValue envBlocks =
            new BooleanGroupValue("noStunEnvBlocks", defaultEnvBlocks()).visibleWhen(() -> functions.get(FN_ENV_BLOCKS));
    @SettingId(SETTING_VULCAN_WEB_RATIO) private final NumberValue<Double> vulcan297WebRatio =
            new NumberValue<Double>("noStunVulcan297WebRatio", 0.35, 0.0, 1.0).visibleWhen(() -> functions.get(FN_ENV_BLOCKS) && envBlocks.get(ENV_WEB) && isVulcan297());
    @SettingId(SETTING_VULCAN_SOUL_RATIO) private final NumberValue<Double> vulcan297SoulSandRatio =
            new NumberValue<Double>("noStunVulcan297SoulSandRatio", 0.35, 0.0, 1.0).visibleWhen(() -> functions.get(FN_ENV_BLOCKS) && envBlocks.get(ENV_SOUL) && isVulcan297());
    @SettingId(SETTING_DEBUFFS) private final BooleanGroupValue debuffs =
            new BooleanGroupValue("noStunDebuffs", defaultDebuffs()).visibleWhen(() -> functions.get(FN_DEBUFFS) && allowsClientMovementOverride(mode.get()));
    @SettingId(SETTING_EAT_SPEED) private final NumberValue<Double> eatSpeed =
            new NumberValue<Double>("noStunEatSpeed", 0.0, 0.0, 1.0)
                    .visibleWhen(() -> functions.get(FN_USE_SPEED) && allowsClientMovementOverride(mode.get()));
    @SettingId(SETTING_WEB_DELAY_BUDGET) private final NumberValue<Integer> webDelayBudgetMs =
            new NumberValue<Integer>("noStunWebDelayBudgetMs", 650, 0, 1000)
                    .visibleWhen(() -> mode.get() == Mode.WEB_DELAY);
    private double vulcan297WebBudget;
    private int vulcan297LastWebChargeAge = -1;
    private int vulcan297LastWebDecayAge = -1;
    private int vulcan297WebDecisionAge = -1;
    private boolean vulcan297FullWebSpeed;
    private double vulcan297SlownessSpeedEBuffer;
    private int vulcan297SlownessJumpTicks;
    private int vulcan297LastSlownessDecisionAge = -1;
    private double vulcan297LastSlownessRatio;
    private BlockPos grimWebTarget;
    private final NoStunWebPacketDelay webDelay = new NoStunWebPacketDelay();
    private int lastForeignDigTick = Integer.MIN_VALUE;
    private boolean webDelaySendingOwnAction;
    private int lastGrimWebTick = Integer.MIN_VALUE;
    private int grimWebBreakFinishedTick = Integer.MIN_VALUE;
    private int grimNoSlowLastTick = Integer.MIN_VALUE;
    private boolean grimNoSlowLastBoosted;
    private Input lastHurtInput;

    private static double blend(double ratio, double vanilla, double normalized) {
        return Mth.lerp(Math.clamp(ratio, 0.0, 1.0), vanilla, normalized);
    }

    public static BooleanGroupValue.Member fnUseSpeed() {
        return FN_USE_SPEED;
    }

    public static BooleanGroupValue.Member fnEnvBlocks() {
        return FN_ENV_BLOCKS;
    }

    public static BooleanGroupValue.Member fnNoHurtStun() {
        return FN_NO_HURT_STUN;
    }

    public static BooleanGroupValue.Member fnDebuffs() {
        return FN_DEBUFFS;
    }

    public static BooleanGroupValue.Member envWeb() {
        return ENV_WEB;
    }

    public static BooleanGroupValue.Member envHoney() {
        return ENV_HONEY;
    }

    public static BooleanGroupValue.Member envSlime() {
        return ENV_SLIME;
    }

    public static BooleanGroupValue.Member envSoulSand() {
        return ENV_SOUL;
    }

    public static BooleanGroupValue.Member envBerry() {
        return ENV_BERRY;
    }

    private static List<BooleanGroupValue.Member> defaultFunctions() {
        return List.of(FN_USE_SPEED, FN_ENV_BLOCKS, FN_NO_HURT_STUN, FN_DEBUFFS);
    }

    private static List<BooleanGroupValue.Member> defaultEnvBlocks() {
        return List.of(ENV_WEB, ENV_HONEY, ENV_SLIME, ENV_BERRY, ENV_SOUL);
    }

    private static List<BooleanGroupValue.Member> defaultDebuffs() {
        return List.of(DEBUFF_SLOWNESS, DEBUFF_BLINDNESS);
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        if (event != null && event.isJump() && shouldBlockWebJump()) {
            event.setJump(false);
        }
    }

    @EventHandler
    private void onItemUseInputMultiplier(ItemUseInputMultiplierEvent event) {
        if (event == null) return;
        LocalPlayer player = event.getPlayer();
        if (isGrimUseSpeedActive(player)) {
            if (shouldBoostGrimNoSlowTick(player.tickCount)) {
                event.setMultiplier(1.0F);
            }
            return;
        }
        if (!isUseSpeedActive(player)) return;
        event.setMultiplier(itemUseMultiplier(event.getMultiplier(), getEatSpeed01()));
    }

    static float itemUseMultiplier(float vanilla, float speed) {
        if (!Float.isFinite(speed) || speed <= 0.0F || vanilla >= 1.0F) return vanilla;
        return Mth.lerp(Math.min(speed, 1.0F), vanilla, 1.0F);
    }

    @EventHandler
    private void onPlayerJump(PlayerJumpEvent event) {
        if (event == null || mc == null) return;
        if (shouldBlockWebJump()) {
            event.cancel();
            return;
        }

        if (shouldUseVulcan297SlownessLogic(mc.player)) {
            vulcan297SlownessJumpTicks = VULCAN_297_SLOWNESS_JUMP_WINDOW_TICKS;
        }
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled() || !isActivePlayer(mc != null ? mc.player : null)) {
            resetRuntimeState();
            return;
        }
        if (!isGrimWebBreakEnabled() || mc.player.isUsingItem()) {
            stopGrimWebMining();
        }
        if (mode.get() == Mode.WEB_DELAY) {
            webDelay.prune(mc.player.tickCount);
        } else {
            if (webDelay.hasSessionState()) clearWebDelayOwnership();
            webDelay.reset();
        }
        if (!isGrimUseSpeedActive(mc.player)) {
            resetGrimNoSlowState();
        }
        if (!isVulcan297()) {
            GaugeRegistry.removeOwner("nostun");
            resetVulcan297WebBudget();
            resetVulcan297SlownessSpeedEBuffer();
            return;
        }

        if (!isEnvBlockEnabled(ENV_WEB)) {
            resetVulcan297WebBudget();
        } else if (!isInsideWeb(mc.player)) {
            decayVulcan297WebBudget();
            vulcan297LastWebChargeAge = -1;
        }

        if (vulcan297SlownessJumpTicks > 0) {
            vulcan297SlownessJumpTicks--;
        }
        if (!shouldUseVulcan297SlownessLogic(mc.player)) {
            resetVulcan297SlownessSpeedEBuffer();
        }
        GaugeRegistry.updateAnnotated("nostun", this);
    }

    @GaugeConnect(id = "web", labelKey = "hud.gauges.nostun.web",
            readiness = GaugeRegistry.Readiness.THRESHOLD, hideAfterMillis = 1000)
    private GaugeRegistry.Sample webGauge() {
        if (!functions.get(FN_ENV_BLOCKS) || !envBlocks.get(ENV_WEB)) return null;
        float available = (float) (1.0 - vulcan297WebBudget / VULCAN_297_WEB_BUFFER_MAX);
        return new GaugeRegistry.Sample(available, canUseVulcan297WebBurst(),
                vulcan297WebBudget > .001f, GaugeRegistry.Flow.FILL, "",
                GaugeRegistry.consumptionThreshold(VULCAN_297_WEB_BUFFER_MAX,
                        VULCAN_297_WEB_BUFFER_MAX, VULCAN_297_WEB_FULL_COST));
    }

    @GaugeConnect(id = "slowness", labelKey = "hud.gauges.nostun.slowness",
            readiness = GaugeRegistry.Readiness.CONTINUOUS, hideAfterMillis = 1000)
    private GaugeRegistry.Sample slownessGauge() {
        if (mc == null || !shouldUseVulcan297SlownessLogic(mc.player)) return null;
        float available = (float) (1.0 - vulcan297SlownessSpeedEBuffer / VULCAN_297_SPEED_E_BUFFER_MAX);
        return new GaugeRegistry.Sample(available,
                vulcan297SlownessSpeedEBuffer < VULCAN_297_SPEED_E_BUFFER_MAX,
                vulcan297SlownessSpeedEBuffer > .001f, GaugeRegistry.Flow.FILL, "");
    }

    @EventHandler
    private void onCollision(EventCollision event) {
        if (event != null && shouldMakeWebSolidWhileGliding(event.getState(), event.getPos())) {
            event.setState(Blocks.BARRIER.defaultBlockState());
        }
    }

    @EventHandler
    private void onWebPacketSend(PacketEvent.Send event) {
        if (event == null || event.isCancelled() || webDelaySendingOwnAction) return;
        if (mode.get() != Mode.WEB_DELAY || mc == null || mc.player == null) return;
        if (!(event.getPacket() instanceof ServerboundPlayerActionPacket action)) return;
        switch (action.getAction()) {
            case START_DESTROY_BLOCK, STOP_DESTROY_BLOCK, ABORT_DESTROY_BLOCK -> {
                lastForeignDigTick = mc.player.tickCount;
                if (webDelay.hasActiveBreak() || grimWebTarget != null) {
                    clearWebDelayOwnership();
                }
            }
            default -> {
            }
        }
    }

    @EventHandler
    private void onWebPacketReceived(PacketEvent.ReceivePost event) {
        if (event == null || mode.get() != Mode.WEB_DELAY) return;
        Packet<?> packet = event.getPacket();
        if (packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundLoginPacket) {
            resetWebDelayRuntime();
            return;
        }
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null) return;
        int tick = player.tickCount;
        if (NoStunWebPacketDelay.invalidatesAim(packet, player.getId())) {
            invalidateWebDelaySession();
            return;
        }
        if (packet instanceof ClientboundBlockChangedAckPacket ack) {
            if (mc.level != null) {
                webDelay.acknowledge(ack.sequence(), tick,
                        pos -> mc.level.getBlockState(pos).is(Blocks.COBWEB));
            }
            return;
        }
        if (packet instanceof ClientboundBlockUpdatePacket update) {
            handleWebBlockUpdate(update.getPos(), update.getBlockState().is(Blocks.COBWEB), tick);
            return;
        }
        if (packet instanceof ClientboundSectionBlocksUpdatePacket section) {
            section.runUpdates((pos, state) -> handleWebBlockUpdate(pos, state.is(Blocks.COBWEB), tick));
        }
    }

    @EventHandler
    private void onRotationUpdate(RotationUpdateEvent event) {
        if (event == null || event.getType() == RotationUpdateEvent.Type.RESOLVED) {
            return;
        }
        if (!canRunGrimWebBreak()) {
            stopGrimWebMining();
            return;
        }

        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        double range = Math.max(0.0, player.blockInteractionRange());
        if (!Double.isFinite(range) || range <= 0.0) {
            stopGrimWebMining();
            return;
        }

        if (mode.get() == Mode.WEB_DELAY) {
            int tick = player.tickCount;
            if (event.getType() == RotationUpdateEvent.Type.PRE) {
                prepareWebDelay(player, level, range, tick);
            } else if (event.getType() == RotationUpdateEvent.Type.POST) {
                executeWebDelay(player, level, range, tick);
            }
            return;
        }

        if (event.getType() == RotationUpdateEvent.Type.PRE) {
            noteGrimWebBreakFinished(player, level);
            if (grimWebTarget == null && !webPacketWindowOpen()) return;
            BlockPos target = resolveGrimWebTarget(player, level, grimWebTarget, range);
            if (target == null) {
                stopGrimWebMining();
                return;
            }
            BlockAimResolver.Aim aim = BlockInteractionPipeline.INSTANCE.resolveMiningAim(
                    this, player, level, target, null, range);
            if (aim == null) {
                stopGrimWebMining();
                return;
            }
            grimWebTarget = target;
            BlockInteractionPipeline.INSTANCE.rotateTo(this, aim.point(), grimWebRotationPlan(), null);
            return;
        }

        if (event.getType() == RotationUpdateEvent.Type.POST) {
            if (grimWebTarget == null || !isGrimWebCandidate(player, level, grimWebTarget, true)) {
                stopGrimWebMining();
                return;
            }
            if (!claimGrimWebTick(player.tickCount)) return;
            if (!webPacketWindowOpen()) return;
            try {
                BlockInteractionPipeline.INSTANCE.mine(this, grimWebTarget, null, grimWebMiningPlan(range));
            } catch (RuntimeException failure) {
                stopGrimWebMining();
                throw failure;
            }
            // Record a predicted finish even if item use or a screen interrupts the next PRE.
            noteGrimWebBreakFinished(player, level);
        }
    }

    private static boolean webPacketWindowOpen() {
        PacketWindow window = PacketWindow.INSTANCE;
        return grimWebActionsAllowed(window.isPostMovement(),
                window.actionAllowed(InventoryActionKind.BLOCK_BREAK),
                window.actionAllowed(InventoryActionKind.SWING))
                && !BlinkManager.INSTANCE.hasQueuedOutgoing();
    }

    boolean claimGrimWebTick(int tick) {
        if (lastGrimWebTick == tick) return false;
        lastGrimWebTick = tick;
        return true;
    }

    private void prepareWebDelay(LocalPlayer player, ClientLevel level, double range, int tick) {
        webDelay.prune(tick);
        BlockPos active = webDelay.activeTarget();
        BlockPos target = active != null ? active : grimWebTarget;
        if (target != null && !isWebDelayTargetValid(player, level, target, range, tick)) {
            clearWebDelayOwnership();
            target = null;
        }
        if (target == null) {
            if (!isMovingForWebDelay(player)) return;
            target = resolveWebDelayTarget(player, level, range, tick);
            if (target == null) return;
            grimWebTarget = target;
        }
        BlockAimResolver.Aim aim = BlockInteractionPipeline.INSTANCE.resolveMiningAim(
                this, player, level, target, null, range);
        if (aim == null) return;
        BlockInteractionPipeline.INSTANCE.rotateTo(this, aim.point(), grimWebRotationPlan(), null);
    }

    private void executeWebDelay(LocalPlayer player, ClientLevel level, double range, int tick) {
        webDelay.prune(tick);
        BlockPos target = webDelay.hasActiveBreak() ? webDelay.activeTarget() : grimWebTarget;
        if (target == null) return;
        if (!level.getBlockState(target).is(Blocks.COBWEB) || webDelay.isPendingClear(target)) {
            clearWebDelayOwnership();
            return;
        }
        boolean active = webDelay.hasActiveBreak();
        if (!active) {
            if (!isWebDelayTargetValid(player, level, target, range, tick)) {
                clearWebDelayOwnership();
                return;
            }
        } else {
            if (webDelay.isRejected(target, tick)) {
                clearWebDelayOwnership();
                return;
            }
            if (!isMovingForWebDelay(player)
                    && !player.getBoundingBox().inflate(0.05).intersects(new AABB(target))) {
                clearWebDelayOwnership();
                return;
            }
        }
        if (lastForeignDigTick == tick || !webPacketWindowOpen()) return;
        Direction face = resolveWebDelayFace(player, level, target, range);
        if (face == null) {
            if (active && !isWebDelayWithinReach(player, target, range)) {
                clearWebDelayOwnership();
            }
            return;
        }
        if (active) {
            continueWebDelayBreak(player, level, target, face, range, tick);
        } else {
            startWebDelayBreak(player, level, target, face, tick);
        }
    }

    private boolean isWebDelayTargetValid(LocalPlayer player, ClientLevel level, BlockPos pos,
                                          double range, int tick) {
        if (player == null || level == null || pos == null) return false;
        if (!level.getBlockState(pos).is(Blocks.COBWEB)) return false;
        if (webDelay.isPendingClear(pos) || webDelay.isRejected(pos, tick)) return false;
        if (webDelay.hasActiveBreak() && pos.equals(webDelay.activeTarget())) {
            return isWebDelayWithinReach(player, pos, range);
        }
        if (!isMovingForWebDelay(player)) return false;
        return webDelaySearchBox(player).intersects(new AABB(pos)) && isWebDelayWithinReach(player, pos, range);
    }

    private BlockPos resolveWebDelayTarget(LocalPlayer player, ClientLevel level, double range, int tick) {
        Predicate<BlockPos> isWeb = pos -> level.getBlockState(pos).is(Blocks.COBWEB)
                && !webDelay.isPendingClear(pos)
                && !webDelay.isRejected(pos, tick);
        List<BlockPos> candidates = collectIntersectingWebPositions(webDelaySearchBox(player), isWeb);
        if (candidates.isEmpty()) return null;
        AABB contact = webDelayContactBox(player);
        AABB playerBox = player.getBoundingBox().inflate(0.05);
        Vec3 velocity = player.getDeltaMovement();
        Vec3 wish = webDelayWishDirection(player);
        Vec3 intent = velocity.scale(2.0).add(wish);
        Vec3 predicted = player.position().add(velocity.scale(2.0)).add(wish);
        candidates.sort(Comparator
                .comparingInt((BlockPos pos) -> contact.intersects(new AABB(pos)) ? 0 : 1)
                .thenComparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(predicted)));
        for (BlockPos candidate : candidates) {
            if (!isWeb.test(candidate)) continue;
            if (!playerBox.intersects(new AABB(candidate)) && intent.lengthSqr() > 1.0E-6) {
                double dx = candidate.getX() + 0.5 - player.getX();
                double dz = candidate.getZ() + 0.5 - player.getZ();
                if (dx * intent.x + dz * intent.z < -0.5) continue;
            }
            if (BlockInteractionPipeline.INSTANCE.resolveMiningAim(
                    this, player, level, candidate, null, range) != null) {
                return candidate;
            }
        }
        return null;
    }

    private AABB webDelaySearchBox(LocalPlayer player) {
        Vec3 velocity = player.getDeltaMovement();
        Vec3 wish = webDelayWishDirection(player);
        double speed = Math.hypot(velocity.x, velocity.z);
        double lookAhead = Math.clamp(1.0 + speed * 5.0, 1.0, 3.5);
        double shiftX = velocity.x * 2.5 + wish.x * lookAhead * 0.5;
        double shiftZ = velocity.z * 2.5 + wish.z * lookAhead * 0.5;
        return player.getBoundingBox().move(shiftX, 0.0, shiftZ).inflate(0.85, 0.85, 0.85);
    }

    private AABB webDelayContactBox(LocalPlayer player) {
        Vec3 velocity = player.getDeltaMovement();
        Vec3 wish = webDelayWishDirection(player);
        return player.getBoundingBox()
                .expandTowards(velocity.x + wish.x * 0.35, velocity.y, velocity.z + wish.z * 0.35)
                .inflate(0.12, 0.08, 0.12);
    }

    private static Vec3 webDelayWishDirection(LocalPlayer player) {
        Input input = player.input != null ? player.input.keyPresses : null;
        if (input == null) return Vec3.ZERO;
        float forward = (input.forward() ? 1.0F : 0.0F) - (input.backward() ? 1.0F : 0.0F);
        float strafe = (input.left() ? 1.0F : 0.0F) - (input.right() ? 1.0F : 0.0F);
        if (forward == 0.0F && strafe == 0.0F) return Vec3.ZERO;
        double yaw = Math.toRadians(player.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        double x = strafe * cos - forward * sin;
        double z = forward * cos + strafe * sin;
        double length = Math.hypot(x, z);
        return length < 1.0E-6 ? Vec3.ZERO : new Vec3(x / length, 0.0, z / length);
    }

    private boolean isMovingForWebDelay(LocalPlayer player) {
        if (player == null) return false;
        Input input = player.input != null ? player.input.keyPresses : null;
        if (input != null && (input.forward() || input.backward() || input.left()
                || input.right() || input.jump())) {
            return true;
        }
        Vec3 velocity = player.getDeltaMovement();
        return Math.abs(velocity.x) > 0.02 || Math.abs(velocity.z) > 0.02
                || !player.onGround() || Math.abs(velocity.y) > 0.02;
    }

    private Direction resolveWebDelayFace(LocalPlayer player, ClientLevel level, BlockPos target, double range) {
        BlockAimResolver.Aim aim = BlockInteractionPipeline.INSTANCE.resolveMiningAim(
                this, player, level, target, null, range);
        if (aim == null) return null;
        RotationManager manager = RotationManager.INSTANCE;
        if (!manager.ownsActiveRotation(this)) return null;
        Rotation serverRotation = manager.getServerRotation();
        if (serverRotation == null) return null;
        BlockHitResult hit = BlockInteractionPipeline.trace(player, serverRotation, range);
        return hit != null && target.equals(hit.getBlockPos()) ? hit.getDirection() : null;
    }

    private void startWebDelayBreak(LocalPlayer player, ClientLevel level, BlockPos target,
                                    Direction face, int tick) {
        BlockState state = level.getBlockState(target);
        int slot = BreakSpeedUtil.bestHotbarSlot(player, level, target, state, false);
        if (slot < 0) return;
        ItemStack candidate = player.getInventory().getItem(slot);
        double candidateDamage = BreakSpeedUtil.progressPerTick(player, level, target, state, candidate);
        if (!(candidateDamage >= NoStunWebPacketDelay.MIN_WEB_BREAK_DAMAGE)) return;
        long now = System.currentTimeMillis();
        if (!webDelay.canStart(now, webDelayBudgetMs())) return;
        if (!InventorySwap.INSTANCE.leaseHotbar(this, slot, WEB_DELAY_TOOL_LEASE_TICKS)) return;
        double damage = BreakSpeedUtil.progressPerTick(
                player, level, target, state, player.getMainHandItem());
        if (!(damage >= NoStunWebPacketDelay.MIN_WEB_BREAK_DAMAGE) || !claimGrimWebTick(tick)) {
            InventorySwap.INSTANCE.releaseHotbar(this);
            return;
        }
        if (!sendWebDelayStart(target, face)) {
            InventorySwap.INSTANCE.releaseHotbar(this);
            return;
        }
        AttackUtil.swingMainHand(player);
        webDelay.noteStart(target, face, now, damage, slot);
        grimWebTarget = target;
    }

    private void continueWebDelayBreak(LocalPlayer player, ClientLevel level, BlockPos target,
                                       Direction face, double range, int tick) {
        int slot = webDelay.activeSlot();
        if (slot < 0 || !InventorySwap.INSTANCE.leaseHotbar(this, slot, WEB_DELAY_TOOL_LEASE_TICKS)) {
            clearWebDelayOwnership();
            return;
        }
        if (!isWebDelayWithinReach(player, target, range)) {
            clearWebDelayOwnership();
            return;
        }
        BlockState state = level.getBlockState(target);
        double currentDamage = BreakSpeedUtil.progressPerTick(
                player, level, target, state, player.getMainHandItem());
        if (!(currentDamage > 0.0)) return;
        double grimDamage = Math.max(webDelay.activeDamage(), currentDamage);
        long now = System.currentTimeMillis();
        long elapsed = Math.max(0L, now - webDelay.activeStartMs());
        boolean contact = webDelayContactBox(player).intersects(new AABB(target));
        if (!webDelay.shouldReleaseStop(contact, currentDamage, grimDamage, elapsed, webDelayBudgetMs())) {
            AttackUtil.swingMainHand(player);
            return;
        }
        if (!claimGrimWebTick(tick)) {
            AttackUtil.swingMainHand(player);
            return;
        }
        // RotationUpdateEvent.POST runs before LocalPlayer.sendPosition(), so STOP and its swing
        // leave before this tick's movement packet. Grim removes the web on STOP before it
        // simulates the move, while the server accepts STOP once the break progress is >= 0.7.
        int stopSequence = sendWebDelayStop(player, target, face);
        if (stopSequence < 0) {
            clearWebDelayOwnership();
            return;
        }
        AttackUtil.swingMainHand(player);
        webDelay.noteFinish(target, now, currentDamage, stopSequence, tick);
        grimWebBreakFinishedTick = tick;
        releaseWebDelayOwnership();
    }

    private boolean sendWebDelayStart(BlockPos pos, Direction face) {
        if (mc.level == null || mc.getConnection() == null) return false;
        BlockStatePredictionHandler pending = ((ClientLevelAccessor) mc.level).combatant$getPendingUpdateManager();
        webDelaySendingOwnAction = true;
        try (BlockStatePredictionHandler predicting = pending.startPredicting()) {
            int sequence = predicting.currentSequence();
            mc.getConnection().send(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, face, sequence));
            return true;
        } catch (RuntimeException failure) {
            return false;
        } finally {
            webDelaySendingOwnAction = false;
        }
    }

    private int sendWebDelayStop(LocalPlayer player, BlockPos pos, Direction face) {
        if (mc.level == null || mc.getConnection() == null || mc.gameMode == null) return -1;
        BlockStatePredictionHandler pending = ((ClientLevelAccessor) mc.level).combatant$getPendingUpdateManager();
        webDelaySendingOwnAction = true;
        try (BlockStatePredictionHandler predicting = pending.startPredicting()) {
            // Vanilla's own destroy prediction: the block is air for this tick's movement, and
            // ClientboundBlockChangedAckPacket restores it if the server ever rejects the finish.
            if (!mc.gameMode.destroyBlock(pos)) return -1;
            clearStuckSlowdownIfNoSlowBlocks(player, mc.level);
            int sequence = predicting.currentSequence();
            mc.getConnection().send(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, face, sequence));
            return sequence;
        } catch (RuntimeException failure) {
            return -1;
        } finally {
            webDelaySendingOwnAction = false;
        }
    }

    private static void clearStuckSlowdownIfNoSlowBlocks(LocalPlayer player, ClientLevel level) {
        if (player == null || level == null) return;
        AABB box = player.getBoundingBox().deflate(1.0E-4);
        int minX = Mth.floor(box.minX);
        int minY = Mth.floor(box.minY);
        int minZ = Mth.floor(box.minZ);
        int maxX = Mth.floor(box.maxX);
        int maxY = Mth.floor(box.maxY);
        int maxZ = Mth.floor(box.maxZ);
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockState state = level.getBlockState(new BlockPos(x, y, z));
                    if (state.is(Blocks.COBWEB) || state.is(Blocks.SWEET_BERRY_BUSH)
                            || state.is(Blocks.POWDER_SNOW)) {
                        return;
                    }
                }
            }
        }
        if (player instanceof EntityAccessor accessor) {
            accessor.combatant$setMovementMultiplier(Vec3.ZERO);
        }
    }

    private static boolean isWebDelayWithinReach(LocalPlayer player, BlockPos pos, double range) {
        double max = range + 1.0;
        return player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= max * max;
    }

    private double webDelayBudgetMs() {
        return Math.clamp(webDelayBudgetMs.get(), 0.0, 1000.0);
    }

    private void releaseWebDelayOwnership() {
        grimWebTarget = null;
        InventorySwap.INSTANCE.releaseHotbar(this);
        RotationManager.INSTANCE.release(this);
    }

    private void clearWebDelayOwnership() {
        webDelay.noteAbort();
        releaseWebDelayOwnership();
    }

    private boolean handleWebBlockUpdate(BlockPos pos, boolean stillWeb, int tick) {
        if (pos == null) return false;
        boolean activeCleared = webDelay.noteBlockUpdate(pos, stillWeb, tick);
        if (activeCleared || (grimWebTarget != null && grimWebTarget.equals(pos))) {
            releaseWebDelayOwnership();
            return true;
        }
        return false;
    }

    private void invalidateWebDelaySession() {
        boolean busy = webDelay.hasActiveBreak() || grimWebTarget != null;
        webDelay.invalidateSession();
        if (busy) releaseWebDelayOwnership();
        else grimWebTarget = null;
        lastHurtInput = null;
    }

    private void resetWebDelayRuntime() {
        boolean busy = webDelay.hasSessionState() || grimWebTarget != null;
        webDelay.reset();
        lastForeignDigTick = Integer.MIN_VALUE;
        webDelaySendingOwnAction = false;
        if (busy) releaseWebDelayOwnership();
        else grimWebTarget = null;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        resetRuntimeState();
    }

    @Override
    public void onDisable() {
        resetRuntimeState();
    }

    private void resetRuntimeState() {
        GaugeRegistry.removeOwner("nostun");
        resetVulcan297WebBudget();
        resetVulcan297SlownessSpeedEBuffer();
        lastGrimWebTick = Integer.MIN_VALUE;
        grimWebBreakFinishedTick = Integer.MIN_VALUE;
        resetGrimNoSlowState();
        lastHurtInput = null;
        lastForeignDigTick = Integer.MIN_VALUE;
        webDelaySendingOwnAction = false;
        boolean webDelayBusy = webDelay.hasSessionState()
                || (mode.get() == Mode.WEB_DELAY && grimWebTarget != null);
        webDelay.reset();
        if (mode.get() == Mode.WEB_DELAY) {
            if (webDelayBusy) releaseWebDelayOwnership();
            else grimWebTarget = null;
        } else {
            stopGrimWebMining();
        }
    }

    public boolean isGrim() {
        return mode.get() == Mode.GRIM;
    }

    public boolean isGrimWebBreakEnabled() {
        return isEnabled() && usesGrimWebBreak(mode.get()) && functions.get(FN_ENV_BLOCKS) && envBlocks.get(ENV_WEB);
    }

    private static boolean usesGrimWebBreak(Mode mode) {
        return mode == Mode.GRIM || mode == Mode.WEB_DELAY;
    }

    /** True while NoStun owns this position as its current Grim web break target. */
    public boolean ownsGrimWebBreak(BlockPos pos) {
        if (pos == null || !isGrimWebBreakEnabled()) return false;
        if (pos.equals(grimWebTarget)) return true;
        return pos.equals(BlockInteractionPipeline.INSTANCE.miningPos(this));
    }

    /**
     * True while vanilla's post-break break cooldown and break speed must be kept for a web
     * handled by NoStun: the active target, or a short window after a web finished breaking so
     * the next web still waits out vanilla's five-tick destroyDelay (Grim FastBreak expects a
     * START gap of roughly 300 ms after a finished block).
     */
    public boolean shouldKeepGrimWebBreakTiming(BlockPos pos, int playerTick) {
        if (!isGrimWebBreakEnabled()) return false;
        if (ownsGrimWebBreak(pos)) return true;
        if (grimWebTarget != null || BlockInteractionPipeline.INSTANCE.miningPos(this) != null) return true;
        return grimWebBreakDelayProtected(grimWebBreakFinishedTick, playerTick);
    }

    static boolean grimWebBreakDelayProtected(int lastFinishedTick, int currentTick) {
        return lastFinishedTick != Integer.MIN_VALUE
                && currentTick >= lastFinishedTick
                && currentTick - lastFinishedTick <= GRIM_WEB_BREAK_DELAY_PROTECTION_TICKS;
    }

    static int grimWebBreakFinishedTickAfterTarget(int finishedTick, boolean hadTarget,
                                                   boolean targetStillWeb, int tick) {
        if (hadTarget && !targetStillWeb) return tick;
        return finishedTick;
    }

    private void noteGrimWebBreakFinished(LocalPlayer player, ClientLevel level) {
        if (grimWebTarget == null || level == null) return;
        boolean stillWeb = level.getBlockState(grimWebTarget).is(Blocks.COBWEB);
        grimWebBreakFinishedTick = grimWebBreakFinishedTickAfterTarget(
                grimWebBreakFinishedTick, true, stillWeb, player.tickCount);
        if (!stillWeb) stopGrimWebMining();
    }

    /** Both mining modes leave block contact and status effects to vanilla. */
    public static boolean allowsClientMovementOverride(Mode mode) {
        return !usesGrimWebBreak(mode);
    }

    public boolean isFunctionEnabled(BooleanGroupValue.Member key) {
        if (FN_NO_HURT_STUN.equals(key)) {
            return functions.get(FN_NO_HURT_STUN);
        }
        return allowsClientMovementOverride(mode.get()) && functions.get(key);
    }

    public boolean isEnvBlockEnabled(BooleanGroupValue.Member key) {
        return isEnvBlocksEnabled() && envBlocks.get(key);
    }

    public boolean isEnvBlocksEnabled() {
        return isFunctionEnabled(FN_ENV_BLOCKS);
    }

    public boolean isVulcan297() {
        return mode.get() == Mode.VULCAN_297;
    }

    public boolean isUseSpeedActive(LocalPlayer player) {
        if (!isEnabled() || !isActivePlayer(player) || !player.isUsingItem() || player.isPassenger()) {
            return false;
        }
        return isFunctionEnabled(FN_USE_SPEED);
    }

    /**
     * GrimAC 2.3.74 NoSlow bypass for consumables: PredictionEngine branches both 0.2x and 1.0x
     * (isFlipItem), while NoSlow only flags when bestOffset > 0.001 on two consecutive ticks.
     * Alternating vanilla (0.2x) on tick 0 / even ticks with full (1.0x) on odd ticks resets
     * NoSlow.flaggedLastTick every second tick without sending synthetic packets.
     */
    public boolean isGrimUseSpeedActive(LocalPlayer player) {
        return isEnabled()
                && isGrim()
                && functions.get(FN_USE_SPEED)
                && isActivePlayer(player)
                && isFoodOrConsumableUse(player)
                && !player.isPassenger();
    }

    boolean shouldBoostGrimNoSlowTick(int tick) {
        if (tick == grimNoSlowLastTick) {
            return grimNoSlowLastBoosted;
        }
        boolean consecutive = grimNoSlowLastTick != Integer.MIN_VALUE && tick == grimNoSlowLastTick + 1;
        grimNoSlowLastBoosted = consecutive && !grimNoSlowLastBoosted;
        grimNoSlowLastTick = tick;
        return grimNoSlowLastBoosted;
    }

    private void resetGrimNoSlowState() {
        grimNoSlowLastTick = Integer.MIN_VALUE;
        grimNoSlowLastBoosted = false;
    }

    public static boolean isFoodOrConsumable(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ItemUseAnimation animation = stack.getUseAnimation();
        if (animation == ItemUseAnimation.EAT || animation == ItemUseAnimation.DRINK) {
            return true;
        }
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);
        if (consumable != null) {
            ItemUseAnimation consumableAnimation = consumable.animation();
            return consumableAnimation == ItemUseAnimation.EAT || consumableAnimation == ItemUseAnimation.DRINK;
        }
        return FoodUtil.isFood(stack) && animation == ItemUseAnimation.NONE;
    }

    public static boolean isFoodOrConsumableUse(LocalPlayer player) {
        return player != null && player.isUsingItem() && isFoodOrConsumable(player.getUseItem());
    }

    public float getEatSpeed01() {
        return isFunctionEnabled(FN_USE_SPEED) ? (float) Math.clamp(eatSpeed.get(), 0.0, 1.0) : 0.0F;
    }

    public void clearHurtInput() {
        lastHurtInput = null;
    }

    public Input hurtStunInput(LocalPlayer player, Input held) {
        if (held == null || !isEnabled() || !isActivePlayer(player) || !functions.get(FN_NO_HURT_STUN)
                || ClientScreen.current() != null || player.isPassenger()) {
            lastHurtInput = null;
            return null;
        }
        // A pre-hit snapshot would suppress newly pressed directions for the entire hurt window.
        if (player.hurtTime == 0 || isGrimWebBreakEnabled() && (grimWebTarget != null || isInsideWeb(player))) {
            lastHurtInput = held;
            return null;
        }
        return sanitizeHurtStunInput(lastHurtInput, held, player.isUsingItem());
    }

    public boolean shouldIgnoreBlindness(Player player) {
        return isEnabled() && isLocalPlayer(player) && isFunctionEnabled(FN_DEBUFFS) && debuffs.get(DEBUFF_BLINDNESS);
    }

    public double getMovementSpeedAttributeWithoutSlowness(Player player, double original) {
        if (!isEnabled() || !allowsClientMovementOverride(mode.get()) || !isLocalPlayer(player)
                || !functions.get(FN_DEBUFFS) || !debuffs.get(DEBUFF_SLOWNESS)) {
            return original;
        }

        AttributeInstance movementSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (movementSpeed == null || !movementSpeed.hasModifier(SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID)) {
            return original;
        }

        double noSlowness = computeMovementSpeedWithoutSlownessModifier(movementSpeed);
        if (!isVulcan297()) {
            return noSlowness;
        }

        double ratio = getVulcan297SlownessRatio(player, movementSpeed);
        return blend(ratio, original, noSlowness);
    }

    private double computeMovementSpeedWithoutSlownessModifier(AttributeInstance movementSpeed) {
        double base = movementSpeed.getBaseValue();
        double value = base;

        for (AttributeModifier modifier : movementSpeed.getModifiers()) {
            if (isMovementSpeedModifier(modifier, AttributeModifier.Operation.ADD_VALUE)) {
                value += modifier.amount();
            }
        }

        double multipliedBase = value;
        for (AttributeModifier modifier : movementSpeed.getModifiers()) {
            if (isMovementSpeedModifier(modifier, AttributeModifier.Operation.ADD_MULTIPLIED_BASE)) {
                multipliedBase += value * modifier.amount();
            }
        }

        for (AttributeModifier modifier : movementSpeed.getModifiers()) {
            if (isMovementSpeedModifier(modifier, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)) {
                multipliedBase *= 1.0 + modifier.amount();
            }
        }

        return Attributes.MOVEMENT_SPEED.value().sanitizeValue(multipliedBase);
    }

    private boolean isMovementSpeedModifier(AttributeModifier modifier, AttributeModifier.Operation operation) {
        return modifier.operation() == operation && !modifier.is(SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID);
    }

    private double getVulcan297SlownessRatio(Player player, AttributeInstance movementSpeed) {
        int age = player.tickCount;
        if (age == vulcan297LastSlownessDecisionAge) {
            return vulcan297LastSlownessRatio;
        }

        int slownessLevel = getSlownessLevel(movementSpeed);
        double ratio;
        if (isVulcan297SpeedEPredictionExempt(player)) {
            ratio = VULCAN_297_SLOWNESS_EXEMPT_RATIO;
            decayVulcan297SlownessSpeedEBuffer();
        } else if (shouldUseVulcan297SlownessJumpRatio(player)) {
            double cost = getVulcan297SlownessJumpCost(slownessLevel);
            if (canChargeVulcan297SlownessSpeedEBuffer(cost)) {
                ratio = getVulcan297SlownessJumpRatio(slownessLevel);
                chargeVulcan297SlownessSpeedEBuffer(cost);
            } else {
                ratio = getVulcan297SlownessWalkRatio(slownessLevel);
                decayVulcan297SlownessSpeedEBuffer();
            }
        } else {
            ratio = getVulcan297SlownessWalkRatio(slownessLevel);
            decayVulcan297SlownessSpeedEBuffer();
        }

        vulcan297LastSlownessDecisionAge = age;
        vulcan297LastSlownessRatio = ratio;
        return ratio;
    }

    private int getSlownessLevel(AttributeInstance movementSpeed) {
        AttributeModifier modifier = movementSpeed.getModifier(SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID);
        if (modifier == null) {
            return 0;
        }

        return Math.max(1, (int) Math.round(Math.abs(modifier.amount()) / 0.15));
    }

    private double getVulcan297SlownessWalkRatio(int slownessLevel) {
        if (slownessLevel >= 6) return 0.28;
        if (slownessLevel >= 4) return 0.42;
        if (slownessLevel >= 2) return 0.70;
        return 1.0;
    }

    private double getVulcan297SlownessJumpRatio(int slownessLevel) {
        if (slownessLevel >= 6) return 0.58;
        if (slownessLevel >= 4) return 0.78;
        return 1.0;
    }

    private double getVulcan297SlownessJumpCost(int slownessLevel) {
        if (slownessLevel >= 6) return 0.70;
        if (slownessLevel >= 4) return 0.50;
        return 0.35;
    }

    private boolean shouldUseVulcan297SlownessJumpRatio(Player player) {
        return player != null
                && vulcan297SlownessJumpTicks > 0
                && !player.onGround()
                && !player.isFallFlying()
                && player.getDeltaMovement().y > -0.08;
    }

    private boolean shouldUseVulcan297SlownessLogic(Player player) {
        if (player == null || !isEnabled() || !isVulcan297() || !functions.get(FN_DEBUFFS) || !debuffs.get(DEBUFF_SLOWNESS)) {
            return false;
        }

        AttributeInstance movementSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return movementSpeed != null && movementSpeed.hasModifier(SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID);
    }

    private boolean canChargeVulcan297SlownessSpeedEBuffer(double cost) {
        return vulcan297SlownessSpeedEBuffer + cost <= VULCAN_297_SPEED_E_BUFFER_MAX;
    }

    private void chargeVulcan297SlownessSpeedEBuffer(double cost) {
        vulcan297SlownessSpeedEBuffer = Math.min(VULCAN_297_SPEED_E_BUFFER_MAX, vulcan297SlownessSpeedEBuffer + cost);
    }

    private void decayVulcan297SlownessSpeedEBuffer() {
        vulcan297SlownessSpeedEBuffer = Math.max(0.0, vulcan297SlownessSpeedEBuffer - VULCAN_297_SPEED_E_BUFFER_DECAY);
    }

    private void resetVulcan297SlownessSpeedEBuffer() {
        vulcan297SlownessSpeedEBuffer = 0.0;
        vulcan297SlownessJumpTicks = 0;
        vulcan297LastSlownessDecisionAge = -1;
        vulcan297LastSlownessRatio = 0.0;
    }

    private boolean isVulcan297SpeedEPredictionExempt(Player player) {
        if (player == null || player.level() == null) return false;
        if (player.getAbilities().instabuild || player.getAbilities().flying) return true;
        if (player.isFallFlying() || player.isAutoSpinAttack() || player.isPassenger() || player.isSleeping())
            return true;

        BlockPos feetPos = player.blockPosition();
        Block feet = player.level().getBlockState(feetPos).getBlock();
        Block below = player.level().getBlockState(feetPos.below()).getBlock();

        return isVulcan297SpeedEPredictionExemptBlock(feet)
                || isVulcan297SpeedEPredictionExemptBlock(below);
    }

    private boolean isVulcan297SpeedEPredictionExemptBlock(Block block) {
        return block == Blocks.COBWEB || block == Blocks.HONEY_BLOCK;
    }

    public Vec3 getSlowMovementOverride(BlockState state, Vec3 vanillaMultiplier) {
        if (!isEnabled() || state == null || vanillaMultiplier == null || !isEnvBlocksEnabled()) {
            return null;
        }

        if (state.is(Blocks.COBWEB) && envBlocks.get(ENV_WEB) && isVulcan297()) {
            if (mc == null || !isActivePlayer(mc.player)) return null;
            if (shouldUseFullVulcan297WebBypass(mc.player.tickCount)) {
                return null;
            }

            decayVulcan297WebBudget();
            double horizontal = blend(vulcan297WebRatio.get(), vanillaMultiplier.x, 1.0);
            return new Vec3(horizontal, vanillaMultiplier.y, blend(vulcan297WebRatio.get(), vanillaMultiplier.z, 1.0));
        }

        return null;
    }

    public boolean shouldCancelSlowMovement(BlockState state) {
        if (!isEnabled() || state == null || !isEnvBlocksEnabled()) {
            return false;
        }
        if (state.is(Blocks.COBWEB) && envBlocks.get(ENV_WEB)) {
            if (!isVulcan297()) {
                return true;
            }
            if (mc == null || !isActivePlayer(mc.player)) return false;
            if (shouldUseFullVulcan297WebBypass(mc.player.tickCount)) {
                chargeVulcan297WebBudget();
                return true;
            }
            return false;
        }
        return state.is(Blocks.SWEET_BERRY_BUSH) && envBlocks.get(ENV_BERRY);
    }

    public Float getSlipperinessOverride(Block block, float vanilla) {
        if (!isEnabled() || block == null || !functions.get(FN_ENV_BLOCKS)
                || !allowsClientMovementOverride(mode.get())) {
            return null;
        }

        if (block == Blocks.SLIME_BLOCK && envBlocks.get(ENV_SLIME)
                || block == Blocks.HONEY_BLOCK && envBlocks.get(ENV_HONEY)) {
            return isVulcan297()
                    ? (float) blend(vulcan297SoulSandRatio.get(), vanilla, DEFAULT_SLIPPERINESS)
                    : DEFAULT_SLIPPERINESS;
        }

        return null;
    }

    public Float getVelocityMultiplierOverride(Block block, float vanilla) {
        if (!isEnabled() || block == null || !functions.get(FN_ENV_BLOCKS)
                || !allowsClientMovementOverride(mode.get())) {
            return null;
        }

        if (block == Blocks.HONEY_BLOCK && envBlocks.get(ENV_HONEY)) {
            return isVulcan297()
                    ? (float) blend(vulcan297SoulSandRatio.get(), vanilla, DEFAULT_VELOCITY_MULTIPLIER)
                    : DEFAULT_VELOCITY_MULTIPLIER;
        }

        if (block == Blocks.SOUL_SAND && envBlocks.get(ENV_SOUL)) {
            return getSoulSandVelocityMultiplier(vanilla);
        }

        return null;
    }

    public float getSoulSandVelocityMultiplier(float vanilla) {
        if (!isEnabled() || !allowsClientMovementOverride(mode.get())
                || !functions.get(FN_ENV_BLOCKS) || !envBlocks.get(ENV_SOUL)) {
            return vanilla;
        }
        if (isVulcan297()) {
            return (float) blend(vulcan297SoulSandRatio.get(), vanilla, DEFAULT_VELOCITY_MULTIPLIER);
        }
        return vanilla < 1.0F ? 1.0F : vanilla;
    }

    private boolean shouldBlockWebJump() {
        return isVulcan297() && shouldBlockWebJump(
                isEnabled(),
                mode.get(),
                functions.get(FN_ENV_BLOCKS),
                envBlocks.get(ENV_WEB),
                mc != null && isActivePlayer(mc.player) && isInsideWeb(mc.player)
        );
    }

    static boolean shouldBlockWebJump(boolean enabled, Mode mode, boolean envBlocksEnabled,
                                      boolean webEnabled, boolean insideWeb) {
        return enabled
                && mode == Mode.VULCAN_297
                && envBlocksEnabled
                && webEnabled
                && insideWeb;
    }

    private boolean shouldMakeWebSolidWhileGliding(BlockState state, BlockPos pos) {
        if (state == null || pos == null || !state.is(Blocks.COBWEB)) return false;
        if (!isEnabled() || !isVulcan297() || !functions.get(FN_ENV_BLOCKS) || !envBlocks.get(ENV_WEB)) return false;
        if (mc == null || !isActivePlayer(mc.player) || !mc.player.isFallFlying()) return false;

        AABB movementBox = mc.player.getBoundingBox()
                .expandTowards(mc.player.getDeltaMovement())
                .inflate(0.2);
        return movementBox.intersects(new AABB(pos));
    }

    private boolean isInsideWeb(LocalPlayer player) {
        if (mc.level == null) return false;

        AABB box = player.getBoundingBox().deflate(1.0E-4);
        int minX = Mth.floor(box.minX);
        int minY = Mth.floor(box.minY);
        int minZ = Mth.floor(box.minZ);
        int maxX = Mth.floor(box.maxX);
        int maxY = Mth.floor(box.maxY);
        int maxZ = Mth.floor(box.maxZ);

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (mc.level.getBlockState(new BlockPos(x, y, z)).is(Blocks.COBWEB)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private boolean canUseVulcan297WebBurst() {
        return GaugeRegistry.canConsume(vulcan297WebBudget, VULCAN_297_WEB_BUFFER_MAX, VULCAN_297_WEB_FULL_COST);
    }

    boolean shouldUseFullVulcan297WebBypass(int age) {
        // Multiple intersecting webs must share one decision even if the first changes the budget.
        if (vulcan297WebDecisionAge != age) {
            vulcan297WebDecisionAge = age;
            vulcan297FullWebSpeed = canUseVulcan297WebBurst();
        }
        return vulcan297FullWebSpeed;
    }

    private void chargeVulcan297WebBudget() {
        LocalPlayer player = mc.player;
        int age = player != null ? player.tickCount : -1;
        if (age == vulcan297LastWebChargeAge) {
            return;
        }

        vulcan297WebBudget = Math.min(VULCAN_297_WEB_BUFFER_MAX, vulcan297WebBudget + VULCAN_297_WEB_FULL_COST);
        vulcan297LastWebChargeAge = age;
    }

    private void decayVulcan297WebBudget() {
        LocalPlayer player = mc.player;
        int age = player != null ? player.tickCount : -1;
        if (age == vulcan297LastWebDecayAge) {
            return;
        }

        vulcan297WebBudget = Math.max(0.0, vulcan297WebBudget - VULCAN_297_WEB_BUFFER_DECAY);
        vulcan297LastWebDecayAge = age;
    }

    private void resetVulcan297WebBudget() {
        vulcan297WebBudget = 0.0;
        vulcan297LastWebChargeAge = -1;
        vulcan297LastWebDecayAge = -1;
        vulcan297WebDecisionAge = -1;
        vulcan297FullWebSpeed = false;
    }

    private boolean isLocalPlayer(Player player) {
        return player != null && mc != null && player == mc.player;
    }

    private boolean isActivePlayer(LocalPlayer player) {
        return isLocalPlayer(player) && mc.level != null && player.level() == mc.level
                && player.isAlive() && !player.isSpectator();
    }

    private boolean canRunGrimWebBreak() {
        LocalPlayer player = mc != null ? mc.player : null;
        if (!isGrimWebBreakEnabled() || !isActivePlayer(player) || mc.gameMode == null || mc.getConnection() == null) {
            return false;
        }
        InventorySwap inventory = InventorySwap.INSTANCE;
        if (ClientScreen.current() instanceof AbstractContainerScreen<?> || player.isPassenger()) {
            return false;
        }
        Freecam fc = Modules.get(Freecam.class);
        if (fc != null && fc.isCameraActive() && !fc.allowInteract()) {
            return false;
        }
        return shouldAttemptGrimWebBreak(
                isEnabled(),
                mode.get(),
                functions.get(FN_ENV_BLOCKS),
                envBlocks.get(ENV_WEB),
                player.isUsingItem(),
                grimWebOwnershipAllowed(mc.gameMode.isDestroying(), BlockInteractionPipeline.INSTANCE.miningPos(this) != null,
                        inventory.isHotbarLeased() && !inventory.isHotbarLeasedBy(this),
                        inventory.isInventoryLeased() && !inventory.isInventoryLeasedBy(this))
        );
    }

    static boolean grimWebOwnershipAllowed(boolean destroying, boolean ownMining,
                                           boolean foreignHotbar, boolean foreignInventory) {
        return (!destroying || ownMining) && !foreignHotbar && !foreignInventory;
    }

    static boolean grimWebActionsAllowed(boolean postMovement, boolean breakAllowed, boolean swingAllowed) {
        return !postMovement && breakAllowed && swingAllowed;
    }

    static boolean shouldAttemptGrimWebBreak(boolean enabled, Mode mode, boolean envBlocksEnabled,
                                             boolean webEnabled, boolean usingItem, boolean blockBreakAllowed) {
        return enabled
                && usesGrimWebBreak(mode)
                && envBlocksEnabled
                && webEnabled
                && !usingItem
                && blockBreakAllowed;
    }

    static BlockInteractionPipeline.RotationPlan grimWebRotationPlan() {
        return new BlockInteractionPipeline.RotationPlan(
                true,
                List.of(),
                2,
                2.5f,
                true,
                MovementCorrection.SILENT,
                GRIM_WEB_ROTATION_PRIORITY
        );
    }

    static BlockInteractionPipeline.MiningPlan grimWebMiningPlan(double range) {
        return new BlockInteractionPipeline.MiningPlan(
                range,
                0.0,
                true,
                true,
                2,
                grimWebRotationPlan(),
                false,
                false,
                false
        );
    }

    static List<BlockPos> collectIntersectingWebPositions(AABB box, Predicate<BlockPos> isWeb) {
        if (box == null || isWeb == null) {
            return List.of();
        }
        int minX = Mth.floor(box.minX);
        int minY = Mth.floor(box.minY);
        int minZ = Mth.floor(box.minZ);
        int maxX = Mth.floor(box.maxX);
        int maxY = Mth.floor(box.maxY);
        int maxZ = Mth.floor(box.maxZ);
        List<BlockPos> matches = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (isBoxIntersectingPos(box, pos) && isWeb.test(pos)) {
                        matches.add(pos);
                    }
                }
            }
        }
        return matches;
    }

    public static Input sanitizeHurtStunInput(Input previous, Input held, boolean usingItem) {
        if (previous == null || held == null) return null;
        return new Input(
                previous.forward() && held.forward(),
                previous.backward() && held.backward(),
                previous.left() && held.left(),
                previous.right() && held.right(),
                held.jump(),
                held.shift(),
                previous.sprint() && held.sprint() && !usingItem
        );
    }

    private BlockPos resolveGrimWebTarget(LocalPlayer player, ClientLevel level, BlockPos currentTarget, double range) {
        Predicate<BlockPos> isWeb = pos -> level.getBlockState(pos).is(Blocks.COBWEB);
        AABB playerBox = player.getBoundingBox();
        AABB innerBox = playerBox.deflate(GRIM_WEB_BOX_DEFLATE);
        AABB outerBox = playerBox.inflate(GRIM_WEB_BOX_INFLATE);

        List<BlockPos> innerWebs = collectIntersectingWebPositions(innerBox, isWeb);
        if (currentTarget != null && isWeb.test(currentTarget)
                && (innerWebs.contains(currentTarget) || innerWebs.isEmpty() && isBoxIntersectingPos(outerBox, currentTarget))
                && BlockInteractionPipeline.INSTANCE.resolveMiningAim(this, player, level, currentTarget, null, range) != null) {
            return currentTarget;
        }

        Vec3 eyes = player.getEyePosition();
        Comparator<BlockPos> byDistance = Comparator.comparingDouble(pos -> eyes.distanceToSqr(Vec3.atCenterOf(pos)));
        innerWebs.sort(byDistance);
        for (BlockPos candidate : innerWebs) {
            if (BlockInteractionPipeline.INSTANCE.resolveMiningAim(this, player, level, candidate, null, range) != null) {
                return candidate;
            }
        }

        List<BlockPos> outerWebs = collectIntersectingWebPositions(outerBox, isWeb);
        outerWebs.sort(byDistance);
        for (BlockPos candidate : outerWebs) {
            if (BlockInteractionPipeline.INSTANCE.resolveMiningAim(this, player, level, candidate, null, range) != null) {
                return candidate;
            }
        }
        return null;
    }

    private boolean isGrimWebCandidate(LocalPlayer player, ClientLevel level, BlockPos pos, boolean allowOuter) {
        if (player == null || level == null || pos == null) {
            return false;
        }
        if (!level.getBlockState(pos).is(Blocks.COBWEB)) {
            return false;
        }
        AABB box = allowOuter
                ? player.getBoundingBox().inflate(GRIM_WEB_BOX_INFLATE)
                : player.getBoundingBox().deflate(GRIM_WEB_BOX_DEFLATE);
        return isBoxIntersectingPos(box, pos);
    }

    private static boolean isBoxIntersectingPos(AABB box, BlockPos pos) {
        if (box == null || pos == null) {
            return false;
        }
        return box.intersects(new AABB(pos));
    }

    private void stopGrimWebMining() {
        if (mode.get() == Mode.WEB_DELAY) {
            if (webDelay.hasActiveBreak() || grimWebTarget != null) {
                clearWebDelayOwnership();
            }
            return;
        }
        webDelay.reset();
        boolean hadTarget = grimWebTarget != null;
        grimWebTarget = null;
        if (hadTarget || BlockInteractionPipeline.INSTANCE.miningPos(this) != null) {
            BlockInteractionPipeline.INSTANCE.stopMining(this);
        }
    }

    public enum Mode {
        NORMAL,
        VULCAN_297,
        GRIM,
        WEB_DELAY
    }
}
