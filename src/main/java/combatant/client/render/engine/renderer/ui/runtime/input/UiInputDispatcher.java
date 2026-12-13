/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiPerfCounters;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderTransform;

/**
 * Routes pointer, scroll and keyboard input through the retained UI tree.
 * Pointer coordinates are converted from render space to logical UI space before hit testing.
 */
// TODO: Implement unified keyboard, character, pointer move, drag, capture and cancellation handling through the retained tree. Route overlay and nested control events before the background, track the initiating button, and release capture/focus on hide, disable or unmount.
public final class UiInputDispatcher {
    private final UiHitTester hitTester = new UiHitTester();
    private final UiFocusManager focusManager = new UiFocusManager();
    private final UiCursorManager cursorManager = new UiCursorManager();
    private final UiInputState state = new UiInputState();
    private final UiActionRegistry actions;
    private final UiPerfCounters counters;
    private UiRenderTransform coordinateTransform = UiRenderTransform.IDENTITY;

    public UiInputDispatcher(UiActionRegistry actions) {
        this(actions, null);
    }

    public UiInputDispatcher(UiActionRegistry actions, UiPerfCounters counters) {
        this.actions = actions != null ? actions : new UiActionRegistry();
        this.counters = counters;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    public UiInputState state() {
        return state;
    }

    /** Programmatic focus for popup dismissal and keyboard-driven controls. */
    public void focus(UiNode node) {
        if (node != null && node.state().disabled()) node = null;
        focusManager.focus(node);
        state.setFocusedNode(node);
        if (node != null) node.state().setFocusVisible(true);
    }

    /** Maps render-space pointer coordinates back into the retained tree's logical units. */
    public void setCoordinateTransform(UiRenderTransform transform) {
        coordinateTransform = transform != null ? transform : UiRenderTransform.IDENTITY;
    }

    private float logicalX(float renderX) {
        return coordinateTransform.logicalX(renderX);
    }

    private float logicalY(float renderY) {
        return coordinateTransform.logicalY(renderY);
    }

    /** Interprets {@code x} and {@code y} in render-space coordinates before hit testing. */
    public UiHitResult updateHover(UiNode root, float x, float y) {
        return updateHoverLogical(root, logicalX(x), logicalY(y));
    }

    private UiHitResult updateHoverLogical(UiNode root, float x, float y) {
        if (state.focusedNode() != null && state.focusedNode().state().disabled()) focus(null);
        updateScrollbarDrag(x, y);
        updateScrollbarHover(root, x, y);

        long start = System.nanoTime();
        UiHitResult cursorHit = hitTester.cursorHitTest(root, x, y);
        boolean overDisabled = cursorHit.node() != null && cursorHit.node().state().disabled();
        // Do not hover/focus the underlying scroll container when the actual
        // topmost surface is a disabled control.
        UiHitResult hit = overDisabled ? UiHitResult.MISS : hitTester.hitTest(root, x, y);
        if (counters != null) {
            counters.setHitTestNanos(System.nanoTime() - start);
        }
        if (state.hoveredNode() != hit.node()) {
            if (state.hoveredNode() != null) state.hoveredNode().state().setHovered(false);
            state.setHoveredNode(hit.node());
            if (hit.node() != null) hit.node().state().setHovered(true);
        }
        // Cursor hit-testing includes disabled nodes without granting them click,
        // focus or hovered-state behavior. This also prevents an underlying
        // interactive container from supplying its HAND cursor on a disabled row.
        if (overDisabled) {
            cursorManager.apply("not-allowed");
        } else if (cursorHit.node() != null) {
            cursorManager.apply(cursorHit.node().style().cursor());
        }
        return hit;
    }

    public boolean pointerDown(UiNode root, UiPointerEvent event) {
        UiPointerEvent logicalEvent = new UiPointerEvent(logicalX(event.x()), logicalY(event.y()), event.button());
        UiNode scrollbar = UiScrollSupport.scrollbarAt(root, logicalEvent.x(), logicalEvent.y());
        if (scrollbar != null && logicalEvent.button() == 0) {
            UiScrollbarMetrics metrics = UiScrollbarMetrics.resolve(scrollbar);
            if (metrics != null) {
                long now = System.nanoTime();
                scrollbar.state().markScrollInteraction(now);
                state.setScrollOwner(scrollbar);
                if (metrics.containsThumb(logicalEvent.x(), logicalEvent.y())) {
                    scrollbar.state().setScrollbarDragging(true);
                    scrollbar.state().setScrollbarDragGrab(logicalEvent.y() - metrics.thumbY());
                } else {
                    float thumbY = logicalEvent.y() - metrics.thumbHeight() * 0.5f;
                    float target = metrics.scrollForThumbY(thumbY);
                    scrollbar.state().setTargetScroll(scrollbar.state().targetScrollX(), target);
                }
                return true;
            }
        }

        UiHitResult hit = updateHoverLogical(root, logicalEvent.x(), logicalEvent.y());
        // Disabled controls consume the pointer without forwarding it to a
        // clickable ancestor or an element beneath them.
        UiHitResult cursorHit = hitTester.cursorHitTest(root, logicalEvent.x(), logicalEvent.y());
        if (cursorHit.node() != null && cursorHit.node().state().disabled()) {
            UiNode previous = state.pressedNode();
            if (previous != null) {
                previous.state().setActive(false);
                previous.state().endRipple(System.nanoTime());
            }
            state.setPressedNode(null);
            state.setPressedButton(-1);
            return true;
        }
        UiNode previous = state.pressedNode();
        if (previous != null && previous != hit.node()) {
            previous.state().setActive(false);
            previous.state().endRipple(System.nanoTime());
        }
        state.setPressedNode(hit.node());
        state.setPressedButton(hit.node() != null ? logicalEvent.button() : -1);
        if (hit.node() != null) {
            hit.node().state().setActive(true);
            if (logicalEvent.button() == 0 && hit.node().props().bool("materialRipple", false)) {
                // Pointer positions are already normalized by CombatantInput.
                hit.node().state().beginRipple(
                        logicalEvent.x() - hit.node().bounds().x(),
                        logicalEvent.y() - hit.node().bounds().y(), System.nanoTime());
            }
            focus(hit.node());
            // Pointer focus must not present the keyboard-only Spectrum focus ring.
            hit.node().state().setFocusVisible(false);
        }
        return hit.hit();
    }

    public boolean pointerUp(UiNode root, UiPointerEvent event) {
        UiPointerEvent logicalEvent = new UiPointerEvent(logicalX(event.x()), logicalY(event.y()), event.button());
        UiNode scrollOwner = state.scrollOwner();
        if (scrollOwner != null && scrollOwner.state().scrollbarDragging() && logicalEvent.button() == 0) {
            scrollOwner.state().setScrollbarDragging(false);
            scrollOwner.state().markScrollInteraction(System.nanoTime());
            state.setScrollOwner(null);
            updateScrollbarHover(root, logicalEvent.x(), logicalEvent.y());
            return true;
        }

        UiHitResult hit = updateHoverLogical(root, logicalEvent.x(), logicalEvent.y());
        UiNode pressed = state.pressedNode();
        if (pressed != null && state.pressedButton() != -1 && state.pressedButton() != logicalEvent.button()) {
            return false;
        }
        UiHitResult cursorHit = hitTester.cursorHitTest(root, logicalEvent.x(), logicalEvent.y());
        if (cursorHit.node() != null && cursorHit.node().state().disabled()) {
            if (pressed != null) {
                pressed.state().setActive(false);
                pressed.state().endRipple(System.nanoTime());
            }
            state.setPressedNode(null);
            state.setPressedButton(-1);
            return true;
        }
        if (pressed != null) {
            pressed.state().setActive(false);
            if (logicalEvent.button() == 0) pressed.state().endRipple(System.nanoTime());
        }
        state.setPressedNode(null);
        state.setPressedButton(-1);
        if (pressed != null && pressed == hit.node()) {
            String eventName = switch (logicalEvent.button()) {
                case 1 -> "secondaryClick";
                case 2 -> "auxiliaryClick";
                default -> "click";
            };
            String action = pressed.events().get(eventName);
            if (action != null && !action.isBlank()) {
                return actions.dispatch(action, new UiActionContext(pressed, null, logicalEvent));
            }
            return true;
        }
        return false;
    }

    public boolean scroll(UiNode root, UiScrollEvent event) {
        float x = logicalX(event.x());
        float y = logicalY(event.y());
        UiHitResult hit = updateHoverLogical(root, x, y);
        UiHitResult cursorHit = hitTester.cursorHitTest(root, x, y);
        // Disabled children are passive for clicks, not for their parent's
        // scrolling. Keep wheel scrolling functional when hovering them.
        UiNode node = cursorHit.node() != null && cursorHit.node().state().disabled()
                ? cursorHit.node() : hit.node();
        while (node != null && node.type() != UiNodeType.SCROLL) node = node.parent();
        if (node == null) return false;

        float step = Math.max(0.0f, node.props().number("wheelStep", 1.0f));
        float nextX = node.state().targetScrollX() + (float) event.amountX() * step;
        float nextY = node.state().targetScrollY() + (float) event.amountY() * step;
        float maxX = Math.max(0.0f, node.state().contentWidth() - node.bounds().width());
        float maxY = Math.max(0.0f, node.state().contentHeight() - node.bounds().height());
        node.state().setTargetScroll(clamp(nextX, 0.0f, maxX), clamp(nextY, 0.0f, maxY));
        node.state().markScrollInteraction(System.nanoTime());
        state.setScrollOwner(node);
        return true;
    }

    private void updateScrollbarHover(UiNode root, float x, float y) {
        UiNode next = UiScrollSupport.scrollbarAt(root, x, y);
        UiNode previous = state.scrollbarHoverNode();
        if (previous != next) {
            if (previous != null) previous.state().setScrollbarHovered(false);
            if (next != null) {
                next.state().setScrollbarHovered(true);
                next.state().markScrollInteraction(System.nanoTime());
            }
            state.setScrollbarHoverNode(next);
        }
    }

    private void updateScrollbarDrag(float x, float y) {
        UiNode owner = state.scrollOwner();
        if (owner == null || !owner.state().scrollbarDragging()) return;
        UiScrollbarMetrics metrics = UiScrollbarMetrics.resolve(owner);
        if (metrics == null) return;
        float thumbY = y - owner.state().scrollbarDragGrab();
        float target = metrics.scrollForThumbY(thumbY);
        owner.state().setTargetScroll(owner.state().targetScrollX(), target);
        owner.state().markScrollInteraction(System.nanoTime());
    }

    /** Clears references and transient flags for any tracked nodes no longer mounted under {@code root}. */
    public void reconcileMountedTree(UiNode root) {
        UiNode hovered = state.hoveredNode();
        if (hovered != null && !isMounted(root, hovered)) {
            hovered.state().setHovered(false);
            state.setHoveredNode(null);
        }
        UiNode pressed = state.pressedNode();
        if (pressed != null && !isMounted(root, pressed)) {
            pressed.state().setActive(false);
            pressed.state().endRipple(System.nanoTime());
            state.setPressedNode(null);
            state.setPressedButton(-1);
        }
        UiNode focused = state.focusedNode() != null ? state.focusedNode() : focusManager.focused();
        if (focused != null && !isMounted(root, focused)) {
            focusManager.focus(null);
            focused.state().setFocused(false);
            focused.state().setFocusVisible(false);
            state.setFocusedNode(null);
        }
        UiNode scrollOwner = state.scrollOwner();
        if (scrollOwner != null && !isMounted(root, scrollOwner)) {
            scrollOwner.state().setScrollbarDragging(false);
            state.setScrollOwner(null);
        }
        UiNode scrollbarHover = state.scrollbarHoverNode();
        if (scrollbarHover != null && !isMounted(root, scrollbarHover)) {
            scrollbarHover.state().setScrollbarHovered(false);
            state.setScrollbarHoverNode(null);
        }
    }

    private static boolean isMounted(UiNode root, UiNode node) {
        if (root == null || node == null) return false;
        UiNode current = node;
        while (current != root) {
            UiNode parent = current.parent();
            if (parent == null || !containsIdentity(parent.children(), current)) {
                return false;
            }
            current = parent;
        }
        return true;
    }

    private static boolean containsIdentity(java.util.List<UiNode> children, UiNode target) {
        for (int i = 0, size = children.size(); i < size; i++) {
            if (children.get(i) == target) return true;
        }
        return false;
    }
}
