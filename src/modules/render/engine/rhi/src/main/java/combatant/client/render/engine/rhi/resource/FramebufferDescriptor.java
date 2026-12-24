/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;

/**
 * Describes a single-sample framebuffer request and its pool identity.
 *
 * <p>Construction clamps dimensions to at least one pixel and substitutes default
 * names, owner and color format. Only RGBA8_UNORM and RGBA16_FLOAT are accepted;
 * acceptance does not establish support on the current GPU.
 *
 * @param name logical target name; null or blank becomes {@code combatant-framebuffer}
 * @param width target width in pixels
 * @param height target height in pixels
 * @param depth whether a D32_FLOAT depth attachment is requested
 * @param colorFormat color attachment format; null selects RGBA8_UNORM
 * @param persistent requested persistent versus temporary identity
 * @param sizeDependent size-dependence metadata; not part of either pool key
 * @param owner owner label; null or blank becomes {@code unknown}
 */
public record FramebufferDescriptor(
        String name,
        int width,
        int height,
        boolean depth,
        GpuFormat colorFormat,
        boolean persistent,
        boolean sizeDependent,
        String owner
) {
    /**
     * Normalizes the request and rejects unsupported descriptor formats.
     *
     * @throws IllegalArgumentException if the normalized color format is neither RGBA8_UNORM nor RGBA16_FLOAT
     */
    public FramebufferDescriptor {
        name = name == null || name.isBlank() ? "combatant-framebuffer" : name;
        width = Math.max(1, width);
        height = Math.max(1, height);
        owner = owner == null || owner.isBlank() ? "unknown" : owner;
        colorFormat = colorFormat == null ? GpuFormat.RGBA8_UNORM : colorFormat;
        if (colorFormat != GpuFormat.RGBA8_UNORM && colorFormat != GpuFormat.RGBA16_FLOAT) {
            throw new IllegalArgumentException("Unsupported framebuffer color format: " + colorFormat);
        }
    }

    /**
     * Creates a persistent, size-dependent RGBA8_UNORM descriptor.
     *
     * @param name logical target name
     * @param width width in pixels
     * @param height height in pixels
     * @param depth whether to request a depth attachment
     * @param owner owner label
     * @return the normalized descriptor
     */
    public static FramebufferDescriptor persistent(String name, int width, int height, boolean depth, String owner) {
        return persistent(name, width, height, depth, GpuFormat.RGBA8_UNORM, owner);
    }

    /**
     * Creates a temporary, size-dependent RGBA8_UNORM descriptor.
     *
     * @param name logical target name
     * @param width width in pixels
     * @param height height in pixels
     * @param depth whether to request a depth attachment
     * @param owner owner label
     * @return the normalized descriptor
     */
    public static FramebufferDescriptor temporary(String name, int width, int height, boolean depth, String owner) {
        return temporary(name, width, height, depth, GpuFormat.RGBA8_UNORM, owner);
    }

    /**
     * Creates a persistent, size-dependent descriptor with the requested format.
     *
     * @param name logical target name
     * @param width width in pixels
     * @param height height in pixels
     * @param depth whether to request a depth attachment
     * @param format requested color format, or {@code null} for RGBA8_UNORM
     * @param owner owner label
     * @return the normalized descriptor
     * @throws IllegalArgumentException if the format is not accepted by the descriptor
     */
    public static FramebufferDescriptor persistent(String name, int width, int height, boolean depth,
                                                   GpuFormat format, String owner) {
        return new FramebufferDescriptor(name, width, height, depth, format, true, true, owner);
    }

    /**
     * Creates a temporary, size-dependent descriptor with the requested format.
     *
     * @param name logical target name
     * @param width width in pixels
     * @param height height in pixels
     * @param depth whether to request a depth attachment
     * @param format requested color format, or {@code null} for RGBA8_UNORM
     * @param owner owner label
     * @return the normalized descriptor
     * @throws IllegalArgumentException if the format is not accepted by the descriptor
     */
    public static FramebufferDescriptor temporary(String name, int width, int height, boolean depth,
                                                  GpuFormat format, String owner) {
        return new FramebufferDescriptor(name, width, height, depth, format, false, true, owner);
    }

    /**
     * Returns the persistent lookup key, excluding dimensions so a size change can
     * replace the target under the same key. Name and owner are not escaped.
     *
     * @return the delimited name, format, depth, persistence and owner key
     */
    public String poolKey() {
        return name + "|" + colorFormat + "|" + depth + "|" + persistent + "|" + owner;
    }

    /**
     * Returns the temporary lookup key, including dimensions but excluding the name
     * and persistence flag. Owner is not escaped.
     *
     * @return the delimited format, depth, extent and owner key
     */
    public String tempKey() {
        return colorFormat + "|" + depth + "|" + width + "x" + height + "|" + owner;
    }
}
