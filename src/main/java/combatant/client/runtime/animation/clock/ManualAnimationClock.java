/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

/** Explicit timeline for deterministic sampling, preview and tests. */
public final class ManualAnimationClock implements AnimationClock {
    private ClockSnapshot snapshot;

    public ManualAnimationClock() { this(0L); }

    public ManualAnimationClock(long initialNanos) {
        snapshot = new ClockSnapshot(initialNanos, 0L);
    }

    @Override public Domain domain() { return Domain.MANUAL; }
    @Override public ClockSnapshot snapshot() { return snapshot; }

    public ClockSnapshot advance(long deltaNanos) {
        if (deltaNanos < 0L) throw new IllegalArgumentException("Negative manual advance; use seek");
        return snapshot = snapshot.advanceTo(Math.addExact(snapshot.timeNanos(), deltaNanos));
    }

    /** A seek starts a new epoch even when the requested time equals the current time. */
    public ClockSnapshot seek(long timeNanos) {
        return snapshot = snapshot.discontinuity(timeNanos);
    }
}
