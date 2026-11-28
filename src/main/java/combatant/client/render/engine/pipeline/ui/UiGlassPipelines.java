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

package combatant.client.render.engine.pipeline.ui;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

public final class UiGlassPipelines {
    private static final RenderPipeline.Snippet MESH_UNIFORMS = CombatantRenderPipelines.meshUniforms();
    private static final RenderPipeline.Snippet UI_BATCH_UNIFORMS = CombatantRenderPipelines.uiBatchUniforms();
    private static final RenderPipeline.Snippet UI_ANALYTIC_CLIP_UNIFORMS = CombatantRenderPipelines.uiAnalyticClipUniforms();
    private static final RenderPipeline.Snippet UI_BLEND_UNIFORMS = CombatantRenderPipelines.uiBlendUniforms();
    private static final RenderPipeline.Snippet UI_GLASS_FRAME_UNIFORMS = CombatantRenderPipelines.uiGlassFrameUniforms();
    private static final RenderPipeline.Snippet UI_BACKDROP_UNIFORMS = CombatantRenderPipelines.uiBackdropUniforms();
    private static final RenderPipeline.Snippet UI_GLASS_STACK_UNIFORMS = CombatantRenderPipelines.uiGlassStackUniforms();

    private UiGlassPipelines() {}

    @PipelineRegister
    public static final RenderPipeline UI_LIQUID_GLASS_BATCH = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_BLEND_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_GLASS_STACK_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_liquid_glass_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS9, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/texture/pos_tex_local_color_rect_params9.vert"))
            .withFragmentShader(shader("ui/glass/ui_liquid_glass_batch.frag"))
            .withSampler("u_Texture")
            .withSampler("u_BlurTexture")
            .withSampler("u_StackTexture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_LIQUID_GLASS_BATCH_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS, UI_BLEND_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_GLASS_STACK_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_liquid_glass_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS9, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/texture/pos_tex_local_color_rect_params9.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/glass/ui_liquid_glass_batch.frag")))
            .withSampler("u_Texture")
            .withSampler("u_BlurTexture")
            .withSampler("u_StackTexture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_LIQUID_GLASS_BATCH_UI_UNDERLAY = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_BACKDROP_UNIFORMS, UI_BLEND_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_GLASS_STACK_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_liquid_glass_batch_ui_underlay"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS9, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/texture/pos_tex_local_color_rect_params9.vert"))
            .withFragmentShader(CombatantShaderSources.uiUnderlayVariantId(shader("ui/glass/ui_liquid_glass_batch.frag")))
            .withSampler("u_Texture")
            .withSampler("u_BlurTexture")
            .withSampler("u_StackTexture")
            .withSampler("u_UiUnderlayTexture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_LIQUID_GLASS_BATCH_UI_UNDERLAY_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS, UI_BACKDROP_UNIFORMS, UI_BLEND_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_GLASS_STACK_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_liquid_glass_batch_ui_underlay"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS9, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/texture/pos_tex_local_color_rect_params9.vert"))
            .withFragmentShader(CombatantShaderSources.uiUnderlayVariantId(CombatantShaderSources.analyticClipVariantId(shader("ui/glass/ui_liquid_glass_batch.frag"))))
            .withSampler("u_Texture")
            .withSampler("u_BlurTexture")
            .withSampler("u_StackTexture")
            .withSampler("u_UiUnderlayTexture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    private static Identifier shader(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/" + path);
    }
}
