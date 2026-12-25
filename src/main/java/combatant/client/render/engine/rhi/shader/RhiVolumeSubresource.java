/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Non-owning contiguous mip-range selector for transfers and clears, independent
 * of shader view usage. It selects complete mip extents, not a cropped box or
 * a native image-view handle. Individual commands impose copy usage, format and
 * range restrictions separately. The volume must remain live through GPU use.
 *
 * @param volume backing volume
 * @param baseMipLevel zero-based first level in the original image
 * @param mipLevels positive number of selected consecutive levels
 */
public record RhiVolumeSubresource(RhiStorageVolume volume,
                                   int baseMipLevel,
                                   int mipLevels) {
    /**
     * Checks volume liveness and the contiguous mip range, without checking transfer
     * usage or backend capabilities.
     *
     * @throws IllegalArgumentException if the volume is null or the mip range is invalid
     * @throws IllegalStateException if the volume is closed
     */
    public RhiVolumeSubresource {
        if (volume == null) throw new IllegalArgumentException("volume");
        if (baseMipLevel < 0) throw new IllegalArgumentException("baseMipLevel");
        if (mipLevels < 1) throw new IllegalArgumentException("mipLevels");
        requireValidRange(volume, baseMipLevel, mipLevels);
    }

    /**
     * Selects one complete mip without creating a shader view.
     *
     * @param volume live backing volume
     * @param mipLevel zero-based level in the image
     * @return a single-level transfer selector
     * @throws IllegalArgumentException if the volume or level is invalid
     * @throws IllegalStateException if the volume is closed
     */
    public static RhiVolumeSubresource mip(RhiStorageVolume volume, int mipLevel) {
        return new RhiVolumeSubresource(volume, mipLevel, 1);
    }

    /**
     * @return width in texels at the first selected mip, not the combined range
     * @throws IllegalStateException if the selector is no longer valid
     */
    public int width() {
        requireValid();
        return volume.descriptor().mipWidth(baseMipLevel);
    }

    /**
     * @return height in texels at the first selected mip, not the combined range
     * @throws IllegalStateException if the selector is no longer valid
     */
    public int height() {
        requireValid();
        return volume.descriptor().mipHeight(baseMipLevel);
    }

    /**
     * @return depth in texels at the first selected mip, not the combined range
     * @throws IllegalStateException if the selector is no longer valid
     */
    public int depth() {
        requireValid();
        return volume.descriptor().mipDepth(baseMipLevel);
    }

    /**
     * Rechecks liveness and mip bounds against the current descriptor.
     *
     * @return whether the volume is open and the selected range still fits
     */
    public boolean isValid() {
        if (volume.isClosed()) return false;
        StorageVolumeDescriptor descriptor = volume.descriptor();
        return baseMipLevel < descriptor.mipLevels()
                && mipLevels <= descriptor.mipLevels() - baseMipLevel;
    }

    /**
     * Rejects a selector that cannot be used with its backing volume.
     *
     * @throws IllegalStateException if the volume is closed or the range is no longer valid
     */
    public void requireValid() {
        if (!isValid()) {
            throw new IllegalStateException("Volume subresource is no longer valid: " + volume.descriptor().label());
        }
    }

    /**
     * Checks a non-null volume and a previously validated nonnegative base and positive count.
     * The subtraction-based range comparison avoids overflowing the mip end.
     *
     * @param volume backing volume
     * @param baseMipLevel nonnegative first mip
     * @param mipLevels positive count
     * @throws IllegalStateException if the volume is closed
     * @throws IllegalArgumentException if the selection exceeds the mip count
     */
    private static void requireValidRange(RhiStorageVolume volume, int baseMipLevel, int mipLevels) {
        if (volume.isClosed()) {
            throw new IllegalStateException("Storage volume is closed: " + volume.descriptor().label());
        }
        StorageVolumeDescriptor descriptor = volume.descriptor();
        if (baseMipLevel >= descriptor.mipLevels() || mipLevels > descriptor.mipLevels() - baseMipLevel) {
            throw new IllegalArgumentException("Volume subresource mip range [" + baseMipLevel + ", "
                    + ((long) baseMipLevel + mipLevels) + ") exceeds resource mip count " + descriptor.mipLevels()
                    + ": " + descriptor.label());
        }
    }
}
