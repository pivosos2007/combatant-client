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
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.pipeline.PipelineRegister;
import combatant.client.render.engine.pipeline.RenderPipelineContract;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

public final class UiTextPipelines {
    private static final RenderPipeline.Snippet MESH_UNIFORMS = CombatantRenderPipelines.meshUniforms();
    private static final RenderPipeline.Snippet UI_BATCH_UNIFORMS = CombatantRenderPipelines.uiBatchUniforms();
    private static final RenderPipeline.Snippet UI_ANALYTIC_CLIP_UNIFORMS = CombatantRenderPipelines.uiAnalyticClipUniforms();
    private static final RenderPipeline.Snippet UI_BLEND_UNIFORMS = CombatantRenderPipelines.uiBlendUniforms();
    private static final RenderPipeline.Snippet UI_GLASS_FRAME_UNIFORMS = CombatantRenderPipelines.uiGlassFrameUniforms();

    private UiTextPipelines() {}

    @PipelineRegister
    public static final RenderPipeline UI_TEXT = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos2_tex_color.vert"))
            .withFragmentShader(shader("ui/text/text.frag"))
            .withSampler("u_Texture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_text"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos2_tex_color.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/text/text.frag")))
            .withSampler("u_Texture")
            .withContract(RenderPipelineContract.UI_EXTENDED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text.frag"))
            .withSampler("u_Texture")
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_FAST_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_text_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/text/text.frag")))
            .withSampler("u_Texture")
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MASK = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_mask"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos2_tex_color.vert"))
            .withFragmentShader(shader("ui/text/text_mask.frag"))
            .withSampler("u_Texture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_OUTLINE_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_outline_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR_RECT_PARAMS, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_text_outline.vert"))
            .withFragmentShader(shader("ui/text/text_outline.frag"))
            .withSampler("u_Texture")
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_OUTLINE_FAST_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_text_outline_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR_RECT_PARAMS, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_text_outline.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/text/text_outline.frag")))
            .withSampler("u_Texture")
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MASK_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_mask_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_mask.frag"))
            .withSampler("u_Texture")
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MASK_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_text_mask"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos2_tex_color.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/text/text_mask.frag")))
            .withSampler("u_Texture")
            .withContract(RenderPipelineContract.UI_EXTENDED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MASK_FAST_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_text_mask_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/text/text_mask.frag")))
            .withSampler("u_Texture")
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos2_tex_color.vert"))
            .withFragmentShader(shader("ui/text/text_msdf.frag"))
            .withSampler("u_Texture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_text_msdf"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos2_tex_color.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/text/text_msdf.frag")))
            .withSampler("u_Texture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_EXTENDED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_msdf.frag"))
            .withSampler("u_Texture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_GLASS_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf_glass_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_msdf_glass.frag"))
            .withSampler("u_Texture")
            .withSampler("u_BlurTexture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_GLASS_BLEND_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_BLEND_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf_glass_blend_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_msdf_glass_blend.frag"))
            .withSampler("u_Texture")
            .withSampler("u_SceneTexture")
            .withSampler("u_BlurTexture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_GLASS_NEGATIVE_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf_glass_negative_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_msdf_glass_negative.frag"))
            .withSampler("u_Texture")
            .withSampler("u_SceneTexture")
            .withSampler("u_BlurTexture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_GLASS_MONOCHROME_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf_glass_monochrome_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_msdf_glass_monochrome.frag"))
            .withSampler("u_Texture")
            .withSampler("u_SceneTexture")
            .withSampler("u_BlurTexture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_GLASS_MONO_NEGATIVE_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf_glass_mono_negative_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_msdf_glass_mono_negative.frag"))
            .withSampler("u_Texture")
            .withSampler("u_SceneTexture")
            .withSampler("u_BlurTexture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_GLASS_DUOTONE_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf_glass_duotone_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_msdf_glass_duotone.frag"))
            .withSampler("u_Texture")
            .withSampler("u_SceneTexture")
            .withSampler("u_BlurTexture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_GLASS_SOLARIZE_FAST = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_text_msdf_glass_solarize_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(shader("ui/text/text_msdf_glass_solarize.frag"))
            .withSampler("u_Texture")
            .withSampler("u_SceneTexture")
            .withSampler("u_BlurTexture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_TEXT_MSDF_FAST_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_text_msdf_fast"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/geometry/ui_pos_tex_color_fast.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/text/text_msdf.frag")))
            .withSampler("u_Texture")
            .withUniform("MsdfText", UniformType.UNIFORM_BUFFER)
            .withContract(RenderPipelineContract.UI_FAST)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    private static Identifier shader(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/" + path);
    }
}
