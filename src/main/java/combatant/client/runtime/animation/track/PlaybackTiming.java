/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import combatant.client.runtime.animation.clock.ClockSnapshot;

import java.util.Objects;

/**
 * Immutable analytic timing in domain-local nanoseconds. Iterations count the initial
 * traversal; -1 repeats indefinitely. Active intervals are half-open, and a finite
 * terminal boundary belongs to AFTER even when duration is zero.
 */
public record PlaybackTiming(long delayNanos, long durationNanos, long iterations,
                             Direction direction, Fill fill) {
    public static final long INFINITE = -1L;

    public enum Phase { BEFORE, ACTIVE, AFTER }
    public enum Direction { NORMAL, REVERSE, ALTERNATE, ALTERNATE_REVERSE }
    public enum Fill {
        NONE(false, false), BACKWARDS(true, false), FORWARDS(false, true), BOTH(true, true);

        private final boolean before;
        private final boolean after;

        Fill(boolean before, boolean after) {
            this.before = before;
            this.after = after;
        }

        public boolean before() { return before; }
        public boolean after() { return after; }
    }

    public PlaybackTiming {
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(fill, "fill");
        if (delayNanos < 0 || durationNanos < 0 || (iterations != INFINITE && iterations < 1)) {
            throw new IllegalArgumentException("Invalid playback timing");
        }
        if (iterations == INFINITE && durationNanos == 0) {
            throw new IllegalArgumentException("Zero-duration infinite playback");
        }
        if (iterations != INFINITE && durationNanos > (Long.MAX_VALUE - delayNanos) / iterations) {
            throw new IllegalArgumentException("Playback interval overflow");
        }
    }

    public boolean infinite() { return iterations == INFINITE; }

    /** @return finite end relative to the playback origin, or throws for an infinite definition */
    public long endNanos() {
        if (infinite()) throw new IllegalStateException("Infinite playback has no end");
        return delayNanos + durationNanos * iterations;
    }

    public Phase phase(long elapsedNanos) {
        if (elapsedNanos < delayNanos) return Phase.BEFORE;
        if (!infinite() && elapsedNanos >= endNanos()) return Phase.AFTER;
        return Phase.ACTIVE;
    }

    public boolean finished(long elapsedNanos) {
        return !infinite() && elapsedNanos >= endNanos();
    }

    /**
     * Directed normalized progress, or NaN when the fill policy supplies no value.
     * At an interior iteration boundary the next iteration starts immediately.
     * At the terminal boundary the last iteration's endpoint wins.
     */
    public double progress(long elapsedNanos) {
        if (elapsedNanos < delayNanos) return fill.before() ? initialProgress() : Double.NaN;
        long activeNanos = elapsedNanos - delayNanos;
        if (!infinite() && activeNanos >= durationNanos * iterations) {
            return fill.after() ? terminalProgress() : Double.NaN;
        }
        long iteration = activeNanos / durationNanos;
        long remainder = activeNanos % durationNanos;
        double fraction = (double) remainder / durationNanos;
        return reversed(iteration) ? 1.0 - fraction : fraction;
    }

    /**
     * Exact directed position within one traversal, in nanoseconds. Returns -1
     * when fill is absent. Unlike normalized progress, adjacent large timestamps
     * remain distinguishable for keyframe lookup.
     */
    public long directedTimeNanos(long elapsedNanos) {
        if (elapsedNanos < delayNanos) return fill.before() ? (reversed(0) ? durationNanos : 0L) : -1L;
        long activeNanos = elapsedNanos - delayNanos;
        if (!infinite() && activeNanos >= durationNanos * iterations) {
            return fill.after() ? (reversed(iterations - 1) ? 0L : durationNanos) : -1L;
        }
        long iteration = activeNanos / durationNanos;
        long remainder = activeNanos % durationNanos;
        return reversed(iteration) ? durationNanos - remainder : remainder;
    }

    public double initialProgress() { return reversed(0) ? 1.0 : 0.0; }

    /** Terminal directed endpoint independent of fill; used to retain the final output. */
    public double terminalProgress() {
        if (infinite()) throw new IllegalStateException("Infinite playback has no terminal endpoint");
        return reversed(iterations - 1) ? 0.0 : 1.0;
    }

    /** Direction of an admitted traversal; iteration is zero-based. */
    public boolean isReversed(long iteration) {
        if (iteration < 0 || (!infinite() && iteration >= iterations)) {
            throw new IllegalArgumentException("Iteration outside playback");
        }
        return reversed(iteration);
    }

    private boolean reversed(long iteration) {
        return switch (direction) {
            case NORMAL -> false;
            case REVERSE -> true;
            case ALTERNATE -> (iteration & 1L) != 0;
            case ALTERNATE_REVERSE -> (iteration & 1L) == 0;
        };
    }

    /**
     * Computes elapsed time between snapshots from the same clock instance and epoch.
     * Caller must establish clock identity; a seek/reset requires explicit reanchoring.
     */
    public static long elapsed(ClockSnapshot origin, ClockSnapshot now) {
        if (origin.epoch() != now.epoch()) throw new IllegalArgumentException("Clock epoch changed");
        return now.timeNanos() - origin.timeNanos();
    }
}
