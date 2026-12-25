/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.MeshOwnership;
import combatant.client.render.engine.uniform.MeshBuilder;


/**
 * A reservation of vertex and INT-index byte ranges in a frame mesh arena.
 * This record borrows the arena and neither owns storage nor extends its lifetime.
 * Its caller supplies compatible ranges from the arena allocator; construction
 * does not validate them.
 *
 * @param arena owning frame arena
 * @param vertexOffsetBytes vertex range start in bytes
 * @param indexOffsetBytes index range start in bytes, aligned to a four-byte index
 * @param vertexBytes reserved vertex payload length in bytes
 * @param indexBytes reserved index payload length in bytes
 * @param baseVertex vertex offset expressed in elements of the mesh stride
 */
record Blaze3dMeshAllocation(Blaze3dMeshArena arena,
                              int vertexOffsetBytes,
                              int indexOffsetBytes,
                              int vertexBytes,
                              int indexBytes,
                              int baseVertex) {
    /**
     * Converts an aligned byte offset to an element offset. Does not check
     * that the supplied offset is nonnegative or lies inside an arena.
     *
     * @param vertexOffsetBytes byte offset within the vertex arena
     * @param vertexStride positive bytes per vertex
     * @return offset in vertices
     * @throws IllegalArgumentException if stride is not positive
     * @throws IllegalStateException if the offset is not stride-aligned
     */
    static int baseVertex(int vertexOffsetBytes, int vertexStride) {
        if (vertexStride <= 0) {
            throw new IllegalArgumentException("Invalid vertex stride: " + vertexStride);
        }
        if (vertexOffsetBytes % vertexStride != 0) {
            throw new IllegalStateException("Dynamic mesh vertex offset is not stride-aligned: offset="
                    + vertexOffsetBytes + ", stride=" + vertexStride);
        }
        return vertexOffsetBytes / vertexStride;
    }

    /**
     * Builds a borrowed frame draw handle using the reservation and mesh metadata.
     * The first index is derived from the byte offset in four-byte units; index
     * values remain mesh-local and the base vertex selects the vertex range.
     * This method does not validate the draw or flush pending uploads.
     *
     * @param mesh completed builder corresponding to this reservation
     * @return frame-owned handle, invalid for new draws after frame presentation
     */
    GpuMeshHandle toHandle(MeshBuilder mesh) {
        return GpuMeshHandle.arena(
                arena.vertexBuffer(),
                arena.indexBuffer(),
                vertexOffsetBytes,
                vertexBytes,
                mesh.getVertexStride(),
                baseVertex,
                indexOffsetBytes,
                indexBytes,
                mesh.getIndicesCount(),
                MeshOwnership.BACKEND_FRAME,
                arena.uploadValidity()
        );
    }

    /**
     * Validates the completed builder and copies its payload into the reserved ranges.
     * The arena chooses mapped writes or the staged/direct upload path. Mapped or
     * coalesced writes may remain pending; recording consumers must honor the
     * DynamicMeshWrites flush boundary. The builder remains caller-owned.
     *
     * @param mesh completed builder matching the reserved byte counts
     */
    void write(MeshBuilder mesh) {
        mesh.validateComplete("dynamic mesh allocation write");
        if (arena.persistentMappedWrites()) {
            arena.writeMapped(vertexOffsetBytes, vertexBytes, indexOffsetBytes, indexBytes, mesh);
            return;
        }
        arena.writeAllocation(
                vertexOffsetBytes, vertexBytes, mesh.vertexBufferView(),
                indexOffsetBytes, indexBytes, mesh.indexBufferView()
        );
    }
}
