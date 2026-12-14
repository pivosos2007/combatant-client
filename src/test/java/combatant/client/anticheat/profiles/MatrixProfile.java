/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat.profiles;

import combatant.client.anticheat.AntiCheatCheck;
import combatant.client.anticheat.AntiCheatProfile;
import combatant.client.anticheat.HeadlessSession;
import combatant.client.anticheat.RecordedPacket;
import combatant.client.anticheat.Violation;
import combatant.client.anticheat.checks.CommonChecks;
import combatant.client.util.network.TransferOrigin;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Behavioral/protocol-invariant anticheat profile modeling Matrix checks.
 */
public final class MatrixProfile implements AntiCheatProfile {
    public static final String NAME = "Matrix";

    private final List<AntiCheatCheck> checks = List.of(
            new MoveSpeedFlyCheck(),
            new KillAuraAimCheck(),
            new CommonChecks.InvalidMoveAndSlotCheck(NAME, "BadPackets", true),
            new CommonChecks.SprintDuplicateCheck(NAME, "BadPackets"),
            new CommonChecks.TimerWindowCheck(NAME, "TimerBalance", 1000L, 21)
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public List<AntiCheatCheck> checks() {
        return checks;
    }

    private static final class MoveSpeedFlyCheck implements AntiCheatCheck {
        @Override
        public String name() {
            return "MoveSpeedFly";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket move)
                    || !move.hasPosition()) {
                return;
            }
            if (session.state().pendingTeleport() || session.state().pendingKnockbackTicks() > 0) {
                return;
            }
            Vec3 vel = session.state().velocity();
            if (session.state().airTicks() >= 7 && vel.y >= 0.0) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("air hover/fly airTicks=%d vy=%.4f", session.state().airTicks(), vel.y)));
            }
            double horiz = Math.hypot(vel.x, vel.z);
            if (horiz > 0.72) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("horizontal speed %.4f > 0.72", horiz)));
            }
        }
    }

    private static final class KillAuraAimCheck implements AntiCheatCheck {
        private boolean hasPrev;
        private float lastYaw;
        private float lastPitch;
        private float lastYawDelta;
        private boolean attackedThisTick;

        @Override
        public String name() {
            return "KillAuraAim";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundMovePlayerPacket move && move.hasRotation()) {
                float yaw = move.getYRot(session.state().yaw());
                float pitch = move.getXRot(session.state().pitch());
                if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
                    return;
                }
                if (hasPrev) {
                    float dYaw = Math.abs(CommonChecks.wrapDeltaDegrees(lastYaw, yaw));
                    float dPitch = Math.abs(pitch - lastPitch);
                    lastYawDelta = dYaw;
                    double gcd = session.state().gcdStep();
                    if (dPitch > 0.0f && !CommonChecks.isGcdAligned(dPitch, gcd, 1.5E-3)) {
                        violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                                recorded.tick(), recorded.timeMs(),
                                String.format("GCD violation dPitch=%.5f gcd=%.5f", dPitch, gcd)));
                    }
                    if (attackedThisTick && dYaw > 135.0f) {
                        violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                                recorded.tick(), recorded.timeMs(),
                                String.format("attack snap dYaw=%.2f > 135", dYaw)));
                    }
                }
                hasPrev = true;
                lastYaw = yaw;
                lastPitch = pitch;
            } else if (recorded.packet() instanceof ServerboundAttackPacket) {
                attackedThisTick = true;
                if (lastYawDelta > 135.0f) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("attack snap dYaw=%.2f > 135", lastYawDelta)));
                }
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            attackedThisTick = false;
            lastYawDelta = 0.0f;
        }

        @Override
        public void reset() {
            hasPrev = false;
            lastYaw = 0.0f;
            lastPitch = 0.0f;
            lastYawDelta = 0.0f;
            attackedThisTick = false;
        }
    }
}
