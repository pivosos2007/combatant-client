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

import java.util.List;

/**
 * Behavioral/protocol-invariant anticheat profile modeling Watchdog checks.
 */
public final class WatchdogProfile implements AntiCheatProfile {
    public static final String NAME = "Watchdog";

    private final List<AntiCheatCheck> checks = List.of(
            new CommonChecks.InvalidMoveAndSlotCheck(NAME, "BadPackets", true),
            new CommonChecks.SprintDuplicateCheck(NAME, "BadPackets"),
            new CommonChecks.SneakDuplicateCheck(NAME, "BadPackets"),
            new AutoblockCheck(),
            new CommonChecks.TimerWindowCheck(NAME, "Timer", 1000L, 21),
            new RotationSnapCheck()
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public List<AntiCheatCheck> checks() {
        return checks;
    }

    private static final class AutoblockCheck implements AntiCheatCheck {
        @Override
        public String name() {
            return "Autoblock";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() == TransferOrigin.OUTGOING
                    && recorded.packet() instanceof ServerboundAttackPacket
                    && session.state().usingItem()) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(), "attack while usingItem=true"));
            }
        }
    }

    private static final class RotationSnapCheck implements AntiCheatCheck {
        private boolean hasPrev;
        private float lastYaw;
        private float lastYawDelta;
        private boolean lastYawGcdAligned = true;
        private boolean attackedThisTick;

        @Override
        public String name() {
            return "Rotation";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundMovePlayerPacket move && move.hasRotation()) {
                float yaw = move.getYRot(session.state().yaw());
                if (!Float.isFinite(yaw)) {
                    return;
                }
                if (hasPrev) {
                    lastYawDelta = Math.abs(CommonChecks.wrapDeltaDegrees(lastYaw, yaw));
                    lastYawGcdAligned = CommonChecks.isGcdAligned(lastYawDelta, session.state().gcdStep(), 1.5E-3);
                    if (attackedThisTick && lastYawDelta >= 170.0f && !lastYawGcdAligned) {
                        violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                                recorded.tick(), recorded.timeMs(),
                                String.format("180-snap yawDelta=%.2f without GCD", lastYawDelta)));
                    }
                }
                hasPrev = true;
                lastYaw = yaw;
            } else if (recorded.packet() instanceof ServerboundAttackPacket) {
                attackedThisTick = true;
                if (lastYawDelta >= 170.0f && !lastYawGcdAligned) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("180-snap yawDelta=%.2f without GCD", lastYawDelta)));
                }
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            attackedThisTick = false;
            lastYawDelta = 0.0f;
            lastYawGcdAligned = true;
        }

        @Override
        public void reset() {
            hasPrev = false;
            lastYaw = 0.0f;
            lastYawDelta = 0.0f;
            lastYawGcdAligned = true;
            attackedThisTick = false;
        }
    }
}
