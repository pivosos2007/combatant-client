/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.features.module.modules.misc.serverutil.AntiCheatFingerprint;
import combatant.client.features.module.modules.player.PingSpoof;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.RequestHandler;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.combat.SprintController;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.network.PacketSnapshot;
import combatant.client.util.network.TransferOrigin;
import combatant.client.util.player.MovementUtil;
import combatant.client.util.time.TimerController;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives Combatant's real combat, network, aiming, timer, and movement controllers through
 * all 8 anticheat profiles simultaneously and verifies zero violations.
 */
class ClientAntiCheatCompatibilityTest {

    @AfterEach
    void tearDown() {
        SprintController.INSTANCE.resetSession();
        TimerController.INSTANCE.reset();
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void sprintControllerWireGuardPassesAllEightProfilesAcrossKillAuraCyclesAndRespawn() {
        SprintController controller = SprintController.INSTANCE;
        controller.resetSession();

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            Object playerSessionA = new Object();
            controller.syncPlayerSession(playerSessionA, 0);

            // Edge case: local sprint true while server sprint is still false -> STOP must be rejected
            assertFalse(controller.shouldAllowSprintCommand(
                    ServerboundPlayerCommandPacket.Action.STOP_SPRINTING, false));

            for (int tick = 0; tick < 30; tick++) {
                controller.syncPlayerSession(playerSessionA, tick);

                // KillAura sprint-reset cycle: start -> attack -> stop on alternating ticks
                if (tick % 6 == 0) {
                    if (controller.shouldAllowSprintCommand(
                            ServerboundPlayerCommandPacket.Action.START_SPRINTING, false)) {
                        session.sendSprint(true);
                        controller.noteSentPlayerCommandAction(ServerboundPlayerCommandPacket.Action.START_SPRINTING);
                    }
                    // Duplicate START in same tick is blocked by real SprintController
                    assertFalse(controller.shouldAllowSprintCommand(
                            ServerboundPlayerCommandPacket.Action.START_SPRINTING, false));
                } else if (tick % 6 == 3) {
                    Vec3 pos = session.state().position();
                    session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID,
                            new AABB(pos.x - 0.3, pos.y, pos.z + 2.0, pos.x + 0.3, pos.y + 1.8, pos.z + 2.6));
                    if (controller.shouldAllowSprintCommand(
                            ServerboundPlayerCommandPacket.Action.STOP_SPRINTING, false)) {
                        session.sendSprint(false);
                        controller.noteSentPlayerCommandAction(ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
                    }
                    // Duplicate STOP is blocked by real SprintController (no Grim BadPacketsF state=false)
                    assertFalse(controller.shouldAllowSprintCommand(
                            ServerboundPlayerCommandPacket.Action.STOP_SPRINTING, false));
                    session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
                }

                session.stepVanillaMovement(1.0f, 0.0f, false, false, controller.isWireServerSprinting(), 0.0f, 0.0f);
                session.advanceTick();
            }

            // Simulate respawn/world change: new player identity resets wire state cleanly
            Object playerSessionB = new Object();
            controller.syncPlayerSession(playerSessionB, 0);
            assertFalse(controller.isWireServerSprinting());
            assertFalse(controller.shouldAllowSprintCommand(
                    ServerboundPlayerCommandPacket.Action.STOP_SPRINTING, false));
        });

        assertTrue(report.passed(), () -> "SprintController violated anticheat checks:\n" + report.summary());
    }

    @Test
    void blinkManagerAndPingSpoofPreserveTransactionFifoAndFingerprintAcrossAllGenerators() {
        verifyTransactionStream(TransactionIdGenerator.grimDecrementing(), AntiCheatFingerprint.Kind.DECREMENTING_NEGATIVE);
        verifyTransactionStream(TransactionIdGenerator.vulcanIncrementing(), AntiCheatFingerprint.Kind.INCREMENTING);
        verifyTransactionStream(TransactionIdGenerator.deterministicRandom(1337L), AntiCheatFingerprint.Kind.RANDOM_ID_PINGS);
    }

    private void verifyTransactionStream(TransactionIdGenerator generator, AntiCheatFingerprint.Kind expectedKind) {
        AntiCheatFingerprint fingerprint = new AntiCheatFingerprint();
        SplittableRandom jitterRng = new SplittableRandom(42L);

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            List<Packet<?>> replayedIncoming = new ArrayList<>();
            BlinkManager blink = BlinkManager.createForTesting(snapshot -> replayedIncoming.add(snapshot.packet()));
            PingSpoof.QueueController pingSpoof = new PingSpoof.QueueController();

            assertTrue(BlinkManager.shouldAlwaysPassPacket(new ClientboundPingPacket(-1)));
            assertTrue(BlinkManager.shouldAlwaysPassPacket(new ServerboundPongPacket(-1)));

            for (int tick = 0; tick < 30; tick++) {
                int pingId = session.sendServerPing(generator);
                fingerprint.observe(pingId, session.timeMs());

                // Pre-queue two older pings on tick 5 to exercise BlinkManager's FIFO transaction barrier
                if (tick == 5) {
                    int queued1 = session.sendServerPing(generator);
                    int queued2 = session.sendServerPing(generator);
                    fingerprint.observe(queued1, session.timeMs());
                    fingerprint.observe(queued2, session.timeMs());
                    blink.enqueueForTesting(new PacketSnapshot(new ClientboundPingPacket(queued1), TransferOrigin.INCOMING, session.timeMs()));
                    blink.enqueueForTesting(new PacketSnapshot(new ClientboundPingPacket(queued2), TransferOrigin.INCOMING, session.timeMs()));

                    int passing3 = session.sendServerPing(generator);
                    fingerprint.observe(passing3, session.timeMs());
                    replayedIncoming.clear();
                    blink.flushQueuedTransactionBarrier(new ClientboundPingPacket(passing3), TransferOrigin.INCOMING);
                    // Answer pingId first, then flushed queued1, queued2, then passing3
                    dispatchPongViaPingSpoof(session, pingSpoof, pingId, tick < 15, 100L + jitterRng.nextInt(150));
                    for (Packet<?> flushed : replayedIncoming) {
                        ClientboundPingPacket fp = (ClientboundPingPacket) flushed;
                        dispatchPongViaPingSpoof(session, pingSpoof, fp.getId(), tick < 15, 100L + jitterRng.nextInt(150));
                    }
                    dispatchPongViaPingSpoof(session, pingSpoof, passing3, tick < 15, 100L + jitterRng.nextInt(150));
                } else {
                    // Toggle delayPongs OFF at tick 15 while pongs are still held in PingSpoof
                    boolean delayPongs = tick < 15;
                    long wait = 100L + jitterRng.nextInt(150);
                    dispatchPongViaPingSpoof(session, pingSpoof, pingId, delayPongs, wait);
                }

                if (tick % 8 == 0) {
                    long kaId = 5000L + tick;
                    session.sendServerKeepAlive(kaId);
                    ServerboundKeepAlivePacket kaReply = new ServerboundKeepAlivePacket(kaId);
                    boolean delayed = pingSpoof.onOutgoingPacket(
                            kaReply, session.timeMs(), 100L + jitterRng.nextInt(80), tick < 15, null,
                            held -> session.sendPacket(held.packet())
                    );
                    if (!delayed) {
                        session.sendPacket(kaReply);
                    }
                }

                pingSpoof.tick(session.timeMs(), tick < 15, held -> session.sendPacket(held.packet()));
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                session.advanceTick();
            }

            // Flush any remaining held packets cleanly at end of stream
            pingSpoof.flushAll(held -> session.sendPacket(held.packet()));
        });

        assertTrue(report.passed(), () -> "Transaction/PingSpoof FIFO failed for " + expectedKind + ":\n" + report.summary());
        assertEquals(expectedKind, fingerprint.verdict(1500L).kind());
    }

    private static void dispatchPongViaPingSpoof(
            HeadlessSession session,
            PingSpoof.QueueController pingSpoof,
            int id,
            boolean delayPongs,
            long waitMs
    ) {
        ServerboundPongPacket pong = new ServerboundPongPacket(id);
        boolean delayed = pingSpoof.onOutgoingPacket(
                pong, session.timeMs(), waitMs, delayPongs, null,
                held -> session.sendPacket(held.packet())
        );
        if (!delayed) {
            session.sendPacket(pong);
        }
    }

    @Test
    void rotationAndRequestHandlerGcdQuantizedTrackingPassesAllEightProfiles() {
        RequestHandler<Rotation> handler = new RequestHandler<>();
        Object provider = new Object();

        // Non-finite inputs must normalize safely without producing NaN/Inf or pitch > 90
        Rotation sanitized = new Rotation(Float.NaN, Float.POSITIVE_INFINITY).normalize();
        assertTrue(Float.isFinite(sanitized.yaw()));
        assertTrue(Float.isFinite(sanitized.pitch()));
        assertTrue(Math.abs(sanitized.pitch()) <= 90.0f);
        float[] invalidRot = RotationUtil.getRotations(new Vec3(Double.NaN, 0.0, 0.0), Vec3.ZERO);
        assertTrue(Float.isFinite(invalidRot[0]) && Float.isFinite(invalidRot[1]));

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            double gcd = session.state().gcdStep();
            Rotation current = new Rotation(0.0f, 0.0f);

            for (int tick = 0; tick < 30; tick++) {
                double targetX = Math.sin(tick * 0.12) * 1.2;
                double targetY = 64.5 + Math.cos(tick * 0.1) * 0.4;
                AABB targetBox = new AABB(targetX - 0.3, targetY, 2.2, targetX + 0.3, targetY + 1.8, 2.8);
                session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID, targetBox);

                float[] rawGoal = RotationUtil.getRotations(session.state().eyePosition(), targetBox.getCenter());
                Rotation goal = new Rotation(rawGoal[0], rawGoal[1]).normalize();
                handler.request(new RequestHandler.Request<>(2, 100, provider, goal));

                Rotation requested = handler.getActiveRequest().value();
                Rotation stepped = current.towardsLinear(requested, 12.0f, 8.0f).normalize();
                // Quantize deltas to vanilla mouse sensitivity GCD grid
                float qYaw = current.yaw() + (float) (Math.round((stepped.yaw() - current.yaw()) / gcd) * gcd);
                float qPitch = (float) Math.max(-90.0, Math.min(90.0,
                        current.pitch() + Math.round((stepped.pitch() - current.pitch()) / gcd) * gcd));
                current = new Rotation(qYaw, qPitch).normalize();

                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, current.yaw(), current.pitch());
                handler.tick();
                session.advanceTick();
            }
        });

        assertTrue(report.passed(), () -> "Rotation/RequestHandler tracking failed:\n" + report.summary());
    }

    @Test
    void timerControllerBalanceAndSoftPanicResetPassesAllEightProfiles() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("ClientAntiCheatCompatibilityTest timer setup");
        TimerController timer = TimerController.INSTANCE;
        timer.reset();
        Object provider = new Object();

        // Clamping and SoftPanic RuntimeGate reset
        timer.request(provider, 100.0f, TimerController.NORMAL, 2);
        assertEquals(20.0f, timer.activeTimerSpeed(), 1.0E-4f);
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        assertEquals(1.0f, timer.activeTimerSpeed(), 1.0E-4f);
        ClientRuntime.markActive("ClientAntiCheatCompatibilityTest timer active");
        timer.reset();

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            // Request a safe 1.0f speed for 2 ticks, then let it expire to 1.0f over 40 ticks
            timer.request(provider, 1.0f, TimerController.NORMAL, 2);
            for (int tick = 0; tick < 40; tick++) {
                float speed = timer.activeTimerSpeed();
                long intervalMs = Math.max(1L, Math.round(50.0 / speed));
                session.setTickIntervalMs(intervalMs);
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                timer.onTick(null);
                session.advanceTick();
            }
        });

        assertTrue(report.passed(), () -> "TimerController balance failed:\n" + report.summary());
    }

    @Test
    void vanillaPhysicsAndMovementUtilStrafeWithKnockbackPassesAllEightProfiles() {
        // Non-finite MovementUtil.withStrafe inputs must never leak NaN/Inf
        Vec3 nanRes = MovementUtil.withStrafe(
                new Vec3(Double.NaN, 0.1, Double.POSITIVE_INFINITY),
                new Vec3(0.0, 0.0, 1.0),
                0.0f,
                Double.NaN,
                1.0
        );
        assertTrue(Double.isFinite(nanRes.x) && Double.isFinite(nanRes.y) && Double.isFinite(nanRes.z));

        Vec3 validStrafe = MovementUtil.withStrafe(
                new Vec3(0.0, 0.0, 0.2),
                new Vec3(0.0, 0.0, 1.0),
                0.0f,
                0.28,
                0.5
        );
        assertTrue(Double.isFinite(validStrafe.x) && Double.isFinite(validStrafe.z));

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            session.sendSprint(true);
            for (int tick = 0; tick < 30; tick++) {
                if (tick == 12) {
                    session.receivePacket(new ClientboundSetEntityMotionPacket(
                            session.state().entityId(), new Vec3(0.32, 0.36, -0.18)));
                }
                boolean jump = (tick == 5);
                session.stepVanillaMovement(1.0f, 0.0f, jump, false, true, 0.0f, 0.0f);
                session.advanceTick();
            }
        });

        assertTrue(report.passed(), () -> "Movement/KB physics failed:\n" + report.summary());
    }
}
