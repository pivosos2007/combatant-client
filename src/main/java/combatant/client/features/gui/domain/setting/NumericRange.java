/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

/** Inclusive numeric bounds for number settings. */
public record NumericRange(double min, double max) {

    public NumericRange {
        if (!Double.isFinite(min) || !Double.isFinite(max)) {
            throw new IllegalArgumentException("Numeric bounds must be finite");
        }
        if (min > max) throw new IllegalArgumentException("Numeric range min exceeds max");
    }

    public double clamp(double value) {
        if (!Double.isFinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
