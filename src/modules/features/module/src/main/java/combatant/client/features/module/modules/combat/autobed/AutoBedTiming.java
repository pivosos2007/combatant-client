/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autobed;

/**
 * Process-local elapsed timing and the local reservation policy for AutoBed.
 * Timestamps are monotonic milliseconds, not wall-clock or persisted values.
 * The phase operations are pure; the module owns world observations, action
 * admission, data identity and mutation of the reservation.
 */
public final class AutoBedTiming {
    /** Uninitialized timestamp, distinct from a valid zero at clock initialization. */
    public static final long UNSET_MS = Long.MIN_VALUE;
    /** Origin used before rounding to milliseconds, independent of system date. */
    private static final long CLOCK_ORIGIN_NANOS = System.nanoTime();

    private AutoBedTiming() {
    }

    /**
     * Samples the process-local monotonic clock.
     * @return elapsed milliseconds since this clock initialized
     */
    public static long nowMs() {
        return (System.nanoTime() - CLOCK_ORIGIN_NANOS) / 1_000_000L;
    }

    /**
     * Computes elapsed time without treating a concurrently published later
     * timestamp as negative age.
     * @param now sampled monotonic milliseconds
     * @param since earlier timestamp in the same clock domain, or UNSET_MS
     * @return nonnegative age, or Long.MAX_VALUE for an unset reference
     */
    public static long elapsedMs(long now, long since) {
        return since == UNSET_MS ? Long.MAX_VALUE : Math.max(0L, now - since);
    }

    /**
     * Computes remaining configured delay from the latest admitted action.
     * @param now sampled monotonic milliseconds
     * @param since action timestamp or UNSET_MS
     * @param delay configured delay in milliseconds, negative values treated as zero
     * @return nonnegative remaining milliseconds; zero for an unset action
     */
    public static long remainingMs(long now, long since, long delay) {
        return Math.max(0L, Math.max(0L, delay) - elapsedMs(now, since));
    }

    /**
     * Observation and detonation phases of a single reservation. The first
     * eligible detonation following a local placement can bypass its configured
     * delay once. No phase represents server acknowledgement.
     */
    public enum Phase {
        /** No reserved bed. */
        NONE,
        /** Consumed placement awaiting a valid observed pair; overlap recovery is eligible. */
        WAITING_FOR_PLACEMENT,
        /** Observed placed pair with no admitted detonation yet. */
        FIRST_EXPLOSION,
        /** Observed pair subject to the ordinary configured delay. */
        READY,
        /** Consumed detonation awaiting disappearance or its retry deadline. */
        WAITING_FOR_EXPLOSION;

        /** Maximum interval for accepting the first placement observation, in milliseconds. */
        private static final long PLACE_TIMEOUT_MS = 180L;
        /** Minimum interval before retrying a consumed detonation whose pair persists, in milliseconds. */
        private static final long EXPLOSION_TIMEOUT_MS = 320L;

        /**
         * Identifies an observation wait.
         * @return true if this phase owns a bounded local wait
         */
        public boolean isWaiting() {
            return this == WAITING_FOR_PLACEMENT || this == WAITING_FOR_EXPLOSION;
        }

        /**
         * Identifies phases eligible for a separately admitted detonation.
         * @return true if a fresh evaluation may be submitted
         */
        public boolean canExplode() {
            return this == FIRST_EXPLOSION || this == READY;
        }

        /**
         * Determines whether the initial detonation may skip its normal delay.
         * @param instant whether InstantExplode is currently enabled
         * @return true only before the first admitted detonation of an observed placement
         */
        public boolean bypassesExplosionDelay(boolean instant) {
            return instant && this == FIRST_EXPLOSION;
        }

        /**
         * Advances a wait or releases an invalid reservation using one local sample.
         * Placement expiration wins at the exact deadline even if a possible pair
         * is now visible; only a separately validated observation before that
         * deadline may establish the placed pair. During an explosion wait,
         * disappearance releases the reservation and persistence allows an
         * ordinary retry only at the deadline.
         * @param pairPresent whether a matching local cell was found
         * @param waitedMs nonnegative elapsed time in the current wait; ignored in active phases
         * @return next phase, NONE when the reservation must be released
         */
        public Phase advance(boolean pairPresent, long waitedMs) {
            return switch (this) {
                case NONE -> NONE;
                case WAITING_FOR_PLACEMENT -> waitedMs >= PLACE_TIMEOUT_MS ? NONE : this;
                case FIRST_EXPLOSION, READY -> pairPresent ? this : NONE;
                case WAITING_FOR_EXPLOSION -> !pairPresent ? NONE
                        : waitedMs >= EXPLOSION_TIMEOUT_MS ? READY : this;
            };
        }

        /**
         * Freezes a valid local placement observation before the deadline.
         * The caller must first advance the phase and validate the actual pair.
         * @return first-detonation phase if awaiting placement, otherwise unchanged
         */
        public Phase acceptObservation() {
            return this == WAITING_FOR_PLACEMENT ? FIRST_EXPLOSION : this;
        }

        /**
         * Spends the initial delay bypass at actual admission, irrespective of
         * the subsequent vanilla result. A consuming result may separately
         * start an explosion observation wait.
         * @return ordinary ready phase after a first detonation, otherwise unchanged
         */
        public Phase afterExplosionAdmission() {
            return this == FIRST_EXPLOSION ? READY : this;
        }
    }
}
