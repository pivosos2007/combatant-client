/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.network;

import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

        assertEquals(1, replayed.size());
        assertEquals(2, manager.queueSizeForTest());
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
}
