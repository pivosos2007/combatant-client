/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.InputKeys;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiFocusScopeTest {
    private static UiNodeSpec root(UiNodeSpec... children) {
        return UiNodeSpec.panel("root", null, children);
    }

    private static UiNodeSpec button(String key, String action) {
        return new UiNodeSpec(key, UiNodeType.BUTTON, UiProps.EMPTY, UiStyle.DEFAULT, "",
                Map.of("click", action), Map.of(), List.of());
    }

    private static UiNodeSpec modal() {
        return UiNodeSpec.panel("modal", null, button("first", "click"),
                UiNodeSpec.panel("nested", null, button("inner-a", "click"), button("inner-b", "click")),
                button("last", "click"));
    }

    private static OwnerScope owner() {
        return new OwnerScope(UiFocusScopeTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static UiKeyboardEvent press(int physical) {
        return new UiKeyboardEvent(physical, physical, 0);
    }

    @Test void nestedTrapWrapsAndRestoresExactPriorFocus() {
        var runtime = new UiRuntime();
        try (var outerOwner = owner(); var innerOwner = owner()) {
            runtime.setTree(root(button("outside", "click"), modal()));
            runtime.actions().register("click", ctx -> true);
            var root = runtime.root();
            var outside = root.children().getFirst();
            var modal = root.children().getLast();
            var first = modal.children().getFirst();
            var nested = modal.children().get(1);
            var innerA = nested.children().getFirst();
            var innerB = nested.children().getLast();
            var input = runtime.input();
            input.focus(outside);
            outside.state().setFocusVisible(false);
            long ownership = input.controlOwnershipEpoch();
            try (var outer = input.openFocusScope(outerOwner, modal)) {
                assertTrue(input.controlOwnershipEpoch() > ownership);
                assertSame(first, input.state().focusedNode());
                input.focus(outside);
                assertSame(first, input.state().focusedNode());
                assertTrue(input.traverseFocus(root, true));
                assertSame(modal.children().getLast(), input.state().focusedNode());
                assertTrue(input.traverseFocus(root, false));
                assertSame(first, input.state().focusedNode());
                try (var inner = input.openFocusScope(innerOwner, nested)) {
                    assertSame(innerA, input.state().focusedNode());
                    assertTrue(input.traverseFocus(root, true));
                    assertSame(innerB, input.state().focusedNode());
                    assertTrue(input.traverseFocus(root, false));
                    assertSame(innerA, input.state().focusedNode());
                    input.focus(first);
                    assertSame(innerA, input.state().focusedNode());
                    assertThrows(IllegalArgumentException.class,
                            () -> input.openFocusScope(innerOwner, outside));
                    assertThrows(IllegalArgumentException.class,
                            () -> input.openFocusScope(innerOwner, nested));
                }
                assertSame(first, input.state().focusedNode());
                assertTrue(first.state().focusVisible());
            }
            assertSame(outside, input.state().focusedNode());
            assertFalse(outside.state().focusVisible());
        } finally { runtime.releaseDocument(); }
    }

    @Test void ancestorOwnerCloseRetiresAllDescendantsWithoutIntermediateRestore() {
        var runtime = new UiRuntime();
        try (var outerOwner = owner(); var innerOwner = owner()) {
            runtime.setTree(root(button("outside", "click"), modal()));
            runtime.actions().register("click", ctx -> true);
            var root = runtime.root();
            var outside = root.children().getFirst();
            var modal = root.children().getLast();
            var input = runtime.input();
            input.focus(outside);
            var outer = input.openFocusScope(outerOwner, modal);
            var inner = input.openFocusScope(innerOwner, modal.children().get(1));
            outerOwner.close();
            assertTrue(outer.isClosed());
            assertTrue(inner.isClosed());
            assertSame(outside, input.state().focusedNode());
            long epoch = input.controlOwnershipEpoch();
            inner.close();
            outer.close();
            assertEquals(epoch, input.controlOwnershipEpoch());
            assertSame(outside, input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void removedAnchorAndRemovedRestoreTargetCannotResurrectFocus() {
        var runtime = new UiRuntime();
        try (var owner = owner()) {
            runtime.setTree(root(button("outside", "click"), modal()));
            runtime.actions().register("click", ctx -> true);
            var input = runtime.input();
            var outside = runtime.root().children().getFirst();
            input.focus(outside);
            var scope = input.openFocusScope(owner, runtime.root().children().getLast());
            runtime.setTree(root(button("replacement", "click")));
            assertTrue(scope.isClosed());
            assertNull(input.state().focusedNode());
            assertFalse(outside.state().focused());
            assertTrue(input.traverseFocus(runtime.root(), false));
            assertSame(runtime.root().children().getFirst(), input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void scopeRestoresCompatibleComponentAfterNativeRootReplacement() {
        var runtime = new UiRuntime();
        String key = "@component:6:Editor:1:a:";
        try (var owner = owner()) {
            runtime.setTree(root(button(key, "click"), modal()));
            runtime.actions().register("click", ctx -> true);
            var input = runtime.input();
            var old = runtime.root().children().getFirst();
            var identity = old.componentIdentities().getFirst();
            input.focus(old);
            old.state().setFocusVisible(false);
            try (var scope = input.openFocusScope(owner, runtime.root().children().getLast())) {
                runtime.setTree(root(new UiNodeSpec(key, UiNodeType.ROW, UiProps.EMPTY,
                        UiStyle.DEFAULT, "", Map.of("click", "click"), Map.of(), List.of()), modal()));
                var replacement = runtime.root().children().getFirst();
                assertNotSame(old, replacement);
                assertSame(identity, replacement.componentIdentities().getFirst());
                assertFalse(scope.isClosed());
                assertNotSame(replacement, input.state().focusedNode());
            }
            var replacement = runtime.root().children().getFirst();
            assertSame(replacement, input.state().focusedNode());
            assertFalse(replacement.state().focusVisible());
            assertFalse(old.state().focused());
            assertNull(input.state().pressedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void scopeDoesNotRestoreToReplacementInnerComponent() {
        var runtime = new UiRuntime();
        String outer = "@component:5:Outer:1:a:";
        String inner = "@component:5:Inner:1:b:";
        String other = "@component:5:Other:1:b:";
        try (var owner = owner()) {
            runtime.setTree(root(button(outer + inner, "click"), modal()));
            runtime.actions().register("click", ctx -> true);
            var input = runtime.input();
            var old = runtime.root().children().getFirst();
            var outerIdentity = old.componentIdentities().getFirst();
            var innerIdentity = old.componentIdentities().getLast();
            input.focus(old);
            try (var scope = input.openFocusScope(owner, runtime.root().children().getLast())) {
                runtime.setTree(root(button(outer + other, "click"), modal()));
                var replacement = runtime.root().children().getFirst();
                assertSame(outerIdentity, replacement.componentIdentities().getFirst());
                assertNotSame(innerIdentity, replacement.componentIdentities().getLast());
                assertFalse(scope.isClosed());
            }
            assertNull(input.state().focusedNode());
            assertFalse(runtime.root().children().getFirst().state().focused());
        } finally { runtime.releaseDocument(); }
    }

    @Test void scopeDoesNotRestoreToDisabledCompatibleReplacement() {
        var runtime = new UiRuntime();
        String key = "@component:6:Editor:1:a:";
        try (var owner = owner()) {
            runtime.setTree(root(button(key, "click"), modal()));
            runtime.actions().register("click", ctx -> true);
            var input = runtime.input();
            input.focus(runtime.root().children().getFirst());
            try (var scope = input.openFocusScope(owner, runtime.root().children().getLast())) {
                runtime.setTree(root(new UiNodeSpec(key, UiNodeType.ROW, UiProps.EMPTY,
                        UiStyle.DEFAULT, "", Map.of("click", "click"), Map.of(), List.of()), modal()));
                runtime.root().children().getFirst().state().setDisabled(true);
                assertFalse(scope.isClosed());
            }
            assertNull(input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void closedDuringProvisionalTreeRestoresOnNextOwnerPumpEvenWithoutControls() {
        var runtime = new UiRuntime();
        try (var owner = owner()) {
            runtime.setTree(root(button("outside", "click"), modal()));
            runtime.actions().register("click", ctx -> true);
            var input = runtime.input();
            var root = runtime.root();
            var outside = root.children().getFirst();
            input.focus(outside);
            var scope = input.openFocusScope(owner, root.children().getLast());
            var focused = input.state().focusedNode();
            long ownership = input.controlOwnershipEpoch();
            input.beginTreeUpdate();
            try {
                scope.close();
                assertTrue(scope.isClosed());
                assertTrue(input.controlOwnershipEpoch() > ownership);
                assertSame(focused, input.state().focusedNode());
                assertFalse(input.traverseFocus(root, false));
            } finally { input.endTreeUpdate(); }
            input.pumpControls();
            assertSame(outside, input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void emptyScopeStillOwnsTabAndActivationChangeRetiresItOnIdlePump() {
        var runtime = new UiRuntime();
        var active = new AtomicBoolean(true);
        try (var owner = new OwnerScope(UiFocusScopeTest.class, OwnerScope.Lifetime.DOCUMENT, active::get)) {
            runtime.setTree(root(button("outside", "click"), UiNodeSpec.panel("empty", null)));
            runtime.actions().register("click", ctx -> true);
            var input = runtime.input();
            var root = runtime.root();
            var outside = root.children().getFirst();
            input.focus(outside);
            var scope = input.openFocusScope(owner, root.children().getLast());
            assertNull(input.state().focusedNode());
            assertTrue(input.keyDown(root, press(InputKeys.TAB)));
            assertNull(input.state().focusedNode());
            active.set(false);
            input.pumpControls();
            assertTrue(scope.isClosed());
            assertSame(outside, input.state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void modalInputCannotActivateOrWheelBackground() {
        var runtime = new UiRuntime();
        try (var owner = owner()) {
            runtime.setTree(root(button("outside", "outside"), UiNodeSpec.panel("modal", null,
                    button("inside", "inside"))));
            var outsideCalls = new AtomicInteger();
            var insideCalls = new AtomicInteger();
            runtime.actions().register("outside", ctx -> { outsideCalls.incrementAndGet(); return true; });
            runtime.actions().register("inside", ctx -> { insideCalls.incrementAndGet(); return true; });
            var input = runtime.input();
            var root = runtime.root();
            var outside = root.children().getFirst();
            var modal = root.children().getLast();
            var inside = modal.children().getFirst();
            root.setBounds(new UiBounds(0, 0, 100, 100));
            outside.setBounds(new UiBounds(0, 0, 35, 100));
            modal.setBounds(new UiBounds(40, 0, 60, 100));
            inside.setBounds(modal.bounds());
            input.focus(outside);
            var background = new UiPointerEvent(10, 10, 0);
            try (var scope = input.openFocusScope(owner, modal)) {
                assertSame(inside, input.state().focusedNode());
                assertTrue(input.pointerDown(root, background));
                assertNull(input.state().pressedNode());
                assertTrue(input.pointerUp(root, background));
                assertTrue(input.scroll(root, new UiScrollEvent(10, 10, 0, 1)));
                assertSame(inside, input.state().focusedNode());
                assertEquals(0, outsideCalls.get());
                var foreground = new UiPointerEvent(60, 10, 0);
                assertTrue(input.pointerDown(root, foreground));
                assertTrue(input.pointerUp(root, foreground));
                assertEquals(1, insideCalls.get());
            }
            assertTrue(input.pointerDown(root, background));
            assertTrue(input.pointerUp(root, background));
            assertEquals(1, outsideCalls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void synchronousInputReleaseDuringScopeOpeningRetiresHandleAndNeverRestoresOldTree() {
        var runtime = new UiRuntime();
        try (var owner = owner()) {
            String action = "@mounted.edit";
            runtime.setTree(root(button("@component:6:Editor:1:a:", action), modal()));
            runtime.actions().register("click", ctx -> true);
            var root = runtime.root();
            var editor = root.children().getFirst();
            var identity = editor.componentIdentities().getFirst();
            var registrations = runtime.actions().scoped(identity.owner());
            registrations.registerMounted(identity, "edit", UiControlEvent.class, ref -> ref.argument().isEmpty(),
                    (ctx, event) -> true);
            registrations.attachMountedControl(identity, "edit", new UiControlLifecycle() {
                @Override public boolean dragEnabled() { return false; }
                @Override public boolean keyboardEnabled() { return true; }
                @Override public boolean canBeginDrag() { return false; }
                @Override public void cancel() { runtime.releaseInput(); }
                @Override public boolean pump() { return true; }
            });
            var input = runtime.input();
            input.focus(editor);
            assertTrue(input.keyDown(root, press(InputKeys.ENTER)));
            var scope = input.openFocusScope(owner, root.children().getLast());
            assertTrue(scope.isClosed());
            assertNull(input.state().focusedNode());
            assertFalse(editor.state().focused());
            assertFalse(input.hasCommittedRoot(root));
        } finally { runtime.releaseDocument(); }
    }
}
