/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import java.util.Objects;

/**
 * Blur of an isolated display-color surface, not of its backdrop. Both immutable
 * programs evaluate in shared top-left logical target space. Radius selects the
 * local filter kernel; strength selects the interpolation with original premultiplied RGBA.
 * Neither program independently multiplies geometry coverage.
 *
 * @param radiusPx nominal three-sigma Gaussian support in logical pixels at field value one
 * @param radiusProgram scalar radius multiplier in [0, 1]
 * @param strength scalar maximum interpolation strength in [0, 1]
 * @param strengthProgram scalar strength multiplier in [0, 1]
 */
public record UiContentBlur(float radiusPx, UiCoverageProgram radiusProgram, float strength,
                            UiCoverageProgram strengthProgram) {
    public UiContentBlur {
        Objects.requireNonNull(radiusProgram, "radius program");
        Objects.requireNonNull(strengthProgram, "strength program");
        if (!Float.isFinite(radiusPx) || radiusPx < 0f || !Float.isFinite(strength)
                || strength < 0f || strength > 1f)
            throw new IllegalArgumentException("Invalid content blur parameters");
    }

    /** Creates a blur with one radius field and spatially constant strength. */
    public UiContentBlur(float radiusPx, UiCoverageField radiusField, float strength) {
        this(radiusPx, UiCoverageProgram.of(radiusField), strength, UiCoverageProgram.FULL);
    }

    /** Creates a blur with a composed radius and spatially constant strength. */
    public UiContentBlur(float radiusPx, UiCoverageProgram radiusProgram, float strength) {
        this(radiusPx, radiusProgram, strength, UiCoverageProgram.FULL);
    }

    /** Creates a spatially constant blur without a separate radius authoring model. */
    public static UiContentBlur uniform(float radiusPx, float strength) {
        return new UiContentBlur(radiusPx, UiCoverageProgram.FULL, strength, UiCoverageProgram.FULL);
    }

    /** @return whether the blur may alter the source; false never suppresses the source itself */
    public boolean active() { return maximumRadius() > 0f && strength * maximum(strengthProgram) > 0f; }

    /** @return conservative upper bound of the authored radius in logical pixels */
    public float maximumRadius() { return radiusPx * radiusCeiling(); }

    /** @return conservative upper bound of the radius program, in [0, 1] */
    public float radiusCeiling() { return maximum(radiusProgram); }

    /** @return whether interval evaluation proves the radius is spatially constant */
    public boolean constant() { return constantInterval(radiusProgram); }

    /** @return whether interval evaluation proves the strength is spatially constant */
    public boolean strengthConstant() { return strength == 0f || constantInterval(strengthProgram); }

    /**
     * Returns the effective interpolation weight for a proven constant strength.
     * @throws IllegalStateException if strength is not proven constant
     */
    public float constantStrength() {
        if (strength == 0f) return 0f;
        if (!constantInterval(strengthProgram)) throw new IllegalStateException("Spatially varying blur strength");
        return strength * maximum(strengthProgram);
    }

    /** Independent interval propagation over the same ordered fold as the shared evaluator.
     * Correlations between fields are not assumed: bounds may overestimate reachable values.
     */
    private static float maximum(UiCoverageProgram program) {
        float low = 0f;
        float high = 0f;
        for (var term : program.terms()) {
            var field = term.field();
            float termLow = Math.min(field.from(), field.to());
            float termHigh = Math.max(field.from(), field.to());
            switch (term.combine()) {
                case REPLACE -> { low = termLow; high = termHigh; }
                case INTERSECTION -> { low = Math.min(low, termLow); high = Math.min(high, termHigh); }
                case UNION -> { low = Math.max(low, termLow); high = Math.max(high, termHigh); }
                case MULTIPLY -> { low *= termLow; high *= termHigh; }
                case DIFFERENCE -> { low = Math.min(low, 1f - termHigh); high = Math.min(high, 1f - termLow); }
            }
        }
        return high;
    }

    private static boolean constantInterval(UiCoverageProgram program) {
        float low = 0f;
        float high = 0f;
        for (var term : program.terms()) {
            var field = term.field();
            float termLow = Math.min(field.from(), field.to());
            float termHigh = Math.max(field.from(), field.to());
            switch (term.combine()) {
                case REPLACE -> { low = termLow; high = termHigh; }
                case INTERSECTION -> { low = Math.min(low, termLow); high = Math.min(high, termHigh); }
                case UNION -> { low = Math.max(low, termLow); high = Math.max(high, termHigh); }
                case MULTIPLY -> { low *= termLow; high *= termHigh; }
                case DIFFERENCE -> { low = Math.min(low, 1f - termHigh); high = Math.min(high, 1f - termLow); }
            }
        }
        return low == high;
    }

    /**
     * Resolves the maximum support separately for each physical axis. The retained logical
     * extent also defines field evaluation and must remain unchanged through source recording.
     * @param width target width in physical pixels
     * @param height target height in physical pixels
     * @param logicalWidth target width in logical pixels
     * @param logicalHeight target height in logical pixels
     * @return detached execution parameters with the shared filter's support validation
     */
    public Resolved resolve(int width, int height, float logicalWidth, float logicalHeight) {
        return new Resolved(UiCoverageFilter.resolveSupport(maximumRadius(), 0f,
                width, height, logicalWidth, logicalHeight), logicalWidth, logicalHeight);
    }

    /** Physical support and logical field extent for one viewport. */
    public record Resolved(UiCoverageFilter.PixelSupport support, float logicalWidth, float logicalHeight) {}

    /**
     * Returns the interpolation coordinate for the four nominal levels (0, 1/4, 1/2, 1).
     * Interpolation uses variance rather than radius, preserving the target second moment
     * for ideal Gaussian levels. Actual reduced-grid filtering and mixtures are approximations.
     * @param fraction requested support relative to the maximum, in [0, 1]
     * @return level coordinate in [0, 3]; integer values select a single level
     */
    public static float levelCoordinate(float fraction) {
        if (!Float.isFinite(fraction) || fraction < 0f || fraction > 1f)
            throw new IllegalArgumentException("Invalid relative blur support");
        float variance = fraction * fraction;
        if (fraction <= 0.25f) return variance * 16f;
        if (fraction <= 0.5f) return 1f + (variance - 0.0625f) / 0.1875f;
        return 2f + (variance - 0.25f) / 0.75f;
    }
}
