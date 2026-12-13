/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.driver.ExponentialDriver;
import combatant.client.runtime.animation.driver.SpringDriver;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarRetarget;
import combatant.client.runtime.animation.track.ScalarExponential;
import combatant.client.runtime.animation.track.ScalarSpring;
import combatant.client.runtime.animation.track.ScalarKeyframe;
import combatant.client.runtime.animation.track.ScalarKeyframeClip;
import combatant.client.runtime.animation.storage.AnimationMemoryBudget;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiAnimatedFloatTargetTest {
    private static final long MS = 1_000_000L;

    private static UiNodeSpec node(String key, UiNodeType type, Map<String, ?> props, UiNodeSpec... children) {
        return new UiNodeSpec(key, type, new UiProps(props), UiStyle.DEFAULT, "", List.of(children));
    }

    private static UiNodeSpec panel(String key, UiNodeSpec... children) {
        return node(key, UiNodeType.PANEL, Map.of("opacity", 0f), children);
    }

    private static void frame(UiRuntime runtime, long ms) {
        var root = runtime.root().state();
        root.beginMotionFrame(ms * MS);
        root.endMotionFrame();
    }

    private static void animate(UiRuntime runtime, UiNode node, String name, float target, long ms) {
        runtime.animateFloatProperty(node, name, target, 1000, Easing.LINEAR, ms * MS);
    }

    @Test void dirtyPaintDoesNotInvalidateMeasurementAndSharedPoolRetires() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            root.finishMeasurement();
            root.finishAssignment();
            animate(runtime, root, "opacity", 1f, 0);
            var scope = root.state().ensureMotionScope(0);
            root.state().motion(UiMotionSlot.REACTIVE_HOVER, 0f, 1000, Easing.LINEAR, 0);
            root.state().motion(UiMotionSlot.REACTIVE_HOVER, 1f, 1000, Easing.LINEAR, 0);
            assertEquals(2, scope.liveCount());
            frame(runtime, 500);
            assertEquals(0.5f, root.props().number("opacity", -1));
            assertFalse(root.measureDirty());
            assertFalse(root.assignmentDirty());
            animate(runtime, root, "opacity", 0f, 500);
            assertEquals(2, scope.liveCount());
            frame(runtime, 1000);
            assertEquals(0.25f, root.props().number("opacity", -1));
            frame(runtime, 1500);
            assertEquals(0f, root.props().number("opacity", -1));
            assertEquals(0, scope.liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void layoutPropertyDirtiesAncestorsOnlyWhenValueChanges() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root", node("shape", UiNodeType.SHAPE, Map.of("intrinsicWidth", 10f))));
            var root = runtime.root();
            var child = root.children().getFirst();
            root.finishMeasurement(); root.finishAssignment();
            child.finishMeasurement(); child.finishAssignment();
            animate(runtime, child, "intrinsicWidth", 20f, 0);
            assertFalse(root.measureDirty());
            frame(runtime, 500);
            assertEquals(15f, child.props().number("intrinsicWidth", -1));
            assertTrue(child.measureDirty());
            assertTrue(root.measureDirty());
            assertTrue(root.assignmentDirty());
            root.finishMeasurement(); root.finishAssignment();
            child.finishMeasurement(); child.finishAssignment();
            frame(runtime, 500);
            assertFalse(root.measureDirty());
            assertFalse(root.assignmentDirty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void ordinaryEqualWriteRevokesLeaseBeforeNextSample() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            animate(runtime, root, "opacity", 1f, 0);
            frame(runtime, 500);
            assertFalse(root.patchFloatProp("opacity", 0.5f));
            frame(runtime, 750);
            assertEquals(0.5f, root.props().number("opacity", -1));
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void dynamicWriterReassertsCachedValueAfterAnimationChangesSlot() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            var patches = new UiDynamicPatchBuffer();
            int slot = patches.propertyHandle("root", "opacity");
            patches.beginFrame(); patches.putFloat(slot, 0f); runtime.applyDynamicProps(patches);
            animate(runtime, root, "opacity", 1f, 0);
            frame(runtime, 500);
            patches.beginFrame(); patches.putFloat(slot, 0f);
            assertEquals(1, runtime.applyDynamicProps(patches));
            frame(runtime, 750);
            assertEquals(0f, root.props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void treeRevisionFencesRemovedNodesAndKeepsNewNodesUnmodified() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root", panel("old")));
            var old = runtime.root().children().getFirst();
            animate(runtime, old, "opacity", 1f, 0);
            frame(runtime, 500);
            runtime.setTree(panel("root", panel("new")));
            var replacement = runtime.root().children().getFirst();
            assertThrows(IllegalArgumentException.class, () -> animate(runtime, old, "opacity", 0f, 500));
            frame(runtime, 750);
            assertEquals(0.5f, old.props().number("opacity", -1));
            assertEquals(0f, replacement.props().number("opacity", -1));
            assertEquals(0, runtime.root().state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void rejectsNonFloatAndSnapsReducedMotionWithoutTrack() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(node("root", UiNodeType.PANEL, Map.of("opacity", 0f, "integer", 1)));
            var root = runtime.root();
            assertThrows(IllegalArgumentException.class, () -> animate(runtime, root, "integer", 2f, 0));
            assertThrows(IllegalArgumentException.class, () -> animate(runtime, root, "missing", 2f, 0));
            assertThrows(IllegalArgumentException.class, () -> animate(runtime, root, "opacity", Float.NaN, 0));
            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            animate(runtime, root, "opacity", 1f, 0);
            assertEquals(1f, root.props().number("opacity", -1));
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }
    private static ScalarPlayback.Timed keyframes(PlaybackTiming timing) {
        return new ScalarPlayback.Timed(new ScalarKeyframe(new ScalarKeyframeClip(
                new long[]{0L, 500 * MS, 1000 * MS}, new float[]{0f, 0.8f, 1f},
                new ScalarKeyframeClip.Mode[]{ScalarKeyframeClip.Mode.LINEAR, ScalarKeyframeClip.Mode.STEP},
                new EasingCurve[]{Easing.LINEAR, Easing.LINEAR}, null, null), timing));
    }

    @Test void explicitKeyframesPreserveDelayAlternateAndDirectedTerminal() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            var playback = keyframes(new PlaybackTiming(100 * MS, 1000 * MS, 2,
                    PlaybackTiming.Direction.ALTERNATE, PlaybackTiming.Fill.BOTH));
            runtime.playFloatProperty(root, "opacity", playback, 0L);
            frame(runtime, 50);
            assertEquals(0f, root.props().number("opacity", -1));
            frame(runtime, 350);
            assertEquals(0.4f, root.props().number("opacity", -1), 0.00001f);
            frame(runtime, 1100);
            assertEquals(1f, root.props().number("opacity", -1));
            frame(runtime, 2100);
            assertEquals(0f, root.props().number("opacity", -1));
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void explicitDriversShareLeaseAndConvenienceRetargetReadsCurrentSample() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            var spring = new ScalarSpring(new SpringDriver(6, 1), 0, 1, 0);
            runtime.playFloatProperty(root, "opacity", new ScalarPlayback.Spring(spring, 0.00001, 0.00001), 0L);
            var scope = root.state().ensureMotionScope(0);
            frame(runtime, 200);
            double[] expected = new double[2];
            spring.sample(200 * MS, expected, 0);
            float current = root.props().number("opacity", -1);
            assertEquals((float) expected[0], current, 0.00001f);
            var smoothing = ScalarExponential.smoothing(new ExponentialDriver(3), current, 1);
            runtime.playFloatProperty(root, "opacity", new ScalarPlayback.Exponential(smoothing, 0.00001, 0.00001), 200 * MS);
            assertEquals(1, scope.liveCount());
            frame(runtime, 400);
            smoothing.sample(200 * MS, expected, 0);
            current = root.props().number("opacity", -1);
            assertEquals((float) expected[0], current, 0.00001f);
            var decay = ScalarExponential.decay(new ExponentialDriver(4), current, -0.5);
            runtime.playFloatProperty(root, "opacity", new ScalarPlayback.Exponential(decay, 0.00001, 0.00001), 400 * MS);
            frame(runtime, 600);
            decay.sample(200 * MS, expected, 0);
            current = root.props().number("opacity", -1);
            assertEquals((float) expected[0], current, 0.00001f);
            animate(runtime, root, "opacity", 0f, 600);
            assertEquals(current, root.props().number("opacity", -1));
            assertEquals(1, scope.liveCount());
            frame(runtime, 1100);
            assertEquals(current * 0.5f, root.props().number("opacity", -1), 0.00001f);
            frame(runtime, 1600);
            assertEquals(0, scope.liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void unsupportedContributionPolicyDoesNotReplaceExistingTrack() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            animate(runtime, root, "opacity", 1f, 0);
            var absent = keyframes(new PlaybackTiming(0L, 1000 * MS, 1,
                    PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.NONE));
            var infinite = keyframes(new PlaybackTiming(0L, 1000 * MS, PlaybackTiming.INFINITE,
                    PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH));
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.playFloatProperty(root, "opacity", absent, 0L));
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.playFloatProperty(root, "opacity", infinite, 0L));
            frame(runtime, 500);
            assertEquals(0.5f, root.props().number("opacity", -1));
            assertEquals(1, root.state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void reducedMotionUsesDirectedEndpointOrAsymptoteAndReleasesLease() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            animate(runtime, root, "opacity", 1f, 0);
            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            var decay = ScalarExponential.decay(new ExponentialDriver(2), 0, 1);
            runtime.playFloatProperty(root, "opacity", new ScalarPlayback.Exponential(decay, 0.001, 0.001), 0L);
            assertEquals(0.5f, root.props().number("opacity", -1));
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
            var reverse = keyframes(new PlaybackTiming(0L, 1000 * MS, 1,
                    PlaybackTiming.Direction.REVERSE, PlaybackTiming.Fill.BOTH));
            runtime.playFloatProperty(root, "opacity", reverse, 0L);
            assertEquals(0f, root.props().number("opacity", -1));
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void physicalRetargetKeepsSpringVelocityAndOriginalBaseAcrossReplacement() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            var driver = new SpringDriver(6, 0.8);
            var spring = new ScalarSpring(driver, 0, 1, 0);
            runtime.playFloatProperty(root, "opacity", new ScalarPlayback.Spring(spring, 1e-8, 1e-8), 0);
            frame(runtime, 200);
            double[] expected = new double[2];
            spring.sample(200 * MS, expected, 0);
            var next = new ScalarSpring(driver, expected[0], -1, expected[1]);
            assertTrue(runtime.retargetFloatProperty(root, "opacity",
                    new ScalarRetarget.Spring(driver, -1, 1e-8, 1e-8), 200 * MS));
            assertEquals((float) expected[0], root.props().number("opacity", -9), 1e-6f);
            frame(runtime, 300);
            next.sample(100 * MS, expected, 0);
            assertEquals((float) expected[0], root.props().number("opacity", -9), 1e-6f);
            assertTrue(runtime.cancelFloatProperty(root, "opacity", true, 300 * MS));
            assertEquals(0f, root.props().number("opacity", -9));
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
            assertFalse(runtime.cancelFloatProperty(root, "opacity", true, 400 * MS));
        } finally { runtime.releaseDocument(); }
    }

    @Test void decayRetargetUpdatesTerminalAndKeepCurrentCancellation() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            var decay = ScalarExponential.decay(new ExponentialDriver(2), 0, 2);
            runtime.playFloatProperty(root, "opacity", new ScalarPlayback.Exponential(decay, 1e-8, 1e-8), 0);
            frame(runtime, 200);
            double[] expected = new double[2];
            decay.sample(200 * MS, expected, 0);
            var driver = new ExponentialDriver(4);
            var replacement = ScalarExponential.decay(driver, expected[0], expected[1]);
            assertTrue(runtime.retargetFloatProperty(root, "opacity", new ScalarRetarget.Decay(driver, 1e-8, 1e-8), 200 * MS));
            frame(runtime, 400);
            replacement.sample(200 * MS, expected, 0);
            assertEquals((float) expected[0], root.props().number("opacity", -9), 1e-6f);
            assertTrue(runtime.cancelFloatProperty(root, "opacity", false, 400 * MS));
            frame(runtime, 1000);
            assertEquals((float) expected[0], root.props().number("opacity", -9), 1e-6f);
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void wrongDriverAndRevokedLeaseCannotReplaceOrRestoreProperty() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            animate(runtime, root, "opacity", 1f, 0);
            assertThrows(IllegalStateException.class, () -> runtime.retargetFloatProperty(root, "opacity",
                    new ScalarRetarget.Decay(new ExponentialDriver(3), 0.001, 0.001), 0));
            frame(runtime, 500);
            assertEquals(0.5f, root.props().number("opacity", -9));
            root.patchFloatProp("opacity", 0.75f);
            assertFalse(runtime.cancelFloatProperty(root, "opacity", true, 500 * MS));
            frame(runtime, 600);
            assertEquals(0.75f, root.props().number("opacity", -9));
            assertEquals(0, root.state().ensureMotionScope(0).liveCount());
        } finally { runtime.releaseDocument(); }
    }
    @Test void nativeBudgetRejectedReplacementKeepsLeaseAndReceipt() {
        var tween = new ScalarTween(0f, 1f, new PlaybackTiming(0, 1000 * MS, 1,
                PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH), Easing.LINEAR);
        long fixed = AnimationMemoryBudget.storeBytes(4096)
                + combatant.client.runtime.animation.storage.AnimationRuntime.REGISTRY_BYTES;
        var budget = new AnimationMemoryBudget(fixed + AnimationMemoryBudget.timedBytes(tween));
        var runtime = new UiRuntime();
        try {
            runtime.setTree(panel("root"));
            var root = runtime.root();
            try (var scope = new UiMotionScope(root.state(), 0, budget)) {
                var receipt = new UiMotionScope.ScalarReceipt();
                scope.playProperty(runtime, root, "opacity", new ScalarPlayback.Timed(tween), 0, receipt);
                var original = scope.propertyActivation(runtime, root, "opacity", 0);
                assertThrows(AnimationMemoryBudget.Exhausted.class,
                        () -> scope.playProperty(runtime, root, "opacity", new ScalarPlayback.Timed(tween), 0));
                assertThrows(AnimationMemoryBudget.Exhausted.class,
                        () -> scope.animateProperty(runtime, root, "opacity", 0.8f, 1000 * MS, Easing.LINEAR, 0));
                assertEquals(original, scope.propertyActivation(runtime, root, "opacity", 0));
                assertNull(receipt.completion());
                scope.observe(500 * MS);
                assertEquals(.5f, root.props().number("opacity", -1));
                scope.observe(1000 * MS);
                assertEquals(UiFloatTimeline.Completion.FINISHED, receipt.completion());
                assertEquals(fixed, budget.used());
            }
        } finally { runtime.releaseDocument(); }
        assertEquals(0L, budget.used());
    }

}
