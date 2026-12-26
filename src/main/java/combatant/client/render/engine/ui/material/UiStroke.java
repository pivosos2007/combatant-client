/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.ui.geometry.UiPathCap;
import combatant.client.render.engine.ui.geometry.UiPathJoin;

import java.util.Arrays;

public record UiStroke(float thickness, UiPathCap cap, UiPathJoin join, double miterLimit, Dash dash) {
    public static final double MITER_LIMIT = 4.0;
    public static final UiStroke NONE = new UiStroke(0f, UiPathCap.BUTT, UiPathJoin.MITER);

    public UiStroke(float thickness, UiPathCap cap, UiPathJoin join) {
        this(thickness, cap, join, MITER_LIMIT, null);
    }

    public UiStroke {
        if (!Double.isFinite(miterLimit) || miterLimit < 1.0)
            throw new IllegalArgumentException("Stroke miter limit must be finite and at least one");
    }

    /** The path compiler's positive-width floor and join extent are shared with bounds planning. */
    public static double halfWidth(double thickness) { return Math.max(0.0001, thickness * 0.5); }

    public static UiStroke of(double thickness) {
        return new UiStroke((float) Math.max(0.0, thickness), UiPathCap.BUTT, UiPathJoin.MITER);
    }

    public UiStroke withRoundCapsAndJoins() {
        return new UiStroke(thickness, UiPathCap.ROUND, UiPathJoin.ROUND, miterLimit, dash);
    }

    public UiStroke withMiterLimit(double limit) {
        return new UiStroke(thickness, cap, join, limit, dash);
    }

    public UiStroke withDash(double offset, double... lengths) {
        if (lengths == null) throw new IllegalArgumentException("Missing dash lengths");
        return new UiStroke(thickness, cap, join, miterLimit,
                lengths.length == 0 ? null : new Dash(offset, lengths));
    }

    public boolean hasCustomStyle() { return dash != null || miterLimit != MITER_LIMIT; }
    public boolean enabled() { return thickness > 0f; }

    /** Positive logical lengths, alternating on/off. Odd patterns repeat once to make an even cycle.
     * Positive phase advances into the cycle; negative phase wraps in the opposite direction.
     */
    public static final class Dash {
        private final double[] lengths;
        private final double period;
        private final double offset;

        public Dash(double offset, double... source) {
            if (!Double.isFinite(offset) || source == null || source.length == 0)
                throw new IllegalArgumentException("Invalid dash phase or pattern");
            int n = (source.length & 1) == 0 ? source.length : Math.multiplyExact(source.length, 2);
            lengths = new double[n];
            double sum = 0;
            for (int i = 0; i < n; i++) {
                double length = source[i % source.length];
                double next = sum + length;
                if (!(length > 0) || !Double.isFinite(next) || !(next > sum))
                    throw new IllegalArgumentException("Dash lengths must be positive, finite and resolvable");
                lengths[i] = length;
                sum = next;
            }
            period = sum;
            double phase = offset % period;
            if (phase < 0) phase += period;
            this.offset = phase >= period || phase == 0 ? 0 : phase;
        }

        public int size() { return lengths.length; }
        public double length(int i) { return lengths[i]; }
        public double period() { return period; }
        public double offset() { return offset; }
        public double[] lengths() { return lengths.clone(); }

        @Override public boolean equals(Object other) {
            return this == other || other instanceof Dash d && offset == d.offset && Arrays.equals(lengths, d.lengths);
        }
        @Override public int hashCode() { return 31 * Arrays.hashCode(lengths) + Double.hashCode(offset); }
    }
}
