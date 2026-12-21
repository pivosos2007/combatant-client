/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.offhand;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Expected-stack checks for delayed clicks: a missing or replaced source item must not validate. */
class OffhandSwapContractTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Holder<Item> item(Item item) {
        return Holder.direct(item, DataComponentMap.EMPTY);
    }

    @Test
    void missingSourceItemNeverMatchesExpectedTotem() {
        ItemStack expected = new ItemStack(item(Items.TOTEM_OF_UNDYING));
        assertFalse(OffhandSwapper.matchesExpected(ItemStack.EMPTY, expected));
        assertFalse(OffhandSwapper.matchesExpected(null, expected));
        assertFalse(OffhandSwapper.matchesExpected(new ItemStack(item(Items.TOTEM_OF_UNDYING)), ItemStack.EMPTY));
    }

    @Test
    void replacedSourceItemDoesNotMatchExpectedTotem() {
        assertFalse(OffhandSwapper.matchesExpected(new ItemStack(item(Items.ENDER_PEARL)),
                new ItemStack(item(Items.TOTEM_OF_UNDYING))));
    }

    @Test
    void sameTotemStackStillMatchesAfterPartialCountChange() {
        Holder<Item> totem = item(Items.TOTEM_OF_UNDYING);
        ItemStack expected = new ItemStack(totem, 2);
        assertTrue(OffhandSwapper.matchesExpected(new ItemStack(totem, 1), expected));
    }
}
