/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression coverage for the hand-only movement exclusion, without a live player. */
final class OmniItemUtilsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ItemStack stack(Item item) {
        return new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
    }

    @Test
    void acceptsSupportedHandItemsWithoutActiveUse() {
        assertTrue(OmniItemUtils.isProjectileItem(stack(Items.BOW)));
        assertTrue(OmniItemUtils.isProjectileItem(stack(Items.CROSSBOW)));
        assertTrue(OmniItemUtils.isProjectileItem(stack(Items.ENDER_PEARL)));
        assertTrue(OmniItemUtils.isProjectileItem(stack(Items.TRIDENT)));
    }

    @Test
    void excludesEmptyAndUnsupportedHandItems() {
        assertFalse(OmniItemUtils.isProjectileWeaponInHand(null));
        assertFalse(OmniItemUtils.isProjectileItem(ItemStack.EMPTY));
        assertFalse(OmniItemUtils.isProjectileItem(stack(Items.ELYTRA)));
        assertFalse(OmniItemUtils.isProjectileItem(stack(Items.SNOWBALL)));
        assertFalse(OmniItemUtils.isProjectileItem(stack(Items.EGG)));
        assertFalse(OmniItemUtils.isProjectileItem(stack(Items.STONE)));
    }

    @Test
    void excludesOnlyTridentsWithTheRiptideKey() {
        ItemStack trident = stack(Items.TRIDENT);
        // Only registry keys are inspected; the test does not need bound enchantment values.
        HolderOwner<Enchantment> owner = new HolderOwner<>() {};
        ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        enchantments.set(Holder.Reference.createStandAlone(owner, Enchantments.LOYALTY), 1);
        trident.set(DataComponents.ENCHANTMENTS, enchantments.toImmutable());
        assertTrue(OmniItemUtils.isProjectileItem(trident));

        enchantments.set(Holder.Reference.createStandAlone(owner, Enchantments.RIPTIDE), 1);
        trident.set(DataComponents.ENCHANTMENTS, enchantments.toImmutable());
        assertFalse(OmniItemUtils.isProjectileItem(trident));
    }

}
