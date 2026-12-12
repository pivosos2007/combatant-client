/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectLowering;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectPipelines;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.text.GlyphFont;
import combatant.client.render.engine.text.FeatureGlyphSink;
import combatant.client.render.engine.text.TextCommandBuffer;
import combatant.client.render.engine.text.TextRenderSystem;
import combatant.client.render.engine.text.VanillaFeatureGlyphRun;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.Objects;

/**
 * Prepared mesh and admitted Vanilla feature glyphs at a caller-owned ordered barrier. Uses the same
 * copy/pin buffer and native/fallback draw stream as regular ordered text, without
 * consulting the recording effect stack or entering another UI recording queue.
 * The caller validates the complete label sequence before writing any related surface.
 */
final class UiPreparedGlyphs implements FeatureGlyphSink, AutoCloseable {
    private final TextCommandBuffer buffer = new TextCommandBuffer();
    private final ArrayList<Object> order = new ArrayList<>(4);
    private final UiClipSnapshot clip;
    private final UiScissorSnapshot scissor;
    private final UiEffectChain effects;
    private boolean sealed;
    private boolean consumed;
    private boolean closed;

    UiPreparedGlyphs(UiClipSnapshot clip, UiScissorSnapshot scissor, UiEffectChain effects) {
        this.clip = Objects.requireNonNull(clip, "clip");
        this.scissor = Objects.requireNonNull(scissor, "scissor");
        this.effects = Objects.requireNonNull(effects, "effects");
    }

    @Override public void append(String label, GlyphFont font, MeshBuilder mesh,
                                 RenderPipeline pipeline, TextPlacementMode placement) {
        if (closed || sealed) throw new IllegalStateException("Prepared glyph recording is closed");
        Objects.requireNonNull(mesh, "mesh");
        if (mesh.isBuilding()) throw new IllegalArgumentException("Expected completed glyph geometry");
        if (mesh.getIndicesCount() <= 0) return;
        if (placement == null || !placement.screenLike() || !mesh.isCompatibleWith(pipeline))
            throw new IllegalArgumentException("Prepared glyphs require compatible UI geometry");
        if (font == null || font.atlasPage() == null || !font.atlasPage().isLive()
                || TextRenderSystem.resolvedGlyphTexture(font) == null)
            throw new IllegalStateException("Prepared glyphs require a live registered atlas page");
        RenderPipeline resolved = clip.usesAnalyticPipeline()
                ? CombatantRenderPipelines.analyticClipTextPipeline(pipeline) : pipeline;
        if (resolved == null) throw new IllegalArgumentException("Prepared glyph pipeline lacks an analytic clip variant");
        if (effects.active()) UiSurfaceEffectPipelines.requireSupported(resolved);
        buffer.append(order, label, font, mesh, pipeline, placement, null, null, null, scissor, clip, effects);
    }

    /** Owns the detached run after successful admission. Do not approximate analytic coverage. */
    @Override public void appendFeature(VanillaFeatureGlyphRun run) {
        if (closed || sealed) throw new IllegalStateException("Prepared glyph recording is closed");
        requireFeatureContract(effects.active(), clip.usesAnalyticPipeline());
        order.add(Objects.requireNonNull(run, "feature glyph run"));
    }

    static void requireFeatureContract(boolean activeEffects, boolean analyticClip) {
        if (activeEffects || analyticClip)
            throw new UnsupportedOperationException("Vanilla feature glyphs cannot preserve analytic clipping or surface responses");
    }

    /** Seals CPU geometry and validates every retained atlas and feature run before drawing. */
    void validateTargets(GpuTextureView color, GpuTextureView replay, GpuTextureView depth) {
        if (closed || consumed) throw new IllegalStateException("Prepared glyph recording is closed or consumed");
        if (!RhiColorReplay.isLive(color)) throw new IllegalStateException("Prepared glyph target is not live");
        if (!UiPassCompiler.matchesScissor(scissor, GlobalScissorState.snapshot()))
            throw new IllegalStateException("Prepared glyph scissor does not match the ordered barrier");
        replay = replayTarget(color, replay);
        for (Object entry : order) {
            if (entry instanceof VanillaFeatureGlyphRun feature) {
                feature.validateTarget(color, depth);
                if (replay != null) {
                    // Preserve the existing primary-only Vanilla behavior, explicitly diagnosed.
                    // A color-only underlay is not a verified Vanilla feature render pass.
                    DebugLog.warnOnce("ui.item-label.vanilla-replay", "[UI] Vanilla item glyphs use primary-only fallback: color-only underlay has no verified feature depth/blend contract");
                }
                continue;
            }
            TextBatch batch = (TextBatch) entry;
            if (batch.isEmpty()) continue;
            var atlas = TextRenderSystem.resolvedGlyphTexture(batch.font);
            if (!batch.hasCurrentAtlasLease() || atlas == null
                    || !UiSceneResources.canSample(color, atlas.getTextureView())
                    || (replay != null && !UiSceneResources.canSample(replay, atlas.getTextureView())))
                throw new IllegalStateException("Prepared glyph atlas or destination is no longer compatible");
        }
        sealed = true;
    }

    private static GpuTextureView replayTarget(GpuTextureView color, GpuTextureView replay) {
        return RhiColorReplay.distinctTarget(color, replay);
    }

    /** Submits once, preserving mixed glyph painter order at each feature boundary. */
    int draw(GpuTextureView color, GpuTextureView replay, GpuTextureView depth,
             int framebufferWidth, int framebufferHeight) {
        validateTargets(color, replay, depth);
        replay = replayTarget(color, replay);
        consumed = true;
        if (order.isEmpty()) return 0;
        int logicalDraws = 0;
        try (var stream = new UiCaptureDrawStream(order.size())) {
            var ordinary = stream.ordinary();
            for (Object entry : order) {
                if (entry instanceof VanillaFeatureGlyphRun feature) {
                    // Earlier mesh draws and their replays must finish before the feature pass.
                    stream.flush();
                    UiPassExecutor.invalidateCapturedWrite(color);
                    feature.drawTo(color, depth);
                    logicalDraws++;
                    continue;
                }
                TextBatch batch = (TextBatch) entry;
                if (batch.isEmpty()) continue;
                if (!stream.appendText(batch, color, replay)) {
                    int start = ordinary.size();
                    TextRenderSystem.appendGlyphMeshCommand(ordinary, batch.label, batch.font, batch.mesh,
                            batch.pipeline, batch.placement, batch.clipSnapshot, color);
                    if (ordinary.size() == start)
                        throw new IllegalStateException("Prepared glyph run could not be encoded");
                    if (effects.active()) UiSurfaceEffectLowering.apply(ordinary, start, effects,
                            framebufferWidth, framebufferHeight);
                    OrderedUiBatcher.mirrorNewDraws(ordinary, start, replay);
                }
                logicalDraws++;
            }
            stream.flush();
        }
        return logicalDraws;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        try {
            for (Object entry : order) {
                if (entry instanceof VanillaFeatureGlyphRun feature) feature.close();
            }
        } finally {
            order.clear();
            buffer.close();
        }
    }
}
