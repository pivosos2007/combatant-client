/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class FoodSyncServer {
    private static final Map<UUID, Float> lastSaturationLevels = new HashMap<>();
    private static final Map<UUID, Float> lastExhaustionLevels = new HashMap<>();
    private static final Map<UUID, ServerPlayer> trackedPlayers = new HashMap<>();
    private static boolean naturalRegeneration = true;

    private FoodSyncServer() { }

    public static void onPlayerLoggedIn(ServerPlayer player) {
        UUID uuid = player.getUUID();
        lastSaturationLevels.remove(uuid);
        lastExhaustionLevels.remove(uuid);
        trackedPlayers.put(uuid, player);
        if (!naturalRegeneration && ServerPlayNetworking.canSend(player, NaturalRegenerationSyncPayload.ID)) {
            ServerPlayNetworking.send(player, new NaturalRegenerationSyncPayload(false));
        }
    }

    public static void onPlayerDisconnected(ServerPlayer player) {
        UUID uuid = player.getUUID();
        if (trackedPlayers.get(uuid) == player) trackedPlayers.remove(uuid);
        lastSaturationLevels.remove(uuid);
        lastExhaustionLevels.remove(uuid);
    }

    public static void onServerTick(MinecraftServer server) {
        boolean currentRegeneration = server.overworld().getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION);
        if (naturalRegeneration != currentRegeneration) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (ServerPlayNetworking.canSend(player, NaturalRegenerationSyncPayload.ID)) {
                    ServerPlayNetworking.send(player, new NaturalRegenerationSyncPayload(currentRegeneration));
                }
            }
            naturalRegeneration = currentRegeneration;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            updatePlayer(player);
        }
    }

    static void updatePlayer(ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player, SaturationSyncPayload.ID)
                || !ServerPlayNetworking.canSend(player, ExhaustionSyncPayload.ID)) {
            return;
        }
        UUID uuid = player.getUUID();
        if (trackedPlayers.get(uuid) != player) {
            trackedPlayers.put(uuid, player);
            lastSaturationLevels.remove(uuid);
            lastExhaustionLevels.remove(uuid);
            if (!naturalRegeneration && ServerPlayNetworking.canSend(player, NaturalRegenerationSyncPayload.ID)) {
                ServerPlayNetworking.send(player, new NaturalRegenerationSyncPayload(false));
            }
        }
        float saturation = FoodSyncLogic.sanitizeSaturation(player.getFoodData().getSaturationLevel());
        if (Float.isFinite(saturation)
                && FoodSyncLogic.shouldSendSaturation(lastSaturationLevels.get(uuid), saturation)) {
            ServerPlayNetworking.send(player, new SaturationSyncPayload(saturation));
            lastSaturationLevels.put(uuid, saturation);
        }
        float exhaustion = FoodSyncLogic.sanitizeExhaustion(FoodExhaustion.get(player));
        if (Float.isFinite(exhaustion)
                && FoodSyncLogic.shouldSendExhaustion(lastExhaustionLevels.get(uuid), exhaustion)) {
            ServerPlayNetworking.send(player, new ExhaustionSyncPayload(exhaustion));
            lastExhaustionLevels.put(uuid, exhaustion);
        }
    }

    static void resetForTests() {
        lastSaturationLevels.clear();
        lastExhaustionLevels.clear();
        trackedPlayers.clear();
        naturalRegeneration = true;
    }
}
