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
import combatant.client.render.engine.pipeline.RenderPipelineContract;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;

public final class UiMaterialPipelines {
    private static final RenderPipeline.Snippet MESH_UNIFORMS = CombatantRenderPipelines.meshUniforms();
    private static final RenderPipeline.Snippet UI_BATCH_UNIFORMS = CombatantRenderPipelines.uiBatchUniforms();
    private static final RenderPipeline.Snippet UI_ANALYTIC_CLIP_UNIFORMS = CombatantRenderPipelines.uiAnalyticClipUniforms();
    private static final RenderPipeline.Snippet UI_GLASS_FRAME_UNIFORMS = CombatantRenderPipelines.uiGlassFrameUniforms();

    private UiMaterialPipelines() {}

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_COMPOSITE = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_material_composite"))
            .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_COLOR,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos2_tex_color.vert"))
            .withFragmentShader(shader("common/texture/pos_tex_color.frag"))
            .withSampler("u_Texture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_WIDGET_SURFACE_BATCH = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_widget_surface_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS6, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos_local_color_rect_params6.vert"))
            .withFragmentShader(shader("ui/materials/ui_widget_surface_batch.frag"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_WIDGET_SURFACE_BATCH_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_widget_surface_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS6, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos_local_color_rect_params6.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/materials/ui_widget_surface_batch.frag")))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_HONEYCOMB_BATCH = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_honeycomb_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS7, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos_local_color_rect_params7_generic.vert"))
            .withFragmentShader(shader("ui/materials/ui_honeycomb_batch.frag"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_HONEYCOMB_BATCH_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(MESH_UNIFORMS, UI_BATCH_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_honeycomb_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS7, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("common/geometry/pos_local_color_rect_params7_generic.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/materials/ui_honeycomb_batch.frag")))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(true)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_PRIMITIVE_BATCH = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_material_primitive_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(shader("ui/materials/ui_material_primitive_batch.frag"))
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_PRIMITIVE_BATCH_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_material_primitive_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/materials/ui_material_primitive_batch.frag")))
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_CLIMATE_BATCH = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_material_climate_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(shader("ui/materials/ui_material_climate_batch.frag"))
            .withSampler("u_ClimateField")
            .withSampler("u_ClimateBackdrop")
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_CLIMATE_BATCH_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_material_climate_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10, com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/materials/ui_material_climate_batch.frag")))
            .withSampler("u_ClimateField")
            .withSampler("u_ClimateBackdrop")
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_TEXTURED_PRIMITIVE_BATCH = new ExtendedRenderPipelineBuilder(
            UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_material_textured_primitive_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(shader("ui/materials/ui_material_textured_primitive_batch.frag"))
            .withSampler("u_MaterialMicro")
            .withSampler("u_MaterialColor")
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_TEXTURED_PRIMITIVE_BATCH_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(
            UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_material_textured_primitive_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/materials/ui_material_textured_primitive_batch.frag")))
            .withSampler("u_MaterialMicro")
            .withSampler("u_MaterialColor")
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_SCENE_TEXTURED_PRIMITIVE_BATCH = new ExtendedRenderPipelineBuilder(
            UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_material_scene_textured_primitive_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(shader("ui/materials/ui_material_scene_textured_primitive_batch.frag"))
            .withSampler("u_SceneLight")
            .withSampler("u_MaterialMicro")
            .withSampler("u_MaterialColor")
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_SCENE_TEXTURED_PRIMITIVE_BATCH_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(
            UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_material_scene_textured_primitive_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/materials/ui_material_scene_textured_primitive_batch.frag")))
            .withSampler("u_SceneLight")
            .withSampler("u_MaterialMicro")
            .withSampler("u_MaterialColor")
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_SCENE_PRIMITIVE_BATCH = new ExtendedRenderPipelineBuilder(
            UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/ui_material_scene_primitive_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(shader("ui/materials/ui_material_scene_primitive_batch.frag"))
            .withSampler("u_SceneLight")
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    @PipelineRegister
    public static final RenderPipeline UI_MATERIAL_SCENE_PRIMITIVE_BATCH_ANALYTIC_CLIP = new ExtendedRenderPipelineBuilder(
            UI_BATCH_UNIFORMS, UI_GLASS_FRAME_UNIFORMS, UI_ANALYTIC_CLIP_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "pipeline/analytic_clip/ui_material_scene_primitive_batch"))
            .withVertexFormat(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                    com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withVertexShader(shader("ui/materials/ui_material_primitive_textured_fast.vert"))
            .withFragmentShader(CombatantShaderSources.analyticClipVariantId(shader("ui/materials/ui_material_scene_primitive_batch.frag")))
            .withSampler("u_SceneLight")
            .withContract(RenderPipelineContract.UI_WARPED)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    private static Identifier shader(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/" + path);
    }
}
