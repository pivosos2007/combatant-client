/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.MeshOwnership;
import combatant.client.render.engine.rhi.RhiStats;
import com.mojang.renderpearl.api.pipeline.IndexType;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Render-thread registry of persistent mesh owners backed by the active device's GPU buffers.
 *
 * <p>Each successful upload creates separate vertex and index buffers, then registers
 * the owning mesh by identity. The draw handle borrows those buffers; the caller must
 * keep the mesh owner live until its last draw has been recorded. Closing a mesh
 * directly removes it from the registry on successful native cleanup. Neither individual
 * release nor backend shutdown waits for GPU completion; the enclosing resource
 * lifecycle must order destruction on the owning device.</p>
 */
public final class Blaze3dPersistentMeshBackend implements PersistentMeshBackend {
    private final RhiStats stats;
    private final Set<PersistentGpuMesh> live = Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Creates a registry with no allocated meshes.
     * @param stats shared RHI upload counters, required for successful upload
     */
    public Blaze3dPersistentMeshBackend(RhiStats stats) {
        this.stats = stats;
    }

    /**
     * {@inheritDoc}
     * <p>Creates buffers from the remaining payload bytes in duplicate source views. If setup
     * fails, attempts to close both already allocated buffers independently and preserves the
     * original failure with cleanup failures suppressed; this is not an all-or-nothing
     * resource transaction.
     */
    @Override
    public PersistentGpuMesh upload(String label, ByteBuffer vertices, int vertexStride,
                                    ByteBuffer indices, int indexCount, IndexType indexType) {
        String owner = label == null || label.isBlank() ? "Combatant Persistent Mesh" : label;
        {
            if (vertices == null || indices == null || indexType == null) {
                throw new IllegalArgumentException(owner + ": persistent mesh payload is incomplete");
            }
            int vertexBytes = vertices.remaining();
            int indexBytes = indices.remaining();
            if (vertexBytes <= 0 || indexBytes <= 0 || vertexStride <= 0 || indexCount <= 0) {
                throw new IllegalArgumentException(owner + ": invalid mesh payload: vertexBytes=" + vertexBytes
                        + ", indexBytes=" + indexBytes + ", vertexStride=" + vertexStride + ", indexCount=" + indexCount);
            }
            if (vertexBytes % vertexStride != 0) {
                throw new IllegalStateException(owner + ": vertex payload is not stride-aligned");
            }
            long expectedIndexBytes = (long) indexCount * indexType.bytes;
            if (expectedIndexBytes != indexBytes) {
                throw new IllegalArgumentException(owner + ": index payload mismatch: expected=" + expectedIndexBytes
                        + ", actual=" + indexBytes + ", type=" + indexType);
            }

            GpuBuffer vertexBuffer = null;
            GpuBuffer indexBuffer = null;
            try {
                vertexBuffer = RenderSystem.getDevice().createBuffer(
                        () -> owner + " VBO", GpuBuffer.USAGE_VERTEX, vertices.duplicate()
                );
                indexBuffer = RenderSystem.getDevice().createBuffer(
                        () -> owner + " IBO", GpuBuffer.USAGE_INDEX, indices.duplicate()
                );
                GpuMeshHandle draw = new GpuMeshHandle(
                        vertexBuffer,
                        indexBuffer,
                        0L,
                        vertexBytes,
                        vertexStride,
                        0,
                        0,
                        indexCount,
                        indexBytes,
                        indexType,
                        MeshOwnership.PERSISTENT
                );
                draw.validateForDraw(owner + " persistent upload");
                PersistentGpuMesh allocation = new PersistentGpuMesh(vertexBuffer, indexBuffer, draw, live::remove);
                live.add(allocation);
                stats.meshUpload(vertexBytes, indexBytes);
                return allocation;
            } catch (RuntimeException | Error failure) {
                cleanup(failure, vertexBuffer);
                cleanup(failure, indexBuffer);
                throw failure;
            }
        }
    }

    /**
     * Removes an allocation from shutdown tracking before calling its close method.
     * The caller must pass a mesh owned by this backend; no membership check is
     * performed. A failed close is no longer tracked by this backend.
     * @param mesh owned persistent mesh, or {@code null} for no operation
     */
    public void release(PersistentGpuMesh mesh) {
        if (mesh == null) return;
        live.remove(mesh);
        mesh.close();
    }

    /**
     * {@inheritDoc}
     * <p>Attempts every tracked mesh in identity-set iteration order even when one close fails,
     * aggregates failures with the first failure primary and later failures suppressed, then
     * clears tracking. The owner must prevent new submissions during shutdown.
     */
    @Override
    public void close() {
        Throwable failure = null;
        for (PersistentGpuMesh mesh : live.toArray(PersistentGpuMesh[]::new)) {
            try {
                mesh.close();
            } catch (RuntimeException | Error next) {
                failure = mergeFailure(failure, next);
            }
        }
        live.clear();
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
    }

    private static void cleanup(Throwable primary, GpuBuffer buffer) {
        if (buffer == null || buffer.isClosed()) return;
        try {
            buffer.close();
        } catch (RuntimeException | Error next) {
            if (next != primary) primary.addSuppressed(next);
        }
    }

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
}
