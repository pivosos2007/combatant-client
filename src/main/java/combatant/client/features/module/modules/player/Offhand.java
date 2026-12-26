/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.BindSetting;
import combatant.client.config.values.ActionBind;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;
import java.util.List;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.gui.hud.actions.HudAction;
import combatant.client.features.gui.hud.actions.HudActionRegistry;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.modules.player.offhand.InventoryLeaseKeeper;
import combatant.client.features.module.modules.player.offhand.MainhandSwitcher;
import combatant.client.features.module.modules.player.offhand.OffhandConsumer;
import combatant.client.features.module.modules.player.offhand.OffhandItems;
import combatant.client.features.module.modules.player.offhand.OffhandPacketOrder;
import combatant.client.features.module.modules.player.offhand.OffhandRefillSession;
import combatant.client.features.module.modules.player.offhand.OffhandSettings;
import combatant.client.features.module.modules.player.offhand.OffhandSettings.CombatConsume;
import combatant.client.features.module.modules.player.offhand.OffhandSettings.ConsumeControl;
import combatant.client.features.module.modules.player.offhand.OffhandSettings.ConsumeHand;
import combatant.client.features.module.modules.player.offhand.OffhandSettings.EatMode;
import combatant.client.features.module.modules.player.offhand.OffhandSettings.SafeOffhand;
import combatant.client.features.module.modules.player.offhand.OffhandSwapper;
import combatant.client.features.module.modules.player.offhand.OffhandThreats;
import combatant.client.util.player.inventory.InventorySlotLocks;
import combatant.client.util.player.inventory.InventorySwap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;

import static combatant.client.features.module.modules.player.offhand.OffhandSettings.*;

/**
 * Offhand safety and consumption. This class declares the settings, the HUD action, the tick order and the public
 * API other modules use; the work lives in {@code player.offhand}:
 * <ul>
 *     <li>{@link OffhandThreats} decides when a totem is needed,</li>
 *     <li>{@link OffhandItems} finds and chooses items,</li>
 *     <li>{@link OffhandSwapper} moves one item into the offhand,</li>
 *     <li>{@link OffhandRefillSession} refills totems through an opened inventory,</li>
 *     <li>{@link OffhandConsumer} runs the eat/gapple lifecycle,</li>
 *     <li>{@link MainhandSwitcher} brings a consumable to the main hand and puts everything back.</li>
 * </ul>
 * Every click and held-slot change goes through {@code InventorySwap}/{@code InventoryMover}.
 * <p>
 * This module instance owns the {@code InventorySlotLocks.OFFHAND} reservation and the shared inventory lease held
 * by its components. Replacing the player or level discards their tick-domain state, reservations and queued work
 * without sending packets. A completed swap is confirmed only from the client-observed offhand stack after the
 * local click; no component treats that observation as server acknowledgement.
 */
@ModuleInfo(
        id = "offhand",
        displayName = "Offhand",
        aliases = {"AutoTotem", "AutoEat", "AutoGApple"},
        category = ModuleCategory.PLAYER,
        subcategory = ModuleSubcategory.AUTOMATION,
        description = "module.offhand.description")
public final class Offhand extends Module {
    private static final String ACTION_CONSUME = "consume";

    private final Minecraft mc = Minecraft.getInstance();

    @CommonSetting({"player.health_threshold", "pause_health", "health_threshold"}) @SettingId("health_threshold") private final NumberValue<Float> healthThreshold =
            new NumberValue<Float>("autototem_threshold", 10.0f, 1.0f, 40.0f);
    @CommonSetting("player.elytra_health") @SettingId("elytra_health") private final NumberValue<Float> elytraHealth =
            new NumberValue<Float>("autototem_elytra_health", 8.5f, 1.0f, 40.0f);
    @CommonSetting("combat.crystal_distance") @SettingId("crystal_distance") private final NumberValue<Float> crystalDistance =
            new NumberValue<Float>("autototem_crystal_distance", 4.0f, 1.0f, 6.0f);
    @CommonSetting("player.fall_check") @SettingId("fall_check") private final BooleanValue fallCheck =
            new BooleanValue("autototem_fall_check", true);
    @CommonSetting("items.save_unenchanted") @SettingId("save_taliks") private final BooleanValue saveTaliks =
            new BooleanValue("autototem_save_taliks", true);

    @SettingId("threats") private final BooleanGroupValue threats = new BooleanGroupValue("offhand_threats", List.of(THREAT_BROKEN_ARMOR, THREAT_MACE, THREAT_PROJECTILES));

    @SettingId("fallbacks") private final BooleanGroupValue fallbacks = new BooleanGroupValue("offhand_fallbacks", List.of(FALLBACK_SHIELD, FALLBACK_CRYSTAL, FALLBACK_ENCHANTED, FALLBACK_GAPPLE, FALLBACK_FOOD));

    // Higher number wins; equal priorities use stable safety-oriented order.
    @SettingId("fallback_shield_priority") private final NumberValue<Integer> shieldFallbackPriority = new NumberValue<Integer>("offhand_fallback_shield_priority", 10, 1, 10).visibleWhen(() -> fallbacks.get(FALLBACK_SHIELD));
    @SettingId("fallback_crystal_priority") private final NumberValue<Integer> crystalFallbackPriority = new NumberValue<Integer>("offhand_fallback_crystal_priority", 8, 1, 10).visibleWhen(() -> fallbacks.get(FALLBACK_CRYSTAL));
    @SettingId("fallback_enchanted_priority") private final NumberValue<Integer> enchantedFallbackPriority = new NumberValue<Integer>("offhand_fallback_enchanted_priority", 7, 1, 10).visibleWhen(() -> fallbacks.get(FALLBACK_ENCHANTED));
    @SettingId("fallback_gapple_priority") private final NumberValue<Integer> gappleFallbackPriority = new NumberValue<Integer>("offhand_fallback_gapple_priority", 6, 1, 10).visibleWhen(() -> fallbacks.get(FALLBACK_GAPPLE));
    @SettingId("fallback_food_priority") private final NumberValue<Integer> foodFallbackPriority = new NumberValue<Integer>("offhand_fallback_food_priority", 4, 1, 10).visibleWhen(() -> fallbacks.get(FALLBACK_FOOD));

    @SettingId("passive_swaps") private final BooleanValue passiveSwaps = new BooleanValue("offhand_passive_swaps", false);
    // Crystal in the offhand whenever a totem is not needed, so AutoCrystal places without a hotbar swap.
    @SettingId("crystal_when_safe") private final BooleanValue crystalWhenSafe = new BooleanValue("offhand_crystal_when_safe", false).visibleWhen(passiveSwaps::get);
    // Health that must be left after the worst crystal already in range goes off.
    @SettingId("crystal_safe_health") private final NumberValue<Float> crystalSafeHealth = new NumberValue<Float>("offhand_crystal_safe_health", 16.0f, 4.0f, 36.0f).visibleWhen(() -> passiveSwaps.get() && crystalWhenSafe.get());

    @SettingId("item_profiles") private final BooleanGroupValue itemProfiles = new BooleanGroupValue("offhand_item_profiles", List.of(PROFILE_TOTEM, PROFILE_SHIELD, PROFILE_CRYSTAL, PROFILE_GAPPLE, PROFILE_ENCHANTED, PROFILE_FOOD));
    @SettingId("safe_preference") private final EnumValue<SafeOffhand> safeOffhand = new EnumValue<>("offhand_safe_preference", SafeOffhand.KEEP, SafeOffhand.values()).visibleWhen(passiveSwaps::get);
    @SettingId("consume_hand") private final EnumValue<ConsumeHand> consumeHand = new EnumValue<>("offhand_consume_hand", ConsumeHand.AUTO, ConsumeHand.values());
    @SettingId("consume_combat") private final EnumValue<CombatConsume> consumeCombat = new EnumValue<>("offhand_consume_combat", CombatConsume.OUT_OF_COMBAT, CombatConsume.values());
    @SettingId("consume_cooldown") private final NumberValue<Integer> consumeCooldown = new NumberValue<Integer>("offhand_consume_cooldown", 80, 10, 240);
    @SettingId("auto_consume") private final BooleanValue autoConsume = new BooleanValue("offhand_auto_consume", true);
    @SettingId("consume_control") private final EnumValue<ConsumeControl> consumeControl = new EnumValue<>("offhand_consume_control", ConsumeControl.SEMI, ConsumeControl.values());
    @SettingId("use_gapples") private final BooleanValue useGapples = new BooleanValue("offhand_use_gapples", true);
    @SettingId("gapple_health") private final NumberValue<Float> gappleHealth = new NumberValue<Float>("offhand_gapple_health", 16.0f, 1.0f, 40.0f);
    @SettingId("use_food") private final BooleanValue useFood = new BooleanValue("offhand_use_food", true);
    @SettingId("hunger_threshold") private final NumberValue<Integer> hungerThreshold = new NumberValue<Integer>("offhand_hunger_threshold", 16, 1, 19);
    @SettingId("food_emergency_health") private final NumberValue<Float> foodEmergencyHealth = new NumberValue<Float>("offhand_food_emergency_health", 8.0f, 1.0f, 40.0f);
    @SettingId("eat_mode") private final EnumValue<EatMode> eatMode = new EnumValue<>("offhand_eat_mode", EatMode.EXACT, EatMode.values());
    @SettingId("return_slot") private final BooleanValue returnSlot = new BooleanValue("offhand_return_slot", true);

    // Opt-in: after a pop (or with an empty offhand) open the inventory like a human, wait a random
    // delay, move a totem to the offhand / hotbar slot through InventoryMover and close it again.
    @SettingId("inventory_refill") private final BooleanValue inventoryRefill = new BooleanValue("offhand_inventory_refill", false);
    @SettingId("refill_open_inventory") private final BooleanValue refillOpenInventory = new BooleanValue("offhand_refill_open_inventory", true).visibleWhen(inventoryRefill::get);
    @SettingId("refill_min_delay_ticks") private final NumberValue<Integer> refillMinDelay = new NumberValue<Integer>("offhand_refill_min_delay", 2, 0, 20).visibleWhen(inventoryRefill::get);
    @SettingId("refill_max_delay_ticks") private final NumberValue<Integer> refillMaxDelay = new NumberValue<Integer>("offhand_refill_max_delay", 5, 0, 20).visibleWhen(inventoryRefill::get);
    @SettingId("refill_hotbar_slot") private final NumberValue<Integer> refillHotbarSlot = new NumberValue<Integer>("offhand_refill_hotbar_slot", 0, 0, 9).visibleWhen(inventoryRefill::get);
    @SettingId("refill_save_enchanted") private final BooleanValue refillSaveEnchanted = new BooleanValue("offhand_refill_save_enchanted", true).visibleWhen(inventoryRefill::get);
    @SettingId("refill_prefer_hotbar") private final BooleanValue refillPreferHotbar = new BooleanValue("offhand_refill_prefer_hotbar", false).visibleWhen(inventoryRefill::get);
    @SettingId("refill_close_after") private final BooleanValue refillCloseAfter = new BooleanValue("offhand_refill_close_after", true).visibleWhen(inventoryRefill::get);

    private final OffhandSettings settings = new OffhandSettings(
            healthThreshold, elytraHealth, crystalDistance, fallCheck, saveTaliks, threats, fallbacks,
            shieldFallbackPriority, crystalFallbackPriority, enchantedFallbackPriority, gappleFallbackPriority,
            foodFallbackPriority, passiveSwaps, crystalWhenSafe, crystalSafeHealth, itemProfiles, safeOffhand,
            consumeHand, consumeCombat, consumeCooldown, autoConsume, consumeControl, useGapples, gappleHealth,
            useFood, hungerThreshold, foodEmergencyHealth, eatMode, returnSlot, inventoryRefill,
            refillOpenInventory, refillMinDelay, refillMaxDelay, refillHotbarSlot, refillSaveEnchanted,
            refillPreferHotbar, refillCloseAfter);

    private final OffhandThreats dangers = new OffhandThreats(settings);
    private final OffhandItems items = new OffhandItems(settings, dangers);
    private final InventoryLeaseKeeper lease = new InventoryLeaseKeeper(this);
    private final OffhandPacketOrder packetOrder = new OffhandPacketOrder();
    private final OffhandSwapper swapper = new OffhandSwapper(this, this::isEnabled, this::effectiveDanger, items, lease,
            this::onSwapTimedOut);
    private final MainhandSwitcher switcher = new MainhandSwitcher(this, settings, items, lease);
    @SettingId(ACTION_CONSUME) @BindSetting private final combatant.client.config.values.ActionBind consumeBind = new ActionBind(new KeyBindValue(ACTION_CONSUME, "V"), BindMode.PRESS);
    private final OffhandConsumer consumer = new OffhandConsumer(this, settings, this::isEnabled,
            consumeBind::isPressedOnce, dangers, items, swapper, switcher, packetOrder);
    private final OffhandRefillSession refill = new OffhandRefillSession(this, settings, this::isEnabled,
            swapper, dangers, items,
            () -> switcher.needsRestore() || switcher.isInventoryBusy() || consumer.isBusy());
    /** Owner-thread identity bound to the tick-domain state of every component above. */
    private LocalPlayer contextPlayer;
    private ClientLevel contextLevel;

    {
        lease.setBusy(() -> swapper.isPending() || switcher.isInventoryBusy() || refill.isActive());
    }

    @HudAction(id = "consume", label = "Consume", description = "Eat suitable food or an apple when offered", icon = "apple")
    public HudActionRegistry.State hudConsume() {
        return consumer.hudState(mc.player, isEnabled());
    }

    @Override
    public String getConfigName() {
        return "autototem";
    }

    // Runs at the start of the client tick (after PacketWindow/InventorySwap tick, before vanilla input and
    // movement), so every slot, use and cancel action stays in the pre-move window.
    @EventHandler(priority = Integer.MAX_VALUE - 2)
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled()) return;
        if (!bindCombatContext()) return;
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isDeadOrDying()) {
            resetComponentState();
            return;
        }
        if (mc.isPaused()) {
            resetForPause();
            return;
        }
        // Refill first: it yields to (and aborts for) any swap Offhand's own policy has pending, so
        // only one path owns the offhand slot per tick.
        boolean refillWasActive = refill.isActive();
        refill.tick();
        if (refillWasActive && !refill.isActive()) lease.releaseIfIdle();
        tickOffhand();
    }

    @EventHandler(priority = -20000)
    private void onPacketSend(PacketEvent.Send event) {
        if (event.isCancelled()) return;
        packetOrder.onOutgoingPacket(event.getPacket());
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        resetForContextChange();
    }

    /**
     * Binds the exact client player/level pair. A replaced player or level is a new
     * tick domain: reservations, queued work and timing state from the old context
     * are discarded without sending packets. Invalid contexts keep no binding.
     */
    private boolean bindCombatContext() {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        boolean valid = player != null && level != null && player.level() == level && mc.gameMode != null;
        if (!valid) {
            if (contextPlayer != null || contextLevel != null) resetForContextChange();
            return false;
        }
        if (contextPlayer != player || contextLevel != level) {
            resetForContextChange();
            contextPlayer = player;
            contextLevel = level;
        }
        return true;
    }

    private void resetForPause() {
        InventorySlotLocks.release(this);
        swapper.reset();
        refill.resetAll();
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
        lease.reset();
        dangers.resetForcedTotem();
        consumer.resetPaused();
        packetOrder.reset();
    }

    /** Discards all component state and queued work without sending packets (death, respawn, context change). */
    private void resetComponentState() {
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
        swapper.reset();
        refill.resetAll();
        lease.reset();
        dangers.resetSession();
        consumer.resetForContext();
        InventorySlotLocks.release(this);
        packetOrder.reset();
    }

    private void resetForContextChange() {
        resetComponentState();
        contextPlayer = null;
        contextLevel = null;
    }

    private void tickOffhand() {
        LocalPlayer player = mc.player;
        if (player == null) return;

        boolean protectiveDanger = dangers.shouldHoldTotem(player);
        // A selected Totem preset reserves the offhand even while healthy: otherwise the
        // player can remove the totem and the next queued passive swap silently restores it.
        // Other presets leave the slot free until the protective policy actually needs it.
        boolean fixedTotemPreset = passiveSwaps.get()
                && safeOffhand.get() == SafeOffhand.TOTEM
                && itemProfiles.get(PROFILE_TOTEM);
        boolean protectiveReservation = protectiveDanger
                && (items.isTotemInOffhand(player) || items.findTotemSlot(player) >= 0
                    || items.findDangerFallbackSlot(player) >= 0 || swapper.isPending());
        if (fixedTotemPreset || protectiveReservation) {
            InventorySlotLocks.claim(this, InventorySlotLocks.OFFHAND, "Offhand");
        } else {
            InventorySlotLocks.release(this);
        }

        // Start-of-tick order matters for Grim: restores and slot selections first (they are only sent while the
        // window allows it), releases and uses of this tick afterwards.
        lease.tick(player);
        swapper.yieldToEmergency(player);
        switcher.tick(player);
        consumer.flushRelease(player);
        if (swapper.update(player)) return;

        consumer.observeUse(player);
        boolean danger = effectiveDanger(player);
        if (danger) consumer.yieldToDanger(player);

        if (!consumer.holdsOffhandTurn() || danger) updateOffhandPolicy(player, danger);
        if (swapper.isPending() || swapper.isQuiet(player) || switcher.isQuiet(player)) {
            consumer.clearSuggestionIfIdle();
            return;
        }
        consumer.tick(player, danger);
    }

    @Override
    public void onDisable() {
        InventorySlotLocks.release(this);
        swapper.reset();
        refill.resetAll();
        consumer.shutdown(mc.player);
        dangers.resetSession();
        lease.reset();
        packetOrder.reset();
    }

    @Override
    public void onEnable() {
        refill.resetAll();
        packetOrder.reset();
    }

    private void onSwapTimedOut() {
        consumer.abandonOffhandTurn();
    }


    private boolean effectiveDanger(LocalPlayer player) {
        boolean danger = dangers.shouldHoldTotem(player);
        // Crystals nearby always count as danger above; with a crystal offhand that is the point.
        if (danger && passiveSwaps.get() && crystalWhenSafe.get() && dangers.isSafeForCrystal(player)) return false;
        return danger;
    }

    public boolean shouldHoldTotemNow(LocalPlayer player) {
        if (!isEnabled() || player == null || mc.level == null || player.level() != mc.level
                || !player.isAlive() || player.isDeadOrDying()) return false;
        return dangers.shouldHoldTotem(player);
    }

    public boolean isTotemPriorityActive(LocalPlayer player) {
        if (!isEnabled() || player == null) return false;
        if (shouldHoldTotemNow(player) || swapper.isPending()) return true;
        if (!items.isItemUsable(player, Items.TOTEM_OF_UNDYING.getDefaultInstance())) return false;
        return items.isTotemInOffhand(player) || items.findTotemSlot(player) != -1;
    }

    public boolean canProvideTotemNow(LocalPlayer player) {
        if (!isEnabled() || player == null || mc.gameMode == null) return false;
        if (mc.isPaused() || !player.isAlive() || player.isDeadOrDying()) return false;
        if (!items.isItemUsable(player, Items.TOTEM_OF_UNDYING.getDefaultInstance())) return false;
        if (items.isTotemInOffhand(player)) return true;
        if (swapper.isPending()) return false;
        return items.findTotemSlot(player) != -1;
    }

    public boolean ensureTotemForDanger(LocalPlayer player) {
        if (!canProvideTotemNow(player)) return false;
        dangers.forceTotemUntil(player.tickCount + InventorySwap.INSTANCE.queuedMaxTicks() + 8);
        if (items.isTotemInOffhand(player)) return true;
        int slot = items.findTotemSlot(player);
        return slot != -1 && swapper.request(slot, true);
    }

    public boolean isTotemSwapPending() {
        return swapper.isPending();
    }


    private void updateOffhandPolicy(LocalPlayer player, boolean danger) {
        if (!danger) {
            if (!passiveSwaps.get() || refill.isActive()) return;
            int preferred = -1;
            if (itemProfiles.get(PROFILE_CRYSTAL) && crystalWhenSafe.get() && dangers.isSafeForCrystal(player)) {
                preferred = items.findUsable(player, stack -> stack.is(Items.END_CRYSTAL));
            }
            if (preferred < 0 && safeOffhand.get() == SafeOffhand.TOTEM && itemProfiles.get(PROFILE_TOTEM)) {
                preferred = items.findTotemSlot(player);
            } else if (preferred < 0 && safeOffhand.get() != SafeOffhand.KEEP
                    && safeOffhand.get() != SafeOffhand.TOTEM) {
                preferred = items.preferredSafeOffhand(player);
            }
            if (preferred >= 0) {
                ItemStack wanted = player.getInventory().getItem(preferred);
                if (!ItemStack.isSameItemSameComponents(player.getOffhandItem(), wanted)) {
                    swapper.request(preferred, false);
                }
            }
            return;
        }

        int totemSlot = items.findTotemSlot(player);
        if (items.isItemUsable(player, Items.TOTEM_OF_UNDYING.getDefaultInstance())
                && (items.isTotemInOffhand(player) || totemSlot != -1)) {
            if (!items.isTotemInOffhand(player) && totemSlot != -1) {
                swapper.request(totemSlot, true);
            }
            return;
        }

        int fallbackSlot = items.findDangerFallbackSlot(player);
        if (fallbackSlot >= 0 && fallbackSlot < 36) {
            ItemStack wanted = player.getInventory().getItem(fallbackSlot);
            if (!ItemStack.isSameItemSameComponents(player.getOffhandItem(), wanted)) {
                swapper.request(fallbackSlot, true);
            }
        }
    }
}
