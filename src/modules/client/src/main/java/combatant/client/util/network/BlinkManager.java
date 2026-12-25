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
import combatant.client.events.EventBus;
import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.events.impl.BlinkPacketEvent;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.combat.SprintController;
import combatant.client.util.player.inventory.PacketWindow;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Arbitrates packet deferral for Blink, backtrack and fake-lag consumers.
 * Queued packets retain their direction and belong to a single play connection and world;
 * incoming packets are handled on the client thread. Silently replayed packets bypass
 * the ordinary packet event path to prevent re-queuing.
 */
public final class BlinkManager {
    public static final BlinkManager INSTANCE = new BlinkManager();

    private static final ThreadLocal<Boolean> SILENT_PACKET_HANDLING = ThreadLocal.withInitial(() -> false);
    /*
     * The former base PacketEvent handler ran after every concrete PacketEvent handler.
     * Keep the relocated exact handlers below Velocity's (-20003) and below the current
     * minimum concrete priority (-20002, AttributeSwap) so ordering is unchanged.
     */
    private static final int PACKET_EVENT_PRIORITY = -20004;
    private static final String BLINK_MODULE_ID = "blink";
    private static final String VELOCITY_MODULE_ID = "velocity";

    private final ConcurrentLinkedQueue<PacketSnapshot> packetQueue = new ConcurrentLinkedQueue<>();
    private final Object packetListener = new PacketEventHandlers();
    private final Consumer<PacketSnapshot> testReplayer;
    private final BooleanSupplier externalConsumerGate;
    private Connection queueConnection;

    private BlinkManager() {
        this(null, BlinkManager::isLagConsumerModuleActive);
    }

    BlinkManager(Consumer<PacketSnapshot> testReplayer) {
        this(testReplayer, BlinkManager::isLagConsumerModuleActive);
    }

    BlinkManager(Consumer<PacketSnapshot> testReplayer, BooleanSupplier externalConsumerGate) {
        this.testReplayer = testReplayer;
        this.externalConsumerGate = externalConsumerGate != null ? externalConsumerGate : () -> false;
    }

    public static BlinkManager createForTesting(Consumer<PacketSnapshot> testReplayer) {
        return new BlinkManager(testReplayer);
    }

    /**
     * Registers the packet-lag packet handlers behind a consumer/queue gate. Core tick and
     * world-change handlers stay registered directly on this instance and remain active.
     */
    public void registerPacketHandlers(EventBus bus) {
        if (bus == null) {
            return;
        }
        bus.register(packetListener, this, this::isPacketInterceptionActive, null, FailureBoundary.ISOLATE);
    }

    /**
     * Returns whether any consumer needs packet interception or queued traffic still needs
     * draining. EventBus evaluates this gate for dispatch and hasListeners.
     */
    public boolean isPacketInterceptionActive() {
        return isLagging()
                || FakeLagController.INSTANCE.isEnabled()
                || BacktrackController.INSTANCE.isEnabled()
                || externalConsumerGate.getAsBoolean();
    }

    private static boolean isLagConsumerModuleActive() {
        return isModuleEnabled(BLINK_MODULE_ID) || isModuleEnabled(VELOCITY_MODULE_ID);
    }

    private static boolean isModuleEnabled(String moduleId) {
        Module module = ModuleManager.get(moduleId);
        return module != null && module.isEnabled();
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
            var level = client.level;
            client.execute(() -> {
                if (client.level == level && connection() == currentConnection) {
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

    private boolean hasOpenConnection() {
        Connection current = connection();
        trackConnection(current != null && current.isConnected() ? current : null);
        return queueConnection != null;
    }

    void trackConnection(Connection current) {
        if (current == null || current != queueConnection) {
            packetQueue.clear();
            queueConnection = current;
        }
    }

    @EventHandler(priority = Integer.MAX_VALUE)
    public void onWorldChange(WorldChangeEvent event) {
        trackConnection(null);
    }

    private boolean endSessionIfNeeded(Packet<?> packet) {
        if (packet instanceof ClientboundDisconnectPacket || packet instanceof ClientboundLoginDisconnectPacket
                || packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundLoginPacket
                || packet instanceof ClientboundStartConfigurationPacket) {
            trackConnection(null);
            return true;
        }
        return false;
    }

    public void flushWhileInactive(Packet<?> packet) {
        if (endSessionIfNeeded(packet)) return;
        if (shouldFlushAndPass(packet, TransferOrigin.INCOMING)) discardOutgoing();
        flush(snapshot -> true);
    }

    void discardOutgoing() {
        packetQueue.removeIf(snapshot -> snapshot.origin() == TransferOrigin.OUTGOING);
    }

    public static boolean isCorrection(Packet<?> packet) {
        return packet instanceof ClientboundPlayerPositionPacket
                || packet instanceof ClientboundPlayerRotationPacket
                || packet instanceof ClientboundMoveVehiclePacket;
    }

    /** Slot, container, dig/use-action and command transactions must never be replayed behind delayed movement. */
    public static boolean isOrderingSensitiveOutgoingPacket(Packet<?> packet) {
        return packet instanceof ServerboundContainerClickPacket
                || packet instanceof ServerboundContainerClosePacket
                || packet instanceof ServerboundSetCarriedItemPacket
                || packet instanceof ServerboundPlayerActionPacket
                || packet instanceof ServerboundPlayerCommandPacket;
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
                || packet instanceof ClientboundOpenScreenPacket
                || packet instanceof ClientboundContainerClosePacket
                || packet instanceof ClientboundContainerSetContentPacket
                || packet instanceof ClientboundContainerSetSlotPacket
                || isPlayerHurtSound(packet);
    }

    private static boolean isPlayerHurtSound(Packet<?> packet) {
        return packet instanceof ClientboundSoundPacket sound && sound.getSound().value() == SoundEvents.PLAYER_HURT
                || packet instanceof ClientboundSoundEntityPacket entitySound
                && entitySound.getSound().value() == SoundEvents.PLAYER_HURT;
    }

    private static boolean shouldFlushAndPass(Packet<?> packet, TransferOrigin origin) {
        return origin == TransferOrigin.INCOMING && (isCorrection(packet)
                || packet instanceof ClientboundSetHealthPacket health && health.getHealth() <= 0.0f);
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
        if (!hasOpenConnection()) return;

        if (fireEvent(null, TransferOrigin.OUTGOING) == Action.FLUSH) {
            flush(TransferOrigin.OUTGOING);
        }
        if (fireEvent(null, TransferOrigin.INCOMING) == Action.FLUSH) {
            flush(TransferOrigin.INCOMING);
        }
    }

    private final class PacketEventHandlers {
        @EventHandler(priority = PACKET_EVENT_PRIORITY)
        void onPacketSend(PacketEvent.Send event) {
            handlePacketEvent(event);
        }

        @EventHandler(priority = PACKET_EVENT_PRIORITY)
        void onPacketReceive(PacketEvent.Receive event) {
            handlePacketEvent(event);
        }
    }

    private void handlePacketEvent(PacketEvent event) {
        if (event == null || event.isCancelled() || !event.isOriginal()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread() || !hasOpenConnection()) return;
        TransferOrigin origin = event.getOrigin();
        if (origin == null) {
            return;
        }

        Packet<?> packet = event.getPacket();
        if (endSessionIfNeeded(packet)) return;
        Action action = fireEvent(packet, origin);
        boolean flushAndPass = shouldFlushAndPass(packet, origin);
        if (action == Action.FLUSH || flushAndPass) {
            if (flushAndPass) discardOutgoing();
            flush(origin);
            return;
        }
        if (action == Action.PASS) {
            flushQueuedTransactionBarrier(packet, origin);
            return;
        }
        boolean orderingSensitive = origin == TransferOrigin.OUTGOING
                && isOrderingSensitiveOutgoingPacket(packet);
        if (shouldAlwaysPass(packet) || orderingSensitive) {
            if (orderingSensitive) {
                // Inventory/slot/command transactions stay on the normal send path so their
                // ordering bookkeeping runs and they cannot be replayed after a movement burst.
                flush(origin);
            } else {
                flushQueuedTransactionBarrier(packet, origin);
            }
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

    public boolean hasQueuedOutgoing() {
        for (PacketSnapshot snapshot : packetQueue) {
            if (snapshot.origin() == TransferOrigin.OUTGOING) {
                return true;
            }
        }
        return false;
    }

    public int queuedOutgoingMoveCount() {
        int count = 0;
        for (PacketSnapshot snapshot : packetQueue) {
            if (snapshot.origin() == TransferOrigin.OUTGOING
                    && snapshot.packet() instanceof ServerboundMovePlayerPacket) {
                count++;
            }
        }
        return count;
    }

    /** True while an outgoing packet of the given type is still held in the delay queue. */
    public boolean hasQueuedOutgoingPacket(Class<? extends Packet<?>> packetClass) {
        if (packetClass == null) return false;
        for (PacketSnapshot snapshot : packetQueue) {
            if (snapshot.origin() == TransferOrigin.OUTGOING && packetClass.isInstance(snapshot.packet())) {
                return true;
            }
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

    public void flushOutgoingMovePackets(int movePacketCount) {
        if (movePacketCount <= 0) {
            return;
        }
        int counter = 0;
        var iterator = packetQueue.iterator();
        while (iterator.hasNext()) {
            PacketSnapshot snapshot = iterator.next();
            if (snapshot.origin() != TransferOrigin.OUTGOING) {
                continue;
            }
            boolean move = snapshot.packet() instanceof ServerboundMovePlayerPacket;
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
        // Disable and explicit flushes can run before the next tick sees a reconnect.
        if (queueConnection == null || queueConnection != connection() || !queueConnection.isConnected()) return;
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
