/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

/** Per-fragment response to a shared scalar field. Color and geometric alpha are independent. */
public sealed interface UiSurfaceResponse permits UiSurfaceResponse.ColorMix, UiSurfaceResponse.Opacity {
    /** Display-authored RGB; strength is separate from the source alpha. */
    record ColorMix(int rgb, float strength) implements UiSurfaceResponse {
        public ColorMix {
            if ((rgb & 0xFF000000) != 0) throw new IllegalArgumentException("Expected packed RGB, not ARGB");
            fraction(strength);
        }
        @Override public boolean identity() { return strength == 0f; }
    }

    /** Multiplier at coverage one. Coverage zero preserves the original alpha. */
    record Opacity(float multiplier) implements UiSurfaceResponse {
        public Opacity { fraction(multiplier); }
        @Override public boolean identity() { return multiplier == 1f; }
    }

    boolean identity();

    private static void fraction(float value) {
        if (!Float.isFinite(value) || value < 0f || value > 1f)
            throw new IllegalArgumentException("Effect value must be finite and in [0,1]");
    }
}
