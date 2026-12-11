/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.RhiMeshPipeline;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;

/** Render-thread cache owned by the active RHI resource manager, invalidated on shader reload. */
public final class NativeMeshPipelineCache {
    private final HashMap<MeshPipelineDescriptor, RhiMeshPipeline> pipelines = new HashMap<>();
    private final HashSet<MeshPipelineDescriptor> unsupported = new HashSet<>();
    private AdvancedShaderBackend owner;

    /** Returns a borrowed pipeline, or null for an explicitly unsupported descriptor. */
    public @Nullable RhiMeshPipeline acquire(AdvancedShaderBackend backend, MeshPipelineDescriptor descriptor) {
        if (backend == null || descriptor == null) throw new IllegalArgumentException("Native pipeline descriptor/backend");
        if (owner != null && owner != backend) throw new IllegalArgumentException("Native pipeline cache belongs to another backend");
        owner = backend;
        RhiMeshPipeline existing = pipelines.get(descriptor);
        if (existing != null) return existing;
        if (unsupported.contains(descriptor)) return null;
        try {
            RhiMeshPipeline pipeline = backend.createMeshPipeline(descriptor);
            if (pipeline == null) throw new IllegalStateException("Backend returned a null native mesh pipeline");
            pipelines.put(descriptor, pipeline);
            return pipeline;
        } catch (UnsupportedOperationException unavailable) {
            unsupported.add(descriptor);
            return null;
        }
    }

    void retireAll(FrameResourceRetirementQueue retirement) {
        for (RhiMeshPipeline pipeline : pipelines.values()) retirement.retire(pipeline);
        pipelines.clear();
        unsupported.clear();
        owner = null;
    }
}
