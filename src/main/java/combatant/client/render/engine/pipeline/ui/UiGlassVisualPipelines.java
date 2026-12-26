/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.pipeline.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.DepthTestFunction;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.ui.material.UiGlassVisual;
import combatant.client.render.engine.ui.material.UiIceMaterialSpec;
import combatant.client.render.engine.uniform.impl.UiGlassVisualUniforms;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;

public final class UiGlassVisualPipelines {
    private static final Map<Key, RenderPipeline> PIPELINES = new HashMap<>();
    // Cache the synthetic prewarm subpass so repeated calls reuse one compiled pipeline entry.
    private static final RenderPassLayout PREWARM = RenderPassLayout.simple("ui_glass_prewarm",
            GpuFormat.RGBA8_UNORM);

    private UiGlassVisualPipelines() {}

    public static RenderPipeline resolve(Identifier shader, boolean analyticClip, boolean underlay) {
        return PIPELINES.computeIfAbsent(new Key(shader, analyticClip, underlay), UiGlassVisualPipelines::build);
    }

    /** Compiles the statically declared glass shader family before any menu or HUD draw. */
    public static void prewarmBuiltins() {
        prewarm(UiGlassVisual.FLOW.shader());
        prewarm(UiGlassVisual.IMPACT.shader());
        prewarm(UiGlassVisual.RIPPLE.shader());
        prewarm(UiGlassVisual.ice(UiIceMaterialSpec.LIGHT).shader());
    }

    /** Compiles the dynamically generated shader variants before any glass draw. */
    public static void prewarm(Identifier shader) {
        if (shader == null) return;
        RenderSystem.assertOnRenderThread();
        for (boolean clip : new boolean[]{false, true}) {
            for (boolean underlay : new boolean[]{false, true}) {
                RenderPipeline pipeline = resolve(shader, clip, underlay);
                if (RenderSystem.getCompiledPipelineNullable(pipeline, PREWARM.subpass(0)) == null) {
                    throw new IllegalStateException("Cannot precompile glass pipeline " + pipeline.getLocation());
                }
            }
        }
    }

    private static RenderPipeline build(Key key) {
        Identifier fragment = key.shader();
        if (key.analyticClip()) fragment = CombatantShaderSources.analyticClipVariantId(fragment);
        if (key.underlay()) fragment = CombatantShaderSources.uiUnderlayVariantId(fragment);
        var builder = new ExtendedRenderPipelineBuilder(
                CombatantRenderPipelines.meshUniforms(), CombatantRenderPipelines.uiBatchUniforms(),
                CombatantRenderPipelines.uiBlendUniforms(), CombatantRenderPipelines.uiGlassFrameUniforms(),
                CombatantRenderPipelines.uiGlassStackUniforms())
                .withLocation(fragment.withPath(path -> "pipeline/ui_glass_visual/" + path))
                .withVertexFormat(CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS9,
                        PrimitiveTopology.TRIANGLES)
                .withVertexShader(Identifier.fromNamespaceAndPath("combatant", "shaders/common/texture/pos_tex_local_color_rect_params9.vert"))
                .withFragmentShader(fragment)
                .withUniform(UiGlassVisualUniforms.BLOCK_NAME, UniformType.UNIFORM_BUFFER)
                .withSampler("u_Texture")
                .withSampler("u_BlurTexture")
                .withSampler("u_StackTexture")
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withBlend(BlendFunction.TRANSLUCENT)
                .withCull(false);
        if (key.analyticClip()) builder.withUniform("UIClipTableRange", UniformType.UNIFORM_BUFFER).withSampler("uClipTable");
        if (key.shader().getPath().endsWith("ui/glass/ui_glass_climate.frag")) {
            builder.withSampler("u_ClimateField");
        }
        if (UiGlassVisual.usesIceTextures(key.shader())) {
            builder.withSampler("u_MaterialMicro").withSampler("u_MaterialColor");
        }
        if (key.underlay()) {
            builder.withUniform("UIBackdrop", UniformType.UNIFORM_BUFFER).withSampler("u_UiUnderlayTexture");
        }
        return CombatantRenderPipelines.registerAddonPipeline(builder.build());
    }

    private record Key(Identifier shader, boolean analyticClip, boolean underlay) {}
}
