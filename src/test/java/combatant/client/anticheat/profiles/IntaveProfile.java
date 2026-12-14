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
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Behavioral/protocol-invariant anticheat profile modeling Intave checks.
 */
public final class IntaveProfile implements AntiCheatProfile {
    public static final String NAME = "Intave";

    private final List<AntiCheatCheck> checks = List.of(
            new RotationSmoothnessCheck(),
            new SprintResetTimingCheck(),
            new CommonChecks.ReachCheck(NAME, "ReachAlignment", 3.05),
            new CommonChecks.DirectionAngleCheck(NAME, "ReachAlignment", 35.0),
            new CommonChecks.TransactionOrderCheck(NAME, "TransactionOrder"),
            new SlowdownComplianceCheck()
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public List<AntiCheatCheck> checks() {
        return checks;
    }

    private static final class RotationSmoothnessCheck implements AntiCheatCheck {
        private boolean hasPrev;
        private float lastYaw;
        private float lastYawDelta;
        private boolean attackedThisTick;

        @Override
        public String name() {
            return "RotationSmoothness";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundMovePlayerPacket move && move.hasRotation()) {
                float yaw = move.getYRot(session.state().yaw());
                float pitch = move.getXRot(session.state().pitch());
                if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90.0f) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "invalid rotation yaw=" + yaw + " pitch=" + pitch));
                    return;
                }
                if (hasPrev) {
                    lastYawDelta = Math.abs(CommonChecks.wrapDeltaDegrees(lastYaw, yaw));
                }
                hasPrev = true;
                lastYaw = yaw;
                if (attackedThisTick && lastYawDelta > 120.0f) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("attack snap yawDelta=%.2f > 120", lastYawDelta)));
                }
            } else if (recorded.packet() instanceof ServerboundAttackPacket) {
                attackedThisTick = true;
                if (lastYawDelta > 120.0f) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("attack snap yawDelta=%.2f > 120", lastYawDelta)));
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
            lastYawDelta = 0.0f;
            attackedThisTick = false;
        }
    }

    private static final class SprintResetTimingCheck implements AntiCheatCheck {
        private boolean lastSprinting;
        private int sprintCommandsThisTick;

        @Override
        public String name() {
            return "SprintResetTiming";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundPlayerCommandPacket cmd)) {
                return;
            }
            if (cmd.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
                sprintCommandsThisTick++;
                if (lastSprinting) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "duplicate START_SPRINTING"));
                }
                lastSprinting = true;
            } else if (cmd.getAction() == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING) {
                sprintCommandsThisTick++;
                if (!lastSprinting) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "duplicate STOP_SPRINTING"));
                }
                lastSprinting = false;
            }
            if (sprintCommandsThisTick >= 2) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        "same-tick sprint flip-flop count=" + sprintCommandsThisTick));
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            sprintCommandsThisTick = 0;
        }

        @Override
        public void reset() {
            lastSprinting = false;
            sprintCommandsThisTick = 0;
        }
    }

    private static final class SlowdownComplianceCheck implements AntiCheatCheck {
        private int fastSlowdownTicks;

        @Override
        public String name() {
            return "SlowdownCompliance";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket move)
                    || !move.hasPosition()) {
                return;
            }
            if (session.state().pendingKnockbackTicks() > 0 || !session.state().onGround()) {
                fastSlowdownTicks = 0;
                return;
            }
            if (!session.state().usingItem() && !session.state().sneaking()) {
                fastSlowdownTicks = 0;
                return;
            }
            Vec3 vel = session.state().velocity();
            double speed = Math.hypot(vel.x, vel.z);
            if (speed > 0.14) {
                if (++fastSlowdownTicks >= 2) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("noslow speed=%.4f > 0.14 for %d ticks", speed, fastSlowdownTicks)));
                }
            } else {
                fastSlowdownTicks = 0;
            }
        }

        @Override
        public void reset() {
            fastSlowdownTicks = 0;
        }
    }
}
