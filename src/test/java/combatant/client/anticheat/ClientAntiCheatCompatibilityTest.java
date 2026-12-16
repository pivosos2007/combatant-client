/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.features.module.modules.misc.serverutil.AntiCheatFingerprint;
import combatant.client.features.module.modules.movement.Vulcan297LongJumpController;
import combatant.client.features.module.modules.movement.jesus.Vulcan297JesusController;
import combatant.client.features.module.modules.movement.speed.Vulcan297ImpulseController;
import combatant.client.features.module.modules.player.PingSpoof;
import combatant.client.features.module.modules.player.Vulcan297FastBreakTimingTestAccessor;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.RequestHandler;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.combat.AttackUtil;
import combatant.client.util.combat.SprintController;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.network.PacketSnapshot;
import combatant.client.util.network.TransferOrigin;
import combatant.client.util.player.MovementUtil;
import combatant.client.util.time.TimerController;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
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
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    @Test
    void blinkManagerKeepAliveAndTransactionFifoPassesAllEightProfiles() {
        assertTrue(BlinkManager.shouldAlwaysPassPacket(new ClientboundKeepAlivePacket(1L)));
        assertTrue(BlinkManager.shouldAlwaysPassPacket(new ServerboundKeepAlivePacket(1L)));
        assertTrue(BlinkManager.shouldAlwaysPassPacket(new ClientboundPingPacket(-1)));
        assertTrue(BlinkManager.shouldAlwaysPassPacket(new ServerboundPongPacket(-1)));

        TransactionIdGenerator grimGen = TransactionIdGenerator.grimDecrementing();
        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            List<Packet<?>> replayed = new ArrayList<>();
            BlinkManager blink = BlinkManager.createForTesting(snapshot -> replayed.add(snapshot.packet()));
            PingSpoof.QueueController pingSpoof = new PingSpoof.QueueController();

            for (int tick = 0; tick < 24; tick++) {
                int pingId = session.sendServerPing(grimGen);
                if (tick == 4) {
                    int q1 = session.sendServerPing(grimGen);
                    int q2 = session.sendServerPing(grimGen);
                    blink.enqueueForTesting(new PacketSnapshot(new ClientboundPingPacket(q1), TransferOrigin.INCOMING, session.timeMs()));
                    blink.enqueueForTesting(new PacketSnapshot(new ClientboundPingPacket(q2), TransferOrigin.INCOMING, session.timeMs()));
                    int passing = session.sendServerPing(grimGen);

                    replayed.clear();
                    blink.flushQueuedTransactionBarrier(new ClientboundPingPacket(passing), TransferOrigin.INCOMING);
                    assertEquals(2, replayed.size());
                    dispatchPongViaPingSpoof(session, pingSpoof, pingId, true, 120L);
                    for (Packet<?> p : replayed) {
                        dispatchPongViaPingSpoof(session, pingSpoof, ((ClientboundPingPacket) p).getId(), true, 120L);
                    }
                    dispatchPongViaPingSpoof(session, pingSpoof, passing, true, 120L);
                } else {
                    dispatchPongViaPingSpoof(session, pingSpoof, pingId, tick < 16, 100L);
                }

                if (tick == 8) {
                    long ka1 = 9001L;
                    long ka2 = 9002L;
                    long ka3 = 9003L;
                    session.sendServerKeepAlive(ka1);
                    session.sendServerKeepAlive(ka2);
                    session.sendServerKeepAlive(ka3);
                    blink.enqueueForTesting(new PacketSnapshot(new ClientboundKeepAlivePacket(ka1), TransferOrigin.INCOMING, session.timeMs()));
                    blink.enqueueForTesting(new PacketSnapshot(new ClientboundKeepAlivePacket(ka2), TransferOrigin.INCOMING, session.timeMs()));

                    replayed.clear();
                    blink.flushQueuedTransactionBarrier(new ClientboundKeepAlivePacket(ka3), TransferOrigin.INCOMING);
                    assertEquals(2, replayed.size());
                    for (Packet<?> p : replayed) {
                        long id = ((ClientboundKeepAlivePacket) p).getId();
                        ServerboundKeepAlivePacket reply = new ServerboundKeepAlivePacket(id);
                        if (!pingSpoof.onOutgoingPacket(reply, session.timeMs(), 100L, true, null,
                                held -> session.sendPacket(held.packet()))) {
                            session.sendPacket(reply);
                        }
                    }
                    ServerboundKeepAlivePacket reply3 = new ServerboundKeepAlivePacket(ka3);
                    if (!pingSpoof.onOutgoingPacket(reply3, session.timeMs(), 100L, true, null,
                            held -> session.sendPacket(held.packet()))) {
                        session.sendPacket(reply3);
                    }
                } else if (tick == 12) {
                    long ka4 = 9004L;
                    long ka5 = 9005L;
                    session.sendServerKeepAlive(ka4);
                    session.sendServerKeepAlive(ka5);
                    blink.enqueueForTesting(new PacketSnapshot(new ServerboundKeepAlivePacket(ka4), TransferOrigin.OUTGOING, session.timeMs()));
                    replayed.clear();
                    blink.flushQueuedTransactionBarrier(new ServerboundKeepAlivePacket(ka5), TransferOrigin.OUTGOING);
                    assertEquals(1, replayed.size());
                    assertEquals(ka4, ((ServerboundKeepAlivePacket) replayed.get(0)).getId());
                    pingSpoof.flushAll(held -> session.sendPacket(held.packet()));
                    session.sendPacket(replayed.get(0));
                    session.sendKeepAlive(ka5);
                }

                pingSpoof.tick(session.timeMs(), tick < 16, held -> session.sendPacket(held.packet()));
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                session.advanceTick();
            }
            pingSpoof.flushAll(held -> session.sendPacket(held.packet()));
        });

        assertTrue(report.passed(), () -> "KeepAlive/Transaction FIFO failed:\n" + report.summary());
    }

    @Test
    void attackUtilUsingItemPolicyPreventsMultiActionsAcrossAllEightProfiles() {
        // Off-hand shield or food without RubberHand must be rejected
        assertFalse(AttackUtil.canAttackWhileUsingItem(false, true, false, false, false));
        assertFalse(AttackUtil.canAttackWhileUsingItem(false, true, true, true, false));
        assertFalse(AttackUtil.canAttackWhileUsingItem(true, false, false, false, false));
        assertFalse(AttackUtil.canAttackWhileUsingItem(true, false, true, false, true));
        assertFalse(AttackUtil.canAttackWhileUsingItem(false, false, true, true, true));

        // Permitted only when RubberHand is enabled and explicitly allows the active item type
        assertTrue(AttackUtil.canAttackWhileUsingItem(false, true, true, false, true));
        assertTrue(AttackUtil.canAttackWhileUsingItem(true, false, true, true, false));

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            for (int tick = 0; tick < 16; tick++) {
                Vec3 pos = session.state().position();
                session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID,
                        new AABB(pos.x - 0.3, pos.y, pos.z + 2.0, pos.x + 0.3, pos.y + 1.8, pos.z + 2.6));

                if (tick == 2) {
                    session.state().setUsingItem(true);
                    // With RubberHand disabled, AttackUtil blocks attacking while shielding
                    if (AttackUtil.canAttackWhileUsingItem(false, true, false, false, false)) {
                        session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
                    }
                } else if (tick == 6) {
                    // With RubberHand shield release, release item before attacking
                    if (AttackUtil.canAttackWhileUsingItem(false, true, true, false, true)) {
                        session.state().setUsingItem(false);
                        session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
                    }
                }
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                session.advanceTick();
            }
        });

        assertTrue(report.passed(), () -> "AttackUtil using-item policy violated anticheat:\n" + report.summary());
    }

    @Test
    void vulcan297JesusControllerBudgetAndNanGuardPassesAllEightProfiles() {
        Vulcan297JesusController controller = new Vulcan297JesusController();

        // Stationary water surface sample -> anchors cleanly
        Vulcan297JesusController.Sample stationary = new Vulcan297JesusController.Sample(
                64.0, 63.96, 0.0, 0.0, false, false, false, false, false, false, false, false, false);
        Vulcan297JesusController.Decision anchorDecision = controller.tick(stationary);
        assertTrue(anchorDecision.snapToSurface() && anchorDecision.ground());
        assertTrue(controller.isAnchored());

        // Moving sample -> detaches stationary anchor and applies buoyancy
        Vulcan297JesusController.Sample moving = new Vulcan297JesusController.Sample(
                64.0, 63.96, 0.0, 0.12, true, false, false, false, false, false, false, false, false);
        Vulcan297JesusController.Decision movingDecision = controller.tick(moving);
        assertFalse(movingDecision.ground());
        assertFalse(controller.isAnchored());

        // Horizontal displacement budget cap (<= 0.145)
        Vulcan297JesusController.HorizontalMovement capped =
                Vulcan297JesusController.limitHorizontalDisplacement(0.0, 0.0, 0.5, 0.0);
        assertTrue(Math.hypot(capped.x(), capped.z()) <= 0.145001D);

        // Non-finite requested displacement fails closed to (0, 0)
        Vulcan297JesusController.HorizontalMovement nanReq =
                Vulcan297JesusController.limitHorizontalDisplacement(0.0, 0.0, Double.NaN, Double.POSITIVE_INFINITY);
        assertEquals(0.0D, nanReq.x(), 1.0E-9);
        assertEquals(0.0D, nanReq.z(), 1.0E-9);

        // Non-finite used displacement still clamps finite requested movement
        Vulcan297JesusController.HorizontalMovement nanUsed =
                Vulcan297JesusController.limitHorizontalDisplacement(Double.NaN, Double.NEGATIVE_INFINITY, 0.5, 0.0);
        assertTrue(Double.isFinite(nanUsed.x()) && Double.isFinite(nanUsed.z()));
        assertTrue(Math.hypot(nanUsed.x(), nanUsed.z()) <= 0.145001D);

        // Server correction releases anchor
        controller.tick(stationary);
        controller.onServerCorrection();
        Vulcan297JesusController.Decision afterCorrection = controller.tick(stationary);
        assertTrue(afterCorrection.releaseGround());
        assertFalse(controller.isAnchored());

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            controller.reset();
            for (int tick = 0; tick < 20; tick++) {
                Vec3 pos = session.state().position();
                controller.beginMovementTick(pos.x, pos.z);
                Vulcan297JesusController.HorizontalMovement safe =
                        controller.limitSurfaceMovement(pos.x, pos.z, tick == 5 ? Double.NaN : 0.0, 0.0);
                assertTrue(Double.isFinite(safe.x()) && Double.isFinite(safe.z()));
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                session.advanceTick();
            }
        });
        assertTrue(report.passed(), () -> "Vulcan297JesusController violated anticheat:\n" + report.summary());
    }

    @Test
    void vulcan297LongJumpAndImpulseControllersRespectCorrectionsAndRespawn() {
        Vulcan297LongJumpController longJump = new Vulcan297LongJumpController();
        assertTrue(longJump.beginSlimeBounce(100));
        assertTrue(longJump.isManaging(100));
        // Exceeding max flight ticks ends management
        longJump.onTick(147, false);
        assertFalse(longJump.isManaging(147));

        // Server correction sets cooldown; respawn (tick reset to 0) clears stale high-tick cooldown
        longJump.onServerCorrection(5000);
        assertFalse(longJump.beginBoatLaunch(5010));
        longJump.onTick(0, true);
        assertTrue(longJump.beginBoatLaunch(0));

        Vulcan297ImpulseController impulse = new Vulcan297ImpulseController();
        // Non-finite target must be rejected without arming
        impulse.arm(Vulcan297ImpulseController.Source.PEARL, new Vec3(Double.NaN, 64.0, 0.0));
        assertFalse(impulse.active());
        assertNull(impulse.target());

        impulse.arm(Vulcan297ImpulseController.Source.PEARL, new Vec3(10.0, 64.0, 10.0));
        assertTrue(impulse.active());
        assertNotNull(impulse.target());
        double boost = impulse.prepare(0.25, 1);
        assertTrue(Double.isFinite(boost) && boost >= 0.0D);

        // Server correction cancels impulse and enforces cooldown
        impulse.correction();
        assertFalse(impulse.active());
        impulse.arm(Vulcan297ImpulseController.Source.CHORUS, new Vec3(5.0, 64.0, 5.0));
        assertFalse(impulse.active());

        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            longJump.reset();
            impulse.reset();
            for (int tick = 0; tick < 20; tick++) {
                longJump.onTick(tick, session.state().onGround());
                impulse.tick(tick);
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                session.advanceTick();
            }
        });
        assertTrue(report.passed(), () -> "Vulcan297 LongJump/Impulse violated anticheat:\n" + report.summary());
    }

    @Test
    void vulcan297FastBreakTimingEnforcesMonotonicDeadline() {
        Vulcan297FastBreakTimingTestAccessor timing = new Vulcan297FastBreakTimingTestAccessor();
        Object block = new Object();
        long startNanos = TimeUnit.SECONDS.toNanos(10);
        long ms = TimeUnit.MILLISECONDS.toNanos(1);

        timing.start(block, startNanos);

        // NaN / non-positive / >= 1.0 damagePerTick or clock rewind must never report ready
        assertFalse(timing.ready(block, Float.NaN, 1.0f, 0.7f, startNanos + 1000 * ms));
        assertFalse(timing.ready(block, 0.0f, 1.0f, 0.7f, startNanos + 1000 * ms));
        assertFalse(timing.ready(block, 1.0f, 1.0f, 0.7f, startNanos + 1000 * ms));
        assertFalse(timing.ready(block, 0.2f, 1.0f, 0.7f, startNanos - 1));

        // damagePerTick = 0.2 -> expected 250ms + 50ms slack = 300ms deadline
        assertFalse(timing.ready(block, 0.2f, 0.9f, 0.7f, startNanos + 250 * ms));

        // Tool speed drops mid-dig to 0.1 -> expected 500ms + 50ms slack = 550ms deadline
        assertFalse(timing.ready(block, 0.1f, 0.9f, 0.7f, startNanos + 350 * ms));

        // Tool speed recovers to 0.2 -> monotonic largest deadline (550ms) MUST be retained
        assertFalse(timing.ready(block, 0.2f, 0.95f, 0.7f, startNanos + 400 * ms));
        assertTrue(timing.ready(block, 0.2f, 0.95f, 0.7f, startNanos + 550 * ms));

        timing.stop(block);
        assertFalse(timing.ready(block, 0.2f, 1.0f, 0.7f, startNanos + 1000 * ms));
    }
}
