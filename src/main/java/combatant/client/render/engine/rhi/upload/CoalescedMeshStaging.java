/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import java.nio.ByteBuffer;
import java.util.function.BiConsumer;

/**
 * Gathers monotonically allocated arena ranges into one contiguous direct staging upload.
 * The source is copied immediately because MeshBuilder storage may be reused before GPU submission.
 * The staging allocation grows with the pending range, not with the entire GPU arena capacity.
 * Gaps between non-adjacent ranges are included in the uploaded span and are not initialized by this
 * class, so draw reservations must never address those padding bytes. Staging state is confined to
 * one render-thread owner; no direct storage disposal is provided.
 */
final class CoalescedMeshStaging {
    private static final int INITIAL_CAPACITY = 64 * 1024;

    private ByteBuffer storage;
    private int firstOffset = -1;
    private int endOffset;

    /**
     * Copies one monotonic, non-overlapping byte range into direct staging storage.
     *
     * @param offset nonnegative destination byte offset in the owning arena buffer
     * @param bytes positive source length; must match {@code source.remaining()}
     * @param source borrowed source bytes; consumed from its current position via a duplicate
     * @throws IllegalArgumentException if bounds, length, overflow or source remaining bytes are invalid
     * @throws IllegalStateException if the range overlaps or precedes already pending ranges
     */
    void append(int offset, int bytes, ByteBuffer source) {
        if (offset < 0 || bytes <= 0 || source == null || source.remaining() != bytes
                || offset > Integer.MAX_VALUE - bytes) {
            throw new IllegalArgumentException("Invalid staged mesh upload range");
        }
        int base = firstOffset < 0 ? offset : firstOffset;
        if (hasPending() && offset < endOffset) {
            throw new IllegalStateException("Mesh arena staging ranges must be monotonic and non-overlapping");
        }
        int required = offset + bytes - base;
        ensureCapacity(required);
        if (firstOffset < 0) {
            firstOffset = offset;
        }
        ByteBuffer destination = storage.duplicate();
        destination.position(offset - firstOffset);
        destination.put(source.duplicate());
        endOffset = offset + bytes;
    }

    /** @return whether any staged range awaits a drain */
    boolean hasPending() {
        return firstOffset >= 0;
    }

    /** Discards pending ranges without touching the backing direct buffer capacity. */
    void clear() {
        firstOffset = -1;
        endOffset = 0;
    }

    /**
     * Emits at most one upload spanning from the first pending offset through the last pending end,
     * always clearing pending state in {@code finally} even if the upload consumer throws. The
     * supplied buffer is a borrowed view over staging storage; consumers must copy it synchronously.
     *
     * @param upload consumer receiving the arena start offset and contiguous staged bytes
     * @return the number of write calls emitted, zero or one
     */
    int drain(BiConsumer<Integer, ByteBuffer> upload) {
        if (!hasPending()) return 0;
        int start = firstOffset;
        int length = endOffset - start;
        ByteBuffer contents = storage.duplicate();
        contents.position(0);
        contents.limit(length);
        try {
            upload.accept(start, contents);
            return 1;
        } finally {
            clear();
        }
    }

    /**
     * Grows direct storage to at least {@code required} bytes and copies the used prefix. Existing
     * references to the previous buffer, including an in-progress drain view, become stale after growth.
     */
    private void ensureCapacity(int required) {
        if (storage != null && storage.capacity() >= required) return;
        int capacity = storage == null ? INITIAL_CAPACITY : storage.capacity();
        while (capacity < required) {
            capacity = capacity > Integer.MAX_VALUE / 2 ? required : capacity * 2;
        }
        ByteBuffer expanded = ByteBuffer.allocateDirect(capacity);
        if (storage != null && hasPending()) {
            ByteBuffer previous = storage.duplicate();
            previous.clear();
            previous.limit(endOffset - firstOffset);
            expanded.put(previous);
        }
        storage = expanded;
    }
}
