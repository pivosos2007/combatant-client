/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.blit;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IMsaaTexture;

/**
 * Describes a texture transfer without acquiring or releasing either view.
 * The request retains the supplied references. The caller must supply valid live textures,
 * matching sample counts for the actual resources, and in-bounds regions for submission;
 * construction does not validate these conditions.
 *
 * @param source the borrowed source view, or {@code null} for a no-op classification
 * @param destination the borrowed destination view, or {@code null} for a no-op classification
 * @param sourceRegion the source rectangle in texels at the selected mip level
 * @param destinationRegion the destination rectangle in texels at the selected mip level
 * @param sourceSamples the declared source sample count, clamped to at least one
 * @param destinationSamples the declared destination sample count, clamped to at least one
 * @param filter the requested filter; {@code null} selects nearest filtering
 * @param materialConversion whether a material-dependent conversion is required
 */
public record RhiCopyRequest(
        GpuTextureView source,
        GpuTextureView destination,
        Region sourceRegion,
        Region destinationRegion,
        int sourceSamples,
        int destinationSamples,
        Filter filter,
        boolean materialConversion
) {
    /** Requested sampling policy; linear filtering excludes the exact-copy classification. */
    public enum Filter { NEAREST, LINEAR }

    /**
     * A rectangle in texel coordinates; offsets are retained without validation.
     *
     * @param x horizontal offset
     * @param y vertical offset
     * @param width extent along x, clamped to zero if negative
     * @param height extent along y, clamped to zero if negative
     */
    public record Region(int x, int y, int width, int height) {
        public Region {
            width = Math.max(0, width);
            height = Math.max(0, height);
        }
    }

    public RhiCopyRequest {
        sourceSamples = Math.max(1, sourceSamples);
        destinationSamples = Math.max(1, destinationSamples);
        filter = filter != null ? filter : Filter.NEAREST;
    }

    /**
     * Describes a nearest-filtered transfer between the full base levels of the supplied views.
     * The two extents are read independently, so differently sized views still request scaling.
     *
     * @param source the source view, or {@code null} for a zero-sized source region
     * @param destination the destination view, or {@code null} for a zero-sized destination region
     * @return the request with sample counts inferred from the texture mixin and no material conversion
     */
    public static RhiCopyRequest exact(GpuTextureView source, GpuTextureView destination) {
        int sourceWidth = source != null ? source.getWidth(0) : 0;
        int sourceHeight = source != null ? source.getHeight(0) : 0;
        int destinationWidth = destination != null ? destination.getWidth(0) : 0;
        int destinationHeight = destination != null ? destination.getHeight(0) : 0;
        return new RhiCopyRequest(
                source,
                destination,
                new Region(0, 0, sourceWidth, sourceHeight),
                new Region(0, 0, destinationWidth, destinationHeight),
                samples(source),
                samples(destination),
                Filter.NEAREST,
                false
        );
    }

    /** Returns the reported MSAA sample count, or one when the texture exposes no active MSAA state. */
    private static int samples(GpuTextureView view) {
        return view != null && view.texture() instanceof IMsaaTexture msaa && msaa.combatant$isMsaa()
                ? Math.max(1, msaa.combatant$getSamples()) : 1;
    }

    /**
     * Tests whether both supplied rectangles have different extents.
     *
     * @return {@code true} for a width or height mismatch; {@code false} if either rectangle is absent
     */
    public boolean scales() {
        return sourceRegion != null && destinationRegion != null
                && (sourceRegion.width != destinationRegion.width || sourceRegion.height != destinationRegion.height);
    }

    /**
     * Compares the formats of the underlying textures by identity.
     *
     * @return {@code true} for equal format identities when both views and textures exist
     */
    public boolean sameFormat() {
        return source != null && destination != null
                && source.texture() != null && destination.texture() != null
                && source.texture().getFormat() == destination.texture().getFormat();
    }
}
