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

/**
 * Owner of one sampling binding over immutable standalone image storage. Multiple owners may
 * share the image but have separate samplers. All lifecycle operations are render-thread confined.
 * Logical retirement rejects new borrows immediately; outstanding pins keep the underlying handles
 * alive until their release, followed by deferred retirement through the owning resource manager.
 * Neither publication nor close waits for GPU completion.
 */
public final class RhiResidentTexture implements AutoCloseable {
    /**
     * Independent pin whose source owner prevents mutation or destruction until release.
     * The copy operation may transfer the pin to the frame retirement queue; callers must not
     * close it after handing it to a copy factory.
     */
    public interface SourceBorrow extends AutoCloseable {
        /** @return source resource manager identifying the recording owner */
        RenderResourceManager resources();
        /** @return borrowed texture view; the pin does not transfer view ownership */
        GpuTextureView view();
        /** @return whether this source revision is currently eligible for a new copy */
        boolean isCurrent();
        /** Releases the pin; callers transfer it or release it, not both. */
        @Override void close();
    }

    private final SharedImage image;
    private final SamplerCache.OwnedSampler sampler;
    private int borrows;
    private boolean retired;

    /** Associates an owned sampler with a shared image; the factory establishes its reference. */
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

        /** Takes ownership of the image and view with one reference for the initial sampling owner. */
        SharedImage(RenderResourceManager resources, GpuTexture texture, GpuTextureView view,
                    SamplerCache.MipChain chain) {
            this.resources = resources;
            this.texture = texture;
            this.view = view;
            this.chain = chain;
        }

        /**
         * Adds a sampling owner; a refused acquisition leaves the reference count unchanged.
         * @throws IllegalStateException if the image has no references
         * @throws ArithmeticException if the count would overflow
         */
        void retain() {
            if (references == 0) throw new IllegalStateException("Retired resident image");
            references = Math.incrementExact(references);
        }

        /**
         * Returns one sampling-owner reference after its retirement callback. The final reference
         * attempts destruction; failure leaves the count at zero, with no retry through this method.
         * @throws IllegalStateException if no reference remains
         */
        void release() {
            if (references == 0) throw new IllegalStateException("Resident image already released");
            if (--references == 0) destroy(texture, view, null);
        }
    }

    /**
     * Copies an already prepared region pyramid into standalone storage, outside an open render
     * pass. The source pin is consumed on every exit. The caller guarantees that each supplied
     * source level (relative to the borrowed view) contains only this region's initialized mip
     * data; copying cannot remove bleed already baked into an atlas mip. All supplied levels
     * are retained independently of the initial sampler. Use {@link RhiTextureCopyPlan#baseOnly}
     * when only level zero should be stored. Publish once per source revision, not per draw.
     * Requires the recording render thread and current resource manager.
     * @param label non-null diagnostic allocation label
     * @param source non-null source pin, transferred or released on every exit
     * @param plan prepared source-view-relative mip regions in texels
     * @param spec requested sampler state
     * @param policy allowed sampler fallbacks
     * @return owned sampling binding, ready for ordered use, not a GPU completion token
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
     * The source pin is consumed on every exit, as in {@link #copy}. Requires the recording
     * render thread, current resource manager and no open render pass.
     * @param label non-null diagnostic allocation label
     * @param source non-null source pin, transferred or released on every exit
     * @param plan exactly one source-view-relative region in texels
     * @param spec requested sampler state, independent of the requested generation
     * @param policy allowed sampler and native generation fallbacks
     * @return owned sampling binding with admitted mip levels after recording
     */
    public static RhiResidentTexture copyGenerated(String label, SourceBorrow source, RhiTextureCopyPlan plan,
                                                   RhiSamplerSpec spec, RhiSamplerFallback.Policy policy) {
        return copy(label, source, plan, spec, policy, true);
    }

    /**
     * Admits source, owner, format and allocation bounds before recording. Transfers the source
     * pin before the first copy, then retires failed destinations if commands may have been recorded;
     * failures before recording attempt immediate cleanup. A returned binding is eligible for
     * subsequent ordered sampling, not evidence that the GPU has completed the copy.
     * @param label diagnostic allocation label
     * @param source non-null pin consumed by this operation
     * @param plan source-view-relative regions
     * @param spec requested sampler state
     * @param policy allowed sampler and generation fallbacks
     * @param generateMipmaps whether to generate a standalone pyramid from one source level
     * @return independently owned resident sampling binding
     */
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
     * @param spec new requested sampler state
     * @param policy allowed sampler fallbacks
     * @return a separate owner of a new sampler and one reference to the shared image
     * @throws IllegalStateException if the original binding or recording owner is no longer current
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
    /** @return resource manager owning the shared image and retirement callbacks */
    public RenderResourceManager resources() { return image.resources; }
    /** @return effective sampler specification after negotiation */
    public RhiSamplerSpec sampling() { return sampler.spec(); }

    /** Number of initialized levels in the shared image, including level zero. */
    public int initializedMipLevels() { return image.view.mipLevels(); }

    /** BASE_LEVEL_ONLY denotes a permitted loss of requested native generation, not an empty mip range. */
    public SamplerCache.MipChain mipChain() { return image.chain; }

    /** @return requested/effective state and permitted fallback reasons */
    public RhiSamplerFallback.Resolution samplingResolution() { return sampler.resolution(); }
    /**
     * Checks logical retirement and handle liveness, not GPU completion or active-device identity.
     * @return whether this binding is logically current
     */
    public boolean isCurrent() {
        return !retired && !image.view.isClosed() && !image.texture.isClosed() && !sampler.sampler().isClosed();
    }

    /**
     * Acquires one pin on the render thread for recording use. The recipient transfers it to
     * frame retirement or closes it on rejection; acquiring it does not itself record a fence.
     * @return an independent pin, or null if retired, closed or associated with another manager
     * @throws ArithmeticException if the borrow count would overflow
     */
    public Borrow borrow() {
        RenderSystem.assertOnRenderThread();
        if (!isCurrent() || image.resources != CombatantRenderSystem.resources()) return null;
        Borrow result = new Borrow();
        borrows = Math.incrementExact(borrows);
        return result;
    }

    /**
     * Logically retires this sampling owner. Existing pins remain responsible for their release;
     * no new pins can be admitted. Repeated calls do not retry failed retirement scheduling.
     * Disposal failures are aggregated by the retirement callback: all handles are attempted and
     * later failures are suppressed under the first failure with errors taking precedence.
     */
    @Override public void close() {
        RenderSystem.assertOnRenderThread();
        if (retired) return;
        retired = true;
        if (borrows == 0) retireHandles();
    }

    /**
     * Transfers sampler disposal and the shared-image reference release to the manager.
     * The image release is attempted even if sampler closure fails; a later exception can mask
     * the earlier failure. No callback is retried by this owner.
     */
    private void retireHandles() {
        image.resources.retire(() -> {
            Throwable failure = null;
            try {
                sampler.close();
            } catch (RuntimeException | Error next) {
                failure = mergeFailure(failure, next);
            }
            try {
                image.release();
            } catch (RuntimeException | Error next) {
                failure = mergeFailure(failure, next);
            }
            throwFailure(failure);
        });
    }

    /**
     * Attempts sampler, view and texture disposal in that order. Every step is attempted;
     * simultaneous failures retain the first failure and suppress later ones with errors
     * taking precedence. The caller provides safe timing.
     */
    static void destroy(GpuTexture texture, GpuTextureView view, SamplerCache.OwnedSampler sampler) {
        Throwable failure = null;
        if (sampler != null) {
            try {
                sampler.close();
            } catch (RuntimeException | Error next) {
                failure = mergeFailure(failure, next);
            }
        }
        if (view != null) {
            try {
                view.close();
            } catch (RuntimeException | Error next) {
                failure = mergeFailure(failure, next);
            }
        }
        if (texture != null) {
            try {
                texture.close();
            } catch (RuntimeException | Error next) {
                failure = mergeFailure(failure, next);
            }
        }
        throwFailure(failure);
    }

    private static Throwable mergeFailure(Throwable failure, Throwable next) {
        if (failure == null) return next;
        if (failure == next) return failure;
        if (next instanceof Error && !(failure instanceof Error)) {
            next.addSuppressed(failure);
            return next;
        }
        failure.addSuppressed(next);
        return failure;
    }

    private static void throwFailure(Throwable failure) {
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
    }

    /**
     * One independent pin tied to this sampling owner. A retired owner makes the pin noncurrent,
     * but its open accessors remain usable for already authorized recording until release.
     * The pin does not own the texture, view or sampler individually.
     */
    public final class Borrow implements SourceBorrow {
        private boolean closed;

        /** Created only by borrow(), which increments the outer borrow count before returning it. */
        private Borrow() {}

        /** @return owning manager, even after this pin closes */
        @Override public RenderResourceManager resources() { return image.resources; }
        /** @return borrowed view; rejects a closed pin */
        @Override public GpuTextureView view() { requireOpen(); return image.view; }
        /** @return borrowed native sampler; rejects a closed pin */
        public GpuSampler sampler() { requireOpen(); return sampler.sampler(); }
        /** @return effective sampler specification; rejects a closed pin */
        public RhiSamplerSpec sampling() { requireOpen(); return sampler.spec(); }
        /** @return whether the pin is open and its owner is current */
        @Override public boolean isCurrent() { return !closed && RhiResidentTexture.this.isCurrent(); }

        /** Checks the pin itself, not the currentness of its owner or device. */
        private void requireOpen() {
            if (closed) throw new IllegalStateException("Closed texture pin");
        }

        /**
         * Returns this pin once on the render thread. The final pin of a retired owner schedules
         * handle retirement; repeat closure does not retry failed scheduling.
         */
        @Override public void close() {
            RenderSystem.assertOnRenderThread();
            if (closed) return;
            closed = true;
            if (--borrows == 0 && retired) retireHandles();
        }
    }
}
