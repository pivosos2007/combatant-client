/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Objects;

/**
 * Render-thread queue for deferred resource destruction and borrow release.
 * Resources remain pending until sealed behind a fence covering their last GPU use; regular drains
 * visit sealed batches in submission order. Only terminal teardown may bypass fence completion,
 * after the caller has independently stopped GPU use. The queue is not synchronized and does not
 * deduplicate resources; each accepted entry represents one cleanup obligation. A failed final
 * fence release keeps its empty batch for a later cleanup retry without polling a zero-reference
 * fence wrapper or replaying already attempted resource callbacks.
 */
public final class FrameResourceRetirementQueue {
    private static final Logger LOGGER = LoggerFactory.getLogger("Combatant/RhiRetirement");
    private ArrayDeque<AutoCloseable> pending = new ArrayDeque<>();
    private final ArrayDeque<RetiredFrame> sealed = new ArrayDeque<>();
    private BorrowGroup pendingBorrows;
    private long queued;
    private long closed;
    private long peakBacklog;
    private long fenceBlockedDrains;
    private long budgetExhaustedDrains;
    private long failedCloseAttempts;

    /**
     * Snapshot of cleanup work items, not native object counts or memory usage. A group of borrows
     * occupies one work item. Sealed batches may already have completed on the GPU.
     * @param pendingResources work items not yet associated with a fence
     * @param sealedResources unprocessed work items in sealed batches
     * @param sealedBatches batches retaining a fence reference
     * @param peakBacklog lifetime maximum number of outstanding work items
     * @param fenceBlockedDrains drains that stopped at an incomplete fence
     * @param budgetExhaustedDrains drains that consumed their budget and left sealed work
     * @param failedCloseAttempts work items whose close threw an exception or error
     */
    public record PressureSnapshot(int pendingResources, long sealedResources, int sealedBatches,
                                   long peakBacklog, long fenceBlockedDrains,
                                   long budgetExhaustedDrains, long failedCloseAttempts) {
        public long backlog() { return pendingResources + sealedResources; }
    }

    private record RetiredFrame(Blaze3dFrameFence fence, ArrayDeque<AutoCloseable> resources) {}

    /**
     * Transfers a cleanup obligation to the pending batch without closing the resource.
     * The caller must not submit new GPU work using the retired resource.
     * @param resource the resource or cleanup action to close after sealing and completion; null is ignored
     */
    public void retire(AutoCloseable resource) {
        if (resource == null) return;
        pending.addLast(resource);
        queued++;
        peakBacklog = Math.max(peakBacklog, queued - closed);
    }

    /**
     * Transfers an independent, nonblocking borrow-release obligation to the current pending batch.
     * The queue retains the obligation until the sealed frame fence completes. Borrows share
     * one cleanup work item per seal; queue budgets and pressure count the group, not its pins.
     * A borrow release must not depend on the ordering of other retirements within the frame.
     * @param borrow the non-null release action for an already acquired borrow
     * @throws NullPointerException if borrow is null
     */
    public void retainFrameBorrow(AutoCloseable borrow) {
        Objects.requireNonNull(borrow, "borrow");
        if (pendingBorrows == null) {
            var group = new BorrowGroup();
            group.borrows.addLast(borrow);
            retire(group);
            pendingBorrows = group;
        } else {
            pendingBorrows.borrows.addLast(borrow);
        }
    }

    /** Groups independent borrow releases into one budgeted retirement item. */
    private static final class BorrowGroup implements AutoCloseable {
        private final ArrayDeque<AutoCloseable> borrows = new ArrayDeque<>();

        /**
         * Attempts every queued release, removing it before invocation. Aggregates failures with
         * suppressed exceptions and gives errors precedence over exceptions; failed releases are not retried.
         * @throws Exception if a release fails and no error was raised
         */
        @Override public void close() throws Exception {
            Throwable failure = null;
            while (!borrows.isEmpty()) {
                try {
                    borrows.removeFirst().close();
                } catch (Exception | Error next) {
                    if (next instanceof InterruptedException) Thread.currentThread().interrupt();
                    failure = mergeFailure(failure, next);
                }
            }
            if (failure instanceof Error error) throw error;
            if (failure instanceof Exception exception) throw exception;
        }
    }

    /** Returns whether unsealed cleanup obligations remain, irrespective of already sealed work. */
    public boolean hasPendingRetirements() {
        return !pending.isEmpty();
    }

    /**
     * Associates the pending batch with one retained reference to the supplied frame fence.
     * An empty batch has no effect; subsequent retirements require another seal.
     * @param fence the live fence covering the last GPU submission involving the pending resources
     * @throws NullPointerException if the pending batch is nonempty and the fence is null
     * @throws IllegalStateException if the pending batch is nonempty and the fence is closed
     */
    public void seal(Blaze3dFrameFence fence) {
        if (pending.isEmpty()) return;
        Objects.requireNonNull(fence, "fence");
        var next = new ArrayDeque<AutoCloseable>();
        sealed.addLast(new RetiredFrame(fence.retain(), pending));
        pending = next;
        pendingBorrows = null;
    }

    /**
     * Attempts cleanup in submission order without waiting, stopping at the first incomplete fence
     * or when the budget is exhausted. Ordinary close exceptions are counted and logged; errors and
     * interruption abort the drain after bookkeeping. A failed cleanup item is never invoked again.
     * A retained empty batch retries only its fence release and is never polled through the wrapper.
     * @param budget maximum number of cleanup work items to attempt; nonpositive values do nothing
     * @throws IllegalStateException if cleanup is interrupted, with the interrupt flag restored
     */
    public void drain(int budget) {
        if (budget <= 0) return;
        while (budget > 0 && !sealed.isEmpty()) {
            RetiredFrame frame = sealed.getFirst();
            // An empty retained batch is a pending fence close, not an allocatable GPU frame.
            // Retrying its release must not poll a zero-reference fence wrapper.
            if (!frame.resources().isEmpty() && !frame.fence().isCompleted()) {
                fenceBlockedDrains++;
                return;
            }
            Throwable failure = null;
            while (budget > 0 && !frame.resources().isEmpty()) {
                budget--;
                AutoCloseable resource = frame.resources().removeFirst();
                try {
                    closeOne(resource);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failure = interrupted;
                    break;
                } catch (Exception exception) {
                    LOGGER.error("RHI retirement failed for {}", resource.getClass().getName(), exception);
                    // A grouped borrow release may have restored interruption before throwing another exception.
                    if (Thread.currentThread().isInterrupted()) {
                        failure = new IllegalStateException("RHI retirement interrupted", exception);
                        break;
                    }
                } catch (Error error) {
                    failure = error;
                    break;
                }
            }
            if (frame.resources().isEmpty()) {
                try {
                    frame.fence().release();
                    sealed.removeFirst();
                } catch (RuntimeException | Error next) {
                    // The wrapper retains its native handle at zero references. Keep the empty
                    // batch at the head so a later drain retries cleanup without re-polling it.
                    failure = mergeFailure(failure, next);
                }
            }
            throwFailure(failure);
        }
        if (budget == 0 && !sealed.isEmpty()) budgetExhaustedDrains++;
    }

    /** Attempts one removed work item and counts it as processed even if closure fails. */
    private void closeOne(AutoCloseable resource) throws Exception {
        try {
            resource.close();
        } catch (Exception | Error failure) {
            failedCloseAttempts++;
            throw failure;
        } finally {
            closed++;
        }
    }

    /**
     * Attempts all sealed and pending cleanup work without polling fences. The caller must have
     * quiesced GPU use. Attempts subsequently queued work as well; callbacks must not recursively
     * drain this queue or continually enqueue new work. Independent cleanup failures are aggregated
     * and reported after draining, with errors taking precedence over exceptions. No failed callback
     * is retried and an empty backlog does not establish that physical destruction succeeded.
     * Batches whose final fence release throws remain queued after already closed resources are
     * removed, so a later drain can retry the fence cleanup without replaying resource callbacks.
     * @throws IllegalStateException wrapping a checked cleanup exception
     */
    public void drainAll() {
        Throwable failure = null;
        ArrayDeque<RetiredFrame> failedRelease = new ArrayDeque<>();
        while (!sealed.isEmpty() || !pending.isEmpty()) {
            if (!sealed.isEmpty()) {
                RetiredFrame frame = sealed.removeFirst();
                while (!frame.resources().isEmpty()) {
                    try {
                        closeOne(frame.resources().removeFirst());
                    } catch (Exception | Error next) {
                        if (next instanceof InterruptedException) Thread.currentThread().interrupt();
                        failure = mergeFailure(failure, next);
                    }
                }
                try {
                    frame.fence().release();
                } catch (RuntimeException | Error next) {
                    failure = mergeFailure(failure, next);
                    failedRelease.addLast(frame);
                }
            } else {
                AutoCloseable resource = pending.removeFirst();
                if (resource == pendingBorrows) pendingBorrows = null;
                try {
                    closeOne(resource);
                } catch (Exception | Error next) {
                    if (next instanceof InterruptedException) Thread.currentThread().interrupt();
                    failure = mergeFailure(failure, next);
                }
            }
        }
        sealed.addAll(failedRelease);
        throwFailure(failure);
    }

    /** Preserves the first failure at the highest severity without self-suppression. */
    private static Throwable mergeFailure(Throwable failure, Throwable next) {
        if (failure == null) return next;
        if (failure == next) return failure;
        if (next instanceof Error && !(failure instanceof Error)) {
            next.addSuppressed(failure);
            return next;
        }
        failure.addSuppressed(next);
        return failure;
    }

    private static void throwFailure(Throwable failure) {
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException exception) throw exception;
        if (failure != null) throw new IllegalStateException("RHI retirement cleanup failed", failure);
    }

    /** Returns the cumulative number of accepted cleanup work items, including borrow groups. */
    public long queued() {
        return queued;
    }

    /** Returns the cumulative number of attempted cleanups, including failed attempts. */
    public long closed() {
        return closed;
    }

    /**
     * Returns the number of work items whose callback returned normally, not a count of physical
     * objects confirmed destroyed by the driver. Failed borrow groups count as one failed item.
     */
    public long successfulCloses() {
        return closed - failedCloseAttempts;
    }

    /** Returns the number of unprocessed work items, saturated at {@link Integer#MAX_VALUE}. */
    public int backlog() {
        return (int) Math.min(Integer.MAX_VALUE, queued - closed);
    }

    /**
     * Captures queue pressure between retirement operations on the render thread, without polling fences.
     * @return the detached snapshot of queue counts and cumulative events
     */
    public PressureSnapshot pressureSnapshot() {
        int pendingCount = pending.size();
        return new PressureSnapshot(pendingCount, queued - closed - pendingCount, sealed.size(),
                peakBacklog, fenceBlockedDrains, budgetExhaustedDrains, failedCloseAttempts);
    }
}
