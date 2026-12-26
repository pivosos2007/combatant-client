/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import combatant.client.util.player.NetworkStatsUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Client-thread bookkeeping for crystal interaction attempts and predicted removals.
 *
 * <p>The owning module serializes access and clears this tracker when its player or
 * level changes. Entity observations additionally retain the exact instance, so an
 * ID reused within the same level cannot inherit a previous crystal's state.
 * All expiry uses monotonic elapsed time. These records are local heuristics, not
 * authoritative acknowledgements of placement, attack or destruction.
 */
public final class AutoCrystalTracker {
    private static final long MIN_DEAD_MS = 50L;
    private static final long MIN_ATTEMPT_IDLE_MS = 1000L;
    private static final double SPAWN_DISTANCE_SQUARED = 0.3;

    private final Map<Integer, CrystalObservation<Long>> deadCrystals = new HashMap<>();
    private final Map<Integer, CrystalObservation<AutoCrystalAttempt>> attackedCrystals = new HashMap<>();
    private final Map<BlockPos, AutoCrystalAttempt> awaitingPositions = new HashMap<>();
    /** Last sampled predicted-removal lifetime; refreshed by tick and attack admission. */
    private long deadLifetimeNanos = TimeUnit.MILLISECONDS.toNanos(MIN_DEAD_MS);

    /**
     * Prunes replaced or removed entities and expires inactive observations even when
     * the player stays at the same distance. The attempt window is at least one second
     * and four measured RTTs; the existing distance and latency/count thresholds remain.
     * @param mc current client, required on its owning thread
     */
    public void tick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null
                || mc.player.level() != mc.level || mc.gameMode == null || mc.getConnection() == null) {
            clear();
            return;
        }
        long now = System.nanoTime();
        int ping = Math.max(0, NetworkStatsUtil.getPing(mc));
        deadLifetimeNanos = deadLifetimeNanos(ping);
        long idleNanos = attemptIdleNanos(ping);
        deadCrystals.values().removeIf(entry -> !isCurrent(mc.level, entry.crystal())
                || now - entry.value() >= deadLifetimeNanos);
        attackedCrystals.values().removeIf(entry -> !isCurrent(mc.level, entry.crystal())
                || entry.value().shouldRemove(mc.player, now, idleNanos));
        awaitingPositions.values().removeIf(attempt -> attempt.shouldRemove(mc.player, now, idleNanos));
    }

    /** Clears all observations; callers must serialize this with publication. */
    public void clear() {
        deadCrystals.clear();
        attackedCrystals.clear();
        awaitingPositions.clear();
        deadLifetimeNanos = TimeUnit.MILLISECONDS.toNanos(MIN_DEAD_MS);
    }

    /**
     * Removes the attempt associated with a support cell, if present.
     * @param pos support block position; null is ignored
     */
    public void removeAwaitingPosition(BlockPos pos) {
        if (pos != null) {
            awaitingPositions.remove(pos);
        }
    }

    /**
     * Removes at most one awaiting cell whose expected crystal origin matches the observation.
     * The origin is at the horizontal center and upper face of the support block,
     * rather than its volume center. This positional heuristic is not an interaction ACK.
     * @param crystal observed crystal from the current level; null is ignored
     */
    public void removeAwaitingPositionsNear(EndCrystal crystal) {
        if (crystal == null) return;
        BlockPos support = matchingSupport(crystal.position());
        if (support != null) awaitingPositions.remove(support);
    }

    /**
     * Records an attempted attack against the currently indexed crystal instance.
     * Expired attempts and a different instance sharing its ID start a new counter.
     * @param mc current client, required on its owning thread
     * @param crystal attempted entity; null, replaced or removed instances are ignored
     */
    public void onCrystalAttack(Minecraft mc, EndCrystal crystal) {
        if (mc == null || mc.player == null || mc.level == null
                || mc.player.level() != mc.level || !isCurrent(mc.level, crystal)) return;
        long now = System.nanoTime();
        int ping = Math.max(0, NetworkStatsUtil.getPing(mc));
        deadLifetimeNanos = deadLifetimeNanos(ping);
        long idleNanos = attemptIdleNanos(ping);
        markDead(crystal, now);
        CrystalObservation<AutoCrystalAttempt> previous = attackedCrystals.get(crystal.getId());
        AutoCrystalAttempt attempt = previous == null || previous.crystal() != crystal
                || previous.value().shouldRemove(mc.player, now, idleNanos)
                ? new AutoCrystalAttempt(mc.player, now, 1, crystal.position())
                : previous.value().incremented(mc.player, now);
        attackedCrystals.put(crystal.getId(), new CrystalObservation<>(crystal, attempt));
    }

    /**
     * Records an attempted placement at a support cell. A repeat increments the
     * active counter only when the crystal occupancy query is clear.
     * @param mc current client, required on its owning thread
     * @param level current level used for occupancy
     * @param pos support block position; an immutable copy is retained; null is ignored
     */
    public void addAwaitingPosition(Minecraft mc, ClientLevel level, BlockPos pos) {
        if (mc == null || mc.player == null || level == null
                || level != mc.level || mc.player.level() != level || pos == null) return;
        long now = System.nanoTime();
        long idleNanos = attemptIdleNanos(Math.max(0, NetworkStatsUtil.getPing(mc)));
        boolean blocked = isPositionBlockedByCrystal(level, pos);
        awaitingPositions.compute(pos.immutable(), (blockPos, attempt) ->
                attempt == null || attempt.shouldRemove(mc.player, now, idleNanos)
                        ? new AutoCrystalAttempt(mc.player, now, 1, Vec3.atCenterOf(blockPos))
                        : (!blocked ? attempt.incremented(mc.player, now) : attempt));
    }

    /**
     * Tests the active attempt-count threshold for a support cell, not its collision state.
     * @param mc client supplying latency and current player
     * @param pos support block position
     * @return whether the unexpired attempt reaches the current latency-based threshold
     */
    public boolean isAwaitingPositionBlocked(Minecraft mc, BlockPos pos) {
        if (mc == null || mc.player == null || pos == null) return false;
        AutoCrystalAttempt attempt = awaitingPositions.get(pos);
        if (attempt == null) return false;
        int ping = Math.max(0, NetworkStatsUtil.getPing(mc));
        return !attempt.shouldRemove(mc.player, System.nanoTime(), attemptIdleNanos(ping))
                && attempt.canSetBlocked(ping);
    }

    /**
     * Tests the active attack-attempt threshold for the currently indexed instance.
     * @param mc client supplying latency, level and current player
     * @param id entity ID in the current level
     * @return whether the current instance has an unexpired attempt reaching the threshold
     */
    public boolean isCrystalBlocked(Minecraft mc, int id) {
        if (mc == null || mc.player == null || mc.level == null) return false;
        CrystalObservation<AutoCrystalAttempt> entry = attackedCrystals.get(id);
        if (entry == null || !isCurrent(mc.level, entry.crystal())) return false;
        int ping = Math.max(0, NetworkStatsUtil.getPing(mc));
        return !entry.value().shouldRemove(mc.player, System.nanoTime(), attemptIdleNanos(ping))
                && entry.value().canSetBlocked(ping);
    }

    /**
     * Tests a live instance's unexpired predicted-dead marker using the latest sampled lifetime.
     * A true result is a prediction, not the entity's observed removal state.
     * @param id entity ID in the owning context
     * @return whether the same indexed instance retains a fresh marker
     */
    public boolean isDeadCrystal(int id) {
        CrystalObservation<Long> entry = deadCrystals.get(id);
        return entry != null && entry.crystal().level() instanceof ClientLevel level
                && isCurrent(level, entry.crystal()) && System.nanoTime() - entry.value() < deadLifetimeNanos;
    }

    /** Retains a fresh marker for the same instance; expired or replaced markers are overwritten. */
    private void markDead(EndCrystal crystal, long now) {
        CrystalObservation<Long> entry = deadCrystals.get(crystal.getId());
        if (entry == null || entry.crystal() != crystal || now - entry.value() >= deadLifetimeNanos) {
            deadCrystals.put(crystal.getId(), new CrystalObservation<>(crystal, now));
        }
    }

    /**
     * Adds predicted-dead markers for live crystals within 12 blocks of the source.
     * This geometric approximation does not test actual explosion propagation.
     * @param level current level; null is ignored
     * @param sourceCrystal source crystal in that level; null is ignored
     */
    public void markNearbyCrystalsDead(ClientLevel level, EndCrystal sourceCrystal) {
        if (level == null || sourceCrystal == null || sourceCrystal.level() != level) return;
        double x = sourceCrystal.getX();
        double y = sourceCrystal.getY();
        double z = sourceCrystal.getZ();
        long now = System.nanoTime();
        AABB searchBox = new AABB(x - 12.0, y - 12.0, z - 12.0, x + 12.0, y + 12.0, z + 12.0);
        for (EndCrystal crystal : level.getEntitiesOfClass(EndCrystal.class, searchBox)) {
            if (isCurrent(level, crystal) && crystal.distanceToSqr(x, y, z) <= 144.0) {
                markDead(crystal, now);
            }
        }
    }

    /**
     * Queries live crystals intersecting the two-block placement volume above the support.
     * @param level level to query; null returns false
     * @param base support position; null returns false
     * @return whether a live, non-removed crystal intersects that volume
     */
    public boolean isPositionBlockedByCrystal(ClientLevel level, BlockPos base) {
        if (level == null || base == null) return false;
        AABB box = AutoCrystalInteractionUtil.predictedCrystalBox(base);
        for (EndCrystal crystal : level.getEntitiesOfClass(EndCrystal.class, box)) {
            if (crystal.isAlive() && !crystal.isRemoved()) return true;
        }
        return false;
    }

    /** Tests exact object identity in the level's current entity index. */
    private static boolean isCurrent(ClientLevel level, EndCrystal crystal) {
        return level != null && crystal != null && crystal.level() == level
                && crystal.isAlive() && !crystal.isRemoved() && level.getEntity(crystal.getId()) == crystal;
    }

    /** Converts the existing predicted-dead lifetime policy to monotonic nanoseconds. */
    static long deadLifetimeNanos(int ping) {
        return TimeUnit.MILLISECONDS.toNanos(Math.max(MIN_DEAD_MS, 2L * Math.max(0, ping)));
    }

    /** Returns the bounded inactivity window, in nanoseconds, for the observed RTT in milliseconds. */
    static long attemptIdleNanos(int ping) {
        return TimeUnit.MILLISECONDS.toNanos(Math.max(MIN_ATTEMPT_IDLE_MS, 4L * Math.max(0, ping)));
    }

    /**
     * Resolves a spawn to at most one support cell, using its containing horizontal cell
     * and nearest integer height for the upper face. Rejects observations outside the
     * existing squared-distance tolerance around that cell's expected origin.
     * @param observed finite crystal origin in world coordinates
     * @return matching support cell, or null outside the tolerance
     */
    static BlockPos matchingSupport(Vec3 observed) {
        if (observed == null || !Double.isFinite(observed.x) || !Double.isFinite(observed.y)
                || !Double.isFinite(observed.z)) return null;
        BlockPos support = BlockPos.containing(observed.x, observed.y - 0.5, observed.z);
        return observed.distanceToSqr(AutoCrystalInteractionUtil.crystalVec(support)) < SPAWN_DISTANCE_SQUARED
                ? support : null;
    }

    /** Associates an observation with the exact entity instance, not only its numeric ID. */
    private record CrystalObservation<T>(EndCrystal crystal, T value) { }
}
