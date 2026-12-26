/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.config.SettingId;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.SlotResult;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Selects a hotbar shield while the player's Use binding is held, then restores the weapon slot.
 */
@ModuleInfo(
        id = "rightclickshield",
        displayName = "RightClickShield",
        aliases = {"AutoShield"},
        category = ModuleCategory.COMBAT,
        subcategory = ModuleSubcategory.LEGIT,
        description = "module.rightclickshield.description")
public final class RightClickShield extends Module {

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("weapon_type") private final EnumValue<WeaponType> weaponType = new EnumValue<>("rightClickShieldWeapon", WeaponType.BOTH, WeaponType.values());
    @SettingId("delay_ms") private final NumberValue<Integer> delayMs = new NumberValue<Integer>("rightClickShieldDelay", 0, 0, 200);

    private LocalPlayer owner;
    private int previousSlot = -1;
    private int shieldSlot = -1;
    private long pressedSince;

    @Override
    public void onEnable() {
        resetState();
    }

    @Override
    public void onDisable() {
        deactivate();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        deactivate();
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.options == null || ClientScreen.current(mc) != null
                || !mc.isWindowActive() || !player.isAlive() || player.isSpectator()
                || !mc.options.keyUse.isDown() || !MinecraftInputAdapter.isPressed(mc.options.keyUse)
                || player.getOffhandItem().is(Items.SHIELD)) {
            deactivate();
            return;
        }

        // A deferred slot switch can reach the server on a later tick; adopt it while Use is still held.
        if (owner == null && shieldSlot >= 0 && previousSlot >= 0
                && InventorySwap.INSTANCE.effectiveSelectedSlot() == shieldSlot
                && player.getMainHandItem().is(Items.SHIELD)) {
            owner = player;
            pressedSince = 0L;
            return;
        }

        // The physical Use binding belongs to vanilla. Only the slot selection belongs to us.
        if (owner != null) {
            if (owner != player || InventorySwap.INSTANCE.effectiveSelectedSlot() != shieldSlot
                    || !player.getMainHandItem().is(Items.SHIELD)) deactivate();
            return;
        }

        if (player.isUsingItem() || !matchesWeapon(player.getMainHandItem())) {
            if (owner == null && (shieldSlot >= 0 || previousSlot >= 0)) {
                InventorySwap.INSTANCE.cancelPendingSelectSlot(shieldSlot);
                resetState();
            }
            pressedSince = 0L;
            return;
        }
        SlotResult shield = InventorySwap.INSTANCE.findHotbar(stack -> stack.is(Items.SHIELD));
        if (!shield.found()) {
            pressedSince = 0L;
            return;
        }

        long now = System.currentTimeMillis();
        if (delayMs.get() > 0) {
            if (pressedSince == 0L) {
                pressedSince = now;
                return;
            }
            if (now - pressedSince < delayMs.get()) return;
        }

        previousSlot = InventorySwap.INSTANCE.clientSelectedSlot();
        shieldSlot = shield.slot();
        if (!InventorySwap.INSTANCE.selectHotbar(shieldSlot)) {
            // The packet window queues the switch for the next tick start; keep the slots so it can be adopted.
            pressedSince = 0L;
            return;
        }
        owner = player;
        pressedSince = 0L;
    }

    private boolean matchesWeapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return switch (weaponType.get()) {
            case SWORDS -> stack.is(ItemTags.SWORDS);
            case AXES -> stack.is(ItemTags.AXES);
            case BOTH -> stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES);
            case ALL_WEAPONS -> isWeapon(stack);
        };
    }

    static boolean isWeapon(ItemStack stack) {
        return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(Items.MACE) || stack.is(Items.TRIDENT);
    }

    private void deactivate() {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player != null && previousSlot >= 0) {
            if (owner != null) {
                if (owner == player && owner.level() == mc.level
                        && InventorySwap.INSTANCE.effectiveSelectedSlot() == shieldSlot) {
                    InventorySwap.INSTANCE.restoreHotbar(previousSlot);
                }
            } else if (shieldSlot >= 0 && mc.level != null) {
                InventorySwap.INSTANCE.cancelPendingSelectSlot();
                if (InventorySwap.INSTANCE.serverSelectedSlot() == shieldSlot) {
                    int raw = InventorySwap.INSTANCE.clientSelectedSlot();
                    int restore = raw == previousSlot || raw == shieldSlot ? previousSlot : raw;
                    InventorySwap.INSTANCE.restoreHotbar(restore);
                }
            }
        }
        resetState();
    }

    private void resetState() {
        owner = null;
        pressedSince = 0L;
        previousSlot = -1;
        shieldSlot = -1;
    }

    public enum WeaponType {
        BOTH,
        SWORDS,
        AXES,
        ALL_WEAPONS
    }
}
