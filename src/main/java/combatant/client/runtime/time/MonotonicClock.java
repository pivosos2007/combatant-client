/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.time;

import java.time.Duration;
import java.util.Objects;

/** Process-local interval clock. Its timestamps are not wall time or simulation ticks. */
public final class MonotonicClock {
    private MonotonicClock() { }

    public static long nowNanos() { return System.nanoTime(); }

    public static long durationNanos(Duration duration) {
        long nanos = Objects.requireNonNull(duration).toNanos();
        if (nanos < 0 || nanos > Long.MAX_VALUE / 2)
            throw new IllegalArgumentException("Duration outside monotonic interval range");
        return nanos;
    }

    public static long deadlineAfter(Duration duration) {
        return nowNanos() + durationNanos(duration);
    }

    public static boolean reached(long now, long deadline) { return now - deadline >= 0; }
    public static long remainingNanos(long now, long deadline) { return Math.max(0L, deadline - now); }
    public static long elapsedNanos(long start, long end) { return end - start; }
}
