/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import combatant.client.render.engine.rhi.MeshValidity;
import combatant.client.render.engine.rhi.RhiDrawSupport;
import combatant.client.render.engine.rhi.RhiStats;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Backend-owned dynamic mesh arena.
 * <p>
 * A frame can use several arenas. Persistent arenas are reused after their frame fence completes. Spill arenas
 * are allocated only when persistent arenas are exhausted or a single mesh is larger than the configured ring.
 * Each arena exposes one {@link MeshValidity} probe shared by its borrowed handles. A rejected write, mapping
 * close or staged upload invalidates the probe and discards pending staged ranges so handles from the arena
 * cannot pass validation; the arena can be reset only after its frame fence completes. Completion is latched
 * before fence release: if the final native close fails, cleanup is retried without polling the zero-reference
 * wrapper or reusing the arena until the release succeeds.
 */
final class Blaze3dMeshArena implements PendingMeshFlushTarget, AutoCloseable {
    private final String name;
    private final RhiStats stats;
    private final boolean persistent;
    private final int vertexCapacity;
    private final int indexCapacity;
    private final GpuBuffer vertexBuffer;
    private final GpuBuffer indexBuffer;
    private final boolean persistentMappedWrites;
    private final UploadValidity uploadValidity = new UploadValidity();
    // BufferSubData uploads can be consolidated across all meshes submitted before the next draw.
    private static final boolean COALESCE_SUBDATA = Boolean.parseBoolean(
            System.getProperty("combatant.rhi.coalesceSubData", "true"));
    private CoalescedMeshStaging stagedVertices;
    private CoalescedMeshStaging stagedIndices;

    private int vertexCursor;
    private int indexCursor;
    /** Write mappings kept open across uploads; closed (flushed + unmapped) by {@link DynamicMeshWrites}. */
    private @Nullable GpuBufferSlice.MappedView vertexMapping;
    private @Nullable GpuBufferSlice.MappedView indexMapping;
    boolean trackedForFlush;
    private boolean usedThisFrame;
    private @Nullable Blaze3dFrameFence fence;
    private boolean fenceCompletionObserved;

    Blaze3dMeshArena(String name, int vertexCapacity, int indexCapacity, boolean persistent,
                     boolean persistentMappedWrites, RhiStats stats) {
        this.name = name;
        this.stats = stats;
        this.persistent = persistent;
        this.vertexCapacity = vertexCapacity;
        this.indexCapacity = indexCapacity;
        this.persistentMappedWrites = persistentMappedWrites;
        // Without persistent mapping (Sodium 0.9.2 turns ARB_buffer_storage off on NVIDIA and old
        // Intel) uploads go through CommandEncoder.writeToBuffer, which demands USAGE_COPY_DST.
        int writeUsage = persistentMappedWrites ? GpuBuffer.USAGE_MAP_WRITE : GpuBuffer.USAGE_COPY_DST;
        GpuBuffer createdVertexBuffer = RenderSystem.getDevice().createBuffer(named(name, " vertices"),
                writeUsage | GpuBuffer.USAGE_VERTEX, vertexCapacity);
        try {
            this.indexBuffer = RenderSystem.getDevice().createBuffer(named(name, " indices"),
                    writeUsage | GpuBuffer.USAGE_INDEX, indexCapacity);
        } catch (Throwable t) {
            if (!createdVertexBuffer.isClosed()) {
                try {
                    createdVertexBuffer.close();
                } catch (Throwable suppressed) {
                    t.addSuppressed(suppressed);
                }
            }
            throw t;
        }
        this.vertexBuffer = createdVertexBuffer;
    }

    /** Test seam accepting borrowed buffers without touching the render device. */
    Blaze3dMeshArena(String name, int vertexCapacity, int indexCapacity, boolean persistent,
                     boolean persistentMappedWrites, RhiStats stats,
                     GpuBuffer vertexBuffer, GpuBuffer indexBuffer) {
        this.name = Objects.requireNonNull(name, "name");
        this.stats = Objects.requireNonNull(stats, "stats");
        this.persistent = persistent;
        this.vertexCapacity = vertexCapacity;
        this.indexCapacity = indexCapacity;
        this.persistentMappedWrites = persistentMappedWrites;
        this.vertexBuffer = Objects.requireNonNull(vertexBuffer, "vertexBuffer");
        this.indexBuffer = Objects.requireNonNull(indexBuffer, "indexBuffer");
    }

    @Override
    public boolean isTrackedForFlush() {
        return trackedForFlush;
    }

    @Override
    public void setTrackedForFlush(boolean tracked) {
        this.trackedForFlush = tracked;
    }

    private static Supplier<String> named(String name, String suffix) {
        return () -> name + suffix;
    }

    private void write(String owner, GpuBufferSlice slice, ByteBuffer src, int expectedBytes, @Nullable CommandEncoder encoder) {
        if (src == null) {
            throw new IllegalArgumentException(owner + ": source buffer is null");
        }
        if (src.remaining() != expectedBytes) {
            throw new IllegalStateException(owner + ": source byte count mismatch: expected=" + expectedBytes
                    + ", remaining=" + src.remaining());
        }

        if (!persistentMappedWrites) {
            if (encoder == null) {
                throw new IllegalStateException(owner + ": non-persistent upload requires a Blaze3D CommandEncoder");
            }
            // Blaze3D's GL backend lowers this to DirectStateAccess.bufferSubData(). Avoid a
            // Combatant-specific map/unmap fallback when Mojang already owns the efficient path.
            encoder.writeToBuffer(slice, src.duplicate());
            return;
        }

        try (GpuBufferSlice.MappedView view = slice.map(false, true)) {
            ByteBuffer dst = view.data();
            if (dst.remaining() < expectedBytes) {
                throw new IllegalStateException(owner + ": mapped destination is smaller than upload: dstRemaining="
                        + dst.remaining() + ", expected=" + expectedBytes);
            }
            dst.put(src.duplicate());
        }
    }

    /**
     * Aligns to an arbitrary positive byte boundary. Bit-mask alignment is invalid for
     * non-power-of-two vertex strides such as 20, 44, or 60 bytes.
     */
    private static int align(int value, int alignment) {
        if (alignment <= 1) return value;
        int remainder = value % alignment;
        return remainder == 0 ? value : value + alignment - remainder;
    }

    GpuBuffer vertexBuffer() {
        return vertexBuffer;
    }

    GpuBuffer indexBuffer() {
        return indexBuffer;
    }

    /** @return shared liveness probe consulted by handles allocated from this arena */
    MeshValidity uploadValidity() {
        return uploadValidity;
    }

    /** Records that this arena's upload state must not be admitted or reused until frame reset. */
    private void invalidateUploads() {
        uploadValidity.invalidate();
    }

    private boolean uploadsValid() {
        return uploadValidity.isValid();
    }

    int vertexCapacity() {
        return vertexCapacity;
    }

    int indexCapacity() {
        return indexCapacity;
    }

    boolean persistent() {
        return persistent;
    }

    boolean persistentMappedWrites() {
        return persistentMappedWrites;
    }

    int vertexUsedBytes() {
        return vertexCursor;
    }

    int indexUsedBytes() {
        return indexCursor;
    }

    boolean usedThisFrame() {
        return usedThisFrame;
    }

    boolean isRetired() {
        return fence != null;
    }

    boolean reclaimIfComplete() {
        if (fence == null) return true;
        if (!fenceCompletionObserved) {
            if (!fence.isCompleted()) return false;
            fenceCompletionObserved = true;
        }
        // If the final native close fails, keep the wrapper for cleanup retry and skip
        // polling it again: a zero-reference wrapper rejects isCompleted().
        fence.release();
        fence = null;
        resetForFrame();
        return true;
    }

    boolean canStartFrame() {
        return uploadsValid() && !usedThisFrame && reclaimIfComplete();
    }

    void resetForFrame() {
        vertexCursor = 0;
        indexCursor = 0;
        usedThisFrame = false;
        fenceCompletionObserved = false;
        uploadValidity.reset();
    }

    boolean canAllocate(int vertexBytes, int indexBytes, int vertexStride) {
        validateRequest(vertexBytes, indexBytes, vertexStride);
        if (!uploadsValid()) return false;
        int alignedVertexCursor = align(vertexCursor, Math.max(4, vertexStride));
        int alignedIndexCursor = align(indexCursor, Integer.BYTES);
        return alignedVertexCursor + vertexBytes <= vertexCapacity && alignedIndexCursor + indexBytes <= indexCapacity;
    }

    Blaze3dMeshAllocation allocate(int vertexBytes, int indexBytes, int vertexStride) {
        validateRequest(vertexBytes, indexBytes, vertexStride);
        if (!uploadsValid()) {
            throw new IllegalStateException("Dynamic mesh arena upload failed; arena requires frame retirement: " + name);
        }
        int alignedVertexCursor = align(vertexCursor, Math.max(4, vertexStride));
        int alignedIndexCursor = align(indexCursor, Integer.BYTES);
        if (alignedVertexCursor + vertexBytes > vertexCapacity || alignedIndexCursor + indexBytes > indexCapacity) {
            throw new IllegalStateException("Dynamic mesh arena overflow: " + name
                    + ", vertexCursor=" + vertexCursor
                    + ", alignedVertexCursor=" + alignedVertexCursor
                    + ", vertexBytes=" + vertexBytes
                    + ", vertexCapacity=" + vertexCapacity
                    + ", indexCursor=" + indexCursor
                    + ", alignedIndexCursor=" + alignedIndexCursor
                    + ", indexBytes=" + indexBytes
                    + ", indexCapacity=" + indexCapacity
                    + ", stride=" + vertexStride);
        }

        vertexCursor = align(alignedVertexCursor + vertexBytes, 16);
        indexCursor = align(alignedIndexCursor + indexBytes, Integer.BYTES);
        usedThisFrame = true;

        return new Blaze3dMeshAllocation(
                this,
                alignedVertexCursor,
                alignedIndexCursor,
                vertexBytes,
                indexBytes,
                Blaze3dMeshAllocation.baseVertex(alignedVertexCursor, vertexStride)
        );
    }

    private void validateRequest(int vertexBytes, int indexBytes, int vertexStride) {
        if (vertexStride <= 0) {
            throw new IllegalArgumentException("Invalid dynamic mesh vertex stride: " + vertexStride + " in " + name);
        }
        if (vertexBytes <= 0 || indexBytes <= 0) {
            throw new IllegalArgumentException("Invalid dynamic mesh upload request in " + name
                    + ": vertexBytes=" + vertexBytes + ", indexBytes=" + indexBytes + ", stride=" + vertexStride);
        }
        if (vertexBytes % vertexStride != 0) {
            throw new IllegalStateException("Dynamic mesh vertex byte count is not stride-aligned in " + name
                    + ": vertexBytes=" + vertexBytes + ", stride=" + vertexStride);
        }
        if (indexBytes % Integer.BYTES != 0) {
            throw new IllegalStateException("Dynamic mesh index byte count is not int-aligned in " + name
                    + ": indexBytes=" + indexBytes);
        }
    }

    /**
     * Persistent-mapping upload: copies the mesh straight into the arena's open mapping with a native
     * memcpy. The mapping stays open until {@link DynamicMeshWrites#flushPending()} runs before a draw,
     * so N meshes cost one map/flush/unmap per buffer instead of N.
     */
    void writeMapped(int vertexOffsetBytes, int vertexBytes, int indexOffsetBytes, int indexBytes,
                     combatant.client.render.engine.uniform.MeshBuilder mesh) {
        validateRange("vertex upload", vertexOffsetBytes, vertexBytes, vertexCapacity);
        validateRange("index upload", indexOffsetBytes, indexBytes, indexCapacity);
        if (mesh.getVertexBytes() != vertexBytes) {
            throw new IllegalStateException(name + " vertex upload: source byte count mismatch: expected="
                    + vertexBytes + ", actual=" + mesh.getVertexBytes());
        }
        if (mesh.getIndexBytes() != indexBytes) {
            throw new IllegalStateException(name + " index upload: source byte count mismatch: expected="
                    + indexBytes + ", actual=" + mesh.getIndexBytes());
        }
        try {
            if (vertexMapping == null) vertexMapping = vertexBuffer.slice().map(false, true);
            if (indexMapping == null) indexMapping = indexBuffer.slice().map(false, true);
            mesh.copyVerticesTo(vertexMapping.data(), vertexOffsetBytes);
            mesh.copyIndicesTo(indexMapping.data(), indexOffsetBytes);
        } catch (RuntimeException | Error t) {
            invalidateUploads();
            try {
                closeMappings();
            } catch (Throwable suppressed) {
                t.addSuppressed(suppressed);
            }
            throw t;
        }
        DynamicMeshWrites.track(this);
    }

    private boolean hasPendingStagedUploads() {
        return (stagedVertices != null && stagedVertices.hasPending())
                || (stagedIndices != null && stagedIndices.hasPending());
    }

    /** Identifies the destination buffer family for one staged range write. */
    @FunctionalInterface
    interface StagedUpload {
        void write(int offset, ByteBuffer bytes);
    }

    /**
     * Attempts both staged drains even when the first throws, clears both staging buffers and
     * rethrows the first failure with later failures suppressed. A failed write therefore cannot
     * leave index work tracked for a later allocation without its vertex upload.
     */
    static void drainStagedUploads(CoalescedMeshStaging vertices, CoalescedMeshStaging indices,
                                   StagedUpload vertexUpload, StagedUpload indexUpload) {
        Objects.requireNonNull(vertexUpload, "vertexUpload");
        Objects.requireNonNull(indexUpload, "indexUpload");
        Throwable failure = null;
        if (vertices != null && vertices.hasPending()) {
            try {
                vertices.drain((offset, bytes) -> vertexUpload.write(offset, bytes));
            } catch (RuntimeException | Error error) {
                failure = mergeFailure(failure, error);
            }
        }
        if (indices != null && indices.hasPending()) {
            try {
                indices.drain((offset, bytes) -> indexUpload.write(offset, bytes));
            } catch (RuntimeException | Error error) {
                failure = mergeFailure(failure, error);
            }
        }
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
    }

    /** Publishes staged BufferSubData ranges before a draw can consume this arena. */
    @Override
    public void flushStagedUploads() {
        if (!hasPendingStagedUploads()) return;
        CommandEncoder encoder;
        try {
            encoder = RenderSystem.getDevice().createCommandEncoder();
        } catch (RuntimeException | Error failure) {
            invalidateUploads();
            clearStagedUploads();
            throw failure;
        }
        flushStagedUploads(encoder);
    }

    /** Drains staged ranges through the supplied encoder; package-visible for failure tests. */
    void flushStagedUploads(CommandEncoder encoder) {
        if (!hasPendingStagedUploads()) return;
        try {
            drainStagedUploads(stagedVertices, stagedIndices,
                    (offset, bytes) -> {
                        int length = bytes.remaining();
                        encoder.writeToBuffer(vertexBuffer.slice(offset, length), bytes);
                        stats.dynamicSubDataGpuWrite(length);
                    },
                    (offset, bytes) -> {
                        int length = bytes.remaining();
                        encoder.writeToBuffer(indexBuffer.slice(offset, length), bytes);
                        stats.dynamicSubDataGpuWrite(length);
                    });
        } catch (RuntimeException | Error failure) {
            invalidateUploads();
            throw failure;
        }
    }

    /** Flushes and unmaps the open write mappings, if any. */
    @Override
    public void closeMappings() {
        GpuBufferSlice.MappedView vertices = vertexMapping;
        GpuBufferSlice.MappedView indices = indexMapping;
        vertexMapping = null;
        indexMapping = null;
        Throwable failure = null;
        if (vertices != null) {
            try {
                vertices.close();
            } catch (RuntimeException | Error error) {
                failure = mergeFailure(failure, error);
            }
        }
        if (indices != null) {
            try {
                indices.close();
            } catch (RuntimeException | Error error) {
                failure = mergeFailure(failure, error);
            }
        }
        if (failure != null) {
            invalidateUploads();
            if (failure instanceof Error error) throw error;
            throw (RuntimeException) failure;
        }
    }

    /** Keeps the first failure at the highest severity without self-suppression. */
    private static Throwable mergeFailure(Throwable failure, Throwable next) {
        if (failure == null) return next;
        if (failure == next) return failure;
        if (next instanceof Error && !(failure instanceof Error)) {
            next.addSuppressed(failure);
            return next;
        }
        failure.addSuppressed(next);
        return failure;
    }

    void writeAllocation(int vertexOffsetBytes, int vertexBytes, ByteBuffer vertexSrc,
                         int indexOffsetBytes, int indexBytes, ByteBuffer indexSrc) {
        validateRange("vertex upload", vertexOffsetBytes, vertexBytes, vertexCapacity);
        validateRange("index upload", indexOffsetBytes, indexBytes, indexCapacity);

        if (COALESCE_SUBDATA && !persistentMappedWrites) {
            if (stagedVertices == null) stagedVertices = new CoalescedMeshStaging();
            if (stagedIndices == null) stagedIndices = new CoalescedMeshStaging();
            try {
                stagedVertices.append(vertexOffsetBytes, vertexBytes, vertexSrc);
                stagedIndices.append(indexOffsetBytes, indexBytes, indexSrc);
            } catch (RuntimeException | Error failure) {
                invalidateUploads();
                clearStagedUploads();
                throw failure;
            }
            DynamicMeshWrites.track(this);
            return;
        }
        try {
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            write(name + " vertex upload", vertexBuffer.slice(vertexOffsetBytes, vertexBytes), vertexSrc, vertexBytes, encoder);
            stats.dynamicSubDataGpuWrite(vertexBytes);
            write(name + " index upload", indexBuffer.slice(indexOffsetBytes, indexBytes), indexSrc, indexBytes, encoder);
            stats.dynamicSubDataGpuWrite(indexBytes);
        } catch (RuntimeException | Error failure) {
            invalidateUploads();
            throw failure;
        }
    }

    private void validateRange(String owner, int offsetBytes, int bytes, int capacity) {
        if (offsetBytes < 0 || bytes < 0 || offsetBytes + bytes < offsetBytes || offsetBytes + bytes > capacity) {
            throw new IndexOutOfBoundsException("Dynamic mesh arena " + owner + " range outside buffer: " + name
                    + ", offset=" + offsetBytes + ", bytes=" + bytes + ", capacity=" + capacity);
        }
    }

    void retire(Blaze3dFrameFence frameFence) {
        DynamicMeshWrites.untrack(this);
        try {
            closeMappings();
        } finally {
            clearStagedUploads();
        }
        if (!usedThisFrame) return;
        if (fence != null) fence.release();
        fence = frameFence;
        fenceCompletionObserved = false;
    }

    private void clearStagedUploads() {
        if (stagedVertices != null) stagedVertices.clear();
        if (stagedIndices != null) stagedIndices.clear();
    }

    /** Volatile validity flag shared by every handle borrowed from this arena. */
    private static final class UploadValidity implements MeshValidity {
        private volatile boolean valid = true;

        @Override
        public boolean isValid() {
            return valid;
        }

        void invalidate() {
            valid = false;
        }

        void reset() {
            valid = true;
        }
    }

    @Override
    public void close() {
        DynamicMeshWrites.untrack(this);
        clearStagedUploads();
        RhiDrawSupport.runAllIsolated("mesh-arena",
                RhiDrawSupport.step("closeMappings", this::closeMappings),
                RhiDrawSupport.step("fence", () -> {
                    Blaze3dFrameFence activeFence = fence;
                    if (activeFence != null) {
                        activeFence.release();
                        fence = null;
                        fenceCompletionObserved = false;
                    }
                }),
                RhiDrawSupport.step("vertexBuffer", () -> {
                    if (!vertexBuffer.isClosed()) vertexBuffer.close();
                }),
                RhiDrawSupport.step("indexBuffer", () -> {
                    if (!indexBuffer.isClosed()) indexBuffer.close();
                })
        );
    }
}
