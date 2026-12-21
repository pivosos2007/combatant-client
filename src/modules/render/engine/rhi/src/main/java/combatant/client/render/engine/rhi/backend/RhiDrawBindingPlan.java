/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.rhi.RhiDrawSupport;
import combatant.client.render.engine.rhi.pipeline.PipelineMetadata;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;

/**
 * Backend-neutral decision of which runtime-filled uniform blocks a draw requires.
 * Metadata and pipeline queries are resolved before backend binding so both GL and Vulkan
 * apply the same condition. Existing explicit command bindings take precedence.
 *
 * @param meshData whether MeshData must be supplied
 * @param uiBatch whether UIBatch must be supplied when the command did not bind it
 * @param dynamicTransforms whether DynamicTransforms must be supplied when not explicitly bound
 */
public record RhiDrawBindingPlan(boolean meshData, boolean uiBatch, boolean dynamicTransforms) {
    /**
     * Computes runtime uniform requirements for one draw.
     *
     * @param metadata resolved pipeline metadata, or null
     * @param pipeline concrete pipeline identity, or null
     * @param explicitUiBatch whether the command already binds UIBatch
     * @param explicitDynamicTransforms whether the command already binds DynamicTransforms
     * @param transformCache per-pipeline cache for dynamic transform inspection, or null
     * @return immutable binding plan
     */
    public static RhiDrawBindingPlan resolve(@Nullable PipelineMetadata metadata,
                                             @Nullable RenderPipeline pipeline,
                                             boolean explicitUiBatch,
                                             boolean explicitDynamicTransforms,
                                             @Nullable IdentityHashMap<RenderPipeline, Boolean> transformCache) {
        boolean meshData = RhiDrawSupport.requiresUniform(metadata, "MeshData");
        boolean uiBatch = RhiDrawSupport.requiresUniform(metadata, "UIBatch") && !explicitUiBatch;
        boolean dynamicTransforms = RhiDrawSupport.pipelineUsesDynamicTransforms(transformCache, pipeline)
                && !explicitDynamicTransforms;
        return new RhiDrawBindingPlan(meshData, uiBatch, dynamicTransforms);
    }
}
