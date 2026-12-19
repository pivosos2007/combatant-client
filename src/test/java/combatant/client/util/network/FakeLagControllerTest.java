/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.network;

import combatant.client.events.impl.BlinkPacketEvent;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FakeLagControllerTest {
    @Test
    void safetyPacketClassification() {
        assertFalse(FakeLagController.shouldPassOnSafetyPacket(null, 1));
        assertTrue(FakeLagController.shouldPassOnSafetyPacket(new ClientboundSetHealthPacket(20.0f, 20, 5.0f), 1));
        assertTrue(FakeLagController.shouldPassOnSafetyPacket(
                new ClientboundSetEntityMotionPacket(7, new Vec3(1, 0, 0)), 7));
        assertFalse(FakeLagController.shouldPassOnSafetyPacket(
                new ClientboundSetEntityMotionPacket(7, new Vec3(1, 0, 0)), 8));
        assertFalse(FakeLagController.shouldPassOnSafetyPacket(
                new ClientboundSetEntityMotionPacket(7, Vec3.ZERO), 7));
        assertFalse(FakeLagController.shouldPassOnSafetyPacket(new ServerboundKeepAlivePacket(1L), 7));
    }

    @Test
    void safetyPacketSetsRecoilAndFlushesOutgoing() {
        FakeLagController controller = new FakeLagController();
        BlinkManager blink = new BlinkManager(snapshot -> { });
        blink.enqueueForTest(new PacketSnapshot(new ServerboundKeepAlivePacket(1L), TransferOrigin.OUTGOING, 0L));

        assertTrue(controller.handleIncomingSafetyPacket(
                new ClientboundSetHealthPacket(20.0f, 20, 5.0f), 1, blink, 1000L));
        assertEquals(1250L, controller.recoilUntilMsForTest());
        assertEquals(0, blink.queueSizeForTest());

        assertFalse(controller.handleIncomingSafetyPacket(new ServerboundKeepAlivePacket(2L), 1, blink, 2000L));
        assertEquals(1250L, controller.recoilUntilMsForTest());
    }

    @Test
    void randomDelayHonorsSwappedBounds() {
        FakeLagController.Config swapped = new FakeLagController.Config(
                2.0, 5.0, 100, 50, 250, FakeLagController.Mode.CONSTANT, EnumSet.noneOf(FakeLagController.FlushOn.class));
        for (int i = 0; i < 20; i++) {
            long delay = FakeLagController.randomDelay(swapped);
            assertTrue(delay >= 50L && delay <= 100L, "delay out of swapped bounds: " + delay);
        }
        FakeLagController.Config zero = new FakeLagController.Config(
                2.0, 5.0, 0, 0, 250, FakeLagController.Mode.CONSTANT, EnumSet.noneOf(FakeLagController.FlushOn.class));
        assertEquals(0L, FakeLagController.randomDelay(zero));
    }

    @Test
    void disabledControllerDoesNotFlushBlinkOnIncomingSafetyPackets() {
        FakeLagController controller = new FakeLagController();
        controller.setEnabled(false);
        BlinkManager.INSTANCE.enqueueForTest(new PacketSnapshot(new ServerboundKeepAlivePacket(99L), TransferOrigin.OUTGOING, 0L));
        int before = BlinkManager.INSTANCE.queueSizeForTest();
        try {
            controller.onBlinkPacket(new BlinkPacketEvent(
                    new ClientboundSetHealthPacket(20.0f, 20, 5.0f), TransferOrigin.INCOMING));
            assertEquals(before, BlinkManager.INSTANCE.queueSizeForTest(),
                    "Disabled FakeLagController must not flush BlinkManager's outgoing queue");
        } finally {
            BlinkManager.INSTANCE.flush(TransferOrigin.OUTGOING);
        }
    }

    @Test
    void orderingSensitiveOutgoingPacketsAreDetectedForRecoilFlush() {
        assertTrue(FakeLagController.isOrderingSensitiveOutgoingPacket(new ServerboundContainerClosePacket(0)));
        assertTrue(FakeLagController.isOrderingSensitiveOutgoingPacket(new ServerboundSetCarriedItemPacket(1)));
        assertFalse(FakeLagController.isOrderingSensitiveOutgoingPacket(new ServerboundKeepAlivePacket(1L)));
    }
}
