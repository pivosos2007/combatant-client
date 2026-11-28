/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.ui.material.UiGlowSpec;

public final class UiGlowOperations {
    private UiGlowOperations() {}

    public record CircleSoftShadow(double cx, double cy, double radius, float blur, float innerAlpha, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().circleSoftShadow(cx, cy, radius, blur, innerAlpha, argb);
        }
    }

    public record RoundedRectGlow(double x, double y, double w, double h,
                                float radius, float softness, float glow, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().roundedRectGlow(x, y, w, h, radius, softness, glow, argb);
        }
    }

    public record ProfiledRoundedRectGlow(double x, double y, double w, double h,
                                           float radius, UiGlowSpec spec, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().roundedRectGlow(x, y, w, h, radius, spec, argb);
        }
    }

    public record SquircleGlow(double x, double y, double w, double h,
                               float exponent, UiGlowSpec spec, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().squircleGlow(x, y, w, h, exponent, spec, argb);
        }
    }

    public record RoundedRectShadow(double x, double y, double w, double h,
                                  float radius, float softness, float spread, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().roundedRectShadow(x, y, w, h, radius, softness, spread, argb);
        }
    }

    public record RoundedRectSoftShadow(double x, double y, double w, double h,
                                      float radius, float blur, float innerAlpha, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().roundedRectSoftShadow(x, y, w, h, radius, blur, innerAlpha, argb);
        }
    }

    public record RoundedRectSoftShadowGradient(double x, double y, double w, double h,
                                              float radius, float blur, float innerAlpha,
                                              int startArgb, int endArgb, float angleDeg) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().roundedRectSoftShadowGradient(x, y, w, h, radius, blur, innerAlpha, startArgb, endArgb, angleDeg);
        }
    }

    public record RadialGlowMasked(double x, double y, double w, double h,
                                 float radius, float softness,
                                 float glowRadius, float cx, float cy,
                                 int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().radialGlowMasked(x, y, w, h, radius, softness, glowRadius, cx, cy, argb);
        }
    }

    public record RippleMasked(double x, double y, double w, double h,
                             float cornerRadius, float aaPx, float diskRadius,
                             float cx, float cy, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glow().rippleMasked(x, y, w, h, cornerRadius, aaPx, diskRadius, cx, cy, argb);
        }
    }
}
