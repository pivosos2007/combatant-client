/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

/**
 * Resolution policy for one axis of a separable spatial filter. The other axis
 * retains its original extent. Sizes are reduced by ceil-halving; support is
 * converted using the actual size ratio rather than a nominal power of two.
 * The result is a sampling approximation for wide Gaussian kernels, not an
 * exact full-resolution convolution.
 */
public final class UiSpatialFilterScale {
    private UiSpatialFilterScale() {}

    /**
     * Selects the largest extent along the ceil-halving chain with at most
     * {@link UiCoverageFilter#MAX_DIRECT_SUPPORT} texels of nominal support.
     * A one-texel axis cannot be reduced further and keeps its remaining support.
     * @param extent original axis length in physical pixels
     * @param support nonnegative Gaussian support in physical pixels
     * @return reduced axis length, or the original extent for a direct filter
     * @throws IllegalArgumentException for an invalid extent or support
     */
    public static int reducedExtent(int extent, float support) {
        validate(extent, support);
        int reduced = extent;
        while (reduced > 1 && scaledSupport(extent, reduced, support) > UiCoverageFilter.MAX_DIRECT_SUPPORT)
            reduced = halfExtent(reduced);
        return reduced;
    }

    /** Returns the next positive ceil-halved extent without integer overflow. */
    public static int halfExtent(int extent) {
        if (extent <= 0) throw new IllegalArgumentException("Nonpositive filter extent");
        return extent / 2 + extent % 2;
    }

    /**
     * Converts support to the reduced texel grid while preserving nominal physical radius.
     * @param original original axis extent in pixels
     * @param reduced reduced axis extent, in [1, original]
     * @param support original Gaussian support in pixels
     * @return Gaussian support in reduced texels
     * @throws IllegalArgumentException for invalid support or extents
     */
    public static float scaledSupport(int original, int reduced, float support) {
        validate(original, support);
        if (reduced <= 0 || reduced > original) throw new IllegalArgumentException("Invalid reduced extent");
        return (float) ((double) support * reduced / original);
    }

    private static void validate(int extent, float support) {
        if (extent <= 0 || !Float.isFinite(support) || support < 0f || support > UiCoverageFilter.MAX_PHYSICAL_RADIUS)
            throw new IllegalArgumentException("Invalid Gaussian filter extent or support");
    }
}
