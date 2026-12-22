/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.inventory;

import combatant.client.events.impl.PacketEvent;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventorySwapRevampTest {
    private final InventorySwap swap = InventorySwap.INSTANCE;
    private final PacketWindow window = PacketWindow.INSTANCE;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void reset() {
        window.reset();
        window.noteTickStart();
        swap.resetForTest();
    }

    @Test
    void serverCorrectionAllowsReselectingThePreviousSlot() {
        // First outgoing packet to slot 3 is allowed.
        PacketEvent.Send first = new PacketEvent.Send(new ServerboundSetCarriedItemPacket(3));
        swap.guardOutgoingCarriedSlotForTest(first);
        assertFalse(first.isCancelled());
        swap.onCarriedSlotSendForTest(first);
        assertEquals(3, swap.lastServerSelectedSlot());
        assertEquals(3, swap.lastOutgoingCarriedSlot());

        // Immediate duplicate to slot 3 is blocked (Grim BadPacketsA / Vulcan BadPacketsG).
        PacketEvent.Send duplicate = new PacketEvent.Send(new ServerboundSetCarriedItemPacket(3));
        swap.guardOutgoingCarriedSlotForTest(duplicate);
        assertTrue(duplicate.isCancelled());

        // Server sends ClientboundSetHeldSlotPacket(5), shifting server slot while lastOutgoing stays 3.
        swap.handleIncomingPacketSyncForTest(new ClientboundSetHeldSlotPacket(5));
        assertEquals(5, swap.lastServerSelectedSlot());
        assertEquals(3, swap.lastOutgoingCarriedSlot());

        PacketEvent.Send redundant = new PacketEvent.Send(new ServerboundSetCarriedItemPacket(5));
        swap.guardOutgoingCarriedSlotForTest(redundant);
        assertTrue(redundant.isCancelled());
        PacketEvent.Send afterCorrection = new PacketEvent.Send(new ServerboundSetCarriedItemPacket(3));
        swap.guardOutgoingCarriedSlotForTest(afterCorrection);
        assertFalse(afterCorrection.isCancelled());
        swap.onCarriedSlotSendForTest(afterCorrection);
        assertEquals(3, swap.lastServerSelectedSlot());
        assertFalse(swap.isRestorePending());

        // Switching to a distinct slot (4) is allowed.
        PacketEvent.Send distinct = new PacketEvent.Send(new ServerboundSetCarriedItemPacket(4));
        swap.guardOutgoingCarriedSlotForTest(distinct);
        assertFalse(distinct.isCancelled());
    }

    @Test
    void singleClickFailsClosedWhenSentWindowClicksDoesNotAdvanceOrCarriedNonEmpty() {
        TestMenu menu = new TestMenu(0, 9);

        // Fails when click does not advance sentWindowClicks (e.g. cancelled/buffered).
        assertFalse(swap.verifySingleClickForTest(menu, true, () -> { }));

        // Succeeds when sentWindowClicks advances by 1 and carried remains empty.
        assertTrue(swap.verifySingleClickForTest(menu, true, () -> swap.noteInternalClickSentForTest(0, false)));

        // Fails closed when cursor already holds a carried item.
        menu.setCarried(new ItemStack(Holder.direct(Items.ENDER_PEARL, DataComponentMap.EMPTY)));
        assertFalse(swap.verifySingleClickForTest(menu, true, () -> swap.noteInternalClickSentForTest(0, false)));

        // Fails when a click leaves an item on the cursor (ghost carried state).
        menu.setCarried(ItemStack.EMPTY);
        assertFalse(swap.verifySingleClickForTest(menu, true, () -> {
            swap.noteInternalClickSentForTest(0, false);
            menu.setCarried(new ItemStack(Holder.direct(Items.DIAMOND_CHESTPLATE, DataComponentMap.EMPTY)));
        }));
    }

    @Test
    void pickupSwapPartialFailureTriggersCarriedItemRecoveryAndReturnsFalse() {
        TestMenu menu = new TestMenu(0, 9);
        AtomicInteger recoverySlot = new AtomicInteger(-1);

        // Click 1 succeeds and picks up an item onto cursor; Click 2 is blocked/dropped.
        boolean result = swap.verifyPickupSwapWithRecoveryForTest(
                menu, 1, 2,
                () -> {
                    swap.noteInternalClickSentForTest(0, false);
                    menu.setCarried(new ItemStack(Holder.direct(Items.DIAMOND_HELMET, DataComponentMap.EMPTY)));
                },
                () -> { /* click 2 dropped — sentWindowClicks does not advance */ },
                () -> swap.noteInternalClickSentForTest(0, false),
                slot -> {
                    recoverySlot.set(slot);
                    menu.setCarried(ItemStack.EMPTY);
                }
        );

        assertFalse(result);
        assertEquals(1, recoverySlot.get());
        assertTrue(menu.getCarried().isEmpty());
    }

    @Test
    void swapScreenSlotsPrefersOneClickSwapForHotbarAndOffhandEndpoints() {
        // Hotbar endpoints (0..8) and offhand (40) use 1-click SWAP, never 3-click pickupSwap.
        assertTrue(InventorySwap.prefersClickSwapForEndpoints(0, 12));
        assertTrue(InventorySwap.prefersClickSwapForEndpoints(15, 8));
        assertTrue(InventorySwap.prefersClickSwapForEndpoints(40, 20));
        assertTrue(InventorySwap.prefersClickSwapForEndpoints(20, 40));
        // Main inventory to main inventory (neither hotbar nor offhand) falls back to pickupSwap.
        assertFalse(InventorySwap.prefersClickSwapForEndpoints(12, 24));
    }

    @Test
    void manualEditInvalidatesQueuedClickEvenWhenPlayerMenuIdIsUnchanged() {
        AtomicInteger cancelled = new AtomicInteger();
        AtomicInteger ran = new AtomicInteger();
        long revision = swap.manualInputRevision();
        swap.enqueueForTest(new Object(), InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, ran::incrementAndGet, cancelled::incrementAndGet);
        swap.enqueueForTest(new Object(), InventoryActionKind.INVENTORY_CLICK, 7,
                () -> true, ran::incrementAndGet, cancelled::incrementAndGet);

        swap.onManualContainerInput(0);
        assertEquals(revision + 1, swap.manualInputRevision());
        assertEquals(1, cancelled.get());
        assertTrue(swap.tickSingleQueuedForTest(7, false, true));
        assertEquals(1, ran.get());
        assertFalse(swap.tickSingleQueuedForTest(0, false, true));
    }

    @Test
    void queuedInventoryClickCancelsOnContainerMismatchDeadOrOwnerCancel() {
        Object ownerA = new Object();
        Object ownerB = new Object();
        AtomicBoolean ran = new AtomicBoolean(false);
        AtomicBoolean cancelled = new AtomicBoolean(false);

        // Enqueue for containerId=7, tick when containerId=0 -> must cancel without executing.
        swap.enqueueForTest(ownerA, InventoryActionKind.INVENTORY_CLICK, 7,
                () -> true, () -> ran.set(true), () -> cancelled.set(true));
        assertFalse(swap.tickSingleQueuedForTest(0, false, true));
        assertFalse(ran.get());
        assertTrue(cancelled.get());
        assertFalse(swap.hasPendingActions());

        // Enqueue and cancel by owner -> only ownerA is cancelled.
        AtomicBoolean cancelledA = new AtomicBoolean(false);
        AtomicBoolean ranB = new AtomicBoolean(false);
        swap.enqueueForTest(ownerA, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> ran.set(true), () -> cancelledA.set(true));
        swap.enqueueForTest(ownerB, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> ranB.set(true), () -> { });
        swap.cancelQueuedInventoryActions(ownerA);
        assertTrue(cancelledA.get());
        assertTrue(swap.tickSingleQueuedForTest(0, false, true));
        assertTrue(ranB.get());

        // Dead/dying player clears queue and cancels pending actions.
        AtomicBoolean cancelledOnDeath = new AtomicBoolean(false);
        swap.enqueueForTest(ownerB, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> { }, () -> cancelledOnDeath.set(true));
        assertFalse(swap.tickSingleQueuedForTest(0, true, true));
        assertTrue(cancelledOnDeath.get());
        assertFalse(swap.hasPendingActions());
    }

    @Test
    void authoritativeContainerAndStateIdTrackingAndSyntheticCloseHygiene() {
        // Open container 4, update stateId, then close it.
        swap.handleIncomingPacketSyncForTest(new ClientboundOpenScreenPacket(4, MenuType.GENERIC_9x3, Component.empty()));
        assertEquals(4, swap.trackedContainerId());
        assertFalse(swap.isSyntheticInventoryOpen());

        swap.handleIncomingPacketSyncForTest(new ClientboundContainerSetContentPacket(4, 19, List.of(), ItemStack.EMPTY));
        assertEquals(19, swap.lastContainerStateId());

        swap.handleIncomingPacketSyncForTest(new ClientboundContainerSetSlotPacket(4, 23, 0, ItemStack.EMPTY));
        assertEquals(23, swap.lastContainerStateId());

        swap.handleIncomingPacketSyncForTest(new ClientboundContainerClosePacket(4));
        assertEquals(0, swap.trackedContainerId());

        // Synthetic inventory click on containerId=0 with no open screen arms syntheticInventoryOpen.
        swap.noteInternalClickSentForTest(0, false);
        assertTrue(swap.isSyntheticInventoryOpen());

        List<ServerboundContainerClosePacket> closes = new ArrayList<>();
        // XCarry enabled suppresses the synthetic close packet.
        assertFalse(swap.maybeCloseSyntheticInventoryForTest(false, true, true, closes::add));
        assertTrue(closes.isEmpty());
        assertTrue(swap.isSyntheticInventoryOpen());

        // When queue is drained, screen is null, XCarry off, and clickAllowed -> emits ServerboundContainerClosePacket(0).
        assertTrue(swap.maybeCloseSyntheticInventoryForTest(false, false, true, closes::add));
        assertEquals(1, closes.size());
        assertEquals(0, closes.getFirst().getContainerId());
        assertFalse(swap.isSyntheticInventoryOpen());
    }

    @Test
    void oneShotAndExecuteAfterSwapNeverRunActionWhenPreconditionsFail() {
        AtomicBoolean actionRan = new AtomicBoolean(false);
        // Without a live player/connection, both APIs fail closed without running the action.
        assertFalse(swap.withOneShotHotbar(this, 2, InventoryActionKind.USE_ITEM, true, true,
                () -> actionRan.set(true)));
        assertFalse(swap.executeAfterInventorySwap(this, 12, 2, true, true,
                stack -> true, () -> actionRan.set(true)));
        assertFalse(actionRan.get());
    }

    @Test
    void queueSessionRequiresSamePlayerLevelAndUuidIdentity() {
        UUID uuid = UUID.randomUUID();
        Object player = new Object();
        Object level = new Object();
        assertTrue(InventorySwap.sessionMatches(uuid, player, level, uuid, player, level));
        assertFalse(InventorySwap.sessionMatches(null, player, level, uuid, player, level));
        assertFalse(InventorySwap.sessionMatches(uuid, new Object(), level, uuid, player, level));
        assertFalse(InventorySwap.sessionMatches(uuid, player, new Object(), uuid, player, level));
        assertFalse(InventorySwap.sessionMatches(uuid, player, level, UUID.randomUUID(), player, level));
    }

    @Test
    void missingItemInvalidatesDeferredActionBeforeItRuns() {
        Object owner = new Object();
        AtomicBoolean itemPresent = new AtomicBoolean(true);
        AtomicBoolean ran = new AtomicBoolean(false);
        AtomicBoolean cancelled = new AtomicBoolean(false);

        swap.enqueueForTest(owner, InventoryActionKind.INVENTORY_CLICK, 0,
                itemPresent::get, () -> ran.set(true), () -> cancelled.set(true));
        itemPresent.set(false);
        assertFalse(swap.tickSingleQueuedForTest(0, false, true));
        assertFalse(ran.get());
        assertTrue(cancelled.get());
        assertFalse(swap.hasPendingActions());
    }

    @Test
    void sessionResetCancelsQueuedActionsExactlyOnce() {
        Object owner = new Object();
        AtomicBoolean ran = new AtomicBoolean(false);
        AtomicInteger cancellations = new AtomicInteger();
        swap.enqueueForTest(owner, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> ran.set(true), cancellations::incrementAndGet);
        swap.resetSessionStateForTest();
        assertFalse(swap.hasPendingActions());
        assertFalse(ran.get());
        assertEquals(1, cancellations.get());
        swap.resetSessionStateForTest();
        assertEquals(1, cancellations.get());
    }

    @Test
    void kindScopedCancellationLeavesOtherActionsQueued() {
        Object owner = new Object();
        AtomicBoolean useRan = new AtomicBoolean(false);
        AtomicBoolean clickRan = new AtomicBoolean(false);
        swap.enqueueForTest(owner, InventoryActionKind.USE_ITEM, -1,
                () -> true, () -> useRan.set(true), () -> { });
        swap.enqueueForTest(owner, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> clickRan.set(true), () -> { });

        swap.cancelQueuedInventoryActions(owner, InventoryActionKind.USE_ITEM);
        assertFalse(useRan.get());
        assertTrue(swap.tickSingleQueuedForTest(0, false, true));
        assertTrue(clickRan.get());
        assertFalse(swap.hasPendingActions());
    }

    private static final class TestMenu extends AbstractContainerMenu {
        TestMenu(int containerId, int slotCount) {
            super(null, containerId);
            SimpleContainer container = new SimpleContainer(slotCount);
            for (int i = 0; i < slotCount; i++) {
                addSlot(new Slot(container, i, 0, 0, Slot.Section.CONTAINER));
            }
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }
}
