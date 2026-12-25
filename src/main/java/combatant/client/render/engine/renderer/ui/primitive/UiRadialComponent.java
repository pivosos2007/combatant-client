/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiRadialOperations;
import java.awt.Color;

public final class UiRadialComponent {
    private UiRadialComponent() {}

    public static UiDrawOperation circle(double cx, double cy, double radius, int argb) {
        return circle(cx, cy, radius, 1.1f, argb);
    }

    public static UiDrawOperation circle(double cx, double cy, double radius, Color color) {
        return circle(cx, cy, radius, color != null ? color.getRGB() : 0);
    }

    public static UiDrawOperation circle(double cx, double cy, double radius, float softness, int argb) {
        return new UiRadialOperations.Circle3(cx, cy, radius, softness, argb);
    }

    public static UiDrawOperation circleStroke(double cx, double cy, double radius, double thickness, int argb) {
        return circleStroke(cx, cy, radius, thickness, 1.1f, argb);
    }

    public static UiDrawOperation circleStroke(double cx, double cy, double radius, double thickness, float softness, int argb) {
        return new UiRadialOperations.CircleStroke2(cx, cy, radius, thickness, softness, argb);
    }

    public static UiDrawOperation arcStroke(double cx, double cy, double radius, double thickness,
                          float startAngleDeg, float endAngleDeg, int argb) {
        return arcStroke(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, 1.1f, argb);
    }

    public static UiDrawOperation arcStroke(double cx, double cy, double radius, double thickness,
                          float startAngleDeg, float endAngleDeg, float softness, int argb) {
        return new UiRadialOperations.ArcStroke2(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, argb);
    }

    public static UiDrawOperation arcStrokeFlat(double cx, double cy, double radius, double thickness,
                              float startAngleDeg, float endAngleDeg, float softness, int argb) {
        return new UiRadialOperations.ArcStrokeFlat(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, argb);
    }

    public static UiDrawOperation arcStrokeFlat(double cx, double cy, double radius, double thickness,
                              float startAngleDeg, float endAngleDeg, int argb) {
        return arcStrokeFlat(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, 0.0f, argb);
    }

    public static UiDrawOperation arcStrokeGradient(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg, float softness,
                                  int startArgb, int endArgb, float angleDeg) {
        return arcStrokeGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness,
                startArgb, endArgb, angleDeg, 0.0f);
    }

    public static UiDrawOperation arcStrokeGradient(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg,
                                  int startArgb, int endArgb, float angleDeg) {
        return arcStrokeGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, 0.0f,
                startArgb, endArgb, angleDeg, 0.0f);
    }

    public static UiDrawOperation arcStrokeGradient(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg,
                                  int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return arcStrokeGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, 0.0f,
                startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation arcStrokeGradient(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg, float softness,
                                  int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiRadialOperations.ArcStrokeGradient4(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation arcStrokeHashedGradient(double cx, double cy, double radius, double thickness,
                                        float startAngleDeg, float endAngleDeg, float softness,
                                        int startArgb, int endArgb, float angleDeg, float offsetPx,
                                        float hashTime) {
        return new UiRadialOperations.ArcStrokeHashedGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, startArgb, endArgb, angleDeg, offsetPx, hashTime);
    }

    public static UiDrawOperation orbizRing(double cx, double cy,
                          double radius, double thickness,
                          float startAngleDeg, float sweepAngleDeg,
                          float softness, float glowRadius, float glowStrength,
                          int primaryArgb, int secondaryArgb,
                          int colorMode, float angularOffset, float angularCycles,
                          float trackAlpha, float bodyAlpha, float headBoost,
                          float trackGlow, boolean caps) {
        return new UiRadialOperations.OrbizRing(cx, cy, radius, thickness, startAngleDeg, sweepAngleDeg, softness, glowRadius, glowStrength, primaryArgb, secondaryArgb, colorMode, angularOffset, angularCycles, trackAlpha, bodyAlpha, headBoost, trackGlow, caps);
    }

}
