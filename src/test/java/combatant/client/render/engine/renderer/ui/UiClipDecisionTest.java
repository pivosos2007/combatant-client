/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.helpers.ScissorFunction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiClipDecisionTest {
    private static ViewportContext viewport(int fbw, int fbh, float logicalW, float logicalH, float scale) {
        return new ViewportContext(fbw, fbh, scale, logicalW, logicalH, 1f, null, null);
    }

    private static final ViewportContext SCALE_1 = viewport(1920, 1080, 1920, 1080, 1f);
    private static final ViewportContext SCALE_125 = viewport(1920, 1080, 1536, 864, 1.25f);
    private static final ViewportContext SCALE_2 = viewport(3840, 2160, 1920, 1080, 2f);

    @Test
    void selectsNoneEmptyScissorAndExactAnalyticWithoutAmbiguity() {
        var none = UiClipDecision.choose(UiClipSnapshot.NONE, UiScissorSnapshot.NONE, null, SCALE_1);
        assertEquals(UiClipDecision.Mode.NONE, none.mode());
        assertTrue(none.none());
        assertNull(none.scissor());
        assertNull(none.commandScissor());

        var stack = new UiClipStack();
        var integerRect = stack.push(UiShape.rect(120, 80, 300, 200));
        var scissor = UiClipDecision.choose(integerRect, UiScissorSnapshot.NONE, null, SCALE_1);
        assertEquals(UiClipDecision.Mode.SCISSOR, scissor.mode());
        assertTrue(scissor.scissorOnly());
        assertEquals(new GlobalScissorState.Snapshot(120, 800, 300, 200), scissor.scissor());
        assertEquals(scissor.scissor(), scissor.commandScissor());
        assertEquals(UiClipSnapshot.NONE, scissor.clip());

        var fractional = stack.push(UiShape.rect(120.25, 80, 300, 200));
        var exact = UiClipDecision.choose(fractional, UiScissorSnapshot.NONE, null, SCALE_1);
        assertEquals(UiClipDecision.Mode.EXACT_ANALYTIC, exact.mode());
        assertNotNull(exact.clip());
        assertEquals(fractional, exact.clip());
        assertNull(exact.commandScissor());
        stack.pop();

        var rounded = stack.push(UiShape.roundedRect(120, 80, 300, 200, 12));
        assertEquals(UiClipDecision.Mode.EXACT_ANALYTIC,
                UiClipDecision.choose(rounded, UiScissorSnapshot.NONE, null, SCALE_1).mode());
        stack.pop();

        // A nested pair is not collapsed to its bounding rectangle even when aligned.
        stack.clear();
        stack.push(UiShape.rect(0, 0, 400, 300));
        var nested = stack.push(UiShape.rect(20, 30, 100, 100));
        assertEquals(UiClipDecision.Mode.EXACT_ANALYTIC,
                UiClipDecision.choose(nested, UiScissorSnapshot.NONE, null, SCALE_1).mode());

        // Disjoint nested hard rectangles are an early empty intersection.
        var empty = stack.push(UiShape.rect(500, 400, 20, 20));
        assertTrue(empty.active());
        assertEquals(UiClipDecision.Mode.EMPTY,
                UiClipDecision.choose(empty, UiScissorSnapshot.NONE, null, SCALE_1).mode());
        assertTrue(UiClipDecision.emptyIntersection(empty, UiScissorSnapshot.NONE, SCALE_1));
        assertFalse(UiClipDecision.emptyIntersection(nested, UiScissorSnapshot.NONE, SCALE_1));
    }

    @Test
    void pixelAlignedRectUsesScaledFramebufferEdgesAtOneAndQuarterAndTwo() {
        var stack = new UiClipStack();
        var atOne = stack.push(UiShape.rect(120, 80, 300, 200));
        assertEquals(new GlobalScissorState.Snapshot(120, 800, 300, 200),
                UiClipDecision.choose(atOne, UiScissorSnapshot.NONE, null, SCALE_1).scissor());
        stack.pop();

        var atQuarter = stack.push(UiShape.rect(96, 80, 240, 160));
        var quarterDecision = UiClipDecision.choose(atQuarter, UiScissorSnapshot.NONE, null, SCALE_125);
        assertEquals(UiClipDecision.Mode.SCISSOR, quarterDecision.mode());
        assertEquals(new GlobalScissorState.Snapshot(120, 780, 300, 200), quarterDecision.scissor());
        stack.pop();

        var atTwo = stack.push(UiShape.rect(60, 40, 150, 100));
        var twoDecision = UiClipDecision.choose(atTwo, UiScissorSnapshot.NONE, null, SCALE_2);
        assertEquals(UiClipDecision.Mode.SCISSOR, twoDecision.mode());
        assertEquals(new GlobalScissorState.Snapshot(120, 1880, 300, 200), twoDecision.scissor());

        // Fractional 1.25 logical widgets retain analytic AA.
        stack.pop();
        var fractionalQuarter = stack.push(UiShape.rect(96.2, 80, 240, 160));
        assertEquals(UiClipDecision.Mode.EXACT_ANALYTIC,
                UiClipDecision.choose(fractionalQuarter, UiScissorSnapshot.NONE, null, SCALE_125).mode());
    }

    @Test
    void parentScissorIntersectionViewportClipAndDisjointContract() {
        var stack = new UiClipStack();
        var rect = stack.push(UiShape.rect(120, 80, 300, 200));
        var parent = new GlobalScissorState.Snapshot(130, 790, 50, 50);
        var recordedMatching = new UiScissorSnapshot(7, 130, 790, 50, 50);
        var clipped = UiClipDecision.choose(rect, recordedMatching, parent, SCALE_1);
        assertEquals(UiClipDecision.Mode.SCISSOR, clipped.mode());
        assertEquals(new GlobalScissorState.Snapshot(130, 800, 50, 40), clipped.scissor());

        var disjointParent = new GlobalScissorState.Snapshot(600, 600, 20, 20);
        var disjointRecorded = new UiScissorSnapshot(8, 600, 600, 20, 20);
        assertEquals(UiClipDecision.Mode.EMPTY,
                UiClipDecision.choose(rect, disjointRecorded, disjointParent, SCALE_1).mode());

        // Clipped viewport edges stay exact when the clamped rectangle is pixel-aligned.
        stack.clear();
        var partiallyVisible = stack.push(UiShape.rect(-20, 10, 40, 20));
        var visible = UiClipDecision.choose(partiallyVisible, UiScissorSnapshot.NONE, null, SCALE_1);
        assertEquals(UiClipDecision.Mode.SCISSOR, visible.mode());
        assertEquals(new GlobalScissorState.Snapshot(0, 1050, 20, 20), visible.scissor());

        stack.clear();
        var outside = stack.push(UiShape.rect(2500, 10, 40, 20));
        assertEquals(UiClipDecision.Mode.EMPTY,
                UiClipDecision.choose(outside, UiScissorSnapshot.NONE, null, SCALE_1).mode());
        assertTrue(UiClipDecision.emptyIntersection(outside, UiScissorSnapshot.NONE, SCALE_1));
    }

    @Test
    void mismatchedRecordedScissorDoesNotSelectScissorMode() {
        var stack = new UiClipStack();
        var rect = stack.push(UiShape.rect(120, 80, 300, 200));
        var recorded = new UiScissorSnapshot(9, 10, 10, 100, 100);
        var decision = UiClipDecision.choose(rect, recorded, null, SCALE_1);
        assertEquals(UiClipDecision.Mode.EXACT_ANALYTIC, decision.mode());
        assertEquals(rect, decision.clip());
    }

    @Test
    void outsideViewportOrScissorCullsOnlyConservativeDisjointRectangles() {
        var scissored = new UiClipDecision.Decision(UiClipDecision.Mode.NONE,
                new GlobalScissorState.Snapshot(100, 100, 200, 200), UiClipSnapshot.NONE);
        assertTrue(UiClipDecision.outsideViewportOrScissor(10, 500, 50, 600, scissored, SCALE_1));
        assertFalse(UiClipDecision.outsideViewportOrScissor(150, 800, 250, 900, scissored, SCALE_1));
        assertFalse(UiClipDecision.outsideViewportOrScissor(250, 800, 260, 900, scissored, SCALE_1));

        var unscissored = new UiClipDecision.Decision(UiClipDecision.Mode.NONE, null, UiClipSnapshot.NONE);
        assertTrue(UiClipDecision.outsideViewportOrScissor(2000, 0, 2100, 50, unscissored, SCALE_1));
        assertFalse(UiClipDecision.outsideViewportOrScissor(1900, 0, 1950, 50, unscissored, SCALE_1));
        assertFalse(UiClipDecision.outsideViewportOrScissor(-50, 0, 50, 50, unscissored, SCALE_1));

        var empty = new UiClipDecision.Decision(UiClipDecision.Mode.EMPTY, null, UiClipSnapshot.NONE);
        assertFalse(UiClipDecision.outsideViewportOrScissor(0, 0, 10, 10, empty, SCALE_1));
        assertFalse(UiClipDecision.outsideViewportOrScissor(0, 0, 10, 10, null, SCALE_1));
        assertFalse(UiClipDecision.outsideViewportOrScissor(0, 0, 10, 10, unscissored, null));
        assertFalse(UiClipDecision.outsideViewportOrScissor(Float.NaN, 0, 10, 10, unscissored, SCALE_1));
        assertFalse(UiClipDecision.outsideViewportOrScissor(10, 0, 10, 10, unscissored, SCALE_1));
        assertFalse(UiClipDecision.outsideViewportOrScissor(0, 0, 10, 10, unscissored,
                new ViewportContext(0, 0, 1f, 1f, 1f, 1f, null, null)));
    }

    @Test
    void failedChildLeavesParentAndSiblingDecisionIntact() {
        ScissorFunction.withReplayScope(() -> {
            GlobalScissorState.push(100, 700, 400, 300);
            var parent = GlobalScissorState.snapshot();
            var recordedParent = new UiScissorSnapshot(1, parent.x(), parent.y(), parent.width(), parent.height());
            var stack = new UiClipStack();
            var parentClip = stack.push(UiShape.rect(120, 80, 300, 200));
            var emptyChild = stack.push(UiShape.rect(1000, 900, 20, 20));
            assertTrue(UiClipDecision.choose(emptyChild, recordedParent, parent, SCALE_1).empty());
            assertThrows(IllegalStateException.class, () -> GlobalScissorState.withRestoredState(() -> {
                GlobalScissorState.push(10, 20, 30, 40);
                assertEquals(new GlobalScissorState.Snapshot(10, 20, 30, 40), GlobalScissorState.snapshot());
                throw new IllegalStateException("failed child");
            }));
            assertEquals(parent, GlobalScissorState.snapshot());
            assertSame(emptyChild, stack.pop());
            assertSame(parentClip, stack.pop());
            var sibling = stack.push(UiShape.rect(130, 90, 100, 100));
            var siblingDecision = UiClipDecision.choose(sibling, recordedParent, GlobalScissorState.snapshot(), SCALE_1);
            assertEquals(UiClipDecision.Mode.SCISSOR, siblingDecision.mode());
            assertEquals(new GlobalScissorState.Snapshot(130, 890, 100, 100), siblingDecision.scissor());
        });
    }

    @Test
    void rhiScissorConversionUsesTopLeftCoordinates() {
        var snapshot = new GlobalScissorState.Snapshot(120, 800, 300, 200);
        var nativeScissor = UiNativeClip.nativeScissor(snapshot, 1080);
        assertEquals(new combatant.client.render.engine.rhi.scissor.NativeDrawScissor(120, 80, 300, 200),
                nativeScissor);
        assertTrue(nativeScissor.empty() == false);
        assertEquals(800, nativeScissor.glY(1080));
        assertNull(UiNativeClip.nativeScissor(null, 1080));
    }

    @Test
    void reusableProbeMatchesDecisionsAndClearsStaleState() {
        var stack = new UiClipStack();
        var probe = new UiClipDecision.Probe();
        var rect = stack.push(UiShape.rect(120, 80, 300, 200));
        var parent = new GlobalScissorState.Snapshot(130, 790, 50, 50);
        var recorded = new UiScissorSnapshot(7, 130, 790, 50, 50);

        var scissorExpected = UiClipDecision.choose(rect, recorded, parent, SCALE_1);
        UiClipDecision.choose(probe, rect, recorded, parent, SCALE_1);
        assertDecisionEquals(scissorExpected, probe);
        assertTrue(probe.hasScissor());
        assertEquals(scissorExpected, probe.toDecision());

        UiClipDecision.choose(probe, UiClipSnapshot.NONE, UiScissorSnapshot.NONE, null, SCALE_1);
        assertEquals(UiClipDecision.Mode.NONE, probe.mode());
        assertFalse(probe.hasScissor());
        assertEquals(0, probe.scissorX());
        assertEquals(0, probe.scissorWidth());
        assertEquals(UiClipSnapshot.NONE, probe.clip());
        assertNull(probe.scissor());

        UiClipDecision.choose(probe, UiClipSnapshot.NONE, UiScissorSnapshot.NONE, parent, SCALE_1);
        assertEquals(UiClipDecision.Mode.NONE, probe.mode());
        assertTrue(probe.hasScissor());
        assertEquals(parent, probe.scissor());

        var fractional = stack.push(UiShape.rect(120.25, 80, 300, 200));
        var analyticExpected = UiClipDecision.choose(fractional, recorded, parent, SCALE_1);
        UiClipDecision.choose(probe, fractional, recorded, parent, SCALE_1);
        assertEquals(UiClipDecision.Mode.EXACT_ANALYTIC, probe.mode());
        assertDecisionEquals(analyticExpected, probe);
        assertEquals(fractional, probe.clip());
        stack.pop();

        var empty = stack.push(UiShape.rect(500, 400, 20, 20));
        UiClipDecision.choose(probe, empty, recorded, parent, SCALE_1);
        assertEquals(UiClipDecision.Mode.EMPTY, probe.mode());
        assertFalse(probe.hasScissor());
        assertEquals(UiClipSnapshot.NONE, probe.clip());
        assertEquals(UiClipDecision.empty(), probe.toDecision());
        stack.pop();

        var mismatchedRecorded = new UiScissorSnapshot(9, 10, 10, 100, 100);
        var mismatchExpected = UiClipDecision.choose(rect, mismatchedRecorded, parent, SCALE_1);
        UiClipDecision.choose(probe, rect, mismatchedRecorded, parent, SCALE_1);
        assertEquals(UiClipDecision.Mode.EXACT_ANALYTIC, probe.mode());
        assertDecisionEquals(mismatchExpected, probe);

        GlobalScissorState.resetForNewFrame();
        try {
            assertFalse(GlobalScissorState.snapshotPresent());
            assertEquals(0, GlobalScissorState.snapshotX());
            GlobalScissorState.push(130, 790, 50, 50);
            assertTrue(GlobalScissorState.snapshotPresent());
            assertEquals(130, GlobalScissorState.snapshotX());
            assertEquals(790, GlobalScissorState.snapshotY());
            assertEquals(50, GlobalScissorState.snapshotWidth());
            assertEquals(50, GlobalScissorState.snapshotHeight());
            var currentExpected = UiClipDecision.choose(rect, recorded, GlobalScissorState.snapshot(), SCALE_1);
            UiClipDecision.chooseCurrent(probe, rect, recorded, SCALE_1);
            assertDecisionEquals(currentExpected, probe);
            GlobalScissorState.suspend();
            assertFalse(GlobalScissorState.snapshotPresent());
            UiClipDecision.chooseCurrent(probe, rect, recorded, SCALE_1);
            assertDecisionEquals(UiClipDecision.choose(rect, recorded, null, SCALE_1), probe);
            assertFalse(probe.hasScissor());
            assertEquals(UiClipDecision.Mode.EXACT_ANALYTIC, probe.mode());
        } finally {
            GlobalScissorState.resetForNewFrame();
        }
    }

    private static void assertDecisionEquals(UiClipDecision.Decision expected, UiClipDecision.View actual) {
        assertEquals(expected.mode(), actual.mode());
        assertEquals(expected.hasScissor(), actual.hasScissor());
        if (expected.hasScissor()) {
            assertEquals(expected.scissorX(), actual.scissorX());
            assertEquals(expected.scissorY(), actual.scissorY());
            assertEquals(expected.scissorWidth(), actual.scissorWidth());
            assertEquals(expected.scissorHeight(), actual.scissorHeight());
        }
        assertEquals(expected.clip(), actual.clip());
    }
}
