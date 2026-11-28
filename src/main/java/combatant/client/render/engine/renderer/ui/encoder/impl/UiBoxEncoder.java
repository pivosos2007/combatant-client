/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiFastShapeParams;
import combatant.client.render.engine.ui.geometry.UiBoxForm;
import combatant.client.render.engine.ui.geometry.UiCornerKind;
import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.geometry.UiPathCap;
import combatant.client.render.engine.ui.geometry.UiPathJoin;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.impl.UiBoxPathBuilder;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.awt.Color;
import net.minecraft.util.Mth;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.buildNotchedRect;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.buildRoundedProgressRect;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clampChamferAxis;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clampRoundedRadius;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.normalizeChamfers;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.normalizeCornerRadii;

public final class UiBoxEncoder {
    private final UiDrawContext context;
    private final int[] gradientTmp = new int[4];
    private final float[] cornerRadiiTmp = new float[4];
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
        UiStroke safeStroke = stroke == null ? UiStroke.NONE : stroke;
        // Rounded/square per-corner boxes must not fall back to polygon fills and
        // polyline strokes: the resulting segmented UI exhibits seams, jagged joins
        // and nonuniform antialiasing. Use the existing analytic SHAPE GPU path.
        // Complex corners/edges still require the flexible polygon path.
        if (isAnalyticRoundedBox(box) && (fill || paint.isSolid())) {
            UiRect b = box.bounds();
            float tl = box.topLeft().radiusX();
            float tr = box.topRight().radiusX();
            float br = box.bottomRight().radiusX();
            float bl = box.bottomLeft().radiusX();
            if (fill) {
                int cTL = paint.topLeft();
                int cTR = paint.topRight();
                int cBR = paint.bottomRight();
                int cBL = paint.bottomLeft();
                if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
                    computeLinearGradientColors((float) b.width(), (float) b.height(),
                            paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx(), gradientTmp);
                    cTL = gradientTmp[0];
                    cTR = gradientTmp[1];
                    cBR = gradientTmp[2];
                    cBL = gradientTmp[3];
                }
                roundedRectCornersQuad(b.x(), b.y(), b.width(), b.height(),
                        tl, tr, br, bl, 0.0f, cTL, cTR, cBR, cBL);
            } else if (safeStroke.enabled()) {
                roundedRectStrokeCorners(b.x(), b.y(), b.width(), b.height(),
                        tl, tr, br, bl, 0.0f, safeStroke.thickness(), paint.solidColor());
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

    private static boolean isAnalyticRoundedBox(UiBoxShape box) {
        if (box.form() != UiBoxForm.RECT || !box.hasOnlyStraightEdges()) return false;
        boolean rounded = false;
        for (int i = 0; i < 4; i++) {
            UiCornerSpec c = box.corner(i);
            if (c.kind() == UiCornerKind.SQUARE) continue;
            if (c.kind() != UiCornerKind.ROUNDED || Math.abs(c.radiusX() - c.radiusY()) > 0.001f)
                return false;
            rounded |= c.radiusX() > 0.001f;
        }
        return rounded;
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

        int sa = (startArgb >>> 24) & 0xFF;
        int sr = (startArgb >>> 16) & 0xFF;
        int sg = (startArgb >>> 8) & 0xFF;
        int sb = startArgb & 0xFF;
        float ea = ((endArgb >>> 24) & 0xFF) / 255.0f;
        float er = ((endArgb >>> 16) & 0xFF) / 255.0f;
        float eg = ((endArgb >>> 8) & 0xFF) / 255.0f;
        float eb = (endArgb & 0xFF) / 255.0f;
        float clampedRadius = clampRoundedRadius(radius, w, h);
        float stroke = Math.max(0.0f, thickness);
        float phase = offset - (float) Math.floor(offset);

        // Rasterize outside the mathematical stroke boundary as well. Keep the
        // original rounded-rectangle coordinates in SDF uniforms.
        double fringe = 2.0 + Math.max(0.0, softness) + stroke * 0.5;
        double qx = x - fringe, qy = y - fringe;
        double qr = x + w + fringe, qb = y + h + fringe;
        int i1 = mesh.vec2(qx, qy).local2(qx, qy).color(sr, sg, sb, sa).vec4(x, y, w, h).vec4(clampedRadius, 0.0f, stroke, phase).vec4(er, eg, eb, ea).next();
        int i2 = mesh.vec2(qx, qb).local2(qx, qb).color(sr, sg, sb, sa).vec4(x, y, w, h).vec4(clampedRadius, 0.0f, stroke, phase).vec4(er, eg, eb, ea).next();
        int i3 = mesh.vec2(qr, qb).local2(qr, qb).color(sr, sg, sb, sa).vec4(x, y, w, h).vec4(clampedRadius, 0.0f, stroke, phase).vec4(er, eg, eb, ea).next();
        int i4 = mesh.vec2(qr, qy).local2(qr, qy).color(sr, sg, sb, sa).vec4(x, y, w, h).vec4(clampedRadius, 0.0f, stroke, phase).vec4(er, eg, eb, ea).next();
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void roundedRectStrokeCorners(double x, double y, double w, double h,
                                         float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                         float softness, float thickness, int argb) {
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

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        normalizeCornerRadii(w, h, radiusTL, radiusTR, radiusBR, radiusBL, cornerRadiiTmp);
        float stroke = Math.max(0.0f, thickness);

        UiRect bounds = UiRect.of(x, y, w, h);
        // The SDF must shade outside the mathematical silhouette too. A tight quad
        // clips fractional-pixel coverage and produces stair-stepped outside edges.
        // v_Rect remains the original (unexpanded) bounds for exact SDF geometry.
        final double fringe = 2.0 + Math.max(0.0, softness);
        double qx = x - fringe, qy = y - fringe;
        double qRight = x + w + fringe, qBottom = y + h + fringe;
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, qx, qy, argb, bounds,
                UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, stroke, 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, qx, qBottom, argb, bounds,
                UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, stroke, 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, qRight, qBottom, argb, bounds,
                UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, stroke, 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, qRight, qy, argb, bounds,
                UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, stroke, 0f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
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
                0.0f,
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
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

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
        normalizeCornerRadii(w, h, radiusTL, radiusTR, radiusBR, radiusBL, cornerRadiiTmp);

        UiRect bounds = UiRect.of(x, y, w, h);
        // The SDF must shade outside the mathematical silhouette too. A tight quad
        // clips fractional-pixel coverage and produces stair-stepped outside edges.
        // v_Rect remains the original (unexpanded) bounds for exact SDF geometry.
        final double fringe = 2.0 + Math.max(0.0, softness);
        double qx = x - fringe, qy = y - fringe;
        double qRight = x + w + fringe, qBottom = y + h + fringe;
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, qx, qy, cTopLeft, bounds,
                UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, 0f, 1f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, qx, qBottom, cBottomLeft, bounds,
                UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, 0f, 1f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, qRight, qBottom, cBottomRight, bounds,
                UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, 0f, 1f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, qRight, qy, cTopRight, bounds,
                UiFastShapeParams.KIND_ROUNDED_CORNERS, softness, 0f, 1f,
                cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3]);
        mesh.quad(i1, i2, i3, i4);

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
        roundedRectGradient(x, y, w, h, radius, 0.0f, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void roundedRectGradient(double x, double y, double w, double h,
                                    float radius, int startArgb, int endArgb, float angleDeg) {
        roundedRectGradient(x, y, w, h, radius, 0.0f, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void roundedRectGradient(double x, double y, double w, double h,
                                    float radius, float softness,
                                    int startArgb, int endArgb, float angleDeg, float offsetPx) {
        computeLinearGradientColors((float) w, (float) h, startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        roundedRectGradientQuad(x, y, w, h, radius, 0.0f, gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3]);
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
        float p = Mth.clamp(progress, 0.0f, 1.0f);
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
        roundedRectStrokeGradient(x, y, w, h, radius, 0.0f, thickness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float thickness,
                                          int startArgb, int endArgb, float angleDeg) {
        roundedRectStrokeGradient(x, y, w, h, radius, 0.0f, thickness, startArgb, endArgb, angleDeg, 0.0f);
    }

    public void roundedRectStrokeGradient(double x, double y, double w, double h,
                                          float radius, float softness, float thickness,
                                          int startArgb, int endArgb, float angleDeg, float offsetPx) {
        computeLinearGradientColors((float) w, (float) h, startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        roundedRectStrokeGradientQuad(x, y, w, h, radius, 0.0f, thickness, gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3]);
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
        boolean warped = RenderWarpStack.active();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        float clampedRadius = clampRoundedRadius(radius, maskW, maskH);
        UiFastShapeParams params = UiFastShapeParams.rounded(clampedRadius, UiStroke.NONE, true, softness);
        UiRect bounds = UiRect.of(maskX, maskY, maskW, maskH);
        // An exact-bounds quad clips the outer half of analytically antialiased
        // edges; its coverage then jumps as the quad crosses pixel centers.
        // Keep the SDF bounds unchanged and add only rasterization fringe.
        if (!warped && x == maskX && y == maskY && w == maskW && h == maskH) {
            double fringe = 2.0 + Math.max(0.0, softness);
            x -= fringe;
            y -= fringe;
            w += fringe * 2.0;
            h += fringe * 2.0;
        }

        int i1;
        int i2;
        int i3;
        int i4;
        if (warped) {
            context.sdfMeshWriter().appendProjectedSdfQuad(mesh, x, y, w, h,
                    cTopLeft, cTopRight, cBottomRight, cBottomLeft,
                    bounds, params.kind(), params.shape(), params.strokeWidth(), params.flags(),
                    x == maskX && y == maskY && w == maskW && h == maskH, softness);
            context.endAutoBatch(auto);
            return;
        } else {
            mesh.ensureQuadCapacity();
            i1 = UiSdfMeshWriter.appendShapeVertex(mesh, x, y, cTopLeft, bounds, params);
            i2 = UiSdfMeshWriter.appendShapeVertex(mesh, x, y + h, cBottomLeft, bounds, params);
            i3 = UiSdfMeshWriter.appendShapeVertex(mesh, x + w, y + h, cBottomRight, bounds, params);
            i4 = UiSdfMeshWriter.appendShapeVertex(mesh, x + w, y, cTopRight, bounds, params);
        }
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void roundedRectStrokeGradientQuad(double x, double y, double w, double h,
                                              float radius, float softness, float thickness,
                                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        boolean warped = RenderWarpStack.active();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        float clampedRadius = clampRoundedRadius(radius, w, h);
        float stroke = Math.max(0.0f, thickness);
        UiFastShapeParams params = UiFastShapeParams.rounded(clampedRadius, UiStroke.of(stroke), false, softness);
        UiRect bounds = UiRect.of(x, y, w, h);
        if (!warped) {
            double fringe = 2.0 + Math.max(0.0, softness);
            x -= fringe;
            y -= fringe;
            w += fringe * 2.0;
            h += fringe * 2.0;
        }

        int i1;
        int i2;
        int i3;
        int i4;
        if (warped) {
            context.sdfMeshWriter().appendProjectedSdfQuad(mesh, x, y, w, h,
                    cTopLeft, cTopRight, cBottomRight, cBottomLeft,
                    bounds, params.kind(), params.shape(), params.strokeWidth(), params.flags(), true, softness);
            context.endAutoBatch(auto);
            return;
        } else {
            mesh.ensureQuadCapacity();
            i1 = UiSdfMeshWriter.appendShapeVertex(mesh, x, y, cTopLeft, bounds, params);
            i2 = UiSdfMeshWriter.appendShapeVertex(mesh, x, y + h, cBottomLeft, bounds, params);
            i3 = UiSdfMeshWriter.appendShapeVertex(mesh, x + w, y + h, cBottomRight, bounds, params);
            i4 = UiSdfMeshWriter.appendShapeVertex(mesh, x + w, y, cTopRight, bounds, params);
        }
        mesh.quad(i1, i2, i3, i4);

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
        computeLinearGradientColors((float) width, (float) height, startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        chamferedRectQuad(x, y, width, height, chamfer, gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3]);
    }

    public void chamferedRectGradient(double x, double y, double width, double height,
                                      double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                      int startArgb, int endArgb, float angleDeg, float offsetPx) {
        computeLinearGradientColors((float) width, (float) height, startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        chamferedRectQuad(x, y, width, height,
                chamferTL, chamferTR, chamferBR, chamferBL,
                gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3]);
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
        computeLinearGradientColors((float) width, (float) height, startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        chamferedRectStrokeQuad(x, y, width, height, chamfer, thickness,
                gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3]);
    }

    public void chamferedRectStrokeGradient(double x, double y, double width, double height,
                                            double chamferTL, double chamferTR, double chamferBR, double chamferBL,
                                            double thickness,
                                            int startArgb, int endArgb, float angleDeg, float offsetPx) {
        computeLinearGradientColors((float) width, (float) height, startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        chamferedRectStrokeQuad(x, y, width, height,
                chamferTL, chamferTR, chamferBR, chamferBL,
                thickness, gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3]);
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
        normalizeChamfers(w, h,
                (float) chamferTL,
                (float) chamferTR,
                (float) chamferBR,
                (float) chamferBL,
                cornerRadiiTmp);
        chamferedRectQuadAxes(x, y, w, h,
                cornerRadiiTmp[0], cornerRadiiTmp[0],
                cornerRadiiTmp[1], cornerRadiiTmp[1],
                cornerRadiiTmp[2], cornerRadiiTmp[2],
                cornerRadiiTmp[3], cornerRadiiTmp[3],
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

        float tlX = clampChamferAxis(chamferTLX, w);
        float trX = clampChamferAxis(chamferTRX, w);
        float brX = clampChamferAxis(chamferBRX, w);
        float blX = clampChamferAxis(chamferBLX, w);
        float tlY = clampChamferAxis(chamferTLY, h);
        float trY = clampChamferAxis(chamferTRY, h);
        float brY = clampChamferAxis(chamferBRY, h);
        float blY = clampChamferAxis(chamferBLY, h);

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
        normalizeChamfers(w, h,
                (float) chamferTL,
                (float) chamferTR,
                (float) chamferBR,
                (float) chamferBL,
                cornerRadiiTmp);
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
            switch (paint.kind()) {
                case LINEAR_GRADIENT ->
                        context.pathMesh().polygonGradient(rectShapeTmp, count, box.bounds().x(), box.bounds().y(), box.bounds().width(), box.bounds().height(),
                                paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx());
                default -> context.pathMesh().polygon(rectShapeTmp, count, paint.solidColor());
            }
        } else if (stroke != null && stroke.enabled()) {
            if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
                context.pathMesh().polylineLinearGradient(rectShapeTmp, count, stroke.thickness(), true,
                        box.bounds().x(), box.bounds().y(), box.bounds().width(), box.bounds().height(),
                        paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx(),
                        stroke.join() == UiPathJoin.ROUND || stroke.cap() == UiPathCap.ROUND);
            } else {
                context.pathMesh().polyline(rectShapeTmp, count, stroke.thickness(), true, paint.solidColor(),
                        stroke.join() == UiPathJoin.ROUND || stroke.cap() == UiPathCap.ROUND);
            }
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
        boolean warped = RenderWarpStack.active();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }

        int cTL = paint.topLeft();
        int cTR = paint.topRight();
        int cBR = paint.bottomRight();
        int cBL = paint.bottomLeft();
        if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
            computeLinearGradientColors((float) w, (float) h,
                    paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx(), gradientTmp);
            cTL = gradientTmp[0];
            cTR = gradientTmp[1];
            cBR = gradientTmp[2];
            cBL = gradientTmp[3];
        }

        UiFastShapeParams params = UiFastShapeParams.squircle(box, fill ? UiStroke.NONE : stroke, fill);
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        double strokeOutset = !fill && stroke != null ? stroke.thickness() * 0.5 : 0.0;
        double qx = x - strokeOutset;
        double qy = y - strokeOutset;
        double qw = w + strokeOutset * 2.0;
        double qh = h + strokeOutset * 2.0;
        if (warped) {
            context.sdfMeshWriter().appendProjectedSdfQuad(mesh, qx, qy, qw, qh, cTL, cTR, cBR, cBL,
                    bounds, params.kind(), params.shape(), params.strokeWidth(), params.flags(), true, 0f);
        } else {
            mesh.ensureQuadCapacity();
            int i1 = UiSdfMeshWriter.appendShapeVertex(mesh, qx, qy, cTL, bounds, params);
            int i2 = UiSdfMeshWriter.appendShapeVertex(mesh, qx, qy + qh, cBL, bounds, params);
            int i3 = UiSdfMeshWriter.appendShapeVertex(mesh, qx + qw, qy + qh, cBR, bounds, params);
            int i4 = UiSdfMeshWriter.appendShapeVertex(mesh, qx + qw, qy, cTR, bounds, params);
            mesh.quad(i1, i2, i3, i4);
        }
        context.endAutoBatch(auto);
    }
}
