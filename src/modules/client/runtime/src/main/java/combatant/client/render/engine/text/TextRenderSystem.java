/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.Texture;
import combatant.client.render.engine.rhi.resource.GlyphAtlasPage;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.renderer.ui.UiRenderDispatcher;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.resource.GlyphAtlasManager;
import combatant.client.render.engine.text.backend.*;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.MsdfTextUniforms;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;

/**
 * Owns glyph backend routing and RHI submission for resolved text geometry.
 */
public enum TextRenderSystem {
    ;
    private static final TextCommandStats STATS = new TextCommandStats();
    private static final TextBackendRouter ROUTER = new TextBackendRouter(STATS);
    private static long glyphFrame;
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

    public static RenderPipeline uiPipelineFor(GlyphFont font) {
        if (font instanceof GlyphMaskFont) return UiTextPipelines.UI_TEXT_MASK;
        return font != null && font.isMsdf() ? UiTextPipelines.UI_TEXT_MSDF : UiTextPipelines.UI_TEXT;
    }
}
