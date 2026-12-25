/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * Logical storage-buffer requirements and allocation policy. The descriptor does not allocate
 * storage or establish initial contents. A usable allocation requires a positive, fixed-size
 * element layout and must fit the selected backend's limits.
 *
 * <p>Vulkan uses submission-local snapshots by default, device-local storage for static
 * uploads, submission-local output slots for GPU-owned buffers, and a single allocation
 * for append-only uploads. OpenGL currently uses one dynamic buffer for all policies;
 * these flags do not impose equivalent upload restrictions in its implementation.
 *
 * @param label diagnostic label; null or blank selects the default label
 * @param elementLayout non-null std430 element layout
 * @param elementCapacity number of elements, normalized to at least one
 * @param access declared shader access; null selects read/write
 * @param indirectSource whether the allocation may source indirect commands
 * @param gpuOwned whether the intended producer is GPU work rather than CPU uploads
 * @param staticUpload whether the intended CPU upload is a single immutable initialization
 * @param appendOnly whether the owner manages nonoverlapping CPU-upload ranges in a stable allocation
 */
public record StorageBufferDescriptor(String label,
                                      Std430StructLayout elementLayout,
                                      int elementCapacity,
                                      StorageAccess access,
                                      boolean indirectSource, boolean gpuOwned, boolean staticUpload,
                                      boolean appendOnly) {
    /**
     * Normalizes defaults and rejects incompatible allocation policies. Layout size and
     * device limits are not validated by this constructor.
     *
     * @throws IllegalArgumentException if the layout is null, static and GPU-owned policies
     *         are combined, or append-only is combined with another policy, indirect usage
     *         or shader access other than read-only
     */
    public StorageBufferDescriptor {
        label = label == null || label.isBlank() ? "combatant-storage-buffer" : label;
        if (elementLayout == null) throw new IllegalArgumentException("elementLayout");
        elementCapacity = Math.max(1, elementCapacity);
        access = access != null ? access : StorageAccess.READ_WRITE;
        if (staticUpload && gpuOwned) throw new IllegalArgumentException("staticUpload and gpuOwned are mutually exclusive");
        if (appendOnly && (staticUpload || gpuOwned || indirectSource || access != StorageAccess.READ_ONLY))
            throw new IllegalArgumentException("Append-only CPU storage must be shader-read-only");
    }

    /**
     * Declares shader-read-only, non-indirect storage whose owner controls range reuse.
     * The owner must wait for GPU completion before overwriting an in-flight range.
     *
     * @param label diagnostic label
     * @param layout fixed-size element layout
     * @param capacity requested element count, normalized to at least one
     * @return the append-only allocation descriptor
     */
    public static StorageBufferDescriptor appendOnly(String label, Std430StructLayout layout, int capacity) {
        return new StorageBufferDescriptor(label, layout, capacity, StorageAccess.READ_ONLY,
                false, false, false, true);
    }

    /**
     * Creates a descriptor with the requested static or GPU-owned policy, without append-only storage.
     * Defaults and validation are those of the canonical constructor.
     */
    public StorageBufferDescriptor(String label, Std430StructLayout layout, int capacity,
                                   StorageAccess access, boolean indirectSource, boolean gpuOwned,
                                   boolean staticUpload) {
        this(label, layout, capacity, access, indirectSource, gpuOwned, staticUpload, false);
    }

    /** Creates a non-static, non-append-only descriptor, optionally GPU-owned. */
    public StorageBufferDescriptor(String label, Std430StructLayout layout,
                                   int capacity, StorageAccess access, boolean indirectSource, boolean gpuOwned) {
        this(label, layout, capacity, access, indirectSource, gpuOwned, false);
    }

    /** Creates a descriptor for ordinary CPU uploads, optionally usable for indirect commands. */
    public StorageBufferDescriptor(String label, Std430StructLayout elementLayout,
                                   int elementCapacity, StorageAccess access, boolean indirectSource) {
        this(label, elementLayout, elementCapacity, access, indirectSource, false);
    }

    /**
     * Returns the logical buffer capacity, in bytes, excluding backend snapshot storage.
     *
     * @return the number of bytes occupied by the declared array of elements
     * @throws IllegalStateException if the element layout has a runtime-sized tail
     */
    public long byteSize() {
        return Math.multiplyExact((long) elementLayout.arrayStride(), elementCapacity);
    }

    /**
     * Checks a CPU upload against the logical buffer capacity without adding the offset
     * and length, which could overflow before a native upload.
     * An empty range at the end of the buffer is valid. This check does not validate
     * backend upload policy, resource lifetime or submission state.
     *
     * @param destinationOffset zero-based byte offset within the logical buffer
     * @param bytes number of source bytes to upload
     * @throws IllegalArgumentException if the offset or length is negative
     * @throws IndexOutOfBoundsException if the range extends beyond the logical capacity
     * @throws IllegalStateException if the element layout has a runtime-sized tail
     */
    public void checkUploadRange(long destinationOffset, long bytes) {
        if (destinationOffset < 0L) throw new IllegalArgumentException("destinationOffset");
        if (bytes < 0L) throw new IllegalArgumentException("bytes");
        long capacity = byteSize();
        if (destinationOffset > capacity || bytes > capacity - destinationOffset) {
            throw new IndexOutOfBoundsException("Storage upload exceeds " + label
                    + ": offset=" + destinationOffset + " bytes=" + bytes + " capacity=" + capacity);
        }
    }
}
