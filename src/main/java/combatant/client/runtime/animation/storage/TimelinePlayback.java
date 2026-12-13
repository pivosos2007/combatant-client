/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.storage;

import combatant.client.runtime.animation.timeline.ScalarTimeline;
import combatant.client.runtime.animation.timeline.TimelineMarkerBuffer;
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;

import java.util.Arrays;
import java.util.Objects;

/** Variable-width buffers owned by one timeline activation. Allocated only at admission. */
final class TimelinePlayback {
    final ScalarTimeline timeline;
    final float[] output;
    final TimelineMarkerBuffer pending;
    private final TimelineOutputBindings bindings;
    private final TimelineOutputBindings.Scratch scratch;
    private final float[] base, next;
    private final TimelineMarkerBuffer crossing;
    long elapsed = -1L;
    ScalarAnimationStore.TimelineFailure failure;

    TimelinePlayback(ScalarTimeline timeline, TimelineOutputBindings bindings, float[] base, int markerCapacity) {
        this.timeline = Objects.requireNonNull(timeline);
        this.bindings = Objects.requireNonNull(bindings);
        if (base.length != bindings.targetCount() || markerCapacity < 0 || markerCapacity > 65536) {
            throw new IllegalArgumentException("Invalid timeline output or marker capacity");
        }
        this.base = base.clone();
        scratch = bindings.newScratch();
        output = new float[base.length];
        next = new float[base.length];
        Arrays.fill(output, Float.NaN);
        pending = new TimelineMarkerBuffer(markerCapacity);
        crossing = new TimelineMarkerBuffer(markerCapacity);
        // Admission is transactional: a failure here has not acquired a live slot.
        sample(0L);
    }

    /** Computes output and crossing batch before mutating the retained publication. */
    boolean sample(long nowElapsed) {
        try {
            timeline.collectMarkers(elapsed, nowElapsed, crossing);
            if (crossing.size() > pending.capacity() - pending.size()) {
                throw new IllegalArgumentException("Pending marker batch exceeds capacity");
            }
        } catch (IllegalArgumentException ex) {
            failure = ScalarAnimationStore.TimelineFailure.MARKER_CAPACITY;
            throw ex;
        }
        try {
            bindings.sampleInto(timeline, nowElapsed, base, 0, next, 0, scratch);
        } catch (IllegalArgumentException ex) {
            failure = ScalarAnimationStore.TimelineFailure.OUTPUT;
            throw ex;
        }
        pending.appendFrom(crossing);
        boolean changed = !Arrays.equals(output, next);
        if (changed) System.arraycopy(next, 0, output, 0, output.length);
        elapsed = nowElapsed;
        return changed;
    }

    boolean clearOutputs() {
        boolean changed = false;
        for (int i = 0; i < output.length; i++) {
            changed |= !Float.isNaN(output[i]);
            output[i] = Float.NaN;
        }
        return changed;
    }
}
