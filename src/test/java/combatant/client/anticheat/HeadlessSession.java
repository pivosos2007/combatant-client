/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.util.network.TransferOrigin;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * Deterministic, zero-GPU, zero-wall-clock headless Minecraft packet & physics session
 * driving attached {@link AntiCheatProfile}s.
 */
public final class HeadlessSession {
    public static final long DEFAULT_TICK_INTERVAL_MS = 50L;

    private final VirtualPlayerState state = new VirtualPlayerState();
    private final VanillaPhysicsStepper physics = new VanillaPhysicsStepper();
    private final List<RecordedPacket> history = new ArrayList<>();
    private final Deque<Integer> pendingTransactions = new ArrayDeque<>();
    private final Deque<Long> pendingKeepAlives = new ArrayDeque<>();
    private final List<AntiCheatProfile> profiles = new ArrayList<>();
    private final List<Violation> violations = new ArrayList<>();

    private long tick;
    private long timeMs;
    private long tickIntervalMs = DEFAULT_TICK_INTERVAL_MS;
    private int sequence;
    private PacketPhase currentPhase = PacketPhase.PRE_MOVE;

    private Vec3 lastExpectedPos;
    private boolean hasExpectedPos;
    private boolean hadMovePacket;

    public HeadlessSession(List<AntiCheatProfile> profiles) {
        if (profiles != null) {
            this.profiles.addAll(profiles);
        }
        for (AntiCheatProfile profile : this.profiles) {
            profile.reset();
        }
    }

    public static ServerboundPlayerCommandPacket playerCommand(
            int entityId,
            ServerboundPlayerCommandPacket.Action action
    ) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeVarInt(entityId);
            buf.writeEnum(action);
            buf.writeVarInt(0);
            return ServerboundPlayerCommandPacket.STREAM_CODEC.decode(buf);
        } finally {
            buf.release();
        }
    }

    public VirtualPlayerState state() {
        return state;
    }

    public VanillaPhysicsStepper physics() {
        return physics;
    }

    public List<RecordedPacket> history() {
        return Collections.unmodifiableList(history);
    }

    public Deque<Integer> pendingTransactions() {
        return pendingTransactions;
    }

    public Deque<Long> pendingKeepAlives() {
        return pendingKeepAlives;
    }

    public List<Violation> violations() {
        return Collections.unmodifiableList(violations);
    }

    public long tick() {
        return tick;
    }

    public long timeMs() {
        return timeMs;
    }

    public long tickIntervalMs() {
        return tickIntervalMs;
    }

    public void setTickIntervalMs(long tickIntervalMs) {
        this.tickIntervalMs = Math.max(1L, tickIntervalMs);
    }

    public PacketPhase currentPhase() {
        return currentPhase;
    }

    public Vec3 lastExpectedPosition() {
        return lastExpectedPos;
    }

    public boolean hasExpectedPosition() {
        return hasExpectedPos;
    }

    public boolean hadMovePacket() {
        return hadMovePacket;
    }

    public void advanceTimeMs(long deltaMs) {
        this.timeMs += Math.max(0L, deltaMs);
    }

    public void advanceTick() {
        for (AntiCheatProfile profile : profiles) {
            profile.onTickEnd(this, violations);
        }
        state.decrementKnockbackTicks();
        tick++;
        timeMs += tickIntervalMs;
        currentPhase = PacketPhase.PRE_MOVE;
        hasExpectedPos = false;
        lastExpectedPos = null;
    }

    public void receivePacket(Packet<?> packet) {
        if (packet == null) {
            return;
        }
        if (packet instanceof ClientboundPingPacket ping) {
            pendingTransactions.addLast(ping.getId());
        } else if (packet instanceof ClientboundKeepAlivePacket keepAlive) {
            pendingKeepAlives.addLast(keepAlive.getId());
        } else if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == state.entityId()) {
            state.setPendingKnockback(motion.movement(), 10);
            physics.applyKnockback(motion.movement());
        } else if (packet instanceof ClientboundPlayerPositionPacket) {
            state.setPendingTeleport(true);
        }

        RecordedPacket recorded = new RecordedPacket(
                packet,
                TransferOrigin.INCOMING,
                tick,
                timeMs,
                PacketPhase.INCOMING,
                sequence++
        );
        history.add(recorded);
        for (AntiCheatProfile profile : profiles) {
            profile.onPacket(this, recorded, violations);
        }
    }

    public void sendPacket(Packet<?> packet) {
        if (packet == null) {
            return;
        }
        PacketPhase phase;
        if (packet instanceof ServerboundMovePlayerPacket) {
            phase = PacketPhase.MOVE;
        } else if (packet instanceof ServerboundClientTickEndPacket) {
            phase = PacketPhase.TICK_END;
        } else {
            phase = currentPhase;
        }

        if (packet instanceof ServerboundMovePlayerPacket move) {
            double nextX = move.hasPosition() ? move.getX(state.position().x) : state.position().x;
            double nextY = move.hasPosition() ? move.getY(state.position().y) : state.position().y;
            double nextZ = move.hasPosition() ? move.getZ(state.position().z) : state.position().z;
            float nextYaw = move.hasRotation() ? move.getYRot(state.yaw()) : state.yaw();
            float nextPitch = move.hasRotation() ? move.getXRot(state.pitch()) : state.pitch();

            Vec3 prevPos = state.position();
            Vec3 nextPos = new Vec3(nextX, nextY, nextZ);
            state.setPosition(nextPos);
            if (Double.isFinite(nextX) && Double.isFinite(nextY) && Double.isFinite(nextZ)
                    && Double.isFinite(prevPos.x) && Double.isFinite(prevPos.y) && Double.isFinite(prevPos.z)) {
                state.setVelocity(nextPos.subtract(prevPos));
            }
            if (move.hasRotation()) {
                state.setYaw(nextYaw);
                state.setPitch(nextPitch);
            }
            state.setOnGround(move.isOnGround());
            state.setAirTicks(move.isOnGround() ? 0 : state.airTicks() + 1);
            hadMovePacket = true;
        }

        RecordedPacket recorded = new RecordedPacket(
                packet,
                TransferOrigin.OUTGOING,
                tick,
                timeMs,
                phase,
                sequence++
        );
        history.add(recorded);

        for (AntiCheatProfile profile : profiles) {
            profile.onPacket(this, recorded, violations);
        }

        if (packet instanceof ServerboundMovePlayerPacket) {
            currentPhase = PacketPhase.POST_MOVE;
            state.setPendingTeleport(false);
        } else if (packet instanceof ServerboundClientTickEndPacket) {
            currentPhase = PacketPhase.TICK_END;
        } else if (packet instanceof ServerboundPlayerCommandPacket cmd) {
            switch (cmd.getAction()) {
                case START_SPRINTING -> state.setSprinting(true);
                case STOP_SPRINTING -> state.setSprinting(false);
                default -> {
                }
            }
        } else if (packet instanceof ServerboundPlayerInputPacket inputPacket) {
            state.setSneaking(inputPacket.input().shift());
        } else if (packet instanceof ServerboundSetCarriedItemPacket slot) {
            state.setSelectedSlot(slot.getSlot());
        } else if (packet instanceof ServerboundPongPacket pong) {
            if (!pendingTransactions.isEmpty() && pendingTransactions.peekFirst() == pong.getId()) {
                pendingTransactions.pollFirst();
            } else {
                pendingTransactions.remove(pong.getId());
            }
        } else if (packet instanceof ServerboundKeepAlivePacket ka) {
            if (!pendingKeepAlives.isEmpty() && pendingKeepAlives.peekFirst() == ka.getId()) {
                pendingKeepAlives.pollFirst();
            } else {
                pendingKeepAlives.remove(ka.getId());
            }
        }
    }

    public void sendMove(Vec3 pos, float yaw, float pitch, boolean onGround) {
        sendPacket(new ServerboundMovePlayerPacket.PosRot(pos.x, pos.y, pos.z, yaw, pitch, onGround, false));
    }

    public int sendServerPing(TransactionIdGenerator generator) {
        int id = generator.nextId();
        receivePacket(new ClientboundPingPacket(id));
        return id;
    }

    public void sendPong(int id) {
        sendPacket(new ServerboundPongPacket(id));
    }

    public void sendServerKeepAlive(long id) {
        receivePacket(new ClientboundKeepAlivePacket(id));
    }

    public void sendKeepAlive(long id) {
        sendPacket(new ServerboundKeepAlivePacket(id));
    }

    public void sendSprint(boolean start) {
        sendPacket(playerCommand(
                state.entityId(),
                start ? ServerboundPlayerCommandPacket.Action.START_SPRINTING
                        : ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
        ));
    }

    public void sendSneak(boolean start) {
        sendPacket(new ServerboundPlayerInputPacket(
                new Input(false, false, false, false, false, start, state.sprinting())
        ));
    }

    public void sendAttack(int targetId, boolean withSwing) {
        sendPacket(new ServerboundAttackPacket(targetId));
        if (withSwing) {
            sendPacket(ServerboundPunchPacket.INSTANCE);
        }
    }

    public void sendSlot(int slot) {
        sendPacket(new ServerboundSetCarriedItemPacket(slot));
    }

    public VanillaPhysicsStepper.StepResult stepVanillaMovement(
            float forward,
            float sideways,
            boolean jump,
            boolean sneak,
            boolean sprint,
            float yaw,
            float pitch
    ) {
        VanillaPhysicsStepper.StepResult step = physics.step(forward, sideways, jump, sneak, sprint, yaw);
        this.lastExpectedPos = step.position();
        this.hasExpectedPos = true;
        sendMove(step.position(), yaw, pitch, step.onGround());
        sendPacket(ServerboundClientTickEndPacket.INSTANCE);
        return step;
    }

    public AuditReport toReport() {
        return new AuditReport(tick, history.size(), violations);
    }
}
