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
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;
import combatant.client.runtime.animation.timeline.TimelineProgram;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiDynamicAnimationLeaseTest {
    private static final long MS = 1_000_000L;

    private static UiRuntime document() {
        var runtime = new UiRuntime();
        var child = new UiNodeSpec("child", UiNodeType.SHAPE, new UiProps(Map.of("intrinsicWidth", 10f)),
                UiStyle.DEFAULT, "", List.of());
        runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                UiStyle.DEFAULT, "", List.of(child)));
        return runtime;
    }

    private static PlaybackTiming timing(long duration) {
        return new PlaybackTiming(0L, duration, 1L, PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH);
    }

    private static ScalarTween tween(float from, float to) {
        return new ScalarTween(from, to, timing(1000 * MS), Easing.LINEAR);
    }

    private static int write(UiRuntime runtime, UiDynamicPatchBuffer patches, int handle, float value) {
        patches.beginFrame();
        patches.putFloat(handle, value);
        return runtime.applyDynamicProps(patches);
    }

    @Test void equalCachedWriterRevokesNewScalarLeaseBeforeFirstChangedSample() {
        var runtime = document();
        try {
            var root = runtime.root();
            var patches = new UiDynamicPatchBuffer();
            int opacity = patches.propertyHandle("root", "opacity");
            assertEquals(0, write(runtime, patches, opacity, 0f));
            var scope = root.state().ensureMotionScope(0L);
            var receipt = new UiMotionScope.ScalarReceipt();
            scope.playProperty(runtime, root, "opacity", new ScalarPlayback.Timed(tween(0f, 1f)), 0L, receipt);
            assertNotNull(root.props().animationOwner("opacity"));
            assertEquals(0f, root.props().number("opacity", -1));
            assertEquals(0, write(runtime, patches, opacity, 0f));
            assertNull(root.props().animationOwner("opacity"));
            assertFalse(runtime.lastPropPatchRequiresLayout());
            scope.observe(500 * MS);
            assertEquals(0f, root.props().number("opacity", -1));
            assertEquals(UiFloatTimeline.Completion.REVOKED, receipt.completion());
            assertEquals(0, scope.liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void equalCachedWriterRevokesWholeTimelineBeforeFirstChangedSample() {
        var runtime = document();
        try {
            var root = runtime.root();
            var child = root.children().getFirst();
            var patches = new UiDynamicPatchBuffer();
            int width = patches.propertyHandle("child", "intrinsicWidth");
            assertEquals(0, write(runtime, patches, width, 10f));
            var program = TimelineProgram.compile(TimelineNode.parallel(
                    TimelineNode.track(tween(0f, 1f)), TimelineNode.track(tween(10f, 20f))));
            var timeline = new ScalarTimeline(program, timing(program.durationNanos()));
            var routing = TimelineOutputBindings.compile(program, 2,
                    new TimelineOutputBindings.Binding(0, 0, 0, TimelineOutputBindings.Mode.REPLACE, 1),
                    new TimelineOutputBindings.Binding(1, 1, 0, TimelineOutputBindings.Mode.REPLACE, 1));
            var group = runtime.playFloatTimeline(timeline, routing, List.of(
                    new UiFloatTimeline.Target(root, "opacity"),
                    new UiFloatTimeline.Target(child, "intrinsicWidth")), 0L);
            assertTrue(group.isActive());
            assertNotNull(child.props().animationOwner("intrinsicWidth"));
            root.finishMeasurement(); root.finishAssignment();
            child.finishMeasurement(); child.finishAssignment();
            assertEquals(0, write(runtime, patches, width, 10f));
            assertNull(child.props().animationOwner("intrinsicWidth"));
            assertFalse(runtime.lastPropPatchRequiresLayout());
            assertFalse(root.measureDirty());
            var scope = root.state().ensureMotionScope(0L);
            scope.observe(0L);
            assertFalse(group.isActive());
            assertEquals(UiFloatTimeline.Completion.REVOKED, group.pollCompletion());
            scope.observe(500 * MS);
            assertEquals(0f, root.props().number("opacity", -1));
            assertEquals(10f, child.props().number("intrinsicWidth", -1));
            assertNull(root.props().animationOwner("opacity"));
            assertEquals(0, scope.liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void inactiveCachedWriterDoesNotRevokeAnimationWhenOtherSlotIsWritten() {
        var runtime = document();
        try {
            var root = runtime.root();
            var patches = new UiDynamicPatchBuffer();
            int opacity = patches.propertyHandle("root", "opacity");
            int width = patches.propertyHandle("child", "intrinsicWidth");
            assertEquals(0, write(runtime, patches, opacity, 0f));
            runtime.animateFloatProperty(root, "opacity", 1f, 1000L, Easing.LINEAR, 0L);
            assertEquals(0, write(runtime, patches, width, 10f));
            assertNotNull(root.props().animationOwner("opacity"));
            var scope = root.state().ensureMotionScope(0L);
            scope.observe(500 * MS);
            assertEquals(0.5f, root.props().number("opacity", -1));
            assertEquals(1, scope.liveCount());
        } finally { runtime.releaseDocument(); }
    }
}
