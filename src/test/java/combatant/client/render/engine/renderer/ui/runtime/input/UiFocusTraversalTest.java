/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiFocusTraversalTest {
    private static UiNodeSpec root(UiNodeSpec... children) {
        return UiNodeSpec.panel("root", null, children);
    }

    private static UiNodeSpec button(String key, String action) {
        return new UiNodeSpec(key, UiNodeType.BUTTON, UiProps.of("materialRipple", true), null, "",
                Map.of("click", action), Map.of(), List.of());
    }

    private static UiKeyboardEvent tab(int modifiers, boolean repeat) {
        return new UiKeyboardEvent(InputKeys.TAB, InputKeys.TAB, modifiers, repeat);
    }

    private static final UiVirtualViewport.FocusTarget OPTION_TARGET = new UiVirtualViewport.FocusTarget(List.of(
            new UiVirtualViewport.FocusSegment("body", UiNodeType.PANEL),
            new UiVirtualViewport.FocusSegment("", UiNodeType.BUTTON)));

    private static UiNodeSpec nestedButton(String key) {
        return UiNodeSpec.fromDetachedSnapshot(key, UiNodeType.BUTTON, UiProps.EMPTY, UiStyle.DEFAULT,
                "", null, Map.of("click", "row.action"), Map.of(), List.of());
    }

    private static UiNodeSpec nestedRow(String key, int shape) {
        List<UiNodeSpec> bodyChildren = switch (shape) {
            case 1 -> List.of(nestedButton("different"));
            case 2 -> List.of(nestedButton(""), nestedButton(""));
            default -> List.of(nestedButton(""));
        };
        var body = UiNodeSpec.fromDetachedSnapshot("body", UiNodeType.PANEL, UiProps.EMPTY, UiStyle.DEFAULT,
                "", null, Map.of(), Map.of(), bodyChildren);
        return UiNodeSpec.fromDetachedSnapshot(key, UiNodeType.PANEL,
                UiProps.fromDetachedSnapshot(Map.of("interactive", false)), UiStyle.DEFAULT,
                "", null, Map.of(), Map.of(), List.of(body, nestedButton("other")));
    }

    private static UiNodeSpec nestedList(List<UiNodeSpec> rows) {
        return UiNodeSpec.fromDetachedSnapshot("list", UiNodeType.SCROLL, UiProps.EMPTY,
                UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(), "", null, Map.of(), Map.of(), rows);
    }

    private static UiNode nestedFixture(UiRuntime runtime, int shape) {
        runtime.setTree(nestedList(List.of()));
        runtime.layout(null, 0, 0, 100, 40);
        var owner = runtime.root();
        owner.state().virtualViewport(false).replace(new String[]{"a", "b", "c", "d", "e"},
                new float[]{20, 20, 20, 20, 20}, 0, false, 40);
        runtime.actions().register("row.action", ctx -> true);
        publishNested(runtime, owner, "b", shape);
        return owner;
    }

    private static void publishNested(UiRuntime runtime, UiNode owner, String malformed, int shape) {
        var ticket = runtime.requestVirtualWindow(owner, 0);
        var rows = new ArrayList<UiNodeSpec>();
        for (int i = 0; i < ticket.size(); i++) {
            String key = ticket.keyAt(i);
            rows.add(nestedRow(key, key.equals(malformed) ? shape : 0));
        }
        runtime.setVirtualTree(owner, ticket, nestedList(rows), 0);
        assertEquals("", runtime.diagnostics().counters().lastError());
        runtime.layout(null, 0, 0, 100, 40);
    }

    private static UiNode option(UiNode owner, String key) {
        for (var row : owner.children()) {
            if (row.key().equals(key)) return row.children().getFirst().children().getFirst();
        }
        throw new AssertionError("Missing row: " + key);
    }

    private static UiKeyboardEvent press(int physical) {
        return new UiKeyboardEvent(physical, physical, 0);
    }

    @Test void declaredNestedTargetReceivesFocusAcrossVirtualWindowPublication() {
        var runtime = new UiRuntime();
        try {
            var owner = nestedFixture(runtime, 0);
            var input = runtime.input();
            assertTrue(runtime.requestVirtualFocus(owner, "a", OPTION_TARGET));
            assertSame(option(owner, "a"), input.state().focusedNode());
            assertFalse(runtime.requestVirtualFocus(owner, "b")); // passive wrapper
            assertSame(option(owner, "a"), input.state().focusedNode());
            assertTrue(runtime.requestVirtualFocus(owner, "e", OPTION_TARGET));
            assertSame(owner, input.state().focusedNode());
            publishNested(runtime, owner, "", 0);
            assertSame(option(owner, "e"), input.state().focusedNode());
            assertTrue(input.state().focusedNode().state().focusVisible());
            assertNull(input.state().pressedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void nestedKeyboardNavigationOnlyAdmitsDeclaredTarget() {
        var runtime = new UiRuntime();
        try {
            var owner = nestedFixture(runtime, 0);
            var input = runtime.input();
            assertTrue(runtime.setVirtualKeyboardNavigation(owner, OPTION_TARGET));
            var other = owner.children().getFirst().children().getLast();
            input.focus(other);
            assertFalse(input.keyDown(owner, press(InputKeys.DOWN)));
            assertSame(other, input.state().focusedNode());
            input.focus(option(owner, "a"));
            assertTrue(input.keyDown(owner, press(InputKeys.DOWN)));
            assertSame(option(owner, "b"), input.state().focusedNode());
            assertTrue(input.keyDown(owner, press(InputKeys.END)));
            assertSame(owner, input.state().focusedNode());
            assertTrue(input.keyDown(owner, press(InputKeys.UP)));
            publishNested(runtime, owner, "", 0);
            assertSame(option(owner, "d"), input.state().focusedNode());
            assertNull(owner.state().existingVirtualViewport().selection().key());
        } finally { runtime.releaseDocument(); }
    }

    @Test void missingAmbiguousAndWrongTypePathsNeverFallBackToAnotherControl() {
        var runtime = new UiRuntime();
        try {
            var owner = nestedFixture(runtime, 2);
            var input = runtime.input();
            assertTrue(runtime.requestVirtualFocus(owner, "a", OPTION_TARGET));
            var prior = input.state().focusedNode();
            assertFalse(runtime.requestVirtualFocus(owner, "b", OPTION_TARGET));
            var wrongType = new UiVirtualViewport.FocusTarget(List.of(
                    new UiVirtualViewport.FocusSegment("body", UiNodeType.BUTTON)));
            assertFalse(runtime.requestVirtualFocus(owner, "a", wrongType));
            assertSame(prior, input.state().focusedNode());
            assertEquals(0f, owner.state().scrollY());

            assertTrue(runtime.requestVirtualFocus(owner, "e", OPTION_TARGET));
            publishNested(runtime, owner, "e", 1);
            assertSame(owner, input.state().focusedNode());
            publishNested(runtime, owner, "", 0);
            assertSame(owner, input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void navigationTargetChangeRetiresPendingFocusAndPathIsImmutable() {
        var runtime = new UiRuntime();
        try {
            var owner = nestedFixture(runtime, 0);
            var mutable = new ArrayList<>(OPTION_TARGET.path());
            var target = new UiVirtualViewport.FocusTarget(mutable);
            mutable.clear();
            assertEquals(OPTION_TARGET, target);
            assertThrows(UnsupportedOperationException.class, () -> target.path().clear());
            assertThrows(IllegalArgumentException.class, () -> new UiVirtualViewport.FocusTarget(
                    java.util.Collections.nCopies(33, new UiVirtualViewport.FocusSegment("x", UiNodeType.PANEL))));
            assertTrue(runtime.setVirtualKeyboardNavigation(owner, target));
            assertTrue(runtime.requestVirtualFocus(owner, "a", target));
            assertTrue(runtime.input().keyDown(owner, press(InputKeys.END)));
            assertSame(owner, runtime.input().state().focusedNode());
            assertTrue(runtime.setVirtualKeyboardNavigation(owner, false));
            publishNested(runtime, owner, "", 0);
            assertSame(owner, runtime.input().state().focusedNode());
            assertFalse(runtime.input().keyDown(owner, press(InputKeys.HOME)));
        } finally { runtime.releaseDocument(); }
    }

    @Test void documentOrderWrapsInBothDirectionsWithoutInvokingActions() {
        var runtime = new UiRuntime();
        try {
            var calls = new AtomicInteger();
            runtime.setTree(root(button("first", "a"), UiNodeSpec.panel("nested", null,
                    button("second", "b")), button("third", "c")));
            for (String action : List.of("a", "b", "c")) {
                runtime.actions().register(action, ctx -> { calls.incrementAndGet(); return true; });
            }
            var root = runtime.root();
            var first = root.children().get(0);
            var second = root.children().get(1).children().getFirst();
            var third = root.children().get(2);
            var input = runtime.input();
            assertTrue(input.traverseFocus(root, false));
            assertSame(first, input.state().focusedNode());
            assertTrue(first.state().focusVisible());
            long epoch = input.controlFocusEpoch();
            assertTrue(input.traverseFocus(root, false));
            assertSame(second, input.state().focusedNode());
            assertFalse(first.state().focused());
            assertFalse(first.state().focusVisible());
            assertEquals(epoch + 1, input.controlFocusEpoch());
            assertTrue(input.traverseFocus(root, false));
            assertSame(third, input.state().focusedNode());
            assertTrue(input.traverseFocus(root, false));
            assertSame(first, input.state().focusedNode());
            assertTrue(input.traverseFocus(root, true));
            assertSame(third, input.state().focusedNode());
            assertEquals(0, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void skipsDisabledHiddenAndUnregisteredNodes() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(button("a", "registered"), button("missing", "missing"),
                    UiNodeSpec.panel("hidden", null, button("b", "registered")),
                    button("disabled", "registered"), button("last", "registered")));
            runtime.actions().register("registered", ctx -> true);
            var root = runtime.root();
            root.children().get(2).state().setVisible(false);
            root.children().get(3).state().setDisabled(true);
            var input = runtime.input();
            assertTrue(input.traverseFocus(root, false));
            assertSame(root.children().getFirst(), input.state().focusedNode());
            assertTrue(input.traverseFocus(root, false));
            assertSame(root.children().getLast(), input.state().focusedNode());
            runtime.actions().unregister("registered");
            assertFalse(input.traverseFocus(root, false));
        } finally { runtime.releaseDocument(); }
    }

    @Test void normalizedTabIsNavigationAndRepeatDoesNotMoveFocus() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(button("a", "a"), button("b", "a")));
            runtime.actions().register("a", ctx -> true);
            var root = runtime.root();
            var input = runtime.input();
            assertTrue(input.keyDown(root, tab(InputModifierMask.SHIFT, false)));
            assertSame(root.children().getLast(), input.state().focusedNode());
            long epoch = input.controlFocusEpoch();
            assertFalse(input.keyDown(root, tab(InputModifierMask.SHIFT, true)));
            assertEquals(epoch, input.controlFocusEpoch());
            assertFalse(UiInputDispatcher.traversalKey(tab(InputModifierMask.CONTROL, false)));
            assertFalse(UiInputDispatcher.traversalKey(tab(InputModifierMask.ALT, false)));
            assertFalse(input.keyDown(root, tab(InputModifierMask.CONTROL, false)));
            assertEquals(epoch, input.controlFocusEpoch());
            assertTrue(input.keyDown(root, tab(0, false)));
            assertSame(root.children().getFirst(), input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void pendingPointerPressCannotBeDisplacedByTraversal() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(button("a", "a"), button("b", "a")));
            runtime.actions().register("a", ctx -> true);
            var root = runtime.root();
            root.setBounds(new UiBounds(0, 0, 100, 100));
            root.children().get(0).setBounds(new UiBounds(0, 0, 50, 100));
            root.children().get(1).setBounds(new UiBounds(50, 0, 50, 100));
            var input = runtime.input();
            assertTrue(input.pointerDown(root, new UiPointerEvent(10, 10, 0)));
            UiNode pressed = input.state().pressedNode();
            assertNotNull(pressed);
            assertFalse(input.traverseFocus(root, false));
            assertSame(pressed, input.state().focusedNode());
            assertSame(pressed, input.state().pressedNode());
            input.cancelPointer();
            assertTrue(input.traverseFocus(root, false));
            assertNotSame(pressed, input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void provisionalAndForeignRootsCannotMoveFocus() {
        var runtime = new UiRuntime();
        var foreign = new UiRuntime();
        try {
            runtime.setTree(root(button("a", "a")));
            foreign.setTree(root(button("b", "b")));
            runtime.actions().register("a", ctx -> true);
            var input = runtime.input();
            assertFalse(input.traverseFocus(foreign.root(), false));
            input.beginTreeUpdate();
            try {
                assertFalse(input.traverseFocus(runtime.root(), false));
                assertNull(input.state().focusedNode());
            } finally { input.endTreeUpdate(); }
            assertTrue(input.traverseFocus(runtime.root(), false));
        } finally {
            foreign.releaseDocument();
            runtime.releaseDocument();
        }
    }
}
