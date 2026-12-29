/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiEffectPalette;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;

public final class UiBoxOperations {
    private UiBoxOperations() {}

    public record Box2(UiBoxShape box, UiPaint paint, UiStroke stroke, boolean fill) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().box(box, paint, stroke, fill);
        }
    }

    public record RoundedRect(double x, double y, double w, double h,
                            float radius, float softness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().roundedRect(x, y, w, h, radius, softness, argb);
        }
    }

    public record RoundedRectStrokeAngularGradient(double x, double y, double w, double h,
                                                 float radius, float softness, float thickness,
                                                 int startArgb, int endArgb, float offset,
                                                 UiEffectPalette palette) implements UiDrawOperation {
        public RoundedRectStrokeAngularGradient(double x, double y, double w, double h,
                                                float radius, float softness, float thickness,
                                                int startArgb, int endArgb, float offset) {
            this(x, y, w, h, radius, softness, thickness, startArgb, endArgb, offset,
                    UiEffectPalette.of(new int[]{startArgb, endArgb}));
        }
        public RoundedRectStrokeAngularGradient {
            palette = java.util.Objects.requireNonNull(palette, "palette");
        }
        @Override public void encode(UiDrawContext context) {
            context.box().roundedRectStrokeAngularGradient(x, y, w, h, radius, softness, thickness,
                    startArgb, endArgb, offset, palette);
        }
    }

    public record RoundedRectStrokeCorners(double x, double y, double w, double h,
                                         float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                         float softness, float thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().roundedRectStrokeCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, softness, thickness, argb);
        }
    }

    public record RoundedRectCornersQuad(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float softness,
                                       int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().roundedRectCornersQuad(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, softness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
        }
    }

    public record RoundedRectGradient3(double x, double y, double w, double h,
                                    float radius, float softness,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().roundedRectGradient(x, y, w, h, radius, softness, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record RoundedProgressRectGradient(double x, double y, double w, double h,
                                            float radius, float softness,
                                            float progress,
                                            boolean fromRight,
                                            int startArgb, int endArgb,
                                            float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().roundedProgressRectGradient(x, y, w, h, radius, softness, progress, fromRight, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record RoundedRectStrokeGradient3(double x, double y, double w, double h,
                                          float radius, float softness, float thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().roundedRectStrokeGradient(x, y, w, h, radius, softness, thickness, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record RoundedRectMaskedQuad(double x, double y, double w, double h,
                                      double maskX, double maskY, double maskW, double maskH,
                                      float radius, float softness,
                                      int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().roundedRectMaskedQuad(x, y, w, h, maskX, maskY, maskW, maskH, radius, softness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
        }
    }

    public record RoundedRectStrokeGradientQuad(double x, double y, double w, double h,
                                              float radius, float softness, float thickness,
                                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().roundedRectStrokeGradientQuad(x, y, w, h, radius, softness, thickness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
        }
    }

    public record QuadGradientLinear2(double x, double y, double width, double height,
                                   int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().quadGradientLinear(x, y, width, height, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record ChamferedRect(double x, double y, double width, double height, double chamfer, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().chamferedRect(x, y, width, height, chamfer, argb);
        }
    }

    public record ChamferedRect2(double x, double y, double width, double height,
                              double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                              int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().chamferedRect(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, argb);
        }
    }

    public record ChamferedRectGradient(double x, double y, double width, double height,
                                      double chamfer, int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().chamferedRectGradient(x, y, width, height, chamfer, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record ChamferedRectGradient2(double x, double y, double width, double height,
                                      double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                      int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().chamferedRectGradient(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record ChamferedRectStroke(double x, double y, double width, double height,
                                    double chamfer, double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().chamferedRectStroke(x, y, width, height, chamfer, thickness, argb);
        }
    }

    public record ChamferedRectStroke2(double x, double y, double width, double height,
                                    double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                    double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().chamferedRectStroke(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, thickness, argb);
        }
    }

    public record ChamferedRectStrokeGradient(double x, double y, double width, double height,
                                            double chamfer, double thickness,
                                            int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().chamferedRectStrokeGradient(x, y, width, height, chamfer, thickness, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record ChamferedRectStrokeGradient2(double x, double y, double width, double height,
                                            double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                            double thickness,
                                            int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().chamferedRectStrokeGradient(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, thickness, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record NotchedRect(double x, double y, double width, double height,
                            double notchWidth, double notchDepth, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().notchedRect(x, y, width, height, notchWidth, notchDepth, argb);
        }
    }

    public record NotchedRectGradient(double x, double y, double width, double height,
                                    double notchWidth, double notchDepth,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().notchedRectGradient(x, y, width, height, notchWidth, notchDepth, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record NotchedRectStroke(double x, double y, double width, double height,
                                  double notchWidth, double notchDepth, double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().notchedRectStroke(x, y, width, height, notchWidth, notchDepth, thickness, argb);
        }
    }

    public record NotchedRectStrokeGradient(double x, double y, double width, double height,
                                          double notchWidth, double notchDepth, double thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().notchedRectStrokeGradient(x, y, width, height, notchWidth, notchDepth, thickness, startArgb, endArgb, angleDeg, offsetPx);
        }
    }

    public record BeveledRect(double x, double y, double width, double height,
                              double bevel, int fillArgb, int highlightArgb, int shadowArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().beveledRect(x, y, width, height, bevel, fillArgb, highlightArgb, shadowArgb);
        }
    }

    public record BeveledRectGradient(double x, double y, double width, double height,
                                      double bevel, int startArgb, int endArgb,
                                      int highlightArgb, int shadowArgb, float angleDeg, float offsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.box().beveledRectGradient(x, y, width, height, bevel, startArgb, endArgb, highlightArgb, shadowArgb, angleDeg, offsetPx);
        }
    }
}
