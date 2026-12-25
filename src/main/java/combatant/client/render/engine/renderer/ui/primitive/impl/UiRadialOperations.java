/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;

public final class UiRadialOperations {
    private UiRadialOperations() {}

    public record Circle3(double cx, double cy, double radius, float softness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.radial().circle(cx, cy, radius, softness, argb);
        }
    }

    public record CircleStroke2(double cx, double cy, double radius, double thickness, float softness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.radial().circleStroke(cx, cy, radius, thickness, softness, argb);
        }
    }

    public record ArcStroke2(double cx, double cy, double radius, double thickness,
                          float startAngleDeg, float endAngleDeg, float softness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.radial().arcStroke(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, argb);
        }
    }

    public record ArcStrokeFlat(double cx, double cy, double radius, double thickness,
                              float startAngleDeg, float endAngleDeg, float softness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.radial().arcStrokeFlat(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, argb);
        }
    }

    public record ArcStrokeGradient4(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg, float softness,
                                  int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.radial().arcStrokeGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record ArcStrokeHashedGradient(double cx, double cy, double radius, double thickness,
                                        float startAngleDeg, float endAngleDeg, float softness,
                                        int startArgb, int endArgb, float angleDeg, float offsetPx,
                                        float hashTime) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.radial().arcStrokeHashedGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, startArgb, endArgb, angleDeg, offsetPx, hashTime);
        }
    }

    public record OrbizRing(double cx, double cy,
                          double radius, double thickness,
                          float startAngleDeg, float sweepAngleDeg,
                          float softness, float glowRadius, float glowStrength,
                          int primaryArgb, int secondaryArgb,
                          int colorMode, float angularOffset, float angularCycles,
                          float trackAlpha, float bodyAlpha, float headBoost,
                          float trackGlow, boolean caps) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.radial().orbizRing(cx, cy, radius, thickness, startAngleDeg, sweepAngleDeg, softness, glowRadius, glowStrength, primaryArgb, secondaryArgb, colorMode, angularOffset, angularCycles, trackAlpha, bodyAlpha, headBoost, trackGlow, caps);
        }
    }
}
