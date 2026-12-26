/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

/** Finite binary64 bounds for presentation; does not normalize or quantize the model. */
public record UiNumericRange(double min, double max) {
    public UiNumericRange {
        if (!Double.isFinite(min) || !Double.isFinite(max) || min > max) {
            throw new IllegalArgumentException("Invalid numeric range");
        }
    }

    public boolean degenerate() { return min == max; }

    /** Clips the display value and returns its relative position, including extreme finite bounds. */
    public Projection project(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Nonfinite numeric value");
        double clipped = Math.max(min, Math.min(max, value));
        double fraction;
        if (clipped == min) fraction = 0;
        else if (clipped == max) fraction = 1;
        else {
            double span = max - min;
            fraction = Double.isFinite(span) ? (clipped - min) / span
                    : (clipped * 0.5 - min * 0.5) / (max * 0.5 - min * 0.5);
        }
        return new Projection(clipped, fraction);
    }

    public record Projection(double value, double fraction) { }
}
