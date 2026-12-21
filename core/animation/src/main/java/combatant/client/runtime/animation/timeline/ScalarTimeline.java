/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import combatant.client.runtime.animation.track.PlaybackTiming;

import java.util.Arrays;
import java.util.Objects;

/** Shared program with independent root repeat, direction, delay and fill policy. */
public record ScalarTimeline(TimelineProgram program, PlaybackTiming timing) {
    public ScalarTimeline {
        Objects.requireNonNull(program);
        Objects.requireNonNull(timing);
        if (program.durationNanos() != timing.durationNanos()) {
            throw new IllegalArgumentException("Timing duration must match timeline program");
        }
    }

    /**
     * Replaces the caller-owned batch with markers crossed between two elapsed timestamps.
     * Forward uses (previous, current], backward uses [current, previous). Fill never emits
     * markers. A seek is silent unless the caller explicitly requests this crossing query.
     * @throws IllegalArgumentException if the complete batch exceeds buffer capacity; the
     * previous batch remains intact. Retry with a larger buffer, or split at distinct timestamps
     */
    public int collectMarkers(long previous, long current, TimelineMarkerBuffer output) {
        return TimelineMarkerTraversal.collect(this, previous, current, Objects.requireNonNull(output));
    }

    /** Root fill gates every leaf; when present, each leaf still obeys its own fill. */
    public float sampleLeaf(int leaf, long elapsedNanos) {
        Objects.checkIndex(leaf, program.leafCount());
        long position = timing.directedTimeNanos(elapsedNanos);
        return position < 0L ? Float.NaN : program.sampleLeaf(leaf, position);
    }

    /** Stateless bulk sampling into caller-owned storage; see {@link TimelineProgram#sampleInto(long, float[], int)}. */
    public void sampleInto(long elapsedNanos, float[] output, int offset) {
        Objects.checkFromIndexSize(offset, program.leafCount(), output.length);
        long position = timing.directedTimeNanos(elapsedNanos);
        if (position < 0L) Arrays.fill(output, offset, offset + program.leafCount(), Float.NaN);
        else program.sampleInto(position, output, offset);
    }

    /** Bulk sampling with reusable local-domain scratch, sized by {@link TimelineProgram#domainScratchSize()}. */
    public void sampleInto(long elapsedNanos, float[] output, int offset, long[] domainScratch) {
        Objects.checkFromIndexSize(offset, program.leafCount(), output.length);
        Objects.checkFromIndexSize(0, program.domainScratchSize(), domainScratch.length);
        long position = timing.directedTimeNanos(elapsedNanos);
        if (position < 0L) Arrays.fill(output, offset, offset + program.leafCount(), Float.NaN);
        else program.sampleInto(position, output, offset, domainScratch);
    }
}
