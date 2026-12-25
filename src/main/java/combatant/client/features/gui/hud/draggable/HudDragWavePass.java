/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessRegionedPass;
import combatant.client.render.engine.postprocess.PostProcessRenderResult;
import combatant.client.render.engine.postprocess.PostProcessRegister;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

@PostProcessRegister
public final class HudDragWavePass implements PostProcessRegionedPass {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("HudDragWave");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();


    @Override public boolean isActive() { return DraggableHudElementRegistry.dragWaveBounds() != null; }
    @Override public Phase getPhase() { return Phase.POST_HAND; }
    @Override public int getPriority() { return 100; }

    @Override
    public PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        var bounds = DraggableHudElementRegistry.dragWaveBounds();
        if (bounds == null || execution == null || execution.context() == null
                || execution.source() == null || execution.destination() == null) return PostProcessRenderResult.NONE;
        int width = execution.context().width(), height = execution.context().height();
        if (width <= 0 || height <= 0) return PostProcessRenderResult.NONE;
        float screenW = HudScale.virtualWidth(width, height);
        float screenH = HudScale.virtualHeight(width, height);
        long now = System.currentTimeMillis();
        float phase = (now % 500L) / 500f;
        float envelope = Math.clamp(phase / 0.12f, 0, 1) * (1 - phase);
        float footprint = Math.max(bounds.width(), bounds.height()) * 0.5f / screenH;
        float thickness = Math.clamp(footprint * 0.6f, 0.04f, 0.15f);
        NativeDrawScissor region = allowLocalRegion
                ? HudDragWaveRegion.resolve(bounds, screenW, screenH, width, height,
                phase, footprint, thickness) : null;
        if (region != null && region.empty()) return PostProcessRenderResult.NONE;
        WRITER.vec4("u_Wave", (bounds.x() + bounds.width() * 0.5f) / screenW,
                        1 - (bounds.y() + bounds.height() * 0.5f) / screenH,
                        phase * (footprint + 0.1f), thickness)
                .vec4("u_Frame", width / (float) height, (now % 100_000L) / 1000f, 0.02f * envelope, 0);
        execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("HUD drag wave")
                .colorAttachment(execution.destination())
                .pipeline(execution.destination().texture().getFormat() == GpuFormat.RGBA16_FLOAT
                        ? ScreenEffectPipelines.POSTPROCESS_HUD_DRAG_WAVE_HDR : ScreenEffectPipelines.POSTPROCESS_HUD_DRAG_WAVE)
                .uniform("HudDragWave", WRITER.upload(1))
                .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                .scissor(region)
                .build());
        return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
    }
}
