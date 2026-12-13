/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import java.util.stream.IntStream;

import static combatant.client.runtime.animation.timeline.TimelineNode.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Direction.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Fill.*;
import static org.junit.jupiter.api.Assertions.*;

class TimelineRateTest {
    private static TimelineNode tween(long duration, PlaybackTiming.Fill fill) {
        return track(new ScalarTween(0, 10, new PlaybackTiming(0, duration, 1, NORMAL, fill), Easing.LINEAR));
    }

    @Test void rateChangesSequenceSpanAndPreservesLeafFill() {
        var program = TimelineProgram.compile(sequence(waitFor(3), rate(2, 1, tween(9, BOTH)),
                tween(4, NONE)));
        assertEquals(12L, program.durationNanos());
        assertEquals(3L, program.leafStartNanos(0));
        assertEquals(8L, program.leafStartNanos(1));
        assertEquals(0f, program.sampleLeaf(0, 2));
        assertEquals(40f / 9f, program.sampleLeaf(0, 5), 1e-6f);
        assertEquals(10f, program.sampleLeaf(0, 8));
        assertTrue(Float.isNaN(program.sampleLeaf(1, 7)));
        assertEquals(5f, program.sampleLeaf(1, 10));
    }

    @Test void nestedRoundingIsNotCollapsedIntoProductOfRates() {
        var program = TimelineProgram.compile(rate(2, 3, sequence(waitFor(1),
                rate(3, 2, sequence(waitFor(1), marker(7), tween(3, BOTH))))));
        // Outer local time at root 2 is 1; inner elapsed is 0. At root 3 it is 1.
        assertEquals(6L, program.durationNanos());
        assertEquals(3L, program.leafStartNanos(0));
        assertEquals(3L, program.markerTimeNanos(0));
        assertEquals(0f, program.sampleLeaf(0, 2));
        assertEquals(0f, program.sampleLeaf(0, 3));
        assertEquals(20f / 3f, program.sampleLeaf(0, 5), 1e-6f);
        assertEquals(10f, program.sampleLeaf(0, 6));
    }

    @Test void quantizedMarkersKeepStableTieOrderAcrossAlternateAndBackwardTraversal() {
        var program = TimelineProgram.compile(rate(3, 1, sequence(waitFor(1), marker(4),
                waitFor(1), marker(5), waitFor(1), marker(6), waitFor(3), marker(7))));
        assertEquals(2L, program.durationNanos());
        var timeline = new ScalarTimeline(program, new PlaybackTiming(2, 2, 2, ALTERNATE, BOTH));
        var buffer = new TimelineMarkerBuffer(8);
        assertEquals(8, timeline.collectMarkers(1, 6, buffer));
        assertArrayEquals(new int[]{4, 5, 6, 7, 7, 6, 5, 4},
                IntStream.range(0, 8).map(buffer::id).toArray());
        assertArrayEquals(new long[]{3, 3, 3, 4, 4, 5, 5, 5},
                IntStream.range(0, 8).mapToLong(buffer::elapsedNanos).toArray());
        assertEquals(8, timeline.collectMarkers(7, 2, buffer));
        assertEquals(1L, buffer.iteration(0));
        assertEquals(0L, buffer.iteration(7));
    }

    @Test void bulkScratchMatchesIndividualSamplingAndChecksBoundsBeforeWrites() {
        var program = TimelineProgram.compile(parallel(rate(2, 3, parallel(tween(7, NONE),
                rate(5, 2, tween(10, BOTH)))), at(2, rate(3, 2, tween(9, BACKWARDS)))));
        var timeline = new ScalarTimeline(program, new PlaybackTiming(2, program.durationNanos(), 2, ALTERNATE, NONE));
        var scratch = new long[program.domainScratchSize()];
        assertEquals(4, scratch.length);
        float[] output = {99, 99, 99, 99, 99};
        for (long t = 0; t <= timeline.timing().endNanos(); t++) {
            timeline.sampleInto(t, output, 1, scratch);
            for (int i = 0; i < program.leafCount(); i++) assertEquals(timeline.sampleLeaf(i, t), output[i + 1]);
            assertEquals(99f, output[0]);
            assertEquals(99f, output[4]);
        }
        assertThrows(IndexOutOfBoundsException.class, () -> timeline.sampleInto(0, output, 1, new long[1]));
        assertTrue(Float.isNaN(output[1]));
    }

    @Test void longLimitsDoNotOverflowIntermediateProductsOrBeforeSentinel() {
        var program = TimelineProgram.compile(parallel(waitFor(Long.MAX_VALUE),
                rate(Integer.MAX_VALUE, Integer.MAX_VALUE - 1, sequence(waitFor(Long.MAX_VALUE - 1), marker(3), tween(1, BOTH)))));
        long start = program.leafStartNanos(0);
        assertTrue(start < Long.MAX_VALUE);
        assertEquals(start, program.markerTimeNanos(0));
        assertEquals(0f, program.sampleLeaf(0, start - 1));
        assertEquals(10f, program.sampleLeaf(0, Long.MAX_VALUE));
        var before = TimelineProgram.compile(at(1, rate(2, 1, at(Long.MAX_VALUE, tween(0, NONE)))));
        assertTrue(Float.isNaN(before.sampleLeaf(0, 0)));
        assertThrows(IllegalArgumentException.class, () -> TimelineProgram.compile(rate(1, 2, waitFor(Long.MAX_VALUE))));
        assertThrows(IllegalArgumentException.class, () -> rate(0, 1, waitFor(1)));
        assertThrows(IllegalArgumentException.class, () -> rate(1, -1, waitFor(1)));
    }
}
