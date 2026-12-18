/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.anticheat.profiles.IntaveProfile;
import combatant.client.anticheat.profiles.MatrixProfile;
import combatant.client.anticheat.profiles.NcpProfile;
import combatant.client.anticheat.profiles.PolarProfile;
import combatant.client.anticheat.profiles.VerusAndSpartanProfile;
import combatant.client.anticheat.profiles.VulcanProfile;
import combatant.client.anticheat.profiles.WatchdogProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Negative/mutation self-tests proving every single anticheat profile flags real violations,
 * alongside a clean 40-tick vanilla baseline producing zero violations across all 8 profiles.
 */
class AntiCheatHarnessSelfTest {

    @Test
    void cleanVanillaBaselinePassesAllEightProfiles() {
        TransactionIdGenerator grimGen = TransactionIdGenerator.grimDecrementing();
        AuditReport report = AntiCheatSuite.allProfiles().run(session -> {
            // Tick 0: start sprinting before first move
            session.sendSprint(true);
            for (int tick = 0; tick < 40; tick++) {
                int pingId = session.sendServerPing(grimGen);
                session.sendPong(pingId);
                if (tick % 10 == 0) {
                    long kaId = 1000L + tick;
                    session.sendServerKeepAlive(kaId);
                    session.sendKeepAlive(kaId);
                }
                // Keep target directly in front within reach
                Vec3 pos = session.state().position();
                session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID,
                        new AABB(pos.x - 0.3, pos.y, pos.z + 2.0, pos.x + 0.3, pos.y + 1.8, pos.z + 2.6));

                if (tick == 12 || tick == 28) {
                    session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
                }
                boolean jump = (tick == 15);
                session.stepVanillaMovement(1.0f, 0.0f, jump, false, true, 0.0f, 0.0f);
                session.advanceTick();
            }
        });
        assertTrue(report.passed(), () -> "Expected 0 violations on clean vanilla baseline:\n" + report.summary());
    }

    @Test
    void grimCatchesBadPacketsFStateFalseAndStateTrue() {
        AuditReport stateFalse = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendSprint(false); // server lastSprinting is false -> BadPacketsF state=false
        });
        assertTrue(stateFalse.hasViolation(GrimAcProfile.NAME, "BadPacketsF"), stateFalse.summary());
        assertTrue(stateFalse.violationsFor(GrimAcProfile.NAME).stream()
                .anyMatch(v -> v.detail().contains("state=false")), stateFalse.summary());

        AuditReport stateTrue = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendSprint(true);
            session.advanceTick();
            session.sendSprint(true); // duplicate START_SPRINTING -> BadPacketsF state=true
        });
        assertTrue(stateTrue.hasViolation(GrimAcProfile.NAME, "BadPacketsF"), stateTrue.summary());
        assertTrue(stateTrue.violationsFor(GrimAcProfile.NAME).stream()
                .anyMatch(v -> v.detail().contains("state=true")), stateTrue.summary());
    }

    @Test
    void grimCatchesTransactionOrderSkippedTwo() {
        TransactionIdGenerator gen = TransactionIdGenerator.grimDecrementing();
        AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            int p1 = session.sendServerPing(gen);
            int p2 = session.sendServerPing(gen);
            int p3 = session.sendServerPing(gen);
            session.sendPong(p3); // skipped p1 and p2 -> skipped=2
            session.sendPong(p1);
            session.sendPong(p2);
        });
        assertTrue(report.hasViolation(GrimAcProfile.NAME, "TransactionOrder"), report.summary());
        assertTrue(report.violationsFor(GrimAcProfile.NAME).stream()
                .anyMatch(v -> v.detail().contains("skipped=2")), report.summary());
    }

    @Test
    void grimCatchesPostTimerSimulationReachMultiActionsAndBadPacketsABC() {
        AuditReport post = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true); // POST_MOVE
        });
        assertTrue(post.hasViolation(GrimAcProfile.NAME, "Post"), post.summary());

        AuditReport timer = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            for (int i = 0; i < 10; i++) {
                session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
                session.advanceTimeMs(25L); // 2x timer
            }
        });
        assertTrue(timer.hasViolation(GrimAcProfile.NAME, "Timer"), timer.summary());

        AuditReport sim = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.stepVanillaMovement(1.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            session.advanceTick();
            // Step physics normally, then send tampered position
            session.physics().step(1.0f, 0.0f, false, false, false, 0.0f);
            session.stepVanillaMovement(1.0f, 0.0f, false, false, false, 0.0f, 0.0f);
            // Send an extra tampered move deviating from lastExpectedPosition
            session.sendMove(session.lastExpectedPosition().add(0.5, 0.0, 0.0), 0.0f, 0.0f, true);
        });
        assertTrue(sim.hasViolation(GrimAcProfile.NAME, "Simulation"), sim.summary());

        AuditReport reach = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.state().putTarget(2, new AABB(-0.3, 64.0, 4.5, 0.3, 65.8, 5.1));
            session.sendAttack(2, true);
        });
        assertTrue(reach.hasViolation(GrimAcProfile.NAME, "Reach"), reach.summary());

        AuditReport multi = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.state().setUsingItem(true);
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
        });
        assertTrue(multi.hasViolation(GrimAcProfile.NAME, "MultiActions"), multi.summary());

        AuditReport badABC = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendSlot(2);
            session.sendSlot(2); // BadPacketsA
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 95.0f, true); // BadPacketsB
            session.sendAttack(session.state().entityId(), true); // BadPacketsC
        });
        assertTrue(badABC.hasViolation(GrimAcProfile.NAME, "BadPacketsA"), badABC.summary());
        assertTrue(badABC.hasViolation(GrimAcProfile.NAME, "BadPacketsB"), badABC.summary());
        assertTrue(badABC.hasViolation(GrimAcProfile.NAME, "BadPacketsC"), badABC.summary());

        AuditReport badJ = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            // Wrapped yaw (-160f) on USE_ITEM vs unwrapped yaw (200f) on MovePlayerPacket -> BadPacketsJ
            session.sendPacket(new net.minecraft.network.protocol.game.ServerboundUseItemPacket(
                    InteractionHand.MAIN_HAND, 1, -160.0f, 30.0f));
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 200.0f, 30.0f, true);
        });
        assertTrue(badJ.hasViolation(GrimAcProfile.NAME, "BadPacketsJ"), badJ.summary());
    }

    @Test
    void vulcanCatchesAimGcdSprintABGravityAndFastPlace() {
        AuditReport aimGcd = AntiCheatSuite.of(new VulcanProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 10.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 10.07f, true); // non-GCD (0.07 % 0.15 != 0)
            session.advanceTick();
            for (int i = 0; i < 4; i++) {
                session.sendPacket(new ServerboundMovePlayerPacket.Rot(0.0f, 10.07f, true, false)); // AimC
                session.advanceTick();
            }
        });
        assertTrue(aimGcd.hasViolation(VulcanProfile.NAME, "AimGCD"), aimGcd.summary());
        assertTrue(aimGcd.hasViolation(VulcanProfile.NAME, "AimC"), aimGcd.summary());

        AuditReport sprint = AntiCheatSuite.of(new VulcanProfile()).run(session -> {
            session.sendSprint(true);
            session.sendSneak(true);
            session.sendMove(new Vec3(0.0, 64.0, 0.2), 0.0f, 0.0f, true); // SprintA
            session.advanceTick();
            session.sendSneak(false);
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true); // moving -Z while facing +Z -> SprintB
        });
        assertTrue(sprint.hasViolation(VulcanProfile.NAME, "SprintA"), sprint.summary());
        assertTrue(sprint.hasViolation(VulcanProfile.NAME, "SprintB"), sprint.summary());

        AuditReport gravity = AntiCheatSuite.of(new VulcanProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.42, 0.0), 0.0f, 0.0f, false);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.84, 0.0), 0.0f, 0.0f, false); // constant upward vy -> Gravity
        });
        assertTrue(gravity.hasViolation(VulcanProfile.NAME, "Gravity"), gravity.summary());

        AuditReport fastPlace = AntiCheatSuite.of(new VulcanProfile()).run(session -> {
            BlockHitResult hit = new BlockHitResult(new Vec3(0.5, 63.0, 0.5), Direction.UP, new BlockPos(0, 63, 0), false);
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, 1));
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, 2));
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, 3));
        });
        assertTrue(fastPlace.hasViolation(VulcanProfile.NAME, "FastPlace"), fastPlace.summary());
        assertTrue(fastPlace.hasViolation(VulcanProfile.NAME, "Scaffold"), fastPlace.summary());
    }

    @Test
    void polarCatchesGcdConsistencyAttackOrderAndStrafeAcceleration() {
        AuditReport gcd = AntiCheatSuite.of(new PolarProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 10.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 10.1731f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 10.4842f, true);
        });
        assertTrue(gcd.hasViolation(PolarProfile.NAME, "GcdConsistency"), gcd.summary());

        AuditReport attackOrder = AntiCheatSuite.of(new PolarProfile()).run(session -> {
            session.sendPacket(ServerboundPunchPacket.INSTANCE);
            session.sendPacket(new ServerboundAttackPacket(VirtualPlayerState.DEFAULT_TARGET_ID));
            session.advanceTick();
            session.sendPacket(new ServerboundAttackPacket(VirtualPlayerState.DEFAULT_TARGET_ID));
            session.advanceTick();
        });
        assertTrue(attackOrder.hasViolation(PolarProfile.NAME, "AttackOrder"), attackOrder.summary());

        AuditReport strafe = AntiCheatSuite.of(new PolarProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.42, 0.2), 0.0f, 0.0f, false);
            session.advanceTick();
            session.sendMove(new Vec3(0.35, 64.75, 0.2), 0.0f, 0.0f, false); // huge lateral air accel
        });
        assertTrue(strafe.hasViolation(PolarProfile.NAME, "StrafeAcceleration"), strafe.summary());
    }

    @Test
    void intaveCatchesSprintResetTimingSlowdownComplianceAndReachAlignment() {
        AuditReport sprintFlip = AntiCheatSuite.of(new IntaveProfile()).run(session -> {
            session.sendSprint(true);
            session.sendSprint(false); // 2 sprint commands same tick
        });
        assertTrue(sprintFlip.hasViolation(IntaveProfile.NAME, "SprintResetTiming"), sprintFlip.summary());

        AuditReport noslow = AntiCheatSuite.of(new IntaveProfile()).run(session -> {
            session.state().setUsingItem(true);
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.0, 0.25), 0.0f, 0.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.0, 0.50), 0.0f, 0.0f, true);
        });
        assertTrue(noslow.hasViolation(IntaveProfile.NAME, "SlowdownCompliance"), noslow.summary());

        AuditReport reachAlign = AntiCheatSuite.of(new IntaveProfile()).run(session -> {
            // Looking straight +Z (yaw 0), target behind at -Z
            session.state().putTarget(2, new AABB(-0.3, 64.0, -2.5, 0.3, 65.8, -1.9));
            session.sendAttack(2, true);
        });
        assertTrue(reachAlign.hasViolation(IntaveProfile.NAME, "ReachAlignment"), reachAlign.summary());
    }

    @Test
    void matrixCatchesMoveSpeedFlyAndKillAuraAim() {
        AuditReport hover = AntiCheatSuite.of(new MatrixProfile()).run(session -> {
            for (int i = 0; i < 7; i++) {
                session.sendMove(new Vec3(0.0, 65.0, 0.0), 0.0f, 0.0f, false);
                session.advanceTick();
            }
        });
        assertTrue(hover.hasViolation(MatrixProfile.NAME, "MoveSpeedFly"), hover.summary());

        AuditReport snap = AntiCheatSuite.of(new MatrixProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 160.0f, 0.0f, true);
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
        });
        assertTrue(snap.hasViolation(MatrixProfile.NAME, "KillAuraAim"), snap.summary());
    }

    @Test
    void ncpCatchesSurvivalFlyMorePacketsAndFightDirection() {
        AuditReport fly = AntiCheatSuite.of(new NcpProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 65.5, 0.0), 0.0f, 0.0f, false);
        });
        assertTrue(fly.hasViolation(NcpProfile.NAME, "Moving.SurvivalFly"), fly.summary());

        AuditReport morePackets = AntiCheatSuite.of(new NcpProfile()).run(session -> {
            for (int i = 0; i < 24; i++) {
                session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
                session.advanceTimeMs(30L);
            }
        });
        assertTrue(morePackets.hasViolation(NcpProfile.NAME, "Moving.MorePackets"), morePackets.summary());

        AuditReport direction = AntiCheatSuite.of(new NcpProfile()).run(session -> {
            session.state().putTarget(2, new AABB(-0.3, 64.0, -2.5, 0.3, 65.8, -1.9));
            session.sendAttack(2, true);
        });
        assertTrue(direction.hasViolation(NcpProfile.NAME, "Fight.Direction"), direction.summary());
    }

    @Test
    void watchdogCatchesAutoblockAndRotationSnap() {
        AuditReport autoblock = AntiCheatSuite.of(new WatchdogProfile()).run(session -> {
            session.state().setUsingItem(true);
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
        });
        assertTrue(autoblock.hasViolation(WatchdogProfile.NAME, "Autoblock"), autoblock.summary());

        AuditReport rot = AntiCheatSuite.of(new WatchdogProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 175.07f, 0.0f, true); // >= 170 snap without GCD
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
        });
        assertTrue(rot.hasViolation(WatchdogProfile.NAME, "Rotation"), rot.summary());
    }

    @Test
    void verusAndSpartanCatchesKeepAliveOrderVelocityAndCombat() {
        AuditReport kaOrder = AntiCheatSuite.of(new VerusAndSpartanProfile()).run(session -> {
            session.sendServerKeepAlive(101L);
            session.sendServerKeepAlive(102L);
            session.sendKeepAlive(102L); // out of order
            session.sendKeepAlive(101L);
        });
        assertTrue(kaOrder.hasViolation(VerusAndSpartanProfile.NAME, "KeepAliveOrder"), kaOrder.summary());

        AuditReport vel = AntiCheatSuite.of(new VerusAndSpartanProfile()).run(session -> {
            session.receivePacket(new ClientboundSetEntityMotionPacket(
                    session.state().entityId(), new Vec3(0.4, 0.36, 0.0)));
            // 0% KB cancel: send stationary moves for 2 ticks
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.advanceTick();
            session.sendMove(new Vec3(0.0, 64.0, 0.0), 0.0f, 0.0f, true);
            session.advanceTick();
        });
        assertTrue(vel.hasViolation(VerusAndSpartanProfile.NAME, "Velocity"), vel.summary());

        AuditReport combat = AntiCheatSuite.of(new VerusAndSpartanProfile()).run(session -> {
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, false); // no swing
            session.advanceTick();
        });
        assertTrue(combat.hasViolation(VerusAndSpartanProfile.NAME, "Combat"), combat.summary());
    }

    @Test
    void grimAndVulcanCatchNoSwingAndKeepAliveOrderViolations() {
        AuditReport noSwing = AntiCheatSuite.of(new GrimAcProfile(), new VulcanProfile()).run(session -> {
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, false); // attack without swing
            session.advanceTick();
        });
        assertTrue(noSwing.hasViolation(GrimAcProfile.NAME, "PacketOrderB/NoSwing"), noSwing.summary());
        assertTrue(noSwing.hasViolation(VulcanProfile.NAME, "BadPackets/NoSwing"), noSwing.summary());

        AuditReport kaOrder = AntiCheatSuite.of(new GrimAcProfile(), new VulcanProfile()).run(session -> {
            session.sendServerKeepAlive(501L);
            session.sendServerKeepAlive(502L);
            session.sendKeepAlive(502L); // out of order
            session.sendKeepAlive(501L);
        });
        assertTrue(kaOrder.hasViolation(GrimAcProfile.NAME, "KeepAliveOrder"), kaOrder.summary());
        assertTrue(kaOrder.hasViolation(VulcanProfile.NAME, "KeepAlive"), kaOrder.summary());

        AuditReport fabricated = AntiCheatSuite.of(new GrimAcProfile(), new VulcanProfile()).run(session -> {
            BlockPos pos = new BlockPos(0, 63, 2);
            BlockHitResult badHit = new BlockHitResult(new Vec3(0.5, 65.5, 2.5), Direction.UP, pos, false);
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, badHit, 1));
        });
        assertTrue(fabricated.hasViolation(GrimAcProfile.NAME, "FabricatedPlace"), fabricated.summary());
        assertTrue(fabricated.hasViolation(VulcanProfile.NAME, "BadPackets5"), fabricated.summary());
    }
}
