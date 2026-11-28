/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiGlowOperations;

public final class UiGlowComponent {
    private UiGlowComponent() {}

    public static UiDrawOperation circleSoftShadow(double cx, double cy, double radius, float blur, float innerAlpha, int argb) {
        return new UiGlowOperations.CircleSoftShadow(cx, cy, radius, blur, innerAlpha, argb);
    }

    public static UiDrawOperation roundedRectGlow(double x, double y, double w, double h,
                                float radius, float softness, float glow, int argb) {
        return new UiGlowOperations.RoundedRectGlow(x, y, w, h, radius, softness, glow, argb);
    }

    public static UiDrawOperation roundedRectShadow(double x, double y, double w, double h,
                                  float radius, float softness, float spread, int argb) {
        return new UiGlowOperations.RoundedRectShadow(x, y, w, h, radius, softness, spread, argb);
    }

    public static UiDrawOperation roundedRectSoftShadow(double x, double y, double w, double h,
                                      float radius, float blur, float innerAlpha, int argb) {
        return new UiGlowOperations.RoundedRectSoftShadow(x, y, w, h, radius, blur, innerAlpha, argb);
    }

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
