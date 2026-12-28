/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NoFallTrajectoryTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void tearDown() {
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void onlySentPositionsAdvanceHistoryAndCorrectionsDiscardTheOldFall() throws Exception {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("NoFallTrajectoryTest");
        NoFall module = new NoFall();
        try {
            var sent = NoFall.class.getDeclaredMethod("onPacketSendPost", PacketEvent.SendPost.class);
            var received = NoFall.class.getDeclaredMethod("onPacketReceivePost", PacketEvent.ReceivePost.class);
            var changed = NoFall.class.getDeclaredMethod("onWorldChange", WorldChangeEvent.class);
            var position = NoFall.class.getDeclaredField("lastMovePosition");
            var falling = NoFall.class.getDeclaredField("packetJumpFalling");
            var peak = NoFall.class.getDeclaredField("observedSlimePeakY");
            sent.setAccessible(true);
            received.setAccessible(true);
            changed.setAccessible(true);
            position.setAccessible(true);
            falling.setAccessible(true);
            peak.setAccessible(true);

            var move = new PacketEvent.SendPost(new ServerboundMovePlayerPacket.Pos(3, 80, 5, false, false));
            sent.invoke(module, move);
            sent.invoke(module, new PacketEvent.SendPost(new ServerboundMovePlayerPacket.Rot(90, 0, false, false)));
            assertEquals(new Vec3(3, 80, 5), position.get(module));

            falling.setBoolean(module, true);
            peak.setDouble(module, 95.0);
            received.invoke(module, new PacketEvent.ReceivePost(new ClientboundPlayerPositionPacket(1,
                    new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, 0, 0), Set.of())));
            assertNull(position.get(module));
            assertFalse(falling.getBoolean(module));
            assertTrue(Double.isNaN(peak.getDouble(module)));

            sent.invoke(module, move);
            changed.invoke(module, new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
            assertNull(position.get(module));
        } finally {
            module.toggleBind().detach();
        }
    }
}
