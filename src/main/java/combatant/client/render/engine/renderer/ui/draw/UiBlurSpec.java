/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

/**
 * Immutable visual parameters for opaque backdrop filtering. Radius is expressed in the
 * author's logical UI units, as are other authored lengths. The recording path accounts for
 * the retained transform and the encoder converts to source pixels using its viewport.
 * No execution quality, pyramid scale or tap offset is authored here.
 *
 * <p>Zero radius disables the complete operation, including brightness. Positive radii use
 * automatic native kernel selection; broad blur is an approximation, not an exact Gaussian.
 * The specification owns no GPU resources and may be shared across documents and frames.</p>
 *
 * @param radiusPx finite nonnegative requested per-axis standard deviation in logical UI pixels
 * @param brightness finite nonnegative multiplier of filtered display RGB; one is identity
 * @param opacity coverage of the filtered result in {@code [0, 1]}; one replaces the covered backdrop
 */
public record UiBlurSpec(float radiusPx, float brightness, float opacity) {
    /**
     * Validates visual parameters independently of the current render device or viewport.
     * @throws IllegalArgumentException if a component is nonfinite or outside its documented range
     */
    public UiBlurSpec {
        if (!Float.isFinite(radiusPx) || radiusPx < 0f)
            throw new IllegalArgumentException("Blur radius must be finite and nonnegative");
        if (!Float.isFinite(brightness) || brightness < 0f)
            throw new IllegalArgumentException("Blur brightness must be finite and nonnegative");
        if (!Float.isFinite(opacity) || opacity < 0f || opacity > 1f)
            throw new IllegalArgumentException("Blur opacity must be in [0, 1]");
        if (radiusPx == 0f) radiusPx = 0f;
        if (brightness == 0f) brightness = 0f;
        if (opacity == 0f) opacity = 0f;
    }

    /**
     * Creates a blur with full coverage and neutral brightness.
     * @param radiusPx requested standard deviation in logical UI pixels; zero disables blur
     * @return the immutable specification
     * @throws IllegalArgumentException if the radius is negative or nonfinite
     */
    public static UiBlurSpec ofRadius(float radiusPx) {
        return new UiBlurSpec(radiusPx, 1f, 1f);
    }

    /** Returns a copy with the requested logical radius and unchanged coverage and tone. */
    public UiBlurSpec withRadius(float value) {
        return radiusPx == value ? this : new UiBlurSpec(value, brightness, opacity);
    }

    /** Returns a copy with a display-RGB multiplier; does not change the sampling kernel. */
    public UiBlurSpec withBrightness(float value) { return new UiBlurSpec(radiusPx, value, opacity); }

    /** Returns a copy with composite coverage, not a weaker or stronger filter. */
    public UiBlurSpec withOpacity(float value) { return new UiBlurSpec(radiusPx, brightness, value); }
}
