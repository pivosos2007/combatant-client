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
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.runtime.OwnerScope;

import java.util.Objects;

/** Opt-in pan recognizer and owner-pumped fling on an ordinary retained scroll viewport. */
public final class UiPanScroll implements UiControlLifecycle {
    private final Thread thread = Thread.currentThread();
    private final UiPointerGesture.Policy policy;
    private final UiScrollKinetics.Physics physics;
    private UiRuntime runtime;
    private OwnerScope owner;
    private Session session;
    private boolean handling;

    private static final class Session {
        final UiNode origin;
        final UiActionRegistry.CapturedAction capture;
        final String reference;
        final long focusEpoch, ownershipEpoch;
        final Object scrollToken = new Object();
        UiScrollKinetics kinetics;
        boolean released;

        Session(UiNode origin, UiActionRegistry.CapturedAction capture, String reference,
                long focusEpoch, long ownershipEpoch) {
            this.origin = origin; this.capture = capture; this.reference = reference;
            this.focusEpoch = focusEpoch; this.ownershipEpoch = ownershipEpoch;
        }
    }

    private UiPanScroll(UiRuntime runtime, OwnerScope owner, UiPointerGesture.Policy policy,
                        UiScrollKinetics.Physics physics) {
        this.runtime = Objects.requireNonNull(runtime);
        this.owner = Objects.requireNonNull(owner);
        this.policy = Objects.requireNonNull(policy);
        this.physics = Objects.requireNonNull(physics);
        if (!policy.drag() || policy.tap() || policy.holdNanos() != 0) {
            throw new IllegalArgumentException("Pan requires a drag-only gesture policy");
        }
    }

    /** The viewport authors the mounted primary action; no new native event listener is installed.
     * Descendant interception is explicit in the policy, and is subject to dispatcher arbitration. */
    public static UiPanScroll mount(UiRuntime runtime, UiComponentIdentity component, String name,
                                    UiPointerGesture.Policy policy, UiScrollKinetics.Physics physics) {
        var owner = component.owner();
        var route = new UiPanScroll(runtime, owner, policy, physics);
        var scope = runtime.actions().scoped(owner);
        scope.registerMounted(component, name, UiControlEvent.Drag.class, ref -> ref.argument().isEmpty(), route::onDrag);
        owner.own(route::retire);
        scope.attachMountedControl(component, name, route);
        return route;
    }

    @Override public boolean dragEnabled() { return false; }
    @Override public boolean keyboardEnabled() { return false; }
    @Override public boolean canBeginDrag() { return false; }
    @Override public UiPointerGesture.Policy pointerGesturePolicy() { return policy; }

    @Override public boolean canBeginGesture() {
        checkThread();
        if (runtime == null || handling) return false;
        // A new physical press interrupts inertia, but cannot supersede a live pan.
        var prior = session;
        if (prior != null && !prior.released) return false;
        if (prior != null) clear(prior);
        return true;
    }

    private boolean stamped(Session s, UiRuntime document) {
        var input = document.input();
        var state = input.state();
        return session == s && runtime == document && input.controlFocusEpoch() == s.focusEpoch
                && input.controlOwnershipEpoch() == s.ownershipEpoch && state.focusedNode() == s.origin
                && !state.scrollbarPressed() && s.reference.equals(s.origin.events().get("click"))
                && (s.released ? state.pressedNode() == null
                    : state.pressedNode() == s.origin && state.pressedButton() == 0
                        && state.pressedRegistration() == s.capture);
    }

    private boolean current(Session s) {
        var document = runtime;
        var scope = owner;
        if (document == null || scope == null || !stamped(s, document)) return false;
        var root = document.root();
        var input = document.input();
        var registry = document.actions();
        return root != null && input.hasCommittedRoot(root) && scope.isActive()
                && input.controlInputActive() && input.controlScriptInputActive(s.origin)
                && s.origin.isInputEligible(root) && (UiScrollRuntime.scrollsX(s.origin) || UiScrollRuntime.scrollsY(s.origin))
                && registry.isCurrent(s.capture, s.origin) && registry.controlLifecycle(s.capture, s.origin) == this
                && input.hasCommittedRoot(root) && stamped(s, document);
    }

    private boolean onDrag(UiActionContext context, UiControlEvent.Drag event) {
        checkThread();
        if (runtime == null || handling || event.button() != 0) return false;
        handling = true;
        try {
            long now = System.nanoTime();
            if (event.phase() == UiControlEvent.Phase.BEGIN) {
                if (session != null) return false;
                var origin = context.node();
                var input = runtime.input();
                var pressed = input.state();
                if (origin == null || pressed.pressedNode() != origin || pressed.pressedButton() != 0
                        || pressed.pressedRegistration() == null) return false;
                String ref = origin.events().get("click");
                if (ref == null || !ref.equals(context.ref().key())) return false;
                var s = new Session(origin, pressed.pressedRegistration(), ref,
                        input.controlFocusEpoch(), input.controlOwnershipEpoch());
                session = s;
                if (!current(s)) return fail(s);
                var state = origin.state();
                float maxX = UiScrollRuntime.maxScrollX(origin), maxY = UiScrollRuntime.maxScrollY(origin);
                if (maxX == 0 && maxY == 0 || !state.claimDirectScroll(s.scrollToken)) return fail(s);
                // Start at the visible offset, not a pending smooth-wheel destination.
                s.kinetics = new UiScrollKinetics(physics, clamp(state.scrollX(), maxX), clamp(state.scrollY(), maxY),
                        event.x(), event.y(), now);
                return publish(s, now) || fail(s);
            }
            var s = session;
            if (s == null || s.released || context.node() != s.origin) return false;
            if (!current(s) || !s.origin.state().ownsDirectScroll(s.scrollToken)) return fail(s);
            float maxX = UiScrollRuntime.maxScrollX(s.origin), maxY = UiScrollRuntime.maxScrollY(s.origin);
            if (!rebase(s, maxX, maxY) || !s.kinetics.pan(event.x(), event.y(), maxX, maxY, now)
                    || !publish(s, now)) return fail(s);
            if (event.phase() == UiControlEvent.Phase.END) {
                // During END the dispatcher still owns the press. The next pump sees release.
                if (!s.kinetics.release(maxX, maxY, now, s.origin.environment(UiEnvironment.REDUCED_MOTION))) {
                    clear(s);
                } else s.released = true;
            }
            return true;
        } catch (RuntimeException | Error failure) {
            cancel();
            throw failure;
        } finally { handling = false; }
    }

    private static float clamp(float value, float max) {
        return Float.isFinite(value) ? Math.max(0, Math.min(max, value)) : 0;
    }

    private boolean rebase(Session s, float maxX, float maxY) {
        var state = s.origin.state();
        return state.ownsDirectScroll(s.scrollToken) && s.kinetics != null
                && s.kinetics.rebase(state.targetScrollX(), state.targetScrollY(), maxX, maxY);
    }

    private boolean publish(Session s, long now) {
        if (session != s || s.kinetics == null) return false;
        var state = s.origin.state();
        if (!state.ownsDirectScroll(s.scrollToken)) return false;
        float x = s.kinetics.x(), y = s.kinetics.y();
        return Float.compare(x, state.targetScrollX()) == 0 && Float.compare(y, state.targetScrollY()) == 0
                || state.setDirectScrollTarget(s.scrollToken, x, y, now);
    }

    private boolean fail(Session s) { clear(s); return false; }

    private void clear(Session s) {
        if (session != s) return;
        session = null;
        if (s.kinetics != null) s.kinetics.stop();
        s.origin.state().releaseDirectScroll(s.scrollToken);
    }

    @Override public void cancel() {
        checkThread();
        var s = session;
        if (s != null) clear(s);
    }

    @Override public boolean pump() {
        checkThread();
        var s = session;
        if (s == null || handling) return s != null;
        handling = true;
        try {
            if (!current(s) || !s.origin.state().ownsDirectScroll(s.scrollToken)) {
                // Only cancel our captured gesture, not a different route or a pending receipt.
                var document = runtime;
                clear(s);
                if (!s.released && document != null) document.input().cancelGestureCapture(s.origin, s.capture, this);
                return false;
            }
            float maxX = UiScrollRuntime.maxScrollX(s.origin), maxY = UiScrollRuntime.maxScrollY(s.origin);
            if (!rebase(s, maxX, maxY)) {
                var document = runtime;
                clear(s);
                if (!s.released && document != null) document.input().cancelGestureCapture(s.origin, s.capture, this);
                return false;
            }
            if (!s.released) return true;
            long now = System.nanoTime();
            if (s.origin.environment(UiEnvironment.REDUCED_MOTION)
                    || !s.kinetics.step(maxX, maxY, now)
                    || !publish(s, now)) {
                clear(s);
                return false;
            }
            if (!s.kinetics.flinging()) clear(s);
            return session == s;
        } catch (RuntimeException | Error failure) {
            clear(s);
            throw failure;
        } finally { handling = false; }
    }

    private void retire() {
        cancel();
        owner = null; runtime = null;
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Pan scroll owner thread required");
    }
}
