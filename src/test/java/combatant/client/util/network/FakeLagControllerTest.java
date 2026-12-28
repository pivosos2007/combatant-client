/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.network;

import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.events.impl.BlinkPacketEvent;
import combatant.client.features.module.modules.player.FakeLag;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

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
        assertTrue(FakeLagController.shouldPassOnSafetyPacket(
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
    void correctionsDiscardOldMovementWithoutReplayingOrDroppingIncomingPackets() {
        var controller = new FakeLagController();
        var replayed = new ArrayList<PacketSnapshot>();
        var blink = new BlinkManager(replayed::add);
        var incoming = new PacketSnapshot(new ClientboundSetHealthPacket(19, 20, 0), TransferOrigin.INCOMING, 0);
        blink.enqueueForTest(incoming);
        for (var correction : List.of(
                new ClientboundPlayerPositionPacket(3, new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, 0, 0), Set.of()),
                new ClientboundPlayerRotationPacket(90, false, 10, false))) {
            blink.enqueueForTest(new PacketSnapshot(
                    new ServerboundMovePlayerPacket.Pos(100, 64, 100, true, false), TransferOrigin.OUTGOING, 0));
            assertTrue(controller.handleIncomingSafetyPacket(correction, 1, blink, 1000L));
            assertTrue(replayed.isEmpty());
            assertEquals(List.of(incoming), List.copyOf(blink.getPacketQueue()));
        }
    }

    @Test
    void staleTeleportAckCannotClearANewerCorrection() {
        var controller = new FakeLagController();
        controller.setEnabled(true);
        controller.handleIncomingSafetyPacket(
                new ClientboundPlayerPositionPacket(3, new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, 0, 0), Set.of()),
                1, new BlinkManager(snapshot -> { }), 0L);
        var ack = new BlinkPacketEvent(new ServerboundAcceptTeleportationPacket(2, 0, 0, 0, 0, 0), TransferOrigin.OUTGOING);
        controller.onBlinkPacket(ack);
        assertEquals(BlinkManager.Action.PASS, ack.getAction());
        var move = new BlinkPacketEvent(new ServerboundMovePlayerPacket.Pos(0, 0, 0, false, false),
                TransferOrigin.OUTGOING);
        controller.onBlinkPacket(move);
        assertEquals(BlinkManager.Action.PASS, move.getAction());
        controller.onBlinkPacket(new BlinkPacketEvent(new ServerboundAcceptTeleportationPacket(3, 0, 0, 0, 0, 0),
                TransferOrigin.OUTGOING));
        var next = new BlinkPacketEvent(move.getPacket(), TransferOrigin.OUTGOING);
        controller.onBlinkPacket(next);
        assertEquals(BlinkManager.Action.FLUSH, next.getAction());
    }

    @Test
    void deathDoesNotFlushMovementFromTheOldLife() {
        var controller = new FakeLagController();
        var replayed = new ArrayList<PacketSnapshot>();
        var blink = new BlinkManager(replayed::add);
        blink.enqueueForTest(new PacketSnapshot(
                new ServerboundMovePlayerPacket.Pos(100, 64, 100, true, false), TransferOrigin.OUTGOING, 0));
        controller.handleIncomingSafetyPacket(new ClientboundSetHealthPacket(0, 20, 0), 1, blink, 0L);
        assertTrue(replayed.isEmpty());
        assertFalse(blink.hasQueuedOutgoingMovement());
    }

    @Test
    void defaultsAllowMultiplayerDelayWhileExplicitStrictModeRemainsSingleplayerOnly() {
        var defaults = FakeLagController.Config.defaults();
        var move = new ServerboundMovePlayerPacket.Pos(1, 64, 1, true, false);
        assertFalse(defaults.strictMultiplayer(), "Default FakeLag config must allow multiplayer servers");
        assertEquals(50, defaults.minDelayMs());
        assertEquals(100, defaults.maxDelayMs());
        assertTrue(defaults.canDelay(move, false));
        assertTrue(defaults.canDelay(null, false), "Per-tick poll stays eligible on multiplayer when strictMultiplayer is false");
        assertFalse(defaults.canDelay(new ServerboundContainerClosePacket(0), false));
        assertFalse(defaults.canDelay(new ServerboundKeepAlivePacket(1), false));

        var strict = new FakeLagController.Config(
                2.0, 5.0, 300, 600, 250, FakeLagController.Mode.DYNAMIC,
                EnumSet.noneOf(FakeLagController.FlushOn.class), true);
        assertFalse(strict.canDelay(move, false));
        assertFalse(strict.canDelay(null, false), "Strict multiplayer mode must not hold the multiplayer queue on tick polls");
        assertTrue(strict.canDelay(move, true));
        assertTrue(strict.canDelay(null, true));
        assertFalse(strict.canDelay(new ServerboundContainerClosePacket(0), true));
        assertFalse(strict.canDelay(new ServerboundKeepAlivePacket(1), true));

        FakeLagController controller = new FakeLagController();
        controller.configure(strict);
        assertTrue(controller.effectiveDelayMs(false) <= FakeLagController.GRIM_MAX_DELAY_MS,
                "Multiplayer effective delay must stay within Grim TimerA safe cap");
        assertTrue(controller.effectiveDelayMs(true) >= 300L);

        FakeLag module = new FakeLag();
        try {
            assertEquals(Boolean.FALSE, module.getConfigValue("strict_multiplayer").get());
            assertEquals(50, module.getConfigValue("fakeLagMinDelay").get());
            assertEquals(100, module.getConfigValue("fakeLagMaxDelay").get());
        } finally {
            module.toggleBind().detach();
        }
    }

    @Test
    void decliningOutgoingPacketsFlushQueuedMovementWhileAlwaysPassTransactionsPass() {
        FakeLagController controller = new FakeLagController();
        controller.configure(FakeLagController.Config.defaults());
        controller.setEnabled(true);
        BlinkManager.INSTANCE.enqueueForTesting(new PacketSnapshot(
                new ServerboundMovePlayerPacket.Pos(1, 64, 1, true, false),
                TransferOrigin.OUTGOING,
                System.currentTimeMillis()
        ));
        try {
            BlinkPacketEvent keepAlive = new BlinkPacketEvent(
                    new ServerboundKeepAlivePacket(11L), TransferOrigin.OUTGOING);
            controller.onBlinkPacket(keepAlive);
            assertEquals(BlinkManager.Action.PASS, keepAlive.getAction(),
                    "KeepAlive must PASS without flushing queued movement");

            BlinkPacketEvent pong = new BlinkPacketEvent(
                    new ServerboundPongPacket(-1), TransferOrigin.OUTGOING);
            controller.onBlinkPacket(pong);
            assertEquals(BlinkManager.Action.PASS, pong.getAction(),
                    "Pong must PASS without flushing queued movement");

            BlinkPacketEvent containerClose = new BlinkPacketEvent(
                    new ServerboundContainerClosePacket(0), TransferOrigin.OUTGOING);
            controller.onBlinkPacket(containerClose);
            assertEquals(BlinkManager.Action.FLUSH, containerClose.getAction(),
                    "Declined outgoing packet must FLUSH queued movement so it cannot overtake");

            BlinkPacketEvent declinedMove = new BlinkPacketEvent(
                    new ServerboundMovePlayerPacket.Pos(2, 64, 2, true, false), TransferOrigin.OUTGOING);
            controller.onBlinkPacket(declinedMove);
            assertEquals(BlinkManager.Action.FLUSH, declinedMove.getAction(),
                    "Declined movement packet must FLUSH queued movement");
        } finally {
            controller.setEnabled(false);
            BlinkManager.INSTANCE.discardOutgoing();
        }
    }

    @Test
    void grimTimerABalanceRemainsWithin100MsLimitAcrossBoundedFlushes() {
        AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            for (int tick = 0; tick < 30; tick++) {
                // Simulate GRIM_MAX_QUEUED_MOVES=1 + GRIM_MAX_DELAY_MS=100: hold 1 move packet, flush 2-move burst
                if (tick % 6 == 2) {
                    session.advanceTick();
                    session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                    session.advanceTimeMs(1L);
                    session.sendMove(session.state().position(), 0.0f, 0.0f, true);
                    session.advanceTick();
                } else {
                    session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                    session.advanceTick();
                }
            }
        });
        assertTrue(report.passed(), () -> "FakeLag Grim TimerA check failed:\n" + report.summary());
    }

    @Test
    void transactionBarrierPacketsRemainAlwaysPassable() {
        assertTrue(BlinkManager.shouldAlwaysPass(new ServerboundKeepAlivePacket(1L)));
        assertTrue(BlinkManager.shouldAlwaysPass(new ServerboundPongPacket(1)));
    }

    @Test
    void randomDelayHonorsSwappedBounds() {
        FakeLagController.Config swapped = new FakeLagController.Config(
                2.0, 5.0, 100, 50, 250, FakeLagController.Mode.CONSTANT, EnumSet.noneOf(FakeLagController.FlushOn.class), true);
        for (int i = 0; i < 20; i++) {
            long delay = FakeLagController.randomDelay(swapped);
            assertTrue(delay >= 50L && delay <= 100L, "delay out of swapped bounds: " + delay);
        }
        FakeLagController.Config zero = new FakeLagController.Config(
                2.0, 5.0, 0, 0, 250, FakeLagController.Mode.CONSTANT, EnumSet.noneOf(FakeLagController.FlushOn.class), true);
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

    @Test
    void respawnAndLoginResetCorrectionStateAndDiscardOutgoing() {
        var controller = new FakeLagController();
        var replayed = new ArrayList<PacketSnapshot>();
        var blink = new BlinkManager(replayed::add);
        controller.setEnabled(true);
        controller.handleIncomingSafetyPacket(
                new ClientboundPlayerPositionPacket(7, new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, 0, 0), Set.of()),
                1, blink, 1000L);
        blink.enqueueForTest(new PacketSnapshot(
                new ServerboundMovePlayerPacket.Pos(10, 64, 10, true, false), TransferOrigin.OUTGOING, 0L));

        assertTrue(controller.handleIncomingSafetyPacket(
                new net.minecraft.network.protocol.game.ClientboundRespawnPacket(null, (byte) 0), 1, blink, 1100L));
        assertEquals(0L, controller.recoilUntilMsForTest());
        assertFalse(blink.hasQueuedOutgoingMovement());
        assertTrue(replayed.isEmpty());
    }
}
