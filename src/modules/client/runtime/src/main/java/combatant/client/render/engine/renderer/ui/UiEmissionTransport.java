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
import combatant.client.render.engine.pipeline.ui.UiCompositePipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.ui.effect.UiCompositeSpec.AlphaEncoding;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import org.jetbrains.annotations.Nullable;

/** Ordered transport of independent, coverage-weighted linear RGB; alpha stays zero. */
final class UiEmissionTransport {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIComposite");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    private static final int OVER = 0, ADD = 1, COPY = 2;

    private UiEmissionTransport() {}

    static TransientTargetDescriptor descriptor(int width, int height, boolean merge) {
        return new TransientTargetDescriptor(merge ? "ui-emission-merge" : "ui-emission-transport",
                width, height, false, GpuFormat.RGBA16_FLOAT, 1,
                TransientTargetDescriptor.Lifetime.FRAME, "UiEmissionTransport");
    }

    /** Validate all readers before issuing either pass. No callback between scratch and copy. */
    static void validate(GpuTextureView coverage, @Nullable GpuTextureView incoming,
                         GpuTextureView previous, GpuTextureView scratch) {
        UiSpatialLayers.requireEmissionLayout(coverage, previous);
        UiSpatialLayers.requireEmissionLayout(coverage, scratch);
        if (!RhiColorReplay.canSample(scratch, previous))
            throw new IllegalArgumentException("Emission scratch aliases destination energy");
        if (incoming != null) {
            UiSpatialLayers.requireEmissionLayout(coverage, incoming);
            if (!RhiColorReplay.canSample(previous, incoming) || !RhiColorReplay.canSample(scratch, incoming))
                throw new IllegalArgumentException("Emission input aliases destination or scratch");
        }
    }

    static void validateClip(GpuTextureView coverage, GpuTextureView destination, GpuTextureView scratch,
                             @Nullable GpuTextureView clipMask) {
        if (clipMask != null && (!RhiColorReplay.compatible(coverage, clipMask)
                || !RhiColorReplay.canSample(scratch, clipMask)
                || !RhiColorReplay.canSample(destination, clipMask)))
            throw new IllegalArgumentException("Invalid emission clip mask");
    }

    /** Eout = p * Es + (1 - p * As) * Ed, where p is group opacity times final clip coverage. */
    static void over(GpuTextureView coverage, AlphaEncoding encoding, @Nullable GpuTextureView incoming,
                     GpuTextureView destination, GpuTextureView scratch, float opacity,
                     @Nullable GpuTextureView clipMask) {
        validate(coverage, incoming, destination, scratch);
        validateClip(coverage, destination, scratch, clipMask);
        pass(OVER, coverage, incoming, destination, scratch, encoding, opacity, clipMask);
        pass(COPY, coverage, null, scratch, destination, encoding, 1f, null);
    }

    /** Adds local effects to transported descendant energy before parent bloom and opacity. */
    static GpuTextureView merge(GpuTextureView coverage, GpuTextureView inherited,
                                GpuTextureView local, GpuTextureView scratch) {
        validate(coverage, local, inherited, scratch);
        pass(ADD, coverage, local, inherited, scratch, AlphaEncoding.PREMULTIPLIED, 1f, null);
        return scratch;
    }

    private static void pass(int mode, GpuTextureView coverage, @Nullable GpuTextureView incoming,
                             GpuTextureView previous, GpuTextureView output, AlphaEncoding encoding, float opacity,
                             @Nullable GpuTextureView clipMask) {
        var sampler = PostProcessManager.getSampler();
        if (sampler == null) throw new IllegalStateException("No UI emission transport sampler");
        var state = WRITER.vec4("uCompositeParams", mode, 0f, opacity,
                AlphaEncoding.pack(encoding, AlphaEncoding.PREMULTIPLIED) | (incoming == null ? 0 : 16)
                        | (clipMask == null ? 0 : UiSpatialClip.MASK_PRESENT)).upload(64);
        var command = FullscreenDrawCommand.builder("UI emission transport")
                .pipeline(UiCompositePipelines.EMISSION_TRANSPORT).colorAttachment(output)
                .uniform(BLOCK.name(), state).sampler("u_TransportCoverage", coverage, sampler)
                .sampler("u_TransportIncoming", incoming == null ? coverage : incoming, sampler)
                .sampler("u_TransportPrevious", previous, sampler)
                .sampler("u_TransportClip", clipMask == null ? coverage : clipMask, sampler).build();
        UiPassExecutor.invalidateCapturedWrite(output);
        CombatantRenderSystem.rhi().drawFullscreen(command);
    }
}
