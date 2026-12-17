/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.text.TextRenderSystem;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Execution-local attachment policy shared by ordinary and native direct UI lowering. */
record UiDirectTarget(GpuTextureView primary, @Nullable GpuTextureView replay,
                      float width, float height, boolean isolated) {
    static UiDirectTarget isolated(UiSurfaceCompositor.Destination destination) {
        UiSurfaceCompositor.requireActiveSource(destination);
        var viewport = UiNativeClip.compatibleViewport();
        var view = destination.view();
        if (viewport == null || !UiNativeClip.compatibleTarget(view, viewport, null))
            throw new IllegalArgumentException("Isolated direct UI requires the current screen viewport");
        return new UiDirectTarget(view, null, view.getWidth(0), view.getHeight(0), true);
    }

    void requireBatch(DrawBatch batch, RenderPipeline pipeline, GlobalScissorState.Snapshot scissor) {
        if (!UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor)
                || batch.type.usesBlur() || batch.type.usesPreparedGlass() || batch.type.requiresMaterialScene()
                || batch.type.usesClimate() || batch.shaderMaterial != null)
            throw new IllegalArgumentException("Unsupported isolated direct batch or scissor change");
        UiSurfaceCompositor.requireSourceOver(pipeline);
        if (batch.view != null) UiSurfaceCompositor.requireIndependentSample(batch.view);
    }

    void requireText(TextBatch batch, GlobalScissorState.Snapshot scissor) {
        if (batch.placement == null || !batch.placement.screenLike()
                || !UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor))
            throw new IllegalArgumentException("Isolated glyphs require screen placement and stable scissor");
        UiSurfaceCompositor.requireSourceOver(batch.pipeline);
        var atlas = TextRenderSystem.resolvedGlyphTexture(batch.font);
        if (atlas != null) UiSurfaceCompositor.requireIndependentSample(atlas.getTextureView());
    }

    void requireOrdinary(List<RhiDrawCommand> draws, int from) {
        for (int i = from; i < draws.size(); i++) {
            var draw = draws.get(i);
            UiSurfaceCompositor.validateDraw(draw, primary, null);
            for (var binding : draw.samplers) UiSurfaceCompositor.requireIndependentSample(binding.view());
        }
    }
}
