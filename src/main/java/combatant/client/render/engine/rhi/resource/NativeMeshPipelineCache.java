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
import combatant.client.util.logging.DebugLog;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;


/** Render-thread cache owned by the active RHI resource manager, invalidated on shader reload. */
public final class NativeMeshPipelineCache {
    private final HashMap<MeshPipelineDescriptor, RhiMeshPipeline> pipelines = new HashMap<>();
    private final HashMap<MeshPipelineDescriptor, String> unsupported = new HashMap<>();
    private AdvancedShaderBackend owner;

    /** Returns a borrowed pipeline, or null for an explicitly unsupported descriptor. */
    public @Nullable RhiMeshPipeline acquire(AdvancedShaderBackend backend, MeshPipelineDescriptor descriptor) {
        if (backend == null || descriptor == null) throw new IllegalArgumentException("Native pipeline descriptor/backend");
        if (owner != null && owner != backend) throw new IllegalArgumentException("Native pipeline cache belongs to another backend");
        owner = backend;
        RhiMeshPipeline existing = pipelines.get(descriptor);
        if (existing != null) return existing;
        String unavailable = unsupported.get(descriptor);
        if (unavailable != null) {
            warnUnsupported(backend, descriptor, unavailable);
            return null;
        }
        try {
            RhiMeshPipeline pipeline = backend.createMeshPipeline(descriptor);
            if (pipeline == null) throw new IllegalStateException("Backend returned a null native mesh pipeline");
            pipelines.put(descriptor, pipeline);
            return pipeline;
        } catch (UnsupportedOperationException failure) {
            String reason = failure.getMessage();
            if (reason == null || reason.isBlank()) reason = "backend supplied no reason";
            unsupported.put(descriptor, reason);
            warnUnsupported(backend, descriptor, reason);
            return null;
        }
    }

    private static void warnUnsupported(AdvancedShaderBackend backend, MeshPipelineDescriptor descriptor, String reason) {
        DebugLog.warnOnce("rhi.native-pipeline." + backend.getClass().getName() + "." + descriptor.label()
                        + "." + descriptor.fragmentShader(),
                "[RHI] Native pipeline {} unavailable: {}", descriptor.label(), reason);
    }

    void retireAll(FrameResourceRetirementQueue retirement) {
        for (RhiMeshPipeline pipeline : pipelines.values()) retirement.retire(pipeline);
        pipelines.clear();
        unsupported.clear();
        owner = null;
    }
}
