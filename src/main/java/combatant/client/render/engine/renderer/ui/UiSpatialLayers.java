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
    private static final ThreadLocal<MaskReader> MASK_READERS = ThreadLocal.withInitial(MaskReader::new);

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

    static int scratchCount(UiSpatialLayerPlan layers) {
        int inner = 0, outer = 0;
        for (int index = 0; index < layers.size(); index++) {
            UiSpatialEffect effect = layers.effect(index);
            if (effect.kind() != UiSpatialEffect.Kind.SHADOW) continue;
            if (effect.placement() == UiSpatialEffect.Placement.INNER) inner++;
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

    static int emissionScratchCount(UiSpatialLayerPlan layers) {
        int count = 0;
        for (int index = 0; index < layers.size(); index++) {
            if (layers.effect(index).kind() == UiSpatialEffect.Kind.GLOW && ++count == 2) return 2;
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
        UiSpatialLayerPlan plan = new UiSpatialLayerPlan();
        plan.loadResolved(layers);
        return render(source, maskA, maskB, scratch, energy, plan);
    }

    static Result render(GpuTextureView source, GpuTextureView maskA, GpuTextureView maskB,
                         List<GpuTextureView> scratch, List<GpuTextureView> energy,
                         UiSpatialLayerPlan layers) {
        if (scratch.size() != scratchCount(layers) || energy.size() != emissionScratchCount(layers))
            throw new IllegalArgumentException("Wrong spatial scratch count");
        if (layers.isEmpty()) return new Result(source, null);
        // Preflight every physical alias before the first pass, including the shared mask slots.
        boolean hasMasks = false;
        for (int index = 0; index < layers.size(); index++) {
            if (!layers.supportIdentity(index)) {
                hasMasks = true;
                break;
            }
        }
        if (hasMasks) {
            requireIndependentView(maskA, source);
            requireIndependentView(maskB, source);
            requireIndependentView(maskB, maskA);
        }
        for (int index = 0; index < scratch.size(); index++) {
            GpuTextureView current = scratch.get(index);
            requireIndependentView(current, source);
            if (hasMasks) {
                requireIndependentView(current, maskA);
                requireIndependentView(current, maskB);
            }
            for (int previous = 0; previous < index; previous++) {
                requireIndependentView(current, scratch.get(previous));
            }
        }
        for (int index = 0; index < energy.size(); index++) {
            GpuTextureView target = energy.get(index);
            requireEmissionLayout(source, target);
            requireEmissionSample(target, source);
            if (hasMasks) {
                requireEmissionSample(target, maskA);
                requireEmissionSample(target, maskB);
            }
            for (var view : scratch) requireEmissionSample(target, view);
            for (int previous = 0; previous < index; previous++) {
                requireEmissionSample(target, energy.get(previous));
            }
        }
        GpuSampler sampler = PostProcessManager.getSampler();
        if (sampler == null) throw new IllegalStateException("No UI spatial sampler");
        var masks = acquireMaskReader(source, maskA, maskB, sampler);
        try {
            GpuTextureView inner = source;
            for (int index = 0; index < layers.size(); index++) {
                UiSpatialEffect effect = layers.effect(index);
                if (effect.kind() != UiSpatialEffect.Kind.SHADOW
                        || effect.placement() != UiSpatialEffect.Placement.INNER) continue;
                var mask = masks.read(layers, index);
                var output = free(scratch, inner, null);
                pass(inner, mask, output, sampler, INNER_SHADOW, effect, layers.offsetX(index), layers.offsetY(index));
                inner = output;
            }
            GpuTextureView outer = null;
            for (int index = 0; index < layers.size(); index++) {
                UiSpatialEffect effect = layers.effect(index);
                if (effect.kind() != UiSpatialEffect.Kind.SHADOW
                        || effect.placement() != UiSpatialEffect.Placement.OUTER) continue;
                var mask = masks.read(layers, index);
                var output = free(scratch, inner, outer);
                pass(outer == null ? source : outer, mask, output, sampler,
                        outer == null ? FIRST_OUTER : OUTER_SHADOW,
                        effect, layers.offsetX(index), layers.offsetY(index));
                outer = output;
            }
            GpuTextureView color = inner;
            if (outer != null) {
                color = free(scratch, inner, outer);
                pass(outer, inner, color, sampler, MERGE, null, 0f, 0f);
            }
            // Glow is not a color layer. Accumulate from the unmodified source coverage only.
            GpuTextureView emission = null;
            for (int index = 0; index < layers.size(); index++) {
                UiSpatialEffect effect = layers.effect(index);
                if (effect.kind() != UiSpatialEffect.Kind.GLOW) continue;
                var output = free(energy, emission, null);
                emit(source, masks.read(layers, index), emission, output, sampler,
                        effect, layers.offsetX(index), layers.offsetY(index));
                emission = output;
            }
            return new Result(color, emission);
        } finally {
            releaseMaskReader(masks);
        }
    }

    private static void requireIndependentView(GpuTextureView current, GpuTextureView previous) {
        if (!RhiColorReplay.compatible(current, previous) || !RhiColorReplay.canSample(current, previous))
            throw new IllegalArgumentException("Spatial scratch aliases or differs from source storage");
    }

    private static void requireEmissionSample(GpuTextureView emission, GpuTextureView sample) {
        if (!RhiColorReplay.canSample(emission, sample))
            throw new IllegalArgumentException("Emission scratch aliases live spatial storage");
    }

    private static void emit(GpuTextureView source, GpuTextureView mask, @Nullable GpuTextureView previous,
                             GpuTextureView output, GpuSampler sampler, UiSpatialEffect effect,
                             float offsetX, float offsetY) {
        int argb = effect.argb();
        var state = EMISSION.vec4("uEmissionParams",
                        effect.placement() == UiSpatialEffect.Placement.INNER ? 1f : 0f,
                        offsetX, offsetY, effect.intensity())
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

    static MaskReader acquireMaskReader(GpuTextureView source, GpuTextureView first,
                                        GpuTextureView second, GpuSampler sampler) {
        MaskReader reader = MASK_READERS.get();
        reader.source = source;
        reader.first = first;
        reader.second = second;
        reader.sampler = sampler;
        reader.reset();
        return reader;
    }

    static void releaseMaskReader(MaskReader reader) {
        if (reader == null) return;
        reader.source = null;
        reader.first = null;
        reader.second = null;
        reader.sampler = null;
        reader.reset();
    }

    /** Reuses the last filtered coverage for adjacent paints with identical physical support.
     * Layer writes never touch mask scratch, and no user code runs during the sequence.
     */
    static final class MaskReader {
        GpuTextureView source, first, second, result;
        GpuSampler sampler;
        float previousRadiusX, previousRadiusY, previousSpreadX, previousSpreadY;
        boolean hasPrevious;

        private MaskReader() {}

        void reset() {
            result = null;
            hasPrevious = false;
            previousRadiusX = 0f;
            previousRadiusY = 0f;
            previousSpreadX = 0f;
            previousSpreadY = 0f;
        }

        boolean retainsReferences() {
            return source != null || first != null || second != null || sampler != null || result != null;
        }

        GpuTextureView read(UiSpatialLayerPlan layers, int index) {
            if (layers.supportIdentity(index)) return source;
            float radiusX = layers.radiusX(index), radiusY = layers.radiusY(index);
            float spreadX = layers.spreadX(index), spreadY = layers.spreadY(index);
            if (!hasPrevious
                    || Float.compare(radiusX, previousRadiusX) != 0
                    || Float.compare(radiusY, previousRadiusY) != 0
                    || Float.compare(spreadX, previousSpreadX) != 0
                    || Float.compare(spreadY, previousSpreadY) != 0) {
                result = UiCoverageMask.filter(source, first, second,
                        radiusX, radiusY, spreadX, spreadY, sampler);
                previousRadiusX = radiusX;
                previousRadiusY = radiusY;
                previousSpreadX = spreadX;
                previousSpreadY = spreadY;
                hasPrevious = true;
            }
            return result;
        }
    }

    private static GpuTextureView free(List<GpuTextureView> scratch, GpuTextureView a, GpuTextureView b) {
        for (var view : scratch) if (view != a && view != b) return view;
        throw new IllegalStateException("No free spatial layer slot");
    }

    private static void pass(GpuTextureView current, GpuTextureView mask, GpuTextureView output,
                             GpuSampler sampler, int mode, @Nullable UiSpatialEffect effect,
                             float offsetX, float offsetY) {
        int argb = effect == null ? 0 : effect.argb();
        var uniform = WRITER.vec4("uSpatialParams", mode, effect == null ? 0f : offsetX,
                        effect == null ? 0f : offsetY, effect == null ? 0f : effect.intensity())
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
