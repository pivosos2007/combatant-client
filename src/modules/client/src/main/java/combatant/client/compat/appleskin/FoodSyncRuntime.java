/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;

import java.util.concurrent.atomic.AtomicBoolean;

public final class FoodSyncRuntime {
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean();

    private FoodSyncRuntime() { }

    public static void init() {
        if (!INITIALIZED.compareAndSet(false, true)) return;
        PayloadTypeRegistry.clientboundPlay().register(SaturationSyncPayload.ID, SaturationSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExhaustionSyncPayload.ID, ExhaustionSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                NaturalRegenerationSyncPayload.ID, NaturalRegenerationSyncPayload.CODEC);

        ClientPlayNetworking.registerGlobalReceiver(SaturationSyncPayload.ID, (payload, context) -> {
            Minecraft client = context.client();
            LocalPlayer player = context.player();
            ClientPacketListener connection = client.getConnection();
            if (player == null || connection == null) return;
            float raw = payload.saturation();
            client.execute(() -> {
                if (client.getConnection() != connection || client.player != player) return;
                if (FoodSyncClient.observePlayer(player)) FoodHudOverlay.INSTANCE.reset();
                FoodSyncClient.applySaturation(player.getFoodData(), raw);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(ExhaustionSyncPayload.ID, (payload, context) -> {
            Minecraft client = context.client();
            LocalPlayer player = context.player();
            ClientPacketListener connection = client.getConnection();
            if (player == null || connection == null) return;
            FoodData foodData = player.getFoodData();
            if (!(foodData instanceof FoodExhaustionAccess access)) return;
            float raw = payload.exhaustion();
            client.execute(() -> {
                if (client.getConnection() != connection || client.player != player) return;
                if (FoodSyncClient.observePlayer(player)) FoodHudOverlay.INSTANCE.reset();
                FoodSyncClient.applyExhaustion(access, raw);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(NaturalRegenerationSyncPayload.ID, (payload, context) -> {
            Minecraft client = context.client();
            LocalPlayer player = context.player();
            ClientPacketListener connection = client.getConnection();
            if (player == null || connection == null) return;
            boolean value = payload.naturalRegeneration();
            client.execute(() -> {
                if (client.getConnection() != connection || client.player != player) return;
                if (FoodSyncClient.observePlayer(player)) FoodHudOverlay.INSTANCE.reset();
                FoodSyncClient.applyNaturalRegeneration(value);
            });
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            FoodSyncClient.reset();
            FoodSyncClient.observePlayer(client.player);
            FoodHudOverlay.INSTANCE.reset();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            FoodSyncClient.reset();
            FoodHudOverlay.INSTANCE.reset();
        });
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (FoodSyncClient.observePlayer(client.player)) {
                FoodHudOverlay.INSTANCE.reset();
            }
            FoodHudOverlay.INSTANCE.onClientTick();
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.player;
            if (player != null) FoodSyncServer.onPlayerLoggedIn(player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.player;
            if (player != null) FoodSyncServer.onPlayerDisconnected(player);
        });
        ServerTickEvents.END_SERVER_TICK.register(FoodSyncServer::onServerTick);

        DebugScreenEntries.register(FoodDebugEntry.ID, new FoodDebugEntry());
    }
}
