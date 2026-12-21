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

import static combatant.client.runtime.animation.timeline.TimelineNode.*;
import static combatant.client.runtime.animation.timeline.TimelineOutputBindings.Mode.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Direction.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Fill.*;
import static org.junit.jupiter.api.Assertions.*;

class TimelineOutputBindingsTest {
    private static TimelineNode constant(float value) {
        return track(new ScalarTween(value, value, new PlaybackTiming(0, 10, 1, NORMAL, BOTH), Easing.LINEAR));
    }

    private static TimelineOutputBindings.Binding bind(int leaf, int target, int priority,
                                                        TimelineOutputBindings.Mode mode, float weight) {
        return new TimelineOutputBindings.Binding(leaf, target, priority, mode, weight);
    }

    private static ScalarTimeline timeline(TimelineProgram p) {
        return new ScalarTimeline(p, new PlaybackTiming(0, p.durationNanos(), 1, NORMAL, BOTH));
    }

    @Test void priorityLayersReplaceLowerResultsAndAddOffsetsInDeclarationOrder() {
        var p = TimelineProgram.compile(parallel(constant(10), constant(2), constant(20), constant(30), constant(-3), constant(4)));
        var plan = TimelineOutputBindings.compile(p, 1, bind(5, 0, 2, ADDITIVE, 1),
                bind(3, 0, 1, REPLACE, 1), bind(1, 0, 0, ADDITIVE, 1), bind(2, 0, 1, REPLACE, 1),
                bind(0, 0, 0, REPLACE, 1), bind(4, 0, 1, ADDITIVE, 1));
        float[] out = {0};
        plan.sampleInto(timeline(p), 0, new float[]{Float.NaN}, 0, out, 0, plan.newScratch());
        assertEquals(31f, out[0]);
    }

    @Test void weightedAverageNormalizesWeightsAndIgnoresAbsentLeaves() {
        var p = TimelineProgram.compile(parallel(constant(8), at(5, track(new ScalarTween(20, 20,
                new PlaybackTiming(0, 5, 1, NORMAL, NONE), Easing.LINEAR))), constant(1)));
        var plan = TimelineOutputBindings.compile(p, 1, bind(0, 0, 0, WEIGHTED, .25f),
                bind(1, 0, 0, WEIGHTED, .75f), bind(2, 0, 0, ADDITIVE, 1));
        float[] out = {0};
        var scratch = plan.newScratch();
        var timeline = timeline(p);
        plan.sampleInto(timeline, 0, out, 0, out, 0, scratch);
        assertEquals(9f, out[0]);
        plan.sampleInto(timeline, 5, out, 0, out, 0, scratch);
        assertEquals(18f, out[0]);
        plan.sampleInto(timeline, 10, out, 0, out, 0, scratch);
        assertEquals(9f, out[0]);
    }

    @Test void additiveBaseAndAbsentTargetsSupportOverlappingBuffers() {
        var p = TimelineProgram.compile(parallel(constant(2), constant(3)));
        var plan = TimelineOutputBindings.compile(p, 3, bind(0, 0, 0, ADDITIVE, 1), bind(1, 1, 0, ADDITIVE, 1));
        float[] buffer = {10, 20, 30, 99, 99};
        plan.sampleInto(timeline(p), 0, buffer, 0, buffer, 1, plan.newScratch());
        assertArrayEquals(new float[]{10, 12, 23, Float.NaN, 99}, buffer);
    }

    @Test void rootFillAndReverseRemainAuthoritative() {
        var p = TimelineProgram.compile(rate(2, 1, track(new ScalarTween(0, 10,
                new PlaybackTiming(0, 10, 1, NORMAL, BOTH), Easing.LINEAR))));
        var timeline = new ScalarTimeline(p, new PlaybackTiming(3, 5, 2, ALTERNATE_REVERSE, NONE));
        var plan = TimelineOutputBindings.compile(p, 1, bind(0, 0, 0, REPLACE, 1));
        var scratch = plan.newScratch();
        float[] out = {0};
        plan.sampleInto(timeline, 2, out, 0, out, 0, scratch);
        assertTrue(Float.isNaN(out[0]));
        plan.sampleInto(timeline, 3, out, 0, out, 0, scratch);
        assertEquals(10f, out[0]);
        plan.sampleInto(timeline, 8, out, 0, out, 0, scratch);
        assertEquals(0f, out[0]);
        plan.sampleInto(timeline, 13, out, 0, out, 0, scratch);
        assertTrue(Float.isNaN(out[0]));
    }

    @Test void invalidBindingsAndForeignScratchRejectBeforeOutputWrites() {
        var p = TimelineProgram.compile(parallel(constant(1), constant(2)));
        assertThrows(IllegalArgumentException.class, () -> bind(0, 0, 0, WEIGHTED, 0));
        assertThrows(IllegalArgumentException.class, () -> bind(0, 0, 0, ADDITIVE, .5f));
        assertThrows(IllegalArgumentException.class, () -> TimelineOutputBindings.compile(p, 1,
                bind(0, 0, 0, REPLACE, 1), bind(1, 0, 0, WEIGHTED, 1)));
        assertThrows(IllegalArgumentException.class, () -> TimelineOutputBindings.compile(p, 1,
                bind(0, 0, 0, REPLACE, 1), bind(0, 0, 1, REPLACE, 1)));
        assertThrows(IllegalArgumentException.class, () -> TimelineOutputBindings.compile(p, 1, bind(0, 1, 0, REPLACE, 1)));
        var plan = TimelineOutputBindings.compile(p, 1, bind(0, 0, 0, REPLACE, 1));
        var other = TimelineOutputBindings.compile(p, 1, bind(0, 0, 0, REPLACE, 1));
        float[] out = {99};
        assertThrows(IllegalArgumentException.class, () -> plan.sampleInto(timeline(p), 0, out, 0, out, 0, other.newScratch()));
        assertThrows(IllegalArgumentException.class, () -> plan.sampleInto(timeline(TimelineProgram.compile(constant(1))),
                0, out, 0, out, 0, plan.newScratch()));
        assertEquals(99f, out[0]);
    }

    @Test void finalOverflowAndInvalidBaseLeaveAllOutputsUnchanged() {
        var p = TimelineProgram.compile(parallel(constant(1), constant(Float.MAX_VALUE), constant(Float.MAX_VALUE)));
        var plan = TimelineOutputBindings.compile(p, 2, bind(0, 0, 0, REPLACE, 1),
                bind(1, 1, 0, ADDITIVE, 1), bind(2, 1, 0, ADDITIVE, 1));
        float[] out = {77, 88};
        var scratch = plan.newScratch();
        assertThrows(IllegalArgumentException.class, () -> plan.sampleInto(timeline(p), 0,
                new float[]{0, 0}, 0, out, 0, scratch));
        assertArrayEquals(new float[]{77, 88}, out);
        assertThrows(IllegalArgumentException.class, () -> plan.sampleInto(timeline(p), 0,
                new float[]{0, Float.NaN}, 0, out, 0, scratch));
        assertArrayEquals(new float[]{77, 88}, out);
    }
}
