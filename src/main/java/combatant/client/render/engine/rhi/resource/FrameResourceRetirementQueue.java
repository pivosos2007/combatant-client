/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;

import java.util.ArrayDeque;
import java.util.Objects;

/**
 * Render-thread retirement queue. Resources become reclaimable only after the
 * shared fence for their last submission has completed.
 */
public final class FrameResourceRetirementQueue {
    private ArrayDeque<AutoCloseable> pending = new ArrayDeque<>();
    private final ArrayDeque<RetiredFrame> sealed = new ArrayDeque<>();
    private BorrowGroup pendingBorrows;
    private long queued;
    private long closed;
    private long peakBacklog;
    private long fenceBlockedDrains;
    private long budgetExhaustedDrains;
    private long failedCloseAttempts;

    /** Current queue counts and lifetime high-water/event counters. Sealed fences may already be signaled. */
    public record PressureSnapshot(int pendingResources, long sealedResources, int sealedBatches,
                                   long peakBacklog, long fenceBlockedDrains,
                                   long budgetExhaustedDrains, long failedCloseAttempts) {
        public long backlog() { return pendingResources + sealedResources; }
    }

    private record RetiredFrame(Blaze3dFrameFence fence, ArrayDeque<AutoCloseable> resources) {}

    public void retire(AutoCloseable resource) {
        if (resource == null) return;
        pending.addLast(resource);
        queued++;
        peakBacklog = Math.max(peakBacklog, queued - closed);
    }

    /**
     * Releases an independent, nonblocking borrow after the current frame fence. Borrows share
     * one cleanup work item per seal; queue budgets and pressure count the group, not its pins.
     * A borrow release must not depend on the ordering of other retirements within the frame.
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

    private static final class BorrowGroup implements AutoCloseable {
        private final ArrayDeque<AutoCloseable> borrows = new ArrayDeque<>();

        @Override public void close() throws Exception {
            Throwable failure = null;
            while (!borrows.isEmpty()) {
                try {
                    borrows.removeFirst().close();
                } catch (Exception | Error next) {
                    if (failure == null) failure = next;
                    else if (next instanceof Error && !(failure instanceof Error)) {
                        next.addSuppressed(failure);
                        failure = next;
                    } else if (failure != next) failure.addSuppressed(next);
                }
            }
            if (failure instanceof Error error) throw error;
            if (failure instanceof Exception exception) throw exception;
        }
    }

    /** Whether the next presentation must seal newly retired resources. */
    public boolean hasPendingRetirements() {
        return !pending.isEmpty();
    }

    /** Transfers the pending prefix to one retained reference of the shared frame fence. */
    public void seal(Blaze3dFrameFence fence) {
        if (pending.isEmpty()) return;
        Objects.requireNonNull(fence, "fence");
        var next = new ArrayDeque<AutoCloseable>();
        sealed.addLast(new RetiredFrame(fence.retain(), pending));
        pending = next;
        pendingBorrows = null;
    }

    /** Reclaims completed resources in submission order, without waiting on the GPU. */
    public void drain(int budget) {
        if (budget <= 0) return;
        drainSealed(budget, true);
    }

    private void drainSealed(int budget, boolean requireCompletion) {
        while (budget > 0 && !sealed.isEmpty()) {
            RetiredFrame frame = sealed.getFirst();
            if (requireCompletion && !frame.fence().isCompleted()) {
                fenceBlockedDrains++;
                return;
            }
            try {
                while (budget > 0 && !frame.resources().isEmpty()) {
                    budget--;
                    closeOne(frame.resources().removeFirst());
                }
            } finally {
                if (frame.resources().isEmpty()) {
                    sealed.removeFirst();
                    frame.fence().release();
                }
            }
        }
        if (requireCompletion && budget == 0 && !sealed.isEmpty()) budgetExhaustedDrains++;
    }

    private void closeOne(AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception ignored) {
            failedCloseAttempts++;
        } catch (Error failure) {
            failedCloseAttempts++;
            throw failure;
        } finally {
            closed++;
        }
    }

    /** Backend teardown only: caller must have stopped GPU use of these resources. */
    public void drainAll() {
        drainSealed(Integer.MAX_VALUE, false);
        while (!pending.isEmpty()) {
            AutoCloseable resource = pending.removeFirst();
            if (resource == pendingBorrows) pendingBorrows = null;
            closeOne(resource);
        }
    }

    public long queued() {
        return queued;
    }

    public long closed() {
        return closed;
    }

    public int backlog() {
        return (int) Math.min(Integer.MAX_VALUE, queued - closed);
    }

    /** Render-thread snapshot between retirement operations; never polls a GPU fence.
     * Budget exhaustion counts only drains that consume their budget and leave sealed work.
     * It does not imply the remaining fences have completed.
     */
    public PressureSnapshot pressureSnapshot() {
        int pendingCount = pending.size();
        return new PressureSnapshot(pendingCount, queued - closed - pendingCount, sealed.size(),
                peakBacklog, fenceBlockedDrains, budgetExhaustedDrains, failedCloseAttempts);
    }
}
