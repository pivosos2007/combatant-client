/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.FeatureTargetRenderer;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.mixininterface.IMsaaTexture;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Detached vanilla text submission for one caller-owned render barrier. Consume in the
 * originating frame with the appropriate UI projection, scissor and compatible attachments.
 * The destination owns clearing, compositing and any surface response. Closing an unused
 * run discards its CPU submission; GPU execution is single-use, including on failure.
 */
public final class VanillaFeatureGlyphRun implements AutoCloseable {
    private SubmitNodeStorage storage;
    private Supplier<FeatureRenderDispatcher> dispatcher;

    VanillaFeatureGlyphRun(SubmitNodeStorage storage, Supplier<FeatureRenderDispatcher> dispatcher) {
        this.storage = Objects.requireNonNull(storage, "storage");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    /** Validates without consuming storage or resolving the dispatcher. */
    public void validateTarget(GpuTextureView color, GpuTextureView depth) {
        if (storage == null) throw new IllegalStateException("Feature glyph run has been consumed or closed");
        if (!RhiColorReplay.canSample(color, depth)
                || color.getWidth(0) <= 0 || color.getHeight(0) <= 0
                || color.getWidth(0) != depth.getWidth(0) || color.getHeight(0) != depth.getHeight(0)
                || samples(color) != samples(depth)) {
            throw new IllegalArgumentException("Feature glyph run requires live matching color and depth attachments");
        }
    }

    public void drawTo(GpuTextureView color, GpuTextureView depth) {
        validateTarget(color, depth);
        SubmitNodeStorage submitted = storage;
        Supplier<FeatureRenderDispatcher> source = dispatcher;
        close();
        FeatureTargetRenderer.render("combatant:prepared-vanilla-text", source.get(), submitted,
                color, depth, FeatureTargetRenderer.Selection.ALL);
    }

    private static int samples(GpuTextureView view) {
        return view.texture() instanceof IMsaaTexture msaa ? msaa.combatant$getSamples() : 1;
    }

    @Override public void close() {
        storage = null;
        dispatcher = null;
    }
}
