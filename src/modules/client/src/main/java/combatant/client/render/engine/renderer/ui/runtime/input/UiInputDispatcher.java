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
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;
import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;

import java.util.ArrayList;
import java.util.ArrayDeque;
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
    private final java.util.function.BiPredicate<UiNode, UiKeyboardEvent> collectionNavigation;
    private long collectionPressEpoch;
    private boolean routingCollection;
    private UiRenderTransform coordinateTransform = UiRenderTransform.IDENTITY;
    private UiNode committedRoot;
    private boolean treeBound;
    private boolean updatingTree;
    private UiComponentIdentity focusedComponent;
    private long focusEpoch, controlOwnershipEpoch, treePublicationEpoch;
    private boolean traversingFocus, changingFocusScope;
    private FocusScope focusScope;
    private UiRuntimeInputHost inputHost;
    private UiPortalLayer portalLayer;
    private boolean dismissingPortal;

    /**
     * Owner-scoped trap over an exact committed retained subtree. Closing an ancestor
     * retires its descendants as well. A retired handle retains neither nodes nor dispatcher.
     */
    public static final class FocusScope implements AutoCloseable {
        private final Thread thread = Thread.currentThread();
        private UiInputDispatcher dispatcher;
        private OwnerScope owner;
        private UiNode anchor, restore;
        private UiComponentIdentity restoreComponent;
        private final boolean restoreVisible;
        private FocusScope parent;
        private boolean closing;

        private FocusScope(UiInputDispatcher dispatcher, OwnerScope owner, UiNode anchor,
                UiNode restore, FocusScope parent) {
            this.dispatcher = dispatcher;
            this.owner = owner;
            this.anchor = anchor;
            this.restore = restore;
            this.restoreComponent = innermostComponent(restore);
            this.restoreVisible = restore != null && restore.state().focusVisible();
            this.parent = parent;
        }

        public boolean isClosed() { return closing || dispatcher == null; }

        @Override public void close() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("Focus scope outside owner thread");
            if (isClosed()) return;
            closing = true;
            var input = dispatcher;
            // Reject in-flight leases immediately, even when restoration must wait for publication.
            input.controlOwnershipEpoch++;
            if (!input.updatingTree && !input.pumpingControls && !input.dispatchingControl
                    && !input.traversingFocus && !input.changingFocusScope) {
                input.pruneInactive(input.committedRoot);
            }
        }

        private void retire() {
            closing = true;
            dispatcher = null;
            owner = null;
            anchor = restore = null;
            restoreComponent = null;
            parent = null;
        }
    }

    /** Owner-local lease for a focused mounted action, shared by key repeats and text input. */
    record FocusedTarget(UiNode origin, String action, UiActionRegistry.CapturedAction capture,
                         UiControlLifecycle route, long focusEpoch, long ownershipEpoch, boolean keyboard) { }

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

    /** Separate script admission fence: a native editor owns all input for its exact origin. */
    public boolean controlScriptInputActive(UiNode origin) {
        return inputHost == null || !inputHost.nativeTextOwned(origin);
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
    private boolean resolvingGesturePress, releasingGesture, primaryReleasePending;

    private static final class ControlSession {
        final UiNode origin;
        final String action;
        final UiActionRegistry.CapturedAction capture;
        final UiControlLifecycle route;
        final int button;
        boolean pointer, cancelled, cancellationFailed;
        float lastX, lastY;
        UiBounds lastBounds;
        UiPointerGesture gesture;
        UiNode gestureRoot;
        long gestureFocusEpoch, gestureOwnershipEpoch;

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
        this(actions, counters, null);
    }

    /** The document supplies its native collection route; standalone dispatchers need none. */
    public UiInputDispatcher(UiActionRegistry actions, UiPerfCounters counters,
                             java.util.function.BiPredicate<UiNode, UiKeyboardEvent> collectionNavigation) {
        this.actions = actions != null ? actions : new UiActionRegistry();
        this.counters = counters;
        this.collectionNavigation = collectionNavigation;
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
        treePublicationEpoch++;
        FocusScope previousScope = focusScope;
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
        if (restore != null && committedRoot == root && previousScope == focusScope && pointerEligible(restore, root)) {
            applyFocus(restore, keyboardVisible);
        }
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

    void attachPortalLayer(UiPortalLayer layer) {
        portalLayer = layer;
    }

    void detachPortalLayer(UiPortalLayer layer) {
        if (portalLayer == layer) portalLayer = null;
    }

    boolean allowsPortalDismissal(UiNode root, UiNode surface) {
        return hasCommittedRoot(root) && scopeAllows(surface);
    }

    private boolean dismissPortal(UiNode root, UiPointerEvent outside) {
        var layer = portalLayer;
        if (layer == null) return false;
        long publication = treePublicationEpoch, ownership = controlOwnershipEpoch, focus = focusEpoch;
        dismissingPortal = true;
        try {
            boolean dismissed = outside == null ? layer.dismissEscape(root)
                    : layer.dismissOutsidePrimary(root, outside.x(), outside.y());
            return dismissed || treePublicationEpoch != publication || controlOwnershipEpoch != ownership
                    || focusEpoch != focus;
        } finally { dismissingPortal = false; }
    }

    private boolean acceptsRoot(UiNode root) {
        return !updatingTree && !pumpingControls && !dispatchingControl && !traversingFocus
                && !changingFocusScope && !resolvingGesturePress && !releasingGesture && !dismissingPortal
                && (!treeBound || committedRoot == root);
    }

    private static String actionFor(UiNode node, int button) {
        if (node == null) return null;
        return node.events().get(switch (button) {
            case 1 -> "secondaryClick";
            case 2 -> "auxiliaryClick";
            default -> "click";
        });
    }

    private boolean pointerEligible(UiNode node, UiNode root) {
        return scopeAllows(node) && node.isInputEligible(root) && !Boolean.FALSE.equals(node.props().get("interactive"))
                && !(node.props().get("pointerEvents") instanceof String value && "none".equalsIgnoreCase(value));
    }

    private static boolean inside(UiNode node, UiNode anchor) {
        for (UiNode current = node; current != null; current = current.parent()) {
            if (current == anchor) return true;
        }
        return false;
    }

    private boolean scopeAllows(UiNode node) {
        var scope = focusScope;
        if (scope == null) return true;
        if (!inside(node, scope.anchor)) return false;
        // A close request during dispatch is already a barrier, before the next owner turn.
        for (; scope != null; scope = scope.parent) {
            if (scope.isClosed() || scope.owner.isClosed()
                    || scope.parent != null && !inside(scope.anchor, scope.parent.anchor)) return false;
        }
        return true;
    }

    /**
     * Install a trap only at an idle owner turn, after the subtree is committed. A nested trap
     * must be a strict descendant. Portal placement and dismissal policy belong to the overlay
     * owner; this primitive never creates, shows or hides nodes.
     */
    public FocusScope openFocusScope(OwnerScope owner, UiNode anchor) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(anchor);
        UiNode root = committedRoot;
        if (root == null || !hasCommittedRoot(root) || !acceptsRoot(root)) {
            throw new IllegalStateException("Focus scope requires a committed idle document");
        }
        pruneInactive(root);
        long publication = treePublicationEpoch, ownership = controlOwnershipEpoch, epoch = focusEpoch;
        var parent = focusScope;
        if (!hasCommittedRoot(root) || !acceptsRoot(root)) {
            throw new IllegalStateException("Focus scope admission changed");
        }
        FocusScope scope;
        changingFocusScope = true;
        try {
            if (!owner.isActive() || !anchor.isInputEligible(root) || !scopeAllows(anchor)
                    || parent != null && anchor == parent.anchor) {
                throw new IllegalArgumentException("Invalid nested focus scope");
            }
            if (!traversalCurrent(root, publication, epoch, ownership)
                    || owner.isClosed() || focusScope != parent) {
                throw new IllegalStateException("Focus scope admission changed");
            }
            var previous = state.focusedNode();
            scope = owner.own(new FocusScope(this, owner, anchor, previous, parent));
            focusScope = scope;
            resetScopeInteraction();
            if (focusScope == scope && committedRoot == root && treePublicationEpoch == publication) {
                boolean keep = previous != null && pointerEligible(previous, root);
                if (focusScope == scope && committedRoot == root && treePublicationEpoch == publication) {
                    applyFocus(keep ? previous : null, keep && scope.restoreVisible);
                }
            }
        } finally { changingFocusScope = false; }
        pruneInactive();
        if (focusScope == scope && !scope.isClosed() && state.focusedNode() == null) traverseFocus(root, false);
        return scope;
    }

    private void resetScopeInteraction() {
        controlOwnershipEpoch++;
        state.setPressedNode(null);
        state.setScrollOwner(null);
        var hovered = state.hoveredNode();
        if (hovered != null) hovered.state().setHovered(false);
        state.setHoveredNode(null);
        var scrollbar = state.scrollbarHoverNode();
        if (scrollbar != null) scrollbar.state().setScrollbarHovered(false);
        state.setScrollbarHoverNode(null);
        if (controls != null) {
            for (int i = 0; i < controls.size(); i++) cancelControl(controls.get(i));
        }
    }

    private void pruneFocusScopes(UiNode root) {
        if (focusScope == null) return;
        if (root == null) {
            // Terminal publication must release references even if invoked by a synchronous
            // cancellation callback during another scope transition. Never restore on teardown.
            retireFocusScopes(null);
            controlOwnershipEpoch++;
            return;
        }
        if (changingFocusScope) return;
        changingFocusScope = true;
        try {
            var initial = focusScope;
            long publication = treePublicationEpoch;
            FocusScope invalid = null;
            // Find the lowest invalid ancestor, not just the current trap: an independently
            // closed owner or reparented nested subtree must never leave a descendant trap.
            for (var scope = focusScope; scope != null; scope = scope.parent) {
                boolean active = !scope.isClosed() && scope.owner.isActive();
                if (focusScope != initial || treePublicationEpoch != publication || committedRoot != root) return;
                boolean eligible = active && !scope.isClosed() && scope.anchor.isInputEligible(root);
                if (focusScope != initial || treePublicationEpoch != publication || committedRoot != root) return;
                if (!eligible || scope.isClosed()
                        || scope.parent != null && !inside(scope.anchor, scope.parent.anchor)) invalid = scope;
            }
            if (invalid == null) return;
            var restore = invalid.restore;
            var restoreComponent = invalid.restoreComponent;
            boolean visible = invalid.restoreVisible;
            var parent = invalid.parent;
            retireFocusScopes(parent);
            resetScopeInteraction();
            if (focusScope != parent || committedRoot != root || treePublicationEpoch != publication) return;
            if (restoreComponent != null) {
                // A compatible component may replace its native root while the trap is open.
                restore = findFocusedComponent(root, restoreComponent);
            }
            boolean eligible = restore != null && pointerEligible(restore, root);
            if (focusScope == parent && committedRoot == root && treePublicationEpoch == publication) {
                applyFocus(eligible ? restore : null, eligible && visible);
            }
        } finally { changingFocusScope = false; }
    }

    private void retireFocusScopes(FocusScope parent) {
        while (focusScope != parent) {
            var retired = focusScope;
            focusScope = retired.parent;
            retired.retire();
        }
    }

    private void pruneInactive(UiNode root) {
        pruneFocusScopes(root);
        if (treeBound && committedRoot != root) return;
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
        if (focused != null && (!scopeAllows(focused) || !focused.isInputEligible(root))) applyFocus(null, false);
        UiNode owner = state.scrollOwner();
        if (owner != null && (!scopeAllows(owner) || !owner.isInputEligible(root)
                || state.scrollbarPressed() && !Boolean.TRUE.equals(owner.props().get("scrollbar")))) {
            state.setScrollOwner(null);
        }
        UiNode scrollbar = state.scrollbarHoverNode();
        if (scrollbar != null && (!scopeAllows(scrollbar) || !scrollbar.isInputEligible(root)
                || !Boolean.TRUE.equals(scrollbar.props().get("scrollbar")))) {
            scrollbar.state().setScrollbarHovered(false);
            state.setScrollbarHoverNode(null);
        }
        pruneControls(root);
        if (inputHost != null) inputHost.pruneNativePointer();
    }

    private boolean currentControl(ControlSession session, UiNode root) {
        return !session.cancelled && root != null && state.focusedNode() == session.origin
                && pointerEligible(session.origin, root)
                && Objects.equals(session.action, actionFor(session.origin, session.button))
                && actions.isCurrent(session.capture, session.origin)
                && (session.gesture == null || session.gestureFocusEpoch == focusEpoch
                    && session.gestureOwnershipEpoch == controlOwnershipEpoch
                    && actions.isCurrentControl(session.capture, session.origin, session.route)
                    && !session.cancelled && session.gestureFocusEpoch == focusEpoch
                    && session.gestureOwnershipEpoch == controlOwnershipEpoch
                    && state.focusedNode() == session.origin);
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
            if (state.pressedNode() == session.origin && (session.gesture == null
                    || state.pressedRegistration() == session.capture)) state.setPressedNode(null);
        }
        session.gesture = null;
        session.gestureRoot = null;
        // Do not dispatch a synthetic action: eligibility/registration may already be gone.
        try {
            session.route.cancel();
        } catch (RuntimeException failure) {
            session.cancellationFailed = true;
            FailureBoundary.requireRecoverable(failure);
            // Revocation cannot be retried through a route whose cancellation did not finish.
            // Keep a synchronous replacement, but remove the failed registration before returning.
            actions.revokeFailedControl(session.capture, session.route);
            DebugLog.error("UI control cancellation failed: " + session.origin.runtimeId(), failure);
        }
    }

    /** Stop only the exact live gesture when its native route loses a secondary capability
     * (e.g. the direct scroll target). The primitive release fence survives cancellation. */
    void cancelGestureCapture(UiNode origin, UiActionRegistry.CapturedAction capture, UiControlLifecycle route) {
        var session = drag;
        if (session != null && session.gesture != null && session.origin == origin
                && session.capture == capture && session.route == route) cancelControl(session);
    }

    /** A successful canBeginGesture() is the route's promise that all previous work is
     * drained or interruptible. The old completed recognizer must not inherit the new press. */
    private void forgetCompletedGesture(UiNode origin, UiControlLifecycle route) {
        if (controls == null) return;
        for (int i = 0; i < controls.size(); i++) {
            var prior = controls.get(i);
            if (prior.origin == origin && prior.route == route && prior != drag
                    && !prior.cancelled && prior.gesture != null) {
                controls.remove(i);
                return;
            }
        }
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
                // A consumed keyboard/text event must not escape to gameplay merely because
                // its synchronous handler retired the original route.
                return consumed && (event instanceof UiKeyboardEvent || event instanceof UiControlEvent.Activate
                        || event instanceof UiControlEvent.Text);
            }
            return true;
        } finally { dispatchingControl = false; }
    }

    private boolean currentGesture(ControlSession session, UiNode root) {
        return session != null && drag == session && session.gesture != null
                && controlInputActive() && currentControl(session, root)
                && drag == session && !session.cancelled && session.gesture != null
                && state.pressedNode() == session.origin && state.pressedButton() == session.button
                && state.pressedRegistration() == session.capture
                && session.gestureFocusEpoch == focusEpoch
                && session.gestureOwnershipEpoch == controlOwnershipEpoch
                && !updatingTree && (!treeBound || committedRoot == root);
    }

    /** All recognizer transitions go through the existing captured registration. */
    private boolean emitGesture(ControlSession session, UiNode root, UiControlEvent event) {
        if (!currentGesture(session, root)) {
            cancelControl(session);
            return false;
        }
        if (!dispatchControl(session, root, event) || !currentGesture(session, root)) {
            cancelControl(session);
            return false;
        }
        return true;
    }

    private boolean advanceGesture(ControlSession session, UiNode root, float x, float y,
                                   long now, boolean finalPosition) {
        if (dispatchingControl) return false;
        if (!currentGesture(session, root)) {
            cancelControl(session);
            return false;
        }
        var gesture = session.gesture;
        var bounds = session.origin.bounds();
        var next = gesture.advance(x, y, now, !Objects.equals(bounds, session.lastBounds));
        session.lastBounds = bounds;
        return switch (next) {
            case DRAG_BEGIN -> emitGesture(session, root, new UiControlEvent.Drag(
                    UiControlEvent.Phase.BEGIN, gesture.startX(), gesture.startY(), session.button))
                    && emitGesture(session, root, new UiControlEvent.Drag(
                    UiControlEvent.Phase.UPDATE, x, y, session.button));
            case DRAG_UPDATE -> emitGesture(session, root, new UiControlEvent.Drag(
                    UiControlEvent.Phase.UPDATE, x, y, session.button));
            case HOLD, HOLD_REPEAT -> emitGesture(session, root,
                    new UiControlEvent.Hold(x, y, session.button, gesture.elapsed(now)));
            case CANCEL -> { cancelControl(session); yield false; }
            case NONE -> !finalPosition || !gesture.dragging() || emitGesture(session, root,
                    new UiControlEvent.Drag(UiControlEvent.Phase.UPDATE, x, y, session.button));
            default -> throw new IllegalStateException("Unexpected gesture transition");
        };
    }

    private void finishGesture(ControlSession session, UiNode root, UiPointerEvent event) {
        if (dispatchingControl) return;
        if (!advanceGesture(session, root, event.x(), event.y(), System.nanoTime(), true)) return;
        var gesture = session.gesture;
        var hit = updateHoverLogical(root, event.x(), event.y());
        if (!currentGesture(session, root) || session.gesture != gesture) {
            cancelControl(session);
            return;
        }
        var next = gesture.finish(hit.node() == session.origin
                || gesture.capturesDescendants() && inside(hit.node(), session.origin));
        switch (next) {
            case TAP -> emitGesture(session, root, event);
            case DRAG_END -> emitGesture(session, root, new UiControlEvent.Drag(
                    UiControlEvent.Phase.END, event.x(), event.y(), session.button));
            case CANCEL -> cancelControl(session);
            case NONE -> { }
            default -> throw new IllegalStateException("Unexpected gesture completion");
        }
        if (drag == session) {
            drag = null;
            session.gestureRoot = null;
            if (state.pressedRegistration() == session.capture) state.setPressedNode(null);
        }
    }

    /** Owner-turn pump. Unattached idle documents do not allocate or call a host predicate. */
    public void pumpControls() {
        if (updatingTree || pumpingControls || dispatchingControl || changingFocusScope || traversingFocus
                || dismissingPortal || inputHost == null && focusScope == null && (controls == null || controls.isEmpty())) return;
        pumpingControls = true;
        try {
            if (inputHost != null) inputHost.synchronize();
            if (inputHost != null) inputHost.pumpNativePointer(System.nanoTime());
            var gestureCapture = drag;
            if (gestureCapture != null && gestureCapture.gesture != null) {
                var gesture = gestureCapture.gesture;
                advanceGesture(gestureCapture, treeBound ? committedRoot : gestureCapture.gestureRoot,
                        gesture.x(), gesture.y(), System.nanoTime(), false);
            }
            if (focusScope == null && (controls == null || controls.isEmpty())) return;
            pruneInactive();
            if (controls == null || controls.isEmpty()) return;
            for (int i = controls.size() - 1; i >= 0; i--) {
                ControlSession session = controls.get(i);
                if (session.cancellationFailed || !session.route.pump()) {
                    // A pending/held recognizer owns the physical press even with no queued work.
                    if (drag == session && session.gesture != null) continue;
                    if (drag == session) cancelControl(session);
                    controls.remove(i);
                }
            }
        } finally { pumpingControls = false; }
    }

    /** Plain Tab/Shift-Tab are document navigation; modified shortcuts remain with the host. */
    static boolean traversalKey(UiKeyboardEvent event) {
        return event.physicalKey() == InputKeys.TAB
                && (event.modifiers() & (InputModifierMask.CONTROL | InputModifierMask.ALT
                        | InputModifierMask.SUPER | InputModifierMask.SHORTCUT)) == 0;
    }

    boolean traverseFocus(boolean backwards) {
        return traverseFocus(committedRoot, backwards);
    }

    /** Owner-published tree order, including offscreen retained controls. No per-frame index,
     * cached eligibility, pointer synthesis or traversal across another document. */
    public boolean traverseFocus(UiNode root, boolean backwards) {
        if (root == null || !hasCommittedRoot(root) || !acceptsRoot(root)) return false;
        traversingFocus = true;
        try {
            if (!controlInputActive()) return false;
            pruneInactive(root);
            if (!hasCommittedRoot(root) || drag != null || state.pressedNode() != null
                    || state.scrollbarPressed()) return false;
            long publication = treePublicationEpoch, epoch = focusEpoch, ownership = controlOwnershipEpoch;
            UiNode current = state.focusedNode();
            UiNode first = null, last = null, before = null, after = null;
            boolean passed = false;
            var pending = new ArrayDeque<UiNode>();
            pending.push(focusScope == null ? root : focusScope.anchor);
            while (!pending.isEmpty()) {
                UiNode node = pending.pop();
                if (node == current) passed = true;
                if (pointerEligible(node, root)) {
                    String action = actionFor(node, 0);
                    var capture = actions.capture(action, node);
                    if (!traversalCurrent(root, publication, epoch, ownership)) return false;
                    if (capture != null && pointerEligible(node, root) && Objects.equals(action, actionFor(node, 0))) {
                        if (first == null) first = node;
                        last = node;
                        if (node != current) {
                            if (!passed) before = node;
                            else if (after == null) after = node;
                        }
                    }
                }
                var children = node.children();
                for (int i = children.size() - 1; i >= 0; i--) pending.push(children.get(i));
            }
            UiNode next = backwards ? (before == null || !passed ? last : before)
                    : (after == null ? first : after);
            if (!controlInputActive() || !traversalCurrent(root, publication, epoch, ownership)) return false;
            // An empty trap still owns Tab; do not let the screen navigate outside it.
            if (next == null) return focusScope != null;
            // Resolve again because an eligibility callback can have retired an earlier registration.
            String action = actionFor(next, 0);
            var capture = actions.capture(action, next);
            if (!traversalCurrent(root, publication, epoch, ownership) || capture == null
                    || !pointerEligible(next, root) || !Objects.equals(action, actionFor(next, 0))
                    || !actions.isCurrent(capture, next) || !controlInputActive()
                    || !traversalCurrent(root, publication, epoch, ownership)) return false;
            applyFocus(next, true);
            return true;
        } finally {
            traversingFocus = false;
        }
    }

    private boolean traversalCurrent(UiNode root, long publication, long epoch, long ownership) {
        return hasCommittedRoot(root) && treePublicationEpoch == publication
                && focusEpoch == epoch && controlOwnershipEpoch == ownership;
    }

    /** Explicit collection navigation on an idle committed input turn, never a pointer activation.
     * A focus scope or an active capture cannot be bypassed by an off-window focus request. */
    public boolean focusNavigationTarget(UiNode root, UiNode target) {
        if (root == null || target == null || !hasCommittedRoot(root) || !acceptsRoot(root)) return false;
        long publication = treePublicationEpoch, epoch = focusEpoch, ownership = controlOwnershipEpoch;
        if (state.pressedNode() != null || state.scrollbarPressed() || drag != null
                || !controlInputActive() || !pointerEligible(target, root)
                || !traversalCurrent(root, publication, epoch, ownership) || !acceptsRoot(root)) return false;
        applyFocus(target, true);
        return hasCommittedRoot(root) && treePublicationEpoch == publication
                && controlOwnershipEpoch == ownership && state.focusedNode() == target
                && target.state().focusVisible();
    }

    /** Programmatic focus for popup dismissal and keyboard-driven controls. */
    public void focus(UiNode node) {
        if (updatingTree || changingFocusScope) return;
        if (node != null) {
            UiNode root = committedRoot;
            if (!treeBound) {
                root = node;
                while (root.parent() != null) root = root.parent();
            }
            if (!scopeAllows(node)) return;
            if (!node.isInputEligible(root)) node = null;
        }
        applyFocus(node, true);
    }

    private void applyFocus(UiNode node, boolean keyboardVisible) {
        if (node != null && !scopeAllows(node)) node = null;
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
        if (inputHost != null) inputHost.discardNativePointer();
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
        if (inputHost != null) inputHost.moveNativePointer(lx, System.nanoTime());
        var active = drag;
        if (active != null && active.gesture != null) {
            advanceGesture(active, root, lx, ly, System.nanoTime(), false);
            return acceptsRoot(root) ? hit : UiHitResult.MISS;
        }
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
        boolean overDisabled = cursorHit.node() != null && (!scopeAllows(cursorHit.node()) || !cursorHit.node().isInputEligible(root));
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

    private record PressTarget(UiNode origin, String action, UiActionRegistry.CapturedAction capture,
                               UiControlLifecycle route, UiPointerGesture.Policy policy) { }

    /** Deepest exclusive recognizer, text route or immediate drag wins. Otherwise the nearest
     * explicitly intercepting ancestor may own the entire press; no late handoff or fallback. */
    private PressTarget resolvePressTarget(UiNode root, UiNode leaf, int button) {
        String action = actionFor(leaf, button);
        var capture = actions.capture(action, leaf);
        var route = actions.controlLifecycle(capture, leaf);
        UiPointerGesture.Policy policy = null;
        if (button == 0) {
            boolean text = route != null && route.textEnabled();
            if (!text && route != null) policy = route.pointerGesturePolicy();
            if (!text && policy == null && (route == null || !route.dragEnabled()) && leaf != root) {
                for (UiNode candidate = leaf.parent(); candidate != null; candidate = candidate.parent()) {
                    if (!scopeAllows(candidate)) break;
                    if (pointerEligible(candidate, root)) {
                        String ancestorAction = actionFor(candidate, 0);
                        var ancestorCapture = actions.capture(ancestorAction, candidate);
                        var ancestorRoute = actions.controlLifecycle(ancestorCapture, candidate);
                        var ancestorPolicy = ancestorRoute == null || ancestorRoute.textEnabled()
                                ? null : ancestorRoute.pointerGesturePolicy();
                        if (ancestorPolicy != null && ancestorPolicy.captureDescendants()) {
                            return new PressTarget(candidate, ancestorAction, ancestorCapture, ancestorRoute, ancestorPolicy);
                        }
                    }
                    if (candidate == root) break;
                }
            }
        }
        return new PressTarget(leaf, action, capture, route, policy);
    }

    public boolean pointerDown(UiNode root, UiPointerEvent event) {
        if (!acceptsRoot(root)) return false;
        pruneInactive(root);
        if (state.pressedNode() != null || state.scrollbarPressed() || drag != null) return false;
        // A new physical edge recovers from a lost release (e.g. after a window switch).
        if (event.button() == 0) primaryReleasePending = false;
        UiPointerEvent logicalEvent = new UiPointerEvent(logicalX(event.x()), logicalY(event.y()), event.button());
        if (event.button() == 0 && dismissPortal(root, logicalEvent)) {
            primaryReleasePending = true;
            return true;
        }
        UiNode scrollbar = UiScrollSupport.scrollbarAt(root, logicalEvent.x(), logicalEvent.y());
        if (scrollbar != null && scopeAllows(scrollbar) && scrollbar.isInputEligible(root) && logicalEvent.button() == 0) {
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
            long publication = treePublicationEpoch, ownership = controlOwnershipEpoch, initialFocus = focusEpoch;
            PressTarget target;
            resolvingGesturePress = true;
            try {
                target = resolvePressTarget(root, hit.node(), logicalEvent.button());
            } finally { resolvingGesturePress = false; }
            String action = target.action();
            var registration = target.capture();
            var policy = target.policy();
            if (policy != null) primaryReleasePending = true;
            if (target.origin() != hit.node()) {
                var bounds = target.origin().bounds();
                hit = new UiHitResult(target.origin(), logicalEvent.x() - bounds.x(), logicalEvent.y() - bounds.y());
            }
            if (treePublicationEpoch != publication || controlOwnershipEpoch != ownership || focusEpoch != initialFocus
                    || !pointerEligible(hit.node(), root) || !acceptsRoot(root)
                    || state.pressedNode() != null || state.scrollbarPressed() || drag != null) return true;
            state.beginPress(hit.node(), logicalEvent.button(), action, registration);
            hit.node().state().setActive(true);
            if (logicalEvent.button() == 0 && hit.node().props().bool("materialRipple", false)) {
                // Pointer positions are already normalized by CombatantInput.
                hit.node().state().beginRipple(
                        logicalEvent.x() - hit.node().bounds().x(),
                        logicalEvent.y() - hit.node().bounds().y(), System.nanoTime());
            }
            focus(hit.node());
            if (treePublicationEpoch != publication || controlOwnershipEpoch != ownership
                    || state.pressedNode() != hit.node() || state.pressedRegistration() != registration
                    || state.focusedNode() != hit.node() || !pointerEligible(hit.node(), root)) {
                if (state.pressedNode() == hit.node() && state.pressedRegistration() == registration) state.setPressedNode(null);
                return true;
            }
            // Pointer focus must not present the keyboard-only Spectrum focus ring.
            hit.node().state().setFocusVisible(false);
            var capture = state.pressedRegistration();
            long focusedEpoch = focusEpoch;
            var route = actions.controlLifecycle(capture, hit.node());
            if (treePublicationEpoch != publication || controlOwnershipEpoch != ownership || focusEpoch != focusedEpoch
                    || state.pressedNode() != hit.node() || state.pressedRegistration() != capture || route != target.route()) {
                if (state.pressedNode() == hit.node() && state.pressedRegistration() == capture) state.setPressedNode(null);
                return true;
            }
            if (logicalEvent.button() == 0 && inputHost != null && route != null
                    && inputHost.beginNativePointer(hit.node(), capture, route, logicalEvent.x(), System.nanoTime())) return true;
            if (logicalEvent.button() == 0 && route != null) {
                long epoch = focusEpoch;
                // The policy belongs to the exact route selected before focus callbacks.
                if (policy != null) {
                    boolean admitted = controlInputActive() && route.canBeginGesture()
                            && Float.isFinite(logicalEvent.x()) && Float.isFinite(logicalEvent.y());
                    if (treePublicationEpoch != publication || controlOwnershipEpoch != ownership
                            || focusEpoch != epoch || state.pressedNode() != hit.node()
                            || state.pressedRegistration() != capture) {
                        if (state.pressedNode() == hit.node() && state.pressedRegistration() == capture) state.setPressedNode(null);
                        return true;
                    }
                    if (!admitted || !actions.isCurrent(capture, hit.node())
                            || route != actions.controlLifecycle(capture, hit.node())
                            || treePublicationEpoch != publication || controlOwnershipEpoch != ownership
                            || focusEpoch != epoch || state.pressedRegistration() != capture) {
                        if (state.pressedRegistration() == capture) state.setPressedNode(null);
                        return true;
                    }
                    forgetCompletedGesture(hit.node(), route);
                    var session = controlSession(hit.node(), action, capture, route, logicalEvent.button(), true);
                    if (session == null || session.capture != capture) {
                        if (state.pressedRegistration() == capture) state.setPressedNode(null);
                    } else {
                        session.gesture = new UiPointerGesture(policy, logicalEvent.x(), logicalEvent.y(), System.nanoTime());
                        session.gestureRoot = root;
                        session.gestureFocusEpoch = epoch;
                        session.gestureOwnershipEpoch = ownership;
                        session.lastBounds = hit.node().bounds();
                        drag = session;
                        if (!currentGesture(session, root)) cancelControl(session);
                    }
                    return true;
                }
                if (treePublicationEpoch != publication || controlOwnershipEpoch != ownership
                        || focusEpoch != epoch || state.pressedRegistration() != capture
                        || state.pressedNode() != hit.node()) return true;
            }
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
        return hit.hit() || focusScope != null;
    }

    public boolean pointerUp(UiNode root, UiPointerEvent event) {
        // Gesture cancellation and outside dismissal retain only the physical release fence.
        if (event.button() == 0 && (primaryReleasePending || releasingGesture)) {
            if (releasingGesture || !acceptsRoot(root)) return true;
            primaryReleasePending = false;
            releasingGesture = true;
            try {
                pruneInactive(root);
                var captured = drag;
                if (captured != null && captured.gesture != null) {
                    finishGesture(captured, root, new UiPointerEvent(logicalX(event.x()), logicalY(event.y()), 0));
                }
                return true;
            } finally { releasingGesture = false; }
        }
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

        var nativeRegistration = state.pressedRegistration();
        if (inputHost != null && inputHost.finishNativePointer(logicalEvent.x(), logicalEvent.button(), System.nanoTime())) {
            if (state.pressedRegistration() == nativeRegistration) state.setPressedNode(null);
            if (acceptsRoot(root)) updateHoverLogical(root, logicalEvent.x(), logicalEvent.y());
            return true;
        }
        var active = drag;
        if (active != null && active.gesture != null) return false; // primary completion is fenced above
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
        UiNode pressed = state.pressedNode();
        if (pressed != null && state.pressedButton() != -1 && state.pressedButton() != logicalEvent.button()) {
            return false;
        }
        UiHitResult cursorHit = hitTester.cursorHitTest(root, logicalEvent.x(), logicalEvent.y());
        if (cursorHit.node() != null && !cursorHit.node().isInputEligible(root)) {
            state.setPressedNode(null);
            state.setPressedButton(-1);
            return true;
        }
        pressed = state.pressedNode();
        String action = state.pressedAction();
        var registration = state.pressedRegistration();
        state.setPressedNode(null);
        state.setPressedButton(-1);
        if (pressed != null && pressed == hit.node()) {
            if (action != null && !action.isBlank()) {
                long ownership = controlOwnershipEpoch, publication = treePublicationEpoch;
                var route = actions.controlLifecycle(registration, pressed);
                if (controlOwnershipEpoch != ownership || treePublicationEpoch != publication
                        || !pointerEligible(pressed, root) || !acceptsRoot(root)) return true;
                if (route != null) {
                    var session = controlSession(pressed, action, registration, route, logicalEvent.button(), true);
                    return session == null || dispatchControl(session, root, logicalEvent);
                }
                return actions.dispatchCaptured(registration, new UiActionContext(pressed, null, logicalEvent));
            }
            return true;
        }
        return focusScope != null;
    }

    static boolean unmodifiedKey(UiKeyboardEvent event) {
        return (event.modifiers() & (InputModifierMask.SHIFT | InputModifierMask.CONTROL
                | InputModifierMask.ALT | InputModifierMask.SUPER | InputModifierMask.SHORTCUT)) == 0;
    }

    static boolean activationKey(UiKeyboardEvent event) {
        int key = event.physicalKey();
        return !event.repeat() && unmodifiedKey(event)
                && (key == InputKeys.ENTER || key == InputKeys.KP_ENTER || key == InputKeys.SPACE);
    }

    boolean cancelInteraction() { return cancelInteraction(committedRoot); }

    /** Escape cancels live interaction before dismissing an opted-in portal.
     * With neither, it remains available to screen navigation. */
    public boolean cancelInteraction(UiNode root) {
        if (root == null || !hasCommittedRoot(root) || !acceptsRoot(root) || !controlInputActive()) return false;
        pruneInactive(root);
        if (!controlInputActive() || !hasCommittedRoot(root) || !acceptsRoot(root)) return false;
        boolean pending = state.pressedNode() != null || state.scrollbarPressed() || drag != null;
        if (!pending && controls != null) {
            for (int i = 0; i < controls.size(); i++) {
                if (!controls.get(i).cancelled) { pending = true; break; }
            }
        }
        if (!pending) return dismissPortal(root, null);
        controlOwnershipEpoch++;
        dispatchingControl = true;
        try {
            if (controls != null) {
                for (int i = 0; i < controls.size(); i++) cancelControl(controls.get(i));
            }
            state.setPressedNode(null);
            if (state.scrollbarPressed()) state.setScrollOwner(null);
            if (inputHost != null) inputHost.focusChanged();
            return true;
        } finally { dispatchingControl = false; }
    }

    /** Six physical navigation keys, represented by a primitive host capture mask. */
    static int collectionNavigationBit(int key) {
        return switch (key) {
            case InputKeys.LEFT -> 1;
            case InputKeys.RIGHT -> 2;
            case InputKeys.UP -> 4;
            case InputKeys.DOWN -> 8;
            case InputKeys.HOME -> 16;
            case InputKeys.END -> 32;
            default -> 0;
        };
    }

    boolean pressCollectionNavigation(UiKeyboardEvent event) {
        return event != null && !event.repeat() && pressCollectionNavigation(committedRoot, event);
    }

    long collectionPressEpoch() { return collectionPressEpoch; }

    /** Only the original physically captured admission may issue a repeat. */
    boolean repeatCollectionNavigation(UiKeyboardEvent event, long expectedEpoch) {
        return event != null && event.repeat() && collectionPressEpoch == expectedEpoch
                && pressCollectionNavigation(committedRoot, event);
    }

    private boolean pressCollectionNavigation(UiNode root, UiKeyboardEvent event) {
        if (routingCollection || collectionNavigation == null || event == null
                || collectionNavigationBit(event.physicalKey()) == 0 || !unmodifiedKey(event)
                || !hasCommittedRoot(root) || !acceptsRoot(root)) return false;
        if (!event.repeat()) collectionPressEpoch++;
        routingCollection = true;
        try {
            pruneInactive(root);
            var focused = state.focusedNode();
            long publication = treePublicationEpoch, epoch = focusEpoch, ownership = controlOwnershipEpoch;
            if (focused == null || state.pressedNode() != null || state.scrollbarPressed() || drag != null
                    || !controlInputActive() || !controlScriptInputActive(focused) || !pointerEligible(focused, root)
                    || !traversalCurrent(root, publication, epoch, ownership) || !acceptsRoot(root)) return false;
            // An explicit keyboard route remains authoritative even if it rejects this particular key.
            if (captureFocusedTarget(root, false, false) != null) return false;
            if (!traversalCurrent(root, publication, epoch, ownership) || !acceptsRoot(root)
                    || state.focusedNode() != focused) return !event.repeat();
            if (controls != null) {
                for (var session : controls) if (!session.cancelled) return false;
            }
            boolean handled = collectionNavigation.test(focused, event);
            return handled || !event.repeat() && !traversalCurrent(root, publication, epoch, ownership);
        } finally { routingCollection = false; }
    }

    FocusedTarget pressFocusedKey(UiKeyboardEvent event) {
        return pressFocusedKey(committedRoot, event);
    }

    /** Explicit keyboard routes have priority. Click-only routes receive a semantic activation,
     * never invented pointer coordinates. A rejected explicit key is not retried as activation. */
    private FocusedTarget pressFocusedKey(UiNode root, UiKeyboardEvent event) {
        if (event == null || event.repeat()) return null;
        var target = captureFocusedTarget(root, false, activationKey(event));
        if (target == null) return null;
        UiControlEvent input = target.keyboard ? event
                : new UiControlEvent.Activate(event.physicalKey(), event.shortcutKey(), event.modifiers());
        return dispatchFocusedTarget(root, target, input) ? target : null;
    }

    /** A native host may route an already-normalized press. Combatant input uses the captured path below. */
    public boolean keyDown(UiNode root, UiKeyboardEvent event) {
        if (event == null) return false;
        if (event.physicalKey() == InputKeys.TAB) return traversalKey(event) && !event.repeat()
                && traverseFocus(root, InputModifierMask.has(event.modifiers(), InputModifierMask.SHIFT));
        if (event.physicalKey() == InputKeys.ESCAPE) return !event.repeat() && unmodifiedKey(event)
                && cancelInteraction(root);
        if (!event.repeat()) return pressCollectionNavigation(root, event) || pressFocusedKey(root, event) != null;
        // Repeat requires the original host capture, not the current focused node.
        return false;
    }

    FocusedTarget captureFocusedTarget(boolean text) {
        return captureFocusedTarget(committedRoot, text, false);
    }

    private FocusedTarget captureFocusedTarget(UiNode root, boolean text, boolean activation) {
        if (!acceptsRoot(root) || root == null || !controlInputActive()) return null;
        pruneInactive(root);
        if (drag != null || state.scrollbarPressed()) return null;
        UiNode focused = state.focusedNode();
        if (focused == null || !pointerEligible(focused, root)) return null;
        if (state.pressedNode() != null && !(text && inputHost != null && inputHost.nativePointerPending(focused))) return null;
        var pressedCapture = state.pressedRegistration();
        long epoch = focusEpoch, ownership = controlOwnershipEpoch;
        String action = actionFor(focused, 0);
        var capture = pressedCapture != null ? pressedCapture : actions.capture(action, focused);
        if (capture == null) return null;
        var route = actions.controlLifecycle(capture, focused);
        boolean keyboard = route != null && route.keyboardEnabled();
        boolean eligible = text ? route != null && route.textEnabled()
                : keyboard || activation && (route == null || route.activationEnabled());
        var target = new FocusedTarget(focused, action, capture, route, epoch, ownership, keyboard);
        return eligible && currentFocusedTarget(root, target)
                && (pressedCapture == null || state.pressedRegistration() == pressedCapture
                        && inputHost != null && inputHost.nativePointerPending(focused)) ? target : null;
    }

    boolean currentFocusedTarget(FocusedTarget target) {
        return currentFocusedTarget(committedRoot, target);
    }

    private boolean currentFocusedTarget(UiNode root, FocusedTarget target) {
        return target != null && root != null && (!treeBound || root == committedRoot)
                && target.focusEpoch == focusEpoch && target.ownershipEpoch == controlOwnershipEpoch
                && state.focusedNode() == target.origin && pointerEligible(target.origin, root)
                && Objects.equals(target.action, actionFor(target.origin, 0))
                && actions.isCurrent(target.capture, target.origin)
                && target.route == actions.controlLifecycle(target.capture, target.origin)
                && target.focusEpoch == focusEpoch && target.ownershipEpoch == controlOwnershipEpoch
                && (!treeBound || root == committedRoot) && state.focusedNode() == target.origin;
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
            if (!target.keyboard || target.route == null || !target.route.keyboardEnabled()) return false;
        } else if (event instanceof UiControlEvent.Text) {
            if (target.route == null || !target.route.textEnabled() || !controlTextInputActive(target.origin)) return false;
        } else if (event instanceof UiControlEvent.Activate) {
            if (target.keyboard || target.route != null && !target.route.activationEnabled()) return false;
        } else return false;
        if (!controlInputActive() || !currentFocusedTarget(root, target)) return false;
        target.origin.state().setFocusVisible(true);
        if (target.route == null) {
            // Ordinary action dispatch shares the original captured registration.
            dispatchingControl = true;
            try {
                return actions.dispatchCaptured(target.capture, new UiActionContext(target.origin, null, event));
            } finally { dispatchingControl = false; }
        }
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
        if (node != null && !scopeAllows(node)) node = null;
        UiNode boundary = focusScope == null ? root : focusScope.anchor;
        UiNode owner = UiScrollRuntime.routeWheel(boundary, node, event.amountX(), event.amountY(), System.nanoTime());
        if (owner == null) return focusScope != null;
        state.setScrollOwner(owner);
        return true;
    }

    private void updateScrollbarHover(UiNode root, float x, float y) {
        UiNode next = UiScrollSupport.scrollbarAt(root, x, y);
        if (next != null && (!scopeAllows(next) || !next.isInputEligible(root))) next = null;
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
