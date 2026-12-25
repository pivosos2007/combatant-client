/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import net.minecraft.world.phys.Vec3;

/** Validation shared by playback parameter models before conversion to native float values. */
final class SoundParameters {
    private SoundParameters() {
    }

    /**
     * Narrows a scalar without admitting non-finite float values.
     * @param value input scalar
     * @param name parameter name for diagnostics
     * @return finite narrowed value (rounding and underflow are allowed)
     * @throws IllegalArgumentException if the narrowed value is NaN or infinite
     */
    static float finite(double value, String name) {
        float narrowed = (float) value;
        if (!Float.isFinite(narrowed)) {
            throw new IllegalArgumentException(name + " must be finite after float conversion");
        }
        return narrowed;
    }

    /**
     * Combines the validated, nonnegative master and source gain multipliers for OpenAL.
     * @param master configured master multiplier, finite and nonnegative
     * @param source per-source multiplier, finite and nonnegative
     * @return the product, saturated to the largest finite float on overflow
     */
    static float effectiveGain(float master, float source) {
        return Math.min(Float.MAX_VALUE, master * source);
    }

    /**
     * Preserves the original immutable vector after validating its native float components.
     * @param value vector, or null for the origin
     * @param name parameter name for diagnostics
     * @return the supplied vector or {@link Vec3#ZERO}
     * @throws IllegalArgumentException if any component narrows to a non-finite float
     */
    static Vec3 vector(Vec3 value, String name) {
        if (value == null) return Vec3.ZERO;
        finite(value.x, name);
        finite(value.y, name);
        finite(value.z, name);
        return value;
    }
}
