/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;

/**
 * Logical specification for a single-layer 2D storage image allocated by the active device.
 * Copy-source and copy-destination usage are implicit in {@link RhiStorageImages#create}.
 * Construction checks shape and color aspect, not device format features or allocation limits.
 *
 * @param label diagnostic name; null or blank selects the default label
 * @param width base-mip width in texels, clamped to at least one
 * @param height base-mip height in texels, clamped to at least one
 * @param format non-null color format
 * @param access declared shader access; null selects {@link StorageAccess#READ_WRITE}
 * @param sampled whether ordinary texture sampling usage is requested
 * @param renderAttachment whether render-attachment usage is requested
 * @param mipLevels number of mip levels, including the base level
 */
public record StorageImageDescriptor(String label,
                                     int width,
                                     int height,
                                     GpuFormat format,
                                     StorageAccess access,
                                     boolean sampled,
                                     boolean renderAttachment,
                                     int mipLevels) {
    /**
     * Normalizes dimensions and validates the requested logical mip chain.
     *
     * @throws IllegalArgumentException if the format is null or lacks a color aspect,
     *         or the mip count is outside the chain of the normalized dimensions
     */
    public StorageImageDescriptor {
        label = label == null || label.isBlank() ? "combatant-storage-image" : label;
        width = Math.max(1, width);
        height = Math.max(1, height);
        if (format == null || !format.hasColorAspect()) {
            throw new IllegalArgumentException("Storage image must use a color format");
        }
        access = access == null ? StorageAccess.READ_WRITE : access;
        int maximumMipLevels = 32 - Integer.numberOfLeadingZeros(Math.max(width, height));
        if (mipLevels < 1 || mipLevels > maximumMipLevels) {
            throw new IllegalArgumentException("Invalid mip count " + mipLevels + " for "
                    + width + "x" + height + " storage image");
        }
    }

    /**
     * Creates a descriptor with only the base mip level.
     *
     * @param label diagnostic name; null or blank selects the default
     * @param width base width, clamped to at least one
     * @param height base height, clamped to at least one
     * @param format non-null color format
     * @param access declared access; null selects read/write
     * @param sampled whether sampling usage is requested
     * @param renderAttachment whether attachment usage is requested
     * @throws IllegalArgumentException if the format is null or lacks a color aspect
     */
    public StorageImageDescriptor(String label,
                                  int width,
                                  int height,
                                  GpuFormat format,
                                  StorageAccess access,
                                  boolean sampled,
                                  boolean renderAttachment) {
        this(label, width, height, format, access, sampled, renderAttachment, 1);
    }
}
