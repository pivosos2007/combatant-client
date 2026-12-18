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
import combatant.client.anticheat.VanillaPhysicsStepper;
import combatant.client.anticheat.Violation;
import combatant.client.anticheat.checks.CommonChecks;
import combatant.client.util.network.TransferOrigin;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Behavioral/protocol-invariant anticheat profile modeling Vulcan checks.
 */
public final class VulcanProfile implements AntiCheatProfile {
    public static final String NAME = "Vulcan";

    private final List<AntiCheatCheck> checks = List.of(
            new CommonChecks.SprintDuplicateCheck(NAME, "BadPackets"),
            new CommonChecks.SneakDuplicateCheck(NAME, "BadPackets"),
            new CommonChecks.InvalidMoveAndSlotCheck(NAME, "BadPackets", false),
            new CommonChecks.KeepAliveOrderCheck(NAME, "KeepAlive"),
            new CommonChecks.NoSwingCheck(NAME, "BadPackets/NoSwing"),
            new CommonChecks.FabricatedPlaceCheck(NAME, "BadPackets5"),
            new SlotAfterAttackCheck(),
            new SprintABCheck(),
            new AimGcdCheck(),
            new CommonChecks.TimerWindowCheck(NAME, "TimerA", 1000L, 21),
            new MotionGravityCheck(),
            new ScaffoldFastPlaceCheck()
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public List<AntiCheatCheck> checks() {
        return checks;
    }

    private static final class SlotAfterAttackCheck implements AntiCheatCheck {
        private boolean attackedThisTick;

        @Override
        public String name() {
            return "BadPackets";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundAttackPacket) {
                attackedThisTick = true;
            } else if (recorded.packet() instanceof ServerboundSetCarriedItemPacket && attackedThisTick) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(), "slot switch after attack in same tick"));
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            attackedThisTick = false;
        }

        @Override
        public void reset() {
            attackedThisTick = false;
        }
    }

    private static final class SprintABCheck implements AntiCheatCheck {
        @Override
        public String name() {
            return "SprintA/B";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket move)) {
                return;
            }
            if (!session.state().sprinting()) {
                return;
            }
            if (session.state().sneaking()) {
                violations.add(new Violation(NAME, "SprintA", Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(), "sprinting while sneaking"));
                return;
            }
            if (!move.hasPosition() || session.state().pendingKnockbackTicks() > 0) {
                return;
            }
            Vec3 delta = session.state().velocity();
            double horizSpeed = Math.hypot(delta.x, delta.z);
            if (horizSpeed > 0.05) {
                float rad = session.state().yaw() * ((float) Math.PI / 180.0f);
                double lookX = -Mth.sin(rad);
                double lookZ = Mth.cos(rad);
                double dot = delta.x * lookX + delta.z * lookZ;
                if (dot < -1.0E-4) {
                    violations.add(new Violation(NAME, "SprintB", Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("omni/backwards sprint dot=%.4f speed=%.4f", dot, horizSpeed)));
                }
            }
        }
    }

    private static final class AimGcdCheck implements AntiCheatCheck {
        private int zeroDeltaRotStreak;
        private boolean hasPrevRot;
        private float lastYaw;
        private float lastPitch;

        @Override
        public String name() {
            return "AimA/C/GCD";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket move)
                    || !move.hasRotation()) {
                return;
            }
            float yaw = move.getYRot(session.state().yaw());
            float pitch = move.getXRot(session.state().pitch());
            if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90.0f) {
                violations.add(new Violation(NAME, "AimA", Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(), "invalid pitch=" + pitch));
                return;
            }
            if (!hasPrevRot) {
                hasPrevRot = true;
                lastYaw = yaw;
                lastPitch = pitch;
                return;
            }
            float dYaw = Math.abs(CommonChecks.wrapDeltaDegrees(lastYaw, yaw));
            float dPitch = Math.abs(pitch - lastPitch);
            lastYaw = yaw;
            lastPitch = pitch;

            if (dYaw == 0.0f && dPitch == 0.0f) {
                if (move instanceof ServerboundMovePlayerPacket.Rot && ++zeroDeltaRotStreak >= 3) {
                    violations.add(new Violation(NAME, "AimC", Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "repeated zero-delta rotation packets"));
                }
                return;
            }
            zeroDeltaRotStreak = 0;

            double gcd = session.state().gcdStep();
            if (dPitch > 0.0f && !CommonChecks.isGcdAligned(dPitch, gcd, 1.5E-3)) {
                violations.add(new Violation(NAME, "AimGCD", Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("pitch delta %.5f violates gcd %.5f", dPitch, gcd)));
            }
            if (dYaw > 2.75f && dPitch == 0.0f && !CommonChecks.isGcdAligned(dYaw, gcd, 1.5E-3)) {
                violations.add(new Violation(NAME, "AimGCD", Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("yaw delta %.5f with zero pitch violates gcd %.5f", dYaw, gcd)));
            }
        }

        @Override
        public void reset() {
            zeroDeltaRotStreak = 0;
            hasPrevRot = false;
            lastYaw = 0.0f;
            lastPitch = 0.0f;
        }
    }

    private static final class MotionGravityCheck implements AntiCheatCheck {
        private double prevVy;
        private boolean hasPrevVy;

        @Override
        public String name() {
            return "Motion/Gravity";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket move)
                    || !move.hasPosition()) {
                return;
            }
            if (session.state().pendingTeleport() || session.state().pendingKnockbackTicks() > 0) {
                hasPrevVy = false;
                return;
            }
            Vec3 vel = session.state().velocity();
            double horiz = Math.hypot(vel.x, vel.z);
            if (horiz > 0.72) {
                violations.add(new Violation(NAME, "Motion", Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("horizontal speed %.4f > 0.72", horiz)));
            }
            int airTicks = session.state().airTicks();
            if (airTicks > 1 && hasPrevVy) {
                double expectedVy = (prevVy - VanillaPhysicsStepper.GRAVITY) * VanillaPhysicsStepper.VERTICAL_DRAG;
                if (Math.abs(vel.y - expectedVy) > 0.02) {
                    violations.add(new Violation(NAME, "Gravity", Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("vy=%.4f expected=%.4f (airTicks=%d)", vel.y, expectedVy, airTicks)));
                }
            }
            prevVy = vel.y;
            hasPrevVy = airTicks > 0;
        }

        @Override
        public void reset() {
            prevVy = 0.0;
            hasPrevVy = false;
        }
    }

    private static final class ScaffoldFastPlaceCheck implements AntiCheatCheck {
        private int placesThisTick;

        @Override
        public String name() {
            return "Scaffold/FastPlace";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundUseItemOnPacket use)) {
                return;
            }
            placesThisTick++;
            if (placesThisTick > 2) {
                violations.add(new Violation(NAME, "FastPlace", Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(), "placements this tick=" + placesThisTick));
            }
            double blockY = use.hitResult().getBlockPos().getY();
            if (blockY < session.state().position().y - 0.5 && session.state().pitch() < 45.0f) {
                violations.add(new Violation(NAME, "Scaffold", Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        "placing beneath feet with pitch=" + session.state().pitch()));
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            placesThisTick = 0;
        }

        @Override
        public void reset() {
            placesThisTick = 0;
        }
    }
}
