/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.collapse;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import net.minecraft.resources.Identifier;

public final class ModelCollapsePipelines {
    private ModelCollapsePipelines() {}

    @PipelineRegister
    public static final RenderPipeline SOLID = new ExtendedRenderPipelineBuilder(
            CombatantRenderPipelines.meshUniforms(), CombatantRenderPipelines.fogUniforms())
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/model_collapse"))
            .withDomain(PipelineDomain.WORLD)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/world/effects/model_collapse.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/world/effects/model_collapse.frag"))
            .withShaderDefine(HdrPipelineVariants.MANAGED_COLOR)
            .withSampler("u_Texture")
            .withDepthTestFunction(DepthTestFunction.GEQUAL_DEPTH_TEST)
            .withDepthWrite(true)
            .withoutBlend()
            .withCull(false)
            .build();
}
