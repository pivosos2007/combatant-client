/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.events.Events;
import combatant.client.events.impl.ClientMovePacketRewriteEvent;
import combatant.client.events.impl.ResourcePackPushEvent;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerImplMixin {

    @Final
    @Shadow
    protected Connection connection;

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void combatant$flightSendPacket(Packet<?> packet, CallbackInfo ci) {
        if (!((Object) this instanceof ClientPacketListener)) return;
        if (!(packet instanceof ServerboundMovePlayerPacket move)) return;
        if (!Events.BUS.hasListeners(ClientMovePacketRewriteEvent.class)) return;
        ServerboundMovePlayerPacket replacement =
                Events.BUS.post(new ClientMovePacketRewriteEvent(move)).getReplacement();
        if (replacement != null && replacement != move) {
            ci.cancel();
            connection.send(replacement);
        }
    }

    @Inject(method = "handleResourcePackPush", at = @At("HEAD"), cancellable = true)
    private void combatant$spoofResourcePack(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        if (Events.BUS.post(new ResourcePackPushEvent(packet, connection)).isCancelled()) {
            ci.cancel();
        }
    }
}
