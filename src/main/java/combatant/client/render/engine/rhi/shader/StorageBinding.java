/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * A nonempty logical byte range of a borrowed storage buffer at a shader resource slot.
 *
 * <p>Construction normalizes the range to the allocation described by the buffer. It neither
 * retains the native allocation nor submits GPU work. The caller must keep the buffer valid
 * through submission and observe its backend-specific in-flight lifetime requirements.
 * Device offset alignment, maximum bindable range and shader-slot access constraints are
 * subject to backend and device rules; this record does not validate those constraints.
 * Append-only allocations admit only shader-read access, even if a pipeline slot is writable.
 *
 * @param binding nonnegative shader resource binding index
 * @param buffer borrowed storage buffer; must not be null
 * @param offset logical byte offset, clamped to zero if negative; must be below buffer capacity
 * @param size requested byte count, capped at the remaining capacity; a nonpositive request
 *             selects all remaining bytes, not an empty binding
 * @param access requested shader access, or null to use the buffer descriptor's access;
 *               append-only buffers require read-only access
 */
public record StorageBinding(int binding,
                             RhiStorageBuffer buffer,
                             long offset,
                             long size,
                             StorageAccess access) {
    /**
     * Normalizes the range and selects its access mode without allocating GPU resources.
     *
     * @throws IllegalArgumentException if the slot is negative, the buffer is null or no
     *                                  positive byte range remains at the normalized offset,
     *                                  or writable access is requested for append-only storage
     */
    public StorageBinding {
        if (binding < 0) throw new IllegalArgumentException("binding");
        if (buffer == null) throw new IllegalArgumentException("buffer");
        StorageBufferDescriptor descriptor = buffer.descriptor();
        offset = Math.max(0L, offset);
        long capacity = descriptor.byteSize();
        // A zero range is rejected by Vulkan and skipped by OpenGL; neither binds storage.
        if (offset >= capacity)
            throw new IllegalArgumentException("Storage binding offset leaves no bytes: offset="
                    + offset + " capacity=" + capacity);
        long remaining = capacity - offset;
        size = size <= 0L ? remaining : Math.min(size, remaining);
        access = access != null ? access : descriptor.access();
        if (descriptor.appendOnly() && access.writable()) {
            throw new IllegalArgumentException("Append-only storage binding must be read-only: " + descriptor.label());
        }
    }
}
