/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import combatant.client.config.SettingId;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.StringValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.util.server.ServerHopRules;
import combatant.client.util.server.ServerHopRules.StopCondition;
import combatant.client.util.text.ServerChat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.entity.player.Player;

/**
 * Sends your random-teleport command (default {@code /rtp}) at an interval until the spot you land on is good: no
 * other player nearby, far enough from spawn, or both. The landing spot is judged only after a teleport was seen and
 * the world had time to settle. Stops by itself on the condition, on the attempt limit and when you leave the world.
 */
@ModuleInfo(
        id = "autortp",
        displayName = "AutoRTP",
        aliases = {"AutoRandomTeleport", "RtpLoop"},
        category = ModuleCategory.MISC,
        subcategory = ModuleSubcategory.UTILITY,
        description = "module.autortp.description")
public final class AutoRtp extends Module {

    /** A one-tick jump this far is a teleport, not movement. */
    private static final double TELEPORT_JUMP = 12.0;

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("command") private final StringValue command = new StringValue("autoRtpCommand", "rtp");
    @SettingId("interval_ticks") private final NumberValue<Integer> intervalTicks =
            new NumberValue<Integer>("autoRtpIntervalTicks", 120, 20, 1200);
    @SettingId("settle_ticks") private final NumberValue<Integer> settleTicks = new NumberValue<Integer>("autoRtpSettleTicks", 40, 0, 200);
    @SettingId("max_attempts") private final NumberValue<Integer> maxAttempts = new NumberValue<Integer>("autoRtpMaxAttempts", 0, 0, 500);
    @SettingId("stop_when") private final EnumValue<StopCondition> stopWhen = new EnumValue<>("autoRtpStopWhen", StopCondition.NO_PLAYERS_NEARBY, StopCondition.values());
    @SettingId("player_radius") private final NumberValue<Integer> playerRadius =
            new NumberValue<Integer>("autoRtpPlayerRadius", 64, 8, 256).visibleWhen(this::usesPlayers);
    @SettingId("spawn_x") private final NumberValue<Integer> spawnX =
            new NumberValue<Integer>("autoRtpSpawnX", 0, -30000000, 30000000).visibleWhen(this::usesSpawn);
    @SettingId("spawn_z") private final NumberValue<Integer> spawnZ =
            new NumberValue<Integer>("autoRtpSpawnZ", 0, -30000000, 30000000).visibleWhen(this::usesSpawn);
    @SettingId("min_spawn_distance") private final NumberValue<Integer> minSpawnDistance =
            new NumberValue<Integer>("autoRtpMinSpawnDistance", 1000, 50, 30000000).visibleWhen(this::usesSpawn);

    private long ticks;
    private long nextSendTick;
    private long settledAtTick;
    private int attempts;
    private double lastX;
    private double lastY;
    private double lastZ;
    private boolean hasLast;
    private boolean landed;

    @Override
    public void onEnable() {
        ticks = 0;
        nextSendTick = 0;
        settledAtTick = 0;
        attempts = 0;
        hasLast = false;
        landed = false;
    }

    @Override
    public void onDisable() {
        hasLast = false;
        landed = false;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        ticks++;

        if (hasLast && ServerHopRules.isTeleport(
                player.getX() - lastX, player.getY() - lastY, player.getZ() - lastZ, TELEPORT_JUMP)) {
            settledAtTick = ticks + settleTicks.get();
            landed = true;
        }
        lastX = player.getX();
        lastY = player.getY();
        lastZ = player.getZ();
        hasLast = true;

        if (ticks < settledAtTick) return;

        if (landed && ServerHopRules.conditionMet(stopWhen.get(), usesPlayers() ? playersNearby(player) : 0,
                ServerHopRules.horizontalDistance(player.getX(), player.getZ(), spawnX.get(), spawnZ.get()),
                minSpawnDistance.get())) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AutoRtp.class, NotificationMessage.Severity.SUCCESS, I18n.get("notification.autortp.done", attempts)));
            setEnabled(false);
            return;
        }

        int limit = maxAttempts.get();
        if (limit > 0 && attempts >= limit && landed) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AutoRtp.class, NotificationMessage.Severity.WARNING, I18n.get("notification.autortp.limit", attempts)));
            setEnabled(false);
            return;
        }

        if (!ServerHopRules.due(ticks, nextSendTick)) return;
        if (limit > 0 && attempts >= limit) {
            // The last command is still in flight: give it one interval to land before giving up.
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AutoRtp.class, NotificationMessage.Severity.WARNING, I18n.get("notification.autortp.limit", attempts)));
            setEnabled(false);
            return;
        }
        if (!ServerChat.command(command.get())) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(AutoRtp.class, NotificationMessage.Severity.ERROR, I18n.get("notification.autortp.no_command")));
            setEnabled(false);
            return;
        }
        attempts++;
        landed = false;
        nextSendTick = ticks + intervalTicks.get();
    }

    private boolean usesPlayers() {
        StopCondition condition = stopWhen.get();
        return condition == StopCondition.NO_PLAYERS_NEARBY || condition == StopCondition.BOTH
                || condition == StopCondition.EITHER;
    }

    private boolean usesSpawn() {
        StopCondition condition = stopWhen.get();
        return condition == StopCondition.FAR_FROM_SPAWN || condition == StopCondition.BOTH
                || condition == StopCondition.EITHER;
    }

    private int playersNearby(LocalPlayer self) {
        double radiusSq = (double) playerRadius.get() * playerRadius.get();
        int count = 0;
        for (Player other : mc.level.players()) {
            if (other == self || other.isSpectator()) continue;
            if (other.distanceToSqr(self) <= radiusSq) count++;
        }
        return count;
    }
}
