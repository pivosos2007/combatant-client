/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiMsaaClipLayer;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Submits textured UI meshes. */
public final class UiDirectTexturedRenderer {
    private UiDirectTexturedRenderer() {
    }

    public static void submit(
            MeshBuilder mesh,
            String samplerName,
            GpuTextureView samplerView,
            GpuSampler sampler) {
        submit(mesh, UiTexturePipelines.UI_TEXTURED, samplerName, samplerView, sampler);
    }

    public static void submit(
            MeshBuilder mesh,
            RenderPipeline pipeline,
            String samplerName,
            GpuTextureView samplerView,
            GpuSampler sampler) {
        try {
            if (mesh == null || pipeline == null || samplerView == null || sampler == null) return;
            if (mesh.isBuilding()) mesh.end();
            if (mesh.getIndicesCount() <= 0) return;

            if (UiDeferredScheduler.shouldDefer()) {
                OrderedUiBatcher batcher = CombatantRenderSystem.ui().batcher();
                if (batcher.isActive() && (batcher.hasPendingWork() || UiRenderDispatcher.hasPendingCommands())) {
                    CombatantRenderSystem.ui().batchStats().noteFlushReason(UiFlushReason.TEXTURED_DIRECT);
                    batcher.flush(false);
                }
                MeshBuilder copy = copyMesh(mesh, pipeline);
                if (copy != null) {
                    UiDeferredScheduler.enqueue(new DeferredTexturedSubmit(
                            UiDeferredScheduler.layerForCurrentPhase(false),
                            UiDeferredScheduler.snapshotViewport(),
                            ScissorFunction.currentSnapshot(),
                            ClipFunction.currentSnapshot(),
                            samplerName,
                            samplerView,
                            sampler,
                            pipeline,
                            copy
                    ));
                }
                return;
            }

            OrderedUiBatcher batcher = CombatantRenderSystem.ui().batcher();
            if (batcher.isActive()) {
                if (batcher.hasPendingWork() || UiRenderDispatcher.hasPendingCommands()) {
                    CombatantRenderSystem.ui().batchStats().noteFlushReason(UiFlushReason.TEXTURED_DIRECT);
                }
                batcher.flush(false);
            }

            UiClipSnapshot clip = ClipFunction.currentSnapshot();
            UiLayer layer = UiDeferredScheduler.layerForCurrentPhase(false);
            String resolvedSamplerName = samplerName != null ? samplerName : "u_Texture";
            UiRenderDispatcher.submitImmediate(
                    "CombatantRenderSystem.ui().directTextureBatch()",
                    1,
                    (context, rhi) -> draw(
                            mesh, pipeline, resolvedSamplerName, samplerView, sampler, clip, layer, rhi)
            );
        } finally {
            UiRenderDispatcher.flushLayer();
        }
    }

    static void draw(MeshBuilder mesh,
                     RenderPipeline requestedPipeline,
                     String samplerName,
                     GpuTextureView samplerView,
                     GpuSampler sampler,
                     UiClipSnapshot clip,
                     UiLayer layer,
                     CombatantRhi rhi) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.gameRenderer == null || rhi == null) return;
        RenderTarget framebuffer = minecraft.gameRenderer.mainRenderTarget();
        if (framebuffer == null) return;

        UiClipSnapshot resolvedClip = clip != null ? clip : UiClipSnapshot.NONE;
        RenderPipeline pipeline = requestedPipeline != null
                ? requestedPipeline
                : UiTexturePipelines.UI_TEXTURED;
        boolean analyticClip = pipeline == UiTexturePipelines.UI_TEXTURED
                && resolvedClip.usesAnalyticPipeline();
        if (analyticClip) {
            if ("u_Texture".equals(samplerName) && !UiMsaaClipLayer.active()) {
                GpuTextureView underlayView = null;
                if (layer != null && UiBlurResources.isUiUnderlayRequested(layer)) {
                    TextureTarget underlay = UiBlurResources.uiUnderlayTarget(minecraft, layer);
                    if (underlay != null) underlayView = underlay.getColorTextureView();
                }
                if (UiNativeClip.draw(rhi, mesh, framebuffer.getColorTextureView(), underlayView,
                        samplerView, sampler, resolvedClip)) return;
            }
            pipeline = CombatantRenderPipelines.analyticClipTexturedPipeline(pipeline);
        }
        MeshRenderer draw = MeshRenderer.begin()
                .attachments(UiMsaaClipLayer.currentColorAttachment(framebuffer.getColorTextureView()), null)
                .pipeline(pipeline)
                .mesh(mesh)
                .sampler(samplerName, samplerView, sampler);
        if (analyticClip) {
            draw.uniform("UIClip", UiClipUniforms.write(resolvedClip));
        }

        List<RhiDrawCommand> commands = new ArrayList<>(2);
        draw.endTo(commands);
        appendUiUnderlayReplay(commands, minecraft, layer, resolvedClip);
        try {
            if (!commands.isEmpty()) rhi.drawMeshes(commands);
        } finally {
            // Mirrors OrderedUiBatcher's exceptional-range cleanup. Backends normally release
            // submitted meshes themselves; handles are idempotent and this covers a partial submit.
            for (RhiDrawCommand command : commands) {
                if (command != null && command.mesh != null) command.mesh.close();
            }
        }
    }

    private static void appendUiUnderlayReplay(List<RhiDrawCommand> commands,
                                                Minecraft minecraft,
                                                UiLayer layer,
                                                UiClipSnapshot clip) {
        if (commands == null || commands.isEmpty() || minecraft == null || layer == null) return;
        if (clip != null && clip.usesMsaaStencil()) return;
        if (!UiBlurResources.isUiUnderlayRequested(layer)) return;

        TextureTarget underlay = UiBlurResources.uiUnderlayTarget(minecraft, layer);
        GpuTextureView underlayView = underlay != null ? underlay.getColorTextureView() : null;
        if (underlayView == null) return;

        int baseCount = commands.size();
        for (int i = 0; i < baseCount; i++) {
            RhiDrawCommand command = commands.get(i);
            if (command != null && command.colorAttachment != underlayView) {
                commands.add(command.retargetColor(" [UI underlay]", underlayView));
            }
        }
    }

    private static MeshBuilder copyMesh(MeshBuilder source, RenderPipeline pipeline) {
        if (source == null) return null;
        if (source.isBuilding()) source.end();
        if (source.getIndicesCount() <= 0 || source.getVertexCount() <= 0) return null;

        MeshBuilder copy = new MeshBuilder(pipeline);
        copy.beginScreen();
        copy.appendMesh(source);
        copy.end();
        return copy;
    }
}
