/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import io.netty.channel.ChannelPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.events.Events;
import combatant.client.events.impl.PacketEvent;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.player.SentPlayerInputAccess;
import combatant.client.util.proxy.ProxyNettyInstaller;

/**
 * Publishes client-connection packet events around Minecraft network handling.
 * Incoming pre-events are dispatched on the client thread before packet application
 * so cancellation remains effective; silent Blink replay is excluded from dispatch.
 * Integrated-server listeners are not included.
 */
@Mixin(Connection.class)
public class ConnectionMixin {

    @Shadow
    private static <T extends PacketListener> void genericsFtw(Packet<T> packet, PacketListener listener) {
        throw new AssertionError();
    }

    @Inject(method = "genericsFtw", at = @At("HEAD"), cancellable = true)
    private static <T extends PacketListener> void combatant$onHandlePacket(Packet<T> packet, PacketListener listener, CallbackInfo ci) {
        // This hook runs for both the client connection and the integrated server.
        // Client packet events must never be dispatched for server-side listeners.
        if (!RuntimeGate.shouldInterceptClientPackets(listener instanceof ClientPacketListener, BlinkManager.isSilentlyHandlingPackets())) {
            combatant$drainBlinkQueueWhileInactive(listener instanceof ClientPacketListener, packet);
            return;
        }

        boolean hasPreListeners = Events.BUS.hasListeners(PacketEvent.Receive.class);
        // For this intercept/schedule decision, post listeners only matter when no pre listener
        // already forces interception; the TAIL hook still re-checks post listeners before posting.
        boolean hasPostListeners = !hasPreListeners && Events.BUS.hasListeners(PacketEvent.ReceivePost.class);
        if (!hasPreListeners && !hasPostListeners) return;

        // Connection.genericsFtw is invoked by Netty before vanilla's
        // PacketUtils.ensureRunningOnSameThread call inside Packet.handle().
        // Dispatch pre-events (and any Blink flush/replay they cause) on the game
        // thread *before* applying the packet, so cancellation remains effective.
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        if (listener instanceof ClientPacketListener) {
            ClientPacketListener active = client.getConnection();
            if (active != null && active != listener) return;
        }
        if (!client.isSameThread()) {
            ClientPacketListener playListener = (ClientPacketListener) listener;
            Connection packetConnection = playListener.getConnection();
            if (packetConnection == null) return;
            ci.cancel();
            client.execute(() -> {
                // Do not process packets from a closed or replaced connection.
                // getConnection() can still be null during initial world setup;
                // in that case the listener's own connection is authoritative.
                if (!packetConnection.isConnected()
                        || packetConnection.getPacketListener() != listener) return;
                ClientPacketListener active = client.getConnection();
                if (active != null && active != listener) return;
                combatant$handlePacketUnchecked(packet, listener);
            });
            return;
        }

        if (packet instanceof ClientboundBundlePacket packs) {
            ci.cancel();
            for (Packet<?> p : packs.subPackets()) {
                combatant$handlePacketUnchecked(p, listener);
            }
        } else if (hasPreListeners) {
            PacketEvent.Receive event = new PacketEvent.Receive(packet);
            Events.BUS.post(event);
            if (event.isCancelled()) {
                ci.cancel();
            }
        }
    }

    /**
     * While the runtime is inactive no packet events fire, so queued Blink packets
     * would strand and be overtaken by newer vanilla traffic. Drain them here,
     * before the current packet is handled or sent.
     */
    @Unique
    private static void combatant$drainBlinkQueueWhileInactive(boolean clientPacketContext, Packet<?> packet) {
        if (!clientPacketContext || RuntimeGate.canRunClientLogic() || BlinkManager.isSilentlyHandlingPackets()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || !client.isSameThread() || !BlinkManager.INSTANCE.isLagging()) {
            return;
        }
        BlinkManager.INSTANCE.flushWhileInactive(packet);
    }

    @Unique
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void combatant$handlePacketUnchecked(Packet<?> packet, PacketListener listener) {
        ConnectionMixin.genericsFtw((Packet) packet, listener);
    }

    @Inject(method = "genericsFtw", at = @At("TAIL"))
    private static <T extends PacketListener> void combatant$onHandlePacketPost(Packet<T> packet, PacketListener listener, CallbackInfo ci) {
        if (!RuntimeGate.shouldInterceptClientPackets(listener instanceof ClientPacketListener, BlinkManager.isSilentlyHandlingPackets())) {
            return;
        }
        // The HEAD injection schedules subscribed packets onto this thread.
        // Do not accidentally emit post-events from Netty when subscriptions
        // change while an unsubscribed packet is being processed there.
        Minecraft client = Minecraft.getInstance();
        if (client == null || !client.isSameThread()) return;
        if (listener instanceof ClientPacketListener) {
            ClientPacketListener active = client.getConnection();
            if (active != null && active != listener) return;
        }
        if (!Events.BUS.hasListeners(PacketEvent.ReceivePost.class)) return;
        if (packet instanceof ClientboundBundlePacket packs) {
            for (Packet<?> p : packs.subPackets()) {
                PacketEvent.ReceivePost event = new PacketEvent.ReceivePost(p);
                Events.BUS.post(event);
            }
        } else {
            PacketEvent.ReceivePost event = new PacketEvent.ReceivePost(packet);
            Events.BUS.post(event);
        }
    }

    @Unique
    private boolean combatant$foreignConnection() {
        Minecraft client = Minecraft.getInstance();
        ClientPacketListener active = client != null ? client.getConnection() : null;
        return active != null && active.getConnection() != (Connection) (Object) this;
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void combatant$onSendPacketPre(Packet<?> packet, CallbackInfo ci) {
        if (combatant$foreignConnection()) return;
        if (!RuntimeGate.shouldInterceptClientPackets(
                ((Connection) (Object) this).getReceiving() == PacketFlow.CLIENTBOUND,
                BlinkManager.isSilentlyHandlingPackets())) {
            combatant$drainBlinkQueueWhileInactive(((Connection) (Object) this).getReceiving() == PacketFlow.CLIENTBOUND, packet);
            return;
        }
        if (!Events.BUS.hasListeners(PacketEvent.Send.class)) return;
        PacketEvent.Send event = new PacketEvent.Send(packet);
        Events.BUS.post(event);
        if (event.isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("RETURN"))
    private void combatant$onSendPacketPost(Packet<?> packet, CallbackInfo ci) {
        if (combatant$foreignConnection()) return;
        if (packet instanceof ServerboundPlayerInputPacket(Input input)) {
            Minecraft client = Minecraft.getInstance();
            if (client != null && client.player instanceof SentPlayerInputAccess access) {
                access.combatant$noteDeliveredInput(input);
            }
        }
        if (!RuntimeGate.shouldInterceptClientPackets(
                ((Connection) (Object) this).getReceiving() == PacketFlow.CLIENTBOUND,
                BlinkManager.isSilentlyHandlingPackets())) {
            return;
        }
        if (!Events.BUS.hasListeners(PacketEvent.SendPost.class)) return;
        PacketEvent.SendPost event = new PacketEvent.SendPost(packet);
        Events.BUS.post(event);
    }

    @Inject(method = "configurePacketHandler", at = @At("HEAD"))
    private void combatant$installProxyHandler(ChannelPipeline pipeline, CallbackInfo ci) {
        ProxyNettyInstaller.install(pipeline);
    }


}
