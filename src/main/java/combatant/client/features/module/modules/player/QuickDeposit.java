/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.BindSetting;
import combatant.client.config.SettingId;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;

@ModuleInfo(id = "quickdeposit", displayName = "QuickDeposit", aliases = {"AutoDeposit"},
        category = ModuleCategory.PLAYER, subcategory = ModuleSubcategory.AUTOMATION,
        description = "module.quickdeposit.description")
public final class QuickDeposit extends Module {
    @BindSetting @SettingId("deposit") private final ActionBind deposit =
            new ActionBind(new KeyBindValue("quickDeposit", "NONE"), BindMode.HOLD);
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<>("depositDelay", 3, 1, 20);

    private AbstractContainerMenu active;
    private boolean wasHeld = true;
    private long revision;
    private int cooldown;

    @Override
    public void onTick() {
        boolean held = deposit.isHeldAllowScreen();
        boolean pressed = held && !wasHeld;
        wasHeld = held;
        if (!held) {
            stop();
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (pressed && player != null && (player.containerMenu instanceof ChestMenu
                || player.containerMenu instanceof ShulkerBoxMenu)) {
            active = player.containerMenu;
            revision = InventorySwap.INSTANCE.manualInputRevision();
        }
        if (active == null) return;
        if (!valid(player, active)) {
            stop();
            return;
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (!PacketWindow.INSTANCE.stationaryForClick()
                || InventorySwap.INSTANCE.hasQueuedInventoryAction(this, null)) return;

        AbstractContainerMenu menu = active;
        int first = InventorySwap.playerInventoryStart(menu);
        if (first <= 0 || first >= menu.slots.size()) {
            stop();
            return;
        }
        for (int i = first; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            int index = slot.getContainerSlot();
            if (slot.container != player.getInventory() || index < 9 || index >= 36 || !slot.mayPickup(player)) continue;
            if (!accepts(menu.slots, first, slot.getItem())) continue;
            ItemStack expected = slot.getItem().copy();
            InventorySwap.INSTANCE.command(this, InventoryActionKind.INVENTORY_CLICK, () -> {
                if (!valid(player, menu) || !PacketWindow.INSTANCE.stationaryForClick()
                        || !ItemStack.matches(expected, slot.getItem()) || !slot.mayPickup(player)
                        || !accepts(menu.slots, first, expected)) return;
                boolean sent = InventorySwap.INSTANCE.quickMove(slot.index);
                if (!sent || ItemStack.matches(expected, slot.getItem())) active = null;
                cooldown = delay.get() - 1;
            });
            return;
        }
        stop();
    }

    private boolean valid(LocalPlayer player, AbstractContainerMenu menu) {
        return isEnabled() && active == menu && deposit.isHeldAllowScreen() && player != null
                && Minecraft.getInstance().player == player && player.isAlive() && !player.isSpectator()
                && player.containerMenu == menu && menu.getCarried().isEmpty()
                && ClientScreen.current() instanceof AbstractContainerScreen<?> screen && screen.getMenu() == menu
                && InventorySwap.INSTANCE.manualInputRevision() == revision && !Modules.enabled(ChestStealer.class);
    }

    static boolean accepts(List<Slot> slots, int storageSize, ItemStack incoming) {
        if (incoming.isEmpty() || !incoming.isStackable()) return false;
        boolean match = false, space = false;
        for (int i = 0; i < storageSize; i++) {
            Slot slot = slots.get(i);
            ItemStack existing = slot.getItem();
            if (existing.isEmpty()) {
                if (slot.mayPlace(incoming) && slot.getMaxStackSize(incoming) > 0) space = true;
            } else if (ItemStack.isSameItemSameComponents(existing, incoming)) {
                match = true;
                if (slot.mayPlace(incoming) && existing.getCount() < slot.getMaxStackSize(incoming)) space = true;
            }
            if (match && space) return true;
        }
        return false;
    }

    private void stop() {
        if (active == null) return;
        active = null;
        cooldown = 0;
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
    }

    @Override public void onDisable() { stop(); wasHeld = true; }
    @EventHandler private void onWorldChange(WorldChangeEvent event) { stop(); wasHeld = true; }
}
