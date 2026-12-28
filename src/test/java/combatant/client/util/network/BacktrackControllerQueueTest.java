/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.network;

import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BacktrackControllerQueueTest {
    @Test
    void queuedIncomingDetectionMatchesSnapshotOrigins() {
        BacktrackController controller = BacktrackController.INSTANCE;
        PacketSnapshot outgoing = new PacketSnapshot(
                new ServerboundKeepAlivePacket(1L), TransferOrigin.OUTGOING, 0L);
        PacketSnapshot incoming = new PacketSnapshot(
                new ClientboundSetHealthPacket(20.0f, 20, 5.0f), TransferOrigin.INCOMING, 0L);
        controller.setEnabled(false);
        try {
            controller.setEnabled(true);
            assertFalse(controller.isLagging());
            BlinkManager.INSTANCE.enqueueForTesting(outgoing);
            assertFalse(controller.isLagging(), "Outgoing packets must not count as queued incoming packets");
            BlinkManager.INSTANCE.enqueueForTesting(incoming);
            assertTrue(controller.isLagging(), "Incoming packets must count as queued incoming packets");
            BlinkManager.INSTANCE.getPacketQueue().remove(incoming);
            assertFalse(controller.isLagging(), "Removing the queued incoming packet must clear lagging state");
            assertTrue(BlinkManager.INSTANCE.getPacketQueue().contains(outgoing));
        } finally {
            BlinkManager.INSTANCE.getPacketQueue().remove(outgoing);
            BlinkManager.INSTANCE.getPacketQueue().remove(incoming);
            controller.setEnabled(false);
        }
    }
}
