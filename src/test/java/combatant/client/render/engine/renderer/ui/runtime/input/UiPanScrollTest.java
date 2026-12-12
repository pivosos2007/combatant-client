/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiPanScrollTest {
    private static final UiPointerGesture.Policy PAN = new UiPointerGesture.Policy(4, 0, false, true);

    private static final class Fixture implements AutoCloseable {
        final UiRuntime runtime = new UiRuntime();
        final UiNode node;
        final UiPanScroll route;

        Fixture() {
            runtime.setTree(new UiNodeSpec("@component:8:Viewport:1:a:", UiNodeType.SCROLL, UiProps.EMPTY,
                    UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(), "",
                    Map.of("click", "@mounted.pan"), Map.of(), List.of()));
            node = runtime.root();
            node.setBounds(new UiBounds(0, 0, 100, 100));
            node.state().setContentSize(100, 500);
            route = UiPanScroll.mount(runtime, node.componentIdentities().getFirst(), "pan", PAN, UiScrollKinetics.Physics.DEFAULT);
        }

        boolean down(float y) { return runtime.input().pointerDown(node, new UiPointerEvent(10, y, 0)); }
        void move(float y) { runtime.input().updateHover(node, 10, y); }
        boolean up(float y) { return runtime.input().pointerUp(node, new UiPointerEvent(10, y, 0)); }
        @Override public void close() { runtime.releaseDocument(); }
    }

    @Test void panTargetIsAppliedByNormalScrollTickWithoutSmoothingOrLostRelayout() {
        try (var f = new Fixture()) {
            assertTrue(f.down(60));
            f.move(58);
            assertEquals(0f, f.node.state().targetScrollY());
            f.move(30);
            assertEquals(30f, f.node.state().targetScrollY());
            assertEquals(0f, f.node.state().scrollY());
            assertTrue(UiScrollRuntime.tick(f.node, 1_000_000L));
            assertEquals(30f, f.node.state().scrollY());
            assertTrue(f.up(10));
            assertTrue(UiScrollRuntime.tick(f.node, 2_000_000L));
            assertEquals(50f, f.node.state().scrollY());
        }
    }

    @Test void anotherPhysicalPressRearmsCompletedCaptureBeforePump() {
        try (var f = new Fixture()) {
            assertTrue(f.down(60)); f.move(40); assertTrue(f.up(40));
            assertTrue(UiScrollRuntime.tick(f.node, 1_000_000L));
            assertTrue(f.down(60)); f.move(40);
            assertSame(f.node, f.runtime.input().state().pressedNode());
            assertEquals(40f, f.node.state().targetScrollY());
            assertTrue(f.up(40));
        }
    }

    @Test void wheelTakeoverCancelsExactCaptureAndConsumesLateRelease() {
        try (var f = new Fixture()) {
            assertTrue(f.down(60)); f.move(30);
            assertSame(f.node, UiScrollRuntime.routeWheel(f.node, f.node, 0, 5, 1));
            float target = f.node.state().targetScrollY();
            f.runtime.input().pumpControls();
            assertNull(f.runtime.input().state().pressedNode());
            assertTrue(f.up(0));
            assertEquals(target, f.node.state().targetScrollY());
        }
    }

    @Test void programmaticTargetAndScrollbarRevokeDirectOwnershipWithoutStaleWrite() {
        try (var f = new Fixture()) {
            var state = f.node.state(); var token = new Object();
            assertTrue(state.claimDirectScroll(token));
            assertTrue(state.setDirectScrollTarget(token, 0, 30, 1));
            assertTrue(UiScrollRuntime.tick(f.node, 1));
            assertTrue(state.ownsDirectScroll(token));
            state.setTargetScroll(0, 30); // even an identical externally assigned target is a takeover
            assertFalse(state.setDirectScrollTarget(token, 0, 40, 2));
            assertTrue(state.claimDirectScroll(token));
            state.setScrollbarDragging(true);
            assertFalse(state.ownsDirectScroll(token));
            assertFalse(state.claimDirectScroll(new Object()));
        }
    }

    @Test void focusLossCannotContinuePan() {
        try (var f = new Fixture()) {
            assertTrue(f.down(60)); f.move(30);
            f.runtime.input().focus(null);
            float target = f.node.state().targetScrollY();
            f.runtime.input().pumpControls();
            assertTrue(f.up(0));
            assertEquals(target, f.node.state().targetScrollY());
            assertTrue(f.node.state().claimDirectScroll(new Object()));
        }
    }

    @Test void measuredAnchorCorrectionRetainsPanAndItsNextPointerDelta() {
        try (var f = new Fixture()) {
            var state = f.node.state();
            var viewport = state.virtualViewport(false);
            long generation = viewport.replace(new String[]{"a", "b", "c", "d"},
                    new float[]{100, 100, 100, 100}, 0, false, 100);
            state.setScroll(0, 120);
            assertTrue(f.down(60)); f.move(40);
            assertTrue(UiScrollRuntime.tick(f.node, 1_000_000L));
            assertEquals(140f, state.scrollY());
            assertTrue(viewport.measure(generation, "a", 150, 100));
            assertEquals(190f, state.targetScrollY());
            f.move(30);
            assertEquals(200f, state.targetScrollY());
            assertTrue(viewport.measureBatch(generation, new int[]{0}, new float[]{160}, 1, 100));
            f.move(20);
            assertEquals(220f, state.targetScrollY());
            assertTrue(f.up(20));
        }
    }

    @Test void stableReplacementPreservesLeaseButRemovedAnchorAndExplicitNavigationRevokeIt() {
        try (var f = new Fixture()) {
            var state = f.node.state();
            var viewport = state.virtualViewport(false);
            viewport.replace(new String[]{"a", "b", "c", "d"}, new float[]{100, 100, 100, 100}, 0, false, 100);
            state.setScroll(0, 120);
            var token = new Object();
            assertTrue(state.claimDirectScroll(token));
            assertTrue(state.setDirectScrollTarget(token, 0, 140, 1));
            viewport.replace(new String[]{"x", "a", "b", "c", "d"}, new float[]{50, 100, 100, 100, 100}, 0, false, 100);
            assertTrue(state.ownsDirectScroll(token));
            assertEquals(190f, state.targetScrollY());
            assertTrue(UiScrollRuntime.tick(f.node, 2));
            assertEquals(190f, state.scrollY());
            viewport.replace(new String[]{"x", "a", "c", "d"}, new float[]{50, 100, 100, 100}, 0, false, 100);
            assertFalse(state.ownsDirectScroll(token));
            assertTrue(state.claimDirectScroll(token));
            assertTrue(viewport.scrollToKey("a", UiVirtualViewport.Alignment.START, 100, false));
            assertFalse(state.ownsDirectScroll(token));
        }
    }

    @Test void tickClampsGeometryWithoutRevokingDirectLease() {
        try (var f = new Fixture()) {
            var state = f.node.state(); var token = new Object();
            assertTrue(state.claimDirectScroll(token));
            assertTrue(state.setDirectScrollTarget(token, 0, 350, 1));
            state.setContentSize(100, 200);
            assertTrue(UiScrollRuntime.tick(f.node, 2));
            assertTrue(state.ownsDirectScroll(token));
            assertEquals(100f, state.scrollY());
            assertEquals(100f, state.targetScrollY());
        }
    }

}
