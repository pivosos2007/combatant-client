/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Item classification used by movement code to avoid its special handling while
 * projectile-related equipment is present. This is not a general test of
 * whether an item can launch a projectile or whether it is currently in use.
 */
public enum OmniItemUtils {
    ;

    /**
     * Tests the equipped chest slot and both hands. Elytra in the chest slot,
     * bows, crossbows, ender pearls and tridents without a Riptide enchantment
     * key qualify. The test does not require active item use, ammunition or flight.
     *
     * @param player local player whose equipment is read on the client thread;
     *               may be null
     * @return whether the equipment matches the movement exclusion criteria
     */
    public static boolean isProjectileWeaponInHand(LocalPlayer player) {
        if (player == null) return false;

        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (chest != null && chest.getItem() == Items.ELYTRA) {
            return true;
        }

        ItemStack mainHand = player.getMainHandItem();
        ItemStack offHand = player.getOffhandItem();
        return isProjectileItem(mainHand) || isProjectileItem(offHand);
    }

    /**
     * Tests a non-null hand stack using the movement exclusion criteria.
     * Empty stacks and tridents with a registered Riptide key do not qualify.
     */
    static boolean isProjectileItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        if (item instanceof BowItem || item instanceof CrossbowItem || item == Items.ENDER_PEARL) return true;
        if (item != Items.TRIDENT) return false;

        ItemEnchantments ench = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (var entry : ench.keySet()) {
            if (Enchantments.RIPTIDE.equals(entry.unwrapKey().orElse(null))) return false;
        }
        return true;
    }
}
