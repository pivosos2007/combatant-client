/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.pipeline.IndexType;
import combatant.client.render.engine.uniform.MeshBuilder;

import java.nio.ByteBuffer;

/**
 * Backend-neutral ownership API for uploaded persistent vertex and index buffers.
 * Both production backends use the active Mojang device to allocate buffers.
 * Unlike frame-arena storage, an allocation remains owned until its mesh owner or
 * backend is closed. Use on the owning render path; no migration or implicit
 * GPU-completion wait is provided.
 */
public interface PersistentMeshBackend extends AutoCloseable {
    /**
     * Creates a persistent mesh from the remaining bytes of both source buffers.
     * The production implementation uses duplicate views and does not advance source
     * positions; vertex bytes must be stride-aligned and index bytes must equal
     * indexCount times indexType width. Contents are uploaded rather than borrowed;
     * source memory remains caller-owned. The check does not inspect index values.
     *
     * @param label diagnostic name; null or blank selects the backend default
     * @param vertices nonempty vertex byte payload
     * @param vertexStride positive bytes per vertex
     * @param indices nonempty index byte payload
     * @param indexCount positive number of indices
     * @param indexType non-null index element representation
     * @return persistent owner registered with the backend
     * @throws IllegalArgumentException if required inputs, extents or index bytes are invalid
     * @throws IllegalStateException if vertex bytes are not stride-aligned
     */
    PersistentGpuMesh upload(String label, ByteBuffer vertices, int vertexStride,
                             ByteBuffer indices, int indexCount, IndexType indexType);

    /**
     * Ends an open builder and validates the completed mesh before delegating to
     * the byte-buffer upload. The temporary source views borrow builder storage during
     * the call; ownership of the builder is not transferred.
     *
     * @param label diagnostic name, or null for a default
     * @param mesh non-null mesh builder
     * @return persistent GPU mesh owner
     * @throws IllegalArgumentException if mesh is null or the payload is rejected
     */
    default PersistentGpuMesh upload(String label, MeshBuilder mesh) {
        if (mesh == null) throw new IllegalArgumentException("mesh");
        if (mesh.isBuilding()) mesh.end();
        mesh.validateComplete(label == null ? "persistent mesh upload" : label + " upload");
        return upload(label, mesh.vertexBufferView(), mesh.getVertexStride(), mesh.indexBufferView(),
                mesh.getIndicesCount(), mesh.getIndexType());
    }

    /**
     * Closes tracked persistent allocations. The enclosing backend must quiesce
     * GPU work before terminal shutdown. The production implementation may stop
     * at the first allocation cleanup failure; it is not a completion wait.
     */
    @Override
    void close();
}
