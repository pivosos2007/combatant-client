/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Render-thread staging queue for reusable allocations. Pending allocations cannot be reclaimed
 * until sealed with a fence covering their last submission; sealed batches are reclaimed in FIFO order.
 * The queue transfers allocations to consumers rather than closing them. If releasing the last
 * reference to a batch fence fails, the empty batch remains queued for cleanup on the next
 * reclaim or discard; already transferred allocations are never offered again.
 * @param <T> the allocation type retained until ownership is transferred
 */
public final class FrameFencedReuse<T> {
    private ArrayDeque<T> pending = new ArrayDeque<>();
    private final ArrayDeque<Frame<T>> sealed = new ArrayDeque<>();
    private int size;

    private record Frame<T>(Blaze3dFrameFence fence, ArrayDeque<T> allocations) {}

    /**
     * Transfers an allocation into the unsealed batch; the caller must stop reusing it.
     * The queue does not deduplicate allocations.
     * @param allocation the non-null allocation to defer
     * @throws NullPointerException if allocation is null
     */
    public void defer(T allocation) {
        pending.addLast(Objects.requireNonNull(allocation));
        size++;
    }

    /** Returns whether the queue contains allocations not yet associated with a fence. */
    public boolean hasPending() { return !pending.isEmpty(); }
    /** Returns the number of allocations not yet transferred; excludes empty batches awaiting fence cleanup. */
    public int size() { return size; }

    /**
     * Moves the pending batch behind one retained reference to the submission fence.
     * An empty batch does not acquire a reference.
     * @param fence the live fence covering the last GPU use of every pending allocation
     * @throws NullPointerException if the batch is nonempty and the fence is null
     * @throws IllegalStateException if the batch is nonempty and the fence is closed
     */
    public void seal(Blaze3dFrameFence fence) {
        if (pending.isEmpty()) return;
        var next = new ArrayDeque<T>();
        sealed.addLast(new Frame<>(Objects.requireNonNull(fence).retain(), pending));
        pending = next;
    }

    /**
     * Transfers allocations from completed sealed batches in submission order, stopping at the
     * first incomplete fence without waiting. Unsealed allocations are not published.
     * @param available the consumer accepting ownership; if it throws, the current allocation
     *                  remains queued, so it must not partially accept an allocation before throwing
     * @throws NullPointerException if the consumer is null
     * @throws RuntimeException if a consumer or fence operation fails; an empty batch with a
     *                          failed fence release is retained for cleanup without another poll
     */
    public void reclaim(Consumer<? super T> available) {
        transferSealed(Objects.requireNonNull(available), true);
    }

    /**
     * Transfers sealed allocations followed by unsealed allocations to a retirement consumer
     * without checking GPU completion. The receiving path must fence destruction after the last
     * submission on the same backend.
     * @param retire the consumer accepting ownership; an allocation whose transfer throws remains
     *               queued and may be offered again
     * @throws NullPointerException if the consumer is null
     * @throws RuntimeException if a consumer or fence release fails; subsequent calls resume
     *                          with the unaccepted allocations or retry the failed fence cleanup
     */
    public void discard(Consumer<? super T> retire) {
        Objects.requireNonNull(retire);
        transferSealed(retire, false);
        transfer(pending, retire);
    }

    /** Releases the fence after transferring the batch, preserving empty batches on release failure. */
    private void transferSealed(Consumer<? super T> consumer, boolean completedOnly) {
        while (!sealed.isEmpty()) {
            Frame<T> frame = sealed.getFirst();
            if (!frame.allocations().isEmpty()) {
                if (completedOnly && !frame.fence().isCompleted()) return;
                transfer(frame.allocations(), consumer);
            }
            // A failed final release leaves zero live references. Retry cleanup without polling
            // that fence or transferring the allocations again.
            frame.fence().release();
            sealed.removeFirst();
        }
    }

    /** Removes an allocation only after the consumer returns normally, preserving the unaccepted suffix on failure. */
    private void transfer(ArrayDeque<T> allocations, Consumer<? super T> consumer) {
        while (!allocations.isEmpty()) {
            consumer.accept(allocations.getFirst());
            allocations.removeFirst();
            size--;
        }
    }
}
