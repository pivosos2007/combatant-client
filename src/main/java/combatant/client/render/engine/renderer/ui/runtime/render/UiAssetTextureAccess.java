/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;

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
    interface Lease extends AutoCloseable {
        UiAssetRef reference();
        RenderResourceManager resources();
        GpuTextureView view();
        GpuSampler sampler();

        /** Revalidates the original request/registration/owner/content revision without reentry. */
        boolean isCurrent();

        /** Nonblocking render-thread release; independent of the order of other frame releases. */
        @Override void close();
    }
}
