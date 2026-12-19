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
import combatant.client.anticheat.PacketPhase;
import combatant.client.anticheat.RecordedPacket;
import combatant.client.anticheat.Violation;
import combatant.client.anticheat.checks.CommonChecks;
import combatant.client.util.network.TransferOrigin;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Mirrors GrimAC's published open-source check invariants and thresholds.
 */
public final class GrimAcProfile implements AntiCheatProfile {
    public static final String NAME = "GrimAC";

    private final List<AntiCheatCheck> checks = List.of(
            new CommonChecks.SprintDuplicateCheck(NAME, "BadPacketsF"),
            new BadPacketsACheck(),
            new BadPacketsBCheck(),
            new BadPacketsCCheck(),
            new BadPacketsJCheck(),
            new CommonChecks.TransactionOrderCheck(NAME, "TransactionOrder"),
            new CommonChecks.KeepAliveOrderCheck(NAME, "KeepAliveOrder"),
            new CommonChecks.NoSwingCheck(NAME, "PacketOrderB/NoSwing"),
            new CommonChecks.FabricatedPlaceCheck(NAME, "FabricatedPlace"),
            new PostCheck(),
            new TimerBalanceCheck(),
            new SimulationCheck(),
            new CommonChecks.ReachCheck(NAME, "Reach", 3.0005),
            new MultiActionsCheck(),
            new InventoryClickWhileMovingCheck()
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public List<AntiCheatCheck> checks() {
        return checks;
    }

    private static final class BadPacketsACheck implements AntiCheatCheck {
        private int lastSlot = -1;

        @Override
        public String name() {
            return "BadPacketsA";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() == TransferOrigin.OUTGOING
                    && recorded.packet() instanceof ServerboundSetCarriedItemPacket slot) {
                int s = slot.getSlot();
                if (s == lastSlot) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "duplicate slot=" + s));
                }
                lastSlot = s;
            }
        }

        @Override
        public void reset() {
            lastSlot = -1;
        }
    }

    private static final class BadPacketsBCheck implements AntiCheatCheck {
        @Override
        public String name() {
            return "BadPacketsB";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundMovePlayerPacket move) {
                if (move.hasPosition()) {
                    double x = move.getX(0.0);
                    double y = move.getY(0.0);
                    double z = move.getZ(0.0);
                    if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                        violations.add(new Violation(NAME, name(), Violation.Severity.KICK,
                                recorded.tick(), recorded.timeMs(), "non-finite position"));
                    }
                }
                if (move.hasRotation()) {
                    float yaw = move.getYRot(0.0f);
                    float pitch = move.getXRot(0.0f);
                    if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90.0f) {
                        violations.add(new Violation(NAME, name(), Violation.Severity.KICK,
                                recorded.tick(), recorded.timeMs(), "invalid rotation yaw=" + yaw + " pitch=" + pitch));
                    }
                }
            } else if (recorded.packet() instanceof ServerboundSetCarriedItemPacket slot) {
                if (slot.getSlot() < 0 || slot.getSlot() > 8) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.KICK,
                            recorded.tick(), recorded.timeMs(), "invalid slot=" + slot.getSlot()));
                }
            }
        }
    }

    private static final class BadPacketsCCheck implements AntiCheatCheck {
        @Override
        public String name() {
            return "BadPacketsC";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() == TransferOrigin.OUTGOING
                    && recorded.packet() instanceof ServerboundAttackPacket attack
                    && attack.entityId() == session.state().entityId()) {
                violations.add(new Violation(NAME, name(), Violation.Severity.KICK,
                        recorded.tick(), recorded.timeMs(), "self-attack entityId=" + attack.entityId()));
            }
        }
    }

    private static final class PostCheck implements AntiCheatCheck {
        @Override
        public String name() {
            return "Post";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING || recorded.phase() != PacketPhase.POST_MOVE) {
                return;
            }
            Packet<?> p = recorded.packet();
            if (p instanceof ServerboundAttackPacket
                    || p instanceof ServerboundInteractPacket
                    || p instanceof ServerboundUseItemOnPacket
                    || p instanceof ServerboundUseItemPacket
                    || p instanceof ServerboundSetCarriedItemPacket
                    || p instanceof ServerboundPlayerCommandPacket) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        "post-move action packet: " + p.getClass().getSimpleName()));
            }
        }
    }

    private static final class TimerBalanceCheck implements AntiCheatCheck {
        private long lastMoveTimeMs = Long.MIN_VALUE;
        private long balanceMs;

        @Override
        public String name() {
            return "Timer";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket)) {
                return;
            }
            long now = recorded.timeMs();
            if (lastMoveTimeMs == Long.MIN_VALUE) {
                lastMoveTimeMs = now;
                balanceMs = 0L;
                return;
            }
            long elapsed = Math.max(0L, now - lastMoveTimeMs);
            lastMoveTimeMs = now;
            balanceMs += 50L - elapsed;
            if (balanceMs > 100L) {
                violations.add(new Violation(NAME, "Timer", Violation.Severity.FLAG,
                        recorded.tick(), now, "timer balance=" + balanceMs + "ms > 100ms"));
                balanceMs = 0L;
            } else if (balanceMs < -1000L) {
                violations.add(new Violation(NAME, "TimerLimit", Violation.Severity.FLAG,
                        recorded.tick(), now, "timer lag balance=" + balanceMs + "ms < -1000ms"));
                balanceMs = -1000L;
            }
        }

        @Override
        public void reset() {
            lastMoveTimeMs = Long.MIN_VALUE;
            balanceMs = 0L;
        }
    }

    private static final class SimulationCheck implements AntiCheatCheck {
        @Override
        public String name() {
            return "Simulation";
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
            if (!session.hasExpectedPosition()) {
                return;
            }
            Vec3 expected = session.lastExpectedPosition();
            Vec3 actual = session.state().position();
            if (!Double.isFinite(actual.x) || !Double.isFinite(actual.y) || !Double.isFinite(actual.z)) {
                return;
            }
            double offset = actual.distanceTo(expected);
            if (offset > 0.001) {
                violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("simulation offset=%.5f > 0.001", offset)));
            }
        }
    }

    private static final class MultiActionsCheck implements AntiCheatCheck {
        private boolean attackedThisTick;
        private boolean placedThisTick;

        @Override
        public String name() {
            return "MultiActions";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundAttackPacket) {
                attackedThisTick = true;
                if (session.state().usingItem() || session.state().inventoryOpen()) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "attack while usingItem/inventoryOpen"));
                }
                if (placedThisTick) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "attack and block-place in same tick"));
                }
            } else if (recorded.packet() instanceof ServerboundUseItemOnPacket) {
                placedThisTick = true;
                if (session.state().usingItem() || session.state().inventoryOpen()) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "place while usingItem/inventoryOpen"));
                }
                if (attackedThisTick) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "block-place and attack in same tick"));
                }
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            attackedThisTick = false;
            placedThisTick = false;
        }

        @Override
        public void reset() {
            attackedThisTick = false;
            placedThisTick = false;
        }
    }

    /**
     * Mirrors GrimAC BadPacketsJ: exact float equality between ServerboundUseItemPacket
     * rotation and the tick's ServerboundMovePlayerPacket rotation.
     */
    private static final class BadPacketsJCheck implements AntiCheatCheck {
        private final List<RecordedPacket> pendingUseItems = new java.util.ArrayList<>();
        private float tickYaw;
        private float tickPitch;
        private boolean hasTickRotation;

        @Override
        public String name() {
            return "BadPacketsJ";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundUseItemPacket use) {
                if (hasTickRotation) {
                    if (use.yRot() != tickYaw || use.xRot() != tickPitch) {
                        violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                                recorded.tick(), recorded.timeMs(),
                                "USE_ITEM rotation (" + use.yRot() + "," + use.xRot()
                                        + ") != move rotation (" + tickYaw + "," + tickPitch + ")"));
                    }
                } else {
                    pendingUseItems.add(recorded);
                }
            } else if (recorded.packet() instanceof ServerboundMovePlayerPacket move) {
                float yaw = move.hasRotation() ? move.getYRot(0.0f) : session.state().yaw();
                float pitch = move.hasRotation() ? move.getXRot(0.0f) : session.state().pitch();
                tickYaw = yaw;
                tickPitch = pitch;
                hasTickRotation = true;
                for (RecordedPacket pending : pendingUseItems) {
                    ServerboundUseItemPacket use = (ServerboundUseItemPacket) pending.packet();
                    if (use.yRot() != yaw || use.xRot() != pitch) {
                        violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                                pending.tick(), pending.timeMs(),
                                "USE_ITEM rotation (" + use.yRot() + "," + use.xRot()
                                        + ") != move rotation (" + yaw + "," + pitch + ")"));
                    }
                }
                pendingUseItems.clear();
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            pendingUseItems.clear();
            hasTickRotation = false;
        }

        @Override
        public void reset() {
            pendingUseItems.clear();
            hasTickRotation = false;
        }
    }

    /**
     * Mirrors GrimAC MultiActionsC / Inventory: flags ServerboundContainerClickPacket while
     * moving, sprinting, sneaking, or using an item.
     */
    private static final class InventoryClickWhileMovingCheck implements AntiCheatCheck {
        private boolean lastInputMoving;

        @Override
        public String name() {
            return "Inventory";
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundPlayerInputPacket inputPacket) {
                var in = inputPacket.input();
                lastInputMoving = in.forward() || in.backward() || in.left() || in.right() || in.jump();
            } else if (recorded.packet() instanceof ServerboundContainerClickPacket) {
                boolean sprinting = session.state().sprinting();
                boolean sneaking = session.state().sneaking();
                boolean usingItem = session.state().usingItem();
                if (lastInputMoving || sprinting || sneaking || usingItem) {
                    violations.add(new Violation(NAME, name(), Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            "container click while moving=" + lastInputMoving
                                    + " sprinting=" + sprinting
                                    + " sneaking=" + sneaking
                                    + " usingItem=" + usingItem));
                }
            }
        }

        @Override
        public void reset() {
            lastInputMoving = false;
        }
    }
}
