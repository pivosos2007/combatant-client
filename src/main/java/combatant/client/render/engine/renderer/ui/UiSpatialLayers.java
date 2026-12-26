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
import combatant.client.render.engine.ui.effect.UiCoverageFilter.PixelSupport;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import org.jetbrains.annotations.Nullable;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

import java.util.List;

/** Sequential mask readers, premultiplied shadow composition and separate linear light accumulation.
 * All scratch is borrowed from the frame pool. No producer callbacks or nested scopes run between
 * acquisition and consumption. The result is valid only until the next scratch user.
 */
final class UiSpatialLayers {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UISpatialLayer");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    private static final int INNER_SHADOW = 0, OUTER_SHADOW = 1, MERGE = 2, FIRST_OUTER = 3;
    private static final ShaderUniformBindings.Block EMISSION_BLOCK = ShaderUniformBindings.block("UIEmission");
    private static final ShaderUniformBindings.Writer EMISSION = EMISSION_BLOCK.writer();

    /** Color is premultiplied RGBA8; emission is independent linear RGB16F with alpha zero. */
    record Result(GpuTextureView color, @Nullable GpuTextureView emission) {}

    private UiSpatialLayers() {}

    static TransientTargetDescriptor descriptor(int width, int height, int slot) {
        if (slot < 0 || slot > 2) throw new IllegalArgumentException("Invalid spatial scratch slot");
        return UiTransientTargetDescriptors.spatialLayer(width, height, slot);
    }

    /** Two independent stacks: outer layers back-to-front, inner layers in author order.
     * Keep the completed inner result live while ping-ponging the outer stack, then merge once.
     */
    static int scratchCount(List<UiSpatialEffect.Resolved> layers) {
        int inner = 0, outer = 0;
        for (var layer : layers) {
            if (layer.effect().kind() != UiSpatialEffect.Kind.SHADOW) continue;
            if (layer.effect().placement() == UiSpatialEffect.Placement.INNER) inner++;
            else outer++;
        }
        return outer == 0 ? Math.min(inner, 2) : inner == 0 ? 2 : 3;
    }

    static int emissionScratchCount(List<UiSpatialEffect.Resolved> layers) {
        int count = 0;
        for (var layer : layers) {
            if (layer.effect().kind() == UiSpatialEffect.Kind.GLOW && ++count == 2) return 2;
        }
        return count;
    }

    static TransientTargetDescriptor emissionDescriptor(int width, int height, int slot) {
        if (slot < 0 || slot > 1) throw new IllegalArgumentException("Invalid emission scratch slot");
        return UiTransientTargetDescriptors.spatialEmission(width, height, slot);
    }

    static void requireEmissionLayout(GpuTextureView source, GpuTextureView emission) {
        if (!UiSceneResources.isLive(emission) || emission.baseMipLevel() != 0
                || emission.texture().getFormat() != GpuFormat.RGBA16_FLOAT
                || emission.getWidth(0) != source.getWidth(0) || emission.getHeight(0) != source.getHeight(0)
                || !RhiColorReplay.canSample(source, emission))
            throw new IllegalArgumentException("Light requires independent full-size single-sample RGBA16F storage");
    }

    static Result render(GpuTextureView source, GpuTextureView maskA, GpuTextureView maskB,
                         List<GpuTextureView> scratch, List<GpuTextureView> energy,
                         List<UiSpatialEffect.Resolved> layers) {
        if (scratch.size() != scratchCount(layers) || energy.size() != emissionScratchCount(layers))
            throw new IllegalArgumentException("Wrong spatial scratch count");
        if (layers.isEmpty()) return new Result(source, null);
        // Preflight every physical alias before the first pass, including the shared mask slots.
        boolean hasMasks = false;
        for (int index = 0; index < layers.size(); index++) {
            if (!layers.get(index).support().identity()) {
                hasMasks = true;
                break;
            }
        }
        GpuTextureView[] views = new GpuTextureView[1 + (hasMasks ? 2 : 0) + scratch.size() + energy.size()];
        int viewCount = 0;
        views[viewCount++] = source;
        if (hasMasks) {
            views[viewCount++] = maskA;
            views[viewCount++] = maskB;
        }
        for (int index = 0; index < scratch.size(); index++) views[viewCount++] = scratch.get(index);
        for (int index = 0; index < viewCount; index++) {
            for (int previous = 0; previous < index; previous++) {
                if (!RhiColorReplay.compatible(views[index], views[previous])
                        || !RhiColorReplay.canSample(views[index], views[previous]))
                    throw new IllegalArgumentException("Spatial scratch aliases or differs from source storage");
            }
        }
        for (int index = 0; index < energy.size(); index++) {
            var target = energy.get(index);
            requireEmissionLayout(source, target);
            for (int view = 0; view < viewCount; view++) {
                if (!RhiColorReplay.canSample(target, views[view]))
                    throw new IllegalArgumentException("Emission scratch aliases live spatial storage");
            }
            views[viewCount++] = target;
        }
        GpuSampler sampler = PostProcessManager.getSampler();
        if (sampler == null) throw new IllegalStateException("No UI spatial sampler");
        var masks = new MaskReader(source, maskA, maskB, sampler);
        GpuTextureView inner = source;
        for (var layer : layers) {
            if (layer.effect().kind() != UiSpatialEffect.Kind.SHADOW
                    || layer.effect().placement() != UiSpatialEffect.Placement.INNER) continue;
            var mask = masks.read(layer.support());
            var output = free(scratch, inner, null);
            pass(inner, mask, output, sampler, INNER_SHADOW, layer);
            inner = output;
        }
        GpuTextureView outer = null;
        for (var layer : layers) {
            if (layer.effect().kind() != UiSpatialEffect.Kind.SHADOW
                    || layer.effect().placement() != UiSpatialEffect.Placement.OUTER) continue;
            var mask = masks.read(layer.support());
            var output = free(scratch, inner, outer);
            pass(outer == null ? source : outer, mask, output, sampler,
                    outer == null ? FIRST_OUTER : OUTER_SHADOW, layer);
            outer = output;
        }
        GpuTextureView color = inner;
        if (outer != null) {
            color = free(scratch, inner, outer);
            pass(outer, inner, color, sampler, MERGE, null);
        }
        // Glow is not a color layer. Accumulate from the unmodified source coverage only.
        GpuTextureView emission = null;
        for (var layer : layers) {
            if (layer.effect().kind() != UiSpatialEffect.Kind.GLOW) continue;
            var output = free(energy, emission, null);
            emit(source, masks.read(layer.support()), emission, output, sampler, layer);
            emission = output;
        }
        return new Result(color, emission);
    }

    private static void emit(GpuTextureView source, GpuTextureView mask, @Nullable GpuTextureView previous,
                             GpuTextureView output, GpuSampler sampler, UiSpatialEffect.Resolved layer) {
        int argb = layer.effect().argb();
        var state = EMISSION.vec4("uEmissionParams",
                        layer.effect().placement() == UiSpatialEffect.Placement.INNER ? 1f : 0f,
                        layer.offsetX(), layer.offsetY(), layer.effect().intensity())
                .vec4("uEmissionTint", ((argb >>> 16) & 255) / 255f, ((argb >>> 8) & 255) / 255f,
                        (argb & 255) / 255f, ((argb >>> 24) & 255) / 255f)
                .vec4("uEmissionState", previous == null ? 0f : 1f, 0f, 0f, 0f).upload(64);
        var command = FullscreenDrawCommand.builder("UI independent light emission")
                .pipeline(UiCompositePipelines.LIGHT_EMISSION).colorAttachment(output)
                .uniform(EMISSION_BLOCK.name(), state).sampler("u_EmissionSource", source, sampler)
                .sampler("u_EmissionMask", mask, sampler)
                .sampler("u_EmissionPrevious", previous == null ? source : previous, sampler).build();
        UiPassExecutor.invalidateCapturedWrite(output);
        CombatantRenderSystem.rhi().drawFullscreen(command);
    }

    /** Reuses the last filtered coverage for adjacent paints with identical physical support.
     * Layer writes never touch mask scratch, and no user code runs during the sequence.
     */
    private static final class MaskReader {
        private final GpuTextureView source, first, second;
        private final GpuSampler sampler;
        private PixelSupport previous;
        private GpuTextureView result;

        private MaskReader(GpuTextureView source, GpuTextureView first, GpuTextureView second, GpuSampler sampler) {
            this.source = source;
            this.first = first;
            this.second = second;
            this.sampler = sampler;
        }

        private GpuTextureView read(PixelSupport support) {
            if (support.identity()) return source;
            if (!support.equals(previous)) {
                result = UiCoverageMask.filter(source, first, second, support, sampler);
                previous = support;
            }
            return result;
        }
    }

    private static GpuTextureView free(List<GpuTextureView> scratch, GpuTextureView a, GpuTextureView b) {
        for (var view : scratch) if (view != a && view != b) return view;
        throw new IllegalStateException("No free spatial layer slot");
    }

    private static void pass(GpuTextureView current, GpuTextureView mask, GpuTextureView output,
                             GpuSampler sampler, int mode, UiSpatialEffect.Resolved layer) {
        int argb = layer == null ? 0 : layer.effect().argb();
        var uniform = WRITER.vec4("uSpatialParams", mode, layer == null ? 0f : layer.offsetX(),
                        layer == null ? 0f : layer.offsetY(), layer == null ? 0f : layer.effect().intensity())
                .vec4("uSpatialTint", ((argb >>> 16) & 255) / 255f, ((argb >>> 8) & 255) / 255f,
                        (argb & 255) / 255f, ((argb >>> 24) & 255) / 255f).upload(64);
        var command = FullscreenDrawCommand.builder("UI spatial layer")
                .pipeline(UiCompositePipelines.SPATIAL_LAYER).colorAttachment(output)
                .uniform(BLOCK.name(), uniform).sampler("u_SpatialCurrent", current, sampler)
                .sampler("u_SpatialMask", mask, sampler).build();
        UiPassExecutor.invalidateCapturedWrite(output);
        CombatantRenderSystem.rhi().drawFullscreen(command);
    }
}
