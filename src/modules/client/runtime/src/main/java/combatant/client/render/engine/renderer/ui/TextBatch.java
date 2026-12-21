/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.text.GlyphFont;
import combatant.client.render.engine.text.TextRenderSystem;
import combatant.client.render.engine.rhi.resource.GlyphAtlasPage;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;

/**
 * Pooled glyph geometry for one ordered UI entry. Retains the exact atlas page
 * until submission release; mesh storage is retained independently for reuse.
 */
public final class TextBatch {
    public String label;
    public GlyphFont font;
    private GlyphAtlasPage atlasLease;
    public RenderPipeline pipeline;
    public TextPlacementMode placement;
    public UiEffectChain effectChain = UiEffectChain.NONE;
    public UiClipSnapshot clipSnapshot = UiClipSnapshot.NONE;
    public UiScissorSnapshot scissorSnapshot = UiScissorSnapshot.NONE;
    public MeshBuilder mesh;
    /** Retain the other vertex layout when switching between ordinary/MSDF and outline glyphs. */
    private MeshBuilder spareMesh;
    public void begin(String label, GlyphFont font, RenderPipeline pipeline,
               TextPlacementMode placement, UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        releaseAtlas();
        effectChain = UiEffectChain.NONE;
        this.label = label != null ? label : "Combatant UI Text Batch";
        this.font = font;
        this.pipeline = pipeline;
        this.placement = placement != null ? placement : TextPlacementMode.UI;
        this.scissorSnapshot = scissorSnapshot != null ? scissorSnapshot : UiScissorSnapshot.NONE;
        this.clipSnapshot = clipSnapshot != null ? clipSnapshot : UiClipSnapshot.NONE;
        if (mesh != null && !mesh.isCompatibleWith(pipeline)) {
            // The text-batch pool is positional, not keyed by pipeline. An outline glyph
            // (POS2_TEXTURE_COLOR_RECT_PARAMS) can reuse a slot prewarmed for MSDF
            // (POS2_TEXTURE_COLOR). Never append bytes using the old stride.
            if (mesh.isBuilding()) mesh.end();
            if (spareMesh != null && !spareMesh.isCompatibleWith(pipeline)) {
                spareMesh.close();
                spareMesh = null;
            }
            MeshBuilder previous = mesh;
            mesh = spareMesh != null ? spareMesh : new MeshBuilder(pipeline);
            spareMesh = previous;
        } else if (mesh == null) {
            mesh = new MeshBuilder(pipeline);
        }
        if (mesh.isBuilding()) mesh.end();
        mesh.begin();
        if (font != null && font.atlasPage() != null) {
            atlasLease = TextRenderSystem.glyphAtlases().retainPage(font.atlasPage());
        }
    }

    public boolean canMerge(GlyphFont font, RenderPipeline pipeline, TextPlacementMode placement,
                            UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        return this.font == font
                && (font == null || atlasLease == font.atlasPage())
                && this.pipeline == pipeline
                && this.placement == (placement != null ? placement : TextPlacementMode.UI)
                && this.scissorSnapshot.id() == scissorSnapshot.id()
                && this.clipSnapshot.id() == clipSnapshot.id();
    }

    public void append(MeshBuilder source) {
        if (source == null) return;
        if (source.isBuilding()) source.end();
        if (source.getIndicesCount() <= 0) return;
        if (mesh == null || !mesh.isBuilding()) {
            begin(label, font, pipeline, placement, scissorSnapshot, clipSnapshot);
        }
        mesh.appendMesh(source);
    }

    /** A prepared submission must still refer to the exact physical page it retained. */
    boolean hasCurrentAtlasLease() {
        return font != null && atlasLease != null && atlasLease == font.atlasPage() && atlasLease.isPinned();
    }

    /** Drops references only after the ordered owner no longer needs this submission. */
    public void releaseSubmission() {
        releaseAtlas();
        label = null;
        font = null;
        pipeline = null;
        placement = null;
        effectChain = UiEffectChain.NONE;
        clipSnapshot = UiClipSnapshot.NONE;
        scissorSnapshot = UiScissorSnapshot.NONE;
    }

    private void releaseAtlas() {
        if (atlasLease == null) return;
        atlasLease.release();
        atlasLease = null;
    }

    /** Release both retained layouts on RHI shutdown/reload. */
    public void closeRetainedMeshes() {
        releaseAtlas();
        if (mesh != null) mesh.close();
        if (spareMesh != null) spareMesh.close();
        mesh = null;
        spareMesh = null;
    }

    public boolean isEmpty() {
        if (mesh == null) return true;
        if (mesh.isBuilding()) mesh.end();
        return mesh.getIndicesCount() <= 0;
    }
}
