/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.lang.ref.WeakReference;

/**
 * Resolves latency and estimates server tick rate from tab-list reports and client state.
 *
 * <p>Tab-list observations take precedence for three seconds after publication, but only
 * for the active multiplayer listener that supplied them. Changing worlds within the
 * same connection does not invalidate server-wide tab metrics. A closed listener, missing
 * world or integrated server cannot supply a usable tab observation.
 *
 * <p>The fallback tick-rate estimator is sampled by its readers, not by an independent
 * timer. Readers must observe Minecraft's client-thread restrictions and serialize
 * access to the estimator. Publication is restricted to the client thread. The estimator
 * starts a new sampling window when the observed connection or world changes.</p>
 */
public enum NetworkStatsUtil {
    ;

    /** Minimum elapsed interval between estimator updates, in milliseconds. */
    private static final long SAMPLE_INTERVAL_MS = 500;
    private static final int MAX_TPS = 20;
    /** Maximum age of a tab-list observation, in milliseconds (inclusive). */
    private static final long TAB_TIMEOUT_MS = 3000;
    private static final ClientTpsEstimator CLIENT_ESTIMATOR = new ClientTpsEstimator();
    private static final TabCache TAB_CACHE = new TabCache();

    /**
     * Returns the latest usable latency observation.
     *
     * <p>An integrated server reports zero. In multiplayer, a fresh observation from
     * the active listener takes precedence over the local player's list-entry latency.
     * Missing or closed multiplayer connections are unavailable.</p>
     *
     * @param mc the client, or {@code null} if unavailable
     * @return latency in milliseconds, or {@code -1} if unavailable
     */
    public static int getPing(Minecraft mc) {
        if (mc == null) return -1;
        if (mc.hasSingleplayerServer()) return 0;
        var connection = activeMultiplayerConnection(mc);
        if (connection == null) return -1;

        int observed = TAB_CACHE.ping(connection, monotonicMillis());
        if (observed >= 0) return observed;

        PlayerInfo entry = connection.getPlayerInfo(mc.player.getUUID());
        return entry != null ? entry.getLatency() : -1;
    }

    /**
     * Updates the client estimate and returns a fresh positive tab-list tick rate if available.
     *
     * @param mc the client, or {@code null} if unavailable
     * @return ticks per second; the client estimate is used when no observation from the current listener qualifies
     */
    public static float getTps(Minecraft mc) {
        var connection = activeMultiplayerConnection(mc);
        float clientTps = updateClientEstimator(mc, connection);
        return TAB_CACHE.tps(connection, monotonicMillis(), clientTps);
    }

    /**
     * Updates and returns the client estimate without considering tab-list observations.
     * @param mc the client, or {@code null} if unavailable
     * @return estimated ticks per second in the range 0 to 20; 20 before the first full
     * sampling interval, after a reset, or when no multiplayer world is available
     */
    public static float getClientTps(Minecraft mc) {
        return updateClientEstimator(mc, activeMultiplayerConnection(mc));
    }

    /** Returns the current open multiplayer listener, or null when the world or connection is unavailable. */
    private static ClientPacketListener activeMultiplayerConnection(Minecraft mc) {
        if (mc == null || mc.level == null || mc.hasSingleplayerServer()) return null;
        var connection = mc.getConnection();
        return connection != null && connection.isAcceptingMessages() ? connection : null;
    }

    /** Samples the current multiplayer world, clearing the estimate when it is unavailable. */
    private static float updateClientEstimator(Minecraft mc, ClientPacketListener connection) {
        if (connection == null) return CLIENT_ESTIMATOR.reset();
        var level = mc.level;
        return CLIENT_ESTIMATOR.sample(connection, level, level.getGameTime(), monotonicMillis());
    }

    /**
     * Reader-driven sampling window for one multiplayer connection and world identity.
     * Weak references avoid retaining a disconnected world or listener when no reader
     * requests another estimate. Callers must serialize access to the estimator.
     */
    static final class ClientTpsEstimator {
        private WeakReference<Object> connectionRef;
        private WeakReference<Object> worldRef;
        private long sampleStartMs;
        private long sampleStartTick;
        private long lastObservedMs;
        private long lastWorldTick;
        private float estimate = MAX_TPS;

        /**
         * Updates the estimate after at least 500 ms of elapsed time in the same scope.
         * A changed identity or a backward time observation discards the previous window.
         * Forward world-time corrections cannot be distinguished from actual tick progress.
         *
         * @param connection non-null multiplayer connection identity
         * @param world non-null client world identity
         * @param worldTick observed world game time in ticks
         * @param nowMs observation time on a monotonic millisecond clock
         * @return ticks per second clamped to 0 through 20, or 20 for a newly seeded window
         */
        float sample(Object connection, Object world, long worldTick, long nowMs) {
            if (connectionRef == null || connectionRef.get() != connection || worldRef.get() != world) {
                connectionRef = new WeakReference<>(connection);
                worldRef = new WeakReference<>(world);
                return seed(worldTick, nowMs);
            }
            if (nowMs < lastObservedMs || worldTick < lastWorldTick) {
                return seed(worldTick, nowMs);
            }

            lastObservedMs = nowMs;
            lastWorldTick = worldTick;
            long elapsed = nowMs - sampleStartMs;
            if (elapsed >= SAMPLE_INTERVAL_MS) {
                float tps = ((worldTick - sampleStartTick) * 1000.0f) / elapsed;
                estimate = Math.min(MAX_TPS, Math.max(0f, tps));
                sampleStartMs = nowMs;
                sampleStartTick = worldTick;
            }
            return estimate;
        }

        /** Invalidates the sampling scope and returns the nominal rate until a new window is sampled. */
        float reset() {
            connectionRef = null;
            worldRef = null;
            estimate = MAX_TPS;
            return estimate;
        }

        private float seed(long worldTick, long nowMs) {
            sampleStartMs = lastObservedMs = nowMs;
            sampleStartTick = lastWorldTick = worldTick;
            estimate = MAX_TPS;
            return estimate;
        }
    }

    /** Returns milliseconds on a process-local elapsed-time clock; only differences are meaningful. */
    private static long monotonicMillis() {
        return System.nanoTime() / 1_000_000L;
    }

    /**
     * Publishes a tab-list tick rate from the packet's actual listener.
     * Calls outside the client thread or from a listener other than the current open
     * multiplayer listener are ignored without replacing the existing observation.
     * @param source listener that handled the packet, never inferred from the current client
     * @param tps reported ticks per second, clamped to 0 through 20; NaN remains unusable
     */
    public static void updateTabTps(ClientPacketListener source, float tps) {
        var mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread()) return;
        TAB_CACHE.publishTps(activeMultiplayerConnection(mc), source, tps, monotonicMillis());
    }

    /**
     * Publishes tab-list latency under the same admission rule as {@link #updateTabTps(ClientPacketListener, float)}.
     * @param source listener that handled the packet
     * @param ping reported latency in milliseconds; negative values become zero
     */
    public static void updateTabPing(ClientPacketListener source, int ping) {
        var mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread()) return;
        TAB_CACHE.publishPing(activeMultiplayerConnection(mc), source, ping, monotonicMillis());
    }

    /**
     * Independent latest observations scoped by listener identity. Each value, timestamp
     * and weak identity are published together; neither cache entry retains a closed listener.
     * Publication is serialized by the caller on the client thread. A refused publication
     * leaves the previously accepted entry untouched.
     */
    static final class TabCache {
        private volatile ScopedObservation<TabTps> tps;
        private volatile ScopedObservation<TabPing> ping;

        /** Publishes only when the non-null source is the current eligible listener. */
        void publishTps(Object active, Object source, float value, long nowMs) {
            if (source == null || source != active) return;
            tps = new ScopedObservation<>(new WeakReference<>(source), new TabTps(value, nowMs));
        }

        /** Publishes only when the non-null source is the current eligible listener. */
        void publishPing(Object active, Object source, int value, long nowMs) {
            if (source == null || source != active) return;
            ping = new ScopedObservation<>(new WeakReference<>(source), new TabPing(value, nowMs));
        }

        /** Returns the current listener's fresh positive TPS, or the supplied client estimate. */
        float tps(Object active, long nowMs, float fallback) {
            var entry = tps;
            if (entry == null || !entry.matches(active)) return fallback;
            var observation = entry.observation();
            return observation.usableAt(nowMs) ? observation.value() : fallback;
        }

        /** Returns the current listener's fresh latency in milliseconds, or -1. */
        int ping(Object active, long nowMs) {
            var entry = ping;
            if (entry == null || !entry.matches(active)) return -1;
            var observation = entry.observation();
            return observation.usableAt(nowMs) ? observation.value() : -1;
        }
    }

    /** A published observation and its non-owning source identity. */
    private record ScopedObservation<T>(WeakReference<Object> source, T observation) {
        /** A collected identity must never match an absent connection. */
        boolean matches(Object active) {
            return active != null && source.get() == active;
        }
    }

    /** Tests the inclusive age limit on the publication clock; future observations are not usable. */
    private static boolean isFresh(long now, long updatedAt) {
        long age = now - updatedAt;
        return age >= 0L && age <= TAB_TIMEOUT_MS;
    }

    /**
     * Immutable tick-rate observation published through a single volatile reference.
     * @param value reported ticks per second, clamped to 0 through 20
     * @param updatedAtMs observation time in monotonic milliseconds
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
     * @param updatedAtMs observation time in monotonic milliseconds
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
