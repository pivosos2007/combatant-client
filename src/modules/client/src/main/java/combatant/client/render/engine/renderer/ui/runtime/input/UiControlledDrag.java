/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.runtime.OwnerScope;

import java.util.Objects;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;

/** Owner-local drag transaction on an existing mounted binding. The renderer supplies geometry;
 * the binding alone prepares, validates and writes the model. No JS callback owns a draft. */
public final class UiControlledDrag<T> implements UiControlLifecycle {
    /** Immutable native geometry; initial bounds are sampled at BEGIN, start coordinates are
     * the captured physical press (also for threshold recognition). Logical document units. */
    public record Frame(UiBounds initialBounds, UiBounds bounds, float startX, float startY, float x, float y) { }

    @FunctionalInterface
    public interface Proposal<T> {
        /** Exact typed operand, or null to reject the whole gesture. The initial view never changes. */
        UiSettingEditCommand.Value at(UiSettingBinding.View<T> initial, Frame frame);

        /** Optional final geometric/target admission (e.g. drop). This is a read-only native
         * predicate, called again at the setter boundary: do not read/write the binding, invoke
         * actions, or mutate the document. The actual model authorization remains in the binding. */
        default boolean allowsCommit(UiNode origin, UiSettingBinding.View<T> initial,
                                     Frame frame, UiSettingEditCommand.Value operand) { return true; }
    }

    /** One candidate binds an operand to an exact native target. Null means pointer miss;
     * the drag remains live, but any earlier binding preview is cleared. */
    public record DropSample(UiSettingEditCommand.Value operand, UiDropTarget target) {
        public DropSample {
            Objects.requireNonNull(operand);
            Objects.requireNonNull(target);
        }
    }

    @FunctionalInterface
    public interface DropProposal<T> {
        DropSample at(UiNode origin, UiSettingBinding.View<T> initial, Frame frame);
    }

    private final Thread thread = Thread.currentThread();
    private final UiPointerGesture.Policy policy;
    private UiRuntime runtime;
    private UiSettingBinding<T> binding;
    private OwnerScope owner;
    private Proposal<T> proposal;
    private DropProposal<T> dropProposal;
    private Gesture<T> gesture;
    private boolean handling;
    private UiSettingEditCommand pending;
    private UiSettingEditCommand.Reply receipt;
    private UiSettingBinding.Result lastResult;

    private static final class Gesture<T> {
        final UiNode origin;
        final UiActionRegistry.CapturedAction capture;
        final String reference;
        final long focusEpoch, ownershipEpoch;
        final UiBounds initialBounds;
        final float startX, startY;
        UiSettingBinding.View<T> initial;
        long bindingId, sequence, editId;
        UiSettingEditCommand.Value preview;
        Frame previewFrame;
        UiDropTarget dropTarget;
        boolean cancelled;

        Gesture(UiNode origin, UiActionRegistry.CapturedAction capture, String reference,
                long focusEpoch, long ownershipEpoch, float startX, float startY) {
            this.origin = origin; this.capture = capture; this.reference = reference;
            this.focusEpoch = focusEpoch; this.ownershipEpoch = ownershipEpoch;
            this.initialBounds = origin.bounds();
            this.startX = startX; this.startY = startY;
        }
    }

    private UiControlledDrag(UiRuntime runtime, UiSettingBinding<T> binding, OwnerScope owner,
                             UiPointerGesture.Policy policy, Proposal<T> proposal, DropProposal<T> dropProposal) {
        this.runtime = Objects.requireNonNull(runtime);
        this.binding = Objects.requireNonNull(binding);
        this.owner = owner;
        this.policy = policy;
        this.proposal = proposal;
        this.dropProposal = dropProposal;
    }

    /** Mount once on the binding's exact component owner. Null policy means immediate drag;
     * a threshold policy must be drag-only. No second registration or binding is created. */
    public static <T> UiControlledDrag<T> mount(UiRuntime runtime, UiComponentIdentity component,
            String name, UiSettingBinding<T> binding, UiPointerGesture.Policy policy, Proposal<T> proposal) {
        return mountRoute(runtime, component, name, binding, policy, Objects.requireNonNull(proposal), null);
    }

    /** Same single ordered edit as a normal drag; only the mapping/admission policy differs. */
    public static <T> UiControlledDrag<T> mountDrop(UiRuntime runtime, UiComponentIdentity component,
            String name, UiSettingBinding<T> binding, UiPointerGesture.Policy policy, DropProposal<T> proposal) {
        return mountRoute(runtime, component, name, binding, policy, null, Objects.requireNonNull(proposal));
    }

    private static <T> UiControlledDrag<T> mountRoute(UiRuntime runtime, UiComponentIdentity component,
            String name, UiSettingBinding<T> binding, UiPointerGesture.Policy policy,
            Proposal<T> proposal, DropProposal<T> dropProposal) {
        Objects.requireNonNull(component);
        if (policy != null && (!policy.drag() || policy.tap() || policy.holdNanos() != 0)) {
            throw new IllegalArgumentException("Controlled drag requires a drag-only gesture policy");
        }
        var owner = component.owner();
        var route = new UiControlledDrag<>(runtime, binding, owner, policy, proposal, dropProposal);
        binding.registerMountedCommands(runtime.actions(), component, name, route::receive,
                UiControlEvent.Drag.class, route::onDrag, route::allowsCommand);
        owner.own(route::retire);
        runtime.actions().scoped(owner).attachMountedControl(component, name, route);
        return route;
    }

    @Override public boolean dragEnabled() { return policy == null; }
    @Override public boolean keyboardEnabled() { return false; }
    @Override public UiPointerGesture.Policy pointerGesturePolicy() { return policy; }
    @Override public boolean canBeginDrag() { checkThread(); return binding != null && !handling && gesture == null; }
    @Override public boolean canBeginGesture() { return canBeginDrag(); }

    /** Status only; authoritative values are sampled through the original binding. */
    public UiSettingBinding.Result lastResult() { checkThread(); return lastResult; }

    private boolean stampCurrent(Gesture<T> g, UiRuntime document) {
        var input = document.input();
        var state = input.state();
        return gesture == g && !g.cancelled && runtime == document && binding != null
                && input.controlFocusEpoch() == g.focusEpoch && input.controlOwnershipEpoch() == g.ownershipEpoch
                && state.focusedNode() == g.origin && state.pressedNode() == g.origin
                && state.pressedButton() == 0 && state.pressedRegistration() == g.capture
                && g.reference.equals(g.origin.events().get("click"));
    }

    /** No binding reads here: also invoked under the binding's final setter admission guard. */
    private boolean current(Gesture<T> g) {
        var document = runtime;
        var scope = owner;
        if (document == null || scope == null || !stampCurrent(g, document)) return false;
        var root = document.root();
        var input = document.input();
        var registry = document.actions();
        return root != null && input.hasCommittedRoot(root) && scope.isActive()
                && input.controlInputActive() && input.controlScriptInputActive(g.origin)
                && g.origin.isInputEligible(root) && registry.isCurrent(g.capture, g.origin)
                && registry.controlLifecycle(g.capture, g.origin) == this
                && input.hasCommittedRoot(root) && stampCurrent(g, document);
    }

    private boolean onDrag(UiActionContext context, UiControlEvent.Drag event) {
        checkThread();
        if (binding == null || handling || event.button() != 0) return false;
        handling = true;
        try {
            if (event.phase() == UiControlEvent.Phase.BEGIN) {
                if (gesture != null) return false;
                var origin = context.node();
                var input = runtime.input();
                var state = input.state();
                if (origin == null || state.pressedNode() != origin || state.pressedButton() != 0
                        || state.pressedRegistration() == null) return false;
                var reference = origin.events().get("click");
                if (reference == null || !reference.equals(context.ref().key())) return false;
                var g = new Gesture<T>(origin, state.pressedRegistration(), reference,
                        input.controlFocusEpoch(), input.controlOwnershipEpoch(), event.x(), event.y());
                gesture = g;
                if (!current(g)) return fail(g, STALE);
                var view = binding.readCommands();
                if (!current(g)) return fail(g, STALE);
                if (view == null) return fail(g, UNAVAILABLE);
                if (!view.value().writable()) return fail(g, READ_ONLY);
                if (view.value().editing()) return fail(g, BUSY);
                g.initial = view.value();
                g.bindingId = view.bindingId(); g.sequence = view.acceptedThrough();
                if (g.sequence == Long.MAX_VALUE) return fail(g, UNAVAILABLE);
                var result = send(g, new UiSettingEditCommand.Begin(g.bindingId, g.sequence + 1, g.initial.revision()));
                if (result != BEGUN || !current(g)) return fail(g, result == BEGUN ? CANCELLED : result);
                return preview(g, event);
            }
            var g = gesture;
            if (g == null || context.node() != g.origin) return false;
            if (!current(g)) return fail(g, STALE);
            if (!preview(g, event)) return false;
            if (event.phase() == UiControlEvent.Phase.END) {
                if (!current(g) || g.sequence == Long.MAX_VALUE) return fail(g, STALE);
                if (g.preview == null) return fail(g, NO_PREVIEW);
                var result = send(g, new UiSettingEditCommand.Commit(g.bindingId, g.sequence + 1, g.editId));
                lastResult = result;
                // A synchronous observer may revoke the lease after the sole setter ran. Never retry.
                if (result != COMMITTED) return fail(g, result);
                clear(g);
            }
            return true;
        } catch (RuntimeException | Error failure) {
            var g = gesture;
            if (g != null) fail(g, FAILED);
            throw failure;
        } finally {
            handling = false;
            var g = gesture;
            if (g != null && g.cancelled) clear(g);
        }
    }

    private boolean preview(Gesture<T> g, UiControlEvent.Drag event) {
        var view = binding.readCommands();
        if (!current(g)) return fail(g, STALE);
        if (view == null) return fail(g, UNAVAILABLE);
        if (!view.value().writable()) return fail(g, READ_ONLY);
        if (view.bindingId() != g.bindingId || view.editId() != g.editId || !view.value().editing()
                || view.value().revision() != g.initial.revision() || view.acceptedThrough() != g.sequence) {
            return fail(g, STALE);
        }
        var bounds = g.origin.bounds();
        // Dispatcher supplies an exact final UPDATE before END. Reuse that proposal only at the
        // identical position/bounds, after revalidating the binding and lease above.
        if (event.phase() == UiControlEvent.Phase.END) {
            boolean same = g.previewFrame != null && g.previewFrame.x() == event.x()
                    && g.previewFrame.y() == event.y() && Objects.equals(g.previewFrame.bounds(), bounds);
            // A drop must not resolve a different zone after the final UPDATE (including a miss).
            if (dropProposal != null) return same || fail(g, STALE);
            if (same && g.preview != null) return true;
        }
        if (!Float.isFinite(g.startX) || !Float.isFinite(g.startY)
                || !Float.isFinite(event.x()) || !Float.isFinite(event.y())) return fail(g, INVALID);
        var frame = new Frame(g.initialBounds, bounds, g.startX, g.startY, event.x(), event.y());
        var drop = dropProposal;
        UiDropTarget target = null;
        UiSettingEditCommand.Value value;
        if (drop != null) {
            var sample = drop.at(g.origin, g.initial, frame);
            if (!current(g)) return fail(g, CANCELLED);
            if (sample == null || !sample.target().accepts(runtime, g.origin, frame)) {
                // An absent zone is not a failed transaction. Revoke the old preview once;
                // the existing binding's null Preview clears it without a model write.
                return clearDropPreview(g, frame);
            }
            target = sample.target();
            value = sample.operand();
        } else {
            value = proposal.at(g.initial, frame);
            if (!current(g)) return fail(g, CANCELLED);
            if (value == null) return fail(g, INVALID);
        }
        if (!Objects.equals(value, g.preview)) {
            if (g.sequence == Long.MAX_VALUE) return fail(g, UNAVAILABLE);
            var result = send(g, new UiSettingEditCommand.Preview(g.bindingId, g.sequence + 1, g.editId, value));
            if (result != PREVIEWED || !current(g)) return fail(g, result == PREVIEWED ? CANCELLED : result);
            g.preview = value;
        }
        g.previewFrame = frame;
        g.dropTarget = target;
        return true;
    }

    private boolean clearDropPreview(Gesture<T> g, Frame frame) {
        if (g.preview != null) {
            if (g.sequence == Long.MAX_VALUE) return fail(g, UNAVAILABLE);
            var result = send(g, new UiSettingEditCommand.Preview(g.bindingId, g.sequence + 1, g.editId, null));
            if (result != INVALID || !current(g)) return fail(g, result == INVALID ? CANCELLED : result);
        }
        g.preview = null;
        g.previewFrame = frame;
        g.dropTarget = null;
        lastResult = NO_PREVIEW;
        return true;
    }

    private boolean allowsCommand(UiSettingEditCommand command) {
        var g = gesture;
        if (!handling || pending != command || g == null || !current(g)) return false;
        // Begin must not replace an edit created during a route/owner callback. Do this
        // callback-free check last, immediately before the binding's ordered execution.
        // Commit repeats the route fence inside the binding; no model read is permitted there.
        if (pending != command) return false;
        if (command instanceof UiSettingEditCommand.Begin) return binding.idleForOrderedBegin(g.sequence);
        if (command instanceof UiSettingEditCommand.Commit) {
            var frame = g.previewFrame;
            var operand = g.preview;
            var gate = proposal;
            var drop = dropProposal;
            var target = g.dropTarget;
            var document = runtime;
            var root = document.root();
            // All source-route callbacks ran in current() above. The target gate is the last
            // policy read; afterwards only owner-local identity/geometry stamps are checked.
            return frame != null && operand != null
                    && Objects.equals(frame.bounds(), g.origin.bounds())
                    && (drop != null ? target != null && target.accepts(document, g.origin, frame)
                        : gate != null && gate.allowsCommit(g.origin, g.initial, frame, operand))
                    && stampCurrent(g, document) && document.input().hasCommittedRoot(root)
                    && g.origin.isInputEligible(root) && pending == command && proposal == gate && dropProposal == drop
                    && g.previewFrame == frame && g.preview == operand && g.dropTarget == target
                    && Objects.equals(frame.bounds(), g.origin.bounds());
        }
        return true;
    }

    private void receive(UiSettingEditCommand.Reply next) {
        if (pending != null && next.bindingId() == pending.bindingId() && next.sequence() == pending.sequence()) receipt = next;
    }

    private UiSettingBinding.Result send(Gesture<T> g, UiSettingEditCommand command) {
        var authority = binding;
        if (authority == null || !current(g)) return STALE;
        pending = command; receipt = null;
        try {
            authority.dispatchMountedCommand(runtime.actions(), g.capture, g.origin, command);
        } finally {
            var observed = receipt;
            pending = null; receipt = null;
            // Record an admitted identity even when a model observer synchronously cancelled us.
            if (observed != null && observed.acceptedThrough() == command.sequence()
                    && observed.result() != BUSY && observed.result() != OUT_OF_ORDER) {
                g.sequence = observed.acceptedThrough();
                if (observed.result() == BEGUN) g.editId = observed.editId();
                lastResult = observed.result();
            } else lastResult = observed == null ? STALE : observed.result();
        }
        return lastResult;
    }

    private boolean fail(Gesture<T> g, UiSettingBinding.Result result) {
        lastResult = result;
        g.cancelled = true;
        if (pending == null) clear(g);
        return false;
    }

    private void clear(Gesture<T> g) {
        if (gesture != g) return;
        gesture = null;
        var authority = binding;
        // Cancellation after lost capture must not dispatch through a retired registration or
        // consume a sequence. Abandon only the exact last admitted edit, never a foreign draft.
        if (authority != null && g.editId != 0) authority.abandonCommands(g.sequence, g.editId);
    }

    @Override public void cancel() {
        checkThread();
        var g = gesture;
        if (g == null) return;
        g.cancelled = true;
        if (!handling) { lastResult = CANCELLED; clear(g); }
    }

    @Override public boolean pump() {
        checkThread();
        var g = gesture;
        if (g != null && !handling) {
            // Stationary drags must also drop revoked/read-only/sensitive or stale drafts. This
            // is only on the active path; the binding remains the source of permission truth.
            handling = true;
            try {
                if (!current(g)) fail(g, CANCELLED);
                else {
                    var view = binding.readCommands();
                    if (!current(g)) fail(g, CANCELLED);
                    else if (view == null) fail(g, UNAVAILABLE);
                    else if (!view.value().writable()) fail(g, READ_ONLY);
                    else if (!view.value().editing() || view.editId() != g.editId
                            || view.acceptedThrough() != g.sequence || view.value().revision() != g.initial.revision()) {
                        fail(g, STALE);
                    } else if (g.dropTarget != null && !g.dropTarget.isCurrent(runtime, g.origin)) {
                        // Geometry/identity can change with a stationary pointer. Drop stale zone
                        // references and preview without inventing motion or finding a new zone.
                        clearDropPreview(g, null);
                    }
                }
            } catch (RuntimeException | Error failure) {
                fail(g, FAILED);
                throw failure;
            } finally { handling = false; }
        }
        return gesture != null;
    }

    private void retire() {
        checkThread();
        cancel();
        runtime = null; owner = null; proposal = null; dropProposal = null;
        // The binding belongs to the same retiring scope; it closes its own draft.
        binding = null;
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Controlled drag owner thread required");
    }
}
