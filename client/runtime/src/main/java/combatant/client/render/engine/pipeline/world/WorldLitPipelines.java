/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.pipeline.world;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

/** Opaque and cutout world surfaces, submitted before terrain transparency. */
public final class WorldLitPipelines {
    private WorldLitPipelines() {}

    @PipelineRegister
    public static final RenderPipeline TEXTURED = surface(true);
    @PipelineRegister
    public static final RenderPipeline COLORED = surface(false);

    private static RenderPipeline surface(boolean textured) {
        ExtendedRenderPipelineBuilder builder = new ExtendedRenderPipelineBuilder(
                CombatantRenderPipelines.meshUniforms(), CombatantRenderPipelines.fogUniforms())
                .withLocation(Identifier.fromNamespaceAndPath("combatant", textured
                        ? "pipeline/world_lit_textured" : "pipeline/world_lit_colored"))
                .withDomain(PipelineDomain.WORLD)
                .withVertexFormat(CombatantVertexFormats.WORLD_LIT_SURFACE, PrimitiveTopology.TRIANGLES)
                .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/geometry/world_lit.vert"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/geometry/world_lit.frag"))
                .withShaderDefine(HdrPipelineVariants.MANAGED_COLOR)
                .withUniform("Lighting", UniformType.UNIFORM_BUFFER)
                .withSampler("u_Lightmap")
                .withDepthTestFunction(DepthTestFunction.GEQUAL_DEPTH_TEST)
                .withDepthWrite(true)
                .withoutBlend()
                .withCull(false);
        if (textured) builder.withShaderDefine("COMBATANT_LIT_TEXTURED").withSampler("u_Texture");
        return builder.build();
    }
}
