/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetProvider;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;

import java.util.Objects;

/**
 * Document-owned texture acquisition through the existing scoped metadata registrations.
 * Keep one access instance per document and pass it to the retained renderer. No texture map
 * or residency is owned here; the registered provider supplies the independent resource pin.
 */
public final class UiScopedAssetTextureAccess implements UiAssetTextureAccess {
    /** Native capability registered with UiAssetRegistry.registerScoped, not exposed to scripts. */
    public interface Provider extends UiAssetProvider {
        /**
         * Acquires the exact original request and current content revision, or returns null.
         * The backing pin must survive provider retirement until closed. Its currency check
         * must not resolve metadata again or invoke owner callbacks. Use borrowResident for
         * native residency. If acquisition throws, the provider must release any partial pin
         * before throwing; no recording or submission may occur. Recoverable acquisition
         * exceptions are reported to the still-current registration's owner.
         */
        Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources);
    }

    private final UiAssetRegistry registry;

    public UiScopedAssetTextureAccess(UiAssetRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    @Override public UiAssetRegistry registry() { return registry; }

    /**
     * Admits a pin for the current presentation epoch. Presentation invalidates new admission,
     * not the backing pin; the recording/fence owner remains responsible for closing it.
     * The caller owns the render-thread recording boundary, as for UiAssetTextureAccess.
     */
    @Override public Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources) {
        Objects.requireNonNull(resources, "resources");
        if (request == null || expected == null || !expected.isReady() || expected.generation() <= 0
                || (expected.kind() != UiAssetKind.TEXTURE && expected.kind() != UiAssetKind.MEDIA_ARTWORK)
                || expected.colorEncoding() != UiAssetRef.ColorEncoding.UNSPECIFIED
                || request.string("asset", request.string("id", "")).isBlank()) return null;
        String type = request.string("assetType", request.string("kind", "texture"));
        long frame = resources.frameId();
        Provider provider = registry.scopedProvider(type, expected, Provider.class);
        if (provider == null || resources.frameId() != frame) return null;
        Lease acquired;
        try {
            acquired = provider.acquire(request, expected, resources);
        } catch (RuntimeException failure) {
            // No renderer-owned pin exists yet. Never attribute a retired provider's failure
            // to a replacement, and never isolate validation, transfer or recording errors.
            // A suppressed exception may denote failed partial-pin cleanup. Do not claim
            // isolation when the provider could not complete its own rollback.
            if (failure.getSuppressed().length == 0
                    && registry.reportScopedAcquisitionFailure(type, expected, provider, failure)) return null;
            throw failure;
        }
        if (acquired == null) return null;
        boolean accepted = false;
        Throwable failure = null;
        try {
            if (resources.frameId() != frame || acquired.resources() != resources
                    || !expected.equals(acquired.reference())
                    || registry.scopedProvider(type, expected, Provider.class) != provider
                    || !acquired.isCurrent()
                    || resources.frameId() != frame) return null;
            Lease result = new ScopedLease(type, expected, provider, acquired, resources, frame);
            accepted = true;
            return result;
        } catch (RuntimeException | Error error) {
            failure = error;
            throw error;
        } finally {
            if (!accepted) {
                try { acquired.close(); }
                catch (RuntimeException | Error cleanup) {
                    if (failure == null) throw cleanup;
                    if (failure != cleanup) failure.addSuppressed(cleanup);
                }
            }
        }
    }

    private final class ScopedLease implements Lease {
        private final String type;
        private final UiAssetRef expected;
        private final Provider provider;
        private final Lease delegate;
        private final RenderResourceManager resources;
        private final long frame;
        private boolean closed;

        private ScopedLease(String type, UiAssetRef expected, Provider provider, Lease delegate,
                            RenderResourceManager resources, long frame) {
            this.type = type;
            this.expected = expected;
            this.provider = provider;
            this.delegate = delegate;
            this.resources = resources;
            this.frame = frame;
        }

        @Override public UiAssetRef reference() { return expected; }
        @Override public RenderResourceManager resources() { return resources; }
        @Override public GpuTextureView view() { return delegate.view(); }
        @Override public GpuSampler sampler() { return delegate.sampler(); }
        @Override public RhiSamplerSpec nativeSampling() { return delegate.nativeSampling(); }
        @Override public boolean isCurrent() {
            // Owner activation can publish a replacement. Check content after that callback.
            return !closed && resources.frameId() == frame
                    && registry.scopedProvider(type, expected, Provider.class) == provider
                    && !closed && delegate.isCurrent() && resources.frameId() == frame;
        }
        @Override public void close() {
            if (closed) return;
            closed = true;
            delegate.close();
        }
    }
}
