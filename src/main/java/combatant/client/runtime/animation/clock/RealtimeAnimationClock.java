/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

import combatant.client.runtime.time.MonotonicClock;

import java.util.Objects;
import java.util.function.LongSupplier;

/** Process-local, pause-independent time sampled explicitly by the owner at its update boundary. */
public final class RealtimeAnimationClock implements AnimationClock {
    private final LongSupplier source;
    private final BoundaryAnimationClock timeline;

    public RealtimeAnimationClock() { this(MonotonicClock::nowNanos); }

    RealtimeAnimationClock(LongSupplier source) {
        this.source = Objects.requireNonNull(source);
        timeline = new BoundaryAnimationClock(Domain.REALTIME, source.getAsLong());
    }

    @Override public Domain domain() { return Domain.REALTIME; }
    @Override public ClockSnapshot snapshot() { return timeline.snapshot(); }

    /** Samples the source once; repeated reads of the returned snapshot do not resample it. */
    public ClockSnapshot update() { return timeline.update(source.getAsLong()); }

    public ClockSnapshot reset(long timeNanos) {
        ClockSnapshot.requireTime(timeNanos);
        return timeline.reset(source.getAsLong(), timeNanos);
    }
}
