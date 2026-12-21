/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.map.location.PlayerLocationService;
import combatant.client.features.map.location.PlayerLocationSnapshot;
import combatant.client.features.map.location.PlayerLocationSource;
import combatant.client.features.map.location.PlayerLocationView;
import combatant.client.features.map.runtime.PlayerTrackingRangeRuntime;
import combatant.client.features.map.runtime.PlayerTrackingRangeSnapshot;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.features.relations.CategoryRules;
import combatant.client.features.relations.CategoryType;
import combatant.client.util.sound.MiscAlertSound;
import combatant.client.util.sound.SoundOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@ModuleInfo(
        id = "visualrange",
        displayName = "VisualRange",
        aliases = {"RangeAlert", "PlayerRadar"},
        category = ModuleCategory.MISC,
        subcategory = ModuleSubcategory.UTILITY,
        description = "module.visualrange.description")
public final class VisualRange extends Module {
    private static final BooleanGroupValue.Member OPTION_ENTER = BooleanGroupValue.Member.of("enter", true);
    private static final BooleanGroupValue.Member OPTION_LEAVE = BooleanGroupValue.Member.of("leave", true);
    private static final BooleanGroupValue.Member OPTION_FRIENDS = BooleanGroupValue.Member.of("friends", false);
    private static final BooleanGroupValue.Member OPTION_ENEMIES = BooleanGroupValue.Member.of("enemies", true);
    private static final BooleanGroupValue.Member OPTION_STAFF = BooleanGroupValue.Member.of("staff", true);
    private static final BooleanGroupValue.Member OPTION_OTHERS = BooleanGroupValue.Member.of("others", true);

    private static final long REMOTE_SOURCE_MAX_AGE_MS = 10_000L;
    private static final long PREWARN_FORGET_MS = 30_000L;
    private static final double PREWARN_HYSTERESIS = 24.0D;

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("events") private final BooleanGroupValue events = new BooleanGroupValue("visualRangeEvents", List.of(OPTION_ENTER, OPTION_LEAVE));
    @SettingId("targets") private final BooleanGroupValue targets = new BooleanGroupValue("visualRangeTargets", List.of(OPTION_FRIENDS, OPTION_ENEMIES, OPTION_STAFF, OPTION_OTHERS));
    @SettingId("map_pre_warning") private final BooleanValue mapPreWarning = new BooleanValue("visualRangeMapPreWarning", true);
    @SettingId("map_warning_distance") private final NumberValue<Double> mapWarningDistance = new NumberValue<Double>("visualRangeMapWarningDistance", 192.0D, 32.0D, 2048.0D);
    @SettingId("pre_visual_lead") private final NumberValue<Double> preVisualLead = new NumberValue<Double>("visualRangePreVisualLead", 32.0D, 0.0D, 256.0D);
    @SettingId("minimum_map_confidence") private final NumberValue<Double> minimumMapConfidence = new NumberValue<Double>("visualRangeMinimumMapConfidence", 0.35D, 0.0D, 1.0D);
    @SettingId("show_coords") private final BooleanValue showCoords = new BooleanValue("visualRangeShowCoords", true);
    @SettingId("warning_sound") private final BooleanValue warningSound = new BooleanValue("visualRangeWarningSound", false);
    @SettingId("minimum_distance") private final NumberValue<Double> minimumDistance = new NumberValue<Double>("visualRangeMinimumDistance", 0.0D, 0.0D, 256.0D);
    @SettingId("cooldown_seconds") private final NumberValue<Integer> cooldownSeconds = new NumberValue<Integer>("visualRangeCooldownSeconds", 2, 0, 30);

    private final Map<UUID, TrackedPlayer> known = new HashMap<>();
    private final Map<UUID, Long> lastAlertAt = new HashMap<>();
    private final Map<UUID, Long> preWarnedSeenAt = new HashMap<>();
    private final Set<UUID> preWarned = new HashSet<>();
    private ClientLevel level;
    private boolean seeded;
    private int mapScanDivider;

    @Override
    public void onEnable() {
        clearState();
    }

    @Override
    public void onDisable() {
        clearState();
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        if (mc.level == null || mc.player == null) {
            clearState();
            return;
        }
        if (level != mc.level) {
            clearState();
            level = mc.level;
        }

        Set<UUID> localVisible = new HashSet<>();
        Set<UUID> current = new HashSet<>();
        double minDistanceSq = minimumDistance.get() * minimumDistance.get();

        for (Player player : mc.level.players()) {
            if (player == mc.player) continue;
            UUID id = player.getUUID();
            localVisible.add(id);
            if (!allows(player.getName().getString())) continue;
            if (mc.player.distanceToSqr(player) < minDistanceSq) continue;

            current.add(id);
            TrackedPlayer tracked = new TrackedPlayer(
                    player.getName().getString(),
                    player.getBlockX(), player.getBlockY(), player.getBlockZ()
            );

            if (seeded && !known.containsKey(id) && events.get(OPTION_ENTER) && canAlert(id)) {
                notifyEnter(id, tracked);
            }
            known.put(id, tracked);
        }

        if (seeded && events.get(OPTION_LEAVE)) {
            for (Map.Entry<UUID, TrackedPlayer> entry : known.entrySet()) {
                if (!current.contains(entry.getKey()) && canAlert(entry.getKey())) {
                    notifyLeave(entry.getKey(), entry.getValue());
                }
            }
        }

        known.keySet().removeIf(id -> !current.contains(id));
        seeded = true;

        if (mapPreWarning.get() && ++mapScanDivider >= 5) {
            mapScanDivider = 0;
            scanRemoteLocations(localVisible);
        }
        pruneCooldowns();
        prunePreWarnings();
    }

    private void scanRemoteLocations(Set<UUID> localVisible) {
        PlayerLocationView view = PlayerLocationService.get().snapshot();
        if (view.sourcesByPlayer().isEmpty()) return;

        long now = System.currentTimeMillis();
        String worldKey = mc.level.dimension().identifier().toString();
        double threshold = mapWarningThreshold();
        double releaseThreshold = threshold + PREWARN_HYSTERESIS;

        for (Map.Entry<UUID, List<PlayerLocationSnapshot>> entry : view.sourcesByPlayer().entrySet()) {
            UUID id = entry.getKey();
            if (id == null || localVisible.contains(id) || id.equals(mc.player.getUUID())) continue;

            PlayerLocationSnapshot source = bestRemotePosition(entry.getValue(), worldKey, now);
            if (source == null || !allows(source.playerName())) continue;

            double centerDistance = Math.hypot(source.x() - mc.player.getX(), source.z() - mc.player.getZ());
            double uncertainty = Math.max(source.uncertaintyMajor(), source.uncertaintyMinor());
            double nearestPossible = Math.max(0.0D, centerDistance - uncertainty);
            boolean near = source.exact()
                    ? centerDistance <= threshold
                    : nearestPossible <= threshold && uncertainty <= Math.max(96.0D, threshold * 0.75D);

            if (!near) {
                if (centerDistance - uncertainty > releaseThreshold) {
                    preWarnedSeenAt.remove(id);
                    preWarned.remove(id);
                }
                continue;
            }

            preWarnedSeenAt.put(id, now);
            if (preWarned.contains(id) || !canAlert(id)) continue;
            notifyMapPreWarning(id, source, centerDistance, uncertainty);
            preWarned.add(id);
        }
    }

    private PlayerLocationSnapshot bestRemotePosition(List<PlayerLocationSnapshot> sources, String worldKey, long now) {
        if (sources == null || sources.isEmpty()) return null;
        return sources.stream()
                .filter(snapshot -> snapshot != null
                        && snapshot.source() != PlayerLocationSource.LOCAL_ENTITY_EXACT
                        && snapshot.source() != PlayerLocationSource.LOCATOR_BEARING
                        && snapshot.source() != PlayerLocationSource.HISTORICAL
                        && snapshot.hasPosition()
                        && snapshot.worldKey().equals(worldKey)
                        && snapshot.confidence() >= minimumMapConfidence.get()
                        && snapshot.ageMs(now) <= REMOTE_SOURCE_MAX_AGE_MS)
                .max(Comparator
                        .comparingInt((PlayerLocationSnapshot snapshot) -> snapshot.source().priority())
                        .thenComparingDouble(PlayerLocationSnapshot::confidence)
                        .thenComparingLong(PlayerLocationSnapshot::observedAtMs))
                .orElse(null);
    }

    private double mapWarningThreshold() {
        double configured = mapWarningDistance.get();
        PlayerTrackingRangeSnapshot tracking = PlayerTrackingRangeRuntime.get().snapshot();
        double boundary = tracking.hasEmpiricalBoundary()
                ? tracking.playerTrackingBoundaryBlocks()
                : Math.max(tracking.confirmedPlayerTrackingLowerBoundBlocks(), tracking.vanillaPlayerTrackingCapBlocks());
        if (!Double.isFinite(boundary) || boundary <= 0.0D) return configured;
        return Math.max(configured, boundary + preVisualLead.get());
    }

    private void notifyMapPreWarning(UUID id, PlayerLocationSnapshot source, double distance, double uncertainty) {
        int roundedDistance = (int) Math.round(distance);
        String name = source.playerName().isBlank() ? I18n.get("notification.visualrange.unknown_player") : source.playerName();
        String text;
        if (source.exact() && showCoords.get() && Double.isFinite(source.y())) {
            text = I18n.get("notification.visualrange.map_exact_coords", name,
                    (int) Math.floor(source.x()), (int) Math.floor(source.y()), (int) Math.floor(source.z()), roundedDistance);
        } else if (source.exact()) {
            text = I18n.get("notification.visualrange.map_exact", name, roundedDistance);
        } else {
            int roundedUncertainty = (int) Math.ceil(Math.max(0.0D, uncertainty));
            text = I18n.get("notification.visualrange.map_estimate", name, roundedDistance, roundedUncertainty);
        }
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(VisualRange.class, NotificationMessage.Severity.WARNING, text));
        lastAlertAt.put(id, Util.getMillis());
        if (warningSound.get()) MiscAlertSound.WARNING.play(SoundOptions.gain(0.85));
    }

    private void notifyEnter(UUID id, TrackedPlayer player) {
        String text = showCoords.get()
                ? I18n.get("notification.visualrange.enter_coords", player.name(), player.x(), player.y(), player.z())
                : I18n.get("notification.visualrange.enter", player.name());
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(VisualRange.class, NotificationMessage.Severity.WARNING, text));
        lastAlertAt.put(id, Util.getMillis());
        if (warningSound.get()) {
            MiscAlertSound.WARNING.play(SoundOptions.gain(0.85));
        }
    }

    private void notifyLeave(UUID id, TrackedPlayer player) {
        String text = showCoords.get()
                ? I18n.get("notification.visualrange.leave_coords", player.name(), player.x(), player.y(), player.z())
                : I18n.get("notification.visualrange.leave", player.name());
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(VisualRange.class, NotificationMessage.Severity.INFO, text));
        lastAlertAt.put(id, Util.getMillis());
    }

    private boolean allows(String playerName) {
        if (playerName == null || playerName.isBlank()) return false;
        CategoryType type = CategoryRules.determine(playerName);
        return switch (type) {
            case FRIEND, BEDWARS_SELF -> targets.get(OPTION_FRIENDS);
            case ENEMY, BEDWARS_ENEMY -> targets.get(OPTION_ENEMIES);
            case STAFF -> targets.get(OPTION_STAFF);
            case DEFAULT -> targets.get(OPTION_OTHERS);
        };
    }

    private boolean canAlert(UUID id) {
        int seconds = cooldownSeconds.get();
        if (seconds <= 0) return true;
        long last = lastAlertAt.getOrDefault(id, 0L);
        return Util.getMillis() - last >= seconds * 1000L;
    }

    private void pruneCooldowns() {
        if (lastAlertAt.size() < 64) return;
        long now = Util.getMillis();
        long keep = Math.max(30_000L, cooldownSeconds.get() * 4000L);
        lastAlertAt.entrySet().removeIf(entry -> now - entry.getValue() > keep);
    }

    private void prunePreWarnings() {
        if (preWarnedSeenAt.isEmpty()) return;
        long now = System.currentTimeMillis();
        Set<UUID> stale = new HashSet<>();
        preWarnedSeenAt.forEach((id, seenAt) -> {
            if (now - seenAt > PREWARN_FORGET_MS) stale.add(id);
        });
        for (UUID id : stale) {
            preWarnedSeenAt.remove(id);
            preWarned.remove(id);
        }
    }

    private void clearState() {
        known.clear();
        lastAlertAt.clear();
        preWarnedSeenAt.clear();
        preWarned.clear();
        level = null;
        seeded = false;
        mapScanDivider = 0;
    }

    private record TrackedPlayer(String name, int x, int y, int z) {
    }
}
