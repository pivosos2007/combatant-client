/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.runtime.animation.storage.ScalarAnimationStore;
import combatant.client.runtime.animation.storage.AnimationMemoryBudget;
import combatant.client.runtime.animation.timeline.ScalarTimeline;
import combatant.client.runtime.animation.timeline.TimelineMarkerBuffer;
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;

import java.util.Objects;
import java.lang.ref.Cleaner;
import java.lang.ref.Reference;

/**
 * Owner-thread capability for a group of native scalar property leases sharing one playback.
 * The document motion scope advances the clock and publishes outputs; this capability does not
 * own the clock. Retirement releases the leases and drops the playback and target references.
 * A detached terminal receipt can outlive that playback, including budgeted undrained markers.
 * Receipt consumption is exclusive: when registered with a control session, direct native
 * polling and marker consumption are rejected until that session releases control.
 */
public final class UiFloatTimeline {
    /** Target order corresponds to the compiled timeline's local output indices. */
    public record Target(UiNode node, String property) {
        public Target { Objects.requireNonNull(node); Objects.requireNonNull(property); }
    }

    /** Terminal reasons distinguish natural completion, policy and lease retirement. */
    public enum Completion { FINISHED, CANCELLED, REVOKED, REDUCED_MOTION, FAILED }

    private static final Cleaner ABANDONED_RECEIPTS = Cleaner.create();
    private final Thread ownerThread = Thread.currentThread();
    private final AnimationMemoryBudget.Reservation reservation;
    private final Cleaner.Cleanable reservationCleanup;
    private final long markerBytes;
    private Completion completion;
    private boolean completionPolled;
    private Object controlOwner;
    private TimelineMarkerBuffer terminalMarkers;
    private ScalarAnimationStore.TimelineFailure failure;
    UiMotionScope scope;
    ScalarTimeline timeline;
    TimelineOutputBindings routing;
    long activationRevision;
    ScalarAnimationStore.Handle handle;
    UiAnimatedFloatTarget[] targets;
    float[] base, output;

    UiFloatTimeline(UiMotionScope scope, int count, int markerCapacity, long scratchBytes, AnimationMemoryBudget budget) {
        this.scope = scope;
        if (count < 1 || count > 256 || markerCapacity < 0 || markerCapacity > 65536 || scratchBytes < 0)
            throw new IllegalArgumentException("Invalid UI timeline capacity");
        markerBytes = 256L + 24L * markerCapacity;
        reservation = budget.reserve(Math.addExact(2048L + 160L * count + markerBytes, scratchBytes));
        try {
            targets = new UiAnimatedFloatTarget[count];
            base = new float[count];
            output = new float[count];
            // Action captures only the reservation, never this capability. Explicit drains/retirement
            // release immediately; Cleaner is a last-resort fallback for abandoned detached receipts.
            reservationCleanup = ABANDONED_RECEIPTS.register(this, reservation::close);
        } catch (RuntimeException | Error failure) {
            reservation.close();
            throw failure;
        }
    }

    /**
     * @return whether the capability remains attached to its motion scope; this does not poll
     *         the store or proactively detect a revoked property lease
     */
    public boolean isActive() { requireThread(); return scope != null; }

    /** @return terminal reason, or null until retirement; inspection does not consume it */
    public Completion completion() { requireThread(); return completion; }

    /**
     * Consumes the terminal notification once, independently of marker consumption.
     * @return terminal reason, or null before retirement or after prior delivery
     * @throws IllegalStateException outside the owner thread or while a session owns the receipts
     */
    public Completion pollCompletion() { return pollCompletion(null); }

    Completion pollCompletion(Object owner) {
        requireControlOwner(owner);
        if (completion == null || completionPolled) return null;
        completionPolled = true;
        return completion;
    }

    /** @return retained store failure detail when available, otherwise null; does not consume it */
    public ScalarAnimationStore.TimelineFailure failure() { requireThread(); return failure; }

    /**
     * Replaces the caller buffer with admitted occurrences, consuming the source batch on success.
     * Insufficient capacity leaves both batches intact. A revoked active group is retired instead
     * of returning stale occurrences. A detached batch releases its remaining budget on drain.
     *
     * @param destination caller-owned marker buffer
     * @return number of occurrences delivered; zero clears the destination when no batch exists
     * @throws IllegalStateException outside the owner thread or while a session owns the receipts
     */
    public int drainMarkers(TimelineMarkerBuffer destination) { return drainMarkers(null, destination); }

    int drainMarkers(Object owner, TimelineMarkerBuffer destination) {
        requireControlOwner(owner);
        Objects.requireNonNull(destination);
        if (scope != null) return scope.drainTimelineMarkers(this, destination);
        if (terminalMarkers == null) { destination.clear(); return 0; }
        int count = terminalMarkers.drainTo(destination);
        terminalMarkers = null;
        reservationCleanup.clean();
        return count;
    }

    void retainMarkers(TimelineMarkerBuffer markers) { terminalMarkers = markers; }

    /**
     * Discards detached markers and releases their remaining reservation without consuming the
     * completion reason. Explicit discard or drain avoids relying on eventual Cleaner execution.
     * @throws IllegalStateException if playback is active, a session owns receipts, or the thread differs
     */
    public void discardTerminalMarkers() {
        requireControlOwner(null);
        if (scope != null) throw new IllegalStateException("Timeline is still active");
        terminalMarkers = null;
        reservationCleanup.clean();
    }

    int pendingMarkers(Object owner) {
        requireControlOwner(owner);
        if (scope != null) return scope.pendingTimelineMarkers(this);
        return terminalMarkers == null ? 0 : terminalMarkers.size();
    }

    void claimControl(Object owner) {
        requireThread();
        Objects.requireNonNull(owner);
        if (controlOwner != null) throw new IllegalStateException("Timeline already has a receipt consumer");
        controlOwner = owner;
    }

    void releaseControl(Object owner) {
        requireControlOwner(owner);
        controlOwner = null;
    }

    private void requireControlOwner(Object owner) {
        requireThread();
        if (controlOwner != owner) throw new IllegalStateException("Timeline receipt consumer mismatch");
    }

    void requireControlBoundary() {
        requireThread();
        if (scope != null) scope.requireControlBoundary();
    }

    void requireThread() {
        if (Thread.currentThread() != ownerThread) throw new IllegalStateException("UI timeline owner thread required");
    }

    boolean reducedMotion() {
        for (var target : targets) if (target.reducedMotion()) return true;
        return false;
    }

    void sampleReducedEndpoint() {
        // Infinite playback has no terminal endpoint. Its last accepted output is kept.
        if (!timeline.timing().infinite()) {
            routing.sampleInto(timeline, timeline.timing().endNanos(), base, 0, output, 0, routing.newScratch());
        }
    }

    /**
     * Advances to the supplied boundary before cancelling; playback may finish or be revoked
     * during that advance. A live group keeps its last accepted outputs or restores all admission
     * bases, then releases every writer. Cancellation does not retain pending marker receipts.
     *
     * @param restoreBase whether to restore admission values instead of freezing outputs
     * @param nowNanos timestamp in the motion scope's source clock, in nanoseconds
     * @return whether a still-current group was cancelled
     * @throws IllegalStateException outside the owner thread or when active playback is inside paint
     */
    public boolean cancel(boolean restoreBase, long nowNanos) {
        requireThread();
        return scope != null && scope.cancelTimeline(this, restoreBase, nowNanos);
    }

    boolean isCurrent() {
        for (var target : targets) if (!target.isCurrent(this)) return false;
        return true;
    }

    /**
     * Checks every writer and rejects infinite outputs before the first property write. NaN
     * represents a non-contributing output and restores that target's admission value.
     * This is preflight, not rollback of earlier writes if a later mutation unexpectedly throws.
     * No user callbacks are invoked by this publication path.
     * @return false on a stale writer, otherwise true after publishing all outputs
     */
    boolean publish() {
        if (!isCurrent()) return false;
        for (float value : output) {
            if (Float.isInfinite(value)) throw new IllegalArgumentException("Non-finite timeline output");
        }
        for (int i = 0; i < targets.length; i++) {
            targets[i].publish(this, Float.isNaN(output[i]) ? base[i] : output[i]);
        }
        return true;
    }

    /**
     * Detaches a terminal capability after the scope has handled the store activation. Releases
     * the full budget unless a marker batch has been retained, in which case only its reservation
     * survives until drain, discard or Cleaner fallback. The caller owns retirement ordering.
     */
    void retire(Completion reason, ScalarAnimationStore.TimelineFailure failure) {
        for (var target : targets) if (target != null) target.release(this);
        completion = reason;
        this.failure = failure;
        scope = null;
        handle = null;
        targets = null;
        base = output = null;
        timeline = null;
        routing = null;
        if (terminalMarkers == null) reservationCleanup.clean();
        else reservation.shrink(reservation.bytes() - markerBytes);
        Reference.reachabilityFence(this);
    }
}
