/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import combatant.client.config.SettingPicker;
import combatant.client.config.SettingId;
import combatant.client.config.values.PickerMode;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.StringValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.server.AuctionMenuParser;
import combatant.client.util.server.ServerContainerMenus;
import combatant.client.util.text.ServerChat;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Works through listed items either by dropping whole stacks (from the inventory, or from an open chest) or, with
 * "fulfill orders" on, by opening a configurable {@code /order}-style menu, picking an order for a listed item that pays at
 * least the configured per-item price, and shift-moving the listed items into its delivery menu. One action per
 * configurable delay.
 */
@ModuleInfo(
        id = "orderdropper",
        displayName = "OrderDropper",
        aliases = {"OrderFulfill", "ItemDropper"},
        category = ModuleCategory.MISC,
        subcategory = ModuleSubcategory.UTILITY,
        description = "module.orderdropper.description")
public final class OrderDropper extends Module {

    private static final int MAIN_SLOTS = 36;

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("items") @SettingPicker(PickerMode.ITEMS) private final ItemIdSetValue items = new ItemIdSetValue("orderDropperItems");
    @SettingId("action_delay_ticks") private final NumberValue<Integer> actionDelay = new NumberValue<Integer>("orderDropperDelay", 4, 1, 100);
    @SettingId("fulfill_orders") private final BooleanValue fulfill = new BooleanValue("orderDropperFulfill", false);
    @SettingId("order_command") private final StringValue orderCommand = new StringValue("orderDropperCommand", "order");
    @SettingId("orders_menu_title") private final StringValue ordersMenuTitle = new StringValue("orderDropperOrdersTitle", "order");
    @SettingId("delivery_menu_title") private final StringValue deliveryMenuTitle = new StringValue("orderDropperDeliveryTitle", "deliver");
    @SettingId("confirmation_label") private final StringValue confirmationLabel = new StringValue("orderDropperConfirmLabel", "confirm");
    @SettingId("navigation_rows") private final NumberValue<Integer> navigationRows = new NumberValue<Integer>("orderDropperNavigationRows", 1, 0, 3);
    @SettingId("min_unit_price") private final StringValue minUnitPrice = new StringValue("orderDropperMinPrice", "");
    @SettingId("order_cooldown_ticks") private final NumberValue<Integer> orderCooldown =
            new NumberValue<Integer>("orderDropperOrderCooldown", 100, 20, 1200);
    @SettingId("drop_from_chest") private final BooleanValue fromChest = new BooleanValue("orderDropperFromChest", false);

    private long ticks;
    private long nextActionTick;
    private long nextOrderTick;
    private int handled;
    private double minPrice;

    @Override
    public void onEnable() {
        ticks = 0;
        nextActionTick = 0;
        nextOrderTick = 0;
        handled = 0;
        minPrice = minUnitPrice.get().isBlank() ? 0.0 : AuctionMenuParser.parseMoney(minUnitPrice.get());
        if (items.get().isEmpty()) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(OrderDropper.class, NotificationMessage.Severity.ERROR, I18n.get("notification.orderdropper.no_items")));
            setEnabled(false);
        } else if (minPrice < 0.0) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(OrderDropper.class, NotificationMessage.Severity.ERROR, I18n.get("notification.orderdropper.bad_price")));
            setEnabled(false);
        }
    }

    @Override
    public void onDisable() {
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
        if (handled > 0) NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(OrderDropper.class, NotificationMessage.Severity.INFO, I18n.get("notification.orderdropper.summary", handled)));
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) {
            setEnabled(false);
            return;
        }
        ticks++;
        if (ticks < nextActionTick) return;

        if (!ServerContainerMenus.isMenuOpen(mc)) {
            if (ClientScreen.current(mc) != null) return;
            if (fulfill.get()) {
                if (ticks >= nextOrderTick && hasListed(player.getInventory())) {
                    String command = ServerChat.normalizeCommand(orderCommand.get());
                    if (command.isBlank() || command.indexOf('\n') >= 0 || command.indexOf('\r') >= 0) {
                        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(OrderDropper.class, NotificationMessage.Severity.WARNING, I18n.get("notification.orderdropper.bad_command")));
                        setEnabled(false);
                        return;
                    }
                    if (ServerChat.command(command)) nextOrderTick = ticks + orderCooldown.get();
                }
            } else {
                dropFrom(player.inventoryMenu, player);
            }
            return;
        }

        AbstractContainerMenu menu = player.containerMenu;
        String title = AuctionMenuParser.normalize(ServerContainerMenus.menuTitle(mc));
        if (fulfill.get()) {
            // Only interact with explicitly configured order/delivery menus, not arbitrary chest inventories.
            if (titleMatches(title, deliveryMenuTitle.get())) deliver(player, menu);
            else if (titleMatches(title, ordersMenuTitle.get())) pickOrder(player, menu);
        } else if (fromChest.get()) {
            dropFrom(menu, player);
        }
    }

    private void pickOrder(LocalPlayer player, AbstractContainerMenu menu) {
        int menuSlots = 0;
        for (Slot slot : menu.slots) {
            if (ServerContainerMenus.isMenuSlot(slot)) menuSlots++;
        }
        for (Slot slot : menu.slots) {
            if (!ServerContainerMenus.isMenuSlot(slot) || slot.index >= menuSlots - navigationRows.get() * 9 || !slot.hasItem()) continue;
            ItemStack stack = slot.getItem();
            if (!items.get().contains(AuctionMenuParser.itemId(stack)) || !holds(player.getInventory(), stack)) continue;
            AuctionMenuParser.Listing order = AuctionMenuParser.parse(stack);
            if (order == null || !order.priced() || order.unitPrice() < minPrice) continue;
            ServerContainerMenus.click(mc, slot.index);
            nextActionTick = ticks + actionDelay.get();
            return;
        }
        // Nothing worth delivering right now; close so the open timer retries later.
        player.closeContainer();
        nextOrderTick = ticks + orderCooldown.get();
    }

    private void deliver(LocalPlayer player, AbstractContainerMenu menu) {
        for (Slot slot : menu.slots) {
            if (slot.container instanceof Inventory && slot.getContainerSlot() < MAIN_SLOTS
                    && slot.hasItem() && matches(slot.getItem())) {
                handled += slot.getItem().getCount();
                ServerContainerMenus.click(mc, slot.index, 0, ContainerInput.QUICK_MOVE);
                nextActionTick = ticks + actionDelay.get();
                return;
            }
        }
        String label = confirmationLabel.get();
        int confirm = label == null || label.isBlank() ? -1
                : ServerContainerMenus.findMenuSlotByName(menu, label);
        if (confirm >= 0) {
            ServerContainerMenus.click(mc, confirm);
            nextActionTick = ticks + actionDelay.get();
            return;
        }
        player.closeContainer();
        nextOrderTick = ticks + orderCooldown.get();
    }

    private static boolean titleMatches(String title, String setting) {
        String expected = AuctionMenuParser.normalize(setting);
        return !expected.isBlank() && title.contains(expected);
    }

    /** Throws the first listed whole stack found in the given menu's inventory (or chest) slots. */
    private void dropFrom(AbstractContainerMenu menu, LocalPlayer player) {
        boolean chest = menu != player.inventoryMenu;
        int expectedContainerId = menu.containerId;
        for (Slot slot : menu.slots) {
            boolean eligible = chest
                    ? ServerContainerMenus.isMenuSlot(slot)
                    : slot.container instanceof Inventory && slot.getContainerSlot() < MAIN_SLOTS;
            if (!eligible || !slot.hasItem() || !matches(slot.getItem())) continue;
            int slotId = slot.index;
            if (InventorySwap.INSTANCE.command(this, InventoryActionKind.INVENTORY_CLICK, () -> {
                LocalPlayer currentPlayer = mc.player;
                if (currentPlayer == null || currentPlayer.containerMenu == null) return;
                AbstractContainerMenu currentMenu = currentPlayer.containerMenu;
                if (currentMenu.containerId != expectedContainerId || slotId < 0 || slotId >= currentMenu.slots.size()) return;
                Slot currentSlot = currentMenu.slots.get(slotId);
                if (currentSlot == null || !currentSlot.hasItem() || !matches(currentSlot.getItem())) return;
                int count = currentSlot.getItem().getCount();
                if (InventorySwap.INSTANCE.throwSlot(slotId)) {
                    handled += count;
                }
            })) {
                nextActionTick = ticks + actionDelay.get();
            }
            return;
        }
    }

    private boolean matches(ItemStack stack) {
        return !stack.isEmpty() && items.get().contains(AuctionMenuParser.itemId(stack));
    }

    private boolean hasListed(Inventory inventory) {
        for (int i = 0; i < MAIN_SLOTS; i++) {
            if (matches(inventory.getItem(i))) return true;
        }
        return false;
    }

    /** True when the inventory holds the same item as the order shows. */
    private static boolean holds(Inventory inventory, ItemStack order) {
        for (int i = 0; i < MAIN_SLOTS; i++) {
            ItemStack have = inventory.getItem(i);
            if (!have.isEmpty() && have.getItem() == order.getItem()) return true;
        }
        return false;
    }
}
