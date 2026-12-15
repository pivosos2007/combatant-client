/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;

/**
 * Describes logical identity, requested lifetime and physical compatibility of a render target.
 *
 * <p>The current single-sample and MSAA frame pools accept only FRAME lifetime.
 * Physical reuse in those pools requires frame-fence completion, not just a
 * matching compatibility key. The descriptor does not establish backend support.
 *
 * @param logicalName logical target name; null or blank becomes {@code combatant-transient}
 * @param width width in pixels, clamped to at least one
 * @param height height in pixels, clamped to at least one
 * @param depth whether a depth attachment is required
 * @param colorFormat requested color format; null selects RGBA8_UNORM
 * @param samples requested sample count, clamped to at least one
 * @param lifetime requested logical lifetime; null selects PASS
 * @param owner owner label; null or blank becomes {@code unknown}
 */
public record TransientTargetDescriptor(
        String logicalName,
        int width,
        int height,
        boolean depth,
        GpuFormat colorFormat,
        int samples,
        Lifetime lifetime,
        String owner
) {
    /**
     * Requested lifetime boundary; selection alone does not implement reclamation.
     */
    public enum Lifetime {
        /**
         * Pass-scoped request; not accepted by the current frame pools.
         */
        PASS,
        /**
         * Submission-scoped request; not accepted by the current frame pools.
         */
        SUBMISSION,
        /**
         * Frame-scoped request, admitted by the current frame pools subject to compatibility.
         */
        FRAME
    }

    public TransientTargetDescriptor {
        logicalName = logicalName == null || logicalName.isBlank() ? "combatant-transient" : logicalName;
        width = Math.max(1, width);
        height = Math.max(1, height);
        colorFormat = colorFormat != null ? colorFormat : GpuFormat.RGBA8_UNORM;
        samples = Math.max(1, samples);
        lifetime = lifetime != null ? lifetime : Lifetime.PASS;
        owner = owner == null || owner.isBlank() ? "unknown" : owner;
    }

    /**
     * Creates a frame-scoped, single-sample RGBA8_UNORM descriptor.
     *
     * @param logicalName logical target name
     * @param width width in pixels
     * @param height height in pixels
     * @param depth whether to request a depth attachment
     * @param owner owner label
     * @return the normalized descriptor
     */
    public static TransientTargetDescriptor frame(String logicalName,
                                                    int width,
                                                    int height,
                                                    boolean depth,
                                                    String owner) {
        return new TransientTargetDescriptor(
                logicalName, width, height, depth, GpuFormat.RGBA8_UNORM, 1, Lifetime.FRAME, owner
        );
    }

    /**
     * Returns the lookup key for a live logical target, independent of physical
     * requirements. Neither component is escaped.
     *
     * @return the delimited owner and logical name
     */
    public String logicalKey() {
        return owner + "|" + logicalName;
    }

    /**
     * Returns the physical reuse key, independent of name, owner and lifetime.
     *
     * @return the delimited format, depth, sample count and pixel extent
     */
    public String compatibilityKey() {
        return colorFormat + "|" + depth + "|" + samples + "|" + width + "x" + height;
    }
}
