/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.pipeline;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import combatant.client.mixininterface.IRenderPipeline;
import combatant.client.render.engine.rhi.clip.ShapeClipRenderPassContract;
import net.minecraft.resources.Identifier;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Central metadata registry for all Combatant render pipelines.
 */
public final class RenderPipelineRegistry {
    private static final RenderPipelineRegistry GLOBAL = new RenderPipelineRegistry();

    private final Map<String, RenderPipelineSpec> byId = new LinkedHashMap<>();
    private final Map<RenderPipeline, RenderPipelineSpec> byNativePipeline = new IdentityHashMap<>();

    public static RenderPipelineRegistry global() {
        return GLOBAL;
    }

    private static RenderPipelineSpec specFromNative(RenderPipeline pipeline, PipelineMetadata declaredMetadata) {
        PipelineKey key = PipelineKey.of(pipeline);
        com.mojang.renderpearl.api.pipeline.PrimitiveTopology primitive = pipeline != null
                ? pipeline.getPrimitiveTopology()
                : com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES;
        VertexFormat format = pipeline != null ? pipeline.getVertexFormatBinding(0) : null;
        boolean lineMode = primitive == com.mojang.renderpearl.api.pipeline.PrimitiveTopology.LINES
                || primitive == com.mojang.renderpearl.api.pipeline.PrimitiveTopology.DEBUG_LINES
                || primitive == com.mojang.renderpearl.api.pipeline.PrimitiveTopology.DEBUG_LINE_STRIP;
        PipelineMetadata metadata = declaredMetadata != null ? declaredMetadata
                : pipeline instanceof IRenderPipeline combatantPipeline
                ? combatantPipeline.combatant$getMetadata() : null;
        if (metadata == null) metadata = PipelineMetadata.builder(PipelineDomain.UNKNOWN).build();
        boolean clipSupport = pipeline instanceof IRenderPipeline combatantPipeline
                && combatantPipeline.combatant$getShapeClipContract() != ShapeClipRenderPassContract.NONE;
        DepthPolicy depth = metadata.depthPolicy() != DepthPolicy.NONE
                ? metadata.depthPolicy()
                : inferDepthPolicy(key.path(), pipeline);
        metadata = metadata.toBuilder()
                .lineMode(lineMode)
                .clipSupport(metadata.clipSupport() || clipSupport)
                .depthPolicy(depth)
                .build();

        UniformLayoutSpec.Builder uniforms = UniformLayoutSpec.builder();
        metadata.requiredUniforms().forEach(uniforms::uniform);
        metadata.samplers().forEach(uniforms::sampler);

        return RenderPipelineSpec.builder(key)
                .vertexLayout(VertexLayoutSpec.of(metadata.vertexLayoutId(), format, primitive))
                .depth(depth)
                .vertexShader(id(pipeline != null ? pipeline.getShaders().get(ShaderType.VERTEX) : null))
                .fragmentShader(id(pipeline != null ? pipeline.getShaders().get(ShaderType.FRAGMENT) : null))
                .uniforms(uniforms.build())
                .metadata(metadata)
                .build();
    }

    private static DepthPolicy inferDepthPolicy(String path, RenderPipeline pipeline) {
        if (pipeline == null || pipeline.getDepthStencilState() == null
                || pipeline.getDepthStencilState().depthTest() == null) {
            return DepthPolicy.NONE;
        }
        return path != null && path.startsWith("pipeline/world_")
                ? DepthPolicy.MAIN_FRAMEBUFFER
                : DepthPolicy.NONE;
    }

    private static String id(Identifier id) {
        return id != null ? id.toString() : "";
    }

    public void register(RenderPipelineSpec spec) {
        if (spec == null) return;
        byId.put(spec.getId(), spec);
    }

    public void register(RenderPipeline pipeline, RenderPipelineSpec spec) {
        if (spec == null) return;
        register(spec);
        if (pipeline != null) byNativePipeline.put(pipeline, spec);
    }

    public void registerNative(RenderPipeline pipeline) {
        RenderPipelineSpec existing = byNativePipeline.get(pipeline);
        register(pipeline, specFromNative(pipeline, pipeline instanceof IRenderPipeline || existing == null
                ? null : existing.metadata()));
    }

    public void registerNative(RenderPipeline pipeline, PipelineMetadata metadata) {
        register(pipeline, specFromNative(pipeline, metadata));
    }

    public RenderPipelineSpec get(String id) {
        return byId.get(id);
    }

    public RenderPipelineSpec get(PipelineKey key) {
        return key != null ? get(key.getId()) : null;
    }

    public RenderPipelineSpec get(RenderPipeline pipeline) {
        if (pipeline == null) return null;
        RenderPipelineSpec spec = byNativePipeline.get(pipeline);
        if (spec != null) return spec;
        spec = byId.get(PipelineKey.of(pipeline).getId());
        if (spec != null) byNativePipeline.put(pipeline, spec);
        return spec;
    }

    /** Resolves backend CreateInfo.name() to the logical pipeline's extension metadata. */
    public RenderPipeline nativeById(String id) {
        if (id == null) return null;
        for (RenderPipeline pipeline : byNativePipeline.keySet()) {
            if (pipeline != null && id.equals(pipeline.getLocation().toString())) return pipeline;
        }
        return null;
    }

    public RenderPipelineSpec require(RenderPipeline pipeline) {
        RenderPipelineSpec spec = get(pipeline);
        if (spec == null) {
            throw new IllegalStateException("Missing RenderPipelineSpec for " + (pipeline != null ? pipeline.getLocation() : "null"));
        }
        return spec;
    }

    public Collection<RenderPipelineSpec> all() {
        return byId.values();
    }

    public int size() {
        return byId.size();
    }

    public void clear() {
        byId.clear();
        byNativePipeline.clear();
    }
}
