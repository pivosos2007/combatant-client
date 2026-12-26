/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.inventory;

import combatant.client.events.impl.PacketEvent;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Full tick-order regression tests for held-slot switching: a held-slot change must never leave after this tick's
 * movement packet or after a same-window conflict (Grim Post / PacketOrderE), must not repeat a slot (BadPacketsA),
 * and a blocked switch must be queued and executed at the next tick start before any action or movement.
 */
class InventorySlotTickOrderTest {
    private static final long PAST_MOVEMENT_GAP_NANOS = 40_000_000L;

    private final InventorySwap swap = InventorySwap.INSTANCE;
    private final PacketWindow window = PacketWindow.INSTANCE;
    private FakeSlotIo io;

    @BeforeEach
    void reset() {
        window.reset();
        swap.resetForTest();
    }

    @AfterEach
    void tearDown() {
        swap.installSlotIoForTest(null);
        swap.clearScreenOpenOverrideForTest();
        swap.resetForTest();
        window.reset();
    }

    private void setupSession(int clientSlot, int serverSlot) {
        window.reset();
        swap.resetForTest();
        io = new FakeSlotIo(clientSlot);
        swap.installSlotIoForTest(io);
        swap.setScreenOpenForTest(false);
        if (serverSlot >= 0) {
            swap.onCarriedSlotSendForTest(new PacketEvent.Send(new ServerboundSetCarriedItemPacket(serverSlot)));
        }
        window.noteTickStart();
    }

    /** Simulates one tick whose movement packet was sent long enough ago for the next tick-start window. */
    private void finishMovedTick() {
        window.noteMovement(System.nanoTime() - PAST_MOVEMENT_GAP_NANOS);
        assertTrue(window.isPostMovement());
        window.noteTickEnd();
    }

    private PacketEvent.Send slotPacket(int slot) {
        return new PacketEvent.Send(new ServerboundSetCarriedItemPacket(slot));
    }

    @Test
    void postMovementSelectIsQueuedAndSentBeforeNextTickMovement() {
        setupSession(0, 0);
        finishMovedTick();

        // Module action runs after this tick's movement packet: the switch is refused but remembered.
        assertFalse(swap.selectHotbar(2));
        assertTrue(io.sent.isEmpty(), "no held-slot packet may be emitted post-movement");
        assertEquals(2, swap.pendingSelectSlotForTest(), "blocked switch must not be lost");
        assertEquals(0, swap.lastServerSelectedSlot());

        // A raw late packet from another path is cancelled by the guard too.
        PacketEvent.Send late = slotPacket(2);
        swap.guardOutgoingCarriedSlotForTest(late);
        assertTrue(late.isCancelled(), "guard must cancel a held-slot change after movement");

        // Next tick start (pre-movement): the queued switch executes before any module action or movement.
        window.noteTickStart();
        assertFalse(window.isPostMovement());
        assertTrue(window.slotChangeAllowed());
        swap.beginClientTickForTest();

        assertEquals(1, io.sent.size(), "queued switch must be sent at the next tick start");
        assertEquals(2, io.sent.getFirst().slot);
        assertFalse(io.sent.getFirst().postMovement);
        assertTrue(io.sent.getFirst().legalWindow);
        assertEquals(2, swap.lastServerSelectedSlot(), "server slot must track the switch");
        assertEquals(2, swap.lastOutgoingCarriedSlot());
        assertEquals(2, io.syncedSlot, "gameMode lastSelectedSlot must stay in sync");
        assertTrue(swap.pendingSelectSentForTest());
        assertEquals(0, swap.clientSelectedSlot(), "raw client slot stays until the caller confirms");
        assertTrue(swap.shouldUseEffectiveSelectedSlotForTest());
        assertEquals(2, swap.effectiveSelectedSlot(), "effective held slot must be the server slot");
        assertTrue(io.rejectedAttempts.isEmpty());

        // Caller confirms on its next retry: the previous client slot is still observable for restore bookkeeping.
        int previousSlot = swap.clientSelectedSlot();
        assertTrue(swap.selectHotbar(2));
        assertEquals(0, previousSlot);
        assertEquals(2, swap.clientSelectedSlot());
        assertFalse(swap.pendingSelectSentForTest());
        assertEquals(-1, swap.pendingSelectSlotForTest());
        assertEquals(1, io.sent.size(), "confirming the switch must not emit a duplicate slot packet");

        // Restore is emitted at the next legal pre-movement window, never post-movement.
        swap.restoreHotbar(previousSlot);
        assertEquals(2, io.sent.size());
        assertEquals(0, io.sent.get(1).slot);
        assertFalse(io.sent.get(1).postMovement);
        assertTrue(io.sent.get(1).legalWindow);
        assertEquals(0, swap.lastServerSelectedSlot());
        assertEquals(0, io.syncedSlot);
        swap.restoreHotbar(0);
        assertEquals(2, io.sent.size(), "restoring the already-held slot must be deduplicated");
    }

    @Test
    void queuedSwitchNeverSendsInsideThirtyMillisecondGapOrPostMovement() {
        setupSession(0, 0);
        window.noteTickStart();
        window.noteMovement(System.nanoTime());
        window.noteTickEnd();

        assertFalse(swap.selectHotbar(2));
        assertEquals(2, swap.pendingSelectSlotForTest());

        // Next tick starts immediately (catch-up tick): the 30 ms movement gap is not met, so nothing is sent.
        window.noteTickStart();
        assertFalse(window.slotChangeAllowed());
        swap.beginClientTickForTest();
        assertTrue(io.sent.isEmpty(), "slot change must wait for the movement gap (Vulcan Type R)");
        assertEquals(2, swap.pendingSelectSlotForTest());
        assertFalse(swap.pendingSelectSentForTest());

        // A second post-movement attempt still only refreshes the queued request and emits nothing.
        window.noteMovement(System.nanoTime());
        window.noteTickEnd();
        assertFalse(swap.selectHotbar(2));
        assertTrue(io.sent.isEmpty());
        assertTrue(io.rejectedAttempts.isEmpty(), "production must check the window before sending");

        // Once the movement gap elapsed, the next tick start emits exactly one pre-movement packet.
        window.noteMovement(System.nanoTime() - PAST_MOVEMENT_GAP_NANOS);
        window.noteTickEnd();
        window.noteTickStart();
        assertTrue(window.slotChangeAllowed());
        swap.beginClientTickForTest();
        assertEquals(1, io.sent.size());
        assertEquals(2, io.sent.getFirst().slot);
        assertFalse(io.sent.getFirst().postMovement);
        assertEquals(2, swap.lastServerSelectedSlot());
    }

    @Test
    void postMovementUseDoesNotRunOrSendUsePacketUntilSlotSwitchedPreMovement() {
        setupSession(0, 0);
        finishMovedTick();
        AtomicInteger ran = new AtomicInteger();

        // Post-movement with the target not yet selected: refused and queued; action never runs.
        assertFalse(swap.runHotbarUseForTest(3, () -> {
            ran.incrementAndGet();
            io.timeline.add("action");
        }, true, true));
        assertEquals(0, ran.get());
        assertTrue(io.sent.isEmpty());
        assertEquals(3, swap.pendingSelectSlotForTest());
        assertFalse(swap.itemUseAvailableForTest(), "post-movement item use must be unavailable");

        // Post-movement even when the desired slot is already the server slot: the action itself must not run.
        assertFalse(swap.runHotbarUseForTest(0, ran::incrementAndGet, true, true));
        assertEquals(0, ran.get());
        assertTrue(io.sent.isEmpty());

        // Next tick start pre-movement: the queued slot switch goes out first, before the action can retry.
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(1, io.sent.size());
        assertEquals(3, io.sent.getFirst().slot);
        assertEquals(3, swap.lastServerSelectedSlot());
        assertTrue(swap.itemUseAvailableForTest());

        // The action only runs once the server slot matches, and the silent restore is deferred to the next tick.
        assertTrue(swap.runHotbarUseForTest(3, () -> {
            ran.incrementAndGet();
            io.timeline.add("action");
        }, true, true));
        assertEquals(1, ran.get());
        assertEquals(List.of("slot:3", "action"), io.timeline);
        assertEquals(3, swap.clientSelectedSlot(),
                "silent switch keeps the visible hotbar on the used slot until the restore window");
        assertTrue(swap.isRestorePending(), "silent restore is deferred like a normal restore");
        assertFalse(swap.itemUseAvailableForTest(), "pending silent restore blocks another one-shot use");

        // Restore is sent at the next tick start before movement, and restores the server slot once.
        finishMovedTick();
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(List.of(3, 0), io.sent.stream().map(SentSlot::slot).toList());
        assertFalse(io.sent.get(1).postMovement);
        assertEquals(0, swap.lastServerSelectedSlot());
        assertEquals(0, swap.clientSelectedSlot());
        assertEquals(0, swap.effectiveSelectedSlot());
        assertTrue(swap.itemUseAvailableForTest());
        assertTrue(io.rejectedAttempts.isEmpty());
    }

    @Test
    void restoreHotbarIsDeferredToPreMovementWithoutDuplicatePacket() {
        setupSession(2, 2);
        finishMovedTick();

        swap.restoreHotbar(0);
        assertEquals(2, swap.clientSelectedSlot(),
                "visible selection stays on the synced slot until the restore packet is legal");
        assertTrue(swap.isRestorePending());
        assertTrue(io.sent.isEmpty(), "restore must not be sent post-movement");
        assertEquals(2, swap.lastServerSelectedSlot());
        assertEquals(2, swap.effectiveSelectedSlot());

        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(1, io.sent.size());
        assertEquals(0, io.sent.getFirst().slot);
        assertFalse(io.sent.getFirst().postMovement);
        assertTrue(io.sent.getFirst().legalWindow);
        assertEquals(0, swap.lastServerSelectedSlot());
        assertEquals(0, swap.clientSelectedSlot(), "visible hotbar restores with the server packet");
        assertFalse(swap.isRestorePending());
        assertFalse(swap.shouldUseEffectiveSelectedSlotForTest());
        assertEquals(0, io.syncedSlot);

        // Repeating the restore is a no-op and must not emit a duplicate consecutive slot packet.
        swap.restoreHotbar(0);
        assertEquals(1, io.sent.size());
    }

    @Test
    void confirmKeepsPreviousClientSlotForRestoreAndCommitResolvesUnconfirmedSwitch() {
        setupSession(1, 1);
        finishMovedTick();
        assertFalse(swap.selectHotbar(6));
        assertEquals(6, swap.pendingSelectSlotForTest());

        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(1, io.sent.size());
        assertEquals(6, swap.lastServerSelectedSlot());
        assertEquals(1, swap.clientSelectedSlot(), "old client slot stays visible until confirmation");
        assertEquals(6, swap.effectiveSelectedSlot());
        assertEquals(1, swap.deferredSelectOriginSlot(6));
        assertTrue(swap.shouldUseEffectiveSelectedSlotForTest());

        // Restoring after confirmation targets the original slot, not the deferred target.
        assertTrue(swap.selectHotbar(6));
        assertEquals(6, swap.clientSelectedSlot());
        assertEquals(1, swap.deferredSelectOriginSlot(6), "confirmation remembers the original slot this tick");
        swap.restoreHotbar(1);
        assertEquals(1, swap.clientSelectedSlot());
        assertEquals(1, swap.lastServerSelectedSlot());
        assertEquals(List.of(6, 1), io.sent.stream().map(SentSlot::slot).toList());
    }

    @Test
    void unconfirmedDeferredSwitchCommitsOnTheFollowingTickStartWithoutResending() {
        setupSession(0, 0);
        finishMovedTick();
        assertFalse(swap.selectHotbar(5));

        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(1, io.sent.size());
        assertEquals(5, swap.lastServerSelectedSlot());
        assertEquals(0, swap.clientSelectedSlot());
        assertTrue(swap.pendingSelectSentForTest());
        assertEquals(5, swap.effectiveSelectedSlot());

        assertEquals(0, swap.deferredSelectOriginSlot(5), "sent deferred switch exposes its original slot");
        assertEquals(-1, swap.deferredSelectOriginSlot(4));

        // No caller confirmed: on the next tick start the raw client slot follows the already-sent server slot.
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(1, io.sent.size(), "committing the switch must not resend the same slot");
        assertEquals(5, swap.clientSelectedSlot());
        assertEquals(5, swap.effectiveSelectedSlot());
        assertEquals(-1, swap.pendingSelectSlotForTest());
        assertFalse(swap.pendingSelectSentForTest());
        assertFalse(swap.shouldUseEffectiveSelectedSlotForTest());
        assertEquals(0, swap.deferredSelectOriginSlot(5),
                "commit tick still exposes the original slot for callers restoring it");

        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(1, io.sent.size());
        assertEquals(-1, swap.deferredSelectOriginSlot(5), "deferred origin expires after its commit tick");
    }

    @Test
    void queuedConsumptionWaitsForRawSlotToMatchTheServerAndRestoreToFinish() {
        setupSession(1, 1);
        Object owner = new Object();
        assertTrue(swap.queuedUseReady(owner, false, false));
        io.clientSlot = 2;
        assertFalse(swap.queuedUseReady(owner, false, false));
        io.sendCarriedItem(2);
        assertTrue(swap.queuedUseReady(owner, false, false));
        assertFalse(swap.queuedUseReady(owner, false, true));
        assertFalse(swap.queuedUseReady(owner, true, false));
        assertTrue(swap.runHotbarUseForTest(5, () -> { }, true, true));
        assertFalse(swap.queuedUseReady(owner, false, false));
        swap.beginClientTickForTest();
        assertTrue(swap.queuedUseReady(owner, false, false));
        window.noteUseItem();
        assertFalse(swap.queuedUseReady(owner, false, false));
    }

    @Test
    void vanillaCanScrollBackToLastOutgoingSlotAfterServerCorrection() {
        setupSession(3, 3);
        swap.handleIncomingPacketSyncForTest(new ClientboundSetHeldSlotPacket(5));
        assertEquals(5, io.clientSlot);
        assertEquals(5, io.syncedSlot);
        assertEquals(3, swap.lastOutgoingCarriedSlot());

        io.clientSlot = 3;
        window.noteAttack();
        assertFalse(swap.vanillaSlotSyncAllowed());
        finishMovedTick();
        window.noteTickStart();
        assertTrue(swap.vanillaSlotSyncAllowed());
        io.sendCarriedItem(3);
        assertEquals(3, swap.lastServerSelectedSlot());
        assertTrue(io.rejectedAttempts.isEmpty());
    }

    @Test
    void cancellingSentSelectionProtectsServerSlotUntilManualSlotCanSync() {
        setupSession(1, 1);
        finishMovedTick();
        assertFalse(swap.selectHotbar(6));
        window.noteTickStart();
        swap.beginClientTickForTest();
        window.noteUseItem();
        assertFalse(swap.cancelPendingSelectSlot(4));
        assertTrue(swap.cancelPendingSelectSlot(6));
        assertTrue(swap.isRestorePending());
        assertFalse(swap.itemUseAvailableForTest());
        assertEquals(6, swap.effectiveSelectedSlot());
        assertEquals(1, io.clientSlot);
        assertEquals(1, io.sent.size());

        io.clientSlot = 4;
        finishMovedTick();
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(List.of(6, 4), io.sent.stream().map(SentSlot::slot).toList());
        assertFalse(swap.isRestorePending());
        assertEquals(4, swap.effectiveSelectedSlot());
    }

    @Test
    void oneShotRetryOnDeferredCommitTickRestoresOriginalSelection() {
        setupSession(1, 1);
        finishMovedTick();
        assertFalse(swap.selectHotbar(6));
        window.noteTickStart();
        swap.beginClientTickForTest();
        finishMovedTick();
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(6, io.clientSlot);
        assertTrue(swap.runHotbarUseForTest(6, window::noteUseItem, true, true));
        assertTrue(swap.isRestorePending());
        finishMovedTick();
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(List.of(6, 1), io.sent.stream().map(SentSlot::slot).toList());
        assertEquals(1, io.clientSlot);
    }

    @Test
    void sessionResetInsideOneShotDoesNotRestoreIntoReplacementSession() {
        setupSession(1, 1);
        assertTrue(swap.runHotbarUseForTest(6, swap::resetSessionStateForTest, true, true));
        assertFalse(swap.isRestorePending());
        io.clientSlot = 4;
        swap.beginClientTickForTest();
        assertEquals(4, io.clientSlot);
        assertEquals(-1, swap.lastServerSelectedSlot());
        assertEquals(1, io.sent.size());
    }

    @Test
    void serverCorrectionDuringUseCannotBeUndoneByFinally() {
        setupSession(1, 1);
        assertTrue(swap.runHotbarUseForTest(6,
                () -> swap.handleIncomingPacketSyncForTest(new ClientboundSetHeldSlotPacket(6)), true, true));
        assertFalse(swap.isRestorePending());
        swap.beginClientTickForTest();
        assertEquals(6, io.clientSlot);
        assertEquals(6, swap.lastServerSelectedSlot());
        assertEquals(1, io.sent.size());
    }

    @Test
    void manualScrollCancelsDeferredSelectAndSyncsThatSlotPreMovement() {
        setupSession(0, 0);
        finishMovedTick();
        assertFalse(swap.selectHotbar(5));
        assertEquals(5, swap.pendingSelectSlotForTest());

        // The player scrolls by hand while the module request is waiting: the manual selection wins.
        io.clientSlot = 4;
        window.noteTickStart();
        swap.beginClientTickForTest();

        assertEquals(-1, swap.pendingSelectSlotForTest());
        assertEquals(List.of(4), io.sent.stream().map(SentSlot::slot).toList(),
                "manual scroll must be synced, never overridden by the cancelled deferred target");
        assertFalse(io.sent.getFirst().postMovement);
        assertEquals(4, swap.lastServerSelectedSlot());
        assertEquals(4, swap.clientSelectedSlot());
        assertEquals(4, swap.effectiveSelectedSlot());
        assertFalse(swap.isRestorePending());
    }

    @Test
    void packetOrderInvariantsHoldAcrossFullTickPacketOrder() {
        setupSession(0, 0);
        List<String> accepted = new ArrayList<>();

        // Tick 1: movement sent, tick-end delivered, then a late held-slot packet must be rejected (Grim Post).
        window.noteTickStart();
        window.noteMovement(System.nanoTime() - PAST_MOVEMENT_GAP_NANOS);
        window.noteTickEnd();
        PacketEvent.Send postMovement = slotPacket(2);
        swap.guardOutgoingCarriedSlotForTest(postMovement);
        assertTrue(postMovement.isCancelled());

        // Tick 2: clean pre-movement window allows one switch; any same-window action closes it (PacketOrderE).
        window.noteTickStart();
        assertTrue(window.slotChangeAllowed());
        for (Runnable conflict : List.<Runnable>of(
                window::noteAttack, window::noteEntityInteract, window::noteUseItem,
                window::noteUseItemOn, window::noteRelease, window::noteStateChange)) {
            window.reset();
            window.noteTickStart();
            window.noteMovement(System.nanoTime() - PAST_MOVEMENT_GAP_NANOS);
            window.noteTickEnd();
            window.noteTickStart();
            conflict.run();
            PacketEvent.Send blocked = slotPacket(4);
            swap.guardOutgoingCarriedSlotForTest(blocked);
            assertTrue(blocked.isCancelled(), "held-slot change must not follow a same-window conflict");
        }

        swap.resetForTest();
        swap.installSlotIoForTest(io);
        swap.setScreenOpenForTest(false);
        swap.onCarriedSlotSendForTest(new PacketEvent.Send(new ServerboundSetCarriedItemPacket(0)));
        window.reset();
        window.noteTickStart();
        window.noteMovement(System.nanoTime() - PAST_MOVEMENT_GAP_NANOS);
        window.noteTickEnd();
        window.noteTickStart();
        PacketEvent.Send first = slotPacket(2);
        swap.guardOutgoingCarriedSlotForTest(first);
        assertFalse(first.isCancelled());
        assertFalse(window.isPostMovement());
        swap.onCarriedSlotSendForTest(first);
        accepted.add("slot:" + swap.lastServerSelectedSlot());

        window.noteUseItem();
        PacketEvent.Send afterUse = slotPacket(3);
        swap.guardOutgoingCarriedSlotForTest(afterUse);
        assertTrue(afterUse.isCancelled());

        // Movement closes the action window; a switch after it stays cancelled even if the 30 ms gap already passed.
        window.noteMovement(System.nanoTime() - PAST_MOVEMENT_GAP_NANOS);
        window.noteTickEnd();
        PacketEvent.Send afterMovement = slotPacket(3);
        swap.guardOutgoingCarriedSlotForTest(afterMovement);
        assertTrue(afterMovement.isCancelled());

        // Next tick start: duplicate of the current slot is rejected (BadPacketsA), a distinct slot is allowed.
        window.noteTickStart();
        PacketEvent.Send duplicate = slotPacket(2);
        swap.guardOutgoingCarriedSlotForTest(duplicate);
        assertTrue(duplicate.isCancelled(), "duplicate carried slot must be rejected");
        PacketEvent.Send distinct = slotPacket(3);
        swap.guardOutgoingCarriedSlotForTest(distinct);
        assertFalse(distinct.isCancelled());
        swap.onCarriedSlotSendForTest(distinct);
        accepted.add("slot:" + swap.lastServerSelectedSlot());
        assertEquals(List.of("slot:2", "slot:3"), accepted);
        assertEquals(3, swap.lastServerSelectedSlot());
    }

    @Test
    void silentHotbarUseMovesVisibleSelectionAndRestoresOnNextLegalTick() {
        setupSession(1, 1);
        window.noteTickStart();
        AtomicInteger ran = new AtomicInteger();

        assertTrue(swap.runHotbarUseForTest(4, () -> {
            ran.incrementAndGet();
            io.timeline.add("action");
        }, true, true));
        assertEquals(1, ran.get());
        assertEquals(List.of("slot:4", "action"), io.timeline);
        assertEquals(4, io.clientSlot, "visible hotbar follows the silent switch");
        assertEquals(4, swap.clientSelectedSlot());
        assertEquals(4, swap.effectiveSelectedSlot());
        assertEquals(4, swap.lastServerSelectedSlot());
        assertTrue(swap.isRestorePending());
        assertFalse(swap.itemUseAvailableForTest(), "pending restore blocks a conflicting second use");

        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(List.of(4, 1), io.sent.stream().map(SentSlot::slot).toList());
        assertEquals(1, io.clientSlot, "visible hotbar restores with the server slot");
        assertEquals(1, swap.clientSelectedSlot());
        assertEquals(1, swap.effectiveSelectedSlot());
        assertFalse(swap.isRestorePending());
        assertTrue(swap.itemUseAvailableForTest());
    }

    @Test
    void silentHotbarUseWithoutRestoreKeepsVisibleSelection() {
        setupSession(1, 1);
        window.noteTickStart();
        assertTrue(swap.runHotbarUseForTest(4, () -> { }, true, false));
        assertEquals(4, io.clientSlot);
        assertEquals(4, swap.lastServerSelectedSlot());
        assertFalse(swap.isRestorePending());

        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(List.of(4), io.sent.stream().map(SentSlot::slot).toList());
        assertEquals(4, swap.effectiveSelectedSlot());
        assertTrue(swap.itemUseAvailableForTest());
        assertTrue(io.rejectedAttempts.isEmpty());
    }

    @Test
    void restoreHotbarSendsAndRestoresVisiblyWhenWindowAllows() {
        setupSession(2, 2);
        window.noteTickStart();
        swap.restoreHotbar(0);
        assertEquals(0, swap.clientSelectedSlot());
        assertEquals(0, swap.lastServerSelectedSlot());
        assertFalse(swap.isRestorePending());
        assertEquals(List.of(0), io.sent.stream().map(SentSlot::slot).toList());
        assertFalse(io.sent.getFirst().postMovement);
        assertTrue(io.sent.getFirst().legalWindow);
    }

    @Test
    void fireworkPrepUseAndRestoreShowsSwitchThenRestoresVisibly() {
        setupSession(1, 1);
        window.noteTickStart();
        assertTrue(swap.selectHotbar(4), "prep selects the firework slot visibly");
        assertEquals(4, io.clientSlot);
        assertEquals(4, swap.lastServerSelectedSlot());

        // The use packet closes this tick's action window; the restore is deferred but stays visible.
        window.noteUseItem();
        assertTrue(swap.runHotbarUseForTest(4, () -> { }, true, true));
        assertEquals(4, io.clientSlot);
        swap.restoreHotbar(1);
        assertEquals(4, io.clientSlot, "hotbar keeps showing the used firework slot until restore is legal");
        assertTrue(swap.isRestorePending());
        assertEquals(4, swap.lastServerSelectedSlot());
        assertEquals(List.of(4), io.sent.stream().map(SentSlot::slot).toList());

        finishMovedTick();
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(List.of(4, 1), io.sent.stream().map(SentSlot::slot).toList());
        assertEquals(1, io.clientSlot);
        assertEquals(1, swap.lastServerSelectedSlot());
        assertEquals(1, swap.effectiveSelectedSlot());
        assertFalse(swap.isRestorePending());
        assertTrue(io.rejectedAttempts.isEmpty());
    }

    @Test
    void manualScrollDuringDeferredRestoreWinsAndIsNotSnappedBack() {
        setupSession(2, 2);
        finishMovedTick();
        swap.restoreHotbar(0);
        assertTrue(swap.isRestorePending());
        assertEquals(2, swap.clientSelectedSlot());

        io.clientSlot = 4;
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(List.of(4), io.sent.stream().map(SentSlot::slot).toList(),
                "manual scroll during restore syncs that slot");
        assertEquals(4, io.clientSlot);
        assertEquals(4, swap.lastServerSelectedSlot());
        assertEquals(4, swap.effectiveSelectedSlot());
        assertFalse(swap.isRestorePending());
    }

    @Test
    void deferredSelectAlreadyAtRequestedSlotStillSyncsServer() {
        setupSession(0, 0);
        finishMovedTick();
        assertFalse(swap.selectHotbar(2));
        assertEquals(2, swap.pendingSelectSlotForTest());

        io.clientSlot = 2;
        window.noteTickStart();
        swap.beginClientTickForTest();
        assertEquals(List.of(2), io.sent.stream().map(SentSlot::slot).toList(),
                "raw slot already at the target must still tell the server");
        assertEquals(2, io.clientSlot);
        assertEquals(2, swap.lastServerSelectedSlot());
        assertEquals(2, swap.effectiveSelectedSlot());
        assertFalse(swap.isRestorePending());
        assertEquals(-1, swap.pendingSelectSlotForTest());
    }

    private record SentSlot(int slot, boolean postMovement, boolean legalWindow) {
    }

    /** Routes production slot sends through the real guard and send tracker, recording packet order. */
    private final class FakeSlotIo implements InventorySwap.SlotIo {
        private final List<SentSlot> sent = new ArrayList<>();
        private final List<String> timeline = new ArrayList<>();
        private final List<Integer> rejectedAttempts = new ArrayList<>();
        private int clientSlot;
        private int syncedSlot = -1;
        private boolean available = true;

        private FakeSlotIo(int clientSlot) {
            this.clientSlot = clientSlot;
        }

        @Override
        public boolean available() {
            return available;
        }

        @Override
        public int clientSlot() {
            return clientSlot;
        }

        @Override
        public void setClientSlot(int slot) {
            clientSlot = slot;
        }

        @Override
        public void sendCarriedItem(int slot) {
            boolean postMovement = window.isPostMovement();
            PacketEvent.Send event = slotPacket(slot);
            swap.guardOutgoingCarriedSlotForTest(event);
            if (event.isCancelled()) {
                rejectedAttempts.add(slot);
                return;
            }
            assertFalse(postMovement, "post-movement held-slot packet escaped the guard: " + slot);
            sent.add(new SentSlot(slot, postMovement, window.slotChangeAllowed()));
            timeline.add("slot:" + slot);
            swap.onCarriedSlotSendForTest(event);
        }

        @Override
        public void syncGameModeSlot(int slot) {
            syncedSlot = slot;
        }
    }
}
