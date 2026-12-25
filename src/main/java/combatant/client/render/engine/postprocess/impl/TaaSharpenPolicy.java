/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.impl;

/**
 * Presentation sharpening contract mirrored by temporal/taa_present*.comp.
 *
 * <p>The shader computes one bounded CAS-style full-strength target per channel and
 * blends it from the resolved color by intensity. The target is floored at the 3x3
 * local minimum so negative lobes cannot create a darker-than-neighborhood ring;
 * bright overshoot is capped to a fraction of the local range. Percent amplitudes
 * keep the same filter shape in linear HDR input where the display range is not
 * limited to 0..1.</p>
 */
public final class TaaSharpenPolicy {
    /** AMD CAS maximum negative lobe magnitude for a full-strength sharpen. */
    public static final float MAX_NEGATIVE_LOBE = 0.2f;
    /** Allowed bright overshoot above the 3x3 local maximum, as a range fraction. */
    public static final float BRIGHT_OVERSHOOT_HEADROOM = 0.125f;
    private static final float MIN_WEIGHT_SUM = 0.2f;

    private TaaSharpenPolicy() {}

    public static float clampIntensity(float intensity) {
        return Math.max(0.0f, Math.min(1.0f, intensity));
    }

    public static boolean active(boolean enabled, float intensity) {
        return enabled && clampIntensity(intensity) > 0.0f;
    }

    public static float upperBound(float localMin, float localMax) {
        return localMax + BRIGHT_OVERSHOOT_HEADROOM * Math.max(0.0f, localMax - localMin);
    }

    public static float casTarget(float center,
                                  float crossNeighborSum,
                                  float minColor,
                                  float maxColor,
                                  float localMin,
                                  float localMax) {
        float safeMax = Math.max(maxColor, 1.0e-4f);
        float amplitude = (float) Math.sqrt(Math.max(0.0f, Math.min(1.0f, minColor / safeMax)));
        float weight = amplitude * -MAX_NEGATIVE_LOBE;
        float weightSum = Math.max(1.0f + 4.0f * weight, MIN_WEIGHT_SUM);
        float sharpened = (crossNeighborSum * weight + center) / weightSum;
        return Math.max(localMin, Math.min(upperBound(localMin, localMax), sharpened));
    }

    public static float apply(float center,
                              float crossNeighborSum,
                              float minColor,
                              float maxColor,
                              float localMin,
                              float localMax,
                              float intensity) {
        float target = casTarget(center, crossNeighborSum, minColor, maxColor, localMin, localMax);
        return center + (target - center) * clampIntensity(intensity);
    }
}
