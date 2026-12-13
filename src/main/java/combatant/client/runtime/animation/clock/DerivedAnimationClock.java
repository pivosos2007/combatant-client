/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

import java.util.Objects;

/**
 * Owner-affine child timeline. Update the parent before the child. Rate changes and pauses
 * preserve the published child time; an observed parent epoch change freezes the last child
 * sample and starts a new child epoch. Intermediate parent epochs are not replayed.
 */
public final class DerivedAnimationClock implements AnimationClock {
    private final AnimationClock parent;
    private ClockSnapshot parentAnchor;
    private ClockSnapshot snapshot;
    private long childAnchorNanos;
    private double rate;
    private boolean paused;

    public DerivedAnimationClock(AnimationClock parent, long initialNanos, double rate) {
        this.parent = Objects.requireNonNull(parent);
        this.rate = requireRate(rate);
        parentAnchor = parent.snapshot();
        snapshot = new ClockSnapshot(initialNanos, 0L);
        childAnchorNanos = initialNanos;
    }

    @Override public Domain domain() { return Domain.DERIVED; }
    @Override public ClockSnapshot snapshot() { return snapshot; }
    public double rate() { return rate; }
    public boolean paused() { return paused; }

    /**
     * Samples the parent's published time without advancing it. The rate applies to elapsed
     * time since the last anchor, so sub-nanosecond intervals accumulate across updates.
     */
    public ClockSnapshot update() { return update(parent.snapshot()); }

    public ClockSnapshot setRate(double nextRate) {
        nextRate = requireRate(nextRate);
        ClockSnapshot observed = parent.snapshot();
        update(observed);
        if (rate != nextRate) {
            reanchor(observed);
            rate = nextRate;
        }
        return snapshot;
    }

    public ClockSnapshot setPaused(boolean nextPaused) {
        ClockSnapshot observed = parent.snapshot();
        update(observed);
        if (paused != nextPaused) {
            reanchor(observed);
            paused = nextPaused;
        }
        return snapshot;
    }

    /** Explicit seek replaces the current time and anchors to the parent's latest snapshot. */
    public ClockSnapshot seek(long timeNanos) {
        ClockSnapshot next = snapshot.discontinuity(timeNanos);
        ClockSnapshot observed = parent.snapshot();
        snapshot = next;
        reanchor(observed);
        return snapshot;
    }

    private ClockSnapshot update(ClockSnapshot observed) {
        if (observed.epoch() != parentAnchor.epoch()) {
            snapshot = snapshot.discontinuity(snapshot.timeNanos());
            reanchor(observed);
            return snapshot;
        }
        if (paused || rate == 0.0) return snapshot;
        long elapsed = observed.timeNanos() - parentAnchor.timeNanos();
        long offset = scale(elapsed, rate);
        return snapshot = snapshot.advanceTo(Math.addExact(childAnchorNanos, offset));
    }

    private void reanchor(ClockSnapshot observed) {
        parentAnchor = observed;
        childAnchorNanos = snapshot.timeNanos();
    }

    private static double requireRate(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite playback rate");
        return value == 0.0 ? 0.0 : value;
    }

    private static long scale(long elapsed, double rate) {
        if (rate == 1.0) return elapsed;
        if (rate == -1.0) return -elapsed;
        double scaled = Math.rint(elapsed * rate);
        if (!Double.isFinite(scaled) || scaled < -0x1.0p63 || scaled >= 0x1.0p63)
            throw new ArithmeticException("Scaled clock interval overflow");
        return (long) scaled;
    }
}
