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
 * Wide Gaussian support is approximated on a reduced grid independently per axis;
 * spread is evaluated at full resolution in bounded windows.
 * This is a coverage operation, not a shadow, color blur or emission specification.
 *
 * @param radius Gaussian support in logical UI units, nonnegative
 * @param spread signed morphology support in logical UI units
 */
public record UiCoverageFilter(float radius, float spread) {
    /** Full-resolution Gaussian threshold and maximum support of one morphology pass. */
    public static final int MAX_DIRECT_SUPPORT = 32;
    /** Maximum Gaussian support in physical pixels per axis, including multiscale requests. */
    public static final int MAX_PHYSICAL_RADIUS = 1024;
    /** Maximum absolute spread in physical pixels per axis (at most eight morphology passes). */
    public static final int MAX_PHYSICAL_SPREAD = 256;

    public UiCoverageFilter {
        if (!Float.isFinite(radius) || radius < 0f || !Float.isFinite(spread))
            throw new IllegalArgumentException("Invalid coverage filter radius or spread");
    }

    /** Converts logical support using the actual target and viewport, never a caller-selected resolution. */
    public PixelSupport resolve(int width, int height, float logicalWidth, float logicalHeight) {
        return resolveSupport(radius, spread, width, height, logicalWidth, logicalHeight);
    }

    /**
     * Allocation-free support resolver shared with callers that already hold a validated radius
     * and spread but would otherwise construct a temporary filter record.
     */
    public static PixelSupport resolveSupport(float radius, float spread,
                                             int width, int height,
                                             float logicalWidth, float logicalHeight) {
        if (!Float.isFinite(radius) || radius < 0f || !Float.isFinite(spread))
            throw new IllegalArgumentException("Invalid coverage filter radius or spread");
        if (width <= 0 || height <= 0 || !Float.isFinite(logicalWidth) || !Float.isFinite(logicalHeight)
                || logicalWidth <= 0f || logicalHeight <= 0f)
            throw new IllegalArgumentException("Invalid coverage filter extent");
        double sx = width / (double) logicalWidth;
        double sy = height / (double) logicalHeight;
        return new PixelSupport(checked(radius * sx, MAX_PHYSICAL_RADIUS), checked(radius * sy, MAX_PHYSICAL_RADIUS),
                checked(spread * sx, MAX_PHYSICAL_SPREAD), checked(spread * sy, MAX_PHYSICAL_SPREAD));
    }

    /** Writes the four resolved support components directly into caller-owned storage. */
    public static void resolveSupport(float radius, float spread,
                                      int width, int height,
                                      float logicalWidth, float logicalHeight,
                                      float[] out, int offset) {
        if (!Float.isFinite(radius) || radius < 0f || !Float.isFinite(spread))
            throw new IllegalArgumentException("Invalid coverage filter radius or spread");
        if (width <= 0 || height <= 0 || !Float.isFinite(logicalWidth) || !Float.isFinite(logicalHeight)
                || logicalWidth <= 0f || logicalHeight <= 0f)
            throw new IllegalArgumentException("Invalid coverage filter extent");
        double sx = width / (double) logicalWidth;
        double sy = height / (double) logicalHeight;
        out[offset] = checked(radius * sx, MAX_PHYSICAL_RADIUS);
        out[offset + 1] = checked(radius * sy, MAX_PHYSICAL_RADIUS);
        out[offset + 2] = checked(spread * sx, MAX_PHYSICAL_SPREAD);
        out[offset + 3] = checked(spread * sy, MAX_PHYSICAL_SPREAD);
    }

    private static float checked(double support, int limit) {
        if (!Double.isFinite(support) || Math.abs(support) > limit)
            throw new IllegalArgumentException("Coverage filter support " + support + " exceeds " + limit + " physical pixels");
        return (float) support;
    }

    /**
     * Resolved physical support; no GPU resources or frame state are retained.
     * @param radiusX horizontal Gaussian support, in [0, 1024] pixels
     * @param radiusY vertical Gaussian support, in [0, 1024] pixels
     * @param spreadX signed horizontal morphology support, in [-256, 256] pixels
     * @param spreadY signed vertical morphology support, in [-256, 256] pixels
     */
    public record PixelSupport(float radiusX, float radiusY, float spreadX, float spreadY) {
        public PixelSupport {
            checked(radiusX, MAX_PHYSICAL_RADIUS); checked(radiusY, MAX_PHYSICAL_RADIUS);
            checked(spreadX, MAX_PHYSICAL_SPREAD); checked(spreadY, MAX_PHYSICAL_SPREAD);
            if (radiusX < 0f || radiusY < 0f)
                throw new IllegalArgumentException("Negative Gaussian radius");
        }

        public boolean identity() {
            return radiusX == 0f && radiusY == 0f && spreadX == 0f && spreadY == 0f;
        }
    }
}
