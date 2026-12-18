/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

/** Per-fragment response to a shared scalar field. Color and geometric alpha are independent. */
public sealed interface UiSurfaceResponse permits UiSurfaceResponse.ColorMix, UiSurfaceResponse.Opacity,
        UiSurfaceResponse.Saturation, UiSurfaceResponse.Brightness, UiSurfaceResponse.Contrast, UiSurfaceResponse.Mask,
        UiSurfaceResponse.SourceInvert, UiSurfaceResponse.Duotone, UiSurfaceResponse.Solarize {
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

    /**
     * Inverts the normalized display RGB of the fragment itself, before framebuffer blending.
     * The destination is neither sampled nor modified outside the fragment's coverage.
     *
     * @param strength finite interpolation factor in [0,1] at full field coverage;
     *                 zero is identity and one is the RGB complement
     */
    record SourceInvert(float strength) implements UiSurfaceResponse {
        public SourceInvert { fraction(strength); }
        @Override public boolean identity() { return strength == 0f; }
    }

    /**
     * Maps the source's Rec.709-weighted display-space gray value onto two opaque RGB tones.
     * Neither tone supplies alpha; the source alpha and geometric coverage remain unchanged.
     *
     * @param shadowRgb packed 0xRRGGBB for gray value zero; no alpha byte
     * @param highlightRgb packed 0xRRGGBB for gray value one; no alpha byte
     * @param strength finite interpolation factor in [0,1] at full field coverage
     */
    record Duotone(int shadowRgb, int highlightRgb, float strength) implements UiSurfaceResponse {
        public Duotone {
            if (((shadowRgb | highlightRgb) & 0xFF000000) != 0)
                throw new IllegalArgumentException("Expected packed RGB tones, not ARGB");
            fraction(strength);
        }
        @Override public boolean identity() { return strength == 0f; }
    }

    /**
     * Inverts each source display-RGB channel above a threshold, independently of other channels.
     * With nonzero softness, a smoothstep gate spans threshold minus/plus softness; with zero
     * softness the channel at or above the threshold is inverted. Alpha is unchanged.
     *
     * @param threshold finite normalized display-channel threshold in [0,1]
     * @param softness finite normalized transition half-width in [0,1]
     * @param strength finite interpolation factor in [0,1] at full field coverage
     */
    record Solarize(float threshold, float softness, float strength) implements UiSurfaceResponse {
        public Solarize {
            fraction(threshold);
            fraction(softness);
            fraction(strength);
        }
        @Override public boolean identity() { return strength == 0f; }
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
