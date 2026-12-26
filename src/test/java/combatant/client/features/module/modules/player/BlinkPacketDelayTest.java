/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.anticheat.HeadlessSession;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.network.PacketSnapshot;
import combatant.client.util.network.TransferOrigin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BlinkPacketDelayTest {
    @Test
    void orderingSensitiveTransactionsAreNeverQueuedBehindMovement() {
        assertTrue(Blink.shouldQueueOutgoing(Blink.PacketMode.ALL_OUTGOING, null));
        assertTrue(Blink.shouldQueueOutgoing(Blink.PacketMode.ALL_OUTGOING,
                new ServerboundMovePlayerPacket.Pos(1.0, 64.0, 1.0, true, false)));
        assertTrue(Blink.shouldQueueOutgoing(Blink.PacketMode.ALL_OUTGOING,
                ServerboundClientTickEndPacket.INSTANCE));
        assertTrue(Blink.shouldQueueOutgoing(Blink.PacketMode.ALL_OUTGOING, new ServerboundAttackPacket(2)));
        assertFalse(Blink.shouldQueueOutgoing(Blink.PacketMode.ALL_OUTGOING, new ServerboundContainerClosePacket(0)));
        assertFalse(Blink.shouldQueueOutgoing(Blink.PacketMode.ALL_OUTGOING, new ServerboundSetCarriedItemPacket(3)));
        assertFalse(Blink.shouldQueueOutgoing(Blink.PacketMode.ALL_OUTGOING,
                HeadlessSession.playerCommand(1, ServerboundPlayerCommandPacket.Action.START_SPRINTING)));
        assertFalse(Blink.shouldQueueOutgoing(Blink.PacketMode.MOVEMENT_ONLY,
                new ServerboundContainerClosePacket(0)));
        assertTrue(Blink.shouldQueueOutgoing(Blink.PacketMode.MOVEMENT_ONLY,
                new ServerboundMovePlayerPacket.Pos(1.0, 64.0, 1.0, true, false)));
    }

    @Test
    void allServerCorrectionPacketsShutdownHeldMovement() {
        assertTrue(BlinkManager.isCorrection(new ClientboundPlayerPositionPacket(3,
                new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, 0.0f, 0.0f), Set.of())));
        assertTrue(BlinkManager.isCorrection(new ClientboundPlayerRotationPacket(90.0f, false, 10.0f, false)));
        assertTrue(BlinkManager.isCorrection(new ClientboundMoveVehiclePacket(
                PositionAndRotation.of(Vec3.ZERO, 0.0f, 0.0f))));
        assertFalse(BlinkManager.isCorrection(new ClientboundKeepAlivePacket(1L)));
    }

    @Test
    void transactionClassificationAndQueuedPacketQueryTrackOutgoingOrigin() {
        assertTrue(BlinkManager.isOrderingSensitiveOutgoingPacket(new ServerboundContainerClosePacket(0)));
        assertTrue(BlinkManager.isOrderingSensitiveOutgoingPacket(new ServerboundSetCarriedItemPacket(1)));
        assertTrue(BlinkManager.isOrderingSensitiveOutgoingPacket(
                HeadlessSession.playerCommand(1, ServerboundPlayerCommandPacket.Action.OPEN_INVENTORY)));
        assertFalse(BlinkManager.isOrderingSensitiveOutgoingPacket(
                new ServerboundMovePlayerPacket.Pos(1.0, 64.0, 1.0, true, false)));
        assertFalse(BlinkManager.isOrderingSensitiveOutgoingPacket(new ServerboundKeepAlivePacket(1L)));

        List<PacketSnapshot> replayed = new ArrayList<>();
        BlinkManager manager = BlinkManager.createForTesting(replayed::add);
        assertFalse(manager.hasQueuedOutgoingPacket(ServerboundPlayerActionPacket.class));
        manager.enqueueForTesting(new PacketSnapshot(
                new ServerboundMovePlayerPacket.Pos(1.0, 64.0, 1.0, true, false),
                TransferOrigin.OUTGOING, System.currentTimeMillis()));
        manager.enqueueForTesting(new PacketSnapshot(
                new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                        BlockPos.ZERO, Direction.UP),
                TransferOrigin.INCOMING, System.currentTimeMillis()));
        assertFalse(manager.hasQueuedOutgoingPacket(ServerboundPlayerActionPacket.class),
                "Incoming packets must not satisfy an outgoing queue query");
        manager.enqueueForTesting(new PacketSnapshot(
                new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                        BlockPos.ZERO, Direction.UP),
                TransferOrigin.OUTGOING, System.currentTimeMillis()));
        assertTrue(manager.hasQueuedOutgoingPacket(ServerboundPlayerActionPacket.class));
        manager.flush(TransferOrigin.OUTGOING);
        assertFalse(manager.hasQueuedOutgoingPacket(ServerboundPlayerActionPacket.class));
        assertEquals(2, replayed.size());
        assertEquals(1, manager.getPacketQueue().size());
    }
}
