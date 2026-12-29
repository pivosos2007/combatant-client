/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiBoxOperations;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiEffectPalette;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;
import java.awt.Color;

public final class UiBoxComponent {
    private UiBoxComponent() {}

    public static UiDrawOperation box(UiBoxShape box, UiPaint paint) {
        return box(box, paint, UiStroke.NONE, true);
    }

    public static UiDrawOperation boxStroke(UiBoxShape box, UiPaint paint, UiStroke stroke) {
        return box(box, paint, stroke, false);
    }

    public static UiDrawOperation box(UiBoxShape box, UiPaint paint, UiStroke stroke, boolean fill) {
        return new UiBoxOperations.Box2(box, paint, stroke, fill);
    }

    public static UiDrawOperation roundedRect(double x, double y, double w, double h,
                            float radius, float softness, int argb) {
        return new UiBoxOperations.RoundedRect(x, y, w, h, radius, softness, argb);
    }

    public static UiDrawOperation roundedRect(double x, double y, double w, double h,
                            float radius, int argb) {
        return roundedRect(x, y, w, h, radius, 0.0f, argb);
    }

    public static UiDrawOperation roundedRect(double x, double y, double w, double h, float radius, Color color) {
        return roundedRect(x, y, w, h, radius, color != null ? color.getRGB() : 0);
    }

    public static UiDrawOperation roundedRectStroke(double x, double y, double w, double h,
                                  float radius, float softness, float thickness, int argb) {
        return roundedRectStrokeGradientQuad(x, y, w, h, radius, softness, thickness,
                argb, argb, argb, argb);
    }

    public static UiDrawOperation roundedRectStroke(double x, double y, double w, double h,
                                  float radius, float thickness, int argb) {
        return roundedRectStroke(x, y, w, h, radius, 0.0f, thickness, argb);
    }

    public static UiDrawOperation roundedRectStrokeAngularGradient(double x, double y, double w, double h,
                                                 float radius, float softness, float thickness,
                                                 int startArgb, int endArgb, float offset) {
        return new UiBoxOperations.RoundedRectStrokeAngularGradient(x, y, w, h, radius, softness, thickness, startArgb, endArgb, offset);
    }

    public static UiDrawOperation roundedRectStrokeAngularGradient(double x, double y, double w, double h,
                                                 float radius, float softness, float thickness,
                                                 int startArgb, int endArgb, float offset,
                                                 UiEffectPalette palette) {
        return new UiBoxOperations.RoundedRectStrokeAngularGradient(x, y, w, h, radius, softness, thickness,
                startArgb, endArgb, offset, palette);
    }

    public static UiDrawOperation roundedRectStrokeCorners(double x, double y, double w, double h,
                                         float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                         float softness, float thickness, int argb) {
        return new UiBoxOperations.RoundedRectStrokeCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, softness, thickness, argb);
    }

    public static UiDrawOperation roundedRectStrokeCorners(double x, double y, double w, double h,
                                         float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                         float thickness, int argb) {
        return roundedRectStrokeCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, 0.0f, thickness, argb);
    }

    public static UiDrawOperation roundedRectCorners(double x, double y, double w, double h,
                                   float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                   float softness, int argb) {
        return roundedRectCornersQuad(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                softness,
                argb, argb, argb, argb);
    }

    public static UiDrawOperation roundedRectCorners(double x, double y, double w, double h,
                                   float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                   int argb) {
        return roundedRectCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, 0.0f, argb);
    }

    public static UiDrawOperation roundedRectCornersQuad(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float softness,
                                       int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        return new UiBoxOperations.RoundedRectCornersQuad(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, softness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public static UiDrawOperation roundedRectCornersQuad(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        return roundedRectCornersQuad(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, 0.0f,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public static UiDrawOperation roundedRectGradient(double x, double y, double w, double h,
                                    float radius, float softness,
                                    int startArgb, int endArgb, float angleDeg) {
        return roundedRectGradient(x, y, w, h, radius, softness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public static UiDrawOperation roundedRectGradient(double x, double y, double w, double h,
                                    float radius, int startArgb, int endArgb, float angleDeg) {
        return roundedRectGradient(x, y, w, h, radius, 0.0f, startArgb, endArgb, angleDeg, 0.0f);
    }

    public static UiDrawOperation roundedRectGradient(double x, double y, double w, double h,
                                    float radius, float softness,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.RoundedRectGradient3(x, y, w, h, radius, softness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation roundedRectGradient(double x, double y, double w, double h,
                                    float radius,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return roundedRectGradient(x, y, w, h, radius, 0.0f, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation roundedProgressRectGradient(double x, double y, double w, double h,
                                            float radius, float softness,
                                            float progress,
                                            boolean fromRight,
                                            int startArgb, int endArgb,
                                            float angleDeg, float offsetPx) {
        return new UiBoxOperations.RoundedProgressRectGradient(x, y, w, h, radius, softness, progress, fromRight, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation roundedProgressRectGradient(double x, double y, double w, double h,
                                            float radius,
                                            float progress,
                                            boolean fromRight,
                                            int startArgb, int endArgb,
                                            float angleDeg, float offsetPx) {
        return roundedProgressRectGradient(x, y, w, h, radius, 0.0f, progress, fromRight,
                startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float softness, float thickness,
                                          int startArgb, int endArgb, float angleDeg) {
        return roundedRectStrokeGradient(x, y, w, h, radius, softness, thickness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public static UiDrawOperation roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float thickness,
                                          int startArgb, int endArgb, float angleDeg) {
        return roundedRectStrokeGradient(x, y, w, h, radius, 0.0f, thickness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public static UiDrawOperation roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float softness, float thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.RoundedRectStrokeGradient3(x, y, w, h, radius, softness, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return roundedRectStrokeGradient(x, y, w, h, radius, 0.0f, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation roundedRectGradientQuad(double x, double y, double w, double h,
                                        float radius, float softness,
                                        int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        return roundedRectMaskedQuad(x, y, w, h, x, y, w, h, radius, softness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public static UiDrawOperation roundedRectGradientQuad(double x, double y, double w, double h,
                                        float radius,
                                        int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        return roundedRectGradientQuad(x, y, w, h, radius, 0.0f, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public static UiDrawOperation roundedRectMaskedQuad(double x, double y, double w, double h,
                                      double maskX, double maskY, double maskW, double maskH,
                                      float radius, float softness,
                                      int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        return new UiBoxOperations.RoundedRectMaskedQuad(x, y, w, h, maskX, maskY, maskW, maskH, radius, softness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public static UiDrawOperation roundedRectStrokeGradientQuad(double x, double y, double w, double h,
                                              float radius, float softness, float thickness,
                                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        return new UiBoxOperations.RoundedRectStrokeGradientQuad(x, y, w, h, radius, softness, thickness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public static UiDrawOperation roundedRectStrokeGradientQuad(double x, double y, double w, double h,
                                              float radius, float thickness,
                                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        return roundedRectStrokeGradientQuad(x, y, w, h, radius, 0.0f, thickness,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public static UiDrawOperation quadGradientLinear(double x, double y, double width, double height,
                                   int startArgb, int endArgb, float angleDeg) {
        return quadGradientLinear(x, y, width, height, startArgb, endArgb, angleDeg, 0.0f);
    }

    public static UiDrawOperation quadGradientLinear(double x, double y, double width, double height,
                                   int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.QuadGradientLinear2(x, y, width, height, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation quadStrokeGradientLinear(double x, double y, double width, double height,
                                         float thickness,
                                         int startArgb, int endArgb, float angleDeg) {
        return quadStrokeGradientLinear(x, y, width, height, thickness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public static UiDrawOperation quadStrokeGradientLinear(double x, double y, double width, double height,
                                         float thickness,
                                         int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return roundedRectStrokeGradient(x, y, width, height, 0.0f, 0.0f, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation chamferedRect(double x, double y, double width, double height, double chamfer, int argb) {
        return new UiBoxOperations.ChamferedRect(x, y, width, height, chamfer, argb);
    }

    public static UiDrawOperation chamferedRect(double x, double y, double width, double height,
                              double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                              int argb) {
        return new UiBoxOperations.ChamferedRect2(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, argb);
    }

    public static UiDrawOperation chamferedRectGradient(double x, double y, double width, double height,
                                      double chamfer, int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.ChamferedRectGradient(x, y, width, height, chamfer, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation chamferedRectGradient(double x, double y, double width, double height,
                                      double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                      int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.ChamferedRectGradient2(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation chamferedRectStroke(double x, double y, double width, double height,
                                    double chamfer, double thickness, int argb) {
        return new UiBoxOperations.ChamferedRectStroke(x, y, width, height, chamfer, thickness, argb);
    }

    public static UiDrawOperation chamferedRectStroke(double x, double y, double width, double height,
                                    double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                    double thickness, int argb) {
        return new UiBoxOperations.ChamferedRectStroke2(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, thickness, argb);
    }

    public static UiDrawOperation chamferedRectStrokeGradient(double x, double y, double width, double height,
                                            double chamfer, double thickness,
                                            int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.ChamferedRectStrokeGradient(x, y, width, height, chamfer, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation chamferedRectStrokeGradient(double x, double y, double width, double height,
                                            double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                            double thickness,
                                            int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.ChamferedRectStrokeGradient2(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation notchedRect(double x, double y, double width, double height,
                            double notchWidth, double notchDepth, int argb) {
        return new UiBoxOperations.NotchedRect(x, y, width, height, notchWidth, notchDepth, argb);
    }

    public static UiDrawOperation notchedRectGradient(double x, double y, double width, double height,
                                    double notchWidth, double notchDepth,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.NotchedRectGradient(x, y, width, height, notchWidth, notchDepth, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation notchedRectStroke(double x, double y, double width, double height,
                                  double notchWidth, double notchDepth, double thickness, int argb) {
        return new UiBoxOperations.NotchedRectStroke(x, y, width, height, notchWidth, notchDepth, thickness, argb);
    }

    public static UiDrawOperation notchedRectStrokeGradient(double x, double y, double width, double height,
                                          double notchWidth, double notchDepth, double thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.NotchedRectStrokeGradient(x, y, width, height, notchWidth, notchDepth, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation beveledRect(double x, double y, double width, double height,
                            double bevel, int fillArgb, int highlightArgb, int shadowArgb) {
        return new UiBoxOperations.BeveledRect(x, y, width, height, bevel, fillArgb, highlightArgb, shadowArgb);
    }

    public static UiDrawOperation beveledRectStroke(double x, double y, double width, double height,
                                  double bevel, double thickness, int argb) {
        return chamferedRectStroke(x, y, width, height, bevel, thickness, argb);
    }

    public static UiDrawOperation beveledRectGradient(double x, double y, double width, double height,
                                    double bevel, int startArgb, int endArgb,
                                    int highlightArgb, int shadowArgb, float angleDeg, float offsetPx) {
        return new UiBoxOperations.BeveledRectGradient(x, y, width, height, bevel, startArgb, endArgb, highlightArgb, shadowArgb, angleDeg, offsetPx);
    }

    public static UiDrawOperation beveledRectStrokeGradient(double x, double y, double width, double height,
                                          double bevel, double thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return chamferedRectStrokeGradient(x, y, width, height, bevel, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

}
