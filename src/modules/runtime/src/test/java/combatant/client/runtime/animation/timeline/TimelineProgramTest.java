/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarKeyframe;
import combatant.client.runtime.animation.track.ScalarKeyframeClip;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static combatant.client.runtime.animation.timeline.TimelineNode.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Direction.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Fill.*;
import static org.junit.jupiter.api.Assertions.*;

class TimelineProgramTest {
    private static TimelineNode tween(long duration) {
        return track(new ScalarTween(0f, 10f, new PlaybackTiming(0, duration, 1, NORMAL, BOTH), Easing.LINEAR));
    }

    @Test void nestedCompositionFlattensToStableOccurrenceOrder() {
        var reused = tween(10);
        var program = TimelineProgram.compile(sequence(waitFor(3), parallel(reused,
                at(5, sequence(reused, tween(4)))), stagger(2, tween(4), reused)));
        assertEquals(34L, program.durationNanos());
        assertEquals(5, program.leafCount());
        assertArrayEquals(new long[]{3, 8, 18, 22, 24},
                java.util.stream.IntStream.range(0, program.leafCount()).mapToLong(program::leafStartNanos).toArray());
        assertSame(program.leafTrack(0), program.leafTrack(1));
        assertEquals(7f, program.sampleLeaf(0, 10), 1e-6f);
        assertEquals(2f, program.sampleLeaf(1, 10), 1e-6f);
    }

    @Test void finiteChildRepeatsAndDelayContributeToSequenceSpan() {
        var first = track(new ScalarTween(1, 3, new PlaybackTiming(2, 5, 2, ALTERNATE, NONE), Easing.LINEAR));
        var program = TimelineProgram.compile(sequence(first, tween(10)));
        assertEquals(22, program.durationNanos());
        assertEquals(12, program.leafStartNanos(1));
        assertTrue(Float.isNaN(program.sampleLeaf(0, 1)));
        assertEquals(3f, program.sampleLeaf(0, 7));
        assertTrue(Float.isNaN(program.sampleLeaf(0, 12)));
    }

    @Test void rootRepeatAlternateAndFillUseSharedTiming() {
        var program = TimelineProgram.compile(sequence(tween(10), tween(10)));
        var timeline = new ScalarTimeline(program, new PlaybackTiming(5, 20, 2, ALTERNATE, NONE));
        float[] out = {99, 99, 99, 99};
        timeline.sampleInto(4, out, 1);
        assertArrayEquals(new float[]{99, Float.NaN, Float.NaN, 99}, out);
        timeline.sampleInto(10, out, 1);
        assertArrayEquals(new float[]{99, 5, 0, 99}, out);
        timeline.sampleInto(25, out, 1);
        assertArrayEquals(new float[]{99, 10, 10, 99}, out);
        timeline.sampleInto(30, out, 1);
        assertArrayEquals(new float[]{99, 10, 5, 99}, out);
        assertTrue(Float.isNaN(timeline.sampleLeaf(0, 45)));
        timeline.sampleInto(10, out, 1);
        assertArrayEquals(new float[]{99, 5, 0, 99}, out);
    }

    @Test void rootFillDoesNotOverrideLeafFillAndGroupsAreStructural() {
        var absent = track(new ScalarTween(1, 2, new PlaybackTiming(0, 5, 1, NORMAL, NONE), Easing.LINEAR));
        var program = TimelineProgram.compile(sequence(parallel(absent, tween(5)), waitFor(5), tween(5)));
        var timeline = new ScalarTimeline(program, new PlaybackTiming(2, 15, 1, NORMAL, BOTH));
        assertEquals(1f, timeline.sampleLeaf(0, 0));
        assertTrue(Float.isNaN(timeline.sampleLeaf(0, 20)));
        assertEquals(10f, timeline.sampleLeaf(1, 20));
        assertEquals(0f, timeline.sampleLeaf(2, 0));
    }

    @Test void longOffsetsPreserveExactKeyframeBoundaries() {
        var clip = new ScalarKeyframeClip(new long[]{0, 1, 2}, new float[]{2, 3, 4},
                new ScalarKeyframeClip.Mode[]{ScalarKeyframeClip.Mode.STEP, ScalarKeyframeClip.Mode.STEP},
                new EasingCurve[]{Easing.LINEAR, Easing.LINEAR}, null, null);
        var program = TimelineProgram.compile(at(Long.MAX_VALUE - 2,
                track(new ScalarKeyframe(clip, new PlaybackTiming(0, 2, 1, NORMAL, BOTH)))));
        assertEquals(Long.MAX_VALUE, program.durationNanos());
        assertEquals(2f, program.sampleLeaf(0, Long.MAX_VALUE - 2));
        assertEquals(3f, program.sampleLeaf(0, Long.MAX_VALUE - 1));
        assertEquals(4f, program.sampleLeaf(0, Long.MAX_VALUE));
    }

    @Test void immutableCompositionAndZeroDurationAreWellDefined() {
        var children = new ArrayList<TimelineNode>(List.of(tween(0)));
        var group = new Group(Arrangement.SEQUENCE, 0, children);
        children.add(tween(10));
        var program = TimelineProgram.compile(group);
        assertEquals(0, program.durationNanos());
        assertEquals(1, program.leafCount());
        var timeline = new ScalarTimeline(program, new PlaybackTiming(0, 0, 1, NORMAL, BOTH));
        assertEquals(10f, timeline.sampleLeaf(0, 0));
        assertEquals(0, TimelineProgram.compile(waitFor(10)).leafCount());
    }

    @Test void rejectsInvalidInputsBeforeWritingAndBoundsExpansion() {
        assertThrows(IllegalArgumentException.class, () -> TimelineProgram.compile(sequence(waitFor(Long.MAX_VALUE), waitFor(1))));
        assertThrows(IllegalArgumentException.class, () -> TimelineProgram.compile(stagger(Long.MAX_VALUE, waitFor(0), waitFor(0), waitFor(0))));
        assertThrows(IllegalArgumentException.class, () -> track(new ScalarTween(0, 1,
                new PlaybackTiming(0, 5, PlaybackTiming.INFINITE, NORMAL, BOTH), Easing.LINEAR)));
        TimelineNode deep = tween(1);
        for (int i = 0; i < TimelineProgram.MAX_DEPTH; i++) deep = at(0, deep);
        TimelineNode tooDeep = deep;
        assertThrows(IllegalArgumentException.class, () -> TimelineProgram.compile(tooDeep));
        var program = TimelineProgram.compile(parallel(tween(1), tween(1)));
        float[] out = {17};
        assertThrows(IndexOutOfBoundsException.class, () -> program.sampleInto(0, out, 0));
        assertEquals(17f, out[0]);
        assertThrows(IllegalArgumentException.class, () -> program.sampleInto(-1, out, 0));
        assertThrows(IllegalArgumentException.class, () -> new ScalarTimeline(program,
                new PlaybackTiming(0, 2, 1, NORMAL, BOTH)));
    }
}
