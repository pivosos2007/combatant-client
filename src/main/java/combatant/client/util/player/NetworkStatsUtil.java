/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

/**
 * Resolves latency and estimates server tick rate from tab-list reports and client state.
 *
 * <p>Tab-list observations take precedence for three seconds after publication. The
 * fallback tick-rate estimator is sampled by its readers, not by an independent timer.
 * Its mutable sampling state is not synchronized; callers of the estimator must serialize
 * access and observe client-world thread restrictions. The utility does not reset its
 * observations or sampling state on a connection or world change.</p>
 */
public enum NetworkStatsUtil {
    ;

    /** Minimum wall-clock interval between estimator updates, in milliseconds. */
    private static final long SAMPLE_INTERVAL_MS = 500;
    private static final int MAX_TPS = 20;
    /** Maximum age of a tab-list observation, in milliseconds (inclusive). */
    private static final long TAB_TIMEOUT_MS = 3000;
    private static long lastWorldTick = -1L;
    private static long lastSampleTime = 0L;
    private static long tickAccumulator = 0L;

    private static float averagedTps = 20.0f;
    private static volatile TabTps tabTps;
    private static volatile TabPing tabPing;

    /**
     * Returns the latest usable latency observation.
     *
     * <p>A fresh nonnegative tab-list value takes precedence even when the client is
     * absent or running an integrated server. Otherwise, an integrated server reports
     * zero and a multiplayer connection supplies the local player's list-entry latency.</p>
     *
     * @param mc the client, or {@code null} if unavailable
     * @return latency in milliseconds, or {@code -1} if unavailable
     */
    public static int getPing(Minecraft mc) {
        TabPing observation = tabPing;
        if (observation != null && observation.usableAt(System.currentTimeMillis())) {
            return observation.value();
        }

        if (mc == null) return -1;
        if (mc.hasSingleplayerServer()) return 0;
        if (mc.player == null || mc.player.connection == null) return -1;

        PlayerInfo entry =
                mc.player.connection.getPlayerInfo(mc.player.getUUID());

        return entry != null ? entry.getLatency() : -1;
    }

    /**
     * Updates the client estimate and returns a fresh positive tab-list tick rate if available.
     *
     * @param mc the client, or {@code null} if unavailable
     * @return ticks per second; the last client estimate is used when no tab-list value qualifies
     */
    public static float getTps(Minecraft mc) {
        float clientTps = updateClientEstimator(mc);
        TabTps observation = tabTps;
        if (observation != null && observation.usableAt(System.currentTimeMillis())) {
            return observation.value();
        }

        return clientTps;
    }

    /**
     * Updates and returns the client estimate without considering tab-list observations.
     * @param mc the client, or {@code null} if unavailable
     * @return estimated ticks per second in the range 0 to 20, initially 20
     */
    public static float getClientTps(Minecraft mc) {
        return updateClientEstimator(mc);
    }

    /**
     * Accumulates positive changes in the observed world game time and divides them by
     * the elapsed wall-clock interval when the sampling threshold is reached.
     * A missing world retains the previous estimate; an integrated server returns 20
     * without clearing the accumulated state. Clock or world-time discontinuities can
     * therefore distort a subsequent estimate.
     */
    private static float updateClientEstimator(Minecraft mc) {
        if (mc == null || mc.level == null) {
            return averagedTps;
        }

        if (mc.hasSingleplayerServer()) {
            averagedTps = 20.0f;
            return averagedTps;
        }

        long now = System.currentTimeMillis();
        long worldTick = mc.level.getGameTime();

        if (lastWorldTick >= 0 && worldTick > lastWorldTick) {
            tickAccumulator += (worldTick - lastWorldTick);
        }

        if (lastSampleTime == 0L) {
            lastSampleTime = now;
            lastWorldTick = worldTick;
            return averagedTps;
        }

        long elapsed = now - lastSampleTime;
        if (elapsed >= SAMPLE_INTERVAL_MS) {
            float tps = (tickAccumulator * 1000.0f) / elapsed;
            averagedTps = Math.min(MAX_TPS, Math.max(0f, tps));

            tickAccumulator = 0L;
            lastSampleTime = now;
        }

        lastWorldTick = worldTick;
        return averagedTps;
    }

    /**
     * Publishes a tab-list tick rate and records its wall-clock observation time.
     * @param tps reported ticks per second, clamped to 0 through 20; NaN remains unusable
     */
    public static void updateTabTps(float tps) {
        tabTps = new TabTps(tps, System.currentTimeMillis());
    }

    /**
     * Publishes a tab-list latency and records its wall-clock observation time.
     * @param ping reported latency in milliseconds; negative values become zero
     */
    public static void updateTabPing(int ping) {
        tabPing = new TabPing(ping, System.currentTimeMillis());
    }

    /** Tests the inclusive age limit using wall-clock time; a backward clock adjustment extends freshness. */
    private static boolean isFresh(long now, long updatedAt) {
        return now - updatedAt <= TAB_TIMEOUT_MS;
    }

    /**
     * Immutable tick-rate observation published through a single volatile reference.
     * @param value reported ticks per second, clamped to 0 through 20
     * @param updatedAtMs observation time in wall-clock milliseconds
     */
    record TabTps(float value, long updatedAtMs) {
        TabTps {
            value = Math.min(MAX_TPS, Math.max(0f, value));
        }

        /** Tests whether the positive rate is within the inclusive freshness limit at {@code nowMs}. */
        boolean usableAt(long nowMs) {
            return value > 0 && isFresh(nowMs, updatedAtMs);
        }
    }

    /**
     * Immutable latency observation published through a single volatile reference.
     * @param value reported latency in milliseconds; negative input becomes zero
     * @param updatedAtMs observation time in wall-clock milliseconds
     */
    record TabPing(int value, long updatedAtMs) {
        TabPing {
            value = Math.max(0, value);
        }

        /** Tests whether the observation is within the inclusive freshness limit at {@code nowMs}. */
        boolean usableAt(long nowMs) {
            return isFresh(nowMs, updatedAtMs);
        }
    }
}
