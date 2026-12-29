/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.ui.UiCompositePipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiCoverageFilter.PixelSupport;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

/**
 * Render-thread alpha extraction and filtering on frame-pooled scratch. The caller must
 * validate all attachments against live source/destination leases before any draw and
 * consume the returned tinted premultiplied surface synchronously, before scratch reuse.
 * No callbacks run during filtering. A sibling or completed child can reuse the same keys.
 */
final class UiCoverageMask {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UICoverageFilter");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    private static final int EXTRACT = 0, DILATE = 1, ERODE = 2, GAUSSIAN = 3, TINT = 4, REDUCE = 5, EXPAND = 6;
    private static final ThreadLocal<MultiscalePass> MULTISCALE_PASS = ThreadLocal.withInitial(MultiscalePass::new);

    private UiCoverageMask() {}

    static final class MultiscalePass implements UiMultiscaleFilter.Pass {
        GpuSampler sampler;
        boolean vertical;

        @Override
        public void draw(UiMultiscaleFilter.Operation operation, GpuTextureView input,
                         GpuTextureView output, float amount) {
            pass(input, output, sampler, switch (operation) {
                case REDUCE -> REDUCE;
                case GAUSSIAN -> GAUSSIAN;
                case EXPAND -> EXPAND;
            }, vertical, amount, 0);
        }
    }

    static MultiscalePass acquireMultiscalePass(GpuSampler sampler, boolean vertical) {
        MultiscalePass pass = MULTISCALE_PASS.get();
        pass.sampler = sampler;
        pass.vertical = vertical;
        return pass;
    }

    static void releaseMultiscalePass(MultiscalePass pass) {
        pass.sampler = null;
        pass.vertical = false;
    }

    static TransientTargetDescriptor descriptor(int width, int height, boolean second) {
        return UiTransientTargetDescriptors.coverage(width, height, second);
    }

    /** Returns the final scratch view; this view is borrowed until the next filter invocation. */
    static GpuTextureView render(GpuTextureView source, GpuTextureView first, GpuTextureView second,
                                 PixelSupport support, int argb) {
        requirePair(source, first);
        GpuSampler sampler = PostProcessManager.getSampler();
        if (sampler == null) throw new IllegalStateException("No UI coverage sampler");
        var filtered = filter(source, first, second, support, sampler);
        var output = filtered == first ? second : first;
        pass(filtered, output, sampler, TINT, false, 0f, argb);
        return output;
    }

    /** Returns the original source for identity, otherwise a borrowed white alpha mask. */
    static GpuTextureView filter(GpuTextureView source, GpuTextureView first, GpuTextureView second,
                                 PixelSupport support, GpuSampler sampler) {
        if (support.identity()) return source;
        return filter(source, first, second, support.radiusX(), support.radiusY(),
                support.spreadX(), support.spreadY(), sampler);
    }

    static GpuTextureView filter(GpuTextureView source, GpuTextureView first, GpuTextureView second,
                                 float radiusX, float radiusY, float spreadX, float spreadY,
                                 GpuSampler sampler) {
        if (radiusX == 0f && radiusY == 0f && spreadX == 0f && spreadY == 0f) return source;
        requirePair(source, first);
        requirePair(source, second);
        requirePair(first, second);
        pass(source, first, sampler, EXTRACT, false, 0f, 0);
        var current = first;
        var next = second;
        for (int step = 0; step < 4; step++) {
            boolean vertical = (step & 1) != 0;
            boolean morphology = step < 2;
            float amount = switch (step) {
                case 0 -> spreadX;
                case 1 -> spreadY;
                case 2 -> radiusX;
                default -> radiusY;
            };
            if (amount == 0f) continue;
            int mode = morphology ? (amount > 0f ? DILATE : ERODE) : GAUSSIAN;
            float remaining = Math.abs(amount);
            // Integer morphology windows compose exactly. Only the last window may be fractional.
            do {
                float part = morphology ? Math.min(remaining, UiCoverageFilter.MAX_DIRECT_SUPPORT) : remaining;
                if (!morphology && part > UiCoverageFilter.MAX_DIRECT_SUPPORT) {
                    MultiscalePass sink = acquireMultiscalePass(sampler, vertical);
                    try {
                        UiMultiscaleFilter.render(current, next, part, vertical, sink);
                    } finally {
                        releaseMultiscalePass(sink);
                    }
                } else pass(current, next, sampler, mode, vertical, part, 0);
                var swap = current;
                current = next;
                next = swap;
                remaining -= part;
            } while (remaining > 0f);
        }
        return current;
    }

    private static void requirePair(GpuTextureView a, GpuTextureView b) {
        if (!RhiColorReplay.compatible(a, b) || !RhiColorReplay.canSample(b, a))
            throw new IllegalArgumentException("Coverage filter requires distinct compatible targets");
    }

    private static void pass(GpuTextureView input, GpuTextureView output, GpuSampler sampler,
                             int mode, boolean vertical, float support, int argb) {
        var state = WRITER.vec4("uCoverageParams", mode, vertical ? 1f : 0f, support, 0f)
                .vec4("uCoverageTint", ((argb >>> 16) & 255) / 255f, ((argb >>> 8) & 255) / 255f,
                        (argb & 255) / 255f, ((argb >>> 24) & 255) / 255f).upload(64);
        var command = FullscreenDrawCommand.builder("UI coverage filter")
                .pipeline(UiCompositePipelines.COVERAGE_FILTER).colorAttachment(output)
                .uniform(BLOCK.name(), state).sampler("u_CoverageInput", input, sampler).build();
        UiPassExecutor.invalidateCapturedWrite(output);
        CombatantRenderSystem.rhi().drawFullscreen(command);
    }
}
