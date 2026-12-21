/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.driver;

import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

/** First-order exponential response with a positive rate in inverse seconds. */
public record ExponentialDriver(double rate) {
    public ExponentialDriver {
        if (!Double.isFinite(rate) || rate < 1e-6 || rate > 1e6) {
            throw new IllegalArgumentException("Exponential rate outside [1e-6, 1e6] s^-1");
        }
    }

    public static ExponentialDriver fromHalfLife(double seconds) {
        return new ExponentialDriver(Math.log(2.0) / seconds);
    }

    /** Remaining fraction after a nonnegative elapsed duration. */
    public double remaining(long elapsedNanos) {
        return Math.exp(-exponent(elapsedNanos));
    }

    /** Travelled fraction; retains precision for very short durations. */
    public double travelled(long elapsedNanos) {
        return -Math.expm1(-exponent(elapsedNanos));
    }

    /**
     * Direct visual response with float coefficient rounding and IEEE propagation.
     * The caller supplies its visual step; retained playback uses travelled(long).
     */
    public static float travelledVisualIeee(float rate, float deltaSeconds) {
        float exponent = -Math.max(0f, rate) * Math.max(0f, deltaSeconds);
        return ScalarInterpolation.clampUnitIeee(1f - (float) Math.exp(exponent));
    }

    private double exponent(long elapsedNanos) {
        if (elapsedNanos < 0L) throw new IllegalArgumentException("Negative exponential elapsed time");
        return rate * (elapsedNanos * 1e-9);
    }
}
