/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.uniform.MeshBuilder;

/**
 * Render-thread interface for transient mesh uploads owned by the active backend.
 * Handles borrow frame-arena ranges rather than owning buffers; callers must finish
 * recording draws before frame presentation. Reuse is governed by the backend
 * fence lifecycle, not by closing a handle. The hooks do not themselves certify
 * GPU completion.
 */
public interface DynamicMeshBackend extends AutoCloseable {
    /**
     * Uploads a nonempty indexed mesh into backend-owned transient storage. The production
     * implementation ends an open builder, validates its completed payload and copies
     * its vertex and index bytes; the builder remains caller-owned. Pending mapped or
     * staged writes must be flushed before recording a consuming draw.
     *
     * @param mesh non-null mesh builder with positive vertex and index payload
     * @return borrowed handle for recording draws in the current frame
     * @throws IllegalArgumentException if the builder or payload is missing or empty
     * @throws IllegalStateException if mesh validation or alignment fails
     */
    GpuMeshHandle upload(MeshBuilder mesh);

    /**
     * Starts a frame recording scope. The production implementation flushes pending
     * writes, recovers an unpresented prior frame through the presentation hook and
     * attempts nonblocking reclamation of retired arenas.
     *
     * @param frameId logical frame identifier, not a submission fence index
     */
    void beginFrame(long frameId);

    /**
     * Flushes pending mesh writes at the submission boundary. This does not submit
     * commands, end the frame or wait for GPU completion.
     */
    void endSubmission();

    /**
     * Ends frame ownership. The production implementation seals active arenas and
     * pending frame resources behind a shared fence and polls retired arenas for
     * reclamation. The caller must not record new work using handles from that frame.
     */
    void framePresented();

    /**
     * Releases backend-owned transient storage. The enclosing backend must first
     * quiesce ordered GPU work on the owning device; this hook is not a completion wait.
     */
    @Override
    void close();
}
