/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.session;

import combatant.client.events.EventHandler;
import combatant.client.events.impl.AttackEntityEvent;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.util.player.PlayerSpeedUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.util.Util;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client-observed statistics accumulated from game ticks and damage packets.
 *
 * <p>Elapsed time includes disconnected time and begins at initialization or {@link #reset()}. A game counts
 * a newly observed non-null connection by object identity, not a server-defined round. Kill attribution
 * uses the last observed damage source and a subsequent death observation; it is not an authoritative
 * server kill counter. Speed history contains up to 100 samples taken during ticks with a player and level.
 *
 * <p>Event handlers, snapshots and reset serialize access to tracker state on this instance's monitor.
 * The monitor does not synchronize access to Minecraft's mutable entities or connection state.
 */
public final class SessionStatisticsTracker {
    public static final SessionStatisticsTracker INSTANCE = new SessionStatisticsTracker();

    private static final int MAX_SPEED_SAMPLES = 100;
    /** Maximum age of the last observed damage event when attributing a death, in milliseconds. */
    private static final long TARGET_RETENTION_MS = 30_000L;

    private final Minecraft mc = Minecraft.getInstance();
    private final float[] speedSamples = new float[MAX_SPEED_SAMPLES];
    private final Map<UUID, TrackedTarget> trackedTargets = new LinkedHashMap<>();

    private long sessionStartedNanos = System.nanoTime();
    private Object activeConnection;
    /** Index of the oldest retained sample; the count distinguishes empty and full rings. */
    private int speedSampleStart;
    private int speedSampleCount;
    private int gamesPlayed;
    private int kills;
    private int deaths;
    private boolean playerWasDead;

    private SessionStatisticsTracker() {
    }

    /** Records the candidate immediately; actual kill attribution still requires a server damage event. */
    @EventHandler
    private synchronized void onAttackEntity(AttackEntityEvent event) {
        if (event == null || mc == null || mc.player == null || event.getPlayer() != mc.player) return;
        if (!(event.getTarget() instanceof Player target) || target == mc.player) return;
        trackedTargets.computeIfAbsent(target.getUUID(), ignored -> new TrackedTarget(target));
    }

    /**
     * Records the last damage event for any observed non-local player, replacing the entity reference by UUID.
     * Damage from another source, or a source that cannot be resolved, removes local kill credit for that target.
     */
    @EventHandler
    private synchronized void onPacketReceive(PacketEvent.Receive event) {
        if (event == null || mc == null || mc.player == null || mc.level == null) return;
        if (!(event.getPacket() instanceof ClientboundDamageEventPacket packet)) return;

        Entity damaged = mc.level.getEntity(packet.entityId());
        if (!(damaged instanceof Player target) || target == mc.player) return;

        Entity sourceEntity = null;
        try {
            DamageSource source = packet.getSource(mc.level);
            if (source != null) {
                sourceEntity = source.getEntity();
                if (sourceEntity == null) sourceEntity = source.getDirectEntity();
            }
        } catch (RuntimeException ignored) {
            // Late or missing entity references mean the hit cannot safely be credited to the local player.
        }

        TrackedTarget tracked = trackedTargets.computeIfAbsent(target.getUUID(), ignored -> new TrackedTarget(target));
        tracked.target = target;
        tracked.lastDamageBySelf = sourceEntity == mc.player;
        tracked.lastDamageAtMs = Util.getMillis();
    }

    /**
     * Observes connection identity and death transitions, then samples speed and resolves target credits.
     * Missing player or level clears target references and the local death latch but retains accumulated counts.
     */
    @EventHandler
    private synchronized void onGameTick(GameTickEvent event) {
        if (mc == null) return;

        Object connection = mc.getConnection();
        if (connection == null) {
            activeConnection = null;
        } else if (connection != activeConnection) {
            activeConnection = connection;
            gamesPlayed++;
            trackedTargets.clear();
            playerWasDead = false;
        }

        if (mc.player == null || mc.level == null) {
            playerWasDead = false;
            trackedTargets.clear();
            return;
        }

        boolean dead = !mc.player.isAlive() || mc.player.getHealth() <= 0.0f;
        if (dead && !playerWasDead) {
            deaths++;
        }
        playerWasDead = dead;

        sampleSpeed(PlayerSpeedUtil.getBps(mc.player));
        updateKillCredits(Util.getMillis());
    }

    /**
     * Captures the current counters, elapsed time and chronological speed history under the tracker monitor.
     * @return a detached snapshot whose speed list is unmodifiable; no samples yields a zero average
     */
    public synchronized Snapshot snapshot() {
        List<Float> speeds = new ArrayList<>(speedSampleCount);
        float sum = 0.0f;
        for (int i = 0; i < speedSampleCount; i++) {
            float speed = sampleAt(i);
            speeds.add(speed);
            sum += speed;
        }
        float average = speedSampleCount > 0 ? sum / speedSampleCount : 0.0f;
        double kd = deaths == 0 ? kills : kills / (double) deaths;
        long elapsedMs = Math.max(0L, (System.nanoTime() - sessionStartedNanos) / 1_000_000L);
        return new Snapshot(elapsedMs, gamesPlayed, kills, deaths, kd, average, speeds);
    }

    /**
     * Clears counters, speed history and target credits and restarts the elapsed clock.
     * Retains the previously observed connection identity and initializes the death latch from the current player.
     */
    public synchronized void reset() {
        sessionStartedNanos = System.nanoTime();
        speedSampleStart = 0;
        speedSampleCount = 0;
        gamesPlayed = 0;
        kills = 0;
        deaths = 0;
        playerWasDead = mc != null && mc.player != null
                && (!mc.player.isAlive() || mc.player.getHealth() <= 0.0f);
        trackedTargets.clear();
    }

    /**
     * Removes candidates without recent damage and counts a dead target once if its last damage was local.
     * The caller holds the tracker monitor. Both damage timestamps and {@code nowMs} use {@link Util#getMillis()}.
     */
    private void updateKillCredits(long nowMs) {
        Iterator<Map.Entry<UUID, TrackedTarget>> iterator = trackedTargets.entrySet().iterator();
        while (iterator.hasNext()) {
            TrackedTarget tracked = iterator.next().getValue();
            if (tracked.lastDamageAtMs <= 0L || nowMs - tracked.lastDamageAtMs > TARGET_RETENTION_MS) {
                iterator.remove();
                continue;
            }
            Player target = tracked.target;
            if (!target.isAlive() || target.getHealth() <= 0.0f) {
                if (tracked.lastDamageBySelf) {
                    kills++;
                }
                iterator.remove();
            }
        }
    }

    /** Appends one speed sample, replacing non-finite or negative values with zero and evicting the oldest when full. */
    private void sampleSpeed(float bps) {
        float sample = Float.isFinite(bps) ? Math.max(0.0f, bps) : 0.0f;
        if (speedSampleCount < MAX_SPEED_SAMPLES) {
            int index = (speedSampleStart + speedSampleCount) % MAX_SPEED_SAMPLES;
            speedSamples[index] = sample;
            speedSampleCount++;
            return;
        }
        speedSamples[speedSampleStart] = sample;
        speedSampleStart = (speedSampleStart + 1) % MAX_SPEED_SAMPLES;
    }

    /** Reads a retained sample by zero-based chronological index; the caller checks the index and holds the monitor. */
    private float sampleAt(int chronologicalIndex) {
        int index = (speedSampleStart + chronologicalIndex) % MAX_SPEED_SAMPLES;
        return speedSamples[index];
    }

    /**
     * Detached statistics value returned by {@link SessionStatisticsTracker#snapshot()}.
     * The speed history is structurally immutable, including when constructed directly.
     *
     * @param elapsedMs milliseconds since tracker initialization or reset, including disconnected time
     * @param gamesPlayed observed connection transitions since reset
     * @param kills deaths attributed to the last observed local damage source
     * @param deaths observed transitions of the local player into the dead state
     * @param kd kills divided by deaths, or the kill count when deaths is zero
     * @param averageBps arithmetic mean of retained speed samples in blocks per second
     * @param speedSamples chronological speed samples in blocks per second; copied to an unmodifiable list
     */
    public record Snapshot(long elapsedMs,
                           int gamesPlayed,
                           int kills,
                           int deaths,
                           double kd,
                           float averageBps,
                           List<Float> speedSamples) {
        /**
         * Captures the supplied speed history without retaining a mutable list alias.
         * The scalar statistics are retained as supplied.
         *
         * @throws NullPointerException if the speed list or any sample is null
         */
        public Snapshot {
            speedSamples = List.copyOf(speedSamples);
        }
    }

    /** Latest observed entity reference and damage credit for a candidate UUID; owned by the tracker monitor. */
    private static final class TrackedTarget {
        private Player target;
        private boolean lastDamageBySelf;
        private long lastDamageAtMs;

        private TrackedTarget(Player target) {
            this.target = target;
        }
    }
}
