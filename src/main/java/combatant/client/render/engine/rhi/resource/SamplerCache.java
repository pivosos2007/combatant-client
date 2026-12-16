/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.util.logging.DebugLog;

import java.util.Objects;

public final class SamplerCache {
    /** COMPLETE guarantees initialized contents of every mip accessible in the sampled view. */
    public enum MipChain { BASE_LEVEL_ONLY, COMPLETE }

    /** The extended state is authoritative: RenderPearl's metadata cannot express mirror or mip mode. */
    public record OwnedSampler(GpuSampler sampler, RhiSamplerFallback.Resolution resolution) implements AutoCloseable {
        public OwnedSampler {
            Objects.requireNonNull(sampler, "sampler");
            Objects.requireNonNull(resolution, "resolution");
        }
        public RhiSamplerSpec spec() { return resolution.effective(); }
        @Override public void close() { sampler.close(); }
    }

    /** Borrowed vanilla-cache handle; the borrower must not close it. */
    public GpuSampler get(AddressMode u, AddressMode v, FilterMode min, FilterMode mag, boolean mipmap) {
        return RenderSystem.getSamplerCache().getSampler(u, v, min, mag, mipmap);
    }

    /** Create on retained-resource setup. Retire the owned result only after its last recording.
     * Comparison samplers require a matching depth-reference shader binding (e.g. sampler2DShadow).
     * Custom border samplers are format-specific: do not bind them to a different format or view class.
     */
    public OwnedSampler createOwned(RhiSamplerSpec requested, GpuTextureView view, MipChain chain,
                                   RhiSamplerFallback.Policy policy) {
        RenderSystem.assertOnRenderThread();
        GpuTexture texture = validateSampledView(view);
        var device = RenderSystem.getDevice();
        var capabilities = RhiSamplerCapabilities.query(device, view);
        var resolution = RhiSamplerFallback.resolve(requested, chain, view.mipLevels(), capabilities, policy);
        for (var reason : resolution.reasons()) {
            DebugLog.warnOnce("rhi.sampler.fallback." + device.getDeviceInfo().backendName() + "." + reason,
                    "[RHI] Negotiated native sampler fallback: %s; requested=%s; effective=%s",
                    reason, requested, resolution.effective());
        }
        return new OwnedSampler(RhiNativeSampler.create(device, resolution.effective(), texture.getFormat()), resolution);
    }

    /** Query on resource preparation, not during individual draw calls. */
    public RhiSamplerCapabilities capabilities(GpuTextureView view) {
        RenderSystem.assertOnRenderThread();
        validateSampledView(view);
        return RhiSamplerCapabilities.query(RenderSystem.getDevice(), view);
    }

    private static GpuTexture validateSampledView(GpuTextureView view) {
        Objects.requireNonNull(view, "view");
        GpuTexture texture = view.texture();
        if (view.isClosed() || texture.isClosed()) throw new IllegalArgumentException("Closed sampled view");
        if ((texture.usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0)
            throw new IllegalArgumentException("Texture lacks sampled usage");
        if (texture instanceof IMsaaTexture msaa && msaa.combatant$getSamples() != 1)
            throw new IllegalArgumentException("Multisampled texture requires a multisample fetch, not a sampler filter");
        requireMipRange(view.baseMipLevel(), view.mipLevels(), texture.getMipLevels());
        return texture;
    }

    public GpuTextureView createTextureView(GpuTexture texture) {
        return RenderSystem.getDevice().createTextureView(texture);
    }

    /** Caller-owned view of an explicit mip subresource range. */
    public GpuTextureView createTextureView(GpuTexture texture, int baseMipLevel, int mipLevels) {
        Objects.requireNonNull(texture, "texture");
        RenderSystem.assertOnRenderThread();
        if (texture.isClosed()) throw new IllegalArgumentException("Closed texture");
        requireMipRange(baseMipLevel, mipLevels, texture.getMipLevels());
        return RenderSystem.getDevice().createTextureView(texture, baseMipLevel, mipLevels);
    }

    static void requireMipRange(int base, int count, int available) {
        if (base < 0 || count < 1 || available < 1 || base >= available || count > available - base)
            throw new IllegalArgumentException("Invalid sampled mip view range");
    }
}
