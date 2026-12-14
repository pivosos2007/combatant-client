/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.FrameLifecycle;
import combatant.client.util.logging.DebugLog;

import java.util.Objects;

/** Independent immutable sampled residency, retired only after its owner and all pins release it. */
public final class RhiResidentTexture implements AutoCloseable {
    /** The source owner prevents mutation or destruction until this independent pin closes. */
    public interface SourceBorrow extends AutoCloseable {
        RenderResourceManager resources();
        GpuTextureView view();
        boolean isCurrent();
        @Override void close();
    }

    private final SharedImage image;
    private final SamplerCache.OwnedSampler sampler;
    private int borrows;
    private boolean retired;

    private RhiResidentTexture(SharedImage image, SamplerCache.OwnedSampler sampler) {
        this.image = image;
        this.sampler = sampler;
    }

    /** One reference per sampler owner; release occurs after that owner's last submission fence. */
    static final class SharedImage {
        final RenderResourceManager resources;
        final GpuTexture texture;
        final GpuTextureView view;
        final SamplerCache.MipChain chain;
        private int references = 1;

        SharedImage(RenderResourceManager resources, GpuTexture texture, GpuTextureView view,
                    SamplerCache.MipChain chain) {
            this.resources = resources;
            this.texture = texture;
            this.view = view;
            this.chain = chain;
        }

        void retain() {
            if (references == 0) throw new IllegalStateException("Retired resident image");
            references = Math.incrementExact(references);
        }

        void release() {
            if (references == 0) throw new IllegalStateException("Resident image already released");
            if (--references == 0) destroy(texture, view, null);
        }
    }

    /**
     * Copies an already prepared region pyramid into standalone storage, outside an open render
     * pass. The source pin is consumed on every exit. The caller guarantees that each supplied
     * source level (relative to the borrowed view) contains only this region's initialized mip
     * data; copying cannot remove bleed already baked into an atlas mip. All supplied levels are retained independently of the
     * initial sampler; use {@link RhiTextureCopyPlan#baseOnly} when only level zero should be stored. Publish once per
     * source revision, not per draw.
     */
    public static RhiResidentTexture copy(String label, SourceBorrow source, RhiTextureCopyPlan plan,
                                          RhiSamplerSpec spec, RhiSamplerFallback.Policy policy) {
        return copy(label, source, plan, spec, policy, false);
    }

    /**
     * Copies only the borrowed view's first level, then generates a complete standalone pyramid
     * with native filtering, even if the initial sampler disables mipmapping.
     * Hardware generation filters channels as stored: it does not perform custom sRGB,
     * alpha-premultiplied or normal-map reduction. Use prepared levels for those semantics.
     * A permitted UNINITIALIZED_MIPS fallback allocates only level zero; no empty levels are exposed.
     * The source pin is consumed on every exit, as in copy().
     */
    public static RhiResidentTexture copyGenerated(String label, SourceBorrow source, RhiTextureCopyPlan plan,
                                                   RhiSamplerSpec spec, RhiSamplerFallback.Policy policy) {
        return copy(label, source, plan, spec, policy, true);
    }

    private static RhiResidentTexture copy(String label, SourceBorrow source, RhiTextureCopyPlan plan,
                                           RhiSamplerSpec spec, RhiSamplerFallback.Policy policy,
                                           boolean generateMipmaps) {
        Objects.requireNonNull(source, "source");
        boolean transferred = false;
        boolean copyStarted = false;
        GpuTexture texture = null;
        GpuTextureView view = null;
        SamplerCache.OwnedSampler sampler = null;
        RenderResourceManager resources = null;
        Throwable failure = null;
        try {
            RenderSystem.assertOnRenderThread();
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(plan, "plan");
            Objects.requireNonNull(spec, "spec");
            Objects.requireNonNull(policy, "policy");
            if (generateMipmaps && plan.mipLevels() != 1)
                throw new IllegalArgumentException("Generated mip residency accepts exactly one source region");
            resources = source.resources();
            if (CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING
                    || resources == null || resources != CombatantRenderSystem.resources() || !source.isCurrent())
                throw new IllegalStateException("Texture copy requires a current source and active frame owner");
            long frameId = resources.frameId();
            GpuTextureView srcView = source.view();
            if (srcView == null || srcView.isClosed()) throw new IllegalArgumentException("Closed source view");
            GpuTexture src = srcView.texture();
            if (src.isClosed() || src.getDepthOrLayers() != 1 || !RhiNativeMipmaps.residentFormat(src.getFormat())
                    || (src.usage() & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) != 0
                    || (src.usage() & GpuTexture.USAGE_COPY_SRC) == 0
                    || (src instanceof IMsaaTexture msaa && msaa.combatant$getSamples() != 1)
                    || !RhiNativeTextureCopy.validRange(srcView.baseMipLevel(), srcView.mipLevels(),
                            src.getMipLevels(), plan.mipLevels()))
                throw new IllegalArgumentException("Unsupported texture copy source or mip range");
            for (int mip = 0; mip < plan.mipLevels(); mip++) {
                if (!plan.levels().get(mip).fits(srcView.getWidth(mip), srcView.getHeight(mip)))
                    throw new IllegalArgumentException("Source region outside mip " + mip);
            }
            var device = RenderSystem.getDevice();
            var limits = device.getDeviceInfo().limits();
            int maximum = limits.maxTextureSizeForFormat(src.getFormat());
            if (plan.width() > maximum || plan.height() > maximum)
                throw new IllegalArgumentException("Region exceeds device texture extent");
            var mipPlan = RhiNativeMipmaps.prepare(device, src.getFormat(), plan.width(), plan.height(),
                    plan.mipLevels(), generateMipmaps, policy);
            if (mipPlan.chain() == SamplerCache.MipChain.BASE_LEVEL_ONLY)
                DebugLog.warnOnce("rhi.resident.mipmap." + device.getDeviceInfo().backendName() + "." + src.getFormat(),
                        "[RHI] Native mip generation unavailable for %s or its extent; retaining level zero only",
                        src.getFormat());
            int levels = mipPlan.levels();
            long available = limits.maxMemoryAllocationSize();
            int width = plan.width(), height = plan.height();
            for (int mip = 0; mip < levels; mip++) {
                long pixels = (long) width * height;
                if (pixels > available / src.getFormat().blockSize())
                    throw new IllegalArgumentException("Region pyramid exceeds device allocation limit");
                available -= pixels * src.getFormat().blockSize();
                width = Math.max(1, width >> 1);
                height = Math.max(1, height >> 1);
            }
            texture = device.createTexture(label, RhiNativeMipmaps.RESIDENT_USAGE,
                    src.getFormat(), plan.width(), plan.height(), 1, levels);
            view = resources.samplers().createTextureView(texture);
            sampler = resources.samplers().createOwned(spec, view, mipPlan.chain(), policy);
            if (!source.isCurrent() || resources != CombatantRenderSystem.resources()
                    || frameId != resources.frameId() || device != RenderSystem.getDevice()
                    || CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING)
                throw new IllegalStateException("Source changed during texture allocation");
            if (!(device.createCommandEncoder() instanceof FrontendCommandEncoder encoder) || encoder.isInRenderPass())
                throw new IllegalStateException("Resident copy requires the current encoder outside a render pass");
            int sourceBase = srcView.baseMipLevel();
            // Transfer before the first copy: an exception after recording may still leave GPU work pending.
            resources.retainFrameBorrow(source);
            transferred = true;
            copyStarted = true;
            RhiNativeTextureCopy.copy(encoder, src, texture, sourceBase, plan);
            RhiNativeMipmaps.generate(device, texture, mipPlan);
            return new RhiResidentTexture(new SharedImage(resources, texture, view, mipPlan.chain()), sampler);
        } catch (RuntimeException | Error error) {
            failure = error;
            if (texture != null) {
                GpuTexture failedTexture = texture;
                GpuTextureView failedView = view;
                SamplerCache.OwnedSampler failedSampler = sampler;
                try {
                    if (copyStarted) resources.retire(() -> destroy(failedTexture, failedView, failedSampler));
                    else destroy(failedTexture, failedView, failedSampler);
                } catch (RuntimeException | Error cleanup) {
                    if (error != cleanup) error.addSuppressed(cleanup);
                }
            }
            throw error;
        } finally {
            if (!transferred) {
                try { source.close(); }
                catch (RuntimeException | Error cleanup) {
                    if (failure == null) throw cleanup;
                    if (failure != cleanup) failure.addSuppressed(cleanup);
                }
            }
        }
    }

    /**
     * Creates an independently owned sampling binding over the same immutable texture and view.
     * Call during retained-resource preparation on the recording render thread, not per draw.
     * The caller closes the returned binding independently; retiring either binding does not
     * revoke the other. Only already initialized levels are available to the new sampler.
     * No image allocation, copy, or mip generation is performed.
     */
    public RhiResidentTexture shareWithSampling(RhiSamplerSpec spec, RhiSamplerFallback.Policy policy) {
        RenderSystem.assertOnRenderThread();
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(policy, "policy");
        if (!isCurrent() || image.resources != CombatantRenderSystem.resources()
                || CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING)
            throw new IllegalStateException("Shared sampling requires a current resident and recording frame owner");
        var owned = image.resources.samplers().createOwned(spec, image.view, image.chain, policy);
        try {
            var binding = new RhiResidentTexture(image, owned);
            image.retain();
            return binding;
        } catch (RuntimeException | Error failure) {
            try { owned.close(); }
            catch (RuntimeException | Error cleanup) {
                if (failure != cleanup) failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /** The source numeric format is retained without an implicit color conversion. */
    public GpuFormat format() { return image.texture.getFormat(); }
    public RenderResourceManager resources() { return image.resources; }
    public RhiSamplerSpec sampling() { return sampler.spec(); }

    /** Number of initialized levels in the shared image, including level zero. */
    public int initializedMipLevels() { return image.view.mipLevels(); }

    /** BASE_LEVEL_ONLY denotes a permitted loss of requested native generation, not an empty mip range. */
    public SamplerCache.MipChain mipChain() { return image.chain; }

    public RhiSamplerFallback.Resolution samplingResolution() { return sampler.resolution(); }
    public boolean isCurrent() {
        return !retired && !image.view.isClosed() && !image.texture.isClosed() && !sampler.sampler().isClosed();
    }

    /** The consumer transfers this pin to its recording/fence or closes it on rejection. */
    public Borrow borrow() {
        RenderSystem.assertOnRenderThread();
        if (!isCurrent() || image.resources != CombatantRenderSystem.resources()) return null;
        Borrow result = new Borrow();
        borrows = Math.incrementExact(borrows);
        return result;
    }

    @Override public void close() {
        RenderSystem.assertOnRenderThread();
        if (retired) return;
        retired = true;
        if (borrows == 0) retireHandles();
    }

    private void retireHandles() {
        image.resources.retire(() -> {
            try { sampler.close(); }
            finally { image.release(); }
        });
    }

    private static void destroy(GpuTexture texture, GpuTextureView view, SamplerCache.OwnedSampler sampler) {
        try {
            if (sampler != null) sampler.close();
        } finally {
            try {
                if (view != null) view.close();
            } finally { texture.close(); }
        }
    }

    public final class Borrow implements SourceBorrow {
        private boolean closed;

        private Borrow() {}

        @Override public RenderResourceManager resources() { return image.resources; }
        @Override public GpuTextureView view() { requireOpen(); return image.view; }
        public GpuSampler sampler() { requireOpen(); return sampler.sampler(); }
        public RhiSamplerSpec sampling() { requireOpen(); return sampler.spec(); }
        @Override public boolean isCurrent() { return !closed && RhiResidentTexture.this.isCurrent(); }

        private void requireOpen() {
            if (closed) throw new IllegalStateException("Closed texture pin");
        }

        @Override public void close() {
            RenderSystem.assertOnRenderThread();
            if (closed) return;
            closed = true;
            if (--borrows == 0 && retired) retireHandles();
        }
    }
}
