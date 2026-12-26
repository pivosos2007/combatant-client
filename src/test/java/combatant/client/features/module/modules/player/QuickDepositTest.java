/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuickDepositTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void requiresAnExactMatchAndSpaceInTheStorageSection() {
        var inventory = new SimpleContainer(3);
        var slots = List.of(new Slot(inventory, 0, 0, 0, Slot.Section.CONTAINER),
                new Slot(inventory, 1, 0, 0, Slot.Section.CONTAINER),
                new Slot(inventory, 2, 0, 0, Slot.Section.CONTAINER));
        var apples = new ItemStack(Items.APPLE, 16);
        inventory.setItem(2, apples);
        assertFalse(QuickDeposit.accepts(slots, 2, apples));
        inventory.setItem(0, new ItemStack(Items.APPLE, 64));
        assertTrue(QuickDeposit.accepts(slots, 2, apples));
        inventory.setItem(1, new ItemStack(Items.BREAD));
        assertFalse(QuickDeposit.accepts(slots, 2, apples));
        inventory.setItem(0, new ItemStack(Items.APPLE, 57));
        assertTrue(QuickDeposit.accepts(slots, 2, apples));
        apples.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
        assertFalse(QuickDeposit.accepts(slots, 2, apples));
    }

    @Test void excludesToolsAndRespectsSlotRestrictions() {
        var inventory = new SimpleContainer(2);
        var slots = List.of(new Slot(inventory, 0, 0, 0, Slot.Section.CONTAINER),
                new Slot(inventory, 1, 0, 0, Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        inventory.setItem(0, new ItemStack(Items.APPLE, 64));
        assertFalse(QuickDeposit.accepts(slots, 2, new ItemStack(Items.APPLE)));
        inventory.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        assertFalse(QuickDeposit.accepts(slots, 2, new ItemStack(Items.DIAMOND_SWORD)));
        assertFalse(QuickDeposit.accepts(slots, 2, ItemStack.EMPTY));
    }
}
