/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

/** Per-fragment response to a shared scalar field. Color and geometric alpha are independent. */
public sealed interface UiSurfaceResponse permits UiSurfaceResponse.ColorMix, UiSurfaceResponse.Opacity,
        UiSurfaceResponse.Saturation, UiSurfaceResponse.Brightness, UiSurfaceResponse.Contrast, UiSurfaceResponse.Mask {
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

    /** Multiplies alpha by the entire composed coverage value, or its complement.
     * Unlike Opacity, normal masking preserves the source at coverage one, not zero.
     */
    record Mask(boolean inverted) implements UiSurfaceResponse {
        @Override public boolean identity() { return false; }
    }

    /** Display-space saturation; 0 is Rec.709-weighted gray, 1 is identity, 2 doubles chroma. */
    record Saturation(float factor) implements UiSurfaceResponse {
        public Saturation { filterFactor(factor); }
        @Override public boolean identity() { return factor == 1f; }
    }

    /** Display RGB gain at full coverage. Alpha is unchanged. */
    record Brightness(float factor) implements UiSurfaceResponse {
        public Brightness { filterFactor(factor); }
        @Override public boolean identity() { return factor == 1f; }
    }

    /** Display RGB contrast around 0.5 at full coverage. Alpha is unchanged. */
    record Contrast(float factor) implements UiSurfaceResponse {
        public Contrast { filterFactor(factor); }
        @Override public boolean identity() { return factor == 1f; }
    }

    boolean identity();

    private static void filterFactor(float value) {
        if (!Float.isFinite(value) || value < 0f || value > 2f)
            throw new IllegalArgumentException("Color filter factor must be finite and in [0,2]");
    }

    private static void fraction(float value) {
        if (!Float.isFinite(value) || value < 0f || value > 1f)
            throw new IllegalArgumentException("Effect value must be finite and in [0,1]");
    }
}
