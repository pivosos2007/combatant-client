/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.ui.UiCompositePipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiCoverageFilter.PixelSupport;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import org.jetbrains.annotations.Nullable;

/**
 * Frame-local RGB16F bloom using full-size extraction/merge and direct or reduced-axis
 * Gaussian filtering. No callback may run between scratch acquisition and final resolve.
 */
final class UiBloomPass {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIBloom");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    private static final int EXTRACT = 0, FILTER = 1, MERGE = 2, REDUCE = 3, EXPAND = 4;
    private static final ThreadLocal<MultiscalePass> MULTISCALE_PASS = ThreadLocal.withInitial(MultiscalePass::new);

    private UiBloomPass() {}

    static final class MultiscalePass implements UiMultiscaleFilter.Pass {
        GpuSampler sampler;
        UiBloom bloom;
        boolean vertical;

        @Override
        public void draw(UiMultiscaleFilter.Operation operation, GpuTextureView input,
                         GpuTextureView output, float amount) {
            pass(switch (operation) {
                case REDUCE -> REDUCE;
                case GAUSSIAN -> FILTER;
                case EXPAND -> EXPAND;
            }, input, null, output, sampler, bloom, amount, vertical);
        }
    }

    static MultiscalePass acquireMultiscalePass(GpuSampler sampler, UiBloom bloom, boolean vertical) {
        MultiscalePass pass = MULTISCALE_PASS.get();
        pass.sampler = sampler;
        pass.bloom = bloom;
        pass.vertical = vertical;
        return pass;
    }

    static void releaseMultiscalePass(MultiscalePass pass) {
        pass.sampler = null;
        pass.bloom = null;
        pass.vertical = false;
    }

    static TransientTargetDescriptor descriptor(int width, int height, int slot) {
        return UiTransientTargetDescriptors.bloom(width, height, slot);
    }

    /** All live inputs must remain independent of both ping-pong targets. */
    static void validate(GpuTextureView source, GpuTextureView color, @Nullable GpuTextureView emission,
                         GpuTextureView first, GpuTextureView second) {
        if (!UiSceneResources.isLive(source) || source.baseMipLevel() != 0
                || source.texture().getFormat() != GpuFormat.RGBA8_UNORM
                || !RhiColorReplay.compatible(source, color) || color.baseMipLevel() != 0)
            throw new IllegalArgumentException("Bloom requires compatible full-size UI color storage");
        UiSpatialLayers.requireEmissionLayout(source, first);
        UiSpatialLayers.requireEmissionLayout(source, second);
        if (emission != null) UiSpatialLayers.requireEmissionLayout(source, emission);
        if (!RhiColorReplay.canSample(first, second)
                || !RhiColorReplay.canSample(first, color) || !RhiColorReplay.canSample(second, color)
                || emission != null && (!RhiColorReplay.canSample(first, emission)
                                        || !RhiColorReplay.canSample(second, emission)))
            throw new IllegalArgumentException("Bloom scratch aliases live input");
    }

    /** Uses source before shadows, plus existing energy. The original emission is preserved. */
    static GpuTextureView render(GpuTextureView source, GpuTextureView color,
                                 @Nullable GpuTextureView emission, GpuTextureView first, GpuTextureView second,
                                 UiBloom bloom, PixelSupport support) {
        if (!bloom.active() || support.spreadX() != 0f || support.spreadY() != 0f)
            throw new IllegalArgumentException("Active Gaussian bloom required");
        validate(source, color, emission, first, second);
        GpuSampler sampler = PostProcessManager.getSampler();
        if (sampler == null) throw new IllegalStateException("No UI bloom sampler");
        pass(EXTRACT, source, emission, first, sampler, bloom, 0f, false);
        GpuTextureView result = first;
        if (support.radiusX() > 0f) {
            filter(result, second, sampler, bloom, support.radiusX(), false);
            result = second;
        }
        if (support.radiusY() > 0f) {
            var next = result == first ? second : first;
            filter(result, next, sampler, bloom, support.radiusY(), true);
            result = next;
        }
        if (emission != null) {
            var next = result == first ? second : first;
            pass(MERGE, result, emission, next, sampler, bloom, 0f, false);
            result = next;
        }
        return result;
    }

    /** Filters linear RGB without changing alpha or resampling the orthogonal axis. */
    private static void filter(GpuTextureView input, GpuTextureView output, GpuSampler sampler,
                               UiBloom bloom, float radius, boolean vertical) {
        if (radius <= UiCoverageFilter.MAX_DIRECT_SUPPORT) {
            pass(FILTER, input, null, output, sampler, bloom, radius, vertical);
            return;
        }
        MultiscalePass sink = acquireMultiscalePass(sampler, bloom, vertical);
        try {
            UiMultiscaleFilter.render(input, output, radius, vertical, sink);
        } finally {
            releaseMultiscalePass(sink);
        }
    }

    private static void pass(int mode, GpuTextureView input, @Nullable GpuTextureView energy,
                             GpuTextureView output, GpuSampler sampler, UiBloom bloom, float radius, boolean vertical) {
        var state = WRITER.vec4("uBloomParams", mode, vertical ? 1f : 0f, radius, energy == null ? 0f : 1f)
                .vec4("uBloomExtract", bloom.threshold(), bloom.knee(), bloom.intensity(), 0f).upload(64);
        var command = FullscreenDrawCommand.builder("UI bloom")
                .pipeline(UiCompositePipelines.BLOOM).colorAttachment(output)
                .uniform(BLOCK.name(), state).sampler("u_BloomInput", input, sampler)
                .sampler("u_BloomEnergy", energy == null ? input : energy, sampler).build();
        UiPassExecutor.invalidateCapturedWrite(output);
        CombatantRenderSystem.rhi().drawFullscreen(command);
    }
}
