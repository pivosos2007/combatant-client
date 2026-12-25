/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Portions derived from ThunderHack Recode, copyright (c) 2023-2024 Pan4ur & 06ED.
 * Upstream: https://github.com/Pan4ur/ThunderHack-Recode
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.time;

/**
 * Mutable stopwatch based on the process-local monotonic clock.
 *
 * <p>Elapsed time is truncated to whole milliseconds. The reference time can
 * be reset or offset explicitly; it is not an epoch timestamp or a game tick.
 * Instances are not synchronized and require external coordination when shared
 * between threads. Signed elapsed nanoseconds must remain within the range of
 * a {@code long}; reference arithmetic intentionally permits clock wraparound.
 */
public class Timer {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    /** Reference reading of {@link System#nanoTime()}, in nanoseconds. */
    private long time;

    /** Starts a stopwatch at the current monotonic clock reading. */
    public Timer() {
        reset();
    }

    /**
     * Tests elapsed time without resetting the reference.
     *
     * @param s threshold in seconds, converted to whole milliseconds by a narrowing cast
     * @return whether the elapsed whole milliseconds meet the converted threshold
     */
    public boolean passedS(double s) {
        return getMs(System.nanoTime() - time) >= (long) (s * 1000.0);
    }

    /**
     * Tests elapsed time without resetting the reference.
     *
     * @param ms threshold in milliseconds
     * @return whether at least the supplied number of whole milliseconds has elapsed
     */
    public boolean passedMs(long ms) {
        return getMs(System.nanoTime() - time) >= ms;
    }

    /**
     * Tests the interval and resets the reference to the current reading on success.
     * Missed intervals and any excess elapsed time are discarded; this is not a
     * fixed-rate scheduler.
     *
     * @param ms interval in milliseconds
     * @return whether the threshold was reached and the reference was reset
     */
    public boolean every(long ms) {
        boolean passed = getMs(System.nanoTime() - time) >= ms;
        if (passed) reset();
        return passed;
    }

    /**
     * Offsets the reference so that the requested duration has already elapsed.
     * Negative offsets place the reference in the future. The offset must fit
     * in signed nanoseconds. The subtraction deliberately permits reference
     * wraparound, as required for monotonic-clock difference arithmetic.
     *
     * @param ms requested elapsed time in milliseconds
     * @throws ArithmeticException if the offset cannot be represented in signed nanoseconds;
     *         the previous reference remains unchanged
     */
    public void setMs(long ms) {
        long offsetNanos = Math.multiplyExact(ms, NANOS_PER_MILLI);
        this.time = System.nanoTime() - offsetNanos;
    }

    /**
     * @return signed elapsed whole milliseconds since the current reference
     */
    public long getPassedTimeMs() {
        return getMs(System.nanoTime() - time);
    }

    /** Replaces the reference with the current monotonic clock reading. */
    public void reset() {
        this.time = System.nanoTime();
    }

    /**
     * Converts a nanosecond quantity without consulting the clock.
     *
     * @param time signed quantity in nanoseconds
     * @return milliseconds truncated toward zero
     */
    public long getMs(long time) {
        return time / NANOS_PER_MILLI;
    }

    /**
     * @return signed elapsed whole milliseconds, not the absolute reference reading
     */
    public long getTimeMs() {
        return getMs(System.nanoTime() - time);
    }
}
