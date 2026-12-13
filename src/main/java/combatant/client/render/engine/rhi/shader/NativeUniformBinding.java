/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/** Borrowed std140 uniform range; the caller owns its GPU lifetime through submission completion. */
public record NativeUniformBinding(int binding, GpuBufferSlice slice) {
    public NativeUniformBinding {
        if (binding < 0 || slice == null) throw new IllegalArgumentException("Uniform binding/slice");
    }

    public void validateRange(long alignment, long maxRange) {
        var buffer = slice.buffer();
        if (buffer == null || buffer.isClosed()) throw new IllegalStateException("Uniform buffer is unavailable");
        validateRange(slice.offset(), slice.length(), buffer.size(), alignment, maxRange);
    }

    static void validateRange(long offset, long length, long capacity, long alignment, long maxRange) {
        if (alignment <= 0 || offset < 0 || offset % alignment != 0 || length <= 0
                || length > maxRange || offset > capacity || length > capacity - offset) {
            throw new IllegalArgumentException("Invalid native uniform range: offset=" + offset + " length=" + length
                    + " capacity=" + capacity + " alignment=" + alignment + " maxRange=" + maxRange);
        }
    }
}
