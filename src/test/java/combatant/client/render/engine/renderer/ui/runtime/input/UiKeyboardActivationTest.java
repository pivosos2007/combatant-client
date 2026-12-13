/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.InputAction;
import combatant.client.input.InputDevice;
import combatant.client.input.InputFocus;
import combatant.client.input.InputKey;
import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.input.InputModifiers;
import combatant.client.input.event.KeyboardInputEvent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiKeyboardActivationTest {
    private static UiNodeSpec control(String key, String action) {
        return new UiNodeSpec(key, UiNodeType.BUTTON, UiProps.EMPTY, UiStyle.DEFAULT, "",
                Map.of("click", action), Map.of(), List.of());
    }

    private static KeyboardInputEvent key(int physical, InputAction action) {
        return new KeyboardInputEvent(new InputKey(physical, physical, InputDevice.KEYBOARD, "test"),
                action, InputModifiers.NONE, new InputFocus.Snapshot(true, false));
    }

    private static UiKeyboardEvent press(int physical) {
        return new UiKeyboardEvent(physical, physical, 0);
    }

    private static OwnerScope owner() {
        return new OwnerScope(UiKeyboardActivationTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static final class Route implements UiControlLifecycle {
        final List<UiControlEvent> events = new ArrayList<>();
        boolean keyboard, activation, drag, pending = true;
        int cancels;

        @Override public boolean dragEnabled() { return drag; }
        @Override public boolean keyboardEnabled() { return keyboard; }
        @Override public boolean activationEnabled() { return activation; }
        @Override public boolean canBeginDrag() { return drag; }
        @Override public void cancel() { cancels++; }
        @Override public boolean pump() { return pending; }
    }

    private static void attach(UiRuntime runtime, UiNode node, Route route) {
        var identity = node.componentIdentities().getFirst();
        var scope = runtime.actions().scoped(identity.owner());
        scope.registerMounted(identity, "edit", UiControlEvent.class, ref -> ref.argument().isEmpty(),
                (ctx, event) -> { assertSame(node, ctx.node()); route.events.add(event); return true; });
        scope.attachMountedControl(identity, "edit", route);
    }

    private static final String EDITOR_ROW = "@component:6:Editor:1:a:";

    private static UiNodeSpec virtualList(boolean horizontal, List<UiNodeSpec> rows) {
        return UiNodeSpec.fromDetachedSnapshot("list", UiNodeType.SCROLL, UiProps.EMPTY,
                UiStyle.builder().overflow(horizontal ? UiOverflow.SCROLL_X : UiOverflow.SCROLL_Y).build(),
                "", null, Map.of(), Map.of(), rows);
    }

    private static UiNode virtualFixture(UiRuntime runtime, boolean horizontal, boolean editor) {
        runtime.setTree(virtualList(horizontal, List.of()));
        runtime.layout(null, 0, 0, 40, 40);
        var owner = runtime.root();
        var index = owner.state().virtualViewport(horizontal);
        index.replace(new String[]{editor ? EDITOR_ROW : "a", "b", "c", "d", "e"},
                new float[]{20, 20, 20, 20, 20}, 0, false, 40);
        runtime.actions().register("row.click", ctx -> true);
        publishVirtual(runtime, owner);
        return owner;
    }

    private static void publishVirtual(UiRuntime runtime, UiNode owner) {
        var ticket = runtime.requestVirtualWindow(owner, 0);
        var rows = new ArrayList<UiNodeSpec>();
        for (int i = 0; i < ticket.size(); i++) {
            String key = ticket.keyAt(i);
            rows.add(UiNodeSpec.fromDetachedSnapshot(key, UiNodeType.BUTTON, UiProps.EMPTY, UiStyle.DEFAULT,
                    "", null, Map.of("click", EDITOR_ROW.equals(key) ? "@mounted.edit" : "row.click"),
                    Map.of(), List.of()));
        }
        runtime.setVirtualTree(owner, ticket, virtualList(owner.state().existingVirtualViewport().horizontal(), rows), 0);
        runtime.layout(null, 0, 0, 40, 40);
    }

    @Test void virtualNavigationCapturesPhysicalPressAcrossWindowPublication() {
        var runtime = new UiRuntime();
        try (var scope = owner()) {
            var list = virtualFixture(runtime, false, false);
            var input = runtime.input();
            var host = input.attachCombatantInput(scope, () -> true);
            input.focus(list.children().getFirst());
            var unused = key(InputKeys.DOWN, InputAction.PRESS);
            host.onKeyboard(unused);
            assertFalse(unused.isCancelled());
            assertTrue(runtime.setVirtualKeyboardNavigation(list, true));
            var down = key(InputKeys.DOWN, InputAction.PRESS);
            host.onKeyboard(down);
            assertTrue(down.isCancelled());
            assertEquals("b", input.state().focusedNode().key());
            var repeat = key(InputKeys.DOWN, InputAction.REPEAT);
            host.onKeyboard(repeat);
            assertTrue(repeat.isCancelled());
            assertSame(list, input.state().focusedNode());
            float parkedScroll = list.state().scrollY();
            var waiting = key(InputKeys.DOWN, InputAction.REPEAT);
            host.onKeyboard(waiting);
            assertTrue(waiting.isCancelled());
            assertSame(list, input.state().focusedNode());
            assertEquals(parkedScroll, list.state().scrollY());
            publishVirtual(runtime, list);
            assertEquals("c", input.state().focusedNode().key());
            var continued = key(InputKeys.DOWN, InputAction.REPEAT);
            host.onKeyboard(continued);
            assertTrue(continued.isCancelled());
            assertSame(list, input.state().focusedNode());
            publishVirtual(runtime, list);
            assertEquals("d", input.state().focusedNode().key());
            var release = key(InputKeys.DOWN, InputAction.RELEASE);
            host.onKeyboard(release);
            assertTrue(release.isCancelled());

            var end = key(InputKeys.END, InputAction.PRESS);
            host.onKeyboard(end);
            assertTrue(end.isCancelled());
            assertSame(list, input.state().focusedNode());
            publishVirtual(runtime, list);
            assertEquals("e", input.state().focusedNode().key());
            var duplicate = key(InputKeys.END, InputAction.PRESS);
            host.onKeyboard(duplicate);
            assertTrue(duplicate.isCancelled());
            var endRelease = key(InputKeys.END, InputAction.RELEASE);
            host.onKeyboard(endRelease);
            assertTrue(endRelease.isCancelled());
            assertNull(list.state().existingVirtualViewport().selection().key());
            assertNull(input.state().pressedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void virtualRepeatCannotAdoptProgrammaticOrRestoredFocus() {
        var runtime = new UiRuntime();
        try (var scope = owner()) {
            var list = virtualFixture(runtime, false, false);
            var input = runtime.input();
            var host = input.attachCombatantInput(scope, () -> true);
            assertTrue(runtime.setVirtualKeyboardNavigation(list, true));
            var first = list.children().getFirst();
            input.focus(first);
            host.onKeyboard(key(InputKeys.DOWN, InputAction.PRESS));
            var second = input.state().focusedNode();
            assertEquals("b", second.key());
            input.focus(first);
            input.focus(second);
            var stale = key(InputKeys.DOWN, InputAction.REPEAT);
            host.onKeyboard(stale);
            assertTrue(stale.isCancelled());
            assertSame(second, input.state().focusedNode());
            host.onKeyboard(key(InputKeys.DOWN, InputAction.RELEASE));

            input.focus(first);
            host.onKeyboard(key(InputKeys.DOWN, InputAction.PRESS));
            assertTrue(input.keyDown(list, press(InputKeys.DOWN)));
            assertSame(list, input.state().focusedNode());
            publishVirtual(runtime, list);
            var third = input.state().focusedNode();
            assertEquals("c", third.key());
            var superseded = key(InputKeys.DOWN, InputAction.REPEAT);
            host.onKeyboard(superseded);
            assertTrue(superseded.isCancelled());
            assertSame(third, input.state().focusedNode());
            host.onKeyboard(key(InputKeys.DOWN, InputAction.RELEASE));
            assertFalse(input.keyDown(list, new UiKeyboardEvent(InputKeys.DOWN, InputKeys.DOWN, 0, true)));
        } finally { runtime.releaseDocument(); }
    }

    @Test void virtualRepeatRetiresOnSourceReplacementAndPolicyChange() {
        var runtime = new UiRuntime();
        try (var scope = owner()) {
            var list = virtualFixture(runtime, false, false);
            var input = runtime.input();
            var host = input.attachCombatantInput(scope, () -> true);
            assertTrue(runtime.setVirtualKeyboardNavigation(list, true));
            input.focus(list.children().getFirst());
            host.onKeyboard(key(InputKeys.DOWN, InputAction.PRESS));
            var second = input.state().focusedNode();
            var index = list.state().existingVirtualViewport();
            index.stageReplacement(new String[]{"a", "b", "c", "d", "e"},
                    new float[]{20, 20, 20, 20, 20}, 0, true);
            publishVirtual(runtime, list);
            assertSame(second, input.state().focusedNode());
            var stale = key(InputKeys.DOWN, InputAction.REPEAT);
            host.onKeyboard(stale);
            assertTrue(stale.isCancelled());
            assertSame(second, input.state().focusedNode());
            host.onKeyboard(key(InputKeys.DOWN, InputAction.RELEASE));
            host.onKeyboard(key(InputKeys.UP, InputAction.PRESS));
            var first = input.state().focusedNode();
            assertEquals("a", first.key());
            assertTrue(runtime.setVirtualKeyboardNavigation(list, false));
            assertTrue(runtime.setVirtualKeyboardNavigation(list, true));
            var staleUp = key(InputKeys.UP, InputAction.REPEAT);
            host.onKeyboard(staleUp);
            assertTrue(staleUp.isCancelled());
            assertSame(first, input.state().focusedNode());
            host.onKeyboard(key(InputKeys.UP, InputAction.RELEASE));
            host.onKeyboard(key(InputKeys.DOWN, InputAction.PRESS));
            assertSame(second, input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void virtualNavigationUsesAxisAndPendingCursorWithoutSelecting() {
        var runtime = new UiRuntime();
        try {
            var list = virtualFixture(runtime, true, false);
            var input = runtime.input();
            assertTrue(runtime.setVirtualKeyboardNavigation(list, true));
            input.focus(list.children().getFirst());
            assertFalse(input.keyDown(list, press(InputKeys.DOWN)));
            assertFalse(input.keyDown(list, new UiKeyboardEvent(InputKeys.RIGHT, InputKeys.RIGHT, InputModifierMask.SHIFT)));
            assertTrue(input.keyDown(list, press(InputKeys.END)));
            assertSame(list, input.state().focusedNode());
            assertTrue(input.keyDown(list, press(InputKeys.LEFT)));
            publishVirtual(runtime, list);
            assertEquals("d", input.state().focusedNode().key());
            assertNull(list.state().existingVirtualViewport().selection().key());
            assertTrue(input.keyDown(list, press(InputKeys.HOME)));
            assertSame(list, input.state().focusedNode());
            assertTrue(runtime.setVirtualKeyboardNavigation(list, false));
            publishVirtual(runtime, list);
            assertSame(list, input.state().focusedNode());
            assertFalse(input.keyDown(list, press(InputKeys.RIGHT)));
        } finally { runtime.releaseDocument(); }
    }

    @Test void explicitKeyboardRouteWinsInsideOptedInVirtualList() {
        var runtime = new UiRuntime();
        try {
            var list = virtualFixture(runtime, false, true);
            var node = list.children().getFirst();
            var route = new Route();
            route.keyboard = true;
            attach(runtime, node, route);
            var input = runtime.input();
            assertTrue(runtime.setVirtualKeyboardNavigation(list, true));
            input.focus(node);
            var down = press(InputKeys.DOWN);
            assertTrue(input.keyDown(list, down));
            assertEquals(List.of(down), route.events);
            assertSame(node, input.state().focusedNode());
            assertEquals(0f, list.state().scrollY());
        } finally { runtime.releaseDocument(); }
    }

    @Test void capturedPointerCannotBeDisplacedByVirtualKeyboardNavigation() {
        var runtime = new UiRuntime();
        try {
            var list = virtualFixture(runtime, false, false);
            var input = runtime.input();
            assertTrue(runtime.setVirtualKeyboardNavigation(list, true));
            var row = list.children().getFirst();
            var pointer = new UiPointerEvent(row.bounds().x() + 1, row.bounds().y() + 1, 0);
            assertTrue(input.pointerDown(list, pointer));
            assertSame(row, input.state().pressedNode());
            assertFalse(input.keyDown(list, press(InputKeys.END)));
            assertSame(row, input.state().focusedNode());
            assertSame(row, input.state().pressedNode());
            input.cancelPointer();
            assertTrue(input.keyDown(list, press(InputKeys.END)));
            assertSame(list, input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void globalActionReceivesSemanticActivationOnlyOncePerPhysicalPress() {
        var runtime = new UiRuntime();
        try (var owner = owner()) {
            runtime.setTree(control("button", "activate"));
            var node = runtime.root();
            var events = new ArrayList<Object>();
            runtime.actions().register("activate", ctx -> { events.add(ctx.event()); return true; });
            var host = runtime.input().attachCombatantInput(owner, () -> true);
            runtime.input().focus(node);
            var down = key(InputKeys.ENTER, InputAction.PRESS);
            host.onKeyboard(down);
            assertTrue(down.isCancelled());
            assertEquals(List.of(new UiControlEvent.Activate(InputKeys.ENTER, InputKeys.ENTER, 0)), events);
            var repeat = key(InputKeys.ENTER, InputAction.REPEAT);
            host.onKeyboard(repeat);
            assertTrue(repeat.isCancelled());
            var duplicate = key(InputKeys.ENTER, InputAction.PRESS);
            host.onKeyboard(duplicate);
            assertTrue(duplicate.isCancelled());
            var release = key(InputKeys.ENTER, InputAction.RELEASE);
            host.onKeyboard(release);
            assertTrue(release.isCancelled());
            assertEquals(1, events.size());
            assertNull(runtime.input().state().pressedNode());
            assertFalse(node.state().active());
            assertFalse(runtime.input().keyDown(node, new UiKeyboardEvent(InputKeys.SPACE,
                    InputKeys.SPACE, InputModifierMask.CONTROL)));
            assertTrue(runtime.input().keyDown(node, press(InputKeys.KP_ENTER)));
            assertEquals(2, events.size());
        } finally { runtime.releaseDocument(); }
    }

    @Test void explicitKeyboardRouteHasPriorityAndOptOutDoesNotActivate() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:", "@mounted.edit"));
            var node = runtime.root();
            var route = new Route();
            attach(runtime, node, route);
            var input = runtime.input();
            input.focus(node);
            assertFalse(input.keyDown(node, press(InputKeys.SPACE)));
            route.activation = true;
            var lease = input.pressFocusedKey(press(InputKeys.SPACE));
            assertNotNull(lease);
            assertEquals(List.of(new UiControlEvent.Activate(InputKeys.SPACE, InputKeys.SPACE, 0)), route.events);
            route.keyboard = true;
            // A later mode change cannot turn the held activation into keyboard repeat.
            assertFalse(input.dispatchFocusedTarget(lease, new UiKeyboardEvent(InputKeys.SPACE, InputKeys.SPACE, 0, true)));
            var key = press(InputKeys.ENTER);
            assertTrue(input.keyDown(node, key));
            assertEquals(key, route.events.getLast());
            assertEquals(2, route.events.size());
        } finally { runtime.releaseDocument(); }
    }

    @Test void escapeCancelsPendingRouteAndInvalidatesHeldKeyWithoutBlurring() {
        var runtime = new UiRuntime();
        try (var owner = owner()) {
            runtime.setTree(control("@component:6:Editor:1:a:", "@mounted.edit"));
            var node = runtime.root();
            var route = new Route();
            route.keyboard = true;
            attach(runtime, node, route);
            var input = runtime.input();
            var host = input.attachCombatantInput(owner, () -> true);
            input.focus(node);
            var idle = key(InputKeys.ESCAPE, InputAction.PRESS);
            host.onKeyboard(idle);
            assertFalse(idle.isCancelled());
            host.onKeyboard(key(InputKeys.A, InputAction.PRESS));
            assertEquals(1, route.events.size());
            long epoch = input.controlOwnershipEpoch();
            var cancel = key(InputKeys.ESCAPE, InputAction.PRESS);
            host.onKeyboard(cancel);
            assertTrue(cancel.isCancelled());
            assertEquals(epoch + 1, input.controlOwnershipEpoch());
            assertEquals(1, route.cancels);
            assertSame(node, input.state().focusedNode());
            var held = key(InputKeys.A, InputAction.REPEAT);
            host.onKeyboard(held);
            assertTrue(held.isCancelled());
            assertEquals(1, route.events.size());
            var escapeRepeat = key(InputKeys.ESCAPE, InputAction.REPEAT);
            host.onKeyboard(escapeRepeat);
            assertTrue(escapeRepeat.isCancelled());
            var release = key(InputKeys.ESCAPE, InputAction.RELEASE);
            host.onKeyboard(release);
            assertTrue(release.isCancelled());
            assertEquals(1, route.cancels);
            assertFalse(input.cancelInteraction(node));
        } finally { runtime.releaseDocument(); }
    }

    @Test void escapeCancelsPointerCaptureWithoutSyntheticClickOrDragEnd() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:", "@mounted.edit"));
            var node = runtime.root();
            node.setBounds(new UiBounds(0, 0, 100, 100));
            var route = new Route();
            route.drag = true;
            attach(runtime, node, route);
            var input = runtime.input();
            var pointer = new UiPointerEvent(10, 10, 0);
            assertTrue(input.pointerDown(node, pointer));
            assertFalse(input.keyDown(node, new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE,
                    InputModifierMask.SHIFT)));
            assertTrue(input.keyDown(node, press(InputKeys.ESCAPE)));
            assertEquals(1, route.cancels);
            assertNull(input.state().pressedNode());
            assertFalse(input.pointerUp(node, pointer));
            assertEquals(List.of(new UiControlEvent.Drag(UiControlEvent.Phase.BEGIN, 10, 10, 0)), route.events);
        } finally { runtime.releaseDocument(); }
    }
}
