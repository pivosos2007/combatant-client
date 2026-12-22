/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.msaa;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.rhi.msaa.MsaaTarget;
import lombok.Getter;

/**
 * Multisampled color target with an optional matching D32_FLOAT depth attachment.
 * <p>Creation and buffer recreation require the render thread and the active RHI's
 * MSAA backend. The returned sample count need not equal the request; every allocated
 * attachment must report the same count greater than one. The target
 * exposes that actual count after successful allocation and does not resolve its
 * attachments into a single-sample image.
 *
 * <p>Destroy or resize only under the owning resource lifecycle. When acquired from
 * a framebuffer pool, the target and its attachment views are borrowed.
 */
@Getter
public final class MsaaFramebuffer extends RenderTarget implements MsaaTarget {
    /** Requested count during initial creation; actual color sample count after successful allocation. */
    private int samples;

    /**
     * Creates a multisampled RGBA8_UNORM target using the supplied depth requirement.
     *
     * @param name allocation label
     * @param width width in pixels
     * @param height height in pixels
     * @param useDepthAttachment whether to allocate matching D32_FLOAT depth
     * @param samples requested sample count; actual allocation must be multisampled
     * @throws IllegalStateException if the MSAA device is unavailable or attachment counts are inconsistent
     */
    public MsaaFramebuffer(String name, int width, int height, boolean useDepthAttachment, int samples) {
        this(name, width, height, useDepthAttachment, samples, GpuFormat.RGBA8_UNORM);
    }

    /**
     * Constructs and allocates a multisampled target using the active backend.
     *
     * @param name allocation label
     * @param width width in pixels
     * @param height height in pixels
     * @param useDepthAttachment whether to allocate matching D32_FLOAT depth
     * @param samples requested sample count; actual allocation must be multisampled
     * @param format requested color attachment format, subject to backend support
     * @throws IllegalStateException if the MSAA device is unavailable or attachment counts are inconsistent
     */
    public MsaaFramebuffer(String name, int width, int height, boolean useDepthAttachment, int samples, GpuFormat format) {
        super(name, format, useDepthAttachment ? GpuFormat.D32_FLOAT : null);
        this.samples = samples;
        RenderSystem.assertOnRenderThread();
        this.resize(width, height);
    }

    /** Reads the MSAA extension's reported sample count, treating an unextended texture as single-sample. */
    private static int textureSamples(GpuTexture texture) {
        return texture instanceof IMsaaTexture msaa ? msaa.combatant$getSamples() : 1;
    }

    /**
     * Allocates multisampled attachment textures and their views with copy, sampling and
     * render-attachment usage. The caller must use the owning resize/lifetime path rather
     * than replacing still-owned buffers directly. The current sample-count field is
     * used for both requests and is updated only after both attachment counts agree.
     *
     * <p>A partial allocation failure attempts to destroy the buffers created by this
     * target. If that cleanup itself throws, it can replace the original failure.
     *
     * @param width width in pixels
     * @param height height in pixels
     * @throws IllegalStateException if the MSAA device is unavailable or actual counts
     *         differ or are not greater than one
     */
    @Override
    public void createBuffers(int width, int height) {
        RenderSystem.assertOnRenderThread();
        if (!CombatantRenderSystem.rhi().msaa().supported()) {
            throw new IllegalStateException("MSAA device not available");
        }

        this.width = width;
        this.height = height;

        int usage = GpuTexture.USAGE_COPY_DST
                | GpuTexture.USAGE_COPY_SRC
                | GpuTexture.USAGE_TEXTURE_BINDING
                | GpuTexture.USAGE_RENDER_ATTACHMENT;

        try {
            if (this.depthFormat != null) {
                this.depthTexture = CombatantRenderSystem.rhi().msaa().createTexture(
                        this.label + " / Depth",
                        usage,
                        GpuFormat.D32_FLOAT,
                        width,
                        height,
                        samples
                );
                this.depthTextureView = RenderSystem.getDevice().createTextureView(this.depthTexture);
            }

            this.colorTexture = CombatantRenderSystem.rhi().msaa().createTexture(
                    this.label + " / Color",
                    usage,
                    this.colorFormat,
                    width,
                    height,
                    samples
            );
            this.colorTextureView = RenderSystem.getDevice().createTextureView(this.colorTexture);

            int colorSamples = textureSamples(this.colorTexture);
            int depthSamples = this.depthTexture != null ? textureSamples(this.depthTexture) : colorSamples;
            if (colorSamples <= 1 || depthSamples <= 1 || colorSamples != depthSamples) {
                throw new IllegalStateException("Incomplete MSAA target sample layout: color="
                        + colorSamples + ", depth=" + depthSamples + ", requested=" + samples);
            }
            this.samples = colorSamples;
        } catch (RuntimeException | Error t) {
            this.destroyBuffers();
            throw t;
        }
    }
}
