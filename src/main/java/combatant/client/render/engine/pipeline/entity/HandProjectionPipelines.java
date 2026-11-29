/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.pipeline.entity;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

public final class HandProjectionPipelines {
    private HandProjectionPipelines() {}

    @PipelineRegister
    public static final RenderPipeline BOUNDS = build("bounds", false, "HandProjectionBounds", "u_Input");

    @PipelineRegister
    public static final RenderPipeline FILTER = build("filter", false, "HandProjectionFilter", "u_Input");

    @PipelineRegister
    public static final RenderPipeline FILTER_HDR = build("filter", true, "HandProjectionFilter", "u_Input");

    @PipelineRegister
    public static final RenderPipeline OUTLINE = build("outline", false, "HandProjection", "u_Src", "u_Mask", "u_Blur", "u_Bounds");

    @PipelineRegister
    public static final RenderPipeline OUTLINE_HDR = build("outline", true, "HandProjection", "u_Src", "u_Mask", "u_Blur", "u_Bounds");

    @PipelineRegister
    public static final RenderPipeline HOLOGRAM = build("hologram", false, "HandProjection", "u_Src", "u_Scene", "u_Mask", "u_Bounds");

    @PipelineRegister
    public static final RenderPipeline HOLOGRAM_HDR = build("hologram", true, "HandProjection", "u_Src", "u_Scene", "u_Mask", "u_Bounds");

    @PipelineRegister
    public static final RenderPipeline FLAME_HISTORY = build("flame_history", false, "HandProjection", "u_Mask", "u_History", "u_Bounds");

    @PipelineRegister
    public static final RenderPipeline FLAME_COMPOSITE = build("flame_composite", false, "HandProjection", "u_Src", "u_Mask", "u_History");

    @PipelineRegister
    public static final RenderPipeline FLAME_COMPOSITE_HDR = build("flame_composite", true, "HandProjection", "u_Src", "u_Mask", "u_History");

    private static RenderPipeline build(String name, boolean hdr, String block, String... samplers) {
        var builder = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
                .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/hand_projection_" + name + (hdr ? "_hdr" : "")))
                .withVertexFormat(CombatantVertexFormats.POS2, PrimitiveTopology.TRIANGLES)
                .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/fullscreen/fullscreen.vert"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/entity/hand/hand_projection_" + name + ".frag"))
                .withUniform(block, UniformType.UNIFORM_BUFFER)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false).withoutBlend().withCull(false);
        for (String sampler : samplers) builder.withSampler(sampler);
        if (hdr) builder.withShaderDefine(HdrPipelineVariants.LINEAR_COLOR).withColorTarget(0, GpuFormat.RGBA16_FLOAT);
        return builder.build();
    }
}
