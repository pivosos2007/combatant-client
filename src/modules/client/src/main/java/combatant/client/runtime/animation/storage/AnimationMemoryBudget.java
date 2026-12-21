/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.storage;

import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.timeline.ScalarTimeline;
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;
import combatant.client.runtime.animation.track.ScalarKeyframe;
import combatant.client.runtime.animation.track.ScalarTimedTrack;
import combatant.client.runtime.animation.track.ScalarTween;

/**
 * Process-wide logical admission budget, not a JVM heap measurement. Estimates include
 * array payloads, reference/header allowances and deliberately overcharge shared definitions.
 * Reservations change only at ownership boundaries, never in the store's sampling loop.
 */
public final class AnimationMemoryBudget {
    public static final long DEFAULT_LIMIT = 512L * 1024 * 1024;
    private static final AnimationMemoryBudget SHARED = new AnimationMemoryBudget(DEFAULT_LIMIT);
    private final long limit;
    private long used, peakUsed, rejectedReservations;

    public AnimationMemoryBudget(long limit) {
        if (limit < 0L) throw new IllegalArgumentException("Negative animation budget");
        this.limit = limit;
    }

    public static AnimationMemoryBudget shared() { return SHARED; }
    public long limit() { return limit; }
    public synchronized long used() { return used; }

    /** Caller-owned coherent snapshot. Reuse one instance on the sampling thread. */
    public static final class Statistics {
        private long limit;
        private long used;
        private long peakUsed;
        private long rejectedReservations;

        public long limit() { return limit; }
        public long used() { return used; }
        public long peakUsed() { return peakUsed; }
        public long rejectedReservations() { return rejectedReservations; }
    }

    public synchronized void copyStatistics(Statistics destination) {
        destination.limit = limit;
        destination.used = used;
        destination.peakUsed = peakUsed;
        destination.rejectedReservations = rejectedReservations;
    }

    public static final class Exhausted extends IllegalStateException {
        private Exhausted(long requested, long available) {
            super("Animation budget exhausted: requested " + requested + ", available " + available);
        }
    }

    public Reservation reserve(long bytes) {
        var reservation = new Reservation(this);
        reservation.grow(bytes);
        return reservation;
    }

    public static final class Reservation implements AutoCloseable {
        private final AnimationMemoryBudget budget;
        private long bytes, peakBytes;
        private boolean closed;

        private Reservation(AnimationMemoryBudget budget) { this.budget = budget; }
        public long bytes() { synchronized (budget) { return bytes; } }
        public long peakBytes() { synchronized (budget) { return peakBytes; } }

        public void grow(long amount) {
            if (amount < 0L) throw new IllegalArgumentException("Negative reservation growth");
            synchronized (budget) {
                if (closed) throw new IllegalStateException("Closed animation reservation");
                if (amount > budget.limit - budget.used) {
                    budget.rejectedReservations++;
                    throw new Exhausted(amount, budget.limit - budget.used);
                }
                budget.used += amount;
                bytes += amount;
                budget.peakUsed = Math.max(budget.peakUsed, budget.used);
                peakBytes = Math.max(peakBytes, bytes);
            }
        }

        public void shrink(long amount) {
            synchronized (budget) {
                if (closed || amount < 0L || amount > bytes) throw new IllegalArgumentException("Invalid reservation release");
                bytes -= amount;
                budget.used -= amount;
            }
        }

        @Override public void close() {
            synchronized (budget) {
                if (closed) return;
                budget.used -= bytes;
                bytes = 0L;
                closed = true;
            }
        }
    }

    /** Precharges all fixed columns, including lazy specialized buckets and queues. */
    public static long storeBytes(int capacity) { return 4096L + 480L * capacity; }

    public static long easingBytes(EasingCurve curve) {
        return 96L + (curve instanceof EasingCurve.Sampled sampled ? 4L * sampled.size() : 0L);
    }

    public static long timedBytes(ScalarTimedTrack track) {
        return 192L + switch (track) {
            case ScalarTween tween -> easingBytes(tween.easing());
            case ScalarKeyframe keyframe -> keyframe.clip().estimatedRetainedBytes();
        };
    }

    /** Charges retained immutable graph and scratch/pending/crossing buffers per activation. */
    public static long timelineBytes(ScalarTimeline timeline, TimelineOutputBindings routing, int markerCapacity) {
        if (markerCapacity < 0 || markerCapacity > 65536) throw new IllegalArgumentException("Invalid marker capacity");
        var program = timeline.program();
        long bytes = 2048L + 64L * program.leafCount() + 96L * program.domainScratchSize()
                + 24L * program.markerCount() + 32L * routing.bindingCount()
                + 32L * routing.targetCount() + 48L * markerCapacity;
        for (int i = 0; i < program.leafCount(); i++) bytes = Math.addExact(bytes, timedBytes(program.leafTrack(i)));
        return bytes;
    }

    /** Bounded decode allowance. Old and replacement tables are charged concurrently. */
    public static long definitionBytes(int wireBytes) {
        if (wireBytes < 0) throw new IllegalArgumentException("Negative definition size");
        return 4096L + 12L * wireBytes;
    }

    /** Worst-case target routes, maps, command arrays and reusable receipt scratch. */
    public static long sessionBytes(int routes, int commands) {
        return 4096L + 12288L * routes + 96L * commands + 32768L;
    }
}
