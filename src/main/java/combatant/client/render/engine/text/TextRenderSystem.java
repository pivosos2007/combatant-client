/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.Texture;
import combatant.client.render.engine.rhi.resource.GlyphAtlasPage;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.renderer.ui.UiRenderDispatcher;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendSpec;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.resource.GlyphAtlasManager;
import combatant.client.render.engine.text.backend.*;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import combatant.client.render.engine.uniform.impl.MsdfTextUniforms;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import combatant.client.render.engine.uniform.impl.UiGlassFrameUniforms;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;

/**
 * Stage 10 text owner: command buffer, backend router and RHI mesh submission for glyph text.
 */
public enum TextRenderSystem {
    ;
    private static final TextCommandStats STATS = new TextCommandStats();
    private static final TextBackendRouter ROUTER = new TextBackendRouter(STATS);
    private static long glyphFrame;
    private static final ShaderUniformBindings.Block UI_BLEND_BLOCK = ShaderUniformBindings.block("UIBlend");
    private static final ShaderUniformBindings.Writer UI_BLEND = UI_BLEND_BLOCK.writer();

    static {
        ROUTER.add(new MsdfTextBackend(STATS));
        ROUTER.add(new BitmapAtlasTextBackend(STATS));
        ROUTER.add(new VanillaSodiumTextBackend(STATS));
    }

    public static TextBackendRouter router() {
        return ROUTER;
    }

    public static GlyphAtlasManager glyphAtlases() {
        return CombatantRenderSystem.resources().glyphAtlases();
    }

    public static void beginFrame() {
        glyphFrame++;
        STATS.reset();
        ShapingFrameCache.beginFrame();
    }

    public static void endFrame() { ShapingFrameCache.endFrame(); }

    public static void releaseShapingStorage() { ShapingFrameCache.release(); }

    static long glyphFrame() {
        return glyphFrame;
    }

    /** Resolves authored text at submission time, rather than replaying strings at frame end. */
    public static void record(TextDrawCommand command) {
        if (command == null || command.text() == null || command.text().isEmpty()) return;
        STATS.recorded();
        if (command.effect() != null && command.effect().enabled()) STATS.effect();
        if (command.clip() != null && command.clip().enabled()) STATS.clipped();
        ROUTER.draw(command, CombatantRenderSystem.ensureFrameContext(), CombatantRenderSystem.rhi());
        STATS.submitted();
    }

    public static TextCommandStatsSnapshot statsSnapshot() {
        return STATS.snapshot();
    }

    public static void noteDirectAdjacentTextBatch(int commands) {
        STATS.directAdjacentTextBatch(commands);
    }

    public static void submitLiquidGlassGlyphMesh(String label,
                                                   GlyphFont font,
                                                   MeshBuilder mesh,
                                                   RenderPipeline pipeline,
                                                   TextPlacementMode placement,
                                                   double boundsX,
                                                   double boundsY,
                                                   double boundsWidth,
                                                   double boundsHeight) {
        submitLiquidGlassGlyphMesh(label, font, mesh, pipeline, placement,
                boundsX, boundsY, boundsWidth, boundsHeight, null);
    }

    public static void submitLiquidGlassGlyphMesh(String label,
                                                   GlyphFont font,
                                                   MeshBuilder mesh,
                                                   RenderPipeline pipeline,
                                                   TextPlacementMode placement,
                                                   double boundsX,
                                                   double boundsY,
                                                   double boundsWidth,
                                                   double boundsHeight,
                                                   UiBackdropRequest backdrop) {
        if (font == null || mesh == null || pipeline == null) return;
        if (mesh.isBuilding()) mesh.end();
        if (mesh.getIndicesCount() <= 0) return;

        UiRect bounds = UiRect.of(boundsX, boundsY, boundsWidth, boundsHeight);
        TextPlacementMode uiPlacement = placement != null ? placement : TextPlacementMode.UI;
        if (uiPlacement == TextPlacementMode.UI || uiPlacement == TextPlacementMode.SCREEN_SPACE) {
            if (UiRenderDispatcher.enqueueLiquidGlassTextMesh(
                    label, font, mesh, pipeline, uiPlacement, bounds, null, backdrop)) {
                return;
            }
            boolean auto = UiRenderDispatcher.beginAutoBatch();
            if (auto) {
                try {
                    if (UiRenderDispatcher.enqueueLiquidGlassTextMesh(
                            label, font, mesh, pipeline, uiPlacement, bounds, null, backdrop)) {
                        return;
                    }
                } finally {
                    UiRenderDispatcher.endAutoBatch(true);
                }
            }
        }

        submitGlyphMeshImmediate(label, font, mesh,
                font instanceof GlyphMaskFont ? UiTextPipelines.UI_TEXT_MASK_FAST
                        : (font.isMsdf() ? UiTextPipelines.UI_TEXT_MSDF_FAST : UiTextPipelines.UI_TEXT_FAST),
                uiPlacement);
    }

    public static void submitLiquidGlassBlendGlyphMesh(String label,
                                                        GlyphFont font,
                                                        MeshBuilder mesh,
                                                        TextPlacementMode placement,
                                                        double boundsX,
                                                        double boundsY,
                                                        double boundsWidth,
                                                        double boundsHeight,
                                                        UiBackdropBlendSpec blend,
                                                        UiBackdropRequest backdrop) {
        if (font == null || mesh == null) return;
        if (mesh.isBuilding()) mesh.end();
        if (mesh.getIndicesCount() <= 0) return;

        UiRect bounds = UiRect.of(boundsX, boundsY, boundsWidth, boundsHeight);
        UiBackdropRequest request = backdrop != null
                ? backdrop.withCaptureBounds(bounds)
                : UiBackdropRequest.currentTargetGlass(
                bounds, UiBlurQuality.LIQUID_GLASS, UiBlurQuality.GLASS_OFFSET_PX);
        UiBackdropBlendSpec material = blend != null ? blend : UiBackdropBlendSpec.NORMAL;
        TextPlacementMode uiPlacement = placement != null ? placement : TextPlacementMode.UI;
        RenderPipeline pipeline = UiTextPipelines.UI_TEXT_MSDF_GLASS_BLEND_FAST;

        if (uiPlacement == TextPlacementMode.UI || uiPlacement == TextPlacementMode.SCREEN_SPACE) {
            if (UiRenderDispatcher.enqueueLiquidGlassTextMesh(
                    label, font, mesh, pipeline, uiPlacement, bounds, material, request)) {
                return;
            }
            boolean auto = UiRenderDispatcher.beginAutoBatch();
            if (auto) {
                try {
                    if (UiRenderDispatcher.enqueueLiquidGlassTextMesh(
                            label, font, mesh, pipeline, uiPlacement, bounds, material, request)) {
                        return;
                    }
                } finally {
                    UiRenderDispatcher.endAutoBatch(true);
                }
            }
        }

        submitGlyphMeshImmediate(label, font, mesh,
                font instanceof GlyphMaskFont ? UiTextPipelines.UI_TEXT_MASK_FAST
                        : (font.isMsdf() ? UiTextPipelines.UI_TEXT_MSDF_FAST : UiTextPipelines.UI_TEXT_FAST),
                uiPlacement);
    }

    public static void submitGlyphMesh(String label,
                                       GlyphFont font,
                                       MeshBuilder mesh,
                                       RenderPipeline pipeline,
                                       TextPlacementMode placement) {
        if (font == null || mesh == null || pipeline == null) return;
        if (mesh.isBuilding()) mesh.end();
        if (mesh.getIndicesCount() <= 0) return;

        // When UI rendering is inside a UI renderer batch, text becomes an ordered batch entry.
        // It may merge only with adjacent compatible text runs; it must never be moved across shapes,
        // items, scissor/marquee boundaries or world/placement-specific text.
        if (placement == null || placement == TextPlacementMode.UI || placement == TextPlacementMode.SCREEN_SPACE) {
            TextPlacementMode uiPlacement = placement != null ? placement : TextPlacementMode.UI;
            boolean enqueued = UiRenderDispatcher.enqueueTextMesh(label, font, mesh, pipeline, uiPlacement);
            if (enqueued) return;

            // UI text must not bypass the UI compiler/executor just because no caller-owned
            // UI renderer batch is active. Create the same short-lived ordered batch used by
            // ordinary auto-batched primitives; deferred recording is handled by that batcher too.
            boolean auto = UiRenderDispatcher.beginAutoBatch();
            if (auto) {
                try {
                    if (UiRenderDispatcher.enqueueTextMesh(label, font, mesh, pipeline, uiPlacement)) {
                        return;
                    }
                } finally {
                    UiRenderDispatcher.endAutoBatch(true);
                }
            }
        }

        submitGlyphMeshImmediate(label, font, mesh, pipeline, placement);
    }

    public static void submitGlyphMeshImmediate(String label,
                                                GlyphFont font,
                                                MeshBuilder mesh,
                                                RenderPipeline pipeline,
                                                TextPlacementMode placement) {
        List<RhiDrawCommand> commands = new ArrayList<>(1);
        appendGlyphMeshCommand(commands, label, font, mesh, pipeline, placement);
        CombatantRenderSystem.rhi().drawMeshes(commands);
    }

    /** Appends glyph geometry to an existing ordered pass stream without changing painter order. */
    public static void appendGlyphMeshCommand(List<RhiDrawCommand> commands,
                                              String label,
                                              GlyphFont font,
                                              MeshBuilder mesh,
                                              RenderPipeline pipeline,
                                              TextPlacementMode placement) {
        appendGlyphMeshCommand(commands, label, font, mesh, pipeline, placement, UiClipSnapshot.NONE);
    }

    /** Appends glyph geometry with the immutable clip state captured when the text was enqueued. */
    public static void appendGlyphMeshCommand(List<RhiDrawCommand> commands,
                                              String label,
                                              GlyphFont font,
                                              MeshBuilder mesh,
                                              RenderPipeline pipeline,
                                              TextPlacementMode placement,
                                              UiClipSnapshot clipSnapshot) {
        if (commands == null || font == null || mesh == null || pipeline == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.gameRenderer.mainRenderTarget() == null) return;
        appendGlyphMeshCommand(commands, label, font, mesh, pipeline, placement, clipSnapshot,
                mc.gameRenderer.mainRenderTarget().getColorTextureView());
    }

    /** Explicit attachment for caller-owned prepared glyph runs; does not enqueue UI work. */
    public static void appendGlyphMeshCommand(List<RhiDrawCommand> commands,
                                              String label, GlyphFont font, MeshBuilder mesh,
                                              RenderPipeline pipeline, TextPlacementMode placement,
                                              UiClipSnapshot clipSnapshot, GpuTextureView target) {
        if (commands == null) return;
        if (font == null || mesh == null || pipeline == null) return;
        if (mesh.isBuilding()) mesh.end();
        if (mesh.getIndicesCount() <= 0) return;

        UiClipSnapshot clip = clipSnapshot != null ? clipSnapshot : UiClipSnapshot.NONE;
        RenderPipeline resolvedPipeline = pipeline;
        if (clip.usesAnalyticPipeline()) {
            resolvedPipeline = CombatantRenderPipelines.analyticClipTextPipeline(pipeline);
            if (resolvedPipeline == null) {
                throw new IllegalStateException("UI text pipeline " + pipeline.getLocation()
                        + " has no ANALYTIC_CLIP variant for clip snapshot " + clip.id());
            }
        }

        AbstractTexture texture = resolvedGlyphTexture(font);
        if (texture == null || target == null || target.isClosed() || target.texture().isClosed()
                || target.texture() == texture.getTextureView().texture()) return;

        GpuMeshHandle handle = null;
        try {
            handle = CombatantRenderSystem.rhi().dynamicMeshes().upload(mesh);
            noteGlyphMeshUpload(font, mesh, placement);

            RhiDrawCommand.Builder command = RhiDrawCommand.builder(label != null ? label : "Combatant Text")
                    .pipeline(resolvedPipeline)
                    .colorAttachment(target)
                    .mesh(handle)
                    .sampler("u_Texture", texture.getTextureView(), texture.getSampler());

            if (clip.usesAnalyticPipeline()) {
                UiClipUniforms.bind(command, clip);
            }

            if (font.isMsdf() && pipeline != UiTextPipelines.UI_TEXT_OUTLINE_FAST
                    && pipeline != UiTextPipelines.UI_TEXT_OUTLINE_FAST_ANALYTIC_CLIP) {
                MsdfTextUniforms.update(font.getPxRange(), font.getAtlasWidth(), font.getAtlasHeight());
                command.uniform("MsdfText", MsdfTextUniforms.get());
            }

            commands.add(command.build());
            handle = null;
        } finally {
            if (handle != null) handle.close();
        }
    }

    public static void appendLiquidGlassGlyphMeshCommand(List<RhiDrawCommand> commands,
                                                         String label,
                                                         GlyphFont font,
                                                         MeshBuilder mesh,
                                                         RenderPipeline pipeline,
                                                         TextPlacementMode placement,
                                                         UiClipSnapshot clipSnapshot,
                                                         GpuTextureView sceneView,
                                                         GpuSampler sceneSampler,
                                                         GpuTextureView blurView,
                                                         GpuSampler blurSampler,
                                                         float framebufferWidth,
                                                         float framebufferHeight) {
        if (commands == null || font == null || mesh == null || pipeline == null) return;
        if (sceneView == null || sceneSampler == null || blurView == null || blurSampler == null) return;
        if (mesh.isBuilding()) mesh.end();
        if (mesh.getIndicesCount() <= 0 || !font.isMsdf()) return;

        UiClipSnapshot clip = clipSnapshot != null ? clipSnapshot : UiClipSnapshot.NONE;
        RenderPipeline resolvedPipeline = clippedMaterialTextPipeline(pipeline, clip);
        AbstractTexture texture = resolvedGlyphTexture(font);
        if (texture == null) return;
        GpuSampler glyphSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        if (glyphSampler == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer.mainRenderTarget() == null) return;

        int vertexBytes = mesh.getVertexBytes();
        int indexBytes = mesh.getIndexBytes();
        GpuMeshHandle handle = null;
        try {
            handle = CombatantRenderSystem.rhi().dynamicMeshes().upload(mesh);
            STATS.meshUpload(vertexBytes, indexBytes);
            STATS.glyphs(Math.max(0, mesh.getVertexCount() / 4));
            STATS.backend(TextBackendPreference.MSDF);

            UIBatchUniforms.update(framebufferWidth, framebufferHeight);
            MsdfTextUniforms.update(font.getPxRange(), font.getAtlasWidth(), font.getAtlasHeight());

            RhiDrawCommand.Builder command = RhiDrawCommand.builder(
                            label != null ? label : "Combatant Liquid Glass Text")
                    .pipeline(resolvedPipeline)
                    .colorAttachment(mc.gameRenderer.mainRenderTarget().getColorTextureView())
                    .mesh(handle)
                    .sampler("u_Texture", texture.getTextureView(), glyphSampler)
                    .sampler("u_BlurTexture", blurView, blurSampler)
                    .uniform("UIBatch", UIBatchUniforms.get())
                    .uniform("MsdfText", MsdfTextUniforms.get());
            if (pipeline == UiTextPipelines.UI_TEXT_MSDF_GLASS_FAST) {
                command.uniform(UiGlassFrameUniforms.BLOCK_NAME,
                        UiGlassFrameUniforms.update(mc, framebufferWidth, framebufferHeight));
            } else {
                command.sampler("u_SceneTexture", sceneView, sceneSampler);
            }

            if (clip.usesAnalyticPipeline()) UiClipUniforms.bind(command, clip);
            commands.add(command.build());
            handle = null;
        } finally {
            if (handle != null) handle.close();
        }
    }

    public static void appendLiquidGlassBlendGlyphMeshCommand(List<RhiDrawCommand> commands,
                                                              String label,
                                                              GlyphFont font,
                                                              MeshBuilder mesh,
                                                              TextPlacementMode placement,
                                                              UiClipSnapshot clipSnapshot,
                                                              GpuTextureView sceneView,
                                                              GpuSampler sceneSampler,
                                                              GpuTextureView blurView,
                                                              GpuSampler blurSampler,
                                                              float framebufferWidth,
                                                              float framebufferHeight,
                                                              UiBackdropBlendSpec blend) {
        if (commands == null || font == null || mesh == null) return;
        if (sceneView == null || sceneSampler == null || blurView == null || blurSampler == null) return;
        if (mesh.isBuilding()) mesh.end();
        if (mesh.getIndicesCount() <= 0 || !font.isMsdf()) return;

        UiClipSnapshot clip = clipSnapshot != null ? clipSnapshot : UiClipSnapshot.NONE;
        RenderPipeline resolvedPipeline = clippedMaterialTextPipeline(UiTextPipelines.UI_TEXT_MSDF_GLASS_BLEND_FAST, clip);
        AbstractTexture texture = resolvedGlyphTexture(font);
        if (texture == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer.mainRenderTarget() == null) return;

        int vertexBytes = mesh.getVertexBytes();
        int indexBytes = mesh.getIndexBytes();
        GpuMeshHandle handle = null;
        try {
            handle = CombatantRenderSystem.rhi().dynamicMeshes().upload(mesh);
            STATS.meshUpload(vertexBytes, indexBytes);
            STATS.glyphs(Math.max(0, mesh.getVertexCount() / 4));
            STATS.backend(TextBackendPreference.MSDF);

            UIBatchUniforms.update(framebufferWidth, framebufferHeight);
            MsdfTextUniforms.update(font.getPxRange(), font.getAtlasWidth(), font.getAtlasHeight());

            RhiDrawCommand.Builder command = RhiDrawCommand.builder(
                            label != null ? label : "Combatant Backdrop Blend Text")
                    .pipeline(resolvedPipeline)
                    .colorAttachment(mc.gameRenderer.mainRenderTarget().getColorTextureView())
                    .mesh(handle)
                    .sampler("u_Texture", texture.getTextureView(), texture.getSampler())
                    .sampler("u_SceneTexture", sceneView, sceneSampler)
                    .sampler("u_BlurTexture", blurView, blurSampler)
                    .uniform("UIBatch", UIBatchUniforms.get())
                    .uniform(UI_BLEND_BLOCK.name(), uploadUiBlend(blend))
                    .uniform("MsdfText", MsdfTextUniforms.get());

            if (clip.usesAnalyticPipeline()) UiClipUniforms.bind(command, clip);
            commands.add(command.build());
            handle = null;
        } finally {
            if (handle != null) handle.close();
        }
    }

    private static RenderPipeline clippedMaterialTextPipeline(RenderPipeline pipeline, UiClipSnapshot clip) {
        if (!clip.usesAnalyticPipeline()) return pipeline;
        RenderPipeline resolved = CombatantRenderPipelines.analyticClipTextPipeline(pipeline);
        if (resolved == null) {
            throw new IllegalStateException("UI text material has no analytic clip variant: " + pipeline.getLocation());
        }
        return resolved;
    }

    /** Common accounting for a glyph mesh uploaded by either ordinary or native lowering. */
    public static void noteGlyphMeshUpload(GlyphFont font, MeshBuilder mesh, TextPlacementMode placement) {
        STATS.meshUpload(mesh.getVertexBytes(), mesh.getIndexBytes());
        STATS.glyphs(Math.max(0, mesh.getVertexCount() / 4));
        if (placement != null && placement.world()) STATS.worldPlacement();
        STATS.backend(font.isMsdf() ? TextBackendPreference.MSDF : TextBackendPreference.BITMAP_ATLAS);
    }

    /** Resolved meshes can outlive the font's shaping state while an ordered submission pins its atlas. */
    public static Texture resolvedGlyphTexture(GlyphFont font) {
        if (font == null) return null;
        Texture texture = font.getTexture();
        if (texture == null) return null;
        GlyphAtlasPage page = font.atlasPage();
        if (page != null && (!page.belongsTo(glyphAtlases()) || page.texture() != texture)) return null;
        if (!font.isReady() && (page == null || !page.isPinned())) return null;
        if (texture.getTextureView() == null || texture.getSampler() == null
                || texture.getTextureView().isClosed() || texture.getTextureView().texture().isClosed()) return null;
        return texture;
    }

    /** Shared frame-owned backdrop blend uniform for ordinary and native glyph draws. */
    public static GpuBufferSlice uploadUiBlend(UiBackdropBlendSpec requested) {
        UiBackdropBlendSpec spec = requested != null ? requested : UiBackdropBlendSpec.NORMAL;
        int tone0 = spec.tone0Argb();
        int tone1 = spec.tone1Argb();
        return UI_BLEND
                .vec4("uBlendParams", spec.mode().shaderId(), spec.strength(), spec.pivot(), spec.softness())
                .vec4("uBlendTone0",
                        ((tone0 >>> 16) & 0xFF) / 255.0f,
                        ((tone0 >>> 8) & 0xFF) / 255.0f,
                        (tone0 & 0xFF) / 255.0f,
                        ((tone0 >>> 24) & 0xFF) / 255.0f)
                .vec4("uBlendTone1",
                        ((tone1 >>> 16) & 0xFF) / 255.0f,
                        ((tone1 >>> 8) & 0xFF) / 255.0f,
                        (tone1 & 0xFF) / 255.0f,
                        ((tone1 >>> 24) & 0xFF) / 255.0f)
                .upload(64);
    }

    public static RenderPipeline uiPipelineFor(GlyphFont font) {
        if (font instanceof GlyphMaskFont) return UiTextPipelines.UI_TEXT_MASK;
        return font != null && font.isMsdf() ? UiTextPipelines.UI_TEXT_MSDF : UiTextPipelines.UI_TEXT;
    }
}
