/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiColorAttachment;
import combatant.client.render.engine.rhi.RhiSamplerBinding;
import combatant.client.render.engine.rhi.RhiUniformBinding;
import combatant.client.render.engine.rhi.RenderPassCompatibility;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;

import java.util.List;
import java.util.Objects;

/**
 * Common pass-grouping and multi-draw compatibility decisions shared by backend implementations.
 *
 * <p>Inputs are narrow draw facts, not concrete draw commands or driver handles. The planner
 * never reorders, culls or combines commands: it only reports whether adjacent commands may
 * share a render pass or participate in one hardware multi-draw group. Pipeline-specific
 * exclusions (for example rig pipelines) stay at the runtime boundary.</p>
 */
public final class RhiDrawBatchPlanner {
    private RhiDrawBatchPlanner() {
    }

    /** Returns whether a draw command has a mesh with at least one index. */
    public static boolean drawable(@Nullable GpuMeshHandle mesh) {
        return mesh != null && mesh.indexCount() > 0;
    }

    /** Returns whether adjacent ordinary draws may continue the current render pass. */
    public static boolean sharesRenderPass(List<RhiColorAttachment> firstColors,
                                           @Nullable GpuTextureView firstDepth,
                                           @Nullable GpuMeshHandle nextMesh,
                                           List<RhiColorAttachment> nextColors,
                                           @Nullable GpuTextureView nextDepth,
                                           boolean nextClearsDepth) {
        return drawable(nextMesh)
                && RenderPassCompatibility.canContinue(firstColors, firstDepth, nextColors, nextDepth, nextClearsDepth);
    }

    /**
     * Zero-allocation multi-draw compatibility check matching {@link MultiDrawKey#compatibleWith(MultiDrawKey)}
     * without allocating keys or copying binding lists.
     */
    public static boolean canMultiDrawTogether(@Nullable GpuMeshHandle firstMesh,
                                               @Nullable RenderPipeline firstPipeline,
                                               float firstLineWidth,
                                               @Nullable Matrix4fc firstTransform,
                                               @Nullable NativeDrawScissor firstScissor,
                                               @Nullable List<RhiUniformBinding> firstUniforms,
                                               @Nullable List<RhiSamplerBinding> firstSamplers,
                                               int firstInstanceCount,
                                               @Nullable GpuMeshHandle nextMesh,
                                               @Nullable RenderPipeline nextPipeline,
                                               float nextLineWidth,
                                               @Nullable Matrix4fc nextTransform,
                                               @Nullable NativeDrawScissor nextScissor,
                                               @Nullable List<RhiUniformBinding> nextUniforms,
                                               @Nullable List<RhiSamplerBinding> nextSamplers,
                                               int nextInstanceCount) {
        if (firstMesh == null || nextMesh == null) return false;
        if (firstInstanceCount != 1 || nextInstanceCount != 1) return false;
        if (firstMesh.indexCount() <= 0 || nextMesh.indexCount() <= 0) return false;
        return firstPipeline == nextPipeline
                && firstMesh.vertexBuffer() == nextMesh.vertexBuffer()
                && firstMesh.indexBuffer() == nextMesh.indexBuffer()
                && firstMesh.indexType() == nextMesh.indexType()
                && Float.compare(firstLineWidth, nextLineWidth) == 0
                && Objects.equals(firstTransform, nextTransform)
                && Objects.equals(firstScissor, nextScissor)
                && listEquals(firstUniforms, nextUniforms)
                && listEquals(firstSamplers, nextSamplers);
    }

    private static boolean listEquals(@Nullable List<?> first, @Nullable List<?> second) {
        if (first == second) return true;
        int firstSize = first == null ? 0 : first.size();
        int secondSize = second == null ? 0 : second.size();
        if (firstSize != secondSize) return false;
        if (firstSize == 0) return true;
        for (int i = 0; i < firstSize; i++) {
            if (!Objects.equals(first.get(i), second.get(i))) return false;
        }
        return true;
    }

    /**
     * Immutable compatibility key for one multi-draw candidate. Buffers and views are compared
     * by identity where the underlying backend does; value equality is used for descriptors.
     * The key retains no resources.
     */
    public record MultiDrawKey(RenderPipeline pipeline,
                               @Nullable GpuBuffer vertexBuffer,
                               @Nullable GpuBuffer indexBuffer,
                               @Nullable IndexType indexType,
                               float lineWidth,
                               @Nullable Matrix4fc transform,
                               @Nullable NativeDrawScissor scissor,
                               List<RhiUniformBinding> uniforms,
                               List<RhiSamplerBinding> samplers,
                               int instanceCount,
                               int indexCount) {
        public MultiDrawKey {
            uniforms = uniforms == null ? List.of() : List.copyOf(uniforms);
            samplers = samplers == null ? List.of() : List.copyOf(samplers);
        }

        /** Builds a narrow key from borrowable mesh fields without retaining them. */
        public static MultiDrawKey of(GpuMeshHandle mesh, RenderPipeline pipeline, float lineWidth,
                                      @Nullable Matrix4fc transform, @Nullable NativeDrawScissor scissor,
                                      List<RhiUniformBinding> uniforms, List<RhiSamplerBinding> samplers,
                                      int instanceCount) {
            Objects.requireNonNull(mesh, "mesh");
            return new MultiDrawKey(pipeline, mesh.vertexBuffer(), mesh.indexBuffer(), mesh.indexType(),
                    lineWidth, transform, scissor, uniforms, samplers, instanceCount, mesh.indexCount());
        }

        /** Returns whether this draw is eligible for the backend's single-instance multi-draw path. */
        public boolean multiDrawCandidate() {
            return instanceCount == 1 && indexCount > 0;
        }

        /** Tests all descriptor/state equality rules required to merge with {@code next}. */
        public boolean compatibleWith(MultiDrawKey next) {
            return next != null && compatibleBuffers(pipeline, vertexBuffer, indexBuffer, indexType,
                    lineWidth, transform, scissor, uniforms, samplers, instanceCount, indexCount,
                    next.pipeline, next.vertexBuffer, next.indexBuffer, next.indexType,
                    next.lineWidth, next.transform, next.scissor, next.uniforms, next.samplers,
                    next.instanceCount, next.indexCount);
        }
    }

    /**
     * Tests multi-draw compatibility directly from borrowable draw facts without constructing
     * {@link MultiDrawKey} records or copying binding lists. Semantics match
     * {@link MultiDrawKey#compatibleWith(MultiDrawKey)}.
     */
    public static boolean compatible(@Nullable RenderPipeline pipeline,
                                     @Nullable GpuMeshHandle mesh,
                                     float lineWidth,
                                     @Nullable Matrix4fc transform,
                                     @Nullable NativeDrawScissor scissor,
                                     @Nullable List<RhiUniformBinding> uniforms,
                                     @Nullable List<RhiSamplerBinding> samplers,
                                     int instanceCount,
                                     @Nullable RenderPipeline nextPipeline,
                                     @Nullable GpuMeshHandle nextMesh,
                                     float nextLineWidth,
                                     @Nullable Matrix4fc nextTransform,
                                     @Nullable NativeDrawScissor nextScissor,
                                     @Nullable List<RhiUniformBinding> nextUniforms,
                                     @Nullable List<RhiSamplerBinding> nextSamplers,
                                     int nextInstanceCount) {
        if (mesh == null || nextMesh == null) return false;
        return compatibleBuffers(pipeline, mesh.vertexBuffer(), mesh.indexBuffer(), mesh.indexType(),
                lineWidth, transform, scissor, uniforms, samplers, instanceCount, mesh.indexCount(),
                nextPipeline, nextMesh.vertexBuffer(), nextMesh.indexBuffer(), nextMesh.indexType(),
                nextLineWidth, nextTransform, nextScissor, nextUniforms, nextSamplers,
                nextInstanceCount, nextMesh.indexCount());
    }

    private static boolean compatibleBuffers(@Nullable RenderPipeline pipeline,
                                             @Nullable GpuBuffer vertexBuffer,
                                             @Nullable GpuBuffer indexBuffer,
                                             @Nullable IndexType indexType,
                                             float lineWidth,
                                             @Nullable Matrix4fc transform,
                                             @Nullable NativeDrawScissor scissor,
                                             @Nullable List<RhiUniformBinding> uniforms,
                                             @Nullable List<RhiSamplerBinding> samplers,
                                             int instanceCount,
                                             int indexCount,
                                             @Nullable RenderPipeline nextPipeline,
                                             @Nullable GpuBuffer nextVertexBuffer,
                                             @Nullable GpuBuffer nextIndexBuffer,
                                             @Nullable IndexType nextIndexType,
                                             float nextLineWidth,
                                             @Nullable Matrix4fc nextTransform,
                                             @Nullable NativeDrawScissor nextScissor,
                                             @Nullable List<RhiUniformBinding> nextUniforms,
                                             @Nullable List<RhiSamplerBinding> nextSamplers,
                                             int nextInstanceCount,
                                             int nextIndexCount) {
        List<RhiUniformBinding> currentUniforms = uniforms == null ? List.of() : uniforms;
        List<RhiUniformBinding> followingUniforms = nextUniforms == null ? List.of() : nextUniforms;
        List<RhiSamplerBinding> currentSamplers = samplers == null ? List.of() : samplers;
        List<RhiSamplerBinding> followingSamplers = nextSamplers == null ? List.of() : nextSamplers;
        return pipeline == nextPipeline
                && vertexBuffer == nextVertexBuffer
                && indexBuffer == nextIndexBuffer
                && indexType == nextIndexType
                && indexCount > 0
                && Float.compare(lineWidth, nextLineWidth) == 0
                && Objects.equals(transform, nextTransform)
                && Objects.equals(scissor, nextScissor)
                && currentUniforms.equals(followingUniforms)
                && currentSamplers.equals(followingSamplers)
                && nextInstanceCount == 1
                && nextIndexCount > 0;
    }
}
