/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import combatant.client.runtime.animation.track.PlaybackTiming;
import org.junit.jupiter.api.Test;

import java.util.stream.IntStream;

import static combatant.client.runtime.animation.timeline.TimelineNode.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Direction.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Fill.*;
import static org.junit.jupiter.api.Assertions.*;

class TimelineMarkerTest {
    private static ScalarTimeline timeline(PlaybackTiming.Direction direction, long repeats) {
        var program = TimelineProgram.compile(sequence(marker(1), waitFor(4), marker(2),
                marker(3), waitFor(6), marker(4)));
        return new ScalarTimeline(program, new PlaybackTiming(2, 10, repeats, direction, BOTH));
    }

    private static int[] ids(TimelineMarkerBuffer out) {
        return IntStream.range(0, out.size()).map(out::id).toArray();
    }

    private static long[] times(TimelineMarkerBuffer out) {
        return IntStream.range(0, out.size()).mapToLong(out::elapsedNanos).toArray();
    }

    @Test void nestedMarkersCompileInTimeOrderWithStableTies() {
        var program = TimelineProgram.compile(parallel(at(9, marker(7)),
                sequence(waitFor(3), marker(8), marker(8)), at(3, marker(9))));
        assertEquals(9, program.durationNanos());
        assertEquals(0, program.leafCount());
        assertEquals(4, program.markerCount());
        assertEquals(3, program.markerTimeNanos(0));
        assertEquals(9, program.markerTimeNanos(3));
        var timeline = new ScalarTimeline(program, new PlaybackTiming(0, 9, 1, NORMAL, NONE));
        var out = new TimelineMarkerBuffer(4);
        assertEquals(4, timeline.collectMarkers(-1, 9, out));
        assertArrayEquals(new int[]{8, 8, 9, 7}, ids(out));
        assertEquals(0, out.markerIndex(0));
        assertEquals(1, out.markerIndex(1));
    }

    @Test void forwardCrossingsRespectDelayRepeatBoundariesAndTerminal() {
        var timeline = timeline(NORMAL, 2);
        var out = new TimelineMarkerBuffer(8);
        assertEquals(0, timeline.collectMarkers(-20, 1, out));
        assertEquals(5, timeline.collectMarkers(1, 12, out));
        assertArrayEquals(new int[]{1, 2, 3, 4, 1}, ids(out));
        assertArrayEquals(new long[]{2, 6, 6, 12, 12}, times(out));
        assertEquals(0, out.iteration(3));
        assertEquals(1, out.iteration(4));
        assertEquals(3, timeline.collectMarkers(12, 100, out));
        assertArrayEquals(new int[]{2, 3, 4}, ids(out));
        assertEquals(0, timeline.collectMarkers(100, 101, out));
    }

    @Test void alternateAndBackwardTraversalHaveDeterministicInverseOrder() {
        var timeline = timeline(ALTERNATE, 2);
        var out = new TimelineMarkerBuffer(8);
        assertEquals(8, timeline.collectMarkers(1, 22, out));
        assertArrayEquals(new int[]{1, 2, 3, 4, 4, 3, 2, 1}, ids(out));
        assertArrayEquals(new long[]{2, 6, 6, 12, 12, 18, 18, 22}, times(out));
        assertEquals(8, timeline.collectMarkers(23, 2, out));
        assertArrayEquals(new long[]{22, 18, 18, 12, 12, 6, 6, 2}, times(out));
        assertEquals(1, out.iteration(3));
        assertEquals(0, out.iteration(4));
        var reverse = timeline(REVERSE, 1);
        assertEquals(4, reverse.collectMarkers(1, 12, out));
        assertArrayEquals(new int[]{4, 3, 2, 1}, ids(out));
        assertArrayEquals(new long[]{2, 8, 8, 12}, times(out));
        assertEquals(4, reverse.collectMarkers(13, 2, out));
        assertArrayEquals(new int[]{1, 2, 3, 4}, ids(out));
    }

    @Test void overflowPreservesExistingBatchAndDoesNotScanUnboundedRepeats() {
        var timeline = timeline(ALTERNATE_REVERSE, PlaybackTiming.INFINITE);
        var out = new TimelineMarkerBuffer(2);
        assertEquals(1, timeline.collectMarkers(1, 2, out));
        assertEquals(4, out.id(0));
        assertThrows(IllegalArgumentException.class, () -> timeline.collectMarkers(2, Long.MAX_VALUE, out));
        assertEquals(1, out.size());
        assertEquals(4, out.id(0));
        assertEquals(2, out.elapsedNanos(0));
        assertEquals(2, timeline.collectMarkers(2, 8, out));
        assertArrayEquals(new int[]{3, 2}, ids(out));
    }

    @Test void zeroDurationFiniteRepeatsAndSilentSampling() {
        var program = TimelineProgram.compile(sequence(marker(1), marker(2)));
        var timeline = new ScalarTimeline(program, new PlaybackTiming(5, 0, 2, ALTERNATE, BOTH));
        var out = new TimelineMarkerBuffer(4);
        assertEquals(4, timeline.collectMarkers(4, 5, out));
        assertArrayEquals(new int[]{1, 2, 2, 1}, ids(out));
        assertArrayEquals(new long[]{5, 5, 5, 5}, times(out));
        timeline.sampleInto(0, new float[0], 0);
        assertEquals(4, out.size());
        assertEquals(0, timeline.collectMarkers(5, 5, out));
        assertEquals(4, timeline.collectMarkers(6, 5, out));
        assertEquals(1, out.iteration(0));
        assertEquals(0, out.iteration(3));
        var huge = new ScalarTimeline(program, new PlaybackTiming(5, 0, Long.MAX_VALUE, NORMAL, NONE));
        assertThrows(IllegalArgumentException.class, () -> huge.collectMarkers(4, 5, out));
        assertEquals(4, out.size());
    }

    @Test void exactLongBoundariesAndMarkerlessInfinitePlayback() {
        var program = TimelineProgram.compile(sequence(waitFor(Long.MAX_VALUE - 1), marker(3), waitFor(1), marker(4)));
        var timeline = new ScalarTimeline(program, new PlaybackTiming(0, Long.MAX_VALUE, 1, NORMAL, NONE));
        var out = new TimelineMarkerBuffer(2);
        assertEquals(2, timeline.collectMarkers(Long.MAX_VALUE - 2, Long.MAX_VALUE, out));
        assertArrayEquals(new long[]{Long.MAX_VALUE - 1, Long.MAX_VALUE}, times(out));
        var infinite = new ScalarTimeline(TimelineProgram.compile(sequence(waitFor(1), marker(7))),
                new PlaybackTiming(0, 1, PlaybackTiming.INFINITE, NORMAL, NONE));
        assertEquals(1, infinite.collectMarkers(Long.MAX_VALUE - 1, Long.MAX_VALUE, out));
        assertEquals(Long.MAX_VALUE - 1, out.iteration(0));
        var empty = new ScalarTimeline(TimelineProgram.compile(waitFor(1)),
                new PlaybackTiming(0, 1, PlaybackTiming.INFINITE, NORMAL, NONE));
        assertEquals(0, empty.collectMarkers(Long.MIN_VALUE, Long.MAX_VALUE, out));
    }
}
