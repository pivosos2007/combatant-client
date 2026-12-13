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

/** Owner-thread capability for a group of native scalar property leases. */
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

    /** False after terminal delivery, lease loss detected by publication, or cancellation. */
    public boolean isActive() { requireThread(); return scope != null; }

    /** The terminal receipt remains inspectable after the store handle is released. */
    public Completion completion() { requireThread(); return completion; }

    /** Consumes the terminal notification once; null before termination or after delivery. */
    public Completion pollCompletion() { return pollCompletion(null); }

    Completion pollCompletion(Object owner) {
        requireControlOwner(owner);
        if (completion == null || completionPolled) return null;
        completionPolled = true;
        return completion;
    }

    public ScalarAnimationStore.TimelineFailure failure() { requireThread(); return failure; }

    /** Replaces the caller buffer with admitted occurrences. Insufficient capacity leaves both batches intact. */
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

    /** Explicitly abandons detached marker receipts when the native consumer no longer needs them. */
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

    /** Freeze current outputs or restore all admission bases; never write through a revoked lease. */
    public boolean cancel(boolean restoreBase, long nowNanos) {
        requireThread();
        return scope != null && scope.cancelTimeline(this, restoreBase, nowNanos);
    }

    boolean isCurrent() {
        for (var target : targets) if (!target.isCurrent(this)) return false;
        return true;
    }

    /** Validate the entire batch before any write. No user callbacks are invoked. */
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
