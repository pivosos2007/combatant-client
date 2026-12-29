/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.hdr;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IRenderPipeline;
import combatant.client.render.engine.pipeline.PipelineColorFormats;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Keeps fullscreen post-processing output formats aligned with Combatant's HDR ping-pong buffers.
 * Variants are created only during a Combatant-owned HDR frame.
 */
public final class HdrFullscreenPipelines {
    private static final Map<RenderPipeline, RenderPipeline> HDR_VARIANTS = new WeakHashMap<>();

    private HdrFullscreenPipelines() { }

    public static RenderPipeline forAttachment(RenderPipeline pipeline, GpuTextureView attachment) {
        if (!HdrScene.active() || pipeline == null || attachment == null
                || attachment.texture().getFormat() != SceneColor.FORMAT
                || pipeline.getLocation() == null || !"combatant".equals(pipeline.getLocation().getNamespace())
                || !(pipeline instanceof IRenderPipeline extended)
                || extended.combatant$getMetadata() == null
                || !extended.combatant$getMetadata().fullscreen()
                || pipeline.getColorTargetStates().size() != 1) {
            return pipeline;
        }

        RenderPipeline variant = variantFor(pipeline);
        if (variant != pipeline) {
            RenderPipelineRegistry registry = RenderPipelineRegistry.global();
            if (registry.get(variant) == null) registry.registerPipeline(variant);
        }
        return variant;
    }

    static RenderPipeline variantFor(RenderPipeline pipeline) {
        if (pipeline instanceof Variant || pipeline.getColorTargetStates().size() != 1) return pipeline;
        ColorTargetState original = pipeline.getColorTargetStates().getFirst();
        if (original == null) return pipeline;
        GpuFormat declared = PipelineColorFormats.first(pipeline);
        if (declared != GpuFormat.RGBA8_UNORM && declared != SceneColor.FORMAT) return pipeline;
        boolean managed = pipeline.getShaderDefines().flags().contains(HdrPipelineVariants.MANAGED_COLOR)
                && !pipeline.getShaderDefines().flags().contains(HdrPipelineVariants.LINEAR_COLOR);
        if (declared == SceneColor.FORMAT && !managed) return pipeline;
        synchronized (HDR_VARIANTS) {
            return HDR_VARIANTS.computeIfAbsent(pipeline, HdrFullscreenPipelines::createHdrVariant);
        }
    }

    public static RenderPipeline hdrVariantFor(RenderPipeline pipeline) {
        return variantFor(pipeline);
    }

    private static RenderPipeline createHdrVariant(RenderPipeline pipeline) {
        return new Variant(pipeline);
    }

    private static final class Variant extends RenderPipeline {
        private Variant(RenderPipeline pipeline) {
            super(pipeline.getLocation().withSuffix("__fullscreen_hdr"),
                    pipeline.getShaders(), HdrPipelineVariants.variantDefines(pipeline, false,
                            pipeline.getShaderDefines().flags().contains(HdrPipelineVariants.MANAGED_COLOR)),
                    pipeline.getBindGroupLayouts(),
                    pipeline.getColorTargetStates().toArray(ColorTargetState[]::new),
                    pipeline.getDepthStencilState(), pipeline.getPolygonMode(), pipeline.isCull(),
                    pipeline.getVertexFormatBindings().toArray(VertexFormat[]::new),
                    pipeline.getPrimitiveTopology(), pipeline.pushConstantSize());
            PipelineColorFormats.register(this, List.of(SceneColor.FORMAT));
            if (pipeline instanceof IRenderPipeline source && (Object) this instanceof IRenderPipeline destination) {
                destination.combatant$setMetadata(source.combatant$getMetadata());
                destination.combatant$setContract(source.combatant$getContract());
                destination.combatant$setLineSmooth(source.combatant$getLineSmooth());
            }
        }
    }
}
