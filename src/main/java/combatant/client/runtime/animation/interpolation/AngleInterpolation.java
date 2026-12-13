/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.interpolation;

/** Shortest-arc interpolation in radians, with canonical output in [-pi, pi). */
public final class AngleInterpolation {
    private static final double TURN = 2.0 * Math.PI;

    private AngleInterpolation() { }

    public static double normalize(double radians) {
        double angle = Math.IEEEremainder(ScalarInterpolation.requireFinite(radians), TURN);
        return angle >= Math.PI ? angle - TURN : angle == 0.0 ? 0.0 : angle;
    }

    /** Exactly opposite directions choose the negative half turn. */
    public static double shortestDelta(double from, double to) {
        return normalize(normalize(to) - normalize(from));
    }

    public static double lerpClamped(double from, double to, double progress) {
        return lerp(from, to, ScalarInterpolation.clampProgress(progress));
    }

    /** Extrapolates along the selected arc before wrapping; rejects a non-finite intermediate. */
    public static double lerp(double from, double to, double progress) {
        double start = normalize(from);
        double end = normalize(to);
        ScalarInterpolation.requireFinite(progress);
        if (progress == 0.0) return start;
        if (progress == 1.0) return end;
        return normalize(Math.fma(normalize(end - start), progress, start));
    }
}
