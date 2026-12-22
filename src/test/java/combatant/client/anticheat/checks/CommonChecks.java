/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat.checks;

import combatant.client.anticheat.AntiCheatCheck;
import combatant.client.anticheat.HeadlessSession;
import combatant.client.anticheat.RecordedPacket;
import combatant.client.anticheat.Violation;
import combatant.client.util.network.TransferOrigin;
import combatant.client.util.target.TargetingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * Shared reusable protocol, timing, reach, aim, and transaction check primitives
 * parameterized per anticheat profile.
 */
public final class CommonChecks {
    private CommonChecks() {
    }

    public static boolean isGcdAligned(float delta, double gcd, double tolerance) {
        double abs = Math.abs(delta);
        if (abs < 1.0E-6) {
            return true;
        }
        if (!Double.isFinite(abs) || !Double.isFinite(gcd) || gcd <= 0.0) {
            return false;
        }
        double rem = abs % gcd;
        double dist = Math.min(rem, gcd - rem);
        return dist <= tolerance;
    }

    public static float euclideanGcd(float a, float b) {
        double x = Math.abs(a);
        double y = Math.abs(b);
        if (x < 1.0E-4 || y < 1.0E-4) {
            return 0.0f;
        }
        int guard = 0;
        while (y > 1.0E-4 && guard++ < 64) {
            double r = x % y;
            x = y;
            y = r;
        }
        return (float) x;
    }

    public static float wrapDeltaDegrees(float from, float to) {
        return Mth.wrapDegrees(to - from);
    }

    public static double angleToBoxDegrees(Vec3 eye, float yaw, float pitch, AABB box) {
        double cx = Math.clamp(eye.x, box.minX, box.maxX);
        double cy = Math.clamp(eye.y, box.minY, box.maxY);
        double cz = Math.clamp(eye.z, box.minZ, box.maxZ);
        Vec3 toBox = new Vec3(cx - eye.x, cy - eye.y, cz - eye.z);
        if (toBox.lengthSqr() < 1.0E-9) {
            return 0.0;
        }
        Vec3 look = Vec3.directionFromRotation(pitch, yaw).normalize();
        double dot = Math.clamp(look.dot(toBox.normalize()), -1.0, 1.0);
        return Math.toDegrees(Math.acos(dot));
    }

    public static final class TransactionOrderCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private final Deque<Integer> pending = new ArrayDeque<>();

        public TransactionOrderCheck(String profile, String name) {
            this.profile = profile;
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() == TransferOrigin.INCOMING && recorded.packet() instanceof ClientboundPingPacket ping) {
                pending.addLast(ping.getId());
                return;
            }
            if (recorded.origin() == TransferOrigin.OUTGOING && recorded.packet() instanceof ServerboundPongPacket pong) {
                int id = pong.getId();
                if (pending.isEmpty()) {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "unexpected pong id=" + id + " (queue empty)"));
                    return;
                }
                int expected = pending.peekFirst();
                if (expected == id) {
                    pending.pollFirst();
                    return;
                }
                int skipped = 0;
                boolean found = false;
                for (int queued : pending) {
                    if (queued == id) {
                        found = true;
                        break;
                    }
                    skipped++;
                }
                if (found) {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            "skipped=" + skipped + " expected=" + expected + " got=" + id));
                    Iterator<Integer> it = pending.iterator();
                    while (it.hasNext()) {
                        if (it.next() == id) {
                            it.remove();
                            break;
                        }
                    }
                } else {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            "unknown/duplicate pong id=" + id + " expected=" + expected));
                }
            }
        }

        @Override
        public void reset() {
            pending.clear();
        }
    }

    public static final class KeepAliveOrderCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private final Deque<Long> pending = new ArrayDeque<>();

        public KeepAliveOrderCheck(String profile, String name) {
            this.profile = profile;
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() == TransferOrigin.INCOMING && recorded.packet() instanceof ClientboundKeepAlivePacket ka) {
                pending.addLast(ka.getId());
                return;
            }
            if (recorded.origin() == TransferOrigin.OUTGOING && recorded.packet() instanceof ServerboundKeepAlivePacket ka) {
                long id = ka.getId();
                if (pending.isEmpty()) {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "unexpected keepalive id=" + id));
                    return;
                }
                long expected = pending.peekFirst();
                if (expected == id) {
                    pending.pollFirst();
                } else {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(),
                            "out-of-order keepalive expected=" + expected + " got=" + id));
                    pending.remove(id);
                }
            }
        }

        @Override
        public void reset() {
            pending.clear();
        }
    }

    public static final class SprintDuplicateCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private boolean lastSprinting;

        public SprintDuplicateCheck(String profile, String name) {
            this.profile = profile;
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundPlayerCommandPacket cmd)) {
                return;
            }
            if (cmd.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
                if (lastSprinting) {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "state=true (duplicate START_SPRINTING)"));
                }
                lastSprinting = true;
            } else if (cmd.getAction() == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING) {
                if (!lastSprinting) {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "state=false (duplicate STOP_SPRINTING)"));
                }
                lastSprinting = false;
            }
        }

        @Override
        public void reset() {
            lastSprinting = false;
        }
    }

    public static final class SneakDuplicateCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private boolean lastSneaking;

        public SneakDuplicateCheck(String profile, String name) {
            this.profile = profile;
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundPlayerInputPacket inputPacket)) {
                return;
            }
            boolean sneaking = inputPacket.input().shift();
            if (sneaking) {
                if (lastSneaking) {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "duplicate sneak start"));
                }
                lastSneaking = true;
            } else {
                if (!lastSneaking) {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "duplicate sneak release"));
                }
                lastSneaking = false;
            }
        }

        @Override
        public void reset() {
            lastSneaking = false;
        }
    }

    public static final class InvalidMoveAndSlotCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private final boolean checkDuplicateSlot;
        private int lastSlot = -1;

        public InvalidMoveAndSlotCheck(String profile, String name, boolean checkDuplicateSlot) {
            this.profile = profile;
            this.name = name;
            this.checkDuplicateSlot = checkDuplicateSlot;
        }

        @Override
        public String name() {
            return name;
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
                        violations.add(new Violation(profile, name, Violation.Severity.KICK,
                                recorded.tick(), recorded.timeMs(), "non-finite position"));
                    }
                }
                if (move.hasRotation()) {
                    float yaw = move.getYRot(0.0f);
                    float pitch = move.getXRot(0.0f);
                    if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90.0f) {
                        violations.add(new Violation(profile, name, Violation.Severity.KICK,
                                recorded.tick(), recorded.timeMs(), "invalid rotation yaw=" + yaw + " pitch=" + pitch));
                    }
                }
            } else if (recorded.packet() instanceof ServerboundSetCarriedItemPacket slot) {
                int s = slot.getSlot();
                if (s < 0 || s > 8) {
                    violations.add(new Violation(profile, name, Violation.Severity.KICK,
                            recorded.tick(), recorded.timeMs(), "invalid hotbar slot=" + s));
                } else if (checkDuplicateSlot && s == lastSlot) {
                    violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                            recorded.tick(), recorded.timeMs(), "duplicate hotbar slot=" + s));
                }
                lastSlot = s;
            }
        }

        @Override
        public void reset() {
            lastSlot = -1;
        }
    }

    public static final class TimerWindowCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private final long windowMs;
        private final int maxPackets;
        private final Deque<Long> timestamps = new ArrayDeque<>();

        public TimerWindowCheck(String profile, String name, long windowMs, int maxPackets) {
            this.profile = profile;
            this.name = name;
            this.windowMs = windowMs;
            this.maxPackets = maxPackets;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundMovePlayerPacket)) {
                return;
            }
            long now = recorded.timeMs();
            timestamps.addLast(now);
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() >= windowMs) {
                timestamps.pollFirst();
            }
            if (timestamps.size() > maxPackets) {
                violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                        recorded.tick(), now,
                        "move rate exceeded: " + timestamps.size() + " packets in " + windowMs + "ms (max " + maxPackets + ")"));
            }
        }

        @Override
        public void reset() {
            timestamps.clear();
        }
    }

    public static final class ReachCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private final double maxReach;

        public ReachCheck(String profile, String name, double maxReach) {
            this.profile = profile;
            this.name = name;
            this.maxReach = maxReach;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundAttackPacket attack)) {
                return;
            }
            AABB box = session.state().targetBox(attack.entityId());
            if (box == null) {
                return;
            }
            double dist = Math.sqrt(TargetingUtil.distanceToBoxSq(session.state().eyePosition(), box));
            if (dist > maxReach) {
                violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("reach=%.4f > %.4f", dist, maxReach)));
            }
        }
    }

    public static final class DirectionAngleCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private final double maxAngleDeg;

        public DirectionAngleCheck(String profile, String name, double maxAngleDeg) {
            this.profile = profile;
            this.name = name;
            this.maxAngleDeg = maxAngleDeg;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundAttackPacket attack)) {
                return;
            }
            AABB box = session.state().targetBox(attack.entityId());
            if (box == null) {
                return;
            }
            double angle = angleToBoxDegrees(
                    session.state().eyePosition(),
                    session.state().yaw(),
                    session.state().pitch(),
                    box
            );
            if (angle > maxAngleDeg) {
                violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("angle=%.2f deg > %.2f deg", angle, maxAngleDeg)));
            }
        }
    }

    public static final class NoSwingCheck implements AntiCheatCheck {
        private final String profile;
        private final String name;
        private boolean attackedThisTick;
        private boolean swungThisTick;

        public NoSwingCheck(String profile, String name) {
            this.profile = profile;
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING) {
                return;
            }
            if (recorded.packet() instanceof ServerboundAttackPacket) {
                attackedThisTick = true;
            } else if (recorded.packet() instanceof ServerboundPunchPacket) {
                swungThisTick = true;
            }
        }

        @Override
        public void onTickEnd(HeadlessSession session, List<Violation> violations) {
            if (attackedThisTick && !swungThisTick) {
                violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                        session.tick(), session.timeMs(), "attack without swing in tick"));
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

    public static final class FabricatedPlaceCheck implements AntiCheatCheck {
        private static final double EPS = 1.0E-4;
        private final String profile;
        private final String name;

        public FabricatedPlaceCheck(String profile, String name) {
            this.profile = profile;
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void onPacket(HeadlessSession session, RecordedPacket recorded, List<Violation> violations) {
            if (recorded.origin() != TransferOrigin.OUTGOING
                    || !(recorded.packet() instanceof ServerboundUseItemOnPacket useOn)) {
                return;
            }
            BlockHitResult hit = useOn.hitResult();
            if (hit == null || hit.getBlockPos() == null || hit.getDirection() == null || hit.getLocation() == null) {
                violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(), "null block hit result"));
                return;
            }
            BlockPos pos = hit.getBlockPos();
            Direction face = hit.getDirection();
            Vec3 loc = hit.getLocation();
            if (!Double.isFinite(loc.x) || !Double.isFinite(loc.y) || !Double.isFinite(loc.z)) {
                violations.add(new Violation(profile, name, Violation.Severity.KICK,
                        recorded.tick(), recorded.timeMs(), "non-finite hit location"));
                return;
            }
            double rx = loc.x - pos.getX();
            double ry = loc.y - pos.getY();
            double rz = loc.z - pos.getZ();
            if (rx < -EPS || rx > 1.0 + EPS || ry < -EPS || ry > 1.0 + EPS || rz < -EPS || rz > 1.0 + EPS) {
                violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("out-of-bounds hit offset=(%.4f, %.4f, %.4f)", rx, ry, rz)));
                return;
            }
            boolean onFace = switch (face) {
                case DOWN -> Math.abs(ry) <= EPS;
                case UP -> Math.abs(ry - 1.0) <= EPS;
                case NORTH -> Math.abs(rz) <= EPS;
                case SOUTH -> Math.abs(rz - 1.0) <= EPS;
                case WEST -> Math.abs(rx) <= EPS;
                case EAST -> Math.abs(rx - 1.0) <= EPS;
            };
            if (!onFace) {
                violations.add(new Violation(profile, name, Violation.Severity.FLAG,
                        recorded.tick(), recorded.timeMs(),
                        String.format("hit offset not on face=%s offset=(%.4f, %.4f, %.4f)", face, rx, ry, rz)));
            }
        }
    }
}
