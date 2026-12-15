/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.resource.RhiResidentTexture;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Document-owner acquisition of a resident, versioned sampled UI texture. This native ingress
 * must use the same registry as metadata resolution, including the original request's provider
 * type and owner identity; a resolved texture ID alone cannot authorize an acquisition.
 */
public interface UiAssetTextureAccess {
    UiAssetRegistry registry();

    /**
     * Acquires one independent pin on the render thread during frame recording. Null denotes an
     * unavailable or stale request. Must not block on I/O, publish a tree, or submit GPU work.
     * On success ownership passes to the renderer; on failure the provider releases any pin.
     */
    Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources);

    /**
     * Immutable content version and stable view/sampler for a sampled asset, not a render target.
     * The provider must prevent overwrite, aliasing as an attachment, and destruction of the
     * pinned backing resource until close, even after its owner or registration is retired.
     * Closing releases only this independent borrow, not another consumer's ownership.
     */
    interface Lease extends RhiResidentTexture.SourceBorrow {
        UiAssetRef reference();
        RenderResourceManager resources();
        GpuTextureView view();
        GpuSampler sampler();

        /** Non-null only for an authoritative native sampler over an independently sampleable whole texture. */
        default RhiSamplerSpec nativeSampling() { return null; }

        /** Revalidates the original request/registration/owner/content revision without reentry. */
        boolean isCurrent();

        /** Nonblocking render-thread release; independent of the order of other frame releases. */
        @Override void close();
    }

    /** Called by the existing provider only after checking the original request and owner generation. */
    static Lease borrowResident(UiAssetRef reference, RhiResidentTexture resident,
                                RenderResourceManager resources, BooleanSupplier current) {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(resident, "resident");
        Objects.requireNonNull(current, "current");
        if (!reference.isReady() || (reference.generation() == 0 && reference.revision() == 0)
                || resident.resources() != resources || !resident.isCurrent() || !current.getAsBoolean()
                || !acceptsNativeSampling(reference.sampling(), resident.sampling())) return null;
        var pin = resident.borrow();
        if (pin == null) return null;
        return new Lease() {
            @Override public UiAssetRef reference() { return reference; }
            @Override public RenderResourceManager resources() { return pin.resources(); }
            @Override public GpuTextureView view() { return pin.view(); }
            @Override public GpuSampler sampler() { return pin.sampler(); }
            @Override public RhiSamplerSpec nativeSampling() { return pin.sampling(); }
            @Override public boolean isCurrent() { return pin.isCurrent() && current.getAsBoolean(); }
            @Override public void close() { pin.close(); }
        };
    }

    /** Admission for the current retained RGBA8 sampler2D consumers, not for general native residency. */
    static boolean acceptsColorView(GpuTextureView view) {
        if (!RhiColorReplay.isLive(view)) return false;
        var texture = view.texture();
        int usage = texture.usage();
        if (texture.getFormat() != GpuFormat.RGBA8_UNORM || texture.getDepthOrLayers() != 1
                || (usage & GpuTexture.USAGE_TEXTURE_BINDING) == 0
                || (usage & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) != 0
                || (texture instanceof IMsaaTexture msaa && msaa.combatant$getSamples() != 1)) return false;
        int base = view.baseMipLevel(), levels = view.mipLevels(), total = texture.getMipLevels();
        return base >= 0 && base < total && levels > 0 && levels <= total - base
                && view.getWidth(0) > 0 && view.getHeight(0) > 0;
    }

    /** Resolves the sampler before recording. An authoritative native policy is never replaced by a legacy sampler. */
    static GpuSampler colorSampler(Lease lease, UiAssetRef.Sampling requested) {
        if (requested == null) return null;
        var nativeSampling = lease.nativeSampling();
        GpuSampler sampler;
        if (nativeSampling != null) {
            if (!acceptsNativeSampling(requested, nativeSampling)) return null;
            sampler = lease.sampler();
        } else {
            sampler = switch (requested) {
                case DEFAULT -> lease.sampler();
                case NEAREST -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                case LINEAR -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            };
        }
        return sampler != null && !sampler.isClosed() ? sampler : null;
    }

    static boolean acceptsNativeSampling(UiAssetRef.Sampling requested, RhiSamplerSpec sampling) {
        // Image pipelines sample color, not a depth-reference comparison result.
        if (sampling.comparison() != RhiSamplerSpec.Comparison.DISABLED) return false;
        if (requested == UiAssetRef.Sampling.DEFAULT) return true;
        // Explicit legacy interpolation cannot silently select a min/max operator.
        if (sampling.reduction() != RhiSamplerSpec.Reduction.WEIGHTED_AVERAGE) return false;
        var filter = requested == UiAssetRef.Sampling.NEAREST
                ? RhiSamplerSpec.Filter.NEAREST : RhiSamplerSpec.Filter.LINEAR;
        return sampling.minification() == filter && sampling.magnification() == filter;
    }
}
