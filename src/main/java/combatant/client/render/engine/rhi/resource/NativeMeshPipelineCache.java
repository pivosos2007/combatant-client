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


/**
 * Render-thread cache of native mesh pipelines and explicit unsupported-descriptor results.
 * A populated generation belongs to one advanced shader backend by object identity.
 * Pipeline handles are borrowed until generation replacement or invalidation; the resource
 * manager retires previously published handles through its frame fence queue.
 */
public final class NativeMeshPipelineCache {
    private HashMap<MeshPipelineDescriptor, RhiMeshPipeline> pipelines = new HashMap<>();
    private HashMap<MeshPipelineDescriptor, String> unsupported = new HashMap<>();
    private AdvancedShaderBackend owner;

    /**
     * Returns a cached pipeline or compiles it on first acquisition. An explicit backend
     * {@link UnsupportedOperationException} is cached as an unavailable result for this
     * descriptor; other failures propagate and are not cached as unsupported.
     *
     * @param backend active backend; the first acquisition binds the cache to its identity
     * @param descriptor non-null pipeline key
     * @return borrowed pipeline, or null for an explicitly unsupported descriptor
     * @throws IllegalArgumentException if either argument is null or the backend differs from the owner
     * @throws IllegalStateException if the backend returns a null pipeline
     */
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
            long start = System.nanoTime();
            RhiMeshPipeline pipeline = backend.createMeshPipeline(descriptor);
            if (pipeline == null) throw new IllegalStateException("Backend returned a null native mesh pipeline");
            pipelines.put(descriptor, pipeline);
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            if (elapsedMs >= 50) DebugLog.info("[RHI] On-demand pipeline {} took {} ms", descriptor.label(), elapsedMs);
            return pipeline;
        } catch (UnsupportedOperationException failure) {
            String reason = unsupportedReason(failure);
            unsupported.put(descriptor, reason);
            warnUnsupported(backend, descriptor, reason);
            return null;
        }
    }

    /**
     * Counts unique descriptor outcomes of a successfully published generation.
     *
     * @param compiled number of native pipelines staged and published
     * @param unsupported number of descriptors explicitly rejected by the backend
     */
    public record GenerationStats(int compiled, int unsupported) {}

    /**
     * Compiles distinct descriptors into a staging cache before publication. Explicit backend
     * rejection is recorded as unsupported. Other runtime failures or errors during staging
     * trigger attempts to close all staged handles and preserve the previous cache; cleanup
     * failures are attached to the original failure. After successful staging, previous
     * published handles are transferred to deferred retirement, not closed immediately.
     *
     * @param backend non-null backend, matching the current owner if already bound
     * @param descriptors replacement descriptor collection, with non-null elements
     * @param retirement owning backend's retirement queue
     * @return unique descriptor outcome counts for the published generation
     * @throws NullPointerException if an argument or descriptor is null
     * @throws IllegalArgumentException if the backend differs from the current owner
     * @throws IllegalStateException if the backend returns a null pipeline
     */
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

    /**
     * @return backend rejection message, or a diagnostic placeholder when absent or blank
     */
    private static String unsupportedReason(UnsupportedOperationException failure) {
        String reason = failure.getMessage();
        return reason == null || reason.isBlank() ? "backend supplied no reason" : reason;
    }

    /**
     * Reports an unsupported pipeline using the backend class, descriptor label and fragment
     * shader as the warn-once key; multiple descriptors can share this diagnostic key.
     */
    private static void warnUnsupported(AdvancedShaderBackend backend, MeshPipelineDescriptor descriptor, String reason) {
        DebugLog.warnOnce("rhi.native-pipeline." + backend.getClass().getName() + "." + descriptor.label()
                        + "." + descriptor.fragmentShader(),
                "[RHI] Native pipeline {} unavailable: {}", descriptor.label(), reason);
    }

    /**
     * Transfers all published pipeline handles to the owning retirement queue, clears cached
     * rejections and releases backend affinity. Previously borrowed handles must no longer
     * be recorded after invalidation.
     *
     * @param retirement queue ordered with the last submissions on the owning backend
     */
    void retireAll(FrameResourceRetirementQueue retirement) {
        for (RhiMeshPipeline pipeline : pipelines.values()) retirement.retire(pipeline);
        pipelines.clear();
        unsupported.clear();
        owner = null;
    }
}
