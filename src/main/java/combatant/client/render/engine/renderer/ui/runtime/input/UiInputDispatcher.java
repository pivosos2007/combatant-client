/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiPerfCounters;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderTransform;

import java.util.Objects;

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
    private UiNode committedRoot;
    private boolean treeBound;
    private boolean updatingTree;
    private UiComponentIdentity focusedComponent;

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

    /** Suspends input and action dispatch while the retained tree is provisional. */
    public void beginTreeUpdate() {
        if (updatingTree) throw new IllegalStateException("UI input tree update already active");
        updatingTree = true;
        actions.setDispatchSuspended(true);
    }

    /** Ends the suspension after publication or rollback, without cancelling surviving gestures. */
    public void endTreeUpdate() {
        updatingTree = false;
        actions.setDispatchSuspended(false);
    }

    /** Owner-thread publication boundary. Rejected reconciliation must not call this method. */
    public void commitTree(UiNode root) {
        UiNode focused = state.focusedNode();
        UiNode restore = null;
        boolean keyboardVisible = focused != null && focused.state().focusVisible();
        // Only a focused semantic root may transfer focus. A surviving outer wrapper
        // must not redirect focus to a newly mounted inner control.
        if (root != null && focused != null && !focused.isInputEligible(root)
                && focusedComponent != null && focusedComponent.acceptsInput()) {
            restore = findFocusedComponent(root, focusedComponent);
            if (restore == focused || (restore != null && !pointerEligible(restore, root))) restore = null;
        }
        committedRoot = root;
        treeBound = true;
        actions.bindRoot(root);
        pruneInactive(root);
        if (restore != null) applyFocus(restore, keyboardVisible);
    }

    private static UiComponentIdentity innermostComponent(UiNode node) {
        if (node == null) return null;
        var identities = node.componentIdentities();
        return identities.isEmpty() ? null : identities.get(identities.size() - 1);
    }

    private static UiNode findFocusedComponent(UiNode node, UiComponentIdentity target) {
        if (innermostComponent(node) == target) return node;
        var children = node.children();
        for (int i = 0; i < children.size(); i++) {
            UiNode found = findFocusedComponent(children.get(i), target);
            if (found != null) return found;
        }
        return null;
    }

    /** Releases transient input references invalidated by live state changes. */
    public void pruneInactive() {
        if (treeBound && !updatingTree) pruneInactive(committedRoot);
    }

    private boolean acceptsRoot(UiNode root) {
        return !updatingTree && (!treeBound || committedRoot == root);
    }

    private static String actionFor(UiNode node, int button) {
        if (node == null) return null;
        return node.events().get(switch (button) {
            case 1 -> "secondaryClick";
            case 2 -> "auxiliaryClick";
            default -> "click";
        });
    }

    private static boolean pointerEligible(UiNode node, UiNode root) {
        return node.isInputEligible(root) && !Boolean.FALSE.equals(node.props().get("interactive"))
                && !(node.props().get("pointerEvents") instanceof String value && "none".equalsIgnoreCase(value));
    }

    private void pruneInactive(UiNode root) {
        UiNode hovered = state.hoveredNode();
        if (hovered != null && !pointerEligible(hovered, root)) {
            hovered.state().setHovered(false);
            state.setHoveredNode(null);
        }
        UiNode pressed = state.pressedNode();
        if (pressed != null && (!pointerEligible(pressed, root) || state.pressedButton() < 0
                || !Objects.equals(state.pressedAction(), actionFor(pressed, state.pressedButton()))
                || state.pressedRegistration() != null && !actions.isCurrent(state.pressedRegistration()))) {
            state.setPressedNode(null);
        }
        UiNode focused = state.focusedNode();
        if (focused != null && !focused.isInputEligible(root)) applyFocus(null, false);
        UiNode owner = state.scrollOwner();
        if (owner != null && (!owner.isInputEligible(root)
                || state.scrollbarPressed() && !Boolean.TRUE.equals(owner.props().get("scrollbar")))) {
            state.setScrollOwner(null);
        }
        UiNode scrollbar = state.scrollbarHoverNode();
        if (scrollbar != null && (!scrollbar.isInputEligible(root)
                || !Boolean.TRUE.equals(scrollbar.props().get("scrollbar")))) {
            scrollbar.state().setScrollbarHovered(false);
            state.setScrollbarHoverNode(null);
        }
    }

    /** Programmatic focus for popup dismissal and keyboard-driven controls. */
    public void focus(UiNode node) {
        if (updatingTree) return;
        if (node != null) {
            UiNode root = committedRoot;
            if (!treeBound) {
                root = node;
                while (root.parent() != null) root = root.parent();
            }
            if (!node.isInputEligible(root)) node = null;
        }
        applyFocus(node, true);
    }

    private void applyFocus(UiNode node, boolean keyboardVisible) {
        focusManager.focus(node);
        state.setFocusedNode(node);
        focusedComponent = innermostComponent(node);
        if (node != null) node.state().setFocusVisible(keyboardVisible);
    }

    /** Cancels the pending click and releases scrollbar capture; existing scroll offsets are retained. */
    public void cancelPointer() {
        if (updatingTree) return;
        state.setPressedNode(null);
        if (state.scrollbarPressed()) state.setScrollOwner(null);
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
        if (!acceptsRoot(root)) return UiHitResult.MISS;
        pruneInactive(root);
        return updateHoverLogical(root, logicalX(x), logicalY(y));
    }

    private UiHitResult updateHoverLogical(UiNode root, float x, float y) {
        updateScrollbarDrag(x, y);
        updateScrollbarHover(root, x, y);

        long start = System.nanoTime();
        UiHitResult cursorHit = hitTester.cursorHitTest(root, x, y);
        boolean overDisabled = cursorHit.node() != null && !cursorHit.node().isInputEligible(root);
        // Do not hover/focus the underlying scroll container when the actual
        // topmost surface is a disabled control.
        UiHitResult hit = overDisabled ? UiHitResult.MISS : hitTester.hitTest(root, x, y);
        if (hit.node() != null && !pointerEligible(hit.node(), root)) hit = UiHitResult.MISS;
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
        if (!acceptsRoot(root)) return false;
        pruneInactive(root);
        if (state.pressedNode() != null || state.scrollbarPressed()) return false;
        UiPointerEvent logicalEvent = new UiPointerEvent(logicalX(event.x()), logicalY(event.y()), event.button());
        UiNode scrollbar = UiScrollSupport.scrollbarAt(root, logicalEvent.x(), logicalEvent.y());
        if (scrollbar != null && scrollbar.isInputEligible(root) && logicalEvent.button() == 0) {
            UiScrollbarMetrics metrics = UiScrollbarMetrics.resolve(scrollbar);
            if (metrics != null) {
                long now = System.nanoTime();
                scrollbar.state().markScrollInteraction(now);
                state.beginScrollbarPress(scrollbar);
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
        if (cursorHit.node() != null && !cursorHit.node().isInputEligible(root)) {
            return true;
        }
        if (hit.node() != null) {
            String action = actionFor(hit.node(), logicalEvent.button());
            state.beginPress(hit.node(), logicalEvent.button(), action, actions.capture(action));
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
        if (!acceptsRoot(root)) return false;
        pruneInactive(root);
        if (state.scrollbarPressed() && event.button() != 0) return false;
        if (state.pressedNode() != null && state.pressedButton() != event.button()) return false;
        UiPointerEvent logicalEvent = new UiPointerEvent(logicalX(event.x()), logicalY(event.y()), event.button());
        UiNode scrollOwner = state.scrollOwner();
        if (scrollOwner != null && state.scrollbarPressed()) {
            scrollOwner.state().setScrollbarDragging(false);
            scrollOwner.state().markScrollInteraction(System.nanoTime());
            state.setScrollOwner(null);
            updateScrollbarHover(root, logicalEvent.x(), logicalEvent.y());
            return true;
        }

        UiHitResult hit = updateHoverLogical(root, logicalEvent.x(), logicalEvent.y());
        UiHitResult cursorHit = hitTester.cursorHitTest(root, logicalEvent.x(), logicalEvent.y());
        if (cursorHit.node() != null && !cursorHit.node().isInputEligible(root)) {
            state.setPressedNode(null);
            return true;
        }
        UiNode pressed = state.pressedNode();
        String action = state.pressedAction();
        var registration = state.pressedRegistration();
        state.setPressedNode(null);
        if (pressed != null && pressed == hit.node()) {
            if (action != null && !action.isBlank()) {
                return actions.dispatchCaptured(registration, new UiActionContext(pressed, null, logicalEvent));
            }
            return true;
        }
        return false;
    }

    public boolean scroll(UiNode root, UiScrollEvent event) {
        if (!acceptsRoot(root)) return false;
        pruneInactive(root);
        if (state.scrollbarPressed()) return true;
        float x = logicalX(event.x());
        float y = logicalY(event.y());
        UiHitResult hit = updateHoverLogical(root, x, y);
        UiHitResult cursorHit = hitTester.cursorHitTest(root, x, y);
        // Disabled children are passive for clicks, not for their parent's
        // scrolling. Keep wheel scrolling functional when hovering them.
        UiNode node = cursorHit.node() != null && cursorHit.node().state().disabled()
                ? cursorHit.node() : hit.node();
        while (node != null && (node.type() != UiNodeType.SCROLL || !node.isInputEligible(root))) {
            node = node.parent();
        }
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
        if (next != null && !next.isInputEligible(root)) next = null;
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
        if (metrics == null) {
            state.setScrollOwner(null);
            return;
        }
        float thumbY = y - owner.state().scrollbarDragGrab();
        float target = metrics.scrollForThumbY(thumbY);
        owner.state().setTargetScroll(owner.state().targetScrollX(), target);
        owner.state().markScrollInteraction(System.nanoTime());
    }
}
