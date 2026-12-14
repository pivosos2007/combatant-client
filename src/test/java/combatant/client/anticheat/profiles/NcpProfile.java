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
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Behavioral/protocol-invariant anticheat profile modeling NoCheatPlus (NCP) checks.
 */
public final class NcpProfile implements AntiCheatProfile {
    public static final String NAME = "NCP";

    private final List<AntiCheatCheck> checks = List.of(
            new SurvivalFlyCheck(),
            new CommonChecks.TimerWindowCheck(NAME, "Moving.MorePackets", 1000L, 22),
            new CommonChecks.ReachCheck(NAME, "Fight.Reach", 3.05),
            new CommonChecks.DirectionAngleCheck(NAME, "Fight.Direction", 45.0)
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public List<AntiCheatCheck> checks() {
        return checks;
    }

    private static final class SurvivalFlyCheck implements AntiCheatCheck {
        private double jumpStartY;
        private boolean hasJumpStart;
        private double prevVy;
        private boolean hasPrevVy;

        @Override
        public String name() {
            return "Moving.SurvivalFly";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket move)
                    || !move.hasPosition()) {
                return;
            }
            if (session.state().pendingTeleport() || session.state().pendingKnockbackTicks() > 0) {
                hasJumpStart = false;
                hasPrevVy = false;
                return;
            }
            Vec3 pos = session.state().position();
            Vec3 vel = session.state().velocity();
            boolean onGround = session.state().onGround();

            if (onGround) {
                if (vel.y > 0.6) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("ground step dy=%.4f > 0.6", vel.y)));
                }
                jumpStartY = pos.y;
                hasJumpStart = true;
                hasPrevVy = false;
                prevVy = 0.0;
                return;
            }

            if (!hasJumpStart) {
                jumpStartY = session.state().prevPosition().y;
                hasJumpStart = true;
            }
            double jumpHeight = pos.y - jumpStartY;
            if (jumpHeight > 1.2523) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("cumulative jump height=%.4f > 1.2523", jumpHeight)));
            }
            if (session.state().airTicks() > 1 && hasPrevVy) {
                double expectedVy = (prevVy - VanillaPhysicsStepper.GRAVITY) * VanillaPhysicsStepper.VERTICAL_DRAG;
                if (Math.abs(vel.y - expectedVy) > 0.025) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            String.format("airborne gravity mismatch vy=%.4f expected=%.4f", vel.y, expectedVy)));
                }
            }
            prevVy = vel.y;
            hasPrevVy = true;
        }

        @Override
        public void reset() {
            jumpStartY = 0.0;
            hasJumpStart = false;
            prevVy = 0.0;
            hasPrevVy = false;
        }
    }
}
