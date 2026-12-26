/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.network;

import combatant.client.events.impl.WorldChangeEvent;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlinkManagerTest {
    private static ServerboundMovePlayerPacket move(double x, double y, double z) {
        return new ServerboundMovePlayerPacket.Pos(x, y, z, true, false);
    }

    private static PacketSnapshot snapshot(Object packet, TransferOrigin origin) {
        return new PacketSnapshot((net.minecraft.network.protocol.Packet<?>) packet, origin, 0L);
    }

    @Test
    void replacementConnectionAndWorldChangeDiscardBothDirectionsWithoutReplay() {
        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = new BlinkManager(replayed::add);
        Connection first = new Connection(PacketFlow.CLIENTBOUND);
        manager.trackConnection(first);
        manager.enqueueForTest(snapshot(move(1, 64, 1), TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(new ClientboundKeepAlivePacket(1), TransferOrigin.INCOMING));
        manager.trackConnection(first);
        assertEquals(2, manager.queueSizeForTest());
        manager.trackConnection(new Connection(PacketFlow.CLIENTBOUND));
        assertEquals(0, manager.queueSizeForTest());

        manager.enqueueForTest(snapshot(move(2, 64, 2), TransferOrigin.OUTGOING));
        manager.onWorldChange(new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
        assertEquals(0, manager.queueSizeForTest());
        assertTrue(replayed.isEmpty());

        manager.enqueueForTest(snapshot(move(3, 64, 3), TransferOrigin.OUTGOING));
        manager.flushWhileInactive(ClientboundStartConfigurationPacket.INSTANCE);
        assertEquals(0, manager.queueSizeForTest());
        assertTrue(replayed.isEmpty());
    }

    @Test
    void flushReplaysOnlyMatchingOriginInOrder() {
        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = new BlinkManager(replayed::add);
        var moveOuter = move(1, 64, 1);
        var keepAlive = new ServerboundKeepAlivePacket(42L);
        var moveInner = move(2, 64, 2);
        manager.enqueueForTest(snapshot(moveOuter, TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(keepAlive, TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(moveInner, TransferOrigin.INCOMING));

        manager.flush(TransferOrigin.OUTGOING);

        assertEquals(2, replayed.size());
        assertEquals(moveOuter, replayed.get(0).packet());
        assertEquals(keepAlive, replayed.get(1).packet());
        assertEquals(1, manager.queueSizeForTest());
        assertEquals(moveInner, manager.getPacketQueue().peek().packet());
    }

    @Test
    void flushMovePacketsReplaysThroughCountedMove() {
        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = new BlinkManager(replayed::add);
        var keepAlive = new ServerboundKeepAlivePacket(1L);
        var firstMove = move(1, 64, 1);
        var secondMove = move(2, 64, 2);
        manager.enqueueForTest(snapshot(keepAlive, TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(firstMove, TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(secondMove, TransferOrigin.OUTGOING));

        manager.flushMovePackets(1);

        assertEquals(2, replayed.size());
        assertEquals(keepAlive, replayed.get(0).packet());
        assertEquals(firstMove, replayed.get(1).packet());
        assertEquals(1, manager.queueSizeForTest());
        assertEquals(secondMove, manager.getPacketQueue().peek().packet());
    }

    @Test
    void flushMovePacketsZeroIsNoop() {
        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = new BlinkManager(replayed::add);
        manager.enqueueForTest(snapshot(move(1, 64, 1), TransferOrigin.OUTGOING));

        manager.flushMovePackets(0);

        assertTrue(replayed.isEmpty());
        assertEquals(1, manager.queueSizeForTest());
    }

    @Test
    void replayFailureRetainsFailingAndLaterSnapshots() {
        List<PacketSnapshot> replayed = new ArrayList<>();
        int[] count = {0};
        BlinkManager manager = new BlinkManager(snapshot -> {
            if (++count[0] == 2) {
                throw new IllegalStateException("replay failure");
            }
            replayed.add(snapshot);
        });
        manager.enqueueForTest(snapshot(move(1, 64, 1), TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(move(2, 64, 2), TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(move(3, 64, 3), TransferOrigin.OUTGOING));

        assertThrows(IllegalStateException.class, () -> manager.flush(s -> true));

        // Failing snapshot is removed before replay to prevent double replay/loops; later snapshots stay queued.
        assertEquals(1, replayed.size());
        assertEquals(1, manager.queueSizeForTest());
    }

    @Test
    void cancelOutgoingMovementDropsOutgoingMovesAndKeepsOthers() {
        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = new BlinkManager(replayed::add);
        var keepAlive = new ServerboundKeepAlivePacket(7L);
        var carried = new ServerboundSetCarriedItemPacket(3);
        var incomingMove = move(9, 64, 9);
        manager.enqueueForTest(snapshot(move(1, 64, 1), TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(keepAlive, TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(incomingMove, TransferOrigin.INCOMING));
        manager.enqueueForTest(snapshot(move(2, 64, 2), TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(carried, TransferOrigin.OUTGOING));

        manager.cancelOutgoingMovement();

        assertEquals(3, replayed.size());
        assertEquals(keepAlive, replayed.get(0).packet());
        assertEquals(incomingMove, replayed.get(1).packet());
        assertEquals(carried, replayed.get(2).packet());
        assertEquals(0, manager.queueSizeForTest());
    }

    @Test
    void discardOutgoingClearsQueuedMovementWithoutTouchingIncoming() {
        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = new BlinkManager(replayed::add);
        var incoming = snapshot(new ClientboundPingPacket(-1), TransferOrigin.INCOMING);
        manager.enqueueForTest(incoming);
        assertFalse(manager.hasQueuedOutgoingMovement());

        manager.enqueueForTest(snapshot(move(1, 64, 1), TransferOrigin.OUTGOING));
        assertTrue(manager.hasQueuedOutgoingMovement());

        manager.discardOutgoing();
        assertFalse(manager.hasQueuedOutgoingMovement());
        assertTrue(replayed.isEmpty());
        assertEquals(1, manager.queueSizeForTest());
        assertEquals(incoming, manager.getPacketQueue().peek());
    }

    @Test
    void transactionBarrierFlushesMatchingDirectionInFifoOrder() {
        assertTrue(BlinkManager.shouldAlwaysPass(new ClientboundPingPacket(-1)));
        assertTrue(BlinkManager.shouldAlwaysPass(new ServerboundPongPacket(-1)));
        assertTrue(BlinkManager.shouldAlwaysPass(new ClientboundKeepAlivePacket(1L)));
        assertTrue(BlinkManager.shouldAlwaysPass(new ServerboundKeepAlivePacket(1L)));

        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = new BlinkManager(replayed::add);
        var ping1 = new ClientboundPingPacket(-1);
        var ping2 = new ClientboundPingPacket(-2);
        var pong1 = new ServerboundPongPacket(-1);
        manager.enqueueForTest(snapshot(ping1, TransferOrigin.INCOMING));
        manager.enqueueForTest(snapshot(pong1, TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(ping2, TransferOrigin.INCOMING));

        manager.flushQueuedTransactionBarrier(new ClientboundPingPacket(-3), TransferOrigin.INCOMING);
        assertEquals(List.of(ping1, ping2), replayed.stream().map(PacketSnapshot::packet).toList());
        assertEquals(1, manager.queueSizeForTest());
        assertEquals(pong1, manager.getPacketQueue().peek().packet());
    }

    @Test
    void isAboveTimeRespectsOriginAndTimestamp() {
        BlinkManager manager = new BlinkManager(snapshot -> { });
        assertFalse(manager.isAboveTime(0L, TransferOrigin.OUTGOING));

        manager.enqueueForTest(new PacketSnapshot(
                new ClientboundKeepAlivePacket(1L), TransferOrigin.INCOMING, 0L));
        manager.enqueueForTest(new PacketSnapshot(
                move(1, 64, 1), TransferOrigin.OUTGOING, System.currentTimeMillis() + 60_000L));

        assertTrue(manager.isAboveTime(100L, TransferOrigin.INCOMING));
        assertFalse(manager.isAboveTime(100L, TransferOrigin.OUTGOING));
    }

    @Test
    void flushOutgoingMovePacketsLeavesIncomingUntouchedAndTracksCounts() {
        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = new BlinkManager(replayed::add);
        var incoming = snapshot(new ClientboundKeepAlivePacket(5L), TransferOrigin.INCOMING);
        var move1 = new ServerboundMovePlayerPacket.Rot(10.0f, 0.0f, true, false);
        var move2 = move(2, 64, 2);
        manager.enqueueForTest(incoming);
        manager.enqueueForTest(snapshot(move1, TransferOrigin.OUTGOING));
        manager.enqueueForTest(snapshot(move2, TransferOrigin.OUTGOING));

        assertTrue(manager.hasQueuedOutgoing());
        assertEquals(2, manager.queuedOutgoingMoveCount());

        manager.flushOutgoingMovePackets(1);
        assertEquals(List.of(move1), replayed.stream().map(PacketSnapshot::packet).toList());
        assertEquals(1, manager.queuedOutgoingMoveCount());
        assertTrue(manager.hasQueuedOutgoing());

        manager.flushOutgoingMovePackets(1);
        assertEquals(List.of(move1, move2), replayed.stream().map(PacketSnapshot::packet).toList());
        assertEquals(0, manager.queuedOutgoingMoveCount());
        assertFalse(manager.hasQueuedOutgoing());
        assertEquals(1, manager.queueSizeForTest());
        assertEquals(incoming, manager.getPacketQueue().peek());
    }
}
