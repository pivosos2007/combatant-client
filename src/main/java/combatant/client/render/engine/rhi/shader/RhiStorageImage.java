/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * Handle to a storage-capable image backed by the active graphics device.
 * Views are borrowed from the image and must not be closed independently by consumers.
 * The owning caller must keep the image alive while work references it and arrange
 * the necessary synchronization; obtaining a view does not issue a barrier.
 */
public interface RhiStorageImage extends AutoCloseable {
    /** @return the logical image specification */
    StorageImageDescriptor descriptor();

    /**
     * Returns the borrowed primary image view, spanning the declared mip chain for images
     * created by {@link RhiStorageImages}. Sampling additionally requires sampled usage.
     *
     * @return primary view owned by this image
     */
    GpuTextureView view();

    /**
     * Obtains the view used for native image load/store. The default implementation supports
     * only level zero and returns the primary view without narrowing its mip range;
     * multi-mip implementations must override this method to supply a single-mip view.
     *
     * @param mipLevel zero-based mip index
     * @return borrowed storage view
     * @throws IndexOutOfBoundsException if the implementation does not expose that level
     */
    default GpuTextureView storageView(int mipLevel) {
        if (mipLevel != 0) {
            throw new IndexOutOfBoundsException("Storage image exposes only mip 0");
        }
        return view();
    }

    /** Releases the owned image and its views; this is not a GPU completion wait. */
    @Override
    void close();
}
