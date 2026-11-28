/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.lootview;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.pipeline.BlendFunctions;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import net.minecraft.resources.Identifier;

public final class LootViewPipelines {
    private LootViewPipelines() {}

    @PipelineRegister
    public static final RenderPipeline ADDITIVE_NO_DEPTH = new ExtendedRenderPipelineBuilder(CombatantRenderPipelines.meshUniforms())
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/loot_view_additive"))
            .withDomain(PipelineDomain.WORLD)
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, PrimitiveTopology.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/geometry/pos_color.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/geometry/pos_color.frag"))
            .withShaderDefine(HdrPipelineVariants.MANAGED_COLOR)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunctions.ALPHA_ADDITIVE)
            .withCull(false)
            .build();
}
