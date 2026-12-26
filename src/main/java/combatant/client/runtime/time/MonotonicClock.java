/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.time;

import java.time.Duration;
import java.util.Objects;

/**
 * Process-local interval clock backed by {@link System#nanoTime()}.
 *
 * <p>All timestamps and intervals use nanoseconds. The timestamp origin is arbitrary;
 * absolute values may be negative and may wrap. Compare timestamps by subtraction,
 * with differences representable as signed longs. Do not persist these timestamps
 * or compare them with wall time, simulation ticks or timestamps from another JVM.
 */
public final class MonotonicClock {
    private MonotonicClock() { }

    /**
     * Returns the current timestamp from the process-local interval clock.
     * @return an arbitrary-origin timestamp in nanoseconds
     */
    public static long nowNanos() { return System.nanoTime(); }

    /**
     * Converts a duration to a bounded, nonnegative scheduling interval.
     * @param duration the interval to convert
     * @return nanoseconds in the inclusive range from zero to {@code Long.MAX_VALUE / 2}
     * @throws NullPointerException if duration is null
     * @throws ArithmeticException if the conversion to nanoseconds overflows
     * @throws IllegalArgumentException if the converted interval is outside the permitted range
     */
    public static long durationNanos(Duration duration) {
        long nanos = Objects.requireNonNull(duration).toNanos();
        if (nanos < 0 || nanos > Long.MAX_VALUE / 2)
            throw new IllegalArgumentException("Duration outside monotonic interval range");
        return nanos;
    }

    /**
     * Computes a deadline relative to a newly sampled timestamp.
     * The addition may wrap; use {@link #reached(long, long)} rather than comparing absolute values.
     * @param duration the bounded, nonnegative delay
     * @return the deadline in the same time domain as {@link #nowNanos()}
     * @throws NullPointerException if duration is null
     * @throws ArithmeticException if nanosecond conversion overflows
     * @throws IllegalArgumentException if the interval is outside the permitted range
     */
    public static long deadlineAfter(Duration duration) {
        return nowNanos() + durationNanos(duration);
    }

    /**
     * Tests a deadline using signed subtraction, including across timestamp wraparound.
     * @param now the sampled timestamp
     * @param deadline the deadline in the same time domain, within a representable interval
     * @return true if the deadline has been reached or passed
     */
    public static boolean reached(long now, long deadline) { return now - deadline >= 0; }
    /**
     * Returns the remaining interval, clamping an expired deadline to zero.
     * @param now the sampled timestamp
     * @param deadline the deadline in the same time domain, within a representable interval
     * @return the nonnegative remaining nanoseconds
     */
    public static long remainingNanos(long now, long deadline) { return Math.max(0L, deadline - now); }
    /**
     * Computes the signed difference between two timestamps in the same time domain.
     * @param start the first timestamp
     * @param end the second timestamp, within a representable interval of start
     * @return the difference in nanoseconds; negative when end precedes start
     */
    public static long elapsedNanos(long start, long end) { return end - start; }
}
