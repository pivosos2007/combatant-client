/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiComponentInputLifecycleTest {
    private static final String OUTER = "@component:5:Outer:1:a:";
    private static final String INNER = "@component:5:Inner:1:b:";
    private static final String OTHER = "@component:5:Other:1:b:";
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);

    private static UiNodeSpec control(String key, UiNodeType type) {
        return new UiNodeSpec(key, type, UiProps.EMPTY, UiStyle.DEFAULT, "",
                Map.of("click", "test.click"), Map.of(), List.of());
    }

    private static UiNode bounds(UiNode node) {
        node.setBounds(new UiBounds(0, 0, 100, 100));
        return node;
    }

    @Test void compatibleRootReplacementRestoresKeyboardFocusButNotNativeNodeState() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER + INNER, UiNodeType.ROW));
        var old = bounds(runtime.root());
        runtime.input().focus(old);
        assertTrue(old.state().focusVisible());
        runtime.setTree(control(OUTER + INNER, UiNodeType.BUTTON));
        var next = runtime.root();
        assertNotSame(old, next);
        assertSame(next, runtime.input().state().focusedNode());
        assertFalse(old.state().focused());
        assertTrue(next.state().focusVisible());
        runtime.releaseDocument();
        assertNull(runtime.input().state().focusedNode());
        assertFalse(next.state().focused());
    }

    @Test void pointerFocusSurvivesCompatibleReplacementWithoutTransferringPress() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER, UiNodeType.BUTTON));
        var old = bounds(runtime.root());
        var calls = new AtomicInteger();
        runtime.actions().scoped(old.componentIdentities().get(0).owner()).register("test.click", ctx -> {
            calls.incrementAndGet(); return true;
        });
        assertTrue(runtime.input().pointerDown(old, LEFT));
        assertFalse(old.state().focusVisible());
        assertTrue(old.state().active());
        runtime.setTree(control(OUTER, UiNodeType.ROW));
        var next = bounds(runtime.root());
        assertSame(next, runtime.input().state().focusedNode());
        assertFalse(next.state().focusVisible());
        assertNull(runtime.input().state().pressedNode());
        assertFalse(old.state().active());
        assertFalse(runtime.input().pointerUp(next, LEFT));
        assertEquals(0, calls.get());
        assertTrue(runtime.input().pointerDown(next, LEFT));
        assertTrue(runtime.input().pointerUp(next, LEFT));
        assertEquals(1, calls.get());
        runtime.releaseDocument();
    }

    @Test void survivingWrapperDoesNotRestoreFocusToNewInnerComponent() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER + INNER, UiNodeType.ROW));
        var old = runtime.root();
        runtime.input().focus(old);
        runtime.setTree(control(OUTER + OTHER, UiNodeType.ROW));
        assertNull(runtime.input().state().focusedNode());
        assertFalse(old.state().focused());
        assertFalse(runtime.root().state().focused());
        runtime.releaseDocument();
    }

    @Test void compatibleNativeReorderPreservesFocus() {
        var runtime = new UiRuntime();
        var first = control(OUTER, UiNodeType.BUTTON);
        var second = control(OTHER, UiNodeType.BUTTON);
        runtime.setTree(UiNodeSpec.root(first, second));
        var root = runtime.root();
        var a = root.children().get(0);
        runtime.input().focus(a);
        runtime.setTree(UiNodeSpec.root(second, first));
        assertSame(a, runtime.root().children().get(1));
        assertSame(a, runtime.input().state().focusedNode());
        assertTrue(a.state().focusVisible());
        runtime.releaseDocument();
    }

    @Test void disabledReplacementCannotRestoreFocus() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER, UiNodeType.ROW));
        runtime.input().focus(runtime.root());
        runtime.setTree(new UiNodeSpec(OUTER, UiNodeType.BUTTON, UiProps.of("disabled", true),
                UiStyle.DEFAULT, "", Map.of(), Map.of(), List.of()));
        assertNull(runtime.input().state().focusedNode());
        runtime.releaseDocument();
    }

    @Test void closedComponentScopeDisablesLegacyDispatchAndCancelsInput() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER, UiNodeType.BUTTON));
        var node = bounds(runtime.root());
        var calls = new AtomicInteger();
        runtime.actions().register("test.click", ctx -> { calls.incrementAndGet(); return true; });
        assertTrue(runtime.input().pointerDown(node, LEFT));
        node.componentIdentities().get(0).owner().close();
        runtime.input().pruneInactive();
        assertNull(runtime.input().state().focusedNode());
        assertNull(runtime.input().state().pressedNode());
        assertFalse(runtime.actions().dispatch("test.click", new UiActionContext(node, null, LEFT)));
        runtime.input().pointerDown(node, LEFT);
        runtime.input().pointerUp(node, LEFT);
        assertEquals(0, calls.get());
        runtime.releaseDocument();
    }

    @Test void retiredComponentCleanupCannotDispatchAgainstEitherTree() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER + INNER, UiNodeType.BUTTON));
        var old = bounds(runtime.root());
        var calls = new AtomicInteger();
        var callbacks = new AtomicInteger();
        runtime.actions().register("test.click", ctx -> { calls.incrementAndGet(); return true; });
        old.componentIdentities().get(1).owner().own(() -> {
            callbacks.incrementAndGet();
            assertFalse(runtime.actions().dispatch("test.click", new UiActionContext(old, null, LEFT)));
            assertFalse(runtime.actions().dispatch("test.click", null));
            assertFalse(runtime.input().pointerDown(old, LEFT));
            assertFalse(runtime.input().pointerDown(runtime.root(), LEFT));
            runtime.input().focus(runtime.root());
            assertNull(runtime.actions().capture("test.click"));
        });
        runtime.setTree(control(OUTER + OTHER, UiNodeType.ROW));
        assertEquals(1, callbacks.get());
        assertEquals(0, calls.get());
        assertNull(runtime.input().state().focusedNode());
        assertTrue(runtime.actions().dispatch("test.click", new UiActionContext(runtime.root(), null, LEFT)));
        assertEquals(1, calls.get());
        runtime.releaseDocument();
    }

    @Test void failedReconciliationResumesOriginalFocusAndCapturedAction() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);
        runtime.setTree(control(OUTER, UiNodeType.BUTTON));
        var old = bounds(runtime.root());
        var calls = new AtomicInteger();
        runtime.actions().register("test.click", ctx -> { calls.incrementAndGet(); return true; });
        assertTrue(runtime.input().pointerDown(old, LEFT));
        assertThrows(RuntimeException.class, () -> runtime.setTree(UiNodeSpec.root(
                control(OTHER, UiNodeType.ROW), control(OTHER, UiNodeType.COLUMN))));
        assertSame(old, runtime.root());
        assertSame(old, runtime.input().state().focusedNode());
        assertSame(old, runtime.input().state().pressedNode());
        assertTrue(runtime.input().pointerUp(old, LEFT));
        assertEquals(1, calls.get());
        runtime.releaseDocument();
    }

    @Test void explicitPointerCancellationDoesNotInvokeActionOrClearFocus() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER, UiNodeType.BUTTON));
        var node = bounds(runtime.root());
        var calls = new AtomicInteger();
        runtime.actions().register("test.click", ctx -> { calls.incrementAndGet(); return true; });
        assertTrue(runtime.input().pointerDown(node, LEFT));
        runtime.input().cancelPointer();
        runtime.input().cancelPointer();
        assertNull(runtime.input().state().pressedNode());
        assertSame(node, runtime.input().state().focusedNode());
        assertFalse(node.state().active());
        assertFalse(runtime.input().pointerUp(node, LEFT));
        assertEquals(0, calls.get());
        runtime.releaseDocument();
    }

    @Test void inactiveAncestorScopeRejectsDescendantFocusAndAction() {
        var runtime = new UiRuntime();
        runtime.setTree(UiNodeSpec.node(OUTER, UiNodeType.COLUMN, UiStyle.DEFAULT,
                control("child", UiNodeType.BUTTON)));
        var root = runtime.root();
        var child = root.children().get(0);
        runtime.actions().register("test.click", ctx -> true);
        runtime.input().focus(child);
        assertSame(child, runtime.input().state().focusedNode());
        root.componentIdentities().get(0).owner().close();
        runtime.input().pruneInactive();
        assertNull(runtime.input().state().focusedNode());
        assertFalse(runtime.actions().dispatch("test.click", new UiActionContext(child, null, LEFT)));
        runtime.input().focus(child);
        assertNull(runtime.input().state().focusedNode());
        runtime.releaseDocument();
    }

    @Test void explicitCancellationReleasesScrollbarCapture() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER, UiNodeType.SCROLL));
        var node = runtime.root();
        // The native scrollbar path owns the initiating button and capture in UiInputState.
        runtime.input().state().beginScrollbarPress(node);
        node.state().setScrollbarDragging(true);
        node.state().setScrollbarDragGrab(8f);
        runtime.input().cancelPointer();
        assertNull(runtime.input().state().scrollOwner());
        assertFalse(runtime.input().state().scrollbarPressed());
        assertFalse(node.state().scrollbarDragging());
        runtime.releaseDocument();
    }

    @Test void noninteractiveReplacementCannotRestoreFocus() {
        var runtime = new UiRuntime();
        runtime.setTree(control(OUTER, UiNodeType.ROW));
        runtime.input().focus(runtime.root());
        runtime.setTree(new UiNodeSpec(OUTER, UiNodeType.COLUMN, UiProps.of("interactive", false),
                UiStyle.DEFAULT, "", Map.of(), Map.of(), List.of()));
        assertNull(runtime.input().state().focusedNode());
        runtime.releaseDocument();
    }

}
