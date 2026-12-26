/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ComputePipelineDescriptor;
import combatant.client.render.engine.rhi.shader.RhiComputePipeline;
import combatant.client.util.logging.DebugLog;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;

/**
 * Render-thread cache of native compute pipelines and explicit unsupported-descriptor results.
 * A populated cache belongs to one advanced shader backend by object identity. Handles are
 * borrowed until cache invalidation; the resource manager retires them through its frame queue.
 */
public final class NativeComputePipelineCache {
    private HashMap<ComputePipelineDescriptor, RhiComputePipeline> pipelines = new HashMap<>();
    private HashMap<ComputePipelineDescriptor, String> unsupported = new HashMap<>();
    private AdvancedShaderBackend owner;

    /**
     * Returns a cached compute pipeline or compiles it on first acquisition. An explicit backend
     * {@link UnsupportedOperationException} is cached as unavailable for this descriptor; other
     * failures propagate and are not cached as unsupported.
     *
     * @param backend active backend; the first acquisition binds the cache to its identity
     * @param descriptor non-null pipeline key
     * @return borrowed pipeline, or null for an explicitly unsupported descriptor
     * @throws IllegalArgumentException if either argument is null or the backend differs from the owner
     * @throws IllegalStateException if the backend returns a null pipeline
     */
    public @Nullable RhiComputePipeline acquire(AdvancedShaderBackend backend, ComputePipelineDescriptor descriptor) {
        if (backend == null || descriptor == null) throw new IllegalArgumentException("Compute pipeline descriptor/backend");
        if (owner != null && owner != backend) throw new IllegalArgumentException("Native compute pipeline cache belongs to another backend");
        owner = backend;
        RhiComputePipeline existing = pipelines.get(descriptor);
        if (existing != null) return existing;
        String unavailable = unsupported.get(descriptor);
        if (unavailable != null) {
            warnUnsupported(backend, descriptor, unavailable);
            return null;
        }
        try {
            long start = System.nanoTime();
            RhiComputePipeline pipeline = backend.createComputePipeline(descriptor);
            if (pipeline == null) throw new IllegalStateException("Backend returned a null native compute pipeline");
            pipelines.put(descriptor, pipeline);
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            if (elapsedMs >= 50) DebugLog.info("[RHI] On-demand compute pipeline {} took {} ms", descriptor.label(), elapsedMs);
            return pipeline;
        } catch (UnsupportedOperationException failure) {
            String reason = unsupportedReason(failure);
            unsupported.put(descriptor, reason);
            warnUnsupported(backend, descriptor, reason);
            return null;
        }
    }

    /**
     * Transfers all cached handles to the owning retirement queue, clears rejections and releases
     * backend affinity. Borrowed handles must not be used after invalidation.
     *
     * @param retirement queue ordered with the last submissions on the owning backend
     */
    void retireAll(FrameResourceRetirementQueue retirement) {
        for (RhiComputePipeline pipeline : pipelines.values()) retirement.retire(pipeline);
        pipelines.clear();
        unsupported.clear();
        owner = null;
    }

    private static String unsupportedReason(UnsupportedOperationException failure) {
        String reason = failure.getMessage();
        return reason == null || reason.isBlank() ? "backend supplied no reason" : reason;
    }

    private static void warnUnsupported(AdvancedShaderBackend backend, ComputePipelineDescriptor descriptor, String reason) {
        DebugLog.warnOnce("rhi.native-compute-pipeline." + backend.getClass().getName() + "." + descriptor.label(),
                "[RHI] Native compute pipeline {} unavailable: {}", descriptor.label(), reason);
    }
}
