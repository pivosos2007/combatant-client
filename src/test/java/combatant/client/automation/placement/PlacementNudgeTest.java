/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.automation.placement;

import combatant.client.anticheat.AntiCheatCheck;
import combatant.client.anticheat.AntiCheatProfile;
import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.HeadlessSession;
import combatant.client.anticheat.RecordedPacket;
import combatant.client.anticheat.Violation;
import combatant.client.util.network.TransferOrigin;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GrimAC DuplicateRotPlace packet-order regression test. Grim evaluates a queued USE_ITEM_ON
 * during the next flying packet before applying that packet's rotation update, so the placement is
 * checked against the yaw delta of the move packet that delivered the click rotation. The aim /
 * nudge / click cadence keeps that delivered yaw delta at zero (pitch-only nudge) or below two
 * degrees, while the old symmetric one-cell-ahead sequence repeats the same 25 degree yaw jump.
 */
final class PlacementNudgePacketOrderTest {

    private static final BlockHitResult HIT = new BlockHitResult(
            new Vec3(0.5, 65.0, 2.5), Direction.UP, new BlockPos(0, 64, 2), false);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void grimDuplicateRotPlaceFlagsEqualJumpSequenceButNotNudgeCadence() {
        AuditReport old = run(List.of(0.0f, 25.0f, 50.0f, 75.0f),
                new boolean[]{false, true, true, true});
        assertFalse(old.passed(), "repeated equal yaw jumps must reproduce the Grim flag:\n" + old.summary());

        AuditReport nudge = run(List.of(0.0f, 0.0f, 25.0f, 25.0f, 50.0f, 50.0f, 75.0f),
                new boolean[]{false, false, true, false, true, false, true});
        assertTrue(nudge.passed(), "nudge cadence must pass DuplicateRotPlace:\n" + nudge.summary());
    }

    private static AuditReport run(List<Float> yaws, boolean[] useBeforeMove) {
        return AntiCheatSuite.of(new DuplicateRotPlaceProfile()).run(session -> {
            for (int i = 0; i < yaws.size(); i++) {
                if (useBeforeMove[i]) {
                    session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, HIT, 1));
                }
                session.sendMove(new Vec3(0.5, 64.0, 0.5), yaws.get(i), 30.0f, true);
                session.advanceTick();
            }
        });
    }

    /** Mirrors GrimAC's DuplicateRotPlace listener state and handleFlying packet ordering. */
    private static final class DuplicateRotPlaceProfile implements AntiCheatProfile {
        private final List<AntiCheatCheck> checks = List.of(new DuplicateRotPlaceCheck());

        @Override
        public String name() {
            return "GrimAC";
        }

        @Override
        public List<AntiCheatCheck> checks() {
            return checks;
        }
    }

    private static final class DuplicateRotPlaceCheck implements AntiCheatCheck {
        private float previousYaw;
        private float deltaX;
        private float lastPlacedDeltaX;
        private boolean rotated;
        private boolean placeQueued;

        @Override
        public String name() {
            return "DuplicateRotPlace";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) return;
            if (recorded.packet() instanceof ServerboundUseItemOnPacket) {
                placeQueued = true;
                return;
            }
            if (!(recorded.packet() instanceof ServerboundMovePlayerPacket move) || !move.hasRotation()) return;
            // handleFlying: queued places are checked before this move's rotation update is stored.
            if (placeQueued) {
                if (rotated) {
                    if (deltaX > 2.0f) {
                        float xDiff = Math.abs(deltaX - lastPlacedDeltaX);
                        if (xDiff < 0.0001f) {
                            violations.add(new Violation("GrimAC", name(), Violation.Severity.FLAG,
                                    recorded.tick(), recorded.timeMs(), "x=" + xDiff));
                        }
                    }
                    lastPlacedDeltaX = deltaX;
                    rotated = false;
                }
                placeQueued = false;
            }
            float yaw = move.getYRot(0.0f);
            deltaX = Math.abs(yaw - previousYaw);
            previousYaw = yaw;
            rotated = true;
        }

        @Override
        public void reset() {
            previousYaw = 0.0f;
            deltaX = 0.0f;
            lastPlacedDeltaX = 0.0f;
            rotated = false;
            placeQueued = false;
        }
    }
}
