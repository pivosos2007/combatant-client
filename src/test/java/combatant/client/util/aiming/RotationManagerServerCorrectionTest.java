/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.aiming;

import combatant.client.events.impl.PacketEvent;
import combatant.client.util.aiming.data.Rotation;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class RotationManagerServerCorrectionTest {

    @AfterEach
    void cleanUp() {
        RotationManager.INSTANCE.clear();
    }

    @Test
    void forcedRotationPacketUpdatesServerRotationAndRelativeFlagsUseCurrentServerView() {
        RotationManager manager = RotationManager.INSTANCE;
        manager.onPacketReceive(new PacketEvent.Receive(
                new ClientboundPlayerRotationPacket(45.0f, false, 20.0f, false)));
        assertRotation(45.0f, 20.0f, manager.getServerRotation());

        manager.onPacketReceive(new PacketEvent.Receive(
                new ClientboundPlayerRotationPacket(-15.0f, true, 5.0f, true)));
        assertRotation(30.0f, 25.0f, manager.getServerRotation());
    }

    @Test
    void positionCorrectionResolvesRelativeRotationsLikeVanilla() {
        RotationManager manager = RotationManager.INSTANCE;
        manager.onPacketReceive(new PacketEvent.Receive(new ClientboundPlayerPositionPacket(1,
                new PositionMoveRotation(new Vec3(1.0, 64.0, 2.0), Vec3.ZERO, 190.0f, 10.0f), Set.of())));
        assertRotation(190.0f, 10.0f, manager.getServerRotation());

        manager.onPacketReceive(new PacketEvent.Receive(new ClientboundPlayerPositionPacket(2,
                new PositionMoveRotation(new Vec3(1.0, 64.0, 2.0), Vec3.ZERO, -10.0f, 5.0f),
                Set.of(Relative.Y_ROT, Relative.X_ROT))));
        assertRotation(180.0f, 15.0f, manager.getServerRotation());
    }

    @Test
    void outgoingMoveStillTracksServerRotationAfterCorrections() {
        RotationManager manager = RotationManager.INSTANCE;
        manager.onPacketReceive(new PacketEvent.Receive(
                new ClientboundPlayerRotationPacket(90.0f, false, 0.0f, false)));
        manager.onPacketSend(new PacketEvent.Send(
                new ServerboundMovePlayerPacket.Rot(-179.0f, 12.0f, true, false)));
        assertRotation(-179.0f, 12.0f, manager.getServerRotation());
    }

    @Test
    void invalidOrMissingCorrectionPacketsLeaveServerRotationUntouched() {
        RotationManager manager = RotationManager.INSTANCE;
        manager.onPacketReceive(new PacketEvent.Receive(
                new ClientboundPlayerRotationPacket(30.0f, false, 10.0f, false)));
        manager.onPacketReceive(new PacketEvent.Receive(
                new ClientboundPlayerRotationPacket(Float.NaN, false, 0.0f, false)));
        assertRotation(30.0f, 10.0f, manager.getServerRotation());
        manager.onPacketReceive(new PacketEvent.Receive(
                new ClientboundPlayerRotationPacket(Float.POSITIVE_INFINITY, false, 0.0f, false)));
        assertRotation(30.0f, 10.0f, manager.getServerRotation());
        manager.onPacketReceive(null);
        assertRotation(30.0f, 10.0f, manager.getServerRotation());
    }

    private static void assertRotation(float expectedYaw, float expectedPitch, Rotation actual) {
        assertNotNull(actual);
        assertEquals(expectedYaw, actual.yaw(), 1.0e-4f);
        assertEquals(expectedPitch, actual.pitch(), 1.0e-4f);
    }
}
