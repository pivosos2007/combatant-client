/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

import java.util.Objects;

/**
 * Clock fed by an external monotonic timestamp at a render, simulation or real-time boundary.
 * The source timestamp has arbitrary origin and may wrap as a signed long. The owner must
 * supply chronological samples within a half-long interval and reset at source discontinuities.
 * No frame-count or fixed-delta approximation is applied.
 */
public final class BoundaryAnimationClock implements AnimationClock {
    private final Domain domain;
    private long sourceNanos;
    private ClockSnapshot snapshot;

    public BoundaryAnimationClock(Domain domain, long initialSourceNanos) {
        this.domain = Objects.requireNonNull(domain);
        if (domain != Domain.RENDER && domain != Domain.GAME && domain != Domain.REALTIME)
            throw new IllegalArgumentException("Expected boundary clock domain");
        sourceNanos = initialSourceNanos;
        snapshot = new ClockSnapshot(0L, 0L);
    }

    @Override public Domain domain() { return domain; }
    @Override public ClockSnapshot snapshot() { return snapshot; }

    /**
     * Advances by the actual source interval. A repeated timestamp is idempotent; a backwards
     * or out-of-range interval is rejected without modifying the clock.
     */
    public ClockSnapshot update(long nextSourceNanos) {
        long elapsed = nextSourceNanos - sourceNanos;
        if (elapsed < 0L || elapsed > ClockSnapshot.MAX_ABS_NANOS)
            throw new IllegalArgumentException("Invalid boundary interval; reset required");
        ClockSnapshot next = snapshot.advanceTo(Math.addExact(snapshot.timeNanos(), elapsed));
        sourceNanos = nextSourceNanos;
        return snapshot = next;
    }

    /** Reanchors the source and publishes a new epoch, for example after a world change. */
    public ClockSnapshot reset(long nextSourceNanos, long timeNanos) {
        ClockSnapshot next = snapshot.discontinuity(timeNanos);
        sourceNanos = nextSourceNanos;
        return snapshot = next;
    }
}
