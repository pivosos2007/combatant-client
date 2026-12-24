/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import combatant.client.render.engine.color.ColorEffects;

/** Health-number colors in display RGB; opacity belongs to the presentation layer. */
public enum HealthColor {
    ;

    public static final int ABSORPTION_RGB = 0x3AA7FF;
    private static final int RED = 0xFF0000;
    private static final int YELLOW = 0xFFFF00;
    private static final int GREEN = 0x00FF00;

    /**
     * Decomposes the resolver's effective totals in health points (not hearts).
     * For a tab override, {@code entityMaxHealth} is the base maximum; the score is
     * only a proxy for base health and absorption is unknown (NaN).
     */
    public static Sample sample(float total, float resolvedMax, float absorption, boolean fromTabList,
                                float entityMaxHealth) {
        if (!Float.isFinite(total) || total < 0.0f) return Sample.INVALID;
        if (fromTabList) {
            if (!Float.isFinite(entityMaxHealth) || entityMaxHealth <= 0.0f) return Sample.INVALID;
            return new Sample(total, entityMaxHealth, Float.NaN);
        }
        if (!Float.isFinite(resolvedMax) || !Float.isFinite(absorption) || absorption < 0.0f
                || total < absorption || resolvedMax < absorption) return Sample.INVALID;
        float max = resolvedMax - absorption;
        if (Float.isFinite(entityMaxHealth) && entityMaxHealth > 0.0f) max = entityMaxHealth;
        if (max <= 0.0f) return Sample.INVALID;
        return new Sample(total - absorption, max, absorption);
    }

    public static int gradientArgb(Sample sample) {
        if (!Float.isFinite(sample.health()) || !Float.isFinite(sample.maxHealth())
                || sample.health() < 0.0f || sample.maxHealth() <= 0.0f) return 0xFF000000 | RED;
        double h = Math.min(sample.health(), sample.maxHealth());
        double m = sample.maxHealth();
        float ratio = (float) clamp01(m <= 1.0 ? h / m : (h - 1.0) / (m - 1.0));
        int base = ratio <= 0.5f ? ColorEffects.mixRgb(RED, YELLOW, ratio * 2.0f)
                : ColorEffects.mixRgb(YELLOW, GREEN, (ratio - 0.5f) * 2.0f);
        if (sample.absorptionKnown() && sample.absorption() > 0.0f) {
            double a = sample.absorption();
            double missing = Math.max(0.0, m - h);
            float weight = (float) (ratio * (a / (a + missing)) * clamp01(a / 4.0));
            base = ColorEffects.mixRgb(base, ABSORPTION_RGB, weight);
        }
        return 0xFF000000 | base;
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    public record Sample(float health, float maxHealth, float absorption) {
        private static final Sample INVALID = new Sample(Float.NaN, Float.NaN, Float.NaN);

        public boolean absorptionKnown() {
            return Float.isFinite(absorption) && absorption >= 0.0f;
        }
    }
}
