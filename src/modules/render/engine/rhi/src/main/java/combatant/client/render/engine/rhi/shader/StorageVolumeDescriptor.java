/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;

/**
 * Logical specification of a native 3D color image. All three axes shrink with each mip.
 * Usage bits describe permitted operations rather than current image layout or synchronization.
 * Constructing this descriptor neither allocates memory nor establishes device support;
 * the backend checks capabilities when querying or creating the resource.
 *
 * @param label diagnostic name; null or blank selects the default
 * @param width positive base-mip width in texels
 * @param height positive base-mip height in texels
 * @param depth positive base-mip depth in texels, not an array-layer count
 * @param format non-null color format; three-component formats are rejected for storage usage
 * @param access declared shader access; null selects read/write
 * @param usage nonempty mask of storage, sampled, copy-source and copy-destination usage bits
 * @param mipLevels number of mip levels, including the base level
 */
public record StorageVolumeDescriptor(String label,
                                      int width,
                                      int height,
                                      int depth,
                                      GpuFormat format,
                                      StorageAccess access,
                                      int usage,
                                      int mipLevels) {
    private static final int ALLOWED_USAGE = RhiTextureUsage.STORAGE_IMAGE
            | GpuTexture.USAGE_TEXTURE_BINDING
            | GpuTexture.USAGE_COPY_SRC
            | GpuTexture.USAGE_COPY_DST;

    /**
     * Validates logical dimensions, format, usage mask and mip-chain length.
     *
     * @throws IllegalArgumentException if a dimension is nonpositive, the format is null
     *         or lacks a color aspect, storage is requested with a three-component format,
     *         the usage mask is empty or unsupported, or the mip count is out of range
     */
    public StorageVolumeDescriptor {
        label = label == null || label.isBlank() ? "combatant-storage-volume" : label;
        if (width <= 0 || height <= 0 || depth <= 0) {
            throw new IllegalArgumentException("Storage volume dimensions must be positive: "
                    + width + "x" + height + "x" + depth);
        }
        if (format == null || !format.hasColorAspect()) {
            throw new IllegalArgumentException("3D volume requires a color format: " + format);
        }
        access = access == null ? StorageAccess.READ_WRITE : access;
        if (usage == 0) {
            throw new IllegalArgumentException("3D volume usage must declare at least one usage bit");
        }
        if ((usage & RhiTextureUsage.STORAGE_IMAGE) != 0 && format.componentCount() == 3) {
            throw new IllegalArgumentException("3D storage-image usage requires an image-load/store-compatible format: " + format);
        }
        int unsupportedUsage = usage & ~ALLOWED_USAGE;
        if (unsupportedUsage != 0) {
            throw new IllegalArgumentException("Unsupported storage-volume usage bits: 0x"
                    + Integer.toHexString(unsupportedUsage));
        }
        int maximumMipLevels = 32 - Integer.numberOfLeadingZeros(Math.max(width, Math.max(height, depth)));
        if (mipLevels < 1 || mipLevels > maximumMipLevels) {
            throw new IllegalArgumentException("Invalid mip count " + mipLevels + " for "
                    + width + "x" + height + "x" + depth + " storage volume");
        }
    }

    /**
     * Creates a one-mip descriptor with storage usage only.
     *
     * @param label diagnostic name; null or blank selects the default
     * @param width positive base width
     * @param height positive base height
     * @param depth positive base depth
     * @param format non-null color format with a component count other than three
     * @param access declared access; null selects read/write
     * @throws IllegalArgumentException if the dimensions or format are invalid
     */
    public StorageVolumeDescriptor(String label,
                                   int width,
                                   int height,
                                   int depth,
                                   GpuFormat format,
                                   StorageAccess access) {
        this(label, width, height, depth, format, access, RhiTextureUsage.STORAGE_IMAGE, 1);
    }

    /** @return whether image load/store usage was requested */
    public boolean storage() {
        return (usage & RhiTextureUsage.STORAGE_IMAGE) != 0;
    }

    /** @return whether texture sampling usage was requested */
    public boolean sampled() {
        return (usage & GpuTexture.USAGE_TEXTURE_BINDING) != 0;
    }

    /** @return whether copy-source usage was requested */
    public boolean copySource() {
        return (usage & GpuTexture.USAGE_COPY_SRC) != 0;
    }

    /** @return whether copy-destination usage was requested */
    public boolean copyDestination() {
        return (usage & GpuTexture.USAGE_COPY_DST) != 0;
    }

    /**
     * @param mipLevel zero-based level within the declared mip chain
     * @return the width in texels at the selected level, never less than one
     * @throws IllegalArgumentException if the level is outside the declared mip chain
     */
    public int mipWidth(int mipLevel) {
        checkMip(mipLevel);
        return Math.max(1, width >> mipLevel);
    }

    /**
     * @param mipLevel zero-based level within the declared mip chain
     * @return the height in texels at the selected level, never less than one
     * @throws IllegalArgumentException if the level is outside the declared mip chain
     */
    public int mipHeight(int mipLevel) {
        checkMip(mipLevel);
        return Math.max(1, height >> mipLevel);
    }

    /**
     * @param mipLevel zero-based level within the declared mip chain
     * @return the depth in texels at the selected level, never less than one
     * @throws IllegalArgumentException if the level is outside the declared mip chain
     */
    public int mipDepth(int mipLevel) {
        checkMip(mipLevel);
        return Math.max(1, depth >> mipLevel);
    }

    /**
     * Estimates the unpadded texel payload across every declared mip using the current
     * RenderPearl format block size. The estimate excludes allocator padding, metadata,
     * native views and driver-specific memory overhead; it is not an allocation query.
     *
     * @return the sum of mip payload sizes in bytes, saturated at {@link Long#MAX_VALUE}
     */
    public long approximateByteSize() {
        long total = 0L;
        long bytesPerTexel = format.blockSize();
        for (int mip = 0; mip < mipLevels; mip++) {
            long texels = saturatedMultiply(mipWidth(mip), mipHeight(mip));
            texels = saturatedMultiply(texels, mipDepth(mip));
            long bytes = saturatedMultiply(texels, bytesPerTexel);
            if (Long.MAX_VALUE - total < bytes) return Long.MAX_VALUE;
            total += bytes;
        }
        return total;
    }

    /** Rejects a level outside this descriptor's mip chain before dimension shifts. */
    private void checkMip(int mipLevel) {
        if (mipLevel < 0 || mipLevel >= mipLevels) {
            throw new IllegalArgumentException("Mip level out of range: " + mipLevel + " / " + mipLevels);
        }
    }

    /**
     * Multiplies nonnegative size factors, clamping an unrepresentable result instead of wrapping.
     *
     * @param a nonnegative first factor
     * @param b nonnegative second factor
     * @return the exact product or {@link Long#MAX_VALUE} on overflow
     */
    private static long saturatedMultiply(long a, long b) {
        if (a == 0L || b == 0L) return 0L;
        if (a > Long.MAX_VALUE / b) return Long.MAX_VALUE;
        return a * b;
    }
}
