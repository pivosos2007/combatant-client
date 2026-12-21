/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.easing;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable scalar curve over normalized progress. Definitions can be shared across
 * playback instances and threads. Sampling does not retain playback state.
 * Output is not clamped; step positions may jump at the initial endpoint.
 */
public sealed interface EasingCurve permits Easing, EasingCurve.Back, EasingCurve.Elastic,
        EasingCurve.CubicBezier, EasingCurve.Steps, EasingCurve.Sampled {
    /**
     * Samples finite progress, clamped to [0, 1].
     * @throws IllegalArgumentException if progress is non-finite
     */
    float apply(float progress);

    static float normalized(float progress) {
        if (!Float.isFinite(progress)) throw new IllegalArgumentException("Non-finite easing progress");
        return Math.max(0f, Math.min(1f, progress));
    }

    /** Back curve with an explicit finite non-negative overshoot coefficient. */
    record Back(Easing variant, float overshoot) implements EasingCurve {
        public Back {
            if (variant != Easing.IN_BACK && variant != Easing.OUT_BACK && variant != Easing.IN_OUT_BACK) {
                throw new IllegalArgumentException("Not a back easing: " + variant);
            }
            if (!Float.isFinite(overshoot) || overshoot < 0f) {
                throw new IllegalArgumentException("Invalid back overshoot");
            }
        }

        @Override public float apply(float progress) {
            return variant.applyBack(progress, overshoot);
        }
    }

    enum Direction { IN, OUT, IN_OUT }

    /**
     * Damped oscillatory easing. Period is measured in normalized progress of
     * one IN or OUT segment (half the full interval for IN_OUT).
     */
    final class Elastic implements EasingCurve {
        public static final Elastic IN_DEFAULT = new Elastic(Direction.IN, 1f, 0.3f);
        public static final Elastic OUT_DEFAULT = new Elastic(Direction.OUT, 1f, 0.3f);
        public static final Elastic IN_OUT_DEFAULT = new Elastic(Direction.IN_OUT, 1f, 0.45f);

        private final Direction direction;
        private final float amplitude;
        private final float period;
        private final double phase;
        private final double omega;

        public Elastic(Direction direction, float amplitude, float period) {
            this.direction = Objects.requireNonNull(direction, "direction");
            if (!Float.isFinite(amplitude) || amplitude < 1f || amplitude > Float.MAX_VALUE / 2f) {
                throw new IllegalArgumentException("Elastic amplitude outside [1, Float.MAX_VALUE / 2]");
            }
            if (!Float.isFinite(period) || period < 0.0001f || period > 10_000f) {
                throw new IllegalArgumentException("Elastic period outside [0.0001, 10000]");
            }
            this.amplitude = amplitude;
            this.period = period;
            phase = Math.asin(1.0 / amplitude);
            omega = 2.0 * Math.PI / period;
        }

        public Direction direction() { return direction; }
        public float amplitude() { return amplitude; }
        public float period() { return period; }

        @Override public boolean equals(Object other) {
            return this == other || (other instanceof Elastic elastic && direction == elastic.direction
                    && amplitude == elastic.amplitude && period == elastic.period);
        }

        @Override public int hashCode() {
            return 31 * (31 * direction.hashCode() + Float.hashCode(amplitude)) + Float.hashCode(period);
        }

        @Override public float apply(float progress) {
            double t = normalized(progress);
            if (t == 0.0 || t == 1.0) return (float) t;
            double result = switch (direction) {
                case IN -> 1.0 - out(1.0 - t);
                case OUT -> out(t);
                case IN_OUT -> t < 0.5
                        ? (1.0 - out(1.0 - 2.0 * t)) * 0.5
                        : (1.0 + out(2.0 * t - 1.0)) * 0.5;
            };
            return (float) result;
        }

        private double out(double t) {
            if (t == 0.0 || t == 1.0) return t;
            return 1.0 + amplitude * Math.pow(2.0, -10.0 * t) * Math.sin(omega * t - phase);
        }
    }

    /**
     * Cubic Bezier with fixed endpoints (0,0) and (1,1). X controls must be
     * in [0,1]; finite Y controls may overshoot. Sampling solves X for the
     * parameter before evaluating Y, including flat X derivatives.
     */
    record CubicBezier(float x1, float y1, float x2, float y2) implements EasingCurve {
        public CubicBezier {
            if (!Float.isFinite(x1) || x1 < 0f || x1 > 1f || !Float.isFinite(x2) || x2 < 0f || x2 > 1f
                    || !Float.isFinite(y1) || !Float.isFinite(y2)) {
                throw new IllegalArgumentException("Invalid cubic Bezier controls");
            }
        }

        @Override public float apply(float progress) {
            double x = normalized(progress);
            if (x == 0.0 || x == 1.0 || (x1 == y1 && x2 == y2)) return (float) x;
            double low = 0.0;
            double high = 1.0;
            // A relative parameter tolerance also covers subnormal float progress
            // and X curves with zero endpoint derivatives.
            for (int i = 0; i < 160; i++) {
                double t = low + (high - low) * 0.5;
                double at = coordinate(t, x1, x2);
                if (at == x || t == low || t == high) return (float) coordinate(t, y1, y2);
                if (at < x) low = t;
                else high = t;
                if (high - low <= 1e-8 * Math.min(t, 1.0 - t)) break;
            }
            return (float) coordinate(low + (high - low) * 0.5, y1, y2);
        }

        private static double coordinate(double t, double first, double second) {
            double u = 1.0 - t;
            return 3.0 * u * u * t * first + 3.0 * u * t * t * second + t * t * t;
        }
    }

    enum StepPosition { JUMP_START, JUMP_END, JUMP_NONE, JUMP_BOTH }

    /**
     * Right-continuous step easing for forward progress. JUMP_START and
     * JUMP_BOTH jump at progress zero; all positions return one at progress one.
     * JUMP_NONE requires at least two intervals. Left-limit sampling is a separate contract.
     */
    record Steps(int count, StepPosition position) implements EasingCurve {
        public Steps {
            Objects.requireNonNull(position, "position");
            if (count < 1 || (count == 1 && position == StepPosition.JUMP_NONE)) {
                throw new IllegalArgumentException("Invalid step count");
            }
        }

        @Override public float apply(float progress) {
            float t = normalized(progress);
            long step = (long) Math.floor((double) t * count);
            long jumps = count;
            switch (position) {
                case JUMP_START -> step++;
                case JUMP_END -> { }
                case JUMP_NONE -> jumps--;
                case JUMP_BOTH -> { step++; jumps++; }
            }
            return (float) ((double) Math.min(step, jumps) / jumps);
        }
    }

    /**
     * Uniformly spaced finite samples with exact endpoints 0 and 1 and linear
     * interpolation between them. The definition owns a detached copy; sampling
     * allocates no arrays and retains no external callbacks.
     */
    final class Sampled implements EasingCurve {
        public static final int MAX_SAMPLES = 65_537;
        private final float[] samples;
        private final int hash;

        public Sampled(float[] samples) {
            Objects.requireNonNull(samples, "samples");
            if (samples.length < 2 || samples.length > MAX_SAMPLES) {
                throw new IllegalArgumentException("Invalid sample count");
            }
            this.samples = samples.clone();
            for (float sample : this.samples) {
                if (!Float.isFinite(sample)) throw new IllegalArgumentException("Non-finite easing sample");
            }
            if (this.samples[0] != 0f || this.samples[this.samples.length - 1] != 1f) {
                throw new IllegalArgumentException("Sampled easing requires endpoints 0 and 1");
            }
            this.samples[0] = 0f;
            hash = Arrays.hashCode(this.samples);
        }

        public int size() { return samples.length; }

        /** Returns a detached definition copy for encoding or inspection. */
        public float[] copySamples() { return samples.clone(); }

        @Override public float apply(float progress) {
            float t = normalized(progress);
            if (t == 0f || t == 1f) return t;
            double index = (double) t * (samples.length - 1);
            int lower = (int) index;
            double fraction = index - lower;
            return (float) ((1.0 - fraction) * samples[lower] + fraction * samples[lower + 1]);
        }

        @Override public boolean equals(Object other) {
            return this == other || (other instanceof Sampled sampled && Arrays.equals(samples, sampled.samples));
        }

        @Override public int hashCode() { return hash; }
    }
}
