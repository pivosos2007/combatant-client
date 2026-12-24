/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import java.nio.ByteBuffer;

/**
 * Owned backend storage allocation with logical byte offsets. Use on the owning render
 * backend's recording thread; the interface does not provide synchronization or device
 * migration. Binding or uploading does not transfer ownership to the command.
 * Closing invalidates the handle for further recording, not necessarily the underlying
 * allocation immediately.
 */
public interface RhiStorageBuffer extends AutoCloseable {
    /** Returns the immutable logical allocation requirements, not its physical allocation size. */
    StorageBufferDescriptor descriptor();

    /**
     * Uploads the source's remaining bytes without advancing its position. The range is
     * relative to the logical buffer, not the native allocation or submission slot.
     * An empty source with a valid offset performs no upload.
     *
     * <p>For Vulkan ordinary CPU storage, a nonempty write at offset zero reserves a
     * new snapshot; the first nonempty write can also start a snapshot at a nonzero offset.
     * Later partial writes must belong to the same recording submission. Unwritten bytes
     * are not copied from the preceding snapshot. The caller must finish partial writes
     * before recording consumers of that snapshot. Append-only storage instead requires
     * the caller to prevent overwrites of in-flight ranges. Vulkan static storage requires
     * one complete nonempty upload outside an active render pass, and GPU-owned storage
     * rejects CPU uploads. OpenGL uses subdata updates to a single buffer and does not
     * enforce those Vulkan-specific policy restrictions.
     *
     * @param source non-null source buffer; use direct memory for portable native uploads
     * @param destinationOffset zero-based logical byte offset
     * @throws IllegalArgumentException if the offset is negative, or the backend rejects the source or upload policy
     * @throws IndexOutOfBoundsException if the range exceeds the logical capacity
     * @throws IllegalStateException if the buffer is closed or a backend lifecycle restriction prevents the upload
     */
    void upload(ByteBuffer source, long destinationOffset);

    /**
     * Releases ownership of this buffer. OpenGL deletes its native buffer name; Vulkan
     * queues the allocation for destruction by the encoder. This is not a GPU completion wait.
     * Both native implementations ignore repeated close requests; a failed native release
     * is not guaranteed to be retryable.
     */
    @Override
    void close();
}
