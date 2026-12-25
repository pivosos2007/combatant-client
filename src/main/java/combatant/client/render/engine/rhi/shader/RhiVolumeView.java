/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Non-owning logical shader view of a live 3D image. Native handles remain owned
 * by the volume and may be resolved lazily by the backend. A valid logical view
 * does not guarantee native view support: GL partial sampled mip ranges require
 * texture-view support. No reference is retained for GPU lifetime and no barrier
 * or layout transition is performed here.
 *
 * @param volume backing volume, which must remain live through GPU use
 * @param descriptor requested contiguous mip range and shader uses
 */
public record RhiVolumeView(RhiStorageVolume volume, VolumeViewDescriptor descriptor) {
    /**
     * Checks the range against the volume mip count and requires the requested usage
     * bits to exist on the allocation.
     *
     * @throws IllegalArgumentException if either reference is null, the range exceeds
     *                                  the image, or required usage is absent
     * @throws IllegalStateException if the volume is closed
     */
    public RhiVolumeView {
        if (volume == null) throw new IllegalArgumentException("volume");
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        if (volume.isClosed()) throw new IllegalStateException("Storage volume is closed: " + volume.descriptor().label());
        StorageVolumeDescriptor resource = volume.descriptor();
        if (descriptor.baseMipLevel() >= resource.mipLevels()
                || descriptor.mipLevels() > resource.mipLevels() - descriptor.baseMipLevel()) {
            throw new IllegalArgumentException("Volume view mip range [" + descriptor.baseMipLevel() + ", "
                    + ((long) descriptor.baseMipLevel() + descriptor.mipLevels()) + ") exceeds resource mip count "
                    + resource.mipLevels() + ": " + resource.label());
        }
        if (descriptor.sampled() && !resource.sampled()) {
            throw new IllegalArgumentException("Volume was not created with sampled usage: " + resource.label());
        }
        if (descriptor.storage() && !resource.storage()) {
            throw new IllegalArgumentException("Volume was not created with storage usage: " + resource.label());
        }
    }

    /**
     * Checks logical liveness only; it is not a GPU-completion or capability query.
     *
     * @return whether the backing volume remains open
     */
    public boolean isValid() {
        return !volume.isClosed();
    }

    /**
     * @return width in texels at the first selected mip, not the combined range
     * @throws IllegalStateException if the view is no longer valid
     */
    public int width() {
        requireValid();
        return volume.descriptor().mipWidth(descriptor.baseMipLevel());
    }

    /**
     * @return height in texels at the first selected mip, not the combined range
     * @throws IllegalStateException if the view is no longer valid
     */
    public int height() {
        requireValid();
        return volume.descriptor().mipHeight(descriptor.baseMipLevel());
    }

    /**
     * @return depth in texels at the first selected mip, not the combined range
     * @throws IllegalStateException if the view is no longer valid
     */
    public int depth() {
        requireValid();
        return volume.descriptor().mipDepth(descriptor.baseMipLevel());
    }

    /**
     * Rejects a selector that cannot be used with its backing volume.
     *
     * @throws IllegalStateException if the volume is closed
     */
    public void requireValid() {
        if (!isValid()) throw new IllegalStateException("Volume view references a closed resource: " + volume.descriptor().label());
    }
}
