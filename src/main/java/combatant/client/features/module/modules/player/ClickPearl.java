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
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import combatant.client.config.values.BooleanValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.player.ResetAttackCooldown;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.InventorySwap;

@ModuleInfo(
        id = "clickpearl",
        displayName = "ClickPearl",
        category = ModuleCategory.PLAYER, subcategory = ModuleSubcategory.AUTOMATION,
        description = "module.clickpearl.description")
public class ClickPearl extends Module {
    private static final String ACTION_CLICKPEARL = "clickpearl";

    @SettingId("use_offhand") private final BooleanValue useOffhand = new BooleanValue("clickPearlUseOffhand", true);
    @SettingId("search_inventory") private final BooleanValue searchInventory = new BooleanValue("clickPearlSearchInventory", true);
    @SettingId("swing") private final BooleanValue swing = new BooleanValue("clickPearlSwing", true);

    private final Minecraft client = Minecraft.getInstance();
    private boolean pendingThrow;
    private int pendingThrowUntilTick = -1;

    @SettingId(ACTION_CLICKPEARL) @BindSetting private final combatant.client.config.values.ActionBind clickPearlBind =
            new ActionBind(new KeyBindValue(ACTION_CLICKPEARL, "Z"), BindMode.PRESS);

    public ClickPearl() {
        // Default binds:
        // - Toggle module with LEFT_CTRL+Z
        // - Action key is Z (handled by module's own logic)
        toggleBind.set(combatant.client.input.InputKeyCatalog.parseValidChord("LEFT_CTRL+Z"));
    }

    @combatant.client.features.gui.hud.actions.HudAction(id = ACTION_CLICKPEARL,
            label = "Pearl", description = "Throw an ender pearl", icon = "circle-dot")
    public combatant.client.features.gui.hud.actions.HudActionRegistry.State hudPearl() {
        var player = client.player;
        boolean hasPearl = player != null && (useOffhand.get() && isPearl(player.getOffhandItem())
                || findPearlInHotbar(player) >= 0
                || searchInventory.get() && findPearlInInventory(player) >= 0);
        boolean cooling = player != null && player.getCooldowns().isOnCooldown(new ItemStack(Items.ENDER_PEARL));
        return new combatant.client.features.gui.hud.actions.HudActionRegistry.State(
                new ItemStack(Items.ENDER_PEARL), hasPearl, false, false, cooling ? 1.0f : 0.0f);
    }

    @Override
    public void onDisable() {
        pendingThrow = false;
        pendingThrowUntilTick = -1;
        InventorySwap.INSTANCE.cancelQueuedInventoryActions(this);
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        if (client.player == null || client.gameMode == null) return;

        if (clickPearlBind.isPressedOnce()) {
            pendingThrow = true;
            pendingThrowUntilTick = client.player.tickCount + 5;
        }
    }

    /** Runs at the start of the next client tick, before key handling or movement can make a use post-move. */
    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!pendingThrow || !isEnabled()) return;
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || player.tickCount > pendingThrowUntilTick) {
            pendingThrow = false;
            pendingThrowUntilTick = -1;
            return;
        }
        if (tryThrowPearl()) {
            pendingThrow = false;
            pendingThrowUntilTick = -1;
        }
    }

    /** Returns false while a legal pre-movement packet window should be retried next tick. */
    private boolean tryThrowPearl() {
        LocalPlayer player = client.player;
        MultiPlayerGameMode manager = client.gameMode;
        if (player == null || manager == null) return true;
        if (player.getCooldowns().isOnCooldown(new ItemStack(Items.ENDER_PEARL))) return true;

        ItemStack off = player.getOffhandItem();
        if (useOffhand.get() && isPearl(off)) {
            boolean used = InventorySwap.INSTANCE.withHeldItem(InteractionHand.OFF_HAND, () -> {
                InventorySwap.INSTANCE.useItem(InteractionHand.OFF_HAND);
                swingIfEnabled(InteractionHand.OFF_HAND);
            });
            return used;
        }

        int hotbarPearl = findPearlInHotbar(player);
        if (hotbarPearl != -1) {
            boolean used = InventorySwap.INSTANCE.withOneShotHotbar(
                    this, hotbarPearl, InventoryActionKind.USE_ITEM, true, true, () -> {
                        InventorySwap.INSTANCE.useItem(InteractionHand.MAIN_HAND);
                        swingIfEnabled(InteractionHand.MAIN_HAND);
                    });
            return used;
        }

        if (!searchInventory.get()) return true;
        if (InventorySwap.INSTANCE.hasQueuedInventoryAction(this, InventoryActionKind.INVENTORY_CLICK)) {
            return false;
        }
        int invPearl = findPearlInInventory(player);
        if (invPearl == -1) return true;

        int originalSlot = InventorySwap.INSTANCE.clientSelectedSlot();
        int emptyHotbar = findFirstEmptyHotbarSlot(player);
        int targetHotbar = emptyHotbar != -1 ? emptyHotbar : originalSlot;
        boolean restoreSwap = emptyHotbar == -1;
        boolean[] ran = {false};
        InventorySwap.INSTANCE.executeAfterInventorySwap(
                this, invPearl, targetHotbar, restoreSwap, true, this::isPearl, () -> {
                    pendingThrow = false;
                    pendingThrowUntilTick = -1;
                    ran[0] = true;
                    InventorySwap.INSTANCE.useItem(InteractionHand.MAIN_HAND);
                    swingIfEnabled(InteractionHand.MAIN_HAND);
                    if (restoreSwap && client.player != null) {
                        ResetAttackCooldown.resetAttackCooldown(client.player);
                    }
                });
        return ran[0];
    }

    private void swingIfEnabled(InteractionHand hand) {
        if (swing.get()) InventorySwap.INSTANCE.swingHand(hand);
    }

    private boolean isPearl(ItemStack stack) {
        return stack != null && stack.is(Items.ENDER_PEARL);
    }

    private int findPearlInHotbar(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            if (isPearl(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private int findPearlInInventory(LocalPlayer player) {
        for (int i = 0; i < 36; i++) {
            if (isPearl(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private int findFirstEmptyHotbarSlot(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).isEmpty()) return i;
        }
        return -1;
    }

    private int findItemInInventory(LocalPlayer player, ItemStack itemStack) {
        if (itemStack == null || itemStack.isEmpty()) return -1;
        for (int i = 0; i < 36; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (!s.isEmpty() && s.getItem() == itemStack.getItem()) return i;
        }
        return -1;
    }
}
