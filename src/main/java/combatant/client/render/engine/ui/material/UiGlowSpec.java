/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import java.util.Locale;

/**
 * Analytic inner or outer glow in logical UI units. The core extends from the silhouette;
 * the halo extends a further {@code haloRadius} beyond the core. The core has unit coverage
 * before source-edge antialiasing; the selected falloff controls the halo. Softness adds to the
 * antialiasing width at the source edge. Intensity multiplies straight color alpha in [0, 1].
 * The current parent clip and alpha-weighted additive UI blend apply to the whole effect.
 */
public record UiGlowSpec(float softness, float coreWidth, float haloRadius, float intensity, Falloff falloff, Side side) {
    public UiGlowSpec {
        softness = nonnegative(softness);
        coreWidth = nonnegative(coreWidth);
        haloRadius = nonnegative(haloRadius);
        intensity = Math.min(1.0f, nonnegative(intensity));
        if (falloff == null) falloff = Falloff.LINEAR;
        if (side == null) side = Side.OUTER;
    }

    public UiGlowSpec(float softness, float coreWidth, float haloRadius, float intensity, Falloff falloff) {
        this(softness, coreWidth, haloRadius, intensity, falloff, Side.OUTER);
    }

    /** Selects which side of the silhouette receives emission. */
    public enum Side { OUTER, INNER }

    public static UiGlowSpec linear(float softness, float haloRadius) {
        return new UiGlowSpec(softness, 0.0f, haloRadius, 1.0f, Falloff.LINEAR);
    }

    private static float nonnegative(float value) {
        return Float.isFinite(value) ? Math.max(0.0f, value) : 0.0f;
    }

    public enum Falloff {
        LINEAR(0), SMOOTH(1), GAUSSIAN(2), EXPONENTIAL(3), CORE_HALO(4);

        private final int shaderId;

        Falloff(int shaderId) {
            this.shaderId = shaderId;
        }

        public int shaderId() {
            return shaderId;
        }

        public static Falloff parse(String name) {
            if (name == null) return LINEAR;
            return switch (name.trim().toLowerCase(Locale.ROOT)) {
                case "smooth" -> SMOOTH;
                case "gaussian" -> GAUSSIAN;
                case "exponential" -> EXPONENTIAL;
                case "core-halo", "core_halo" -> CORE_HALO;
                default -> LINEAR;
            };
        }
    }
}
