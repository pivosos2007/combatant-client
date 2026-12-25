/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.commands.GpuFence;

/**
 * Shared, reference-counted owner of a GPU submission fence.
 * The render thread holds one initial reference and each consumer retains its own reference until
 * its associated allocations have been reclaimed or transferred to another retirement path.
 * Reference counts and completion state are not synchronized. Releasing the last reference closes
 * the handle without waiting for GPU completion; closure is not evidence of completion.
 */
public final class Blaze3dFrameFence implements AutoCloseable {
    private GpuFence fence;
    private int references = 1;
    private boolean completed;

    /**
     * Takes ownership of a fence with one initial reference.
     * @param fence the fence to close when the last reference is released
     * @throws IllegalArgumentException if the fence is null
     */
    Blaze3dFrameFence(GpuFence fence) {
        if (fence == null) throw new IllegalArgumentException("fence");
        this.fence = fence;
    }

    /**
     * Acquires another reference to this wrapper; the recipient must release it once.
     * @return this wrapper, not a new fence handle
     * @throws IllegalStateException if the last reference has been released
     * @throws ArithmeticException if the reference count would overflow
     */
    public Blaze3dFrameFence retain() {
        return retain(1);
    }

    /**
     * Acquires several references as one operation on the render thread. A refused acquisition
     * leaves the reference count unchanged; each acquired reference must be released separately.
     *
     * @param count positive number of additional references
     * @return this wrapper, not a new fence handle
     * @throws IllegalArgumentException if {@code count} is not positive
     * @throws IllegalStateException if the last reference has been released
     * @throws ArithmeticException if the reference count would overflow
     */
    public Blaze3dFrameFence retain(int count) {
        if (count <= 0) throw new IllegalArgumentException("Reference count must be positive");
        requireReference();
        references = Math.addExact(references, count);
        return this;
    }

    /**
     * Polls the fence with a zero timeout and caches a positive result. The RenderPearl GL and
     * Vulkan implementations return false for an incomplete current submission.
     * @return {@code true} only if GPU completion has been observed
     * @throws IllegalStateException if no live reference remains
     */
    public boolean isCompleted() {
        requireReference();
        if (completed) return true;
        completed = fence.awaitCompletion(0L);
        return completed;
    }

    /**
     * Releases one reference, closing the underlying fence when the count reaches zero.
     * Calls after successful closure have no effect. If underlying closure throws, the count
     * remains zero and the handle is kept for a subsequent cleanup attempt. No consumer may
     * retain or poll the wrapper in that state.
     */
    public void release() {
        if (references > 0) references--;
        if (references == 0 && fence != null) {
            fence.close();
            fence = null;
        }
    }

    /**
     * Closes an exclusively owned fence or retries cleanup of a released fence. Shared owners
     * must use {@link #release()} for their own references. A successful close is idempotent.
     * @throws IllegalStateException if more than one live reference remains
     */
    @Override
    public void close() {
        if (references > 1) throw new IllegalStateException("Cannot close a shared frame fence");
        release();
    }

    private void requireReference() {
        if (references == 0) throw new IllegalStateException("Frame fence has no live reference");
    }
}
