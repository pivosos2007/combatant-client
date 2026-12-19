/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.aiming;

import combatant.client.events.impl.PacketEvent;
import combatant.client.util.aiming.data.Rotation;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

final class RotationManagerUseItemSyncTest {

    @AfterEach
    void cleanUp() {
        RotationManager.INSTANCE.clear();
    }

    @Test
    void resolvePacketYawUnwrapsAcrossBoundaryAndPitchClamps() throws Exception {
        RotationManager manager = RotationManager.INSTANCE;
        manager.clear();

        // Simulate actualServerRotation at +190 deg via outgoing move packet
        manager.onPacketSend(new PacketEvent.Send(new ServerboundMovePlayerPacket.Rot(190.0f, 10.0f, true, false)));
        // Current target rotation is -160 deg (which is +200 deg unwrapped relative to 190 deg)
        Field currentRotationField = RotationManager.class.getDeclaredField("currentRotation");
        currentRotationField.setAccessible(true);
        currentRotationField.set(manager, new Rotation(-160.0f, 95.0f, false));

        float resolvedYaw = manager.resolvePacketYaw(0.0f);
        float resolvedPitch = manager.resolvePacketPitch();

        assertEquals(200.0f, resolvedYaw, 1e-4f);
        assertEquals(90.0f, resolvedPitch, 1e-4f);
    }

    @Test
    void useItemRotationLockLifecycleTracksPlayerAndTickAndClearsCleanly() {
        RotationManager manager = RotationManager.INSTANCE;
        Object playerA = new Object();

        manager.recordUseItemRotationLock(playerA, 42, 200.0f, 30.0f);
        assertEquals(200.0f, manager.useItemLockYaw(), 1e-4f);
        assertEquals(30.0f, manager.useItemLockPitch(), 1e-4f);

        manager.clearUseItemRotationLock();
        assertFalse(manager.hasUseItemRotationLock(null));

        manager.recordUseItemRotationLock(playerA, 43, 210.0f, 25.0f);
        manager.clear();
        assertFalse(manager.hasUseItemRotationLock(null));
    }
}
