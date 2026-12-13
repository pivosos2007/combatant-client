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

/** Render-thread ownership of frame allocations until the shared submission fence completes. */
public final class FrameFencedReuse<T> {
    private ArrayDeque<T> pending = new ArrayDeque<>();
    private final ArrayDeque<Frame<T>> sealed = new ArrayDeque<>();
    private int size;

    private record Frame<T>(Blaze3dFrameFence fence, ArrayDeque<T> allocations) {}

    public void defer(T allocation) {
        pending.addLast(Objects.requireNonNull(allocation));
        size++;
    }

    public boolean hasPending() { return !pending.isEmpty(); }
    public int size() { return size; }

    public void seal(Blaze3dFrameFence fence) {
        if (pending.isEmpty()) return;
        var next = new ArrayDeque<T>();
        sealed.addLast(new Frame<>(Objects.requireNonNull(fence).retain(), pending));
        pending = next;
    }

    /** Publishes only completed allocations, in submission order, without waiting. */
    public void reclaim(Consumer<? super T> available) {
        transferSealed(Objects.requireNonNull(available), true);
    }

    /** Transfers ownership to the caller's retirement path, not to an immediate GPU destructor.
     * That path must fence destruction after the last submission on the same backend.
     */
    public void discard(Consumer<? super T> retire) {
        Objects.requireNonNull(retire);
        transferSealed(retire, false);
        transfer(pending, retire);
    }

    private void transferSealed(Consumer<? super T> consumer, boolean completedOnly) {
        while (!sealed.isEmpty()) {
            Frame<T> frame = sealed.getFirst();
            if (completedOnly && !frame.fence().isCompleted()) return;
            transfer(frame.allocations(), consumer);
            sealed.removeFirst();
            frame.fence().release();
        }
    }

    private void transfer(ArrayDeque<T> allocations, Consumer<? super T> consumer) {
        while (!allocations.isEmpty()) {
            consumer.accept(allocations.getFirst());
            allocations.removeFirst();
            size--;
        }
    }
}
