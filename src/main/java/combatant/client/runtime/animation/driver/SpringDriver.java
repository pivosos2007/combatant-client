/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.driver;

import java.util.Objects;

/**
 * Analytic solution of x'' + 2*zeta*omega*x' + omega^2*x = 0, with x relative
 * to a fixed target. Frequency is in radians per second and velocity in value units per second.
 * Immutable coefficients are shared independently of the initial state.
 */
public final class SpringDriver {
    public static final double MIN_ANGULAR_FREQUENCY = 1e-6;
    public static final double MAX_ANGULAR_FREQUENCY = 1e6;
    public static final double MAX_DAMPING_RATIO = 1e6;

    private final double omega, ratio, decay, oscillation, slowRoot, fastRoot;

    /**
     * Admits finite frequencies in [1e-6, 1e6] rad/s and damping ratios in [0, 1e6].
     * Zero damping is supported but cannot settle unless the state is already at rest.
     */
    public SpringDriver(double angularFrequency, double dampingRatio) {
        if (!Double.isFinite(angularFrequency) || angularFrequency < MIN_ANGULAR_FREQUENCY
                || angularFrequency > MAX_ANGULAR_FREQUENCY || !Double.isFinite(dampingRatio)
                || dampingRatio < 0.0 || dampingRatio > MAX_DAMPING_RATIO) {
            throw new IllegalArgumentException("Spring coefficients outside supported range");
        }
        omega = angularFrequency;
        ratio = dampingRatio;
        decay = omega * ratio;
        if (ratio < 1.0) {
            oscillation = omega * Math.sqrt((1.0 - ratio) * (1.0 + ratio));
            slowRoot = fastRoot = -decay;
        } else if (ratio > 1.0) {
            double sum = ratio + Math.sqrt((ratio - 1.0) * (ratio + 1.0));
            // Avoid subtracting nearly equal large roots for strongly overdamped springs.
            slowRoot = -omega / sum;
            fastRoot = -omega * sum;
            oscillation = 0.0;
        } else {
            slowRoot = fastRoot = -omega;
            oscillation = 0.0;
        }
    }

    public double angularFrequency() { return omega; }
    public double dampingRatio() { return ratio; }

    /** Validates the initial state and its derived coefficients before admission. */
    public void validateState(double position, double target, double velocity) {
        requireFinite(position);
        requireFinite(target);
        requireFinite(velocity);
        double x = requireFinite(position - target);
        if (ratio > 1.0) {
            requireFinite(velocity - slowRoot * x);
        } else {
            requireFinite(velocity + decay * x);
            requireFinite(decay * velocity + omega * omega * x);
        }
    }

    /**
     * Samples position and velocity into two consecutive caller-owned double slots.
     * Elapsed time is nonnegative nanoseconds from the initial state. No allocation,
     * clock reads or mutation of the definition occur on the successful path.
     * On invalid input or unrepresentable output neither destination slot is written.
     */
    public void sample(double position, double target, double velocity, long elapsedNanos,
                       double[] output, int offset) {
        Objects.checkFromIndexSize(offset, 2, output.length);
        validateState(position, target, velocity);
        if (elapsedNanos < 0) throw new IllegalArgumentException("Negative spring elapsed time");
        if (elapsedNanos == 0L) {
            output[offset] = position;
            output[offset + 1] = velocity;
            return;
        }
        double t = elapsedNanos * 1e-9;
        double x = position - target;
        double nextX, nextVelocity;
        if (ratio > 1.0) {
            double slowExp = Math.exp(slowRoot * t);
            double fastExp = Math.exp(fastRoot * t);
            double separation = slowRoot - fastRoot;
            // (exp(slow*t) - exp(fast*t)) / separation, stable near a repeated root.
            double b = slowExp * (-Math.expm1(-separation * t) / separation);
            double c = velocity - slowRoot * x;
            nextX = x * slowExp + c * b;
            nextVelocity = slowRoot * nextX + c * fastExp;
        } else {
            double envelope = Math.exp(-decay * t);
            double a, b;
            if (ratio == 1.0) {
                a = envelope;
                b = envelope * t;
            } else {
                double phase = oscillation * t;
                a = envelope * Math.cos(phase);
                b = envelope * (Math.sin(phase) / oscillation);
            }
            nextX = x * a + (velocity + decay * x) * b;
            nextVelocity = velocity * a - (decay * velocity + omega * omega * x) * b;
        }
        double nextPosition = requireFinite(target + nextX);
        requireFinite(nextVelocity);
        output[offset] = nextPosition;
        output[offset + 1] = nextVelocity;
    }

    /**
     * A conservative future envelope, not an instantaneous threshold crossing.
     * True permits snapping both outputs to target/zero without later leaving either tolerance.
     * False can persist after the actual motion is within tolerance.
     */
    public boolean canSettle(double position, double target, double velocity, long elapsedNanos,
                             double positionTolerance, double velocityTolerance) {
        validateState(position, target, velocity);
        if (elapsedNanos < 0 || !Double.isFinite(positionTolerance) || positionTolerance <= 0.0
                || !Double.isFinite(velocityTolerance) || velocityTolerance <= 0.0) {
            throw new IllegalArgumentException("Invalid spring settling parameters");
        }
        double x = position - target;
        if (x == 0.0 && velocity == 0.0) return true;
        if (ratio == 0.0) return false;
        double rate = -slowRoot;
        if (rate == 0.0) return false;
        double logE = -0.5 * rate * (elapsedNanos * 1e-9);
        // For all u >= t: u*exp(-rate*u) <= 2/(euler*rate)*exp(-rate*t/2).
        // Compare each positive term to tolerance/termCount in log space so neither
        // extreme tolerances nor exponential underflow can cause a premature settle.
        double logRate = Math.log(rate);
        double logLinear = logE + Math.log(2.0) - 1.0 - logRate;
        double pLimit = Math.log(positionTolerance) - Math.log(2.0);
        if (ratio > 1.0) {
            double c = velocity - slowRoot * x;
            double vLimit = Math.log(velocityTolerance) - Math.log(3.0);
            return within(x, logE, pLimit) && within(c, logLinear, pLimit)
                    && within(x, logRate + logE, vLimit)
                    && within(c, logRate + logLinear, vLimit)
                    && within(c, logE, vLimit);
        }
        double vLimit = Math.log(velocityTolerance) - Math.log(2.0);
        return within(x, logE, pLimit) && within(velocity + decay * x, logLinear, pLimit)
                && within(velocity, logE, vLimit)
                && within(decay * velocity + omega * omega * x, logLinear, vLimit);
    }

    private static boolean within(double value, double logScale, double logLimit) {
        return value == 0.0 || Math.log(Math.abs(value)) + logScale <= logLimit;
    }

    private static double requireFinite(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite spring state or output");
        return value;
    }
}
