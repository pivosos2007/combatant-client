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
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Behavioral/protocol-invariant anticheat profile modeling Polar checks.
 */
public final class PolarProfile implements AntiCheatProfile {
    public static final String NAME = "Polar";

    private final List<AntiCheatCheck> checks = List.of(
            new GcdConsistencyCheck(),
            new CommonChecks.TransactionOrderCheck(NAME, "TransactionOrder"),
            new AttackOrderCheck(),
            new StrafeAccelerationCheck()
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public List<AntiCheatCheck> checks() {
        return checks;
    }

    private static final class GcdConsistencyCheck implements AntiCheatCheck {
        private boolean hasPrevPitch;
        private float lastPitch;
        private float prevDeltaPitch;

        @Override
        public String name() {
            return "GcdConsistency";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket move)
                    || !move.hasRotation()) {
                return;
            }
            float pitch = move.getXRot(session.state().pitch());
            if (!Float.isFinite(pitch)) {
                return;
            }
            if (!hasPrevPitch) {
                hasPrevPitch = true;
                lastPitch = pitch;
                return;
            }
            float deltaPitch = Math.abs(pitch - lastPitch);
            lastPitch = pitch;
            if (deltaPitch < 1.0E-4f) {
                return;
            }
            if (prevDeltaPitch >= 1.0E-4f) {
                float gcd = CommonChecks.euclideanGcd(prevDeltaPitch, deltaPitch);
                if (gcd < 0.005f) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("inconsistent pitch GCD=%.6f (d1=%.5f, d2=%.5f)",
                                    gcd, prevDeltaPitch, deltaPitch)));
                }
            }
            prevDeltaPitch = deltaPitch;
        }

        @Override
        public void reset() {
            hasPrevPitch = false;
            lastPitch = 0.0f;
            prevDeltaPitch = 0.0f;
        }
    }

    private static final class AttackOrderCheck implements AntiCheatCheck {
        private boolean attackedThisTick;
        private boolean swungThisTick;
        private long attackTick;
        private long attackTimeMs;

        @Override
        public String name() {
            return "AttackOrder";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundPunchPacket) {
                swungThisTick = true;
            } else if (recorded.packet() instanceof ServerboundAttackPacket) {
                if (swungThisTick && !attackedThisTick) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "swing sent before attack"));
                }
                attackedThisTick = true;
                attackTick = recorded.tick();
                attackTimeMs = recorded.timeMs();
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            if (attackedThisTick && !swungThisTick) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        attackTick, attackTimeMs, "attack without matching swing in same tick"));
            }
            attackedThisTick = false;
            swungThisTick = false;
        }

        @Override
        public void reset() {
            attackedThisTick = false;
            swungThisTick = false;
        }
    }

    private static final class StrafeAccelerationCheck implements AntiCheatCheck {
        private Vec3 prevHorizVel;

        @Override
        public String name() {
            return "StrafeAcceleration";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket move)
                    || !move.hasPosition()) {
                return;
            }
            if (session.state().pendingTeleport() || session.state().pendingKnockbackTicks() > 0) {
                prevHorizVel = null;
                return;
            }
            Vec3 vel = session.state().velocity();
            Vec3 horiz = new Vec3(vel.x, 0.0, vel.z);
            if (session.state().airTicks() > 1 && prevHorizVel != null) {
                double friction = session.state().airTicks() == 2 ? 0.546 : 0.91;
                Vec3 expectedBase = prevHorizVel.scale(friction);
                double accel = horiz.subtract(expectedBase).length();
                if (accel > 0.026 * 1.15) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("airborne strafe accel=%.5f > %.5f", accel, 0.026 * 1.15)));
                }
            }
            prevHorizVel = horiz;
        }

        @Override
        public void reset() {
            prevHorizVel = null;
        }
    }
}
