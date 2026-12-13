/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectLowering;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectPipelines;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;

import java.util.ArrayList;

/**
 * Consumes already prepared premultiplied RGBA content at a caller-owned ordered barrier.
 * It neither captures a backdrop nor owns the borrowed texture/atlas or the mesh builder.
 * The caller must submit earlier readers before preparation and keep inputs live until return.
 */
final class UiPreparedContent {
    private UiPreparedContent() {}

    static boolean drawPremultiplied(MeshBuilder mesh, GpuTextureView color, GpuTextureView replay,
                                     GpuTextureView image, GpuSampler sampler, UiClipSnapshot clip,
                                     UiScissorSnapshot scissor, UiEffectChain effects,
                                     int framebufferWidth, int framebufferHeight) {
        if (mesh == null || sampler == null || image == null) return false;
        if (mesh.isBuilding()) mesh.end();
        if (mesh.getIndicesCount() <= 0 || !UiSceneResources.canSample(color, image)) return false;
        replay = RhiColorReplay.distinctTarget(color, replay);
        if (replay != null && !UiSceneResources.canSample(replay, image))
            throw new IllegalStateException("Prepared content would sample its replay target");
        var snapshot = clip != null ? clip : UiClipSnapshot.NONE;
        if (snapshot.usesAnalyticPipeline()
                && UiNativeClip.drawPreparedPremultiplied(CombatantRenderSystem.rhi(), mesh, color,
                        replay, image, sampler, snapshot, scissor, effects)) return true;

        RenderPipeline pipeline = snapshot.usesAnalyticPipeline()
                ? UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA_ANALYTIC_CLIP
                : UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA;
        boolean active = effects != null && effects.active();
        if (active) UiSurfaceEffectPipelines.requireSupported(pipeline);
        UIBatchUniforms.update(framebufferWidth, framebufferHeight);
        GpuBufferSlice uiBatch = UIBatchUniforms.get();
        if (!active && replay == null) {
            // Single-target fast path: no response command list or extra geometry upload.
            UiPassExecutor.invalidateCapturedWrite(color);
            encode(mesh, color, image, sampler, snapshot, pipeline, uiBatch).end();
            return true;
        }
        return submitOrdered(encode(mesh, color, image, sampler, snapshot, pipeline, uiBatch),
                replay, effects, framebufferWidth, framebufferHeight);
    }

    /** Both targets share one encoded mesh at the ordered barrier, with an optional response-table lease. */
    static boolean submitOrdered(MeshRenderer renderer, GpuTextureView replay, UiEffectChain effects,
                                 int framebufferWidth, int framebufferHeight) {
        var draws = new ArrayList<RhiDrawCommand>(2);
        try {
            renderer.endTo(draws);
            if (effects != null && effects.active())
                UiSurfaceEffectLowering.apply(draws, 0, effects, framebufferWidth, framebufferHeight);
            OrderedUiBatcher.mirrorNewDraws(draws, 0, replay);
            OrderedUiBatcher.flushPendingDraws(draws);
            return true;
        } finally {
            // Covers failures before submission; flushPendingDraws clears its own list.
            for (RhiDrawCommand draw : draws) {
                if (draw != null && draw.mesh != null) draw.mesh.close();
            }
            draws.clear();
        }
    }

    private static MeshRenderer encode(MeshBuilder mesh, GpuTextureView target, GpuTextureView image,
                                       GpuSampler sampler, UiClipSnapshot clip, RenderPipeline pipeline,
                                       GpuBufferSlice uiBatch) {
        MeshRenderer renderer = MeshRenderer.begin().attachments(target, null).pipeline(pipeline)
                .mesh(mesh).uniform("UIBatch", uiBatch).sampler("u_Texture", image, sampler);
        if (clip.usesAnalyticPipeline()) renderer.analyticClip(clip);
        return renderer;
    }
}
