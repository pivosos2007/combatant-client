/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiGlowOperations;
import combatant.client.render.engine.ui.material.UiGlowSpec;

public final class UiGlowComponent {
    private UiGlowComponent() {}

    /**
     * @see #roundedRectSoftShadow(double, double, double, double, float, float, float, int)
     */
    public static UiDrawOperation circleSoftShadow(double cx, double cy, double radius, float blur, float innerAlpha, int argb) {
        return new UiGlowOperations.CircleSoftShadow(cx, cy, radius, blur, innerAlpha, argb);
    }

    public static UiDrawOperation roundedRectGlow(double x, double y, double w, double h,
                                float radius, float softness, float glow, int argb) {
        return new UiGlowOperations.RoundedRectGlow(x, y, w, h, radius, softness, glow, argb);
    }

    public static UiDrawOperation roundedRectGlow(double x, double y, double w, double h,
                                                   float radius, UiGlowSpec spec, int argb) {
        return new UiGlowOperations.ProfiledRoundedRectGlow(x, y, w, h, radius, spec, argb);
    }

    public static UiDrawOperation squircleGlow(double x, double y, double w, double h,
                                                float exponent, UiGlowSpec spec, int argb) {
        return new UiGlowOperations.SquircleGlow(x, y, w, h, exponent, spec, argb);
    }

    /**
     * Bottom-only shadow. {@code spread} is the maximum downward reach; {@code softness}
     * controls the contact falloff within that reach. Both are logical UI lengths.
     * Nonpositive spread emits no geometry.
     */
    public static UiDrawOperation roundedRectShadow(double x, double y, double w, double h,
                                  float radius, float softness, float spread, int argb) {
        return new UiGlowOperations.RoundedRectShadow(x, y, w, h, radius, softness, spread, argb);
    }

    /**
     * Analytic shadow in logical UI coordinates. {@code blur} is the Gaussian profile scale;
     * support ends at twice that distance. {@code innerAlpha} is the deep-interior coverage
     * multiplier in [0, 1], independent of the exterior profile. Zero blur retains only the
     * antialiased interior. For a directional shadow, translate x/y relative to the source.
     * The existing parent clip applies to the expanded shadow bounds.
     */
    public static UiDrawOperation roundedRectSoftShadow(double x, double y, double w, double h,
                                      float radius, float blur, float innerAlpha, int argb) {
        return new UiGlowOperations.RoundedRectSoftShadow(x, y, w, h, radius, blur, innerAlpha, argb);
    }

    /**
     * @see #roundedRectSoftShadow(double, double, double, double, float, float, float, int)
     */
    public static UiDrawOperation roundedRectSoftShadowGradient(double x, double y, double w, double h,
                                              float radius, float blur, float innerAlpha,
                                              int startArgb, int endArgb, float angleDeg) {
        return new UiGlowOperations.RoundedRectSoftShadowGradient(x, y, w, h, radius, blur, innerAlpha, startArgb, endArgb, angleDeg);
    }

    public static UiDrawOperation radialGlowMasked(double x, double y, double w, double h,
                                 float radius, float softness,
                                 float glowRadius, float cx, float cy,
                                 int argb) {
        return new UiGlowOperations.RadialGlowMasked(x, y, w, h, radius, softness, glowRadius, cx, cy, argb);
    }

    public static UiDrawOperation rippleMasked(double x, double y, double w, double h,
                             float cornerRadius, float aaPx, float diskRadius,
                             float cx, float cy, int argb) {
        return new UiGlowOperations.RippleMasked(x, y, w, h, cornerRadius, aaPx, diskRadius, cx, cy, argb);
    }

}
