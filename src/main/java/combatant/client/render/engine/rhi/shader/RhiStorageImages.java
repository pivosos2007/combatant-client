/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import java.util.Arrays;

/**
 * Creates and owns storage-capable 2D images through the active Mojang device.
 * The factory is shared by GL and Vulkan; backend entry points perform their own
 * capability checks before delegation.
 */
public final class RhiStorageImages {
    private RhiStorageImages() {}

    /**
     * Allocates one texture and its primary view on the render thread. Storage and both
     * copy usages are always requested; sampling and attachment usage follow the descriptor.
     * Single-mip storage views are created lazily by the returned owner.
     * If primary view creation or owner construction fails, cleanup is attempted before
     * propagating the failure; a cleanup exception can currently interrupt that rollback.
     *
     * @param descriptor logical allocation specification
     * @return owned image; the caller must close it when no longer needed
     * @throws IllegalArgumentException if the descriptor is null
     */
    public static RhiStorageImage create(StorageImageDescriptor descriptor) {
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        RenderSystem.assertOnRenderThread();
        int usage = GpuTexture.USAGE_COPY_DST
                | GpuTexture.USAGE_COPY_SRC
                | RhiTextureUsage.STORAGE_IMAGE;
        if (descriptor.sampled()) usage |= GpuTexture.USAGE_TEXTURE_BINDING;
        if (descriptor.renderAttachment()) usage |= GpuTexture.USAGE_RENDER_ATTACHMENT;

        GpuTexture texture = RenderSystem.getDevice().createTexture(
                descriptor.label(), usage, descriptor.format(), descriptor.width(), descriptor.height(),
                1, descriptor.mipLevels());
        GpuTextureView view = null;
        try {
            view = RenderSystem.getDevice().createTextureView(texture);
            return new OwnedStorageImage(descriptor, texture, view);
        } catch (RuntimeException | Error t) {
            if (view != null) view.close();
            texture.close();
            throw t;
        }
    }

    /** Owns the primary view, lazily cached per-mip views and the underlying texture. */
    private static final class OwnedStorageImage implements RhiStorageImage {
        private final StorageImageDescriptor descriptor;
        private final GpuTexture texture;
        private final GpuTextureView view;
        private final GpuTextureView[] storageViews;
        private boolean closed;

        /** Takes ownership of the supplied texture and primary view on successful construction. */
        private OwnedStorageImage(StorageImageDescriptor descriptor, GpuTexture texture, GpuTextureView view) {
            this.descriptor = descriptor;
            this.texture = texture;
            this.view = view;
            this.storageViews = new GpuTextureView[descriptor.mipLevels()];
        }

        @Override public StorageImageDescriptor descriptor() { return descriptor; }

        /** @throws IllegalStateException if the owner has been closed */
        @Override
        public GpuTextureView view() {
            if (closed) throw new IllegalStateException("Storage image is closed: " + descriptor.label());
            return view;
        }

        /**
         * Returns the cached single-mip view, creating it on first access through the active
         * device. The owner is not synchronized; access must stay on the owning render path.
         *
         * @throws IllegalStateException if the owner has been closed
         * @throws IndexOutOfBoundsException if the level is outside the declared chain
         */
        @Override
        public GpuTextureView storageView(int mipLevel) {
            if (closed) throw new IllegalStateException("Storage image is closed: " + descriptor.label());
            if (mipLevel < 0 || mipLevel >= storageViews.length) {
                throw new IndexOutOfBoundsException("Storage image mip " + mipLevel
                        + " outside [0, " + storageViews.length + ")");
            }
            GpuTextureView result = storageViews[mipLevel];
            if (result == null) {
                result = RenderSystem.getDevice().createTextureView(texture, mipLevel, 1);
                storageViews[mipLevel] = result;
            }
            return result;
        }

        /**
         * Marks the owner closed, then releases cached views, the primary view and the texture
         * in that order. Repeated calls return immediately, including after a cleanup failure;
         * remaining resources are not retried if an earlier close throws.
         */
        @Override
        public void close() {
            if (closed) return;
            closed = true;
            Arrays.stream(storageViews).filter(java.util.Objects::nonNull).forEach(GpuTextureView::close);
            view.close();
            texture.close();
        }
    }
}
