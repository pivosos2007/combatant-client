/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.storage;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.animation.clock.ManualAnimationClock;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.timeline.ScalarTimeline;
import combatant.client.runtime.animation.timeline.TimelineMarkerBuffer;
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;
import combatant.client.runtime.animation.timeline.TimelineProgram;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import static combatant.client.runtime.animation.storage.ScalarAnimationStore.Status.*;
import static combatant.client.runtime.animation.timeline.TimelineNode.*;
import static combatant.client.runtime.animation.timeline.TimelineOutputBindings.Mode.REPLACE;
import static combatant.client.runtime.animation.track.PlaybackTiming.Direction.NORMAL;
import static combatant.client.runtime.animation.track.PlaybackTiming.Fill.*;
import static org.junit.jupiter.api.Assertions.*;

class TimelinePlaybackTest {
    private static OwnerScope owner() {
        return new OwnerScope(TimelinePlaybackTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static ScalarTween tween(float from, float to) {
        return new ScalarTween(from, to, new PlaybackTiming(0, 10, 1, NORMAL, BOTH), Easing.LINEAR);
    }

    private static TimelineProgram program() {
        return TimelineProgram.compile(parallel(track(tween(0, 10)), track(tween(20, 40)),
                marker(1), at(5, marker(2)), at(10, marker(3))));
    }

    private static TimelineOutputBindings bindings(TimelineProgram p) {
        return TimelineOutputBindings.compile(p, 2,
                new TimelineOutputBindings.Binding(0, 0, 0, REPLACE, 1),
                new TimelineOutputBindings.Binding(1, 1, 0, REPLACE, 1));
    }

    private static ScalarTimeline timeline(TimelineProgram p, long delay, long repeat, PlaybackTiming.Fill fill) {
        return new ScalarTimeline(p, new PlaybackTiming(delay, p.durationNanos(), repeat, NORMAL, fill));
    }

    @Test void delayedTimelineSharesHeapAndRetainsMultiOutputAfterCompletion() {
        var clock = new ManualAnimationClock();
        var p = program();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var timeline = store.startTimeline(timeline(p, 5, 1, BOTH), bindings(p), new float[2], 8);
            var scalar = store.start(tween(0, 10));
            assertEquals(1, store.dormantCount());
            assertEquals(1, store.activeCount());
            assertEquals(2, store.timelineTargetCount(timeline));
            float[] output = new float[2];
            store.copyTimelineOutputs(timeline, output, 0);
            assertArrayEquals(new float[]{0, 20}, output);
            clock.advance(4);
            assertEquals(1, store.advance());
            assertEquals(0, store.peekTimelineMarkerToken());
            clock.advance(1);
            assertEquals(2, store.advance());
            assertEquals(0, store.dormantCount());
            assertEquals(timeline.token(), store.peekTimelineMarkerToken());
            clock.advance(5);
            assertEquals(2, store.advance());
            assertEquals(FINISHED, store.status(scalar));
            store.copyTimelineOutputs(timeline, output, 0);
            assertArrayEquals(new float[]{5, 30}, output);
            clock.advance(5);
            assertEquals(1, store.advance());
            assertEquals(FINISHED, store.status(timeline));
            assertEquals(0, store.scheduledCount());
            store.copyTimelineOutputs(timeline, output, 0);
            assertArrayEquals(new float[]{10, 40}, output);
            var markers = new TimelineMarkerBuffer(3);
            assertEquals(3, store.drainTimelineMarkers(timeline, 1, markers));
            assertEquals(1, markers.id(0));
            assertEquals(2, markers.id(1));
            assertEquals(3, markers.id(2));
            assertEquals(15, markers.elapsedNanos(2));
            assertEquals(0, store.peekTimelineMarkerToken());
            assertEquals(scalar.token(), store.pollTerminalToken());
            assertEquals(timeline.token(), store.pollTerminalToken());
            assertEquals(0, store.pollTerminalToken());
        }
    }

    @Test void insufficientMarkerDrainIsAtomicAndRestartRevokesOldActivation() {
        var clock = new ManualAnimationClock();
        var p = program();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var plan = bindings(p);
            var definition = timeline(p, 0, 1, BOTH);
            var h = store.startTimeline(definition, plan, new float[2], 3);
            clock.advance(5);
            store.advance();
            var shortBuffer = new TimelineMarkerBuffer(1);
            assertThrows(IllegalArgumentException.class, () -> store.drainTimelineMarkers(h, 1, shortBuffer));
            assertEquals(h.token(), store.peekTimelineMarkerToken());
            assertEquals(0, shortBuffer.size());
            long revision = store.restartTimeline(h, definition, plan, new float[2], 3);
            assertEquals(2, revision);
            assertFalse(store.isCurrent(h, 1));
            assertThrows(IllegalArgumentException.class, () -> store.drainTimelineMarkers(h, 1, shortBuffer));
            assertEquals(1, store.drainTimelineMarkers(h, revision, shortBuffer));
            assertEquals(1, shortBuffer.id(0));
            assertEquals(0, store.peekTimelineMarkerToken());
            store.release(h);
            assertFalse(store.isCurrent(h));
            var next = store.startTimeline(definition, plan, new float[2], 3);
            assertNotEquals(h.token(), next.token());
            assertEquals(next.token(), store.peekTimelineMarkerToken());
        }
    }

    @Test void markerPressureFailsOnlyTheTimelineAndPreservesEarlierAcceptedBatch() {
        var clock = new ManualAnimationClock();
        var p = program();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var h = store.startTimeline(timeline(p, 0, 1, BOTH), bindings(p), new float[2], 1);
            var scalar = store.start(tween(0, 10));
            store.pollDirtyToken();
            store.pollDirtyToken();
            clock.advance(10);
            assertEquals(2, store.advance());
            assertEquals(FAILED, store.status(h));
            assertEquals(ScalarAnimationStore.TimelineFailure.MARKER_CAPACITY, store.timelineFailure(h));
            assertEquals(FINISHED, store.status(scalar));
            float[] output = new float[2];
            store.copyTimelineOutputs(h, output, 0);
            assertArrayEquals(new float[]{Float.NaN, Float.NaN}, output);
            assertEquals(h.token(), store.peekTimelineMarkerToken());
            var markers = new TimelineMarkerBuffer(1);
            assertEquals(1, store.drainTimelineMarkers(h, 1, markers));
            assertEquals(1, markers.id(0));
            assertEquals(0, store.peekTimelineMarkerToken());
            assertEquals(scalar.token(), store.pollTerminalToken());
            assertEquals(h.token(), store.pollTerminalToken());
            assertEquals(0, store.pollTerminalToken());
        }
    }

    @Test void reanchorPreservesDelayAndCrossingCursorWithoutDuplicateMarkers() {
        var clock = new ManualAnimationClock();
        var p = program();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var h = store.startTimeline(timeline(p, 5, 1, BOTH), bindings(p), new float[2], 3);
            clock.advance(2);
            store.advance();
            clock.seek(100);
            assertThrows(IllegalStateException.class, store::advance);
            store.reanchor();
            clock.advance(3);
            assertEquals(1, store.advance());
            var markers = new TimelineMarkerBuffer(3);
            assertEquals(1, store.drainTimelineMarkers(h, 1, markers));
            clock.seek(200);
            store.reanchor();
            clock.advance(5);
            store.advance();
            assertEquals(1, store.drainTimelineMarkers(h, 1, markers));
            assertEquals(2, markers.id(0));
            assertEquals(10, markers.elapsedNanos(0));
        }
    }

    @Test void invalidReplacementLeavesScalarAndTimelineActivationsUnchanged() {
        var clock = new ManualAnimationClock();
        var p = program();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var h = store.start(tween(0, 10));
            var definition = timeline(p, 0, 1, BOTH);
            var plan = bindings(p);
            assertThrows(IllegalArgumentException.class,
                    () -> store.restartTimeline(h, definition, plan, new float[2], 0));
            assertEquals(1, store.activationRevision(h));
            assertEquals(0f, store.value(h));
            assertEquals(2, store.restartTimeline(h, definition, plan, new float[2], 3));
            assertThrows(IllegalStateException.class, () -> store.value(h));
            assertThrows(IllegalArgumentException.class,
                    () -> store.restartTimeline(h, definition, plan, new float[1], 3));
            assertEquals(2, store.activationRevision(h));
            assertEquals(h.token(), store.peekTimelineMarkerToken());
            assertEquals(3, store.restart(h, tween(3, 5)));
            assertEquals(3f, store.value(h));
            assertEquals(0, store.peekTimelineMarkerToken());
            assertEquals(h.token(), store.pollDirtyToken());
        }
    }

    @Test void absentFillRevokesOutputAndCompletionIsNotReplayed() {
        var clock = new ManualAnimationClock();
        var p = program();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var h = store.startTimeline(timeline(p, 0, 1, NONE), bindings(p), new float[2], 3);
            assertEquals(h.token(), store.pollDirtyToken());
            clock.advance(10);
            store.advance();
            assertEquals(h.token(), store.pollDirtyToken());
            float[] output = new float[2];
            store.copyTimelineOutputs(h, output, 0);
            assertArrayEquals(new float[]{Float.NaN, Float.NaN}, output);
            assertEquals(h.token(), store.pollTerminalToken());
            clock.advance(1);
            assertEquals(0, store.advance());
            assertEquals(0, store.pollTerminalToken());
        }
    }

    @Test void unchangedOutputsDoNotRepublishAndRepeatPreservesMarkerOccurrences() {
        var clock = new ManualAnimationClock();
        var p = TimelineProgram.compile(parallel(track(tween(3, 3)), at(5, marker(7))));
        var plan = TimelineOutputBindings.compile(p, 1,
                new TimelineOutputBindings.Binding(0, 0, 0, REPLACE, 1));
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var h = store.startTimeline(timeline(p, 0, 3, BOTH), plan, new float[1], 3);
            assertEquals(h.token(), store.pollDirtyToken());
            clock.advance(26);
            assertEquals(1, store.advance());
            assertEquals(0, store.pollDirtyToken());
            var events = new TimelineMarkerBuffer(3);
            assertEquals(3, store.drainTimelineMarkers(h, 1, events));
            for (int i = 0; i < 3; i++) {
                assertEquals(7, events.id(i));
                assertEquals(i, events.iteration(i));
                assertEquals(5L + 10L * i, events.elapsedNanos(i));
            }
        }
    }

    @Test void timelineBudgetRejectsReplacementAndRollsBackInvalidAdmission() {
        var p = program();
        var definition = timeline(p, 0, 1, BOTH);
        var routing = bindings(p);
        long fixed = AnimationMemoryBudget.storeBytes(1);
        long cost = AnimationMemoryBudget.timelineBytes(definition, routing, 8);
        var budget = new AnimationMemoryBudget(fixed + cost);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, new ManualAnimationClock(), 1, budget);
            assertThrows(IllegalArgumentException.class,
                    () -> store.startTimeline(definition, routing, new float[1], 8));
            assertEquals(fixed, budget.used());
            var handle = store.startTimeline(definition, routing, new float[2], 8);
            assertEquals(fixed + cost, budget.used());
            assertThrows(AnimationMemoryBudget.Exhausted.class,
                    () -> store.restartTimeline(handle, definition, routing, new float[2], 8));
            assertEquals(1L, store.activationRevision(handle));
            assertEquals(1, store.pendingTimelineMarkerCount(handle, 1L));
            assertTrue(store.release(handle));
            assertEquals(fixed, budget.used());
        }
        assertEquals(0L, budget.used());
    }

    @Test void statisticsTrackDormantTimelineAndMarkerPressureWithoutDraining() {
        var clock = new ManualAnimationClock();
        var p = program();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var h = store.startTimeline(timeline(p, 5, 1, BOTH), bindings(p), new float[2], 1);
            var stats = new ScalarAnimationStore.Statistics();
            store.copyStatistics(stats);
            assertEquals(1, stats.dormantTimeline());
            assertEquals(0, stats.dormantTimed());
            clock.advance(5);
            store.advance();
            store.copyStatistics(stats);
            assertEquals(0, stats.dormantTimeline());
            assertEquals(1, stats.activeTimeline());
            assertEquals(1, stats.pendingMarkerGroups());
            assertEquals(1L, stats.awakened());
            clock.advance(10);
            store.advance();
            store.copyStatistics(stats);
            assertEquals(0, stats.activeTimeline());
            assertEquals(1L, stats.failed());
            assertEquals(1L, stats.markerCapacityFailures());
            assertEquals(1, stats.pendingMarkerGroups());
            assertEquals(1, stats.pendingTerminal());
            assertEquals(h.token(), store.peekTimelineMarkerToken());
            assertEquals(1, store.drainTimelineMarkers(h, 1, new TimelineMarkerBuffer(1)));
            store.copyStatistics(stats);
            assertEquals(0, stats.pendingMarkerGroups());
            assertEquals(1, stats.pendingTerminal());
        }
    }

}
