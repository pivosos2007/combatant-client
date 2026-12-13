/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiInputOwnershipTest {
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);
    private static final UiPointerEvent RIGHT = new UiPointerEvent(10, 10, 1);
    private static final UiBounds AREA = new UiBounds(0, 0, 100, 100);

    private static UiNodeSpec root(UiNodeSpec... children) {
        return UiNodeSpec.panel("root", null, children);
    }

    private static UiNodeSpec button(String key, String action) {
        return new UiNodeSpec(key, UiNodeType.BUTTON, UiProps.of("materialRipple", true), null, "",
                Map.of("click", action, "secondaryClick", "secondary"), Map.of(), List.of());
    }

    private static UiNodeSpec scrollSpec() {
        return new UiNodeSpec("scroll", UiNodeType.SCROLL, UiProps.of("scrollbar", true), null, "", List.of());
    }

    private static void setBounds(UiNode node) {
        node.setBounds(AREA);
        for (UiNode child : node.children()) setBounds(child);
    }

    @Test
    void removedTargetsRetireOnlyAfterCommitAndCannotDispatchSharedAction() {
        var registry = new UiActionRegistry();
        var input = new UiInputDispatcher(registry);
        var reconciler = new UiReconciler();
        var initial = root(UiNodeSpec.panel("branch", null, button("old", "shared")), button("survivor", "shared"));
        var current = reconciler.reconcile(null, initial);
        var branch = current.children().getFirst();
        var old = branch.children().getFirst();
        var survivor = current.children().getLast();
        setBounds(current);
        survivor.setBounds(new UiBounds(50, 0, 50, 100));
        input.commitTree(current);
        AtomicInteger clicks = new AtomicInteger();
        registry.register("shared", action -> { clicks.incrementAndGet(); return true; });
        assertTrue(input.pointerDown(current, LEFT));
        assertSame(old, input.state().pressedNode());
        assertSame(old, input.state().focusedNode());
        assertTrue(old.state().active());
        var replacement = root(button("survivor", "shared"));
        try (var transaction = reconciler.begin(current, replacement)) {
            assertSame(current, transaction.root());
        }
        assertSame(branch, current.children().getFirst());
        assertSame(current, branch.parent());
        assertSame(old, input.state().pressedNode());
        assertTrue(old.state().active());
        assertTrue(old.state().focused());
        assertEquals(0, old.state().rippleReleaseNanos());

        try (var transaction = reconciler.begin(current, replacement)) {
            transaction.commit();
        }
        input.commitTree(current);
        assertNull(branch.parent());
        assertSame(branch, old.parent());
        assertSame(survivor, current.children().getFirst());
        assertNull(input.state().pressedNode());
        assertNull(input.state().focusedNode());
        assertNull(input.state().hoveredNode());
        assertFalse(old.state().active());
        assertFalse(old.state().focused());
        assertFalse(old.state().hovered());
        assertTrue(old.state().rippleReleaseNanos() > 0);
        assertFalse(registry.dispatch("shared", new UiActionContext(old, null, LEFT)));
        assertTrue(registry.contains("shared"));
        assertFalse(input.pointerUp(current, LEFT));
        var onSurvivor = new UiPointerEvent(60, 10, 0);
        assertTrue(input.pointerDown(current, onSurvivor));
        assertTrue(input.pointerUp(current, onSurvivor));
        assertEquals(1, clicks.get());
    }

    @Test
    void wrongButtonAndNewBindingCannotCompletePreviousGesture() {
        var runtime = new UiRuntime();
        runtime.setTree(root(button("control", "first")));
        var current = runtime.root();
        var node = current.children().getFirst();
        setBounds(current);
        AtomicInteger first = new AtomicInteger(), second = new AtomicInteger(), secondary = new AtomicInteger();
        runtime.actions().register("first", action -> { first.incrementAndGet(); return true; });
        runtime.actions().register("second", action -> { second.incrementAndGet(); return true; });
        runtime.actions().register("secondary", action -> { secondary.incrementAndGet(); return true; });
        var input = runtime.input();
        assertTrue(input.pointerDown(current, LEFT));
        assertFalse(input.pointerDown(current, RIGHT));
        assertFalse(input.pointerUp(current, RIGHT));
        assertSame(node, input.state().pressedNode());
        assertTrue(input.pointerUp(current, LEFT));
        assertFalse(input.pointerUp(current, LEFT));
        assertEquals(1, first.get());
        assertEquals(0, secondary.get());

        assertTrue(input.pointerDown(current, LEFT));
        runtime.setTree(root(button("control", "second")));
        assertSame(node, runtime.root().children().getFirst());
        assertNull(input.state().pressedNode());
        assertSame(node, input.state().focusedNode());
        assertFalse(input.pointerUp(current, LEFT));
        assertEquals(0, second.get());
        assertTrue(input.pointerDown(current, RIGHT));
        assertTrue(input.pointerUp(current, RIGHT));
        assertEquals(1, secondary.get());
        assertTrue(input.pointerDown(current, LEFT));
        assertTrue(input.pointerUp(current, LEFT));
        assertEquals(1, second.get());
    }

    @Test
    void disabledAncestorAndHiddenAncestorReleasePointerAndScrollbarOwnership() {
        var runtime = new UiRuntime();
        runtime.setTree(root(UiNodeSpec.panel("branch", null, scrollSpec(), button("control", "shared"))));
        var current = runtime.root();
        var branch = current.children().getFirst();
        var scroll = branch.children().getFirst();
        var control = branch.children().getLast();
        setBounds(current);
        control.setBounds(new UiBounds(0, 0, 40, 100));
        scroll.state().setContentSize(100, 400);
        var input = runtime.input();
        runtime.actions().register("shared", action -> true);
        assertTrue(input.pointerDown(current, LEFT));
        assertSame(control, input.state().focusedNode());
        runtime.patchPropsByKey(Map.of("branch", Map.of("disabled", true)));
        assertNull(input.state().pressedNode());
        assertNull(input.state().focusedNode());
        assertNull(input.state().hoveredNode());
        assertFalse(runtime.actions().dispatch("shared", new UiActionContext(control, null, LEFT)));
        assertNull(UiScrollSupport.scrollbarAt(current, 98, 10));
        runtime.patchPropsByKey(Map.of("branch", Map.of("disabled", false)));
        var thumb = new UiPointerEvent(98, 10, 0);
        input.updateHover(current, 98, 10);
        assertSame(scroll, input.state().scrollbarHoverNode());
        assertTrue(input.pointerDown(current, thumb));
        assertSame(scroll, input.state().scrollOwner());
        assertTrue(scroll.state().scrollbarDragging());
        assertFalse(input.pointerUp(current, new UiPointerEvent(98, 10, 1)));
        assertTrue(scroll.state().scrollbarDragging());
        branch.state().setVisible(false);
        input.pruneInactive();
        assertNull(input.state().scrollOwner());
        assertNull(input.state().scrollbarHoverNode());
        assertFalse(scroll.state().scrollbarDragging());
        assertFalse(scroll.state().scrollbarHovered());
        assertEquals(0f, scroll.state().scrollbarDragGrab());
        assertFalse(input.pointerUp(current, thumb));
    }

    @Test
    void keyedReorderKeepsCompatibleGestureAndTrackPressReleasesOnMatchingButton() {
        var runtime = new UiRuntime();
        var a = button("a", "action:argument");
        var b = button("b", "other");
        runtime.setTree(root(a, b));
        var current = runtime.root();
        var first = current.children().getFirst();
        var second = current.children().getLast();
        setBounds(current);
        second.setBounds(new UiBounds(50, 0, 50, 100));
        AtomicInteger exact = new AtomicInteger(), fallback = new AtomicInteger();
        runtime.actions().register("action", action -> { fallback.incrementAndGet(); return true; });
        runtime.actions().register("action:argument", action -> { exact.incrementAndGet(); return true; });
        var input = runtime.input();
        assertTrue(input.pointerDown(current, LEFT));
        runtime.setTree(root(b, a));
        assertSame(first, current.children().getLast());
        assertSame(first, input.state().pressedNode());
        assertSame(first, input.state().focusedNode());
        assertTrue(input.pointerUp(current, LEFT));
        assertEquals(1, exact.get());
        assertEquals(0, fallback.get());
        assertTrue(input.pointerDown(current, LEFT));
        runtime.patchPropsByKey(Map.of("a", Map.of("pointerEvents", "none")));
        assertNull(input.state().pressedNode());
        assertNull(input.state().hoveredNode());
        assertFalse(input.pointerUp(current, LEFT));
        assertEquals(1, exact.get());

        runtime.setTree(root(scrollSpec()));
        var scroll = current.children().getFirst();
        setBounds(current);
        scroll.state().setContentSize(100, 400);
        var track = new UiPointerEvent(98, 80, 0);
        assertTrue(input.pointerDown(current, track));
        assertSame(scroll, input.state().scrollOwner());
        assertFalse(scroll.state().scrollbarDragging());
        assertTrue(input.pointerUp(current, track));
        assertNull(input.state().scrollOwner());
    }

    @Test
    void failedOwnerApplyPreservesGestureAndRetiredRuntimeRejectsForeignTargets() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);
        runtime.setTree(root(button("control", "click")));
        var current = runtime.root();
        var node = current.children().getFirst();
        setBounds(current);
        AtomicInteger clicks = new AtomicInteger();
        runtime.actions().register("click", action -> { clicks.incrementAndGet(); return true; });
        assertTrue(runtime.input().pointerDown(current, LEFT));
        Map<String, Object> faultyStates = new java.util.AbstractMap<>() {
            @Override public Object get(Object key) { throw new IllegalStateException("late node failure"); }
            @Override public java.util.Set<Entry<String, Object>> entrySet() { return java.util.Set.of(); }
        };
        var failure = new UiNodeSpec("failure", UiNodeType.PANEL, UiProps.of("stateValues", faultyStates), null, "", List.of());
        assertThrows(IllegalStateException.class, () -> runtime.setTree(root(button("control", "other"), failure)));
        assertSame(node, runtime.input().state().pressedNode());
        assertTrue(runtime.input().pointerUp(current, LEFT));
        assertEquals(1, clicks.get());
        var foreign = UiNode.fromSpec(button("control", "click"));
        setBounds(foreign);
        assertFalse(runtime.actions().dispatch("click", new UiActionContext(foreign, null, LEFT)));
        assertFalse(runtime.input().pointerDown(foreign, LEFT));
        runtime.input().focus(foreign);
        assertNull(runtime.input().state().focusedNode());
        assertTrue(runtime.input().pointerDown(current, LEFT));
        runtime.releaseInput();
        runtime.releaseInput();
        assertNull(runtime.input().state().pressedNode());
        assertNull(runtime.input().state().focusedNode());
        assertFalse(runtime.actions().contains("click"));
        assertFalse(runtime.input().pointerUp(current, LEFT));
        runtime.actions().register("click", action -> { clicks.incrementAndGet(); return true; });
        assertFalse(runtime.actions().dispatch("click", new UiActionContext(node, null, LEFT)));
        assertFalse(runtime.actions().dispatch("click", null));
        assertEquals(1, clicks.get());
    }
}
