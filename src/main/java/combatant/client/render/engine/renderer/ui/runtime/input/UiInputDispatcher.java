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
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiPerfCounters;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderTransform;
import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Routes pointer, scroll and keyboard input through the retained UI tree.
 * Pointer coordinates are converted from render space to logical UI space before hit testing.
 */
// TODO: Add overlay-aware focus traversal and transient IME composition presentation.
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
    private long focusEpoch, controlOwnershipEpoch;
    private UiRuntimeInputHost inputHost;

    /** Owner-local lease for a focused mounted action, shared by key repeats and text input. */
    record FocusedTarget(UiNode origin, String action, UiActionRegistry.CapturedAction capture,
                         UiControlLifecycle route, long focusEpoch) { }

    /** One explicit host per document. The screen owner supplies its exclusive active predicate. */
    public UiRuntimeInputHost attachCombatantInput(OwnerScope owner, BooleanSupplier activeScreen) {
        Objects.requireNonNull(owner).requireOpen();
        if (inputHost != null) throw new IllegalStateException("UI input host already attached");
        var host = new UiRuntimeInputHost(this, owner, activeScreen);
        inputHost = host;
        controlOwnershipEpoch++;
        return host;
    }

    /** Terminal document teardown, not a temporary empty tree publication. */
    public void releaseCombatantInput() {
        if (inputHost != null) inputHost.close();
    }

    void detachInputHost(UiRuntimeInputHost host) {
        if (inputHost == host) {
            inputHost = null;
            controlOwnershipEpoch++;
        }
    }

    /** Owner-only lifetime stamps for native input admitted to asynchronous script callbacks. */
    public long controlOwnershipEpoch() { return controlOwnershipEpoch; }
    public long controlFocusEpoch() { return focusEpoch; }

    /** Also used at semantic delivery, which can run before the next render-side pump. */
    public boolean controlInputActive() {
        return inputHost == null || inputHost.allowsControl();
    }

    public boolean controlTextInputActive(UiNode origin) {
        return inputHost == null || inputHost.ownsTextTarget(origin);
    }

    /** Screen/window/foreign text ownership loss revokes every pending gesture. */
    void cancelHostInput() {
        controlOwnershipEpoch++;
        if (controls != null) {
            for (int i = 0; i < controls.size(); i++) cancelControl(controls.get(i));
        }
        state.setPressedNode(null);
        if (state.scrollbarPressed()) state.setScrollOwner(null);
        applyFocus(null, false);
    }
    // Created only after the first opted-in control receives input. A session remembers the
    // original registration, including after release while a worker receipt is pending.
    private ArrayList<ControlSession> controls;
    private ControlSession drag;
    private boolean pumpingControls, dispatchingControl;

    private static final class ControlSession {
        final UiNode origin;
        final String action;
        final UiActionRegistry.CapturedAction capture;
        final UiControlLifecycle route;
        final int button;
        boolean pointer, cancelled;
        float lastX, lastY;
        UiBounds lastBounds;

        ControlSession(UiNode origin, String action, UiActionRegistry.CapturedAction capture,
                       UiControlLifecycle route, int button, boolean pointer) {
            this.origin = origin;
            this.action = action;
            this.capture = capture;
            this.route = route;
            this.button = button;
            this.pointer = pointer;
        }
    }

    public UiInputDispatcher(UiActionRegistry actions) {
        this(actions, null);
    }

    public UiInputDispatcher(UiActionRegistry actions, UiPerfCounters counters) {
        this.actions = actions != null ? actions : new UiActionRegistry();
        this.counters = counters;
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
        if (root == null && controls != null && !pumpingControls && !dispatchingControl) controls.clear();
        if (restore != null) applyFocus(restore, keyboardVisible);
        if (root == null) {
            controlOwnershipEpoch++;
            if (inputHost != null) inputHost.documentReleased();
        }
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

    /** Owner-published input root, independent of temporary dispatch/pump reentrancy guards. */
    public boolean hasCommittedRoot(UiNode root) {
        return treeBound && !updatingTree && root != null && committedRoot == root;
    }

    private boolean acceptsRoot(UiNode root) {
        return !updatingTree && !pumpingControls && !dispatchingControl && (!treeBound || committedRoot == root);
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
                || state.pressedRegistration() != null && !actions.isCurrent(state.pressedRegistration(), pressed))) {
            if (drag != null) cancelControl(drag);
            state.setPressedNode(null);
        }
        if (drag != null && (state.pressedNode() != drag.origin || state.pressedButton() != drag.button)) {
            cancelControl(drag);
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
        pruneControls(root);
    }

    private boolean currentControl(ControlSession session, UiNode root) {
        return !session.cancelled && root != null && state.focusedNode() == session.origin
                && pointerEligible(session.origin, root)
                && Objects.equals(session.action, actionFor(session.origin, session.button))
                && actions.isCurrent(session.capture, session.origin);
    }

    private void pruneControls(UiNode root) {
        if (controls == null) return;
        for (int i = 0; i < controls.size(); i++) {
            ControlSession session = controls.get(i);
            if (!session.cancelled && !currentControl(session, root)) cancelControl(session);
        }
    }

    private void cancelControl(ControlSession session) {
        if (session.cancelled) return;
        session.cancelled = true;
        if (drag == session) {
            drag = null;
            if (state.pressedNode() == session.origin) state.setPressedNode(null);
        }
        // Do not dispatch a synthetic action: eligibility/registration may already be gone.
        session.route.cancel();
    }

    private ControlSession controlSession(UiNode origin, String action,
            UiActionRegistry.CapturedAction capture, UiControlLifecycle route, int button, boolean pointer) {
        if (controls == null) controls = new ArrayList<>();
        for (int i = 0; i < controls.size(); i++) {
            ControlSession existing = controls.get(i);
            if (existing.route != route) continue;
            if (existing.cancelled) return null; // drain the old receipt before admitting another gesture
            if (existing.origin != origin || existing.button != button || !Objects.equals(existing.action, action)
                    || !actions.isCurrent(existing.capture, origin)) {
                cancelControl(existing);
                return null;
            }
            existing.pointer |= pointer;
            return existing;
        }
        var session = new ControlSession(origin, action, capture, route, button, pointer);
        controls.add(session);
        return session;
    }

    private boolean dispatchControl(ControlSession session, UiNode root, UiControlEvent event) {
        if (!currentControl(session, root)) {
            cancelControl(session);
            return false;
        }
        dispatchingControl = true;
        try {
            boolean consumed = actions.dispatchCaptured(session.capture, new UiActionContext(session.origin, null, event));
            // A synchronous receipt observer may have replaced the tree or revoked focus.
            if (!consumed || !currentControl(session, treeBound ? committedRoot : root)) {
                cancelControl(session);
                return false;
            }
            return true;
        } finally { dispatchingControl = false; }
    }

    /** Owner-turn pump. Unattached idle documents do not allocate or call a host predicate. */
    public void pumpControls() {
        if (updatingTree || pumpingControls || dispatchingControl
                || inputHost == null && (controls == null || controls.isEmpty())) return;
        pumpingControls = true;
        try {
            if (inputHost != null) inputHost.synchronize();
            if (controls == null || controls.isEmpty()) return;
            pruneInactive();
            for (int i = controls.size() - 1; i >= 0; i--) {
                ControlSession session = controls.get(i);
                if (!session.route.pump()) {
                    if (drag == session) cancelControl(session);
                    controls.remove(i);
                }
            }
        } finally { pumpingControls = false; }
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
        if (state.focusedNode() != node) focusEpoch++;
        focusManager.focus(node);
        state.setFocusedNode(node);
        focusedComponent = innermostComponent(node);
        if (node != null) node.state().setFocusVisible(keyboardVisible);
        if (controls != null) {
            for (int i = 0; i < controls.size(); i++) {
                var session = controls.get(i);
                if (session.origin != node) cancelControl(session);
            }
        }
        if (inputHost != null) inputHost.focusChanged();
    }

    /** Cancels the pending click and releases scrollbar capture; existing scroll offsets are retained. */
    public void cancelPointer() {
        if (updatingTree) return;
        if (controls != null) {
            for (int i = 0; i < controls.size(); i++) {
                var session = controls.get(i);
                if (session.pointer) cancelControl(session);
            }
        }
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
        float lx = logicalX(x), ly = logicalY(y);
        UiHitResult hit = updateHoverLogical(root, lx, ly);
        var active = drag;
        if (active != null && (active.lastX != lx || active.lastY != ly
                || !Objects.equals(active.lastBounds, active.origin.bounds()))) {
            if (!Float.isFinite(lx) || !Float.isFinite(ly)) cancelControl(active);
            else {
                active.lastX = lx;
                active.lastY = ly;
                active.lastBounds = active.origin.bounds();
                dispatchControl(active, root, new UiControlEvent.Drag(UiControlEvent.Phase.UPDATE, lx, ly, active.button));
            }
        }
        return acceptsRoot(root) ? hit : UiHitResult.MISS;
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
            state.beginPress(hit.node(), logicalEvent.button(), action, actions.capture(action, hit.node()));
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
            var capture = state.pressedRegistration();
            var route = actions.controlLifecycle(capture, hit.node());
            if (logicalEvent.button() == 0 && route != null && route.dragEnabled()) {
                var session = route.canBeginDrag()
                        ? controlSession(hit.node(), action, capture, route, logicalEvent.button(), true) : null;
                if (session == null) state.setPressedNode(null);
                else {
                    drag = session;
                    session.lastX = logicalEvent.x();
                    session.lastY = logicalEvent.y();
                    session.lastBounds = hit.node().bounds();
                    if (!Float.isFinite(session.lastX) || !Float.isFinite(session.lastY)) cancelControl(session);
                    else dispatchControl(session, root, new UiControlEvent.Drag(UiControlEvent.Phase.BEGIN,
                            session.lastX, session.lastY, session.button));
                }
            }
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

        var active = drag;
        if (active != null) {
            // Captured release is routed before hit testing/disabled-overlay filtering. Use
            // the actual release position even outside the original control. UPDATE is mandatory.
            float x = logicalEvent.x(), y = logicalEvent.y();
            if (!Float.isFinite(x) || !Float.isFinite(y)) cancelControl(active);
            else if (dispatchControl(active, root, new UiControlEvent.Drag(UiControlEvent.Phase.UPDATE, x, y, active.button))) {
                dispatchControl(active, root, new UiControlEvent.Drag(UiControlEvent.Phase.END, x, y, active.button));
            }
            if (drag == active) {
                drag = null; // normal release is not cancellation; receipt may still be pending
                state.setPressedNode(null);
            }
            if (acceptsRoot(root)) updateHoverLogical(root, x, y);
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
                var route = actions.controlLifecycle(registration, pressed);
                if (route != null) {
                    var session = controlSession(pressed, action, registration, route, logicalEvent.button(), true);
                    return session == null || dispatchControl(session, root, logicalEvent);
                }
                return actions.dispatchCaptured(registration, new UiActionContext(pressed, null, logicalEvent));
            }
            return true;
        }
        return false;
    }

    /** A native host may route an already-normalized press. Combatant input uses the captured path below. */
    public boolean keyDown(UiNode root, UiKeyboardEvent event) {
        if (event == null) return false;
        var target = captureFocusedTarget(root, false);
        return target != null && dispatchFocusedTarget(root, target, event);
    }

    FocusedTarget captureFocusedTarget(boolean text) {
        return captureFocusedTarget(committedRoot, text);
    }

    private FocusedTarget captureFocusedTarget(UiNode root, boolean text) {
        if (!acceptsRoot(root) || root == null || !controlInputActive()) return null;
        pruneInactive(root);
        if (drag != null || state.pressedNode() != null || state.scrollbarPressed()) return null;
        UiNode focused = state.focusedNode();
        if (focused == null || !pointerEligible(focused, root)) return null;
        String action = actionFor(focused, 0);
        var capture = actions.capture(action, focused);
        var route = actions.controlLifecycle(capture, focused);
        if (route == null || (text ? !route.textEnabled() : !route.keyboardEnabled())) return null;
        return new FocusedTarget(focused, action, capture, route, focusEpoch);
    }

    boolean currentFocusedTarget(FocusedTarget target) {
        return currentFocusedTarget(committedRoot, target);
    }

    private boolean currentFocusedTarget(UiNode root, FocusedTarget target) {
        return target != null && root != null && target.focusEpoch == focusEpoch
                && state.focusedNode() == target.origin && pointerEligible(target.origin, root)
                && Objects.equals(target.action, actionFor(target.origin, 0))
                && actions.isCurrent(target.capture, target.origin);
    }

    boolean dispatchFocusedTarget(FocusedTarget target, UiControlEvent event) {
        return dispatchFocusedTarget(committedRoot, target, event);
    }

    private boolean dispatchFocusedTarget(UiNode root, FocusedTarget target, UiControlEvent event) {
        if (!acceptsRoot(root) || !controlInputActive()) return false;
        pruneInactive(root);
        if (!currentFocusedTarget(root, target) || drag != null || state.pressedNode() != null
                || state.scrollbarPressed()) return false;
        if (event instanceof UiKeyboardEvent) {
            if (!target.route.keyboardEnabled()) return false;
        } else if (event instanceof UiControlEvent.Text) {
            if (!target.route.textEnabled() || !controlTextInputActive(target.origin)) return false;
        } else return false;
        target.origin.state().setFocusVisible(true);
        var session = controlSession(target.origin, target.action, target.capture, target.route, 0, false);
        return session == null || dispatchControl(session, root, event);
    }

    public boolean scroll(UiNode root, UiScrollEvent event) {
        if (!acceptsRoot(root)) return false;
        pruneInactive(root);
        if (drag != null || state.scrollbarPressed()) return true;
        float x = logicalX(event.x());
        float y = logicalY(event.y());
        UiHitResult hit = updateHoverLogical(root, x, y);
        UiHitResult cursorHit = hitTester.cursorHitTest(root, x, y);
        // Disabled children are passive for clicks, not for their parent's
        // scrolling. Keep wheel scrolling functional when hovering them.
        UiNode node = cursorHit.node() != null && cursorHit.node().state().disabled()
                ? cursorHit.node() : hit.node();
        UiNode owner = UiScrollRuntime.routeWheel(root, node, event.amountX(), event.amountY(), System.nanoTime());
        if (owner == null) return false;
        state.setScrollOwner(owner);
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
