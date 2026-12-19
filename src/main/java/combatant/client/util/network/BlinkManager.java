/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.network.protocol.status.ServerboundStatusRequestPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.events.impl.BlinkPacketEvent;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.util.combat.SprintController;
import combatant.client.util.player.inventory.PacketWindow;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.Predicate;
import combatant.client.runtime.RuntimeGate;

/**
 * Arbitrates packet deferral for Blink, backtrack and fake-lag consumers.
 * Queued packets retain their direction and are replayed against the current connection;
 * incoming packets are handled on the client thread. Silently replayed packets bypass
 * the ordinary packet event path to prevent re-queuing.
 */
public final class BlinkManager {
    public static final BlinkManager INSTANCE = new BlinkManager();

    private static final ThreadLocal<Boolean> SILENT_PACKET_HANDLING = ThreadLocal.withInitial(() -> false);

    private final ConcurrentLinkedQueue<PacketSnapshot> packetQueue = new ConcurrentLinkedQueue<>();
    private final Consumer<PacketSnapshot> testReplayer;

    private BlinkManager() {
        this.testReplayer = null;
    }

    BlinkManager(Consumer<PacketSnapshot> testReplayer) {
        this.testReplayer = testReplayer;
    }

    public static BlinkManager createForTesting(Consumer<PacketSnapshot> testReplayer) {
        return new BlinkManager(testReplayer);
    }

    public void enqueueForTesting(PacketSnapshot snapshot) {
        enqueueForTest(snapshot);
    }

    public static boolean shouldAlwaysPassPacket(Packet<?> packet) {
        return shouldAlwaysPass(packet);
    }

    public static boolean isSilentlyHandlingPackets() {
        return SILENT_PACKET_HANDLING.get();
    }

    private static void runSilently(Runnable action) {
        boolean previous = SILENT_PACKET_HANDLING.get();
        SILENT_PACKET_HANDLING.set(true);
        try {
            action.run();
        } finally {
            SILENT_PACKET_HANDLING.set(previous);
        }
    }

    private static void sendPacketSilently(Packet<?> packet) {
        Connection connection = connection();
        if (connection != null && connection.isConnected()) {
            connection.send(packet);
            if (packet instanceof ServerboundMovePlayerPacket) {
                PacketWindow.INSTANCE.noteReplayedMovement();
            } else if (packet instanceof ServerboundPlayerCommandPacket command) {
                SprintController.INSTANCE.noteSentPlayerCommand(command);
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void handlePacketSilently(Packet<?> packet) {
        Minecraft client = Minecraft.getInstance();
        Connection currentConnection = connection();
        if (currentConnection == null || !currentConnection.isConnected()) {
            return;
        }

        if (!client.isSameThread()) {
            // flush() is public; callers outside the game thread must never replay
            // clientbound packets on Netty (PacketUtils would reschedule and throw).
            client.execute(() -> {
                if (connection() == currentConnection) {
                    runSilently(() -> handlePacketSilently(packet));
                }
            });
            return;
        }

        PacketListener listener = currentConnection.getPacketListener();
        if (listener != null && connection() == currentConnection) {
            ((Packet) packet).handle(listener);
        }
    }

    private static Connection connection() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener networkHandler = mc != null ? mc.getConnection() : null;
        return networkHandler != null ? networkHandler.getConnection() : null;
    }

    private static boolean hasOpenConnection() {
        Connection connection = connection();
        return connection != null && connection.isConnected();
    }

    static boolean shouldAlwaysPass(Packet<?> packet) {
        return packet instanceof ClientIntentionPacket
                || packet instanceof ServerboundStatusRequestPacket
                || packet instanceof ServerboundPingRequestPacket
                || packet instanceof ServerboundChatPacket
                || packet instanceof ServerboundChatCommandPacket
                || packet instanceof ClientboundPingPacket
                || packet instanceof ServerboundPongPacket
                // Never buffer a selected-hotbar change behind movement. The
                // InventorySwap guard defers it until queued movement is flushed.
                || packet instanceof ServerboundSetCarriedItemPacket
                || packet instanceof ClientboundKeepAlivePacket
                || packet instanceof ServerboundKeepAlivePacket
                || packet instanceof ServerboundAcceptTeleportationPacket
                || packet instanceof ServerboundChunkBatchReceivedPacket
                || packet instanceof ServerboundConfigurationAcknowledgedPacket
                || packet instanceof ServerboundChatAckPacket
                || packet instanceof ClientboundSystemChatPacket
                || packet instanceof ServerboundResourcePackPacket
                || isPlayerHurtSound(packet);
    }

    private static boolean isPlayerHurtSound(Packet<?> packet) {
        return packet instanceof ClientboundSoundPacket sound && sound.getSound().value() == SoundEvents.PLAYER_HURT
                || packet instanceof ClientboundSoundEntityPacket entitySound
                && entitySound.getSound().value() == SoundEvents.PLAYER_HURT;
    }

    private static boolean shouldFlushAndPass(Packet<?> packet, TransferOrigin origin) {
        if (packet instanceof ClientboundPlayerPositionPacket
                || packet instanceof ClientboundDisconnectPacket
                || packet instanceof ClientboundLoginDisconnectPacket) {
            return true;
        }
        return origin == TransferOrigin.INCOMING
                && packet instanceof ClientboundSetHealthPacket health
                && health.getHealth() <= 0.0f;
    }

    /**
     * Returns the live queue shared by packet-delay consumers, not a defensive snapshot.
     * Callers modifying it must account for concurrent event delivery and flushes.
     */
    public ConcurrentLinkedQueue<PacketSnapshot> getPacketQueue() {
        return packetQueue;
    }

    public boolean isLagging() {
        return !packetQueue.isEmpty();
    }

    /**
     * Reconstructs queued outgoing position packets in order, using the current player
     * coordinates for omitted packet axes. The result excludes non-position packets.
     */
    public List<Vec3> getQueuedMovePositions() {
        List<Vec3> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        double currentX = mc != null && mc.player != null ? mc.player.getX() : 0.0;
        double currentY = mc != null && mc.player != null ? mc.player.getY() : 0.0;
        double currentZ = mc != null && mc.player != null ? mc.player.getZ() : 0.0;

        for (PacketSnapshot snapshot : packetQueue) {
            if (snapshot.packet() instanceof ServerboundMovePlayerPacket move && move.hasPosition()) {
                currentX = move.getX(currentX);
                currentY = move.getY(currentY);
                currentZ = move.getZ(currentZ);
                out.add(new Vec3(currentX, currentY, currentZ));
            }
        }
        return out;
    }

    @EventHandler(priority = -10000)
    public void onTick(GameTickEvent event) {
        if (!hasOpenConnection()) {
            packetQueue.clear();
            return;
        }

        if (fireEvent(null, TransferOrigin.OUTGOING) == Action.FLUSH) {
            flush(TransferOrigin.OUTGOING);
        }
        if (fireEvent(null, TransferOrigin.INCOMING) == Action.FLUSH) {
            flush(TransferOrigin.INCOMING);
        }
    }

    @EventHandler(priority = -10000)
    public void onPacket(PacketEvent event) {
        // PacketEvent is also the base class of SendPost/ReceivePost. Those packets
        // have already been processed and must never be queued or replayed again.
        if (event == null || event.isCancelled() || !event.isOriginal()
                || !(event instanceof PacketEvent.Send || event instanceof PacketEvent.Receive)) {
            return;
        }
        if (!hasOpenConnection()) {
            if (!packetQueue.isEmpty()) packetQueue.clear();
            return;
        }
        TransferOrigin origin = event.getOrigin();
        if (origin == null) {
            return;
        }

        Packet<?> packet = event.getPacket();
        Action action = fireEvent(packet, origin);
        if (action == Action.FLUSH) {
            flush(origin);
            return;
        }
        if (action == Action.PASS || shouldAlwaysPass(packet)) {
            flushQueuedTransactionBarrier(packet, origin);
            return;
        }
        if (shouldFlushAndPass(packet, origin)) {
            flush(origin);
            return;
        }

        event.cancel();
        packetQueue.add(new PacketSnapshot(packet, origin, System.currentTimeMillis()));
    }

    public void flushQueuedTransactionBarrier(Packet<?> passingPacket, TransferOrigin origin) {
        if (passingPacket instanceof ClientboundPingPacket && origin == TransferOrigin.INCOMING) {
            flush(snapshot -> snapshot.origin() == TransferOrigin.INCOMING
                    && snapshot.packet() instanceof ClientboundPingPacket);
        } else if (passingPacket instanceof ServerboundPongPacket && origin == TransferOrigin.OUTGOING) {
            flush(snapshot -> snapshot.origin() == TransferOrigin.OUTGOING
                    && snapshot.packet() instanceof ServerboundPongPacket);
        } else if (passingPacket instanceof ClientboundKeepAlivePacket && origin == TransferOrigin.INCOMING) {
            flush(snapshot -> snapshot.origin() == TransferOrigin.INCOMING
                    && snapshot.packet() instanceof ClientboundKeepAlivePacket);
        } else if (passingPacket instanceof ServerboundKeepAlivePacket && origin == TransferOrigin.OUTGOING) {
            flush(snapshot -> snapshot.origin() == TransferOrigin.OUTGOING
                    && snapshot.packet() instanceof ServerboundKeepAlivePacket);
        }
    }

    public void flush(TransferOrigin origin) {
        flush(snapshot -> snapshot.origin() == origin);
    }

    /** A held-slot change must not overtake movement packets delayed by Blink/FakeLag. */
    public boolean hasQueuedOutgoingMovement() {
        for (PacketSnapshot snapshot : packetQueue) {
            if (snapshot.origin() == TransferOrigin.OUTGOING
                    && snapshot.packet() instanceof ServerboundMovePlayerPacket) return true;
        }
        return false;
    }

    public void sendSilently(Packet<?> packet) {
        if (packet == null) {
            return;
        }
        runSilently(() -> sendPacketSilently(packet));
    }

    /**
     * Removes matching snapshots and replays each in its original direction.
     * Incoming replay is rescheduled onto the client thread when necessary.
     *
     * @param flushWhen selects which queued packets are released
     */
    public void flush(Predicate<PacketSnapshot> flushWhen) {
        if (flushWhen == null) {
            return;
        }

        var iterator = packetQueue.iterator();
        while (iterator.hasNext()) {
            PacketSnapshot snapshot = iterator.next();
            if (!flushWhen.test(snapshot)) {
                continue;
            }
            // Replay before removal: if replay throws, this and later snapshots stay queued.
            replaySnapshot(snapshot);
            iterator.remove();
        }
    }

    public void flushMovePackets(int movePacketCount) {
        if (movePacketCount <= 0) {
            return;
        }
        int counter = 0;
        var iterator = packetQueue.iterator();
        while (iterator.hasNext()) {
            PacketSnapshot snapshot = iterator.next();
            boolean move = snapshot.packet() instanceof ServerboundMovePlayerPacket movePacket && movePacket.hasPosition();
            replaySnapshot(snapshot);
            iterator.remove();
            if (move) {
                counter++;
                if (counter >= movePacketCount) {
                    break;
                }
            }
        }
    }

    public void cancelOutgoingMovement() {
        Minecraft mc = Minecraft.getInstance();
        List<Vec3> positions = getQueuedMovePositions();
        if (mc != null && mc.player != null && !positions.isEmpty()) {
            mc.player.setPos(positions.get(0));
        }

        var iterator = packetQueue.iterator();
        while (iterator.hasNext()) {
            PacketSnapshot snapshot = iterator.next();
            boolean drop = snapshot.origin() == TransferOrigin.OUTGOING
                    && snapshot.packet() instanceof ServerboundMovePlayerPacket;
            if (!drop) {
                replaySnapshot(snapshot);
            }
            iterator.remove();
        }
    }

    /**
     * Tests the age of the oldest queued packet, regardless of direction.
     * An empty queue always returns {@code false}.
     *
     * @param delayMs elapsed time in milliseconds
     */
    public boolean isAboveTime(long delayMs) {
        PacketSnapshot first = packetQueue.peek();
        return first != null && System.currentTimeMillis() - first.timestamp() >= delayMs;
    }

    public boolean isAboveTime(long delayMs, TransferOrigin origin) {
        if (origin == null) {
            return isAboveTime(delayMs);
        }
        long now = System.currentTimeMillis();
        for (PacketSnapshot snapshot : packetQueue) {
            if (snapshot.origin() == origin) {
                return now - snapshot.timestamp() >= delayMs;
            }
        }
        return false;
    }

    void enqueueForTest(PacketSnapshot snapshot) {
        if (snapshot != null) {
            packetQueue.add(snapshot);
        }
    }

    int queueSizeForTest() {
        return packetQueue.size();
    }

    private void replaySnapshot(PacketSnapshot snapshot) {
        if (testReplayer != null) {
            testReplayer.accept(snapshot);
            return;
        }
        flushSnapshot(snapshot);
    }

    public <T extends Packet<?>> void rewrite(Class<T> packetClass, Consumer<T> action) {
        if (packetClass == null || action == null) {
            return;
        }
        for (PacketSnapshot snapshot : packetQueue) {
            if (packetClass.isInstance(snapshot.packet())) {
                action.accept(packetClass.cast(snapshot.packet()));
            }
        }
    }

    private Action fireEvent(Packet<?> packet, TransferOrigin origin) {
        BlinkPacketEvent event = new BlinkPacketEvent(packet, origin);
        Events.BUS.post(event);
        return event.getAction();
    }

    private void flushSnapshot(PacketSnapshot snapshot) {
        if (snapshot == null || snapshot.packet() == null) {
            return;
        }
        runSilently(() -> {
            if (snapshot.origin() == TransferOrigin.OUTGOING) {
                sendPacketSilently(snapshot.packet());
            } else {
                handlePacketSilently(snapshot.packet());
            }
        });
    }

    public enum Action {
        FLUSH(0),
        PASS(1),
        QUEUE(2);

        private final int priority;

        Action(int priority) {
            this.priority = priority;
        }

        public int getPriority() {
            return priority;
        }
    }
}
