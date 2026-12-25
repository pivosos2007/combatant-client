/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import combatant.client.runtime.animation.driver.ExponentialDriver;

import java.util.Objects;

/** Immutable first-order scalar trajectory. Decay integrates an exponentially falling velocity. */
public final class ScalarExponential {
    public enum Mode { SMOOTHING, DECAY }

    private final ExponentialDriver driver;
    private final Mode mode;
    private final double from, target, displacement, initialVelocity;

    private ScalarExponential(ExponentialDriver driver, Mode mode, double from,
                              double target, double displacement, double initialVelocity) {
        this.driver = Objects.requireNonNull(driver);
        this.mode = mode;
        if (!Double.isFinite(from) || !Double.isFinite(target) || !Double.isFinite(displacement)
                || !Double.isFinite(initialVelocity)) {
            throw new IllegalArgumentException("Non-finite exponential trajectory");
        }
        this.from = from;
        this.target = target;
        this.displacement = displacement;
        this.initialVelocity = initialVelocity;
    }

    /** The initial velocity is determined by the target and rate, not independently specified. */
    public static ScalarExponential smoothing(ExponentialDriver driver, double from, double target) {
        double displacement = target - from;
        return new ScalarExponential(driver, Mode.SMOOTHING, from, target, displacement,
                displacement * driver.rate());
    }

    /** Velocity is in value units/s; the asymptote is from + velocity/rate. */
    public static ScalarExponential decay(ExponentialDriver driver, double from, double velocity) {
        double displacement = velocity / driver.rate();
        return new ScalarExponential(driver, Mode.DECAY, from, from + displacement, displacement, velocity);
    }

    public ExponentialDriver driver() { return driver; }
    public Mode mode() { return mode; }
    public double from() { return from; }
    public double target() { return target; }
    public double initialVelocity() { return initialVelocity; }

    /** Writes position and velocity in two consecutive caller-owned double slots. */
    public void sample(long elapsedNanos, double[] output, int offset) {
        Objects.checkFromIndexSize(offset, 2, output.length);
        double remaining = driver.remaining(elapsedNanos);
        // Evaluate near the nearer endpoint to avoid cancellation at either end.
        double position = elapsedNanos == 0L ? from : remaining > 0.5
                ? from + displacement * driver.travelled(elapsedNanos)
                : target - displacement * remaining;
        double velocity = initialVelocity * remaining;
        if (!Double.isFinite(position) || !Double.isFinite(velocity)) {
            throw new IllegalArgumentException("Exponential sample outside finite range");
        }
        output[offset] = position;
        output[offset + 1] = velocity;
    }

    /** Both remaining displacement and speed must stay within positive finite tolerances. */
    public boolean canSettle(long elapsedNanos, double positionTolerance, double velocityTolerance) {
        if (!Double.isFinite(positionTolerance) || positionTolerance <= 0.0
                || !Double.isFinite(velocityTolerance) || velocityTolerance <= 0.0) {
            throw new IllegalArgumentException("Invalid exponential settling tolerance");
        }
        double remaining = driver.remaining(elapsedNanos);
        return Math.abs(displacement) * remaining <= positionTolerance
                && Math.abs(initialVelocity) * remaining <= velocityTolerance;
    }
}
