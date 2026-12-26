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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Headless regression tests for Offhand packet-order, lease, usability and cleanup hardening. */
class OffhandHardeningTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Holder<Item> item(Item item) {
        return Holder.direct(item, DataComponentMap.EMPTY);
    }

    @Test
    void mainhandSlotSelectionRunsAfterTheSwapClickTick() {
        assertFalse(MainhandSwitcher.selectionAllowedAt(20, 21),
                "a held-slot change must not follow the swap click in the same tick");
        assertTrue(MainhandSwitcher.selectionAllowedAt(21, 21));
        assertTrue(MainhandSwitcher.selectionAllowedAt(0, -1));
    }

    @Test
    void mainhandRestorePreservesManualSelectionAndWaitsForOtherLeases() {
        assertTrue(MainhandSwitcher.shouldRestoreSelection(3, 2, 3));
        assertTrue(MainhandSwitcher.shouldRestoreSelection(2, 2, -1));
        assertFalse(MainhandSwitcher.shouldRestoreSelection(4, 2, 3),
                "manual scroll away from the auto-selected slot wins");
        assertFalse(MainhandSwitcher.shouldRestoreSelection(4, 2, -1),
                "manual scroll before the selection committed wins");
        assertFalse(MainhandSwitcher.shouldRestoreSelection(3, -1, 3));

        assertFalse(MainhandSwitcher.leaseBlocksRestore(false, false, false, false));
        assertFalse(MainhandSwitcher.leaseBlocksRestore(true, true, true, true));
        assertTrue(MainhandSwitcher.leaseBlocksRestore(true, false, false, false),
                "another owner's hotbar lease must not be cleared by restoreHotbar");
        assertTrue(MainhandSwitcher.leaseBlocksRestore(false, false, true, false),
                "another owner's inventory lease blocks a selection restore");
        assertTrue(MainhandSwitcher.leaseBlocksRestore(true, false, true, true));
    }

    @Test
    void mainhandResetClearsQuietWindowAcrossPauseAndContextChanges() throws Exception {
        MainhandSwitcher switcher = new MainhandSwitcher(new Object(), null, null, null);
        Field quiet = MainhandSwitcher.class.getDeclaredField("quietUntilTick");
        quiet.setAccessible(true);
        quiet.setInt(switcher, 500);
        assertTrue(switcher.isQuietAtTick(500));
        assertTrue(switcher.isQuietAtTick(499));
        assertFalse(switcher.isQuietAtTick(501));

        switcher.reset();
        assertFalse(switcher.isQuietAtTick(500),
                "a replacement player must not inherit the previous context's quiet tick");
    }

    @Test
    void dangerCancelsMainhandUseWhenNoTotemIsHeldButKeepsItWithATotem() {
        assertFalse(OffhandConsumer.blocksDangerTotem(false, InteractionHand.MAIN_HAND, false));
        assertTrue(OffhandConsumer.blocksDangerTotem(true, InteractionHand.OFF_HAND, true));
        assertTrue(OffhandConsumer.blocksDangerTotem(true, InteractionHand.OFF_HAND, false));
        assertTrue(OffhandConsumer.blocksDangerTotem(true, InteractionHand.MAIN_HAND, false),
                "a main-hand use blocks the emergency totem swap when the offhand has no totem");
        assertFalse(OffhandConsumer.blocksDangerTotem(true, InteractionHand.MAIN_HAND, true),
                "an already-held totem lets an owned main-hand meal finish");
    }

    @Test
    void queuedUseRequiresTheSameUsableStackAndRechecksAtExecution() {
        ItemStack gapple = new ItemStack(item(Items.GOLDEN_APPLE));
        ItemStack gappleStack = new ItemStack(item(Items.GOLDEN_APPLE), 3);
        ItemStack bread = new ItemStack(item(Items.BREAD));

        assertTrue(OffhandConsumer.matchesUsableQueuedItem(gapple, gappleStack, stack -> true),
                "same item and components match regardless of stack count");
        assertFalse(OffhandConsumer.matchesUsableQueuedItem(bread, gapple, stack -> true));
        assertFalse(OffhandConsumer.matchesUsableQueuedItem(gapple, gappleStack, stack -> false),
                "a cooldown or PvpCooldowns block must invalidate the queued use");
        assertFalse(OffhandConsumer.matchesUsableQueuedItem(ItemStack.EMPTY, gapple, stack -> true));
        assertFalse(OffhandConsumer.matchesUsableQueuedItem(gapple, ItemStack.EMPTY, stack -> true));
        assertFalse(OffhandConsumer.matchesUsableQueuedItem(null, gapple, stack -> true));
    }

    @Test
    void queuedSwapRevalidatesSourceUsabilityAndUrgency() {
        assertTrue(OffhandSwapper.swapStillWanted(true, true, true, true, true));
        assertTrue(OffhandSwapper.swapStillWanted(true, true, true, false, false));
        assertFalse(OffhandSwapper.swapStillWanted(false, true, true, true, true));
        assertFalse(OffhandSwapper.swapStillWanted(true, false, true, true, true));
        assertFalse(OffhandSwapper.swapStillWanted(true, true, false, true, true),
                "an item that became unusable must not be swapped");
        assertFalse(OffhandSwapper.swapStillWanted(true, true, true, true, false));
        assertFalse(OffhandSwapper.swapStillWanted(true, true, true, false, true));
    }

    @Test
    void refillYieldsToOtherPathsLeasesAndPendingClose() throws Exception {
        assertTrue(OffhandRefillSession.canBeginSession(false, false, false, false));
        assertFalse(OffhandRefillSession.canBeginSession(true, false, false, false));
        assertFalse(OffhandRefillSession.canBeginSession(false, true, false, false));
        assertFalse(OffhandRefillSession.canBeginSession(false, false, true, false));
        assertFalse(OffhandRefillSession.canBeginSession(false, false, false, true));

        OffhandRefillSession session = new OffhandRefillSession(new Object(), null, () -> true,
                null, null, null, () -> false);
        assertFalse(session.isActive());
        Field pending = OffhandRefillSession.class.getDeclaredField("actionPending");
        pending.setAccessible(true);
        pending.setBoolean(session, true);
        assertTrue(session.isActive(), "a queued refill action keeps the inventory lease busy");
        session.reset();
        assertFalse(session.isActive());
    }
}
