/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.ui.effect.UiSpatialFilterScale;

/**
 * Shared render-thread lowering for a wide, single-axis Gaussian filter.
 * Reduced targets are frame-owned, keyed by extent and format, and borrowed only
 * during synchronous passes. No producer callback may execute while they are live.
 */
final class UiMultiscaleFilter {
    enum Operation { REDUCE, GAUSSIAN, EXPAND }

    /** Encodes and submits one full-target pass; never retains or re-enters the scratch owner. */
    @FunctionalInterface
    interface Pass {
        /**
         * @param operation resampling or Gaussian operation
         * @param input borrowed sampled texture
         * @param output distinct writable texture
         * @param amount support in input texels for Gaussian, output axis extent for resampling
         */
        void draw(Operation operation, GpuTextureView input, GpuTextureView output, float amount);
    }

    private UiMultiscaleFilter() {}

    /**
     * Reduces one axis using successive area averages, filters at the selected extent,
     * and reconstructs the full extent. Source and destination must be distinct,
     * compatible base-mip RGBA8 or RGBA16F single-sample views. The caller owns both.
     * The orthogonal axis is never resampled. If no reduction is possible, executes
     * the bounded direct kernel, including on one-texel-wide targets.
     * @param input full-size sampled surface
     * @param output full-size writable surface
     * @param radius nominal physical Gaussian support
     * @param vertical whether to filter the height axis
     * @param pass synchronous GPU lowering for the input format
     */
    static void render(GpuTextureView input, GpuTextureView output, float radius, boolean vertical, Pass pass) {
        if (!UiNativeClip.singleSample(input) || !RhiColorReplay.compatible(input, output)
                || !RhiColorReplay.canSample(output, input) || input.baseMipLevel() != 0 || output.baseMipLevel() != 0)
            throw new IllegalArgumentException("Multiscale filter requires distinct compatible base-mip surfaces");
        GpuFormat format = input.texture().getFormat();
        if (format != GpuFormat.RGBA8_UNORM && format != GpuFormat.RGBA16_FLOAT)
            throw new IllegalArgumentException("Unsupported multiscale filter format: " + format);
        int full = extent(input, vertical);
        int reduced = UiSpatialFilterScale.reducedExtent(full, radius);
        if (reduced == full) {
            pass.draw(Operation.GAUSSIAN, input, output, radius);
            return;
        }
        var current = input;
        for (int size = full; size > reduced; ) {
            size = UiSpatialFilterScale.halfExtent(size);
            var next = scratch(input, output, current, vertical, size, false);
            pass.draw(Operation.REDUCE, current, next, size);
            current = next;
        }
        var filtered = scratch(input, output, current, vertical, reduced, true);
        pass.draw(Operation.GAUSSIAN, current, filtered, UiSpatialFilterScale.scaledSupport(full, reduced, radius));
        pass.draw(Operation.EXPAND, filtered, output, full);
    }

    private static int extent(GpuTextureView view, boolean vertical) {
        return vertical ? view.getHeight(0) : view.getWidth(0);
    }

    /** The filtered slot is distinct from the final reduction of the same size. */
    static TransientTargetDescriptor descriptor(int width, int height, GpuFormat format, boolean filtered) {
        return new TransientTargetDescriptor("ui-filter-" + format + "-" + width + "x" + height + (filtered ? "-filtered" : "-reduced"),
                width, height, false, format, 1, TransientTargetDescriptor.Lifetime.FRAME, "UiMultiscaleFilter");
    }

    private static GpuTextureView scratch(GpuTextureView input, GpuTextureView output, GpuTextureView current,
                                          boolean vertical, int size, boolean filtered) {
        int width = vertical ? input.getWidth(0) : size;
        int height = vertical ? size : input.getHeight(0);
        var format = input.texture().getFormat();
        var target = CombatantRenderSystem.resources().frameTransient(descriptor(width, height, format, filtered));
        if (target == null) throw new IllegalStateException("Multiscale filter scratch unavailable");
        var view = target.getColorTextureView();
        UiSurfaceCompositor.requireIndependentSample(view);
        if (!UiNativeClip.singleSample(view) || view.baseMipLevel() != 0 || view.texture().getFormat() != format
                || view.getWidth(0) != width || view.getHeight(0) != height
                || !RhiColorReplay.canSample(view, input) || !RhiColorReplay.canSample(view, output)
                || !RhiColorReplay.canSample(view, current))
            throw new IllegalStateException("Multiscale filter scratch aliases live storage or has wrong layout");
        return view;
    }
}
