/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

/**
 * Internal lowering of a logical radius to the existing backdrop execution profiles.
 * The returned parameters participate in the ordinary blur cache and scratch allocation.
 * No framebuffer or other device resources are acquired by this calculation.
 */
public final class UiBlurKernel {
    private static final float MAX_TAP_OFFSET_PX = 3.25f;
    private static final UiBlurQuality[] PYRAMID_PROFILES = {
            UiBlurQuality.LOW, UiBlurQuality.MEDIUM, UiBlurQuality.LIQUID_GLASS, UiBlurQuality.ULTRA
    };
    private static final double[] TAP_FACTORS = new double[UiBlurQuality.ULTRA.iterations + 1];

    static {
        for (int levels = 2; levels < TAP_FACTORS.length; levels++) {
            double variance = 0;
            for (int level = 0; level < levels; level++) {
                double scale = 1 << level;
                variance += scale * scale;
            }
            for (int level = levels - 2; level >= 0; level--) {
                double scale = 1.5 * (1 << (level + 2));
                variance += scale * scale;
            }
            TAP_FACTORS[levels] = Math.sqrt(variance);
        }
    }

    private UiBlurKernel() {}

    /**
     * Resolves the physical kernel using the same logical and framebuffer extents as the UI batch.
     * For nonuniform viewport scale, the geometric mean preserves the area scale of an isotropic
     * physical kernel; it does not produce an elliptical logical kernel. Arbitrary projected
     * model warps are not represented by these extents.
     *
     * <p>Small radii use the full-resolution Gaussian; larger ones use the shallowest Kawase
     * profile with an admissible tap offset. Its nominal sigma is derived from tap-center
     * variance, excluding resampling and edge effects. Values beyond the largest supported
     * kernel saturate at its maximum rather than creating sparse taps or changing opacity.</p>
     *
     * @param renderRadius requested sigma in the transformed viewport's logical units
     * @param logicalWidth positive finite logical viewport width
     * @param logicalHeight positive finite logical viewport height
     * @param framebufferWidth positive physical width in pixels
     * @param framebufferHeight positive physical height in pixels
     * @return disabled parameters for zero or underflow, otherwise an automatically chosen kernel
     * @throws IllegalArgumentException if the radius or viewport extents are invalid
     */
    public static UiBackdropRequest.BlurParameters resolve(float renderRadius,
            float logicalWidth, float logicalHeight, int framebufferWidth, int framebufferHeight) {
        if (!Float.isFinite(renderRadius) || renderRadius < 0f
                || !Float.isFinite(logicalWidth) || !(logicalWidth > 0f)
                || !Float.isFinite(logicalHeight) || !(logicalHeight > 0f)
                || framebufferWidth <= 0 || framebufferHeight <= 0)
            throw new IllegalArgumentException("Invalid blur radius or viewport extent");
        double density = Math.sqrt((framebufferWidth / (double) logicalWidth)
                * (framebufferHeight / (double) logicalHeight));
        double radius = renderRadius * density;
        if ((float) radius == 0f) return UiBackdropRequest.BlurParameters.NONE;
        if (radius <= UiBlurQuality.FINE_MAX_SIGMA_PX)
            return UiBackdropRequest.BlurParameters.of(UiBlurQuality.FINE, (float) radius);
        for (UiBlurQuality profile : PYRAMID_PROFILES) {
            double offset = radius / TAP_FACTORS[profile.iterations] - .5;
            if (offset >= 0.0 && offset <= MAX_TAP_OFFSET_PX)
                return UiBackdropRequest.BlurParameters.of(profile, (float) offset);
        }
        return UiBackdropRequest.BlurParameters.of(UiBlurQuality.ULTRA, MAX_TAP_OFFSET_PX);
    }
}
