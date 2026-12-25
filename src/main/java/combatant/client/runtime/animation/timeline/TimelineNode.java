/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import combatant.client.runtime.animation.track.ScalarTimedTrack;

import java.util.List;
import java.util.Objects;

/** Immutable structural composition. Groups place children; playback fill belongs to tracks. */
public sealed interface TimelineNode permits TimelineNode.Track, TimelineNode.Wait,
        TimelineNode.Group, TimelineNode.At, TimelineNode.Marker, TimelineNode.Rate {
    enum Arrangement { SEQUENCE, PARALLEL, STAGGER }

    /** A finite child track; repeats and delay are included in its span. */
    record Track(ScalarTimedTrack definition) implements TimelineNode {
        public Track {
            Objects.requireNonNull(definition);
            if (definition.timing().infinite()) throw new IllegalArgumentException("Infinite child track");
        }
    }

    /** A zero-span event occurrence with an application-defined nonnegative ID. */
    record Marker(int id) implements TimelineNode {
        public Marker {
            if (id < 0) throw new IllegalArgumentException("Negative marker ID");
        }
    }

    record Wait(long durationNanos) implements TimelineNode {
        public Wait {
            if (durationNanos < 0L) throw new IllegalArgumentException("Negative wait");
        }
    }

    /** Stagger places child i at i * interval; child durations do not affect that offset. */
    record Group(Arrangement arrangement, long intervalNanos, List<TimelineNode> children) implements TimelineNode {
        public Group {
            Objects.requireNonNull(arrangement);
            if (intervalNanos < 0L || (arrangement != Arrangement.STAGGER && intervalNanos != 0L)) {
                throw new IllegalArgumentException("Invalid group interval");
            }
            children = List.copyOf(children);
        }
    }

    /** Nonnegative placement relative to the parent; can overlap siblings in parallel groups. */
    record At(long offsetNanos, TimelineNode child) implements TimelineNode {
        public At {
            if (offsetNanos < 0L) throw new IllegalArgumentException("Negative offset");
            Objects.requireNonNull(child);
        }
    }

    /** Positive rational local nanoseconds per parent nanosecond. */
    record Rate(int numerator, int denominator, TimelineNode child) implements TimelineNode {
        public Rate {
            if (numerator <= 0 || denominator <= 0) throw new IllegalArgumentException("Nonpositive timeline rate");
            Objects.requireNonNull(child);
            int a = numerator, b = denominator;
            while (b != 0) {
                int remainder = a % b;
                a = b;
                b = remainder;
            }
            numerator /= a;
            denominator /= a;
        }
    }

    static TimelineNode rate(int numerator, int denominator, TimelineNode child) {
        return new Rate(numerator, denominator, child);
    }
    static TimelineNode track(ScalarTimedTrack definition) { return new Track(definition); }
    static TimelineNode marker(int id) { return new Marker(id); }
    static TimelineNode waitFor(long durationNanos) { return new Wait(durationNanos); }
    static TimelineNode at(long offsetNanos, TimelineNode child) { return new At(offsetNanos, child); }
    static TimelineNode sequence(TimelineNode... children) {
        return new Group(Arrangement.SEQUENCE, 0L, List.of(children));
    }
    static TimelineNode parallel(TimelineNode... children) {
        return new Group(Arrangement.PARALLEL, 0L, List.of(children));
    }
    static TimelineNode stagger(long intervalNanos, TimelineNode... children) {
        return new Group(Arrangement.STAGGER, intervalNanos, List.of(children));
    }
}
