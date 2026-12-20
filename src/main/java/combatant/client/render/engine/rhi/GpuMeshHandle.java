/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import org.jetbrains.annotations.Nullable;

/**
 * Borrowed GPU mesh range prepared by CombatantRHI.
 *
 * <p>The handle borrows both buffers, their offsets and an optional validity probe; it never
 * owns, closes or fences the underlying allocation. Validation checks buffer closure, arithmetic
 * and range alignment only, plus the probe when it is not {@link MeshValidity#ALWAYS_VALID}.
 * A valid range does not establish that pending writes were flushed or that the GPU has completed
 * a submission.</p>
 *
 * @param vertexBuffer borrowed vertex buffer
 * @param indexBuffer borrowed index buffer
 * @param vertexOffsetBytes byte offset of the vertex range within {@code vertexBuffer}
 * @param vertexBytes vertex payload length in bytes
 * @param vertexStride byte stride per vertex; zero disables stride and base-vertex alignment checks
 * @param baseVertex element offset added to mesh-local vertex indices
 * @param firstIndex first index expressed in index elements, not bytes
 * @param indexCount number of indices drawn
 * @param indexBytes declared index payload bytes; zero disables byte-count consistency check
 * @param indexType index element width and signedness
 * @param ownership whether the range belongs to a backend frame or a persistent owner
 * @param validity liveness probe consulted before submission
 */
public record GpuMeshHandle(GpuBuffer vertexBuffer,
                            GpuBuffer indexBuffer,
                            long vertexOffsetBytes,
                            int vertexBytes,
                            int vertexStride,
                            int baseVertex,
                            int firstIndex,
                            int indexCount,
                            int indexBytes,
                            IndexType indexType,
                            MeshOwnership ownership,
                            MeshValidity validity) implements AutoCloseable {
    /** Creates a handle with {@link MeshValidity#ALWAYS_VALID}. */
    public GpuMeshHandle(GpuBuffer vertexBuffer,
                         GpuBuffer indexBuffer,
                         long vertexOffsetBytes,
                         int vertexBytes,
                         int vertexStride,
                         int baseVertex,
                         int firstIndex,
                         int indexCount,
                         int indexBytes,
                         IndexType indexType,
                         MeshOwnership ownership) {
        this(vertexBuffer, indexBuffer, vertexOffsetBytes, vertexBytes, vertexStride, baseVertex,
                firstIndex, indexCount, indexBytes, indexType, ownership, MeshValidity.ALWAYS_VALID);
    }

    public GpuMeshHandle(GpuBuffer vertexBuffer,
                         GpuBuffer indexBuffer,
                         long vertexOffsetBytes,
                         int baseVertex,
                         int firstIndex,
                         int indexCount,
                         IndexType indexType,
                         MeshOwnership ownership) {
        this(vertexBuffer,
                indexBuffer,
                vertexOffsetBytes,
                inferVertexBytes(vertexBuffer, vertexOffsetBytes),
                0,
                baseVertex,
                firstIndex,
                indexCount,
                safeIndexBytes(indexCount, indexType),
                indexType,
                ownership);
    }

    public GpuMeshHandle(GpuBuffer vertexBuffer,
                         GpuBuffer indexBuffer,
                         long vertexOffsetBytes,
                         int firstIndex,
                         int indexCount,
                         IndexType indexType,
                         MeshOwnership ownership) {
        this(vertexBuffer, indexBuffer, vertexOffsetBytes, 0, firstIndex, indexCount, indexType, ownership);
    }

    public GpuMeshHandle {
        if (indexType == null) throw new IllegalArgumentException("indexType");
        if (ownership == null) throw new IllegalArgumentException("ownership");
        if (validity == null) throw new IllegalArgumentException("validity");
    }

    /** Creates a frame-arena handle whose probe is supplied by the owning arena. */
    public static GpuMeshHandle arena(GpuBuffer vertexBuffer,
                                      GpuBuffer indexBuffer,
                                      int vertexOffsetBytes,
                                      int vertexBytes,
                                      int vertexStride,
                                      int baseVertex,
                                      int indexOffsetBytes,
                                      int indexBytes,
                                      int indexCount,
                                      MeshOwnership ownership,
                                      MeshValidity validity) {
        return new GpuMeshHandle(
                vertexBuffer,
                indexBuffer,
                vertexOffsetBytes,
                vertexBytes,
                vertexStride,
                baseVertex,
                indexOffsetBytes / Integer.BYTES,
                indexCount,
                indexBytes,
                IndexType.INT,
                ownership,
                validity
        );
    }

    /** Creates a frame-arena handle with {@link MeshValidity#ALWAYS_VALID}. */
    public static GpuMeshHandle arena(GpuBuffer vertexBuffer,
                                      GpuBuffer indexBuffer,
                                      int vertexOffsetBytes,
                                      int vertexBytes,
                                      int vertexStride,
                                      int baseVertex,
                                      int indexOffsetBytes,
                                      int indexBytes,
                                      int indexCount,
                                      MeshOwnership ownership) {
        return arena(vertexBuffer, indexBuffer, vertexOffsetBytes, vertexBytes, vertexStride, baseVertex,
                indexOffsetBytes, indexBytes, indexCount, ownership, MeshValidity.ALWAYS_VALID);
    }

    private static int inferVertexBytes(@Nullable GpuBuffer buffer, long vertexOffsetBytes) {
        if (buffer == null || buffer.isClosed()) return 0;
        long size = buffer.size();
        long remaining = Math.max(0L, size - vertexOffsetBytes);
        return remaining > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) remaining;
    }

    private static int safeIndexBytes(int indexCount, IndexType indexType) {
        if (indexCount <= 0 || indexType == null) return 0;
        long bytes = (long) indexCount * indexType.bytes;
        return bytes > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) bytes;
    }


    /**
     * Current RenderPass API has no vertex byte offset on setVertexBuffer; baseVertex carries the offset for indexed draws.
     */
    public boolean hasNonZeroVertexOffset() {
        return vertexOffsetBytes != 0L;
    }

    public void validateForDraw(String label) {
        String owner = label != null ? label : "RHI draw";
        if (validity != MeshValidity.ALWAYS_VALID && !validity.isValid()) {
            throw new IllegalStateException(owner + ": mesh allocation was invalidated by a failed upload: "
                    + debugString());
        }
        if (vertexBuffer == null || vertexBuffer.isClosed()) {
            throw new IllegalStateException(owner + ": mesh vertex buffer is null/closed: " + debugString());
        }
        if (indexBuffer == null || indexBuffer.isClosed()) {
            throw new IllegalStateException(owner + ": mesh index buffer is null/closed: " + debugString());
        }
        if (vertexOffsetBytes < 0L) {
            throw new IllegalStateException(owner + ": negative vertex offset: " + debugString());
        }
        if (vertexBytes < 0 || vertexStride < 0 || baseVertex < 0 || firstIndex < 0 || indexCount < 0 || indexBytes < 0) {
            throw new IllegalStateException(owner + ": negative mesh draw range: " + debugString());
        }
        if (indexType == null || indexType.bytes <= 0) {
            throw new IllegalStateException(owner + ": invalid index type: " + debugString());
        }

        long vertexSize = vertexBuffer.size();
        long vertexEnd = vertexOffsetBytes + (long) vertexBytes;
        if (vertexEnd > vertexSize) {
            throw new IndexOutOfBoundsException(owner + ": mesh vertex range exceeds GPU buffer: end=" + vertexEnd
                    + ", bufferSize=" + vertexSize + ", " + debugString());
        }

        long firstIndexByte = (long) firstIndex * indexType.bytes;
        long expectedIndexBytes = (long) indexCount * indexType.bytes;
        if (indexBytes != 0 && indexBytes != expectedIndexBytes) {
            throw new IllegalStateException(owner + ": mesh index byte count does not match indexCount/type: expected="
                    + expectedIndexBytes + ", actual=" + indexBytes + ", " + debugString());
        }
        long indexEnd = firstIndexByte + expectedIndexBytes;
        long indexSize = indexBuffer.size();
        if (indexEnd > indexSize) {
            throw new IndexOutOfBoundsException(owner + ": mesh index range exceeds GPU buffer: end=" + indexEnd
                    + ", bufferSize=" + indexSize + ", " + debugString());
        }

        if (vertexStride > 0) {
            if (vertexOffsetBytes % vertexStride != 0L) {
                throw new IllegalStateException(owner + ": mesh vertex offset is not stride-aligned: " + debugString());
            }
            if (vertexBytes % vertexStride != 0) {
                throw new IllegalStateException(owner + ": mesh vertex byte count is not stride-aligned: " + debugString());
            }
            long expectedOffset = (long) baseVertex * vertexStride;
            if (expectedOffset != vertexOffsetBytes) {
                throw new IllegalStateException(owner + ": mesh baseVertex does not match vertex offset: expectedOffset="
                        + expectedOffset + ", " + debugString());
            }
        }
    }

    /**
     * Blaze3D 26.2 RenderPass.drawIndexed argument order is:
     *     (indexCount, instanceCount, firstIndex, baseVertex, firstInstance)
     * - Vulkan forwards directly to vkCmdDrawIndexed(indexCount, instanceCount, firstIndex, baseVertex, firstInstance).
     * - OpenGL forwards to glDrawElementsInstancedBaseVertex(..., indexCount, firstIndex * indexType.bytes, instanceCount, baseVertex).
     * Keeping the call centralized prevents accidentally passing baseVertex as
     * instanceCount, which makes first arena meshes disappear and later arena
     * meshes draw thousands of instances from unrelated vertex ranges.
     */
    public void drawIndexed(RenderPass pass, String label) {
        drawIndexed(pass, label, 1);
    }

    public void drawIndexed(RenderPass pass, String label, int instanceCount) {
        if (instanceCount < 1) throw new IllegalArgumentException("instanceCount");
        // Cheap volatile read when nothing is pending; see DynamicMeshWrites.
        combatant.client.render.engine.rhi.upload.DynamicMeshWrites.flushPending();
        validateForDraw(label);
        pass.drawIndexed(indexCount, instanceCount, firstIndex, baseVertex, 0);
    }

    public String debugString() {
        return "GpuMeshHandle{" +
                "vertexOffsetBytes=" + vertexOffsetBytes +
                ", vertexBytes=" + vertexBytes +
                ", vertexStride=" + vertexStride +
                ", baseVertex=" + baseVertex +
                ", firstIndex=" + firstIndex +
                ", indexCount=" + indexCount +
                ", indexBytes=" + indexBytes +
                ", indexType=" + indexType +
                ", ownership=" + ownership +
                '}';
    }

    @Override
    public void close() {
        // Mesh buffers are owned by the RHI arena or a persistent backend resource.
    }
}
