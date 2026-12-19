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

/**
 * Render-path facade for borrowed vanilla samplers, owned extended samplers and texture views.
 * Despite the name, {@link #createOwned} creates a new native sampler per call rather than
 * caching by descriptor. Prepare retained resources outside individual draws. The caller
 * must supply resources from the active device and arrange GPU lifetime/retirement;
 * this facade does not retain sampled images or synchronize GPU work.
 */
public final class SamplerCache {
    /**
     * Caller-supplied initialization classification. COMPLETE asserts that every mip accessible
     * in the view is initialized; it does not require the full underlying texture pyramid.
     * BASE_LEVEL_ONLY admits base-level contents only. No classification performs an upload or
     * verifies the assertion against GPU memory.
     */
    public enum MipChain { BASE_LEVEL_ONLY, COMPLETE }

    /**
     * Owns one native sampler. The negotiated extended state is authoritative because base
     * RenderPearl metadata cannot express all modes. The sampled view remains externally owned.
     * The caller must keep both resources live through GPU use and retire the sampler on its
     * owning device; this wrapper neither waits for fences nor deduplicates close calls.
     * @param sampler native sampler owned by this wrapper
     * @param resolution original/effective state and degradation reasons
     */
    public record OwnedSampler(GpuSampler sampler, RhiSamplerFallback.Resolution resolution) implements AutoCloseable {
        /**
         * Requires non-null ownership and negotiation metadata; performs no native validation.
         */
        public OwnedSampler {
            Objects.requireNonNull(sampler, "sampler");
            Objects.requireNonNull(resolution, "resolution");
        }
        /**
         * Returns the negotiated effective state rather than the original request.
         */
        public RhiSamplerSpec spec() { return resolution.effective(); }
        /**
         * Delegates native close; the caller must establish the correct retirement boundary.
         */
        @Override public void close() { sampler.close(); }
    }

    /**
     * Obtains a borrowed sampler from the active vanilla cache; the borrower must not close it.
     * The vanilla cache, not this facade, controls reuse and invalidation.
     * @param u U-axis vanilla address mode
     * @param v V-axis vanilla address mode
     * @param min minification filter
     * @param mag magnification filter
     * @param mipmap whether mip sampling is requested
     * @return cache-owned sampler
     */
    public GpuSampler get(AddressMode u, AddressMode v, FilterMode min, FilterMode mag, boolean mipmap) {
        return RenderSystem.getSamplerCache().getSampler(u, v, min, mag, mipmap);
    }

    /**
     * Validates the sampled view, queries the active device, negotiates allowed losses and creates
     * an independently owned native sampler. Call during retained-resource preparation on the
     * render thread; do not allocate per draw. Comparison requires a compatible depth-reference
     * shader binding. Custom border samplers must not be used with a different format/view class.
     * The view and initialization classification are supplied by the caller; this method does not
     * pin the image, prove its device affinity, or inspect mip contents. Retire the returned owner
     * behind its last GPU use. Native allocation failures are propagated rather than retried with
     * an invented fallback.
     *
     * @param requested desired sampler descriptor
     * @param view live single-sample sampled view belonging to the current device
     * @param chain caller assertion about initialized view levels
     * @param policy permitted negotiation losses
     * @return independently owned native sampler and resolution
     * @throws IllegalArgumentException if the view or logical negotiation is rejected
     * @throws NullPointerException if a required reference is null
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

    /**
     * Queries sampled-view capabilities on the render thread during resource preparation.
     * The result is a snapshot, not a sampler allocation or reservation of custom-border capacity.
     * @param view live sampled view on the active device
     * @return device/view capability snapshot
     * @throws IllegalArgumentException if the view fails logical admission
     */
    public RhiSamplerCapabilities capabilities(GpuTextureView view) {
        RenderSystem.assertOnRenderThread();
        validateSampledView(view);
        return RhiSamplerCapabilities.query(RenderSystem.getDevice(), view);
    }

    /**
     * Checks logical view/texture liveness, sampled usage, single-sample status and mip range.
     * Does not prove native device affinity or initialization.
     * @param view non-null sampled view
     * @return underlying borrowed texture
     * @throws IllegalArgumentException if a checked constraint fails
     */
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

    /**
     * Creates a caller-owned view using the active device's default view range. The texture
     * remains independently owned. This overload delegates validation to the device.
     * @param texture texture belonging to the active device
     * @return owned view
     */
    public GpuTextureView createTextureView(GpuTexture texture) {
        return RenderSystem.getDevice().createTextureView(texture);
    }

    /**
     * Creates a caller-owned view of an explicit mip subresource range on the render thread.
     * The texture remains externally owned and must outlive the view and GPU use.
     * @param texture live texture belonging to the current device
     * @param baseMipLevel zero-based mip in the underlying texture
     * @param mipLevels positive number of consecutive levels
     * @return owned view; caller arranges retirement
     * @throws IllegalArgumentException if texture is closed or the logical range is invalid
     */
    public GpuTextureView createTextureView(GpuTexture texture, int baseMipLevel, int mipLevels) {
        Objects.requireNonNull(texture, "texture");
        RenderSystem.assertOnRenderThread();
        if (texture.isClosed()) throw new IllegalArgumentException("Closed texture");
        requireMipRange(baseMipLevel, mipLevels, texture.getMipLevels());
        return RenderSystem.getDevice().createTextureView(texture, baseMipLevel, mipLevels);
    }

    /**
     * Validates a nonempty mip range using subtraction to avoid overflow.
     * @param base first underlying mip index
     * @param count number of selected levels
     * @param available total underlying mip count
     * @throws IllegalArgumentException if the selected range is invalid
     */
    static void requireMipRange(int base, int count, int available) {
        if (base < 0 || count < 1 || available < 1 || base >= available || count > available - base)
            throw new IllegalArgumentException("Invalid sampled mip view range");
    }
}
