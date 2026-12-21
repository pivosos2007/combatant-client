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
import combatant.client.events.impl.EventSync;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.ItemUseInputMultiplierEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.PlayerJumpEvent;
import combatant.client.events.impl.RotationUpdateEvent;
import combatant.client.events.impl.SprintControlEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.gui.hud.gauges.GaugeRegistry;
import combatant.client.features.gui.hud.gauges.GaugeConnect;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.Freecam;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.interaction.BlockAimResolver;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.item.FoodUtil;
import combatant.client.util.player.InteractionUtil;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;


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
    private static final int GRIM_WEB_ROTATION_PRIORITY = ActionPriority.UTILITY;
    private static final ClassValue<Boolean> OPPOSITE_HAND_ITEM_USES = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return overridesMethod(type, Item.class, "use", Level.class, Player.class, InteractionHand.class);
        }
    };
    private static final Identifier SLOWNESS_MOVEMENT_SPEED_MODIFIER_ID = Identifier.withDefaultNamespace("effect.slowness");
    private static final String SETTING_MODE = "mode";
    private static final String SETTING_FUNCTIONS = "functions";
    private static final String SETTING_ENV_BLOCKS = "env_blocks";
    private static final String SETTING_DEBUFFS = "debuffs";
    private static final String SETTING_EAT_SPEED = "eat_speed";
    private static final String SETTING_VULCAN_WEB_RATIO = "vulcan297_web_ratio";
    private static final String SETTING_VULCAN_SOUL_RATIO = "vulcan297_soul_sand_ratio";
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
            new NumberValue<Double>("noStunEatSpeed", 0.0, 0.0, 1.0).visibleWhen(() -> functions.get(FN_USE_SPEED));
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
    private int lastGrimFoodSyncTick = Integer.MIN_VALUE;
    private int lastExternalUseItemTick = Integer.MIN_VALUE;
    private boolean sendingGrimFoodPacket;

    private static double blend(double ratio, double vanilla, double normalized) {
        return Mth.lerp(Mth.clamp(ratio, 0.0, 1.0), vanilla, normalized);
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
        if (event == null || !isUseSpeedActive(event.getPlayer())) return;
        LocalPlayer player = event.getPlayer();
        if (isGrim() && !canSendGrimFoodUse(player)) return;
        event.setMultiplier(itemUseMultiplier(event.getMultiplier(), getEatSpeed01(isFoodOrConsumableUse(player))));
    }

    static float itemUseMultiplier(float vanilla, float speed) {
        if (!Float.isFinite(speed) || speed <= 0.0F || vanilla >= 1.0F) return vanilla;
        return Mth.lerp(Math.min(speed, 1.0F), vanilla, 1.0F);
    }

    @EventHandler(priority = -5000)
    private void onSprintControl(SprintControlEvent event) {
        if (event == null) return;
        LocalPlayer player = mc != null ? mc.player : null;
        if (!isActivePlayer(player)) return;
        if (shouldBlockGrimFoodSprint(
                isEnabled(),
                mode.get(),
                functions.get(FN_USE_SPEED),
                getEatSpeed01(true),
                isFoodOrConsumableUse(player),
                player.isPassenger())) {
            event.setSprint(false);
        }
    }

    @EventHandler(priority = -1000)
    private void onPacketSend(PacketEvent.Send event) {
        if (event == null || event.isCancelled() || sendingGrimFoodPacket) {
            return;
        }
        if (event.getPacket() instanceof ServerboundUseItemPacket
                || event.getPacket() instanceof ServerboundUseItemOnPacket) {
            LocalPlayer player = mc != null ? mc.player : null;
            if (player != null) {
                lastExternalUseItemTick = player.tickCount;
            }
        }
    }

    @EventHandler(priority = -500)
    private void onSync(EventSync event) {
        if (event == null || event.isCancelled()) return;
        LocalPlayer player = mc != null ? mc.player : null;
        if (!isActivePlayer(player)) return;
        if (player.tickCount < lastGrimFoodSyncTick) {
            lastGrimFoodSyncTick = Integer.MIN_VALUE;
        }
        if (player.tickCount < lastExternalUseItemTick) {
            lastExternalUseItemTick = Integer.MIN_VALUE;
        }

        if (!canSendGrimFoodUse(player)) return;
        InteractionHand oppositeHand = oppositeHand(player.getUsedItemHand());

        float[] packetRotation = resolveSyncUseItemRotation(event, player);
        float yaw = packetRotation[0];
        float pitch = packetRotation[1];

        lastGrimFoodSyncTick = player.tickCount;
        // RotationManager tracks outgoing uses and LocalPlayer clears the lock after movement.
        sendingGrimFoodPacket = true;
        try {
            InteractionUtil.sendSequencedPacket(id ->
                    new ServerboundUseItemPacket(oppositeHand, id, yaw, pitch));
        } finally {
            sendingGrimFoodPacket = false;
        }
    }

    private boolean canSendGrimFoodUse(LocalPlayer player) {
        if (!isGrim() || !isFoodOrConsumableUse(player) || mc.getConnection() == null) return false;
        ItemStack activeStack = player.getUseItem();
        int maxDuration = activeStack.isEmpty() ? 0 : activeStack.getUseDuration(player);
        int useRemaining = player.getUseItemRemainingTicks();
        InteractionHand oppositeHand = oppositeHand(player.getUsedItemHand());
        ItemStack oppositeStack = player.getItemInHand(oppositeHand);

        return shouldSendGrimFoodOppositeUse(
                isEnabled(),
                mode.get(),
                functions.get(FN_USE_SPEED),
                getEatSpeed01(true),
                true,
                player.isPassenger(),
                player.isSprinting(),
                useRemaining,
                maxDuration,
                isSafeOppositeHandStack(oppositeStack),
                PacketWindow.INSTANCE.isPostMovement(),
                PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.USE_ITEM),
                player.tickCount == lastGrimFoodSyncTick,
                player.tickCount == lastExternalUseItemTick);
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
        if (!isGrim() || !functions.get(FN_USE_SPEED)) {
            resetGrimFoodNoSlowState();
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
        if (range <= 0.0) {
            stopGrimWebMining();
            return;
        }

        if (event.getType() == RotationUpdateEvent.Type.PRE) {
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
            BlockInteractionPipeline.INSTANCE.mine(this, grimWebTarget, null, grimWebMiningPlan(range));
        }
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
        stopGrimWebMining();
        resetGrimFoodNoSlowState();
    }

    public boolean isGrim() {
        return mode.get() == Mode.GRIM;
    }

    public boolean isGrimWebBreakEnabled() {
        return isEnabled() && isGrim() && functions.get(FN_ENV_BLOCKS) && envBlocks.get(ENV_WEB);
    }

    /** Grim leaves block contact and status effects to vanilla. */
    public static boolean allowsClientMovementOverride(Mode mode) {
        return mode != Mode.GRIM;
    }

    public boolean isFunctionEnabled(BooleanGroupValue.Member key) {
        if (FN_NO_HURT_STUN.equals(key)) {
            return functions.get(FN_NO_HURT_STUN);
        }
        if (FN_USE_SPEED.equals(key)) {
            LocalPlayer player = mc != null ? mc.player : null;
            return isUseSpeedAllowed(isFoodOrConsumableUse(player));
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
        return isUseSpeedAllowed(isFoodOrConsumableUse(player));
    }

    private boolean isUseSpeedAllowed(boolean usingFood) {
        if (!functions.get(FN_USE_SPEED)) {
            return false;
        }
        if (mode.get() == Mode.GRIM) {
            return usingFood;
        }
        return allowsClientMovementOverride(mode.get());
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

    public static InteractionHand oppositeHand(InteractionHand activeHand) {
        return activeHand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    public static boolean isSafeOppositeHandStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return true;
        }
        if (stack.getItem() instanceof BlockItem || stack.is(Items.TOTEM_OF_UNDYING)) {
            return false;
        }
        if (stack.getUseAnimation() != ItemUseAnimation.NONE) {
            return false;
        }
        if (stack.has(DataComponents.CONSUMABLE)
                || stack.has(DataComponents.FOOD)
                || stack.has(DataComponents.BLOCKS_ATTACKS)
                || stack.has(DataComponents.KINETIC_WEAPON)) {
            return false;
        }
        var equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable != null && equippable.swappable()) {
            return false;
        }
        return !OPPOSITE_HAND_ITEM_USES.get(stack.getItem().getClass());
    }

    public static boolean shouldBlockGrimFoodSprint(boolean enabled, Mode mode, boolean useSpeedEnabled,
                                                   float eatSpeed01, boolean usingFoodOrConsumable,
                                                   boolean passenger) {
        return enabled
                && mode == Mode.GRIM
                && useSpeedEnabled
                && eatSpeed01 > 0.0F
                && usingFoodOrConsumable
                && !passenger;
    }

    public static boolean shouldSendGrimFoodOppositeUse(boolean enabled, Mode mode, boolean useSpeedEnabled,
                                                       float eatSpeed01, boolean usingFoodOrConsumable,
                                                       boolean passenger, boolean sprinting,
                                                       int useRemaining, int maxDuration,
                                                       boolean safeOppositeHand,
                                                       boolean postMovement, boolean useItemAllowed,
                                                       boolean alreadySentThisTick,
                                                       boolean externalUseThisTick) {
        return shouldBlockGrimFoodSprint(enabled, mode, useSpeedEnabled, eatSpeed01, usingFoodOrConsumable, passenger)
                && !sprinting
                && maxDuration > 0
                && useRemaining > 0
                && useRemaining < maxDuration
                && safeOppositeHand
                && !postMovement
                && useItemAllowed
                && !alreadySentThisTick
                && !externalUseThisTick;
    }

    public static float[] resolveSyncUseItemRotation(EventSync event, LocalPlayer player) {
        RotationManager manager = RotationManager.INSTANCE;
        if (manager.getCurrentRotation() != null) {
            float fallbackYaw = event != null ? event.getYaw() : (player != null ? player.getYRot() : 0.0F);
            return new float[]{
                    manager.resolvePacketYaw(fallbackYaw),
                    manager.resolvePacketPitch()
            };
        }
        float baseYaw = event != null && event.hasRotationOverride()
                ? event.getYaw()
                : (player != null ? player.getYRot() : (event != null ? event.getYaw() : 0.0F));
        Rotation serverRotation = manager.getServerRotation();
        float referenceYaw = (serverRotation != null && serverRotation != Rotation.ZERO)
                ? serverRotation.yaw()
                : (player != null ? player.getYRot() : baseYaw);
        float yaw = RotationUtil.withFixedYaw(baseYaw, referenceYaw);
        float basePitch = event != null && event.hasRotationOverride()
                ? event.getPitch()
                : (player != null ? player.getXRot() : (event != null ? event.getPitch() : 0.0F));
        float pitch = Mth.clamp(Float.isFinite(basePitch) ? basePitch : 0.0F, -90.0F, 90.0F);
        if (!Float.isFinite(yaw)) {
            yaw = 0.0F;
        }
        return new float[]{yaw, pitch};
    }

    private static boolean overridesMethod(Class<?> type, Class<?> base, String name, Class<?>... arguments) {
        try {
            base.getDeclaredMethod(name, arguments);
            for (Class<?> current = type; current != null && current != base; current = current.getSuperclass()) {
                try {
                    current.getDeclaredMethod(name, arguments);
                    return true;
                } catch (NoSuchMethodException ignored) {
                }
            }
            return !base.isAssignableFrom(type);
        } catch (ReflectiveOperationException | SecurityException error) {
            return true;
        }
    }

    private void resetGrimFoodNoSlowState() {
        lastGrimFoodSyncTick = Integer.MIN_VALUE;
        lastExternalUseItemTick = Integer.MIN_VALUE;
        sendingGrimFoodPacket = false;
    }

    public float getEatSpeed01() {
        LocalPlayer player = mc != null ? mc.player : null;
        return getEatSpeed01(isFoodOrConsumableUse(player));
    }

    public float getEatSpeed01(boolean usingFood) {
        return isUseSpeedAllowed(usingFood) ? (float) Mth.clamp(eatSpeed.get(), 0.0, 1.0) : 0.0F;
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
        if (ClientScreen.current() instanceof AbstractContainerScreen<?>) {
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
                grimWebActionsAllowed(PacketWindow.INSTANCE.isPostMovement(),
                        PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.BLOCK_BREAK),
                        PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.SWING))
        );
    }

    static boolean grimWebActionsAllowed(boolean postMovement, boolean breakAllowed, boolean swingAllowed) {
        return !postMovement && breakAllowed && swingAllowed;
    }

    static boolean shouldAttemptGrimWebBreak(boolean enabled, Mode mode, boolean envBlocksEnabled,
                                             boolean webEnabled, boolean usingItem, boolean blockBreakAllowed) {
        return enabled
                && mode == Mode.GRIM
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

    public static Input sanitizeHurtStunInput(Input input, boolean usingItem) {
        if (input == null) {
            return null;
        }
        if (usingItem && input.sprint()) {
            return new Input(
                    input.forward(),
                    input.backward(),
                    input.left(),
                    input.right(),
                    input.jump(),
                    input.shift(),
                    false
            );
        }
        return input;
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
        if (grimWebTarget != null || BlockInteractionPipeline.INSTANCE.miningPos(this) != null) {
            BlockInteractionPipeline.INSTANCE.stopMining(this);
        }
        grimWebTarget = null;
    }

    public enum Mode {
        NORMAL,
        VULCAN_297,
        GRIM
    }
}
