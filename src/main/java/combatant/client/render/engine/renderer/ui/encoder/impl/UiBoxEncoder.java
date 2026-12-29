/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiFastShapeParams;
import combatant.client.render.engine.renderer.ui.draw.impl.UiMeshPaint;
import combatant.client.render.engine.renderer.ui.draw.impl.UiProjectedRaster;
import combatant.client.render.engine.ui.geometry.UiCornerFit;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.impl.UiBoxPathBuilder;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.engine.ui.material.UiEffectPalette;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.awt.Color;
import net.minecraft.util.Mth;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.buildNotchedRect;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.buildRoundedProgressRect;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clampRoundedRadius;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;

public final class UiBoxEncoder {
    private final UiDrawContext context;
    private final int[] gradientTmp = new int[4];
    private UiMeshPaint spatialPaint;
    private final float[] cornerRadiiTmp = new float[8];
    private final double[] rectShapeTmp = new double[256];
    private final double[] connectorTmp = new double[64];
    private final double[] progressShapeTmp = new double[256];

    public UiBoxEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void box(UiBoxShape box, UiPaint paint) {
        box(box, paint, UiStroke.NONE, true);
    }

    public void boxStroke(UiBoxShape box, UiPaint paint, UiStroke stroke) {
        box(box, paint, stroke, false);
    }

    public void box(UiBoxShape box, UiPaint paint, UiStroke stroke, boolean fill) {
        if (box == null || paint == null) return;
        UiRect b = box.bounds();
        if (!Float.isFinite(b.x()) || !Float.isFinite(b.y()) || !Float.isFinite(b.width()) || !Float.isFinite(b.height())
                || b.width() <= 0f || b.height() <= 0f) return;
        UiMeshPaint.requireColorPaint(paint);
        UiStroke safeStroke = stroke == null ? UiStroke.NONE : stroke;
        if (!fill && !safeStroke.enabled()) return;
        boolean rounded = box.supportsCircularCorners() && (box.topLeft().radiusX() > 0f || box.topRight().radiusX() > 0f
                || box.bottomRight().radiusX() > 0f || box.bottomLeft().radiusX() > 0f);
        boolean chamfer = fill && box.supportsChamferCorners();
        if (!fill && safeStroke.hasCustomStyle() && (rounded || box.isSquircle()))
            throw new IllegalArgumentException("Custom stroke style requires a centerline contour; analytic box stroke alignment differs");
        // A gradient must not change the analytic rounded outline into a centered mesh stroke.
        // Square/chamfer strokes still use the contour path, retaining their requested joins.
        if (!paint.isSolid() && (rounded || chamfer || box.isSquircle())) {
            float thickness = fill ? 0f : safeStroke.thickness();
            if (box.providesAnalyticBoxCoverage()) {
                int kind = UiMeshPaint.writeBoxCoverage(box, cornerRadiiTmp);
                submitSpatialPaint(b, paint, kind, 0f, thickness, fill, rounded,
                        cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3],
                        cornerRadiiTmp[4], cornerRadiiTmp[5], cornerRadiiTmp[6], cornerRadiiTmp[7]);
            } else {
                // Preserve the existing squircle-only paint path for non-straight authored edges.
                // Such boxes do not advertise compatible coverage to material consumers.
                submitSpatialPaint(b, paint, UiMeshPaint.SQUIRCLE, 0f, thickness, fill, false,
                        box.squircleExponent(), 0f, 0f, 0f, 0f, 0f, 0f, 0f);
            }
            return;
        }
        if (rounded || chamfer) {
            int color = paint.solidColor();
            if (chamfer) {
                chamferedRectQuadAxes(b.x(), b.y(), b.width(), b.height(),
                        box.topLeft().cutX(), box.topLeft().cutY(), box.topRight().cutX(), box.topRight().cutY(),
                        box.bottomRight().cutX(), box.bottomRight().cutY(), box.bottomLeft().cutX(), box.bottomLeft().cutY(),
                        color, color, color, color);
            } else if (fill) {
                roundedRectCornersQuad(b.x(), b.y(), b.width(), b.height(),
                        box.topLeft().radiusX(), box.topRight().radiusX(), box.bottomRight().radiusX(), box.bottomLeft().radiusX(),
                        0.0f, color, color, color, color);
            } else if (safeStroke.enabled()) {
                roundedRectStrokeCorners(b.x(), b.y(), b.width(), b.height(),
                        box.topLeft().radiusX(), box.topRight().radiusX(), box.bottomRight().radiusX(), box.bottomLeft().radiusX(),
                        0.0f, safeStroke.thickness(), paint.solidColor());
            }
            return;
        }
        context.record(UiCommandKind.SHAPE);
        if (box.isSquircle()) {
            renderSquircleSdf(box, paint, safeStroke, fill);
        } else {
            renderFlexibleBoxFallback(box, paint, safeStroke, fill);
        }
    }

    private void submitSpatialPaint(UiRect bounds, UiPaint paint, int kind, float softness,
                                    float thickness, boolean fill, boolean innerStroke,
                                    float a0, float a1, float a2, float a3,
                                    float b0, float b1, float b2, float b3) {
        if (bounds.width() <= 0f || bounds.height() <= 0f || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())) return;
        if (!fill && thickness <= 0f) return;
        if (!Float.isFinite(thickness) || !Float.isFinite(softness) || !Float.isFinite(a0)
                || !Float.isFinite(a1) || !Float.isFinite(a2) || !Float.isFinite(a3)
                || !Float.isFinite(b0) || !Float.isFinite(b1) || !Float.isFinite(b2) || !Float.isFinite(b3)) {
            throw new IllegalArgumentException("Nonfinite spatial analytic geometry");
        }
        if (spatialPaint == null) spatialPaint = new UiMeshPaint();
        spatialPaint.set(bounds, paint);
        double outset = !fill && !innerStroke ? thickness * 0.5 : 0.0;
        UiRect support = outset == 0.0 ? bounds : UiRect.of(bounds.x() - outset, bounds.y() - outset,
                bounds.width() + 2.0 * outset, bounds.height() + 2.0 * outset);
        UiRect raster = UiProjectedRaster.padded(support, Math.max(0f, softness));
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = spatialPaint.gradientStops() == null
                    ? context.batches().getOrCreateGeometry(UiBatchDescriptors.PRIMITIVE,
                            raster.x(), raster.y(), (double) raster.x() + raster.width(), (double) raster.y() + raster.height())
                    : context.batches().getOrCreateGradient(spatialPaint.gradientStops());
            if (batch == null) return;
            batch.mesh.alpha = drawOpacity();
            spatialPaint.appendAnalyticQuad(batch.mesh, raster, kind, Math.max(0f, softness), thickness,
                    fill, innerStroke, a0, a1, a2, a3, b0, b1, b2, b3);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    public void roundedRect(double x, double y, double w, double h,
                            float radius, float softness, int argb) {
        roundedRectMasked(x, y, w, h, x, y, w, h, radius, softness, argb);
    }

    public void roundedRect(double x, double y, double w, double h,
                            float radius, int argb) {
        roundedRect(x, y, w, h, radius, 0.0f, argb);
    }

    public void roundedRect(double x, double y, double w, double h, float radius, Color color) {
        roundedRect(x, y, w, h, radius, color != null ? color.getRGB() : 0);
    }

    private void roundedRectMasked(double x, double y, double w, double h,
                                  double maskX, double maskY, double maskW, double maskH,
                                  float radius, float softness, int argb) {
        roundedRectMaskedQuad(x, y, w, h, maskX, maskY, maskW, maskH, radius, softness, argb, argb, argb, argb);
    }

    public void roundedRectStroke(double x, double y, double w, double h,
                                  float radius, float softness, float thickness, int argb) {
        roundedRectStrokeGradientQuad(x, y, w, h, radius, softness, thickness,
                argb, argb, argb, argb);
    }

    public void roundedRectStroke(double x, double y, double w, double h,
                                  float radius, float thickness, int argb) {
        roundedRectStroke(x, y, w, h, radius, 0.0f, thickness, argb);
    }

    public void roundedRectStrokeAngularGradient(double x, double y, double w, double h,
                                                 float radius, float softness, float thickness,
                                                 int startArgb, int endArgb, float offset) {
        roundedRectStrokeAngularGradient(x, y, w, h, radius, softness, thickness, startArgb, endArgb, offset,
                UiEffectPalette.of(new int[]{startArgb, endArgb}));
    }

    public void roundedRectStrokeAngularGradient(double x, double y, double w, double h,
                                                 float radius, float softness, float thickness,
                                                 int startArgb, int endArgb, float offset,
                                                 UiEffectPalette palette) {
        if (palette == null) return;
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.ROUNDED_STROKE_ANGULAR, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        int first = palette.color(0);
        float sr = ((first >>> 16) & 0xFF) / 255.0f;
        float sg = ((first >>> 8) & 0xFF) / 255.0f;
        float sb = (first & 0xFF) / 255.0f;
        float sa = ((first >>> 24) & 0xFF) / 255.0f;
        float clampedRadius = clampRoundedRadius(radius, w, h);
        float stroke = Math.max(0.0f, thickness);
        float phase = offset - (float) Math.floor(offset);
        double fringe = 2.0 + Math.max(0.0, softness) + stroke * 0.5;
        double qx = x - fringe, qy = y - fringe;
        double qr = x + w + fringe, qb = y + h + fringe;
        int i1 = angularVertex(mesh, qx, qy, x, y, w, h, clampedRadius, stroke, phase, sa, sr, sg, sb, palette);
        int i2 = angularVertex(mesh, qx, qb, x, y, w, h, clampedRadius, stroke, phase, sa, sr, sg, sb, palette);
        int i3 = angularVertex(mesh, qr, qb, x, y, w, h, clampedRadius, stroke, phase, sa, sr, sg, sb, palette);
        int i4 = angularVertex(mesh, qr, qy, x, y, w, h, clampedRadius, stroke, phase, sa, sr, sg, sb, palette);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    private static int angularVertex(MeshBuilder mesh, double px, double py,
                                     double x, double y, double w, double h,
                                     float radius, float stroke, float phase,
                                     float alpha, float r, float g, float b,
                                     UiEffectPalette palette) {
        mesh.vec2(px, py).local2(px, py).color(r, g, b, alpha)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, 0.0f, stroke, phase)
                .vec4(0.0f, palette.slotCount(), 0.0f, 0.0f)
                .vec4(0.0f, 0.0f, 0.0f, 0.0f);
        for (int i = 0; i < UiEffectPalette.SLOTS; i++) mesh.uint(palette.color(i));
        return mesh.next();
    }

    public void roundedRectStrokeCorners(double x, double y, double w, double h,
                                         float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                         float softness, float thickness, int argb) {
        roundedCornersQuad(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL,
                softness, Math.max(0.0f, thickness), false, argb, argb, argb, argb);
    }

    public void roundedRectStrokeCorners(double x, double y, double w, double h,
                                         float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                         float thickness, int argb) {
        roundedRectStrokeCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, 0.0f, thickness, argb);
    }

    public void roundedRectCorners(double x, double y, double w, double h,
                                   float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                   float softness, int argb) {
        roundedRectCornersQuad(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                softness,
                argb, argb, argb, argb);
    }

    public void roundedRectCorners(double x, double y, double w, double h,
                                   float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                   int argb) {
        roundedRectCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, 0.0f, argb);
    }

    public void roundedRectCornersQuad(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float softness,
                                       int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        roundedCornersQuad(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL,
                softness, 0f, true, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    private void roundedCornersQuad(double x, double y, double w, double h,
                                    float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                    float softness, float stroke, boolean fill,
                                    int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        UiCornerFit.normalizeCircular(w, h, radiusTL, radiusTR, radiusBR, radiusBL, cornerRadiiTmp);

        UiRect bounds = UiRect.of(x, y, w, h);
        context.sdfMeshWriter().submitSdfQuad(context, x, y, w, h,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft,
                bounds, UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, stroke, fill ? 1f : 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3],
                true, softness, 0.0);

        context.endAutoBatch(auto);
    }

    public void roundedRectCornersQuad(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        roundedRectCornersQuad(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, 0.0f,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public void roundedRectGradient(double x, double y, double w, double h,
                                    float radius, float softness,
                                    int startArgb, int endArgb, float angleDeg) {
        roundedRectGradient(x, y, w, h, radius, softness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void roundedRectGradient(double x, double y, double w, double h,
                                    float radius, int startArgb, int endArgb, float angleDeg) {
        roundedRectGradient(x, y, w, h, radius, 0.0f, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void roundedRectGradient(double x, double y, double w, double h,
                                    float radius, float softness,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) {
        if (startArgb == endArgb) {
            roundedRect(x, y, w, h, radius, softness, startArgb);
            return;
        }
        float r = clampRoundedRadius(radius, w, h);
        submitSpatialPaint(UiRect.of(x, y, w, h), UiPaint.linear(startArgb, endArgb, angleDeg, offsetPx),
                UiMeshPaint.CIRCULAR_BOX, softness, 0f, true, true, r, r, r, r, 0f, 0f, 0f, 0f);
    }

    public void roundedRectGradient(double x, double y, double w, double h,
                                    float radius,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) {
        roundedRectGradient(x, y, w, h, radius, 0.0f, startArgb, endArgb, angleDeg, offsetPx);
    }

    public void roundedProgressRectGradient(double x, double y, double w, double h,
                                            float radius, float softness,
                                            float progress,
                                            boolean fromRight,
                                            int startArgb, int endArgb,
                                            float angleDeg, float offsetPx) {
        if (w <= 0.0 || h <= 0.0) return;
        float p = Math.clamp(progress, 0.0f, 1.0f);
        if (p <= 0.0001f) return;
        if (p >= 0.9999f) {
            roundedRectGradient(x, y, w, h, radius, softness, startArgb, endArgb, angleDeg, offsetPx);
            return;
        }

        double fillW = Math.max(0.0, Math.min(w, w * p));
        double fillX = fromRight ? x + w - fillW : x;
        double clipX = fromRight ? fillX : x + fillW;
        int count = buildRoundedProgressRect(progressShapeTmp, rectShapeTmp, x, y, w, h, radius, clipX, fromRight);
        if (count < 3) return;
        context.pathMesh().polygonGradient(progressShapeTmp, count, fillX, y, fillW, h, startArgb, endArgb, angleDeg, offsetPx);
    }

    public void roundedProgressRectGradient(double x, double y, double w, double h,
                                            float radius,
                                            float progress,
                                            boolean fromRight,
                                            int startArgb, int endArgb,
                                            float angleDeg, float offsetPx) {
        roundedProgressRectGradient(x, y, w, h, radius, 0.0f, progress, fromRight,
                startArgb, endArgb, angleDeg, offsetPx);
    }

    public void roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float softness, float thickness,
                                          int startArgb, int endArgb, float angleDeg) {
        roundedRectStrokeGradient(x, y, w, h, radius, softness, thickness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float thickness,
                                          int startArgb, int endArgb, float angleDeg) {
        roundedRectStrokeGradient(x, y, w, h, radius, 0.0f, thickness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float softness, float thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        if (thickness <= 0f) return;
        if (startArgb == endArgb) {
            roundedRectStrokeGradientQuad(x, y, w, h, radius, softness, thickness, startArgb, startArgb, startArgb, startArgb);
            return;
        }
        float r = clampRoundedRadius(radius, w, h);
        submitSpatialPaint(UiRect.of(x, y, w, h), UiPaint.linear(startArgb, endArgb, angleDeg, offsetPx),
                UiMeshPaint.CIRCULAR_BOX, softness, thickness, false, true, r, r, r, r, 0f, 0f, 0f, 0f);
    }

    public void roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        roundedRectStrokeGradient(x, y, w, h, radius, 0.0f, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public void roundedRectGradientQuad(double x, double y, double w, double h,
                                        float radius, float softness,
                                        int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        roundedRectMaskedQuad(x, y, w, h, x, y, w, h, radius, softness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public void roundedRectGradientQuad(double x, double y, double w, double h,
                                        float radius,
                                        int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        roundedRectGradientQuad(x, y, w, h, radius, 0.0f, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public void roundedRectMaskedQuad(double x, double y, double w, double h,
                                      double maskX, double maskY, double maskW, double maskH,
                                      float radius, float softness,
                                      int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        float clampedRadius = clampRoundedRadius(radius, maskW, maskH);
        UiFastShapeParams params = UiFastShapeParams.rounded(clampedRadius, UiStroke.NONE, true, softness);
        UiRect bounds = UiRect.of(maskX, maskY, maskW, maskH);
        context.sdfMeshWriter().submitSdfQuad(context, x, y, w, h,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft,
                bounds, params.kind(), params.shape(), params.strokeWidth(), params.flags(),
                0f, 0f, 0f, 0f, x == maskX && y == maskY && w == maskW && h == maskH, softness, 0.0);

        context.endAutoBatch(auto);
    }

    public void roundedRectStrokeGradientQuad(double x, double y, double w, double h,
                                              float radius, float softness, float thickness,
                                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        float clampedRadius = clampRoundedRadius(radius, w, h);
        float stroke = Math.max(0.0f, thickness);
        UiFastShapeParams params = UiFastShapeParams.rounded(clampedRadius, UiStroke.of(stroke), false, softness);
        UiRect bounds = UiRect.of(x, y, w, h);
        context.sdfMeshWriter().submitSdfQuad(context, x, y, w, h,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft,
                bounds, params.kind(), params.shape(), params.strokeWidth(), params.flags(),
                0f, 0f, 0f, 0f, true, softness, 0.0);

        context.endAutoBatch(auto);
    }

    public void roundedRectStrokeGradientQuad(double x, double y, double w, double h,
                                              float radius, float thickness,
                                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        roundedRectStrokeGradientQuad(x, y, w, h, radius, 0.0f, thickness,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    public void quadGradientLinear(double x, double y, double width, double height,
                                   int startArgb, int endArgb, float angleDeg) {
        quadGradientLinear(x, y, width, height, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void quadGradientLinear(double x, double y, double width, double height,
                                   int startArgb, int endArgb, float angleDeg, float offsetPx) {
        computeLinearGradientColors((float) width, (float) height, startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        context.submit(combatant.client.render.engine.renderer.ui.primitive.UiRectComponent.fill(
                x, y, width, height, gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3]));
    }

    public void quadStrokeGradientLinear(double x, double y, double width, double height,
                                         float thickness,
                                         int startArgb, int endArgb, float angleDeg) {
        quadStrokeGradientLinear(x, y, width, height, thickness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void quadStrokeGradientLinear(double x, double y, double width, double height,
                                         float thickness,
                                         int startArgb, int endArgb, float angleDeg, float offsetPx) {
        roundedRectStrokeGradient(x, y, width, height, 0.0f, 0.0f, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public void chamferedRect(double x, double y, double width, double height, double chamfer, int argb) {
        chamferedRectQuad(x, y, width, height, chamfer, argb, argb, argb, argb);
    }

    public void chamferedRect(double x, double y, double width, double height,
                              double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                              int argb) {
        chamferedRectQuad(x, y, width, height,
                chamferTL, chamferTR, chamferBR, chamferBL,
                argb, argb, argb, argb);
    }

    public void chamferedRectGradient(double x, double y, double width, double height,
                                      double chamfer, int startArgb, int endArgb, float angleDeg, float offsetPx) {
        chamferedRectGradient(x, y, width, height, chamfer, chamfer, chamfer, chamfer,
                startArgb, endArgb, angleDeg, offsetPx);
    }

    public void chamferedRectGradient(double x, double y, double width, double height,
                                      double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                      int startArgb, int endArgb, float angleDeg, float offsetPx) {
        if (startArgb == endArgb) {
            chamferedRect(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, startArgb);
            return;
        }
        UiCornerFit.normalizeCircular(width, height, chamferTL, chamferTR, chamferBR, chamferBL, cornerRadiiTmp);
        submitSpatialPaint(UiRect.of(x, y, width, height), UiPaint.linear(startArgb, endArgb, angleDeg, offsetPx),
                UiMeshPaint.CHAMFER_BOX, 0f, 0f, true, true,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3],
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
    }

    public void chamferedRectStroke(double x, double y, double width, double height,
                                    double chamfer, double thickness, int argb) {
        chamferedRectStrokeQuad(x, y, width, height, chamfer, thickness, argb, argb, argb, argb);
    }

    public void chamferedRectStroke(double x, double y, double width, double height,
                                    double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                    double thickness, int argb) {
        chamferedRectStrokeQuad(x, y, width, height,
                chamferTL, chamferTR, chamferBR, chamferBL,
                thickness, argb, argb, argb, argb);
    }

    public void chamferedRectStrokeGradient(double x, double y, double width, double height,
                                            double chamfer, double thickness,
                                            int startArgb, int endArgb, float angleDeg, float offsetPx) {
        chamferedRectStrokeGradient(x, y, width, height, chamfer, chamfer, chamfer, chamfer,
                thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    public void chamferedRectStrokeGradient(double x, double y, double width, double height,
                                            double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                            double thickness,
                                            int startArgb, int endArgb, float angleDeg, float offsetPx) {
        if (thickness <= 0.0) return;
        if (startArgb == endArgb) {
            chamferedRectStroke(x, y, width, height, chamferTL, chamferTR, chamferBR, chamferBL, thickness, startArgb);
            return;
        }
        UiCornerFit.normalizeCircular(width, height, chamferTL, chamferTR, chamferBR, chamferBL, cornerRadiiTmp);
        submitSpatialPaint(UiRect.of(x, y, width, height), UiPaint.linear(startArgb, endArgb, angleDeg, offsetPx),
                UiMeshPaint.CHAMFER_BOX, 0f, (float) thickness, false, true,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3],
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
    }

    private void chamferedRectQuad(double x, double y, double w, double h,
                                  double chamfer,
                                  int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        chamferedRectQuad(x, y, w, h,
                chamfer, chamfer, chamfer, chamfer,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    private void chamferedRectQuad(double x, double y, double w, double h,
                                  double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                  int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        chamferedRectQuadAxes(x, y, w, h,
                chamferTL, chamferTL, chamferTR, chamferTR,
                chamferBR, chamferBR, chamferBL, chamferBL,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    private void chamferedRectQuadAxes(double x, double y, double w, double h,
                                      double chamferTLX, double chamferTLY,
                                      double chamferTRX, double chamferTRY,
                                      double chamferBRX, double chamferBRY,
                                      double chamferBLX, double chamferBLY,
                                      int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int tlA = (cTopLeft >>> 24) & 0xFF;
        int tlR = (cTopLeft >>> 16) & 0xFF;
        int tlG = (cTopLeft >>> 8) & 0xFF;
        int tlB = cTopLeft & 0xFF;
        int trA = (cTopRight >>> 24) & 0xFF;
        int trR = (cTopRight >>> 16) & 0xFF;
        int trG = (cTopRight >>> 8) & 0xFF;
        int trB = cTopRight & 0xFF;
        int brA = (cBottomRight >>> 24) & 0xFF;
        int brR = (cBottomRight >>> 16) & 0xFF;
        int brG = (cBottomRight >>> 8) & 0xFF;
        int brB = cBottomRight & 0xFF;
        int blA = (cBottomLeft >>> 24) & 0xFF;
        int blR = (cBottomLeft >>> 16) & 0xFF;
        int blG = (cBottomLeft >>> 8) & 0xFF;
        int blB = cBottomLeft & 0xFF;

        UiCornerFit.normalizeAxes(w, h, chamferTLX, chamferTLY, chamferTRX, chamferTRY,
                chamferBRX, chamferBRY, chamferBLX, chamferBLY, cornerRadiiTmp);
        float tlX = cornerRadiiTmp[0], trX = cornerRadiiTmp[1], brX = cornerRadiiTmp[2], blX = cornerRadiiTmp[3];
        float tlY = cornerRadiiTmp[4], trY = cornerRadiiTmp[5], brY = cornerRadiiTmp[6], blY = cornerRadiiTmp[7];

        UiRect bounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y, cTopLeft, bounds,
                UiFastShapeParams.KIND_CHAMFER, 0f, 1f, 0f,
                tlX, trX, brX, blX, tlY, trY, brY, blY);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y + h, cBottomLeft, bounds,
                UiFastShapeParams.KIND_CHAMFER, 0f, 1f, 0f,
                tlX, trX, brX, blX, tlY, trY, brY, blY);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y + h, cBottomRight, bounds,
                UiFastShapeParams.KIND_CHAMFER, 0f, 1f, 0f,
                tlX, trX, brX, blX, tlY, trY, brY, blY);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y, cTopRight, bounds,
                UiFastShapeParams.KIND_CHAMFER, 0f, 1f, 0f,
                tlX, trX, brX, blX, tlY, trY, brY, blY);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    private void chamferedRectStrokeQuad(double x, double y, double w, double h,
                                        double chamfer, double thickness,
                                        int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        chamferedRectStrokeQuad(x, y, w, h,
                chamfer, chamfer, chamfer, chamfer,
                thickness, cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    private void chamferedRectStrokeQuad(double x, double y, double w, double h,
                                        double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                        double thickness,
                                        int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int tlA = (cTopLeft >>> 24) & 0xFF;
        int tlR = (cTopLeft >>> 16) & 0xFF;
        int tlG = (cTopLeft >>> 8) & 0xFF;
        int tlB = cTopLeft & 0xFF;
        int trA = (cTopRight >>> 24) & 0xFF;
        int trR = (cTopRight >>> 16) & 0xFF;
        int trG = (cTopRight >>> 8) & 0xFF;
        int trB = cTopRight & 0xFF;
        int brA = (cBottomRight >>> 24) & 0xFF;
        int brR = (cBottomRight >>> 16) & 0xFF;
        int brG = (cBottomRight >>> 8) & 0xFF;
        int brB = cBottomRight & 0xFF;
        int blA = (cBottomLeft >>> 24) & 0xFF;
        int blR = (cBottomLeft >>> 16) & 0xFF;
        int blG = (cBottomLeft >>> 8) & 0xFF;
        int blB = cBottomLeft & 0xFF;
        UiCornerFit.normalizeCircular(w, h, chamferTL, chamferTR, chamferBR, chamferBL, cornerRadiiTmp);
        float stroke = (float) Math.max(0.0, thickness);

        UiRect bounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y, cTopLeft, bounds,
                UiFastShapeParams.KIND_CHAMFER, stroke, 0f, 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3],
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y + h, cBottomLeft, bounds,
                UiFastShapeParams.KIND_CHAMFER, stroke, 0f, 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3],
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y + h, cBottomRight, bounds,
                UiFastShapeParams.KIND_CHAMFER, stroke, 0f, 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3],
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y, cTopRight, bounds,
                UiFastShapeParams.KIND_CHAMFER, stroke, 0f, 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3],
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void notchedRect(double x, double y, double width, double height,
                            double notchWidth, double notchDepth, int argb) {
        int count = buildNotchedRect(rectShapeTmp, x, y, width, height, notchWidth, notchDepth);
        context.pathMesh().polygon(rectShapeTmp, count, argb);
    }

    public void notchedRectGradient(double x, double y, double width, double height,
                                    double notchWidth, double notchDepth,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) {
        int count = buildNotchedRect(rectShapeTmp, x, y, width, height, notchWidth, notchDepth);
        context.pathMesh().polygonGradient(rectShapeTmp, count, x, y, width, height, startArgb, endArgb, angleDeg, offsetPx);
    }

    public void notchedRectStroke(double x, double y, double width, double height,
                                  double notchWidth, double notchDepth, double thickness, int argb) {
        int count = buildNotchedRect(rectShapeTmp, x, y, width, height, notchWidth, notchDepth);
        context.pathMesh().polygonStroke(rectShapeTmp, count, thickness, true, argb);
    }

    public void notchedRectStrokeGradient(double x, double y, double width, double height,
                                          double notchWidth, double notchDepth, double thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        int count = buildNotchedRect(rectShapeTmp, x, y, width, height, notchWidth, notchDepth);
        context.pathMesh().polylineLinearGradient(rectShapeTmp, count, thickness, true,
                x, y, width, height, startArgb, endArgb, angleDeg, offsetPx, false);
    }

    public void beveledRect(double x, double y, double width, double height,
                            double bevel, int fillArgb, int highlightArgb, int shadowArgb) {
        chamferedRect(x, y, width, height, bevel, fillArgb);
        double t = Math.max(1.0, Math.min(Math.min(Math.abs(width), Math.abs(height)) * 0.25, bevel));
        connectorTmp[0] = x + bevel;
        connectorTmp[1] = y;
        connectorTmp[2] = x + width - bevel;
        connectorTmp[3] = y;
        connectorTmp[4] = x + width;
        connectorTmp[5] = y + bevel;
        context.pathMesh().polyline(connectorTmp, 3, t, false, highlightArgb, false);
        connectorTmp[0] = x + width;
        connectorTmp[1] = y + height - bevel;
        connectorTmp[2] = x + width - bevel;
        connectorTmp[3] = y + height;
        connectorTmp[4] = x + bevel;
        connectorTmp[5] = y + height;
        connectorTmp[6] = x;
        connectorTmp[7] = y + height - bevel;
        context.pathMesh().polyline(connectorTmp, 4, t, false, shadowArgb, false);
    }

    public void beveledRectStroke(double x, double y, double width, double height,
                                  double bevel, double thickness, int argb) {
        chamferedRectStroke(x, y, width, height, bevel, thickness, argb);
    }

    public void beveledRectGradient(double x, double y, double width, double height,
                                    double bevel, int startArgb, int endArgb,
                                    int highlightArgb, int shadowArgb, float angleDeg, float offsetPx) {
        chamferedRectGradient(x, y, width, height, bevel, startArgb, endArgb, angleDeg, offsetPx);
        double t = Math.max(1.0, Math.min(Math.min(Math.abs(width), Math.abs(height)) * 0.25, bevel));
        connectorTmp[0] = x + bevel;
        connectorTmp[1] = y;
        connectorTmp[2] = x + width - bevel;
        connectorTmp[3] = y;
        connectorTmp[4] = x + width;
        connectorTmp[5] = y + bevel;
        context.pathMesh().polyline(connectorTmp, 3, t, false, highlightArgb, false);
        connectorTmp[0] = x + width;
        connectorTmp[1] = y + height - bevel;
        connectorTmp[2] = x + width - bevel;
        connectorTmp[3] = y + height;
        connectorTmp[4] = x + bevel;
        connectorTmp[5] = y + height;
        connectorTmp[6] = x;
        connectorTmp[7] = y + height - bevel;
        context.pathMesh().polyline(connectorTmp, 4, t, false, shadowArgb, false);
    }

    public void beveledRectStrokeGradient(double x, double y, double width, double height,
                                          double bevel, double thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        chamferedRectStrokeGradient(x, y, width, height, bevel, thickness, startArgb, endArgb, angleDeg, offsetPx);
    }

    private void renderFlexibleBoxFallback(UiBoxShape box, UiPaint paint, UiStroke stroke, boolean fill) {
        if (box == null || paint == null) return;
        int count = UiBoxPathBuilder.write(box, rectShapeTmp, rectShapeTmp.length / 2);
        if (count < 3) return;
        if (fill) {
            context.pathMesh().polygonPaint(rectShapeTmp, count, box.bounds(), paint);
        } else if (stroke != null && stroke.enabled()) {
            context.pathMesh().polylinePaint(rectShapeTmp, count, true, stroke, box.bounds(), paint);
        }
    }

    private void renderSquircleSdf(UiBoxShape box, UiPaint paint, UiStroke stroke, boolean fill) {
        if (box == null || paint == null) return;
        UiRect bounds = box.bounds();
        double x = bounds.x();
        double y = bounds.y();
        double w = bounds.width();
        double h = bounds.height();
        if (w <= 0.0 || h <= 0.0 || (!fill && (stroke == null || !stroke.enabled()))) return;

        boolean auto = context.beginAutoBatch();
        int color = paint.solidColor();

        UiFastShapeParams params = UiFastShapeParams.squircle(box, fill ? UiStroke.NONE : stroke, fill);
        double strokeOutset = !fill && stroke != null ? stroke.thickness() * 0.5 : 0.0;
        context.sdfMeshWriter().submitSdfQuad(context, x, y, w, h, color, color, color, color,
                bounds, params.kind(), params.shape(), params.strokeWidth(), params.flags(),
                0f, 0f, 0f, 0f, true, 0f, strokeOutset);
        context.endAutoBatch(auto);
    }
}
