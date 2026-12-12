/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import combatant.client.mixininterface.IRenderPipeline;
import combatant.client.render.engine.pipeline.BlendFunctions;
import combatant.client.render.engine.pipeline.ui.UiEffectPipelines;
import combatant.client.render.engine.pipeline.ui.UiGeometryPipelines;
import combatant.client.render.engine.pipeline.ui.UiMaterialPipelines;
import combatant.client.render.engine.pipeline.ui.UiSvgPipelines;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.shader.CombatantShaderSources.SurfaceOutput;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Opt-in surface output contract. The specialization changes only the fragment stage and
 * appends one bind group; original geometry, depth, blend, layout, clipping and vertex stage
 * remain intact. No graph/animation parameter is a pipeline cache key.
 *
 * <p>Only explicitly declared display-space outputs with matching blend contracts are admitted.
 * Other encodings and capture-dependent materials must declare their own compatible lowering.</p>
 */
public final class UiSurfaceEffectPipelines {
    private static final Map<RenderPipeline, SurfaceOutput> CONTRACTS = new IdentityHashMap<>();
    private static final Map<RenderPipeline, RenderPipeline> VARIANTS = new IdentityHashMap<>();

    static {
        declare(SurfaceOutput.PREMULTIPLIED_COLOR,
                UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA,
                UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA_ANALYTIC_CLIP);
        declare(SurfaceOutput.ALPHA_ADDITIVE_FRAG_COLOR,
                UiEffectPipelines.UI_ROUNDED_GLOW_BATCH, UiEffectPipelines.UI_ROUNDED_GLOW_BATCH_ANALYTIC_CLIP,
                UiEffectPipelines.UI_GLOW_BATCH, UiEffectPipelines.UI_GLOW_BATCH_ANALYTIC_CLIP);
        declare(SurfaceOutput.FRAG_COLOR,
                UiGeometryPipelines.UI_SHAPE_BATCH, UiGeometryPipelines.UI_SHAPE_BATCH_ANALYTIC_CLIP,
                UiGeometryPipelines.UI_PRIMITIVE_BATCH, UiGeometryPipelines.UI_PRIMITIVE_BATCH_ANALYTIC_CLIP,
                UiGeometryPipelines.UI_PATH_BATCH, UiGeometryPipelines.UI_PATH_BATCH_ANALYTIC_CLIP,
                UiGeometryPipelines.UI_ROUNDED_BATCH, UiGeometryPipelines.UI_ROUNDED_BATCH_ANALYTIC_CLIP,
                UiGeometryPipelines.UI_ROUNDED_STROKE_ANGULAR_BATCH, UiGeometryPipelines.UI_ROUNDED_STROKE_ANGULAR_BATCH_ANALYTIC_CLIP,
                UiTexturePipelines.UI_TEXTURED_SHAPE_BATCH, UiTexturePipelines.UI_TEXTURED_SHAPE_BATCH_ANALYTIC_CLIP,
                UiMaterialPipelines.UI_WIDGET_SURFACE_BATCH, UiMaterialPipelines.UI_WIDGET_SURFACE_BATCH_ANALYTIC_CLIP,
                UiMaterialPipelines.UI_HONEYCOMB_BATCH, UiMaterialPipelines.UI_HONEYCOMB_BATCH_ANALYTIC_CLIP,
                UiMaterialPipelines.UI_MATERIAL_PRIMITIVE_BATCH, UiMaterialPipelines.UI_MATERIAL_PRIMITIVE_BATCH_ANALYTIC_CLIP,
                UiMaterialPipelines.UI_MATERIAL_TEXTURED_PRIMITIVE_BATCH, UiMaterialPipelines.UI_MATERIAL_TEXTURED_PRIMITIVE_BATCH_ANALYTIC_CLIP);
        declare(SurfaceOutput.COLOR,
                UiGeometryPipelines.UI_COLORED, UiGeometryPipelines.UI_COLORED_ANALYTIC_CLIP,
                UiGeometryPipelines.UI_COLORED_LINES_FAST, UiGeometryPipelines.UI_COLORED_LINES_FAST_ANALYTIC_CLIP,
                UiTexturePipelines.UI_TEXTURED, UiTexturePipelines.UI_TEXTURED_ANALYTIC_CLIP,
                UiTexturePipelines.UI_TEXTURED_FAST, UiTexturePipelines.UI_TEXTURED_FAST_ANALYTIC_CLIP,
                UiSvgPipelines.UI_SVG_MSDF_FAST, UiSvgPipelines.UI_SVG_MSDF_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT, UiTextPipelines.UI_TEXT_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_FAST, UiTextPipelines.UI_TEXT_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MASK, UiTextPipelines.UI_TEXT_MASK_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MASK_FAST, UiTextPipelines.UI_TEXT_MASK_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF, UiTextPipelines.UI_TEXT_MSDF_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF_FAST, UiTextPipelines.UI_TEXT_MSDF_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_OUTLINE_FAST, UiTextPipelines.UI_TEXT_OUTLINE_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF_GLASS_FAST, UiTextPipelines.UI_TEXT_MSDF_GLASS_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF_GLASS_BLEND_FAST, UiTextPipelines.UI_TEXT_MSDF_GLASS_BLEND_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF_GLASS_NEGATIVE_FAST, UiTextPipelines.UI_TEXT_MSDF_GLASS_NEGATIVE_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF_GLASS_MONOCHROME_FAST, UiTextPipelines.UI_TEXT_MSDF_GLASS_MONOCHROME_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF_GLASS_MONO_NEGATIVE_FAST, UiTextPipelines.UI_TEXT_MSDF_GLASS_MONO_NEGATIVE_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF_GLASS_DUOTONE_FAST, UiTextPipelines.UI_TEXT_MSDF_GLASS_DUOTONE_FAST_ANALYTIC_CLIP,
                UiTextPipelines.UI_TEXT_MSDF_GLASS_SOLARIZE_FAST, UiTextPipelines.UI_TEXT_MSDF_GLASS_SOLARIZE_FAST_ANALYTIC_CLIP);
    }

    private UiSurfaceEffectPipelines() {}

    private static void declare(SurfaceOutput output, RenderPipeline... pipelines) {
        for (RenderPipeline pipeline : pipelines) {
            if (CONTRACTS.put(pipeline, output) != null)
                throw new IllegalStateException("Duplicate surface output contract: " + pipeline.getLocation());
        }
    }

    public static void requireSupported(RenderPipeline base) {
        SurfaceOutput output = CONTRACTS.get(base);
        BlendFunction blend = output == SurfaceOutput.ALPHA_ADDITIVE_FRAG_COLOR
                ? BlendFunctions.ALPHA_ADDITIVE
                : output != null && output.premultiplied()
                        ? BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA : BlendFunction.TRANSLUCENT;
        if (output == null || base.getColorTargetStates().size() != 1
                || base.getColorTargetStates().getFirst().format() != GpuFormat.RGBA8_UNORM
                || !blend.equals(base.getColorTargetStates().getFirst().blendFunction().orElse(null))
                || base.getShaderDefines().flags().contains("COMBATANT_SCENE_LINEAR_COLOR")) {
            throw new IllegalArgumentException("Surface effect output contract not supported: " + base.getLocation());
        }
    }

    /** Render-thread only, like the existing dynamic glass pipeline variants. */
    public static RenderPipeline resolve(RenderPipeline base) {
        requireSupported(base);
        return VARIANTS.computeIfAbsent(base, pipeline -> new Variant(pipeline, CONTRACTS.get(pipeline)));
    }

    private static Map<ShaderType, Identifier> shaders(RenderPipeline base, SurfaceOutput output) {
        var shaders = new HashMap<>(base.getShaders());
        shaders.put(ShaderType.FRAGMENT, CombatantShaderSources.surfaceEffectVariantId(
                shaders.get(ShaderType.FRAGMENT), output));
        return Map.copyOf(shaders);
    }

    private static List<BindGroupLayout> layouts(RenderPipeline base) {
        var layouts = new ArrayList<>(base.getBindGroupLayouts());
        layouts.add(BindGroupLayout.builder()
                .withUniform("uEffectTable", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("UIEffectState", UniformType.UNIFORM_BUFFER).build());
        return List.copyOf(layouts);
    }

    private static final class Variant extends RenderPipeline {
        Variant(RenderPipeline base, SurfaceOutput output) {
            super(base.getLocation().withSuffix("__surface_effect"), UiSurfaceEffectPipelines.shaders(base, output),
                    base.getShaderDefines(), UiSurfaceEffectPipelines.layouts(base), base.getColorTargetStates().toArray(ColorTargetState[]::new),
                    base.getDepthStencilState(), base.getPolygonMode(), base.isCull(),
                    base.getVertexFormatBindings().toArray(VertexFormat[]::new), base.getPrimitiveTopology(),
                    base.pushConstantSize(), base.getSortKey());
            var registry = RenderPipelineRegistry.global();
            var metadata = registry.require(base).metadata().toBuilder()
                    .requiredUniform("UIEffectState").sampler("uEffectTable").build();
            if (base instanceof IRenderPipeline from && (Object) this instanceof IRenderPipeline to) {
                to.combatant$setMetadata(metadata);
                to.combatant$setContract(from.combatant$getContract());
                to.combatant$setLineSmooth(from.combatant$getLineSmooth());
            }
            registry.registerNative(this, metadata);
        }
    }
}
