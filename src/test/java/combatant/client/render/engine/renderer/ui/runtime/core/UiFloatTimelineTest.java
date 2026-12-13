/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.timeline.ScalarTimeline;
import combatant.client.runtime.animation.timeline.TimelineNode;
import combatant.client.runtime.animation.timeline.TimelineMarkerBuffer;
import combatant.client.runtime.animation.storage.ScalarAnimationStore;
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;
import combatant.client.runtime.animation.timeline.TimelineProgram;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarTween;
import combatant.client.runtime.animation.storage.AnimationMemoryBudget;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiFloatTimelineTest {
    private static final long MS = 1_000_000L;

    private static UiNodeSpec tree() {
        return new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                UiStyle.DEFAULT, "", List.of(new UiNodeSpec("child", UiNodeType.SHAPE,
                new UiProps(Map.of("intrinsicWidth", 10f)), UiStyle.DEFAULT, "", List.of())));
    }

    private static TimelineNode track(float from, float to) {
        return TimelineNode.track(new ScalarTween(from, to,
                new PlaybackTiming(0, 1000 * MS, 1, PlaybackTiming.Direction.NORMAL,
                        PlaybackTiming.Fill.BOTH), Easing.LINEAR));
    }

    private static UiFloatTimeline play(UiRuntime runtime, PlaybackTiming.Fill fill, long now) {
        var program = TimelineProgram.compile(TimelineNode.parallel(track(0, 1), track(10, 20)));
        var timeline = new ScalarTimeline(program, new PlaybackTiming(0, program.durationNanos(), 1,
                PlaybackTiming.Direction.NORMAL, fill));
        var routing = TimelineOutputBindings.compile(program, 2,
                new TimelineOutputBindings.Binding(0, 0, 0, TimelineOutputBindings.Mode.REPLACE, 1),
                new TimelineOutputBindings.Binding(1, 1, 0, TimelineOutputBindings.Mode.REPLACE, 1));
        return runtime.playFloatTimeline(timeline, routing, List.of(
                new UiFloatTimeline.Target(runtime.root(), "opacity"),
                new UiFloatTimeline.Target(runtime.root().children().getFirst(), "intrinsicWidth")), now);
    }

    private static void frame(UiRuntime runtime, long ms) {
        runtime.root().state().beginMotionFrame(ms * MS);
        runtime.root().state().endMotionFrame();
    }

    @Test void oneHandlePublishesTwoPropertiesAndRetires() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var root = runtime.root(); var child = root.children().getFirst();
            root.finishMeasurement(); root.finishAssignment();
            child.finishMeasurement(); child.finishAssignment();
            var group = play(runtime, PlaybackTiming.Fill.BOTH, 0);
            assertEquals(1, root.state().ensureMotionScope(0).liveCount());
            frame(runtime, 500);
            assertEquals(.5f, root.props().number("opacity", -1));
            assertEquals(15f, child.props().number("intrinsicWidth", -1));
            assertTrue(root.measureDirty());
            frame(runtime, 1000);
            assertEquals(1f, root.props().number("opacity", -1));
            assertEquals(20f, child.props().number("intrinsicWidth", -1));
            assertFalse(group.isActive());
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void absentTerminalContributionRestoresAllBases() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = play(runtime, PlaybackTiming.Fill.NONE, 0);
            frame(runtime, 500);
            assertTrue(group.isActive());
            frame(runtime, 1000);
            assertEquals(0f, runtime.root().props().number("opacity", -1));
            assertEquals(10f, runtime.root().children().getFirst().props().number("intrinsicWidth", -1));
            assertFalse(group.isActive());
        } finally { runtime.releaseDocument(); }
    }

    @Test void ordinaryWriterRevokesWholeGroupWithoutRestoringOtherOutputs() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = play(runtime, PlaybackTiming.Fill.BOTH, 0);
            frame(runtime, 500);
            runtime.root().patchFloatProp("opacity", .25f);
            frame(runtime, 750);
            assertEquals(.25f, runtime.root().props().number("opacity", -1));
            assertEquals(15f, runtime.root().children().getFirst().props().number("intrinsicWidth", -1));
            assertFalse(group.isActive());
            assertFalse(group.cancel(true, 750 * MS));
        } finally { runtime.releaseDocument(); }
    }

    @Test void cancellationRestoresWholeGroupAndAllowsReadmission() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = play(runtime, PlaybackTiming.Fill.BOTH, 0);
            assertTrue(group.cancel(true, 500 * MS));
            assertEquals(0f, runtime.root().props().number("opacity", -1));
            assertEquals(10f, runtime.root().children().getFirst().props().number("intrinsicWidth", -1));
            assertFalse(group.isActive());
            assertTrue(play(runtime, PlaybackTiming.Fill.BOTH, 500 * MS).isActive());
        } finally { runtime.releaseDocument(); }
    }

    @Test void conflictDoesNotAcquireOtherTargetAndDocumentReleaseRetiresGroup() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var child = runtime.root().children().getFirst();
            runtime.animateFloatProperty(child, "intrinsicWidth", 30f, 1000, Easing.LINEAR, 0);
            assertThrows(IllegalArgumentException.class, () -> play(runtime, PlaybackTiming.Fill.BOTH, 0));
            assertNull(runtime.root().props().animationOwner("opacity"));
            assertTrue(runtime.cancelFloatProperty(child, "intrinsicWidth", false, 0));
            var group = play(runtime, PlaybackTiming.Fill.BOTH, 0);
            runtime.releaseDocument();
            assertFalse(group.isActive());
            assertFalse(group.cancel(true, 0));
        } finally { runtime.releaseDocument(); }
    }

    private static UiFloatTimeline marked(UiRuntime runtime, long iterations, long markerMs, boolean constant) {
        var program = TimelineProgram.compile(TimelineNode.parallel(
                track(0, constant ? 0 : 1), TimelineNode.at(markerMs * MS, TimelineNode.marker(17))));
        var timeline = new ScalarTimeline(program, new PlaybackTiming(0, program.durationNanos(), iterations,
                PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH));
        var routing = TimelineOutputBindings.compile(program, 1,
                new TimelineOutputBindings.Binding(0, 0, 0, TimelineOutputBindings.Mode.REPLACE, 1));
        return runtime.playFloatTimeline(timeline, routing,
                List.of(new UiFloatTimeline.Target(runtime.root(), "opacity")), 0);
    }

    @Test void markerOnlyChangesRemainReadableAndTerminalBatchSurvivesRelease() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = marked(runtime, 2, 1000, true);
            var batch = new TimelineMarkerBuffer(1);
            frame(runtime, 1000);
            assertTrue(group.isActive());
            assertEquals(1, group.drainMarkers(batch));
            assertEquals(17, batch.id(0));
            assertEquals(0, batch.iteration(0));
            assertNull(group.pollCompletion());
            frame(runtime, 2000);
            assertFalse(group.isActive());
            assertEquals(UiFloatTimeline.Completion.FINISHED, group.pollCompletion());
            assertNull(group.pollCompletion());
            assertThrows(IllegalArgumentException.class, () -> group.drainMarkers(new TimelineMarkerBuffer(0)));
            assertEquals(1, group.drainMarkers(batch));
            assertEquals(1, batch.iteration(0));
            assertEquals(2000 * MS, batch.elapsedNanos(0));
            assertEquals(0, group.drainMarkers(batch));
            assertEquals(0, runtime.root().state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void infinitePlaybackContinuesUntilExplicitCancellationAndRevokesPendingMarkers() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = marked(runtime, PlaybackTiming.INFINITE, 500, false);
            frame(runtime, 2500);
            var batch = new TimelineMarkerBuffer(3);
            assertEquals(3, group.drainMarkers(batch));
            assertEquals(2, batch.iteration(2));
            assertEquals(.5f, runtime.root().props().number("opacity", -1));
            frame(runtime, 3500);
            assertTrue(group.cancel(false, 3500 * MS));
            assertEquals(UiFloatTimeline.Completion.CANCELLED, group.pollCompletion());
            assertEquals(0, group.drainMarkers(batch));
        } finally { runtime.releaseDocument(); }
    }

    @Test void finiteReducedMotionSnapsWithoutSyntheticMarkersAndKeepsAdmittedBatch() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = marked(runtime, 2, 500, false);
            frame(runtime, 500);
            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            frame(runtime, 1500);
            assertEquals(1f, runtime.root().props().number("opacity", -1));
            assertEquals(UiFloatTimeline.Completion.REDUCED_MOTION, group.pollCompletion());
            var batch = new TimelineMarkerBuffer(2);
            assertEquals(1, group.drainMarkers(batch));
            assertEquals(500 * MS, batch.elapsedNanos(0));
        } finally { runtime.releaseDocument(); }
    }

    @Test void infiniteReducedMotionFreezesAcceptedValueAndAdmissionIsSilent() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = marked(runtime, PlaybackTiming.INFINITE, 500, false);
            frame(runtime, 250);
            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            frame(runtime, 750);
            assertEquals(.25f, runtime.root().props().number("opacity", -1));
            assertEquals(UiFloatTimeline.Completion.REDUCED_MOTION, group.pollCompletion());
            assertEquals(0, group.drainMarkers(new TimelineMarkerBuffer(1)));
            var next = marked(runtime, PlaybackTiming.INFINITE, 0, false);
            assertFalse(next.isActive());
            assertEquals(UiFloatTimeline.Completion.REDUCED_MOTION, next.pollCompletion());
            assertEquals(0, next.drainMarkers(new TimelineMarkerBuffer(1)));
        } finally { runtime.releaseDocument(); }
    }

    @Test void markerOverflowReportsFailureAndRetainsOnlyPreviouslyAdmittedOccurrences() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = marked(runtime, PlaybackTiming.INFINITE, 500, false);
            frame(runtime, 500);
            frame(runtime, 1_025_500);
            assertEquals(UiFloatTimeline.Completion.FAILED, group.pollCompletion());
            assertEquals(ScalarAnimationStore.TimelineFailure.MARKER_CAPACITY, group.failure());
            assertEquals(.5f, runtime.root().props().number("opacity", -1));
            var batch = new TimelineMarkerBuffer(1);
            assertEquals(1, group.drainMarkers(batch));
            assertEquals(500 * MS, batch.elapsedNanos(0));
        } finally { runtime.releaseDocument(); }
    }

    @Test void revokedConstantTimelineCannotDeliverStaleMarkersOrWriteOtherOutputs() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree());
            var group = marked(runtime, PlaybackTiming.INFINITE, 500, true);
            frame(runtime, 500);
            runtime.root().patchFloatProp("opacity", .75f);
            assertEquals(0, group.drainMarkers(new TimelineMarkerBuffer(1)));
            assertEquals(UiFloatTimeline.Completion.REVOKED, group.pollCompletion());
            assertEquals(.75f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }
    @Test void detachedMarkersKeepOnlyTheirReservationUntilDrainOrDiscard() {
        var budget = new AnimationMemoryBudget(8192L);
        var program = TimelineProgram.compile(TimelineNode.parallel(track(0, 1), TimelineNode.marker(17)));
        var definition = new ScalarTimeline(program, new PlaybackTiming(0, program.durationNanos(), 1,
                PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH));
        for (boolean discard : new boolean[]{false, true}) {
            var group = new UiFloatTimeline(null, 1, 2, 512L, budget);
            var markers = new TimelineMarkerBuffer(2);
            assertEquals(1, definition.collectMarkers(-1L, 0L, markers));
            group.retainMarkers(markers);
            group.retire(UiFloatTimeline.Completion.FINISHED, null);
            long retained = 256L + 24L * 2;
            assertEquals(retained, budget.used());
            assertThrows(IllegalArgumentException.class, () -> group.drainMarkers(new TimelineMarkerBuffer(0)));
            assertEquals(retained, budget.used());
            if (discard) group.discardTerminalMarkers();
            else assertEquals(1, group.drainMarkers(new TimelineMarkerBuffer(1)));
            assertEquals(0L, budget.used());
        }
    }

}
