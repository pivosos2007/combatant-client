/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/**
 * Borrowed std140 uniform-buffer range for a native shader slot. The caller owns
 * the backing buffer and must prevent destruction or reuse of the bound bytes
 * while GPU work can still read them. This record neither copies nor retains data.
 *
 * @param binding nonnegative index in the pipeline's native resource namespace
 * @param slice byte range of the backing GPU buffer
 */
public record PipelineUniformBinding(int binding, GpuBufferSlice slice) {
    /**
     * Constructs a logical binding without validating the hardware range or buffer liveness.
     *
     * @throws IllegalArgumentException if the index is negative or the slice is null
     */
    public PipelineUniformBinding {
        if (binding < 0 || slice == null) throw new IllegalArgumentException("Uniform binding/slice");
    }

    /**
     * Checks buffer liveness, offset alignment and the complete byte range against
     * the supplied device limits. This does not validate the native buffer type,
     * shader layout, binding index limit or lifetime after the check.
     *
     * @param alignment required positive offset alignment in bytes
     * @param maxRange maximum permitted binding length in bytes
     * @throws IllegalStateException if the backing buffer is absent or closed
     * @throws IllegalArgumentException if alignment or the byte range is invalid
     */
    public void validateRange(long alignment, long maxRange) {
        var buffer = slice.buffer();
        if (buffer == null || buffer.isClosed()) throw new IllegalStateException("Uniform buffer is unavailable");
        validateRange(slice.offset(), slice.length(), buffer.size(), alignment, maxRange);
    }

    /**
     * Validates a nonempty aligned range without adding offset and length, so even
     * extreme offsets cannot overflow the bounds comparison.
     *
     * @param offset byte offset from the buffer start
     * @param length requested positive byte length
     * @param capacity logical buffer capacity in bytes
     * @param alignment required positive byte alignment of the offset
     * @param maxRange maximum supported byte length of a single uniform binding
     * @throws IllegalArgumentException if any range or alignment constraint is violated
     */
    static void validateRange(long offset, long length, long capacity, long alignment, long maxRange) {
        if (alignment <= 0 || offset < 0 || offset % alignment != 0 || length <= 0
                || length > maxRange || offset > capacity || length > capacity - offset) {
            throw new IllegalArgumentException("Invalid native uniform range: offset=" + offset + " length=" + length
                    + " capacity=" + capacity + " alignment=" + alignment + " maxRange=" + maxRange);
        }
    }
}
