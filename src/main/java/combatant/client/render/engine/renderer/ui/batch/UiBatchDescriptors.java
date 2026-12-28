/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.batch;

import combatant.client.render.engine.pipeline.ui.CrosshairPipelines;
import combatant.client.render.engine.pipeline.ui.MenuSmokePipelines;
import combatant.client.render.engine.pipeline.ui.ModuleSurfacePipelines;
import combatant.client.render.engine.pipeline.ui.UiBlurPipelines;
import combatant.client.render.engine.pipeline.ui.UiEffectPipelines;
import combatant.client.render.engine.pipeline.ui.UiGeometryPipelines;
import combatant.client.render.engine.pipeline.ui.UiGlassPipelines;
import combatant.client.render.engine.pipeline.ui.UiMaterialPipelines;
import combatant.client.render.engine.pipeline.ui.UiSvgPipelines;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;

public final class UiBatchDescriptors {
    private UiBatchDescriptors() {}

    public static final UiRenderDescriptor TEXTURED = new UiRenderDescriptor("textured", UiTexturePipelines.UI_TEXTURED_FAST, UiTexturePipelines.UI_TEXTURED_FAST_ANALYTIC_CLIP, true, true, 0);
    public static final UiRenderDescriptor SVG_MSDF = new UiRenderDescriptor("svg_msdf", UiSvgPipelines.UI_SVG_MSDF_FAST, UiSvgPipelines.UI_SVG_MSDF_FAST_ANALYTIC_CLIP, true, true, UiRenderDescriptor.MSDF);
    public static final UiRenderDescriptor DRAG_OVERLAY = new UiRenderDescriptor("drag_overlay", UiGeometryPipelines.UI_DRAG_OVERLAY, UiGeometryPipelines.UI_DRAG_OVERLAY_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor LINES = new UiRenderDescriptor("lines", UiGeometryPipelines.UI_COLORED_LINES_FAST, UiGeometryPipelines.UI_COLORED_LINES_FAST_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor ORBIZ_RING = new UiRenderDescriptor("orbiz_ring", CrosshairPipelines.UI_ORBIZ_RING_BATCH, CrosshairPipelines.UI_ORBIZ_RING_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor ROUNDED_FILL_SMOKE = new UiRenderDescriptor("rounded_fill_smoke", UiEffectPipelines.UI_ROUNDED_FILL_SMOKE_BATCH, UiEffectPipelines.UI_ROUNDED_FILL_SMOKE_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor HALO_GLOW = new UiRenderDescriptor("halo_glow", UiEffectPipelines.UI_HALO_GLOW_BATCH, UiEffectPipelines.UI_HALO_GLOW_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor GRID_BEAM = new UiRenderDescriptor("grid_beam", UiEffectPipelines.UI_GRID_BEAM_BATCH, UiEffectPipelines.UI_GRID_BEAM_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor METAL_FX = new UiRenderDescriptor("metal_fx", UiEffectPipelines.UI_METAL_FX_BATCH, UiEffectPipelines.UI_METAL_FX_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor MODULE_CATEGORY_SURFACE = new UiRenderDescriptor("module_category_surface", ModuleSurfacePipelines.UI_MODULE_CATEGORY_SURFACE_BATCH, ModuleSurfacePipelines.UI_MODULE_CATEGORY_SURFACE_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor WIDGET_SURFACE = new UiRenderDescriptor("widget_surface", UiMaterialPipelines.UI_WIDGET_SURFACE_BATCH, UiMaterialPipelines.UI_WIDGET_SURFACE_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor HONEYCOMB = new UiRenderDescriptor("honeycomb", UiMaterialPipelines.UI_HONEYCOMB_BATCH, UiMaterialPipelines.UI_HONEYCOMB_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor MENU_SMOKE = new UiRenderDescriptor("menu_smoke", MenuSmokePipelines.UI_MENU_SMOKE_BATCH, MenuSmokePipelines.UI_MENU_SMOKE_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor ROUNDED_STROKE_ANGULAR = new UiRenderDescriptor("rounded_stroke_angular", UiGeometryPipelines.UI_ROUNDED_STROKE_ANGULAR_BATCH, UiGeometryPipelines.UI_ROUNDED_STROKE_ANGULAR_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor PATH = new UiRenderDescriptor("path", UiGeometryPipelines.UI_PATH_BATCH, UiGeometryPipelines.UI_PATH_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor SHAPE = new UiRenderDescriptor("shape", UiGeometryPipelines.UI_SHAPE_BATCH, UiGeometryPipelines.UI_SHAPE_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor PRIMITIVE = new UiRenderDescriptor("primitive", UiGeometryPipelines.UI_PRIMITIVE_BATCH, UiGeometryPipelines.UI_PRIMITIVE_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor MATERIAL_PRIMITIVE = new UiRenderDescriptor("material_primitive", UiMaterialPipelines.UI_MATERIAL_PRIMITIVE_BATCH, UiMaterialPipelines.UI_MATERIAL_PRIMITIVE_BATCH_ANALYTIC_CLIP, true, false, UiRenderDescriptor.MATERIAL);
    public static final UiRenderDescriptor CLIMATE_PRIMITIVE = new UiRenderDescriptor("climate_primitive", UiMaterialPipelines.UI_MATERIAL_CLIMATE_BATCH, UiMaterialPipelines.UI_MATERIAL_CLIMATE_BATCH_ANALYTIC_CLIP, true, false, UiRenderDescriptor.MATERIAL | UiRenderDescriptor.CLIMATE);
    public static final UiRenderDescriptor MATERIAL_SCENE_PRIMITIVE = new UiRenderDescriptor("material_scene_primitive", UiMaterialPipelines.UI_MATERIAL_SCENE_PRIMITIVE_BATCH, UiMaterialPipelines.UI_MATERIAL_SCENE_PRIMITIVE_BATCH_ANALYTIC_CLIP, true, false, UiRenderDescriptor.MATERIAL | UiRenderDescriptor.SCENE);
    public static final UiRenderDescriptor MATERIAL_TEXTURED_PRIMITIVE = new UiRenderDescriptor("material_textured_primitive", UiMaterialPipelines.UI_MATERIAL_TEXTURED_PRIMITIVE_BATCH, UiMaterialPipelines.UI_MATERIAL_TEXTURED_PRIMITIVE_BATCH_ANALYTIC_CLIP, true, false, UiRenderDescriptor.MATERIAL | UiRenderDescriptor.MATERIAL_TEXTURE);
    public static final UiRenderDescriptor MATERIAL_SCENE_TEXTURED_PRIMITIVE = new UiRenderDescriptor("material_scene_textured_primitive", UiMaterialPipelines.UI_MATERIAL_SCENE_TEXTURED_PRIMITIVE_BATCH, UiMaterialPipelines.UI_MATERIAL_SCENE_TEXTURED_PRIMITIVE_BATCH_ANALYTIC_CLIP, true, false, UiRenderDescriptor.MATERIAL | UiRenderDescriptor.SCENE | UiRenderDescriptor.MATERIAL_TEXTURE);
    public static final UiRenderDescriptor GLOW = new UiRenderDescriptor("glow", UiEffectPipelines.UI_GLOW_BATCH, UiEffectPipelines.UI_GLOW_BATCH_ANALYTIC_CLIP, true, false, 0);
    public static final UiRenderDescriptor TEXTURED_SHAPE = new UiRenderDescriptor("textured_shape", UiTexturePipelines.UI_TEXTURED_SHAPE_BATCH, UiTexturePipelines.UI_TEXTURED_SHAPE_BATCH_ANALYTIC_CLIP, true, true, 0);
    public static final UiRenderDescriptor BLUR = new UiRenderDescriptor("blur", UiBlurPipelines.UI_BLUR_BATCH, UiBlurPipelines.UI_BLUR_BATCH_ANALYTIC_CLIP, true, true, UiRenderDescriptor.BLUR);
    public static final UiRenderDescriptor BLUR_CORNERS = new UiRenderDescriptor("blur_corners", UiBlurPipelines.UI_BLUR_BATCH_CORNERS, UiBlurPipelines.UI_BLUR_BATCH_CORNERS_ANALYTIC_CLIP, true, true, UiRenderDescriptor.BLUR);
    public static final UiRenderDescriptor LIQUID_GLASS = new UiRenderDescriptor("liquid_glass", UiGlassPipelines.UI_LIQUID_GLASS_BATCH, UiGlassPipelines.UI_LIQUID_GLASS_BATCH_ANALYTIC_CLIP, true, true, UiRenderDescriptor.GLASS);

    public static final java.util.List<UiRenderDescriptor> PREWARM = java.util.List.of(
            TEXTURED, SVG_MSDF, LINES, DRAG_OVERLAY, ORBIZ_RING, ROUNDED_FILL_SMOKE, HALO_GLOW, GRID_BEAM, METAL_FX, MODULE_CATEGORY_SURFACE, WIDGET_SURFACE, HONEYCOMB, MENU_SMOKE, ROUNDED_STROKE_ANGULAR, PATH, SHAPE, PRIMITIVE, MATERIAL_PRIMITIVE, CLIMATE_PRIMITIVE, MATERIAL_SCENE_PRIMITIVE, MATERIAL_TEXTURED_PRIMITIVE, MATERIAL_SCENE_TEXTURED_PRIMITIVE, GLOW, TEXTURED_SHAPE, BLUR, BLUR_CORNERS, LIQUID_GLASS);
}
