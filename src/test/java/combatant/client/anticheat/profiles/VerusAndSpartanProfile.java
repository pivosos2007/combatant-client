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
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Behavioral/protocol-invariant anticheat profile modeling Verus and Spartan checks.
 */
public final class VerusAndSpartanProfile implements AntiCheatProfile {
    public static final String NAME = "Verus/Spartan";

    private final List<AntiCheatCheck> checks = List.of(
            new CommonChecks.TransactionOrderCheck(NAME, "TransactionOrder"),
            new CommonChecks.KeepAliveOrderCheck(NAME, "KeepAliveOrder"),
            new CommonChecks.InvalidMoveAndSlotCheck(NAME, "BadPackets", false),
            new CommonChecks.SprintDuplicateCheck(NAME, "BadPackets"),
            new CommonChecks.TimerWindowCheck(NAME, "Timer", 1000L, 21),
            new VelocityComplianceCheck(),
            new CombatSwingCheck(),
            new CommonChecks.ReachCheck(NAME, "Combat", 3.1)
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public List<AntiCheatCheck> checks() {
        return checks;
    }

    private static final class VelocityComplianceCheck implements AntiCheatCheck {
        private double expectedHorizKb;
        private int ticksRemaining;
        private boolean complied;

        @Override
        public String name() {
            return "Velocity";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() == TransferOrigin.INCOMING
                    && recorded.packet() instanceof ClientboundSetEntityMotionPacket motion
                    && motion.id() == session.state().entityId()) {
                Vec3 kb = motion.movement();
                double horiz = Math.hypot(kb.x, kb.z);
                if (horiz > 0.1) {
                    expectedHorizKb = horiz;
                    ticksRemaining = 2;
                    complied = false;
                }
                return;
            }
            if (recorded.origin() == TransferOrigin.OUTGOING
                    && recorded.packet() instanceof ServerboundMovePlayerPacket move
                    && move.hasPosition()
                    && ticksRemaining > 0) {
                Vec3 vel = session.state().velocity();
                double horiz = Math.hypot(vel.x, vel.z);
                if (horiz > expectedHorizKb * 0.15) {
                    complied = true;
                }
                ticksRemaining--;
                if (ticksRemaining == 0 && !complied) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("0%% horizontal KB compliance (expected=%.4f)", expectedHorizKb)));
                }
            }
        }

        @Override
        public void reset() {
            expectedHorizKb = 0.0;
            ticksRemaining = 0;
            complied = false;
        }
    }

    private static final class CombatSwingCheck implements AntiCheatCheck {
        private boolean attackedThisTick;
        private boolean swungThisTick;
        private long attackTick;
        private long attackTimeMs;

        @Override
        public String name() {
            return "Combat";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundAttackPacket) {
                attackedThisTick = true;
                attackTick = recorded.tick();
                attackTimeMs = recorded.timeMs();
            } else if (recorded.packet() instanceof ServerboundPunchPacket) {
                swungThisTick = true;
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            if (attackedThisTick && !swungThisTick) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        attackTick, attackTimeMs, "attack without swing in same tick"));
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
}
