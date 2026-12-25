/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Immutable snapshot of an interaction-attempt counter and its last observation.
 * The owning tracker supplies a monotonic timestamp and an inactivity limit.
 * Neither the count nor the timestamp proves server acceptance or refusal.
 */
public final class AutoCrystalAttempt {
    /** Last observation in the caller's monotonic nanosecond time domain. */
    private final long time;
    private final int attempts;
    private final float distanceSq;
    private final Vec3 pos;

    /**
     * Captures a count and samples squared distance at construction time.
     * @param player local player used for the sample; null records zero distance
     * @param time last observation from {@link System#nanoTime()}
     * @param attempts current attempt count
     * @param pos observed world position; null records zero distance
     */
    public AutoCrystalAttempt(LocalPlayer player, long time, int attempts, Vec3 pos) {
        this.time = time;
        this.attempts = attempts;
        this.pos = pos;
        this.distanceSq = player != null && pos != null ? (float) player.distanceToSqr(pos) : 0.0f;
    }

    /**
     * Refreshes the timestamp and sampled distance and increments the count without overflow.
     * @param player local player used for the new sample; null records zero distance
     * @param now new observation in the same monotonic nanosecond time domain
     * @return new attempt snapshot; the original is unchanged
     */
    public AutoCrystalAttempt incremented(LocalPlayer player, long now) {
        int count = attempts == Integer.MAX_VALUE ? attempts : attempts + 1;
        return new AutoCrystalAttempt(player, now, count, pos);
    }

    /**
     * Tests inactivity or distance invalidation. The distance comparison uses the
     * difference of squared distances, not the displacement of the player.
     * @param player current local player
     * @param now current monotonic time in nanoseconds
     * @param idleNanos positive inactivity limit in nanoseconds
     * @return true on expiry, absent player/position, or squared distance change of at least 1
     */
    public boolean shouldRemove(LocalPlayer player, long now, long idleNanos) {
        return isExpiredAt(now, idleNanos) || player == null || pos == null
                || Math.abs(distanceSq - (float) player.distanceToSqr(pos)) >= 1.0f;
    }

    /**
     * Tests the inclusive inactivity boundary using elapsed monotonic time.
     * Subtraction remains valid across signed counter wrap for intervals below 2^63 ns.
     * @param now current monotonic time in nanoseconds
     * @param idleNanos positive inactivity limit in nanoseconds
     * @return whether the last observation is at least that old
     */
    boolean isExpiredAt(long now, long idleNanos) {
        return now - time >= idleNanos;
    }

    /**
     * Tests the count threshold without consulting elapsed time.
     * @param ping observed latency in milliseconds
     * @return whether the count is at least the greater of 1 and latency divided by 25
     */
    public boolean canSetBlocked(int ping) {
        return attempts >= Math.max(1.0f, ping / 25.0f);
    }
}
