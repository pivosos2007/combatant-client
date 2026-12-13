/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.interpolation;

/** Finite primitive interpolation, with explicit admission of extrapolation. */
public final class ScalarInterpolation {
    private ScalarInterpolation() { }

    public static float lerpClamped(float from, float to, double progress) {
        return lerp(from, to, clampProgress(progress));
    }

    public static double lerpClamped(double from, double to, double progress) {
        return lerp(from, to, clampProgress(progress));
    }

    /** @throws IllegalArgumentException for non-finite inputs or a result outside the finite float range */
    public static float lerp(float from, float to, double progress) {
        return finiteFloat(lerp((double) from, (double) to, progress));
    }

    /** @throws IllegalArgumentException for non-finite inputs or a non-finite result */
    public static double lerp(double from, double to, double progress) {
        requireFinite(from);
        requireFinite(to);
        requireFinite(progress);
        if (progress == 0.0) return from;
        if (progress == 1.0) return to;
        if (from == to) return from;
        double result = Math.copySign(1.0, from) == Math.copySign(1.0, to)
                ? Math.fma(to - from, progress, from)
                : Math.fma(to, progress, from * (1.0 - progress));
        return requireFinite(result);
    }

    /**
     * Clamped interpolation in the input's native arithmetic precision. Unlike the
     * finite interpolation methods, this preserves the rounding and IEEE non-finite
     * propagation of a per-step coefficient. It is not a time-constant response.
     */
    public static float lerpClampedNativePrecision(float from, float to, float progress) {
        return from + (to - from) * clampUnitIeee(progress);
    }

    /** Double-precision counterpart of the native-precision coefficient interpolation. */
    public static double lerpClampedNativePrecision(double from, double to, double progress) {
        return from + (to - from) * clampIeee(progress, 0.0, 1.0);
    }

    /** Direct coefficient step at an explicitly supplied delta, preserving float arithmetic. */
    public static float stepByRateIeee(float value, float target, float deltaSeconds, float rate) {
        return lerpClampedNativePrecision(value, target, deltaSeconds * rate);
    }

    /** Snap within the inclusive tolerance, preserving IEEE comparison semantics. */
    public static float snapWithinIeee(float value, float target, float epsilon) {
        return Math.abs(value - target) <= Math.max(0f, epsilon) ? target : value;
    }

    /** Clamps to caller-supplied bounds with the native IEEE min/max semantics. */
    public static float clampIeee(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Double-precision counterpart; reversed bounds resolve to the lower argument. */
    public static double clampIeee(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Saturates a float to the unit interval, preserving NaN propagation. */
    public static float clampUnitIeee(float progress) {
        return clampIeee(progress, 0f, 1f);
    }

    static double clampProgress(double progress) {
        return Math.max(0.0, Math.min(1.0, requireFinite(progress)));
    }

    static double requireFinite(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite interpolation value");
        return value;
    }

    static float finiteFloat(double value) {
        if (!Double.isFinite(value) || Math.abs(value) > Float.MAX_VALUE) {
            throw new IllegalArgumentException("Interpolation result outside finite float range");
        }
        return (float) value;
    }
}
