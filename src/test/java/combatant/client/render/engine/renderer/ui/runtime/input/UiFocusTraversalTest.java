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
import org.junit.jupiter.api.Test;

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
