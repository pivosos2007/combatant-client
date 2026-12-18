/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

/**
 * Spatial filter on the alpha coverage of a complete isolated UI source. Spread is a
 * separable rectangular morphology (positive dilation, negative erosion), followed by
 * a separable Gaussian with nominal three-sigma support. Both use a transparent border.
 * This is a coverage operation, not a shadow, color blur or emission specification.
 *
 * @param radius Gaussian support in logical UI units, nonnegative
 * @param spread signed morphology support in logical UI units
 */
public record UiCoverageFilter(float radius, float spread) {
    /** Current direct kernel limit, in physical pixels per axis; larger requests fail explicitly. */
    public static final int MAX_DIRECT_SUPPORT = 32;

    public UiCoverageFilter {
        if (!Float.isFinite(radius) || radius < 0f || !Float.isFinite(spread))
            throw new IllegalArgumentException("Invalid coverage filter radius or spread");
    }

    /** Converts logical support using the actual target and viewport, never a caller-selected resolution. */
    public PixelSupport resolve(int width, int height, float logicalWidth, float logicalHeight) {
        if (width <= 0 || height <= 0 || !Float.isFinite(logicalWidth) || !Float.isFinite(logicalHeight)
                || logicalWidth <= 0f || logicalHeight <= 0f)
            throw new IllegalArgumentException("Invalid coverage filter extent");
        double sx = width / (double) logicalWidth;
        double sy = height / (double) logicalHeight;
        return new PixelSupport(checked(radius * sx), checked(radius * sy),
                checked(spread * sx), checked(spread * sy));
    }

    private static float checked(double support) {
        if (!Double.isFinite(support) || Math.abs(support) > MAX_DIRECT_SUPPORT)
            throw new IllegalArgumentException("Coverage filter exceeds direct kernel support: " + support);
        return (float) support;
    }

    /** Resolved physical support; no GPU resources or frame state are retained. */
    public record PixelSupport(float radiusX, float radiusY, float spreadX, float spreadY) {
        public PixelSupport {
            checked(radiusX); checked(radiusY); checked(spreadX); checked(spreadY);
            if (radiusX < 0f || radiusY < 0f)
                throw new IllegalArgumentException("Negative Gaussian radius");
        }

        public boolean identity() {
            return radiusX == 0f && radiusY == 0f && spreadX == 0f && spreadY == 0f;
        }
    }
}
