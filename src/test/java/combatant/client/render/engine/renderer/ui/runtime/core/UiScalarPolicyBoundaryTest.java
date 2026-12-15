/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScalarPolicyBoundaryTest {
    private static final long MS = 1_000_000L;

    private static UiRuntime document() {
        var runtime = new UiRuntime();
        runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL,
                new UiProps(Map.of("opacity", 0f)), UiStyle.DEFAULT, "", List.of()));
        return runtime;
    }

    private static UiMotionScope.ScalarReceipt play(UiRuntime runtime, UiMotionScope scope) {
        var receipt = new UiMotionScope.ScalarReceipt();
        var timing = new PlaybackTiming(0L, 1000 * MS, 1L,
                PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH);
        scope.playProperty(runtime, runtime.root(), "opacity",
                new ScalarPlayback.Timed(new ScalarTween(0f, 1f, timing, Easing.LINEAR)), 0L, receipt);
        return receipt;
    }

    @Test void policyChangeSettlesLiveScalarWithoutElapsedTime() {
        var runtime = document();
        try {
            var root = runtime.root();
            var scope = root.state().ensureMotionScope(0L);
            var receipt = play(runtime, scope);
            scope.observe(500 * MS);
            assertEquals(0.5f, root.props().number("opacity", -1));
            assertNull(receipt.completion());
            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            scope.beginFrame(500 * MS);
            try {
                assertEquals(1f, root.props().number("opacity", -1));
                assertEquals(UiFloatTimeline.Completion.REDUCED_MOTION, receipt.completion());
                assertEquals(0, scope.liveCount());
            } finally { scope.endFrame(); }
            runtime.setEnvironment(UiEnvironment.EMPTY);
            scope.observe(750 * MS);
            assertEquals(1f, root.props().number("opacity", -1));
            assertEquals(UiFloatTimeline.Completion.REDUCED_MOTION, receipt.completion());
        } finally { runtime.releaseDocument(); }
    }

    @Test void policyChangeCannotOverwriteRevokedPropertyLease() {
        var runtime = document();
        try {
            var root = runtime.root();
            var scope = root.state().ensureMotionScope(0L);
            var receipt = play(runtime, scope);
            scope.observe(250 * MS);
            root.patchFloatProp("opacity", 0.75f);
            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            scope.observe(250 * MS);
            assertEquals(0.75f, root.props().number("opacity", -1));
            assertEquals(UiFloatTimeline.Completion.REVOKED, receipt.completion());
            assertEquals(0, scope.liveCount());
        } finally { runtime.releaseDocument(); }
    }

    @Test void policyChangeDoesNotSettleAnotherDocument() {
        var first = document();
        var second = document();
        try {
            var a = first.root().state().ensureMotionScope(0L);
            var b = second.root().state().ensureMotionScope(0L);
            var firstReceipt = play(first, a);
            var secondReceipt = play(second, b);
            first.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            a.observe(500 * MS);
            b.observe(500 * MS);
            assertEquals(1f, first.root().props().number("opacity", -1));
            assertEquals(0.5f, second.root().props().number("opacity", -1));
            assertEquals(UiFloatTimeline.Completion.REDUCED_MOTION, firstReceipt.completion());
            assertNull(secondReceipt.completion());
            assertEquals(1, b.liveCount());
        } finally {
            first.releaseDocument();
            second.releaseDocument();
        }
    }
}
