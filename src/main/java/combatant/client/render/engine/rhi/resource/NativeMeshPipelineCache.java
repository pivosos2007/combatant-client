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

import java.util.Collection;
import java.util.HashMap;
import java.util.Objects;


/** Render-thread cache owned by the active RHI resource manager, invalidated on shader reload. */
public final class NativeMeshPipelineCache {
    private HashMap<MeshPipelineDescriptor, RhiMeshPipeline> pipelines = new HashMap<>();
    private HashMap<MeshPipelineDescriptor, String> unsupported = new HashMap<>();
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
            String reason = unsupportedReason(failure);
            unsupported.put(descriptor, reason);
            warnUnsupported(backend, descriptor, reason);
            return null;
        }
    }

    public record GenerationStats(int compiled, int unsupported) {}

    /** Compile a resource generation without publishing a partial set of GPU handles. The
     * caller owns the render-thread reload boundary and supplies descriptors for the new sources.
     * Explicit backend rejection is cached for this generation; real compile/device failures
     * discard all staged handles and leave the previous generation untouched. */
    GenerationStats replaceGeneration(AdvancedShaderBackend backend,
                                       Collection<MeshPipelineDescriptor> descriptors,
                                       FrameResourceRetirementQueue retirement) {
        Objects.requireNonNull(backend, "backend");
        Objects.requireNonNull(descriptors, "descriptors");
        Objects.requireNonNull(retirement, "retirement");
        if (owner != null && owner != backend)
            throw new IllegalArgumentException("Native pipeline cache belongs to another backend");
        var staged = new HashMap<MeshPipelineDescriptor, RhiMeshPipeline>();
        var rejected = new HashMap<MeshPipelineDescriptor, String>();
        try {
            for (var descriptor : descriptors) {
                Objects.requireNonNull(descriptor, "descriptor");
                if (staged.containsKey(descriptor) || rejected.containsKey(descriptor)) continue;
                try {
                    var pipeline = backend.createMeshPipeline(descriptor);
                    if (pipeline == null) throw new IllegalStateException("Backend returned a null native mesh pipeline");
                    staged.put(descriptor, pipeline);
                } catch (UnsupportedOperationException failure) {
                    String reason = unsupportedReason(failure);
                    warnUnsupported(backend, descriptor, reason);
                    rejected.put(descriptor, reason);
                }
            }
        } catch (RuntimeException | Error failure) {
            for (var pipeline : staged.values()) {
                try { pipeline.close(); }
                catch (RuntimeException | Error closeFailure) {
                    if (failure != closeFailure) failure.addSuppressed(closeFailure);
                }
            }
            throw failure;
        }
        // Never close previously submitted handles directly. They belong to the existing
        // resource-manager fence queue. Staged handles have not been visible to submission.
        var previous = pipelines;
        pipelines = staged;
        unsupported = rejected;
        owner = backend;
        for (var pipeline : previous.values()) retirement.retire(pipeline);
        return new GenerationStats(staged.size(), rejected.size());
    }

    private static String unsupportedReason(UnsupportedOperationException failure) {
        String reason = failure.getMessage();
        return reason == null || reason.isBlank() ? "backend supplied no reason" : reason;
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
