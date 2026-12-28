/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

/**
 * Explicit per-effect resolution tier and reconstruction contract. Reduced tiers use
 * ceil-divided extents so the reduced target always covers the complete source rectangle;
 * radii converted with {@link #scaledRadius} keep their physical-pixel meaning.
 */
public record EffectResolutionPolicy(Scale scale, Reconstruction reconstruction) {
    public static final EffectResolutionPolicy FULL = new EffectResolutionPolicy(Scale.FULL, Reconstruction.NONE);

    public EffectResolutionPolicy {
        if (scale == null) throw new IllegalArgumentException("Effect resolution scale is required");
        if (reconstruction == null) throw new IllegalArgumentException("Effect reconstruction is required");
        if (scale == Scale.FULL && reconstruction != Reconstruction.NONE) {
            throw new IllegalArgumentException("Full-resolution effects do not reconstruct");
        }
        if (scale != Scale.FULL && reconstruction == Reconstruction.NONE) {
            throw new IllegalArgumentException("Reduced effects require an explicit reconstruction mode");
        }
    }

    public enum Scale {
        FULL(1), HALF(2), QUARTER(4), EIGHTH(8);

        private final int divisor;

        Scale(int divisor) {
            this.divisor = divisor;
        }

        public int divisor() {
            return divisor;
        }
    }

    public enum Reconstruction {
        NONE,
        LINEAR,
        DEPTH_AWARE_BILINEAR
    }

    public int reducedExtent(int fullExtent) {
        if (fullExtent <= 0) throw new IllegalArgumentException("Extent must be positive");
        long reduced = ((long) fullExtent + scale.divisor() - 1L) / scale.divisor();
        return (int) Math.max(1L, reduced);
    }

    public float reducedScale(int fullExtent, int reducedExtent) {
        validateExtents(fullExtent, reducedExtent);
        return (float) ((double) reducedExtent / fullExtent);
    }

    public float scaledRadius(float fullRadiusPixels, int fullExtent, int reducedExtent) {
        if (!Float.isFinite(fullRadiusPixels) || fullRadiusPixels < 0f) {
            throw new IllegalArgumentException("Radius must be finite and nonnegative");
        }
        validateExtents(fullExtent, reducedExtent);
        return (float) ((double) fullRadiusPixels * reducedExtent / fullExtent);
    }

    public boolean depthAware() {
        return reconstruction == Reconstruction.DEPTH_AWARE_BILINEAR;
    }

    private static void validateExtents(int fullExtent, int reducedExtent) {
        if (fullExtent <= 0 || reducedExtent <= 0 || reducedExtent > fullExtent) {
            throw new IllegalArgumentException("Invalid full/reduced extent");
        }
    }
}
