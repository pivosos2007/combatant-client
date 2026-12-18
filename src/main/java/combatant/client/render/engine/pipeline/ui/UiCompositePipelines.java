/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.pipeline.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

/** UI color composition, coverage filtering and independent linear light accumulation. */
public final class UiCompositePipelines {
    private UiCompositePipelines() {}

    /** Replaces the destination with the complete composited color and alpha; hardware blending is disabled. */
    @PipelineRegister
    public static final RenderPipeline COMPOSITE = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_surface_composite"))
            .withDomain(PipelineDomain.FULLSCREEN)
            .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/ui/effects/ui_surface_composite.frag"))
            .withSampler("u_CompositeSource")
            .withSampler("u_CompositeDestination")
            .withSampler("u_CompositeEmission")
            .withSampler("u_CompositeClip")
            .withUniform("UIComposite", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withoutBlend()
            .withColorTarget(0, GpuFormat.RGBA8_UNORM)
            .withCull(false)
            .build();
    /** Writes alpha-only mask intermediates or their tinted premultiplied result. */
    @PipelineRegister
    public static final RenderPipeline COVERAGE_FILTER = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_coverage_filter"))
            .withDomain(PipelineDomain.FULLSCREEN)
            .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/ui/effects/ui_coverage_filter.frag"))
            .withSampler("u_CoverageInput")
            .withUniform("UICoverageFilter", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withoutBlend()
            .withColorTarget(0, GpuFormat.RGBA8_UNORM)
            .withCull(false)
            .build();
    /** Composes a shadow or merges premultiplied inner and outer shadow stacks. */
    @PipelineRegister
    public static final RenderPipeline SPATIAL_LAYER = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_spatial_layer"))
            .withDomain(PipelineDomain.FULLSCREEN)
            .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/ui/effects/ui_spatial_layer.frag"))
            .withSampler("u_SpatialCurrent")
            .withSampler("u_SpatialMask")
            .withUniform("UISpatialLayer", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withoutBlend()
            .withColorTarget(0, GpuFormat.RGBA8_UNORM)
            .withCull(false)
            .build();
    /** Accumulates linear RGB energy with zero alpha, without a display-referred clamp. */
    @PipelineRegister
    public static final RenderPipeline LIGHT_EMISSION = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_light_emission"))
            .withDomain(PipelineDomain.FULLSCREEN)
            .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/ui/effects/ui_light_emission.frag"))
            .withSampler("u_EmissionSource")
            .withSampler("u_EmissionMask")
            .withSampler("u_EmissionPrevious")
            .withUniform("UIEmission", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withoutBlend()
            .withColorTarget(0, GpuFormat.RGBA16_FLOAT)
            .withCull(false)
            .build();
    /** Bright-pass, normalized separable RGB filtering and independent emission merge. */
    @PipelineRegister
    public static final RenderPipeline BLOOM = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_bloom"))
            .withDomain(PipelineDomain.FULLSCREEN)
            .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/ui/effects/ui_bloom.frag"))
            .withSampler("u_BloomInput")
            .withSampler("u_BloomEnergy")
            .withUniform("UIBloom", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withoutBlend()
            .withColorTarget(0, GpuFormat.RGBA16_FLOAT)
            .withCull(false)
            .build();
    /** Filters isolated premultiplied display RGBA8 or resolves constant strength. */
    @PipelineRegister
    public static final RenderPipeline CONTENT_BLUR = contentBlur(GpuFormat.RGBA8_UNORM, false);
    /** Resolves independent composed radius and strength fields for display RGBA8. */
    @PipelineRegister
    public static final RenderPipeline CONTENT_BLUR_RESOLVE = contentBlurResolve(GpuFormat.RGBA8_UNORM, false);
    /** Filters independent linear RGB16F energy with zero alpha, without a display clamp. */
    @PipelineRegister
    public static final RenderPipeline CONTENT_BLUR_EMISSION = contentBlur(GpuFormat.RGBA16_FLOAT, true);
    /** Resolves the same fields for independent linear RGB16F energy. */
    @PipelineRegister
    public static final RenderPipeline CONTENT_BLUR_EMISSION_RESOLVE = contentBlurResolve(GpuFormat.RGBA16_FLOAT, true);

    /** Same shader and binding ABI for each attachment format; no HDR scene state is needed. */
    private static RenderPipeline contentBlur(GpuFormat format, boolean emission) {
        return new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
                .withLocation(Identifier.fromNamespaceAndPath("combatant", emission
                        ? "pipeline/ui_content_blur_emission" : "pipeline/ui_content_blur"))
                .withDomain(PipelineDomain.FULLSCREEN)
                .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
                .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/ui/effects/ui_content_blur.frag"))
                .withSampler("u_ContentBlurInput")
                .withSampler("u_ContentBlurLevel1")
                .withUniform("UIContentBlur", UniformType.UNIFORM_BUFFER)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withoutBlend()
                .withColorTarget(0, format)
                .withCull(false)
                .build();
    }

    /** Field resolve has identical sampled table layout for both formats. */
    private static RenderPipeline contentBlurResolve(GpuFormat format, boolean emission) {
        return new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
                .withLocation(Identifier.fromNamespaceAndPath("combatant", emission
                        ? "pipeline/ui_content_blur_emission_resolve" : "pipeline/ui_content_blur_resolve"))
                .withDomain(PipelineDomain.FULLSCREEN)
                .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
                .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/ui/effects/ui_content_blur_resolve.frag"))
                .withSampler("u_ContentBlurInput")
                .withSampler("u_ContentBlurLevel1")
                .withSampler("u_ContentBlurLevel2")
                .withSampler("u_ContentBlurLevel3")
                .withSampler("u_ContentBlurRadiusTable")
                .withSampler("u_ContentBlurStrengthTable")
                .withUniform("UIContentBlurResolve", UniformType.UNIFORM_BUFFER)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withoutBlend()
                .withColorTarget(0, format)
                .withCull(false)
                .build();
    }
    /** Carries RGB energy independently of display color and alpha coverage. */
    @PipelineRegister
    public static final RenderPipeline EMISSION_TRANSPORT = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_emission_transport"))
            .withDomain(PipelineDomain.FULLSCREEN)
            .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/ui/effects/ui_emission_transport.frag"))
            .withSampler("u_TransportCoverage")
            .withSampler("u_TransportIncoming")
            .withSampler("u_TransportPrevious")
            .withSampler("u_TransportClip")
            .withUniform("UIComposite", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withoutBlend()
            .withColorTarget(0, GpuFormat.RGBA16_FLOAT)
            .withCull(false)
            .build();
}
