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
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiPointerGestureDispatchTest {
    private static final String ACTION = "@mounted.edit";
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);
    private static final UiPointerGesture.Policy TAP_DRAG = new UiPointerGesture.Policy(4, 0, true, true);

    private static final class Route implements UiControlLifecycle {
        final UiPointerGesture.Policy policy;
        final List<UiControlEvent> events = new ArrayList<>();
        int cancels;
        boolean admit = true;
        boolean text, immediateDrag;
        Route(UiPointerGesture.Policy policy) { this.policy = policy; }
        @Override public UiPointerGesture.Policy pointerGesturePolicy() { return policy; }
        @Override public boolean canBeginGesture() { return admit; }
        @Override public boolean dragEnabled() { return immediateDrag; }
        @Override public boolean textEnabled() { return text; }
        @Override public boolean keyboardEnabled() { return false; }
        @Override public boolean canBeginDrag() { return immediateDrag && admit; }
        @Override public void cancel() { cancels++; }
        @Override public boolean pump() { return false; }
    }

    private static UiNode mount(UiRuntime runtime, Route route) {
        runtime.setTree(new UiNodeSpec("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiProps.EMPTY,
                UiStyle.DEFAULT, "", Map.of("click", ACTION), Map.of(), List.of()));
        var node = runtime.root();
        node.setBounds(new UiBounds(0, 0, 100, 100));
        attach(runtime, node, route);
        return node;
    }

    private static void attach(UiRuntime runtime, UiNode node, Route route) {
        var identity = node.componentIdentities().getFirst();
        var scope = runtime.actions().scoped(identity.owner());
        scope.registerMounted(identity, "edit", UiControlEvent.class, ref -> ref.argument().isEmpty(),
                (ctx, event) -> { assertSame(node, ctx.node()); route.events.add(event); return true; });
        scope.attachMountedControl(identity, "edit", route);
    }

    @Test void repeatedHoldDispatchesWhilePressedAndReleaseDoesNotBecomeTap() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(new UiPointerGesture.Policy(4, 1_000_000L, true, true, false, 1_000_000L));
            var node = mount(runtime, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            long deadline = System.nanoTime() + 200_000_000L;
            while (route.events.size() < 2 && System.nanoTime() < deadline) {
                input.pumpControls();
                Thread.onSpinWait();
            }
            assertTrue(route.events.size() >= 2, "Expected initial hold and repeat");
            assertInstanceOf(UiControlEvent.Hold.class, route.events.get(0));
            assertInstanceOf(UiControlEvent.Hold.class, route.events.get(1));
            long first = ((UiControlEvent.Hold) route.events.get(0)).elapsedNanos();
            long second = ((UiControlEvent.Hold) route.events.get(1)).elapsedNanos();
            assertTrue(second > first);
            assertTrue(input.pointerUp(node, LEFT));
            assertTrue(route.events.stream().allMatch(UiControlEvent.Hold.class::isInstance));
            assertNull(input.state().pressedNode());
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void pendingCaptureSurvivesEmptyPumpAndReleasesAsOneTap() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            input.pumpControls();
            assertSame(node, input.state().pressedNode());
            assertTrue(route.events.isEmpty());
            assertTrue(input.pointerUp(node, LEFT));
            assertEquals(List.of(LEFT), route.events);
            input.pumpControls();
            assertEquals(0, route.cancels);
        } finally { runtime.releaseDocument(); }
    }

    @Test void pendingCaptureSurvivesVetoAndCommittedUpdateOfSameRegistration() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var input = runtime.input();
            var identity = node.componentIdentities().getFirst();
            var scope = identity.owner();
            assertTrue(input.pointerDown(node, LEFT));
            var capture = input.state().pressedRegistration();
            assertNotNull(capture);

            var replacement = new UiNodeSpec("replacement", UiNodeType.PANEL, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", Map.of(), Map.of(), List.of());
            assertFalse(runtime.trySetTree(replacement, () -> false));
            assertSame(node, runtime.root());
            assertSame(capture, input.state().pressedRegistration());
            assertTrue(scope.isActive());
            assertEquals(0, route.cancels);

            var update = new UiNodeSpec(node.key(), UiNodeType.BUTTON, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", Map.of("click", ACTION), Map.of("testRevision", 1), List.of());
            assertTrue(runtime.trySetTree(update, () -> true));
            assertSame(node, runtime.root());
            assertEquals(1, node.metadata().get("testRevision"));
            assertSame(identity, node.componentIdentities().getFirst());
            assertSame(node, input.state().pressedNode());
            assertSame(capture, input.state().pressedRegistration());
            assertSame(node, input.state().focusedNode());
            assertEquals(0, route.cancels);
            assertTrue(route.events.isEmpty());
            assertTrue(input.pointerUp(node, LEFT));
            assertEquals(List.of(LEFT), route.events);
            input.pumpControls();
            assertEquals(0, route.cancels);
        } finally { runtime.releaseDocument(); }
    }

    @Test void committedRetirementRevokesGestureAndConsumesOriginalRelease() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var input = runtime.input();
            var scope = node.componentIdentities().getFirst().owner();
            assertTrue(input.pointerDown(node, LEFT));
            var capture = input.state().pressedRegistration();
            var replacement = new UiNodeSpec("replacement", UiNodeType.PANEL, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", Map.of(), Map.of(), List.of());
            assertTrue(runtime.trySetTree(replacement, () -> true));
            assertFalse(scope.isActive());
            assertFalse(runtime.actions().isCurrentControl(capture, node, route));
            assertNull(input.state().pressedNode());
            assertEquals(1, route.cancels);
            assertTrue(input.pointerUp(runtime.root(), LEFT));
            assertFalse(input.pointerUp(runtime.root(), LEFT));
            assertTrue(route.events.isEmpty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void identityCheckDoesNotGrantLifecycleOrDispatchWhileSuspended() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var actions = runtime.actions();
            var capture = actions.capture(ACTION, node);
            assertNotNull(capture);
            assertSame(route, actions.controlLifecycle(capture, node));
            actions.setDispatchSuspended(true);
            try {
                assertTrue(actions.isCurrentControl(capture, node, route));
                assertNull(actions.controlLifecycle(capture, node));
                assertNull(actions.capture(ACTION, node));
                assertFalse(actions.dispatchCaptured(capture,
                        new combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext(node, null, LEFT)));
                assertTrue(route.events.isEmpty());
            } finally { actions.setDispatchSuspended(false); }
            var replacement = new Route(TAP_DRAG);
            attach(runtime, node, replacement);
            assertFalse(actions.isCurrentControl(capture, node, route));
            assertFalse(actions.isCurrentControl(capture, node, replacement));
            assertTrue(actions.isCurrentControl(actions.capture(ACTION, node), node, replacement));
        } finally { runtime.releaseDocument(); }
    }

    @Test void dragUsesOriginalPressAndActualReleaseOutsideAndRejectsOtherButton() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            input.updateHover(node, 14, 10);
            assertTrue(route.events.isEmpty());
            input.updateHover(node, 20, 10);
            assertFalse(input.pointerUp(node, new UiPointerEvent(80, 10, 1)));
            assertSame(node, input.state().pressedNode());
            assertTrue(input.pointerUp(node, new UiPointerEvent(150, 10, 0)));
            assertEquals(List.of(new UiControlEvent.Drag(UiControlEvent.Phase.BEGIN, 10, 10, 0),
                    new UiControlEvent.Drag(UiControlEvent.Phase.UPDATE, 20, 10, 0),
                    new UiControlEvent.Drag(UiControlEvent.Phase.UPDATE, 150, 10, 0),
                    new UiControlEvent.Drag(UiControlEvent.Phase.END, 150, 10, 0)), route.events);
            assertNull(input.state().pressedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void cancellationAndDeniedAdmissionDoNotFallBackToClick() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            input.cancelPointer();
            assertTrue(input.pointerUp(node, LEFT));
            assertFalse(input.pointerUp(node, LEFT));
            assertEquals(1, route.cancels);
            assertTrue(route.events.isEmpty());
            input.pumpControls();
            route.admit = false;
            assertTrue(input.pointerDown(node, LEFT));
            assertTrue(input.pointerUp(node, LEFT));
            assertFalse(input.pointerUp(node, LEFT));
            assertTrue(route.events.isEmpty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void replacementCannotInheritPendingGesture() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            var replacement = new Route(TAP_DRAG);
            attach(runtime, node, replacement);
            input.updateHover(node, 25, 10);
            assertTrue(input.pointerUp(node, LEFT));
            assertEquals(1, route.cancels);
            assertTrue(route.events.isEmpty());
            assertTrue(replacement.events.isEmpty());
        } finally { runtime.releaseDocument(); }
    }

    private static UiNode mountNested(UiRuntime runtime, Route parent, Route child) {
        var childSpec = new UiNodeSpec("@component:5:Child:1:c:", UiNodeType.BUTTON, UiProps.EMPTY,
                UiStyle.DEFAULT, "", Map.of("click", ACTION), Map.of(), List.of());
        runtime.setTree(new UiNodeSpec("@component:6:Parent:1:p:", UiNodeType.PANEL, UiProps.EMPTY,
                UiStyle.DEFAULT, "", Map.of("click", ACTION), Map.of(), List.of(childSpec)));
        var root = runtime.root();
        root.setBounds(new UiBounds(0, 0, 100, 100));
        var leaf = root.children().getFirst();
        leaf.setBounds(new UiBounds(0, 0, 40, 40));
        attach(runtime, root, parent);
        attach(runtime, leaf, child);
        return root;
    }

    private static Route interceptingRoute() {
        return new Route(new UiPointerGesture.Policy(4, 0, true, true, true));
    }

    @Test void ancestorOptInCapturesDescendantPressAndTapExclusively() {
        var runtime = new UiRuntime();
        try {
            var parent = interceptingRoute();
            var child = new Route(null);
            var root = mountNested(runtime, parent, child);
            var input = runtime.input();
            assertTrue(input.pointerDown(root, LEFT));
            assertSame(root, input.state().pressedNode());
            assertSame(root, input.state().focusedNode());
            assertTrue(input.pointerUp(root, LEFT));
            assertEquals(List.of(LEFT), parent.events);
            assertTrue(child.events.isEmpty());
            assertEquals(0, child.cancels);
        } finally { runtime.releaseDocument(); }
    }

    @Test void descendantRecognizerHasPriorityOverInterceptingAncestor() {
        var runtime = new UiRuntime();
        try {
            var parent = interceptingRoute();
            var child = new Route(TAP_DRAG);
            var root = mountNested(runtime, parent, child);
            var input = runtime.input();
            assertTrue(input.pointerDown(root, LEFT));
            assertSame(root.children().getFirst(), input.state().pressedNode());
            assertTrue(input.pointerUp(root, LEFT));
            assertTrue(parent.events.isEmpty());
            assertEquals(List.of(LEFT), child.events);
        } finally { runtime.releaseDocument(); }
    }

    @Test void descendantTextAndImmediateDragAreExclusive() {
        for (boolean text : new boolean[]{true, false}) {
            var runtime = new UiRuntime();
            try {
                var parent = interceptingRoute();
                var child = new Route(null);
                child.text = text;
                child.immediateDrag = !text;
                var root = mountNested(runtime, parent, child);
                var input = runtime.input();
                assertTrue(input.pointerDown(root, LEFT));
                assertSame(root.children().getFirst(), input.state().pressedNode());
                assertTrue(input.pointerUp(root, LEFT));
                assertTrue(parent.events.isEmpty());
                if (text) assertEquals(List.of(LEFT), child.events);
                else assertEquals(List.of(new UiControlEvent.Drag(UiControlEvent.Phase.BEGIN, 10, 10, 0),
                        new UiControlEvent.Drag(UiControlEvent.Phase.UPDATE, 10, 10, 0),
                        new UiControlEvent.Drag(UiControlEvent.Phase.END, 10, 10, 0)), child.events);
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void ancestorDeniedAdmissionCannotRetargetToDescendant() {
        var runtime = new UiRuntime();
        try {
            var parent = interceptingRoute();
            parent.admit = false;
            var child = new Route(null);
            var root = mountNested(runtime, parent, child);
            var input = runtime.input();
            assertTrue(input.pointerDown(root, LEFT));
            assertNull(input.state().pressedNode());
            assertTrue(input.pointerUp(root, LEFT));
            assertFalse(input.pointerUp(root, LEFT));
            assertTrue(parent.events.isEmpty());
            assertTrue(child.events.isEmpty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void cancelledPrimaryReleaseDoesNotCompleteSecondaryPress() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            input.cancelPointer();
            var secondary = new UiPointerEvent(10, 10, 1);
            assertTrue(input.pointerDown(node, secondary));
            assertSame(node, input.state().pressedNode());
            assertTrue(input.pointerUp(node, LEFT));
            assertSame(node, input.state().pressedNode());
            assertTrue(input.pointerUp(node, secondary));
            assertNull(input.state().pressedNode());
            assertTrue(route.events.isEmpty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void newPhysicalPressRecoversWhenCancelledReleaseWasLost() {
        var runtime = new UiRuntime();
        try {
            var route = new Route(TAP_DRAG);
            var node = mount(runtime, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            input.cancelPointer();
            input.pumpControls();
            var replacement = new Route(null);
            attach(runtime, node, replacement);
            assertTrue(input.pointerDown(node, LEFT));
            assertTrue(input.pointerUp(node, LEFT));
            assertEquals(List.of(LEFT), replacement.events);
            assertTrue(route.events.isEmpty());
            assertFalse(input.pointerUp(node, LEFT));
        } finally { runtime.releaseDocument(); }
    }
}
