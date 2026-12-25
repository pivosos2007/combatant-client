/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import combatant.client.render.engine.rhi.GpuMeshHandle;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Owner of the vertex and index GPU buffers for one persistent mesh. The contained
 * {@link GpuMeshHandle} is a borrowed draw view, and closing that view does not
 * release storage. This owner is render-thread confined. Callers must stop recording
 * uses before closing and respect the owning backend lifetime; this class does
 * not wait for GPU completion or retain previously returned handles.
 */
public final class PersistentGpuMesh implements AutoCloseable {
    private final GpuBuffer vertexBuffer;
    private final GpuBuffer indexBuffer;
    private final GpuMeshHandle handle;
    private final Consumer<PersistentGpuMesh> onClose;
    private boolean closed;

    /**
     * Takes ownership of the two buffers after successful construction. The caller
     * provides a draw view of those buffers; the constructor checks references but
     * does not validate buffer/view consistency or native device identity.
     *
     * @param vertexBuffer non-null owned vertex buffer
     * @param indexBuffer non-null owned index buffer
     * @param handle non-null borrowed draw view associated with the buffers
     * @param onClose bookkeeping callback after both close attempts return normally;
     *                null selects a no-op callback
     */
    PersistentGpuMesh(GpuBuffer vertexBuffer, GpuBuffer indexBuffer, GpuMeshHandle handle,
                      Consumer<PersistentGpuMesh> onClose) {
        this.vertexBuffer = Objects.requireNonNull(vertexBuffer, "vertexBuffer");
        this.indexBuffer = Objects.requireNonNull(indexBuffer, "indexBuffer");
        this.handle = Objects.requireNonNull(handle, "handle");
        this.onClose = onClose != null ? onClose : ignored -> {};
    }

    /**
     * Returns the existing borrowed draw view, not a retained allocation. The caller
     * must keep the owner live and use the owning backend.
     *
     * @return draw view of the persistent mesh
     * @throws IllegalStateException if logical close has begun
     */
    public GpuMeshHandle handle() {
        if (closed) throw new IllegalStateException("Persistent GPU mesh is closed");
        return handle;
    }

    /**
     * Returns whether logical close has begun, irrespective of native cleanup success.
     */
    public boolean isClosed() {
        return closed;
    }

    /**
     * Marks the owner closed, then attempts vertex and index buffer close and bookkeeping
     * independently in that order. If several steps throw, the first failure is rethrown with
     * later failures suppressed and errors taking precedence. The logical flag remains closed
     * and subsequent calls do not retry failed cleanup. No GPU wait is issued.
     */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        Throwable failure = null;
        try {
            if (!vertexBuffer.isClosed()) vertexBuffer.close();
        } catch (RuntimeException | Error next) {
            failure = mergeFailure(failure, next);
        }
        try {
            if (!indexBuffer.isClosed()) indexBuffer.close();
        } catch (RuntimeException | Error next) {
            failure = mergeFailure(failure, next);
        }
        try {
            onClose.accept(this);
        } catch (RuntimeException | Error next) {
            failure = mergeFailure(failure, next);
        }
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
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
