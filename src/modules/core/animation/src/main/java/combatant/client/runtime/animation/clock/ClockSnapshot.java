/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

/**
 * Detached timeline sample in nanoseconds. The signed range permits reverse playback while
 * keeping subtraction between any two admitted timestamps representable as a long.
 */
public record ClockSnapshot(long timeNanos, long epoch) {
    public static final long MAX_ABS_NANOS = Long.MAX_VALUE / 2;

    public ClockSnapshot {
        requireTime(timeNanos);
        if (epoch < 0) throw new IllegalArgumentException("Negative clock epoch");
    }

    static long requireTime(long nanos) {
        if (nanos < -MAX_ABS_NANOS || nanos > MAX_ABS_NANOS)
            throw new IllegalArgumentException("Timestamp outside animation clock range");
        return nanos;
    }

    ClockSnapshot advanceTo(long nanos) {
        return nanos == timeNanos ? this : new ClockSnapshot(nanos, epoch);
    }

    ClockSnapshot discontinuity(long nanos) {
        return new ClockSnapshot(nanos, Math.incrementExact(epoch));
    }
}
