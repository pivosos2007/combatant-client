/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.pipeline.world;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

public final class EnvironmentPipelines {
    private static final RenderPipeline.Snippet MESH_UNIFORMS = CombatantRenderPipelines.meshUniforms();
    private static final RenderPipeline.Snippet FOG_UNIFORMS = CombatantRenderPipelines.fogUniforms();

    private EnvironmentPipelines() {}

    @PipelineRegister
    public static final RenderPipeline WORLD_REIMAGINED_SKYBOX_SHADER = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, FOG_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/world_reimagined_skybox_shader"))
            .withVertexFormat(CombatantVertexFormats.POS2, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/fullscreen/fullscreen.vert"))
            .withFragmentShader(shader("world/environment/reimagined_skybox.frag"))
            // FullScreenRenderer binds exactly one RGBA8 world color attachment.
            // Without an explicit color target the pipeline has zero color outputs,
            // and RenderPearl rejects it when setPipeline() is called.
            .withColorTarget(0, com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM)
            .withUniform("SkyboxShader", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
            .withCull(false).build();

    @PipelineRegister
    public static final RenderPipeline WORLD_REIMAGINED_SKYBOX_HDR =
            new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, FOG_UNIFORMS)
                    .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/world_reimagined_skybox_hdr"))
                    .withVertexFormat(CombatantVertexFormats.POS2, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
                    .withVertexShader(shader("common/fullscreen/fullscreen.vert"))
                    .withFragmentShader(shader("world/environment/reimagined_skybox.frag"))
                    .withColorTarget(0, com.mojang.renderpearl.api.GpuFormat.RGBA16_FLOAT)
                    .withUniform("SkyboxShader", UniformType.UNIFORM_BUFFER)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
                    .withCull(false).build();

    @PipelineRegister
    public static final RenderPipeline BLACK_HOLE_HDR = blackHolePipeline("black_hole_hdr", true);

    @PipelineRegister
    public static final RenderPipeline BLACK_HOLE_SDR = blackHolePipeline("black_hole_sdr", false);

    private static RenderPipeline blackHolePipeline(String name, boolean hdr) {
        ExtendedRenderPipelineBuilder builder = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
                .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/" + name))
                .withVertexFormat(CombatantVertexFormats.POS2, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
                .withVertexShader(shader("common/fullscreen/fullscreen.vert"))
                .withFragmentShader(shader("world/environment/reimagined_skybox.frag"))
                .withColorTarget(0, hdr ? com.mojang.renderpearl.api.GpuFormat.RGBA16_FLOAT
                        : com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM)
                .withUniform("SkyboxShader", UniformType.UNIFORM_BUFFER)
                .withSampler("u_BlackHoleTransfer")
                .withShaderDefine("COMBATANT_BLACK_HOLE")
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
                .withCull(false);
        if (!hdr) builder.withShaderDefine("COMBATANT_BLACK_HOLE_SDR");
        return builder.build();
    }

    @PipelineRegister
    public static final RenderPipeline WORLD_REIMAGINED_SKY_PRESENT =
            new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
                    .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/world_reimagined_sky_present"))
                    .withVertexFormat(CombatantVertexFormats.POS2, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
                    .withVertexShader(shader("common/fullscreen/fullscreen.vert"))
                    .withFragmentShader(shader("world/environment/dream_sky_present.frag"))
                    .withColorTarget(0, com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM)
                    .withSampler("u_SkyHDR")
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
                    .withCull(false).build();

    @PipelineRegister
    public static final RenderPipeline WORLD_REIMAGINED_SKY_PRESENT_HDR =
            new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
                    .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/world_reimagined_sky_present_hdr"))
                    .withVertexFormat(CombatantVertexFormats.POS2, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
                    .withVertexShader(shader("common/fullscreen/fullscreen.vert"))
                    .withFragmentShader(shader("world/environment/dream_sky_present_linear.frag"))
                    .withColorTarget(0, com.mojang.renderpearl.api.GpuFormat.RGBA16_FLOAT)
                    .withSampler("u_SkyHDR")
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
                    .withCull(false).build();

    @PipelineRegister
    public static final RenderPipeline DREAM_CLOUD_COMPOSITE = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/dream_cloud_composite"))
            .withVertexFormat(CombatantVertexFormats.POS2, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/fullscreen/fullscreen.vert"))
            .withFragmentShader(shader("world/environment/dream_cloud_composite.frag"))
            .withColorTarget(0, com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM)
            .withSampler("u_Clouds")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT).withCull(false).build();

    @PipelineRegister
    public static final RenderPipeline DREAM_CLOUD_COMPOSITE_HDR =
            new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
                    .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/dream_cloud_composite_hdr"))
                    .withVertexFormat(CombatantVertexFormats.POS2, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
                    .withVertexShader(shader("common/fullscreen/fullscreen.vert"))
                    .withFragmentShader(shader("world/environment/dream_cloud_composite_hdr.frag"))
                    .withColorTarget(0, com.mojang.renderpearl.api.GpuFormat.RGBA16_FLOAT)
                    .withSampler("u_Clouds")
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
                    .withBlend(BlendFunction.TRANSLUCENT).withCull(false).build();

    private static Identifier shader(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/" + path);
    }
}
