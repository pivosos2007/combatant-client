/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 * ABP:R portions: Copyright (c) 2023 schwar, 2023 KadTheHunter, 2022 Flourick, 2019 Clayborn.
 * See THIRD_PARTY_LICENSES/AccurateBlockPlacement-Reborn-MIT.txt.
 */

package combatant.client.features.module.modules.player;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.values.ActionBind;
import combatant.client.config.SettingId;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;

import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.events.impl.BlockUseAttemptEvent;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.combat.AutoBow;
import combatant.client.features.module.modules.movement.NoStun;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.BlockPlacementInputEvent;
import combatant.client.events.impl.CrosshairTargetUpdateEvent;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ArmorStandItem;
import net.minecraft.world.item.ItemFrameItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.ScaffoldingBlockItem;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.mixins.accessors.LivingEntityAccessor;
import combatant.client.mixins.accessors.MinecraftAccessor;
import combatant.client.mixins.accessors.MultiPlayerGameModeAccessor;
import combatant.client.util.block.interaction.BlockInteractionPipeline;

import java.util.LinkedHashMap;
import java.util.Map;

@ModuleInfo(
        id = "nodelay",
        displayName = "NoDelay",
        aliases = {"FastUse", "FastBreak", "FastPlace"},
        category = ModuleCategory.PLAYER, subcategory = ModuleSubcategory.EXPLOIT,
        description = "module.nodelay.description")
public final class NoDelay extends Module {
    private static final BooleanGroupValue.Member OPTION_TOOLS = BooleanGroupValue.Member.of("Tools", true);
    private static final BooleanGroupValue.Member OPTION_BUCKETS = BooleanGroupValue.Member.of("Buckets", true);
    private static final BooleanGroupValue.Member OPTION_ARMOR_STANDS = BooleanGroupValue.Member.of("Armor Stands", true);
    private static final BooleanGroupValue.Member OPTION_ITEM_FRAMES = BooleanGroupValue.Member.of("Item Frames", true);
    private static final BooleanGroupValue.Member OPTION_SPAWN_EGGS = BooleanGroupValue.Member.of("Spawn Eggs", true);

    private static final String SETTING_TYPES = "types";
    private static final String SETTING_USE_DELAY = "use_delay";
    private static final String SETTING_DELAY_MS = "delay_ms";
    private static final String SETTING_INTERVAL_MS = "interval_ms";
    private static final String SETTING_INTERACT_DELAY_MS = "interact_delay_ms";
    private static final String SETTING_INTERACT_INTERVAL_MS = "interact_interval_ms";
    private static final String SETTING_BLOCK_PLACE_COOLDOWN_TICKS = "block_place_cooldown_ticks";
    private static final String SETTING_FAST_BREAK_MODE = "fast_break_mode";
    private static final String SETTING_FAST_BREAK_PROGRESS = "fast_break_progress";
    private static final String SETTING_ACCURATE_PLACEMENT = "accurate_placement";
    private static final String SETTING_ACCURATE_ITEMS = "accurate_items";

    private static final BooleanGroupValue.Member TYPE_JUMP = BooleanGroupValue.Member.of("Jump", true);
    private static final BooleanGroupValue.Member TYPE_RIGHT_CLICK = BooleanGroupValue.Member.of("Right Click", true);
    private static final BooleanGroupValue.Member TYPE_BLOCK_PLACE = BooleanGroupValue.Member.of("Block Place", false);
    private static final BooleanGroupValue.Member TYPE_BREAK_COOLDOWN = BooleanGroupValue.Member.of("Break CoolDown", true);
    private static final BooleanGroupValue.Member TYPE_FAST_BREAK = BooleanGroupValue.Member.of("Fast Break", true);
    private static final BooleanGroupValue.Member TYPE_FAST_THROW = BooleanGroupValue.Member.of("Fast throw", true);
    private static final BooleanGroupValue.Member TYPE_FAST_INTERACT = BooleanGroupValue.Member.of("Fast interact", true);
    private static final BooleanGroupValue.Member TYPE_SHIELD_COOLDOWN = BooleanGroupValue.Member.of("Shield Cooldown", true);

    @SettingId("toggle_accurate_placement") @BindSetting private final combatant.client.config.values.ActionBind toggleAccuratePlacementBind =
            new ActionBind(new KeyBindValue("toggle_accurate_placement", "NONE"), BindMode.PRESS);
    @SettingId("toggle_fast_breaking") @BindSetting private final combatant.client.config.values.ActionBind toggleFastBreakingBind =
            new ActionBind(new KeyBindValue("toggle_fast_breaking", "NONE"), BindMode.PRESS);

    @SettingId(SETTING_TYPES) private final BooleanGroupValue types = new BooleanGroupValue("noDelayTypes", defaultTypes());
    @SettingId(SETTING_USE_DELAY) private final BooleanValue useDelay =
            new BooleanValue("noDelayUseDelay", true).visibleWhen(() -> types.get(TYPE_FAST_THROW));
    @SettingId(SETTING_DELAY_MS) private final NumberValue<Integer> delayMs =
            new NumberValue<Integer>("noDelayDelayMs", 250, 10, 250).visibleWhen(() -> types.get(TYPE_FAST_THROW) && useDelay.get());
    @SettingId(SETTING_INTERVAL_MS) private final NumberValue<Integer> intervalMs =
            new NumberValue<Integer>("noDelayIntervalMs", 35, 10, 100).visibleWhen(() -> types.get(TYPE_FAST_THROW));
    @SettingId(SETTING_INTERACT_DELAY_MS) private final NumberValue<Integer> interactDelayMs =
            new NumberValue<Integer>("noDelayInteractDelayMs", 150, 10, 250).visibleWhen(() -> types.get(TYPE_FAST_INTERACT));
    @SettingId(SETTING_INTERACT_INTERVAL_MS) private final NumberValue<Integer> interactIntervalMs =
            new NumberValue<Integer>("noDelayInteractIntervalMs", 45, 10, 150).visibleWhen(() -> types.get(TYPE_FAST_INTERACT));
    @SettingId(SETTING_BLOCK_PLACE_COOLDOWN_TICKS) private final NumberValue<Integer> blockPlaceCooldownTicks =
            new NumberValue<Integer>("noDelayBlockPlaceCooldownTicks", 0, 0, 6).visibleWhen(() -> types.get(TYPE_BLOCK_PLACE));
    @CommonSetting("mode") @SettingId(SETTING_FAST_BREAK_MODE) private final EnumValue<FastBreakMode> fastBreakMode =
            new EnumValue<>("noDelayFastBreakMode", FastBreakMode.NORMAL, FastBreakMode.values()).visibleWhen(() -> types.get(TYPE_FAST_BREAK));
    @SettingId(SETTING_FAST_BREAK_PROGRESS) private final NumberValue<Float> fastBreakProgress =
            new NumberValue<Float>("noDelayFastBreakProgress", 0.5f, 0.1f, 1.0f).visibleWhen(() -> types.get(TYPE_FAST_BREAK));

    @SettingId(SETTING_ACCURATE_PLACEMENT) private final BooleanValue accuratePlacement =
            new BooleanValue("noDelayAccuratePlacement", true);
    @SettingId(SETTING_ACCURATE_ITEMS) private final BooleanGroupValue accurateItems = new BooleanGroupValue("noDelayAccurateItems", defaultAccurateItems()).visibleWhen(accuratePlacement::get);
    private final Minecraft mc = Minecraft.getInstance();

    private long pressStartThrow = 0L;
    private long lastThrow = 0L;
    private long pressStartInteract = 0L;
    private long lastInteract = 0L;
    private BlockPos lastBoostedBreakPos;
    private final Vulcan297FastBreakTiming vulcanBreakTiming = new Vulcan297FastBreakTiming();
    private final AccuratePlacementController<PlacementTarget> accurateController = new AccuratePlacementController<>();
    private final AccuratePlacementPressLedger accuratePresses = new AccuratePlacementPressLedger();
    private final java.util.ArrayDeque<PlacementTarget> pendingBackfill = new java.util.ArrayDeque<>();
    private long lastAccurateUseTick = Long.MIN_VALUE;
    private long lastBackfillTick = Long.MIN_VALUE;
    private ClientLevel accurateLevel;
    private PlacementTarget executingAccuratePlacement;
    private boolean executingAccurateAccepted;
    private boolean observedAccurate = true;
    private BlockPos digDirectionPos;
    private Direction digDirection;

    private static List<BooleanGroupValue.Member> defaultTypes() {
        return List.of(TYPE_JUMP, TYPE_RIGHT_CLICK, TYPE_BLOCK_PLACE, TYPE_BREAK_COOLDOWN, TYPE_FAST_BREAK, TYPE_FAST_THROW, TYPE_FAST_INTERACT, TYPE_SHIELD_COOLDOWN);
    }

    private static List<BooleanGroupValue.Member> defaultAccurateItems() {
        return List.of(OPTION_TOOLS, OPTION_BUCKETS, OPTION_ARMOR_STANDS, OPTION_ITEM_FRAMES, OPTION_SPAWN_EGGS);
    }

    @Override
    public void onTick() {
        if (!isEnabled() || mc == null || mc.player == null) {
            resetBreakBoost();
            clearAccuratePlacement();
            return;
        }

        while (toggleAccuratePlacementBind.isPressedOnce()) {
            accuratePlacement.set(!accuratePlacement.get());
            syncAccurateState();
            saveConfig();
        }
        while (toggleFastBreakingBind.isPressedOnce()) {
            types.set(TYPE_BREAK_COOLDOWN, !types.get(TYPE_BREAK_COOLDOWN));
            saveConfig();
        }
        syncAccurateState();

        if (effType(TYPE_RIGHT_CLICK)) {
            ((MinecraftAccessor) mc).combatant$setItemUseCooldown(0);
        } else if (effType(TYPE_BLOCK_PLACE)) {
            applyBlockPlaceCooldown();
        }

        if (effType(TYPE_BREAK_COOLDOWN) && mc.gameMode instanceof MultiPlayerGameModeAccessor accessor) {
            BlockPos breakingPos = accessor.combatant$getCurrentBreakingPos();
            if (!breakCooldownProtectedFromGrimWeb(Modules.get(NoStun.class), breakingPos, mc.player.tickCount)) {
                accessor.combatant$setBlockBreakingCooldown(0);
            }
        }

        if (effType(TYPE_FAST_BREAK)) {
            applyFastBreakBoost();
        } else {
            resetBreakBoost();
        }

        if (effType(TYPE_JUMP)) {
            ((LivingEntityAccessor) mc.player).combatant$setJumpingCooldown(0);
        }
        if (!accurateAvailable()) clearAccuratePlacement();
    }


    public boolean shouldDisableShieldCooldown() {
        return isEnabled() && effType(TYPE_SHIELD_COOLDOWN);
    }

    @Override
    public void onDisable() {
        resetFastUseTimers();
        resetBreakBoost();
        clearAccuratePlacement();
    }

    public boolean handleFastUse() {
        if (!isEnabled()) return false;
        if (mc == null || mc.player == null || mc.gameMode == null) return false;
        if (!effType(TYPE_FAST_THROW) && !effType(TYPE_FAST_INTERACT)) return false;

        LocalPlayer player = mc.player;

        if (!mc.options.keyUse.isDown()) {
            pressStartThrow = 0L;
            pressStartInteract = 0L;
            return false;
        }
        if (player.isDeadOrDying() || player.isSpectator()) {
            resetFastUseTimers();
            return false;
        }
        if (player.isUsingItem()) {
            pressStartThrow = 0L;
            pressStartInteract = 0L;
            return false;
        }
        if (ClientScreen.current() != null) return false;

        Item main = player.getMainHandItem().getItem();
        Item off = player.getOffhandItem().getItem();
        HitResult hit = mc.hitResult;
        UseContext ctx = resolveFastUseContext(main, off, hit);
        if (ctx == null) return false;

        if (ctx.target == UseTarget.THROWABLE && !effType(TYPE_FAST_THROW)) return false;
        if ((ctx.target == UseTarget.BONE_MEAL_BLOCK || ctx.target == UseTarget.ITEM_FRAME) && !effType(TYPE_FAST_INTERACT)) {
            return false;
        }

        // An action packet emitted after this tick's movement closes the Grim Post window.
        // Keep the press armed without consuming the interval and retry on the next pre-move tick.
        if (!fastUseWindowAvailable(PacketWindow.INSTANCE.isPostMovement(),
                PacketWindow.INSTANCE.actionAllowed(fastUseActionKind(ctx.target)))) {
            return true;
        }

        long now = System.currentTimeMillis();
        if (ctx.target == UseTarget.THROWABLE) {
            if (pressStartThrow == 0L) {
                pressStartThrow = now;
                return false;
            }
            if (useDelay.get() && (now - pressStartThrow) < delayMs.get()) return true;
            if ((now - lastThrow) < intervalMs.get()) return true;

            InteractionResult result = performFastUse(player, ctx);
            if (!fastUseConsumesAction(result)) return true;
            lastThrow = now;
            player.swing(ctx.hand, player.getItemInHand(ctx.hand).getInteractAnimation(), false);
            return true;
        }

        if (pressStartInteract == 0L) {
            pressStartInteract = now;
            return false;
        }
        if ((now - pressStartInteract) < interactDelayMs.get()) return true;
        if ((now - lastInteract) < interactIntervalMs.get()) return true;

        InteractionResult result = performFastUse(player, ctx);
        if (!fastUseConsumesAction(result)) return true;
        lastInteract = now;
        player.swing(ctx.hand, player.getItemInHand(ctx.hand).getInteractAnimation(), false);
        return true;
    }

    private void applyBlockPlaceCooldown() {
        if (mc.player == null || !mc.options.keyUse.isDown()) return;
        if (!isBlockPlaceCandidate(mc.player, mc.hitResult)) return;

        MinecraftAccessor accessor = (MinecraftAccessor) mc;
        int current = accessor.combatant$getItemUseCooldown();
        int maxCooldown = blockPlaceCooldownTicks.get();
        if (current > maxCooldown) {
            accessor.combatant$setItemUseCooldown(maxCooldown);
        }
    }

    private boolean isBlockPlaceCandidate(LocalPlayer player, HitResult hit) {
        if (!(hit instanceof BlockHitResult)) return false;
        Item main = player.getMainHandItem().getItem();
        Item off = player.getOffhandItem().getItem();
        return main instanceof BlockItem || off instanceof BlockItem;
    }

    @EventHandler
    private void onAccurateInput(BlockPlacementInputEvent event) {
        if (event.isCancelled() || event.getReplayOwner() != null) return;
        processAccurateTarget(event.getTarget(), accuratePresses.observe(event.getClickCount()), event.isHeld(), event);
    }

    @EventHandler(priority = -1000)
    private void onFastUseInput(BlockPlacementInputEvent event) {
        if (!event.isCancelled() && event.getReplayOwner() == null && handleFastUse()) event.cancel();
    }

    @EventHandler(priority = -10000)
    private void onAccuratePick(CrosshairTargetUpdateEvent event) {
        processAccurateTarget(event.getHitResult(), accuratePresses.observe(event.getClickCount()), event.isHeld(), null);
        if (event.isHeld()) replayAccurateBackfill();
    }

    @EventHandler
    private void onAccurateWorldChange(WorldChangeEvent event) {
        clearAccuratePlacement();
        resetFastUseTimers();
    }

    private boolean accurateAvailable() {
        return isEnabled() && accuratePlacement.get() && mc.player != null && mc.level != null
                && mc.gameMode != null && ClientScreen.current() == null;
    }

    private InteractionHand processAccurateTarget(HitResult target, int clicks, boolean held, BlockPlacementInputEvent input) {
        if (BlockInteractionPipeline.INSTANCE.inputOwner() != null) return null;
        syncAccurateState();
        if (!accurateAvailable()) {
            clearAccuratePlacement();
            return null;
        }
        if (accurateLevel != mc.level) {
            clearAccuratePlacement();
            accurateLevel = mc.level;
        }
        InteractionHand hand = placementHand();
        if (hand == null) {
            accurateController.reset();
            pendingBackfill.clear();
            return null;
        }
        Vec3 mouse = mouseRatio();
        if (clicks > 0) {
            accurateController.freshPress(mouse);
            pendingBackfill.clear();
        }
        if (!held && clicks == 0) {
            accurateController.reset();
            pendingBackfill.clear();
            return null;
        }
        if (isAccurateExcluded(target, hand, clicks > 0, held)) return null;
        BlockHitResult hit = (BlockHitResult) target;
        if (input != null) input.claim(hand);
        PlacementTarget plan = snapshot(hit, hand);
        int cooldown = ((MinecraftAccessor) mc).combatant$getItemUseCooldown();
        AccuratePlacementController.Decision<PlacementTarget> decision = accurateController.select(
                plan, hit.getBlockPos(), hit.getDirection(), plan.destination(),
                clicks, held, cooldown, mc.player.position(), mouse);
        // Input was observed above, never drained: the vanilla keybinding owns its clicks.
        if (decision.uses() > 0) {
            BlockState oldState = mc.level.getBlockState(plan.destination());
            for (PlacementTarget previous : decision.backfill()) {
                if (isTargetValid(previous, true)) pendingBackfill.addLast(previous);
            }
            for (int i = 0; i < decision.uses(); i++) {
                if (!isTargetValid(plan, false)) break;
                boolean accepted = executeAccurate(plan);
                recordAccuratePlacement(plan, oldState, accepted);
            }
        }
        return hand;
    }

    private Vec3 mouseRatio() {
        int width = mc.getWindow().getScreenWidth(), height = mc.getWindow().getScreenHeight();
        return width > 0 && height > 0
                ? new Vec3(combatant.client.input.MousePosition.xpos(mc) / width, combatant.client.input.MousePosition.ypos(mc) / height, 0) : null;
    }

    private PlacementTarget snapshot(BlockHitResult hit, InteractionHand hand) {
        BlockPlaceContext context = new BlockPlaceContext(new UseOnContext(mc.player, hand, hit));
        return new PlacementTarget(hit, hand, context.getClickedPos().immutable(),
                mc.player.getMainHandItem().copy(), mc.player.getOffhandItem().copy(),
                mc.player.getInventory().getSelectedSlot(), mc.level,
                mc.level.getBlockState(hit.getBlockPos()), mc.level.getBlockState(context.getClickedPos()));
    }

    private boolean isAccurateExcluded(HitResult target, InteractionHand hand, boolean fresh, boolean held) {
        if (mc.player.isUsingItem()) return true;
        ItemStack stack = mc.player.getItemInHand(hand);
        if (!isAccurateItemAllowed(stack)) return true;
        if (doesItemUse(stack)) return true;
        if (!(target instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return true;
        BlockState state = mc.level.getBlockState(hit.getBlockPos());
        Block block = state.getBlock();
        if (state.isAir()) return true;
        if (ACTIVATABLE_BLOCK.get(block.getClass()) && !(block instanceof StairBlock)
                && !mc.player.isShiftKeyDown()) return true;
        if ((block instanceof BaseEntityBlock || block instanceof BedBlock) && !fresh && held) return true;
        if (stack.getItem() instanceof ScaffoldingBlockItem && block instanceof ScaffoldingBlock) return true;
        if (block instanceof ComposterBlock && stack.has(DataComponents.COMPOSTABLE)) return true;
        if (mc.player.getMainHandItem().getItem() instanceof BoneMealItem && block instanceof BonemealableBlock) return true;
        NoInteract noInteract = Modules.get(NoInteract.class);
        if (noInteract != null && noInteract.shouldBlockBlockInteraction()) return true;
        AutoBow autoBow = Modules.get(AutoBow.class);
        if (autoBow != null && autoBow.shouldCancelVanillaDoItemUse()) return true;
        return false;
    }

    private boolean doesItemUse(ItemStack stack) {
        return hasSpecialItemUse(stack, isAccurateItemAllowed(stack));
    }

    static boolean hasSpecialItemUse(ItemStack stack, boolean allowedCategory) {
        if (stack.isEmpty()) return false;
        var equippable = stack.get(DataComponents.EQUIPPABLE);
        if (stack.has(DataComponents.CONSUMABLE) || stack.has(DataComponents.BLOCKS_ATTACKS)
                || stack.has(DataComponents.KINETIC_WEAPON) || (equippable != null && equippable.swappable())) return true;
        return !allowedCategory && ITEM_USES.get(stack.getItem().getClass());
    }

    static boolean overrides(Class<?> type, Class<?> base, String name, Class<?>... arguments) {
        try {
            base.getDeclaredMethod(name, arguments);
            for (Class<?> current = type; current != null && current != base; current = current.getSuperclass()) {
                try {
                    current.getDeclaredMethod(name, arguments);
                    return true;
                } catch (NoSuchMethodException ignored) { }
            }
            return !base.isAssignableFrom(type);
        } catch (ReflectiveOperationException | SecurityException error) {
            return true;
        }
    }

    private static final ClassValue<Boolean> ACTIVATABLE_BLOCK = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return overrides(type, BlockBehaviour.class, "useWithoutItem", BlockState.class, Level.class,
                    BlockPos.class, Player.class, BlockHitResult.class)
                    || overrides(type, BlockBehaviour.class, "useItemOn", ItemStack.class, BlockState.class,
                    Level.class, BlockPos.class, Player.class, InteractionHand.class, BlockHitResult.class);
        }
    };

    private static final ClassValue<Boolean> ITEM_USES = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return overrides(type, Item.class, "use", Level.class, Player.class, InteractionHand.class);
        }
    };

    private boolean isAccurateItemAllowed(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        return item instanceof BlockItem
                || (accurateItems.get(OPTION_TOOLS) && (stack.has(DataComponents.BLOCK_TRANSFORMER) || item instanceof FlintAndSteelItem))
                || (accurateItems.get(OPTION_BUCKETS) && item instanceof BucketItem)
                || (accurateItems.get(OPTION_ARMOR_STANDS) && item instanceof ArmorStandItem)
                || (accurateItems.get(OPTION_ITEM_FRAMES) && item instanceof ItemFrameItem)
                || (accurateItems.get(OPTION_SPAWN_EGGS) && item instanceof SpawnEggItem);
    }

    private InteractionHand placementHand() {
        for (InteractionHand hand : InteractionHand.values()) {
            if (isAccurateItemAllowed(mc.player.getItemInHand(hand))) return hand;
        }
        return null;
    }

    private boolean sameHeldItems(PlacementTarget plan) {
        return mc.level == plan.level() && mc.player != null
                && mc.player.getInventory().getSelectedSlot() == plan.slot()
                && ItemStack.isSameItemSameComponents(mc.player.getMainHandItem(), plan.mainStack())
                && ItemStack.isSameItemSameComponents(mc.player.getOffhandItem(), plan.offStack());
    }

    private boolean isTargetValid(PlacementTarget plan, boolean replay) {
        if (replay && !accurateController.canAutoPlace(
                plan.hit().getBlockPos(), plan.destination())) return false;
        if (!accurateAvailable() || !sameHeldItems(plan) || mc.player.isUsingItem()) return false;
        if (isAccurateExcluded(plan.hit(), plan.hand(), !replay, replay)) return false;
        if (!mc.level.getBlockState(plan.hit().getBlockPos()).equals(plan.supportState())) return false;
        if (!mc.level.getBlockState(plan.destination()).equals(plan.destinationState())) return false;
        double range = mc.player.blockInteractionRange();
        if (mc.player.getEyePosition().distanceToSqr(plan.hit().getLocation()) > range * range) return false;
        BlockPlaceContext context = new BlockPlaceContext(new UseOnContext(mc.player, plan.hand(), plan.hit()));
        return context.getClickedPos().equals(plan.destination());
    }

    private boolean executeAccurate(PlacementTarget plan) {
        lastAccurateUseTick = mc.level.getGameTime();
        executingAccuratePlacement = plan;
        executingAccurateAccepted = false;
        try {
            BlockInteractionPipeline.INSTANCE.useBlockInput(this, plan.hit());
            return executingAccurateAccepted;
        } finally {
            executingAccuratePlacement = null;
            executingAccurateAccepted = false;
        }
    }

    private void replayAccurateBackfill() {
        if (BlockInteractionPipeline.INSTANCE.inputOwner() != null
                || !accurateAvailable() || pendingBackfill.isEmpty()
                || mc.player.isUsingItem()) return;
        long tick = mc.level.getGameTime();
        if (tick == lastBackfillTick || tick == lastAccurateUseTick
                || ((MinecraftAccessor) mc).combatant$getItemUseCooldown() > 0) return;
        lastBackfillTick = tick;
        while (!pendingBackfill.isEmpty()) {
            PlacementTarget previous = pendingBackfill.removeFirst();
            if (!isTargetValid(previous, true)) continue;
            BlockState before = mc.level.getBlockState(previous.destination());
            boolean accepted = executeAccurate(previous);
            recordAccuratePlacement(previous, before, accepted);
            break;
        }
    }

    private void recordAccuratePlacement(PlacementTarget plan, BlockState before, boolean acceptedBlockPlacement) {
        if (mc.level != plan.level() || mc.player == null) return;
        if (acceptedBlockPlacement || (before != null
                && !before.equals(mc.level.getBlockState(plan.destination())))) {
            accurateController.placed(plan.destination(), plan.hit().getDirection(), mc.player.position());
            pendingBackfill.removeIf(previous -> !accurateController.canAutoPlace(
                    previous.hit().getBlockPos(), previous.destination()));
        }
    }

    private void clearAccuratePlacement() {
        executingAccuratePlacement = null;
        executingAccurateAccepted = false;
        accurateController.reset();
        accuratePresses.reset();
        pendingBackfill.clear();
        lastAccurateUseTick = Long.MIN_VALUE;
        lastBackfillTick = Long.MIN_VALUE;
        accurateLevel = null;
    }

    @EventHandler
    private void onAccurateUseResult(BlockUseAttemptEvent event) {
        PlacementTarget active = executingAccuratePlacement;
        if (active != null && BlockInteractionPipeline.INSTANCE.inputOwner() == this
                && event.getHit() != null && event.getHand() == active.hand()
                && event.isBlockItemAtStart() && event.getResult() != null
                && event.getResult().consumesAction()
                && event.getHit().getBlockPos().equals(active.hit().getBlockPos())
                && event.getHit().getDirection() == active.hit().getDirection()) {
            executingAccurateAccepted = true;
        }
    }

    private void syncAccurateState() {
        if (observedAccurate != accuratePlacement.get()) {
            observedAccurate = accuratePlacement.get();
            clearAccuratePlacement();
        }
    }

    @Override
    public void onEnable() {
        observedAccurate = accuratePlacement.get();
        resetFastUseTimers();
        clearAccuratePlacement();
    }

    private record PlacementTarget(BlockHitResult hit, InteractionHand hand, BlockPos destination,
                                   ItemStack mainStack, ItemStack offStack, int slot, ClientLevel level,
                                   BlockState supportState, BlockState destinationState) { }

    @EventHandler
    private void onDigPacket(PacketEvent.SendPost event) {
        if (!isEnabled() || !types.get(TYPE_FAST_BREAK)) return;
        if (!(event.getPacket() instanceof ServerboundPlayerActionPacket packet)) return;
        boolean vulcan = fastBreakMode.get() == FastBreakMode.VULCAN_297;
        switch (packet.getAction()) {
            case START_DESTROY_BLOCK -> {
                long now = System.nanoTime();
                BlockPos target = packet.getPos();
                digDirectionPos = target.immutable();
                digDirection = packet.getDirection();
                if (vulcan) {
                    vulcanBreakTiming.start(target, now);
                    // Capture the initial tool/block speed too: Vulcan computes its
                    // deadline at the initial click, not at the later STOP packet.
                    if (mc.level != null && mc.player != null) {
                        BlockState state = mc.level.getBlockState(target);
                        if (!state.isAir()) {
                            vulcanBreakTiming.ready(target,
                                    state.getDestroyProgress(mc.player, mc.level, target),
                                    0.0f, 1.0f, now);
                        }
                    }
                }
                lastBoostedBreakPos = null;
            }
            case STOP_DESTROY_BLOCK, ABORT_DESTROY_BLOCK -> {
                if (vulcan) vulcanBreakTiming.stop(packet.getPos());
                if (packet.getPos().equals(digDirectionPos)) {
                    digDirectionPos = null;
                    digDirection = null;
                }
            }
            default -> { }
        }
    }

    private void applyFastBreakBoost() {
        if (mc.gameMode == null || mc.getConnection() == null) {
            resetBreakBoost();
            return;
        }
        if (!mc.gameMode.isDestroying()) {
            resetBreakBoost();
            return;
        }
        if (!(mc.gameMode instanceof MultiPlayerGameModeAccessor accessor)) {
            return;
        }

        BlockPos pos = accessor.combatant$getCurrentBreakingPos();
        if (pos == null) return;
        // NoStun's Grim web break must finish at vanilla speed; an early STOP/ABORT here flags
        // Grim FastBreak for both the premature finish and the duplicate client STOP that follows.
        if (fastBreakOwnedByGrimWeb(Modules.get(NoStun.class), pos)) {
            return;
        }

        float progress = accessor.combatant$getCurrentBreakingProgress();
        if (pos.equals(lastBoostedBreakPos)) return;
        if (!fastBreakTimingAllowed(mc.player != null && mc.player.isUsingItem(),
                ClientScreen.current() != null,
                BlinkManager.INSTANCE.hasQueuedOutgoingPacket(ServerboundPlayerActionPacket.class))) {
            return;
        }

        if (fastBreakMode.get() == FastBreakMode.VULCAN_297) {
            if (mc.level == null || mc.player == null || mc.player.getAbilities().instabuild) return;
            BlockState state = mc.level.getBlockState(pos);
            if (state.isAir()) return;

            float damagePerTick = state.getDestroyProgress(mc.player, mc.level, pos);
            // FastBreak A bypasses its duration check for a genuine Haste effect.
            // This is a check-specific exemption, not a reason to forge dig packets.
            boolean exemptFromDuration = mc.player.hasEffect(MobEffects.HASTE);
            if (!exemptFromDuration && !vulcanBreakTiming.ready(pos, damagePerTick, progress,
                    effFastBreakProgress(), System.nanoTime())) return;
            if (progress < effFastBreakProgress()) return;

            // Never send a premature STOP/ABORT pair. Vanilla sends the final STOP
            // (and performs its own block prediction) on the next breaking update.
            accessor.combatant$setCurrentBreakingProgress(1.0f);
            lastBoostedBreakPos = pos.immutable();
            return;
        }

        if (progress < effFastBreakProgress()) return;
        Direction direction = resolveBreakingDirection(pos);
        if (direction == null) return;
        vulcanBreakTiming.reset();
        mc.getConnection().send(
                new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, direction)
        );
        mc.getConnection().send(
                new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, pos, direction)
        );

        lastBoostedBreakPos = pos.immutable();
    }

    static boolean fastBreakOwnedByGrimWeb(NoStun noStun, BlockPos pos) {
        return noStun != null && noStun.ownsGrimWebBreak(pos);
    }

    static boolean breakCooldownProtectedFromGrimWeb(NoStun noStun, BlockPos breakingPos, int playerTick) {
        return noStun != null && noStun.shouldKeepGrimWebBreakTiming(breakingPos, playerTick);
    }

    static boolean fastBreakTimingAllowed(boolean usingItem, boolean screenOpen, boolean digPacketQueued) {
        return !usingItem && !screenOpen && !digPacketQueued;
    }

    static boolean fastUseWindowAvailable(boolean postMovement, boolean actionAllowed) {
        return !postMovement && actionAllowed;
    }

    static boolean fastUseConsumesAction(InteractionResult result) {
        return result != null && result.consumesAction();
    }

    private void resetFastUseTimers() {
        pressStartThrow = 0L;
        lastThrow = 0L;
        pressStartInteract = 0L;
        lastInteract = 0L;
    }

    private void resetBreakBoost() {
        lastBoostedBreakPos = null;
        digDirectionPos = null;
        digDirection = null;
        vulcanBreakTiming.reset();
    }

    private boolean effType(BooleanGroupValue.Member type) {
        return types.get(type);
    }

    private float effFastBreakProgress() {
        return fastBreakProgress.get();
    }

    private Direction resolveBreakingDirection(BlockPos breakingPos) {
        return resolveBreakingDirection(breakingPos, digDirectionPos, digDirection, mc.hitResult);
    }

    static Direction resolveBreakingDirection(BlockPos breakingPos, BlockPos trackedPos,
                                              Direction trackedDirection, HitResult hit) {
        if (breakingPos == null) return null;
        if (trackedPos != null && trackedDirection != null && breakingPos.equals(trackedPos)) {
            return trackedDirection;
        }
        if (hit instanceof BlockHitResult blockHit && breakingPos.equals(blockHit.getBlockPos())) {
            return blockHit.getDirection();
        }
        return null;
    }

    private static InventoryActionKind fastUseActionKind(UseTarget target) {
        return switch (target) {
            case THROWABLE -> InventoryActionKind.USE_ITEM;
            case BONE_MEAL_BLOCK -> InventoryActionKind.BLOCK_INTERACT;
            case ITEM_FRAME -> InventoryActionKind.ENTITY_INTERACT;
        };
    }

    private boolean isThrowable(Item item) {
        return item == Items.EXPERIENCE_BOTTLE || item == Items.SNOWBALL || item == Items.EGG;
    }

    private boolean isBoneMeal(Item item) {
        return item == Items.BONE_MEAL;
    }

    private boolean isItemFrameTargeted(HitResult hit) {
        return hit instanceof EntityHitResult ehr && ehr.getEntity() instanceof ItemFrame;
    }

    private UseContext resolveFastUseContext(Item main, Item off, HitResult hit) {
        if (isThrowable(main)) return new UseContext(InteractionHand.MAIN_HAND, UseTarget.THROWABLE, null, null);
        if (isThrowable(off)) return new UseContext(InteractionHand.OFF_HAND, UseTarget.THROWABLE, null, null);

        if (isBoneMeal(main) && hit instanceof BlockHitResult bhr) {
            return new UseContext(InteractionHand.MAIN_HAND, UseTarget.BONE_MEAL_BLOCK, bhr, null);
        }
        if (isBoneMeal(off) && hit instanceof BlockHitResult bhr) {
            return new UseContext(InteractionHand.OFF_HAND, UseTarget.BONE_MEAL_BLOCK, bhr, null);
        }

        if (isItemFrameTargeted(hit)) {
            return new UseContext(InteractionHand.MAIN_HAND, UseTarget.ITEM_FRAME, null, (EntityHitResult) hit);
        }
        return null;
    }

    private InteractionResult performFastUse(LocalPlayer player, UseContext ctx) {
        if (ctx.target == UseTarget.THROWABLE) {
            return InventorySwap.INSTANCE.useItem(ctx.hand);
        }
        if (ctx.target == UseTarget.BONE_MEAL_BLOCK) {
            return BlockInteractionPipeline.INSTANCE.useOnBlock(
                    this, player, ctx.hand, -1, 0, ctx.blockHit, false
            );
        }
        if (ctx.target == UseTarget.ITEM_FRAME) {
            return mc.gameMode.interact(player, ctx.entityHit.getEntity(), ctx.entityHit, ctx.hand);
        }
        return InteractionResult.PASS;
    }

    private enum UseTarget {
        THROWABLE,
        BONE_MEAL_BLOCK,
        ITEM_FRAME
    }

    private enum FastBreakMode implements EnumValue.IdProvider {
        NORMAL("normal"),
        VULCAN_297("vulcan_297");

        private final String id;

        FastBreakMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private record UseContext(InteractionHand hand, UseTarget target, BlockHitResult blockHit,
                              EntityHitResult entityHit) {
    }
}
