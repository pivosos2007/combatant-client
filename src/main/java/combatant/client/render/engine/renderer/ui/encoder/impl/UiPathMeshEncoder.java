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
import combatant.client.render.engine.renderer.ui.draw.UiPathDrawApi;
import combatant.client.render.engine.renderer.ui.draw.impl.UiMeshPaint;
import combatant.client.render.engine.renderer.ui.draw.impl.UiPathCoveragePayload;
import combatant.client.render.engine.ui.geometry.UiPathCurve;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPathAreaFill;
import combatant.client.render.engine.ui.material.UiPathStrokeLayer;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.awt.Color;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.appendPolygon;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.appendPaintedPolygon;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.roundedRectAnchor;

public final class UiPathMeshEncoder {
    private final UiDrawContext context;
    private final double[] connectorTmp = new double[64];
    private final double[] connectorAnchorTmp = new double[4];
    private final UiPathDrawApi pathDrawApi = new UiPathDrawApi();

    UiPathCoveragePayload pathCoverage() { return pathDrawApi.pathCoverage(); }
    private int[] polygonIndexTmp = new int[64];
    private int[] polygonVertexTmp = new int[64];
    private final UiMeshPaint meshPaint = new UiMeshPaint();

    public UiPathMeshEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void connector(double x1, double y1, double x2, double y2, double thickness, Color color) {
        connector(x1, y1, x2, y2, thickness, color != null ? color.getRGB() : 0);
    }

    public void connector(double x1, double y1, double x2, double y2, double thickness, int argb) {
        connectorTmp[0] = x1;
        connectorTmp[1] = y1;
        connectorTmp[2] = x2;
        connectorTmp[3] = y2;
        polyline(connectorTmp, 2, thickness, false, argb, true);
    }

    public void connectorGradient(double x1, double y1, double x2, double y2,
                                  double thickness, int startArgb, int endArgb) {
        connectorTmp[0] = x1;
        connectorTmp[1] = y1;
        connectorTmp[2] = x2;
        connectorTmp[3] = y2;
        polylineGradient(connectorTmp, 2, thickness, false, startArgb, endArgb, true);
    }

    public void cable(double x1, double y1, double x2, double y2,
                      double thickness, int outerArgb, int innerArgb) {
        connector(x1, y1, x2, y2, thickness + 2.0, outerArgb);
        connector(x1, y1, x2, y2, Math.max(1.0, thickness), innerArgb);
    }

    public void cableGradient(double x1, double y1, double x2, double y2,
                              double thickness, int outerStartArgb, int outerEndArgb,
                              int innerStartArgb, int innerEndArgb) {
        connectorGradient(x1, y1, x2, y2, thickness + 2.0, outerStartArgb, outerEndArgb);
        connectorGradient(x1, y1, x2, y2, Math.max(1.0, thickness), innerStartArgb, innerEndArgb);
    }

    public void roundedRectConnector(double x1, double y1, double w1, double h1, double radius1,
                                     double x2, double y2, double w2, double h2, double radius2,
                                     double thickness, int argb) {
        roundedRectAnchor(connectorAnchorTmp, 0, x1, y1, w1, h1, radius1, x2 + w2 * 0.5, y2 + h2 * 0.5);
        roundedRectAnchor(connectorAnchorTmp, 2, x2, y2, w2, h2, radius2, x1 + w1 * 0.5, y1 + h1 * 0.5);
        connector(connectorAnchorTmp[0], connectorAnchorTmp[1], connectorAnchorTmp[2], connectorAnchorTmp[3], thickness, argb);
    }

    public void roundedRectConnectorGradient(double x1, double y1, double w1, double h1, double radius1,
                                             double x2, double y2, double w2, double h2, double radius2,
                                             double thickness, int startArgb, int endArgb) {
        roundedRectAnchor(connectorAnchorTmp, 0, x1, y1, w1, h1, radius1, x2 + w2 * 0.5, y2 + h2 * 0.5);
        roundedRectAnchor(connectorAnchorTmp, 2, x2, y2, w2, h2, radius2, x1 + w1 * 0.5, y1 + h1 * 0.5);
        connectorGradient(connectorAnchorTmp[0], connectorAnchorTmp[1], connectorAnchorTmp[2], connectorAnchorTmp[3],
                thickness, startArgb, endArgb);
    }

    public void roundedRectNodeGraphEdge(double x1, double y1, double w1, double h1, double radius1,
                                         double x2, double y2, double w2, double h2, double radius2,
                                         double thickness, int argb) {
        roundedRectAnchor(connectorAnchorTmp, 0, x1, y1, w1, h1, radius1, x2 + w2 * 0.5, y2 + h2 * 0.5);
        roundedRectAnchor(connectorAnchorTmp, 2, x2, y2, w2, h2, radius2, x1 + w1 * 0.5, y1 + h1 * 0.5);
        nodeGraphEdge(connectorAnchorTmp[0], connectorAnchorTmp[1], connectorAnchorTmp[2], connectorAnchorTmp[3], thickness, argb);
    }

    public void roundedRectNodeGraphEdgeGradient(double x1, double y1, double w1, double h1, double radius1,
                                                 double x2, double y2, double w2, double h2, double radius2,
                                                 double thickness, int startArgb, int endArgb) {
        roundedRectAnchor(connectorAnchorTmp, 0, x1, y1, w1, h1, radius1, x2 + w2 * 0.5, y2 + h2 * 0.5);
        roundedRectAnchor(connectorAnchorTmp, 2, x2, y2, w2, h2, radius2, x1 + w1 * 0.5, y1 + h1 * 0.5);
        nodeGraphEdgeGradient(connectorAnchorTmp[0], connectorAnchorTmp[1], connectorAnchorTmp[2], connectorAnchorTmp[3],
                thickness, startArgb, endArgb);
    }

    public void roundedRectOrthogonalConnector(double x1, double y1, double w1, double h1, double radius1,
                                               double x2, double y2, double w2, double h2, double radius2,
                                               double thickness, int argb) {
        roundedRectOrthogonalConnector(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2,
                (x1 + w1 * 0.5 + x2 + w2 * 0.5) * 0.5, thickness, argb);
    }

    public void roundedRectOrthogonalConnector(double x1, double y1, double w1, double h1, double radius1,
                                               double x2, double y2, double w2, double h2, double radius2,
                                               double midX, double thickness, int argb) {
        roundedRectAnchor(connectorAnchorTmp, 0, x1, y1, w1, h1, radius1, x2 + w2 * 0.5, y2 + h2 * 0.5);
        roundedRectAnchor(connectorAnchorTmp, 2, x2, y2, w2, h2, radius2, x1 + w1 * 0.5, y1 + h1 * 0.5);
        orthogonalConnector(connectorAnchorTmp[0], connectorAnchorTmp[1], connectorAnchorTmp[2], connectorAnchorTmp[3],
                midX, thickness, argb);
    }

    public void roundedRectOrthogonalConnectorGradient(double x1, double y1, double w1, double h1, double radius1,
                                                       double x2, double y2, double w2, double h2, double radius2,
                                                       double midX, double thickness, int startArgb, int endArgb) {
        roundedRectAnchor(connectorAnchorTmp, 0, x1, y1, w1, h1, radius1, x2 + w2 * 0.5, y2 + h2 * 0.5);
        roundedRectAnchor(connectorAnchorTmp, 2, x2, y2, w2, h2, radius2, x1 + w1 * 0.5, y1 + h1 * 0.5);
        orthogonalConnectorGradient(connectorAnchorTmp[0], connectorAnchorTmp[1], connectorAnchorTmp[2], connectorAnchorTmp[3],
                midX, thickness, startArgb, endArgb);
    }

    public void orthogonalConnector(double x1, double y1, double x2, double y2,
                                    double thickness, int argb) {
        orthogonalConnector(x1, y1, x2, y2, (x1 + x2) * 0.5, thickness, argb);
    }

    public void orthogonalConnector(double x1, double y1, double x2, double y2,
                                    double midX, double thickness, int argb) {
        connectorTmp[0] = x1;
        connectorTmp[1] = y1;
        connectorTmp[2] = midX;
        connectorTmp[3] = y1;
        connectorTmp[4] = midX;
        connectorTmp[5] = y2;
        connectorTmp[6] = x2;
        connectorTmp[7] = y2;
        polyline(connectorTmp, 4, thickness, false, argb, true);
    }

    public void orthogonalConnectorGradient(double x1, double y1, double x2, double y2,
                                            double midX, double thickness, int startArgb, int endArgb) {
        connectorTmp[0] = x1;
        connectorTmp[1] = y1;
        connectorTmp[2] = midX;
        connectorTmp[3] = y1;
        connectorTmp[4] = midX;
        connectorTmp[5] = y2;
        connectorTmp[6] = x2;
        connectorTmp[7] = y2;
        polylineGradient(connectorTmp, 4, thickness, false, startArgb, endArgb, true);
    }

    public void bezierConnector(double x1, double y1,
                                double cx1, double cy1,
                                double cx2, double cy2,
                                double x2, double y2,
                                double thickness,
                                int argb) {
        bezierConnector(x1, y1, cx1, cy1, cx2, cy2, x2, y2, 20, thickness, argb);
    }

    public void bezierConnector(double x1, double y1,
                                double cx1, double cy1,
                                double cx2, double cy2,
                                double x2, double y2,
                                int segments,
                                double thickness,
                                int argb) {
        double t = Math.max(0.0, thickness);
        if (t <= 0.0) return;
        connectorTmp[0] = x1; connectorTmp[1] = y1;
        connectorTmp[2] = cx1; connectorTmp[3] = cy1;
        connectorTmp[4] = cx2; connectorTmp[5] = cy2;
        connectorTmp[6] = x2; connectorTmp[7] = y2;
        context.record(UiCommandKind.PATH);
        pathDrawApi.drawBezier(context.batches(), drawOpacity(), x1, y1, cx1, cy1, cx2, cy2, x2, y2,
                UiPathStrokeLayer.solid(t, argb));
    }

    public void bezierConnectorGradient(double x1, double y1,
                                        double cx1, double cy1,
                                        double cx2, double cy2,
                                        double x2, double y2,
                                        double thickness,
                                        int startArgb,
                                        int endArgb) {
        bezierConnectorGradient(x1, y1, cx1, cy1, cx2, cy2, x2, y2, 0, thickness, startArgb, endArgb);
    }

    public void bezierConnectorGradient(double x1, double y1,
                                        double cx1, double cy1,
                                        double cx2, double cy2,
                                        double x2, double y2,
                                        int segments,
                                        double thickness,
                                        int startArgb,
                                        int endArgb) {
        double t = Math.max(0.0, thickness);
        if (t <= 0.0) return;
        connectorTmp[0] = x1; connectorTmp[1] = y1;
        connectorTmp[2] = cx1; connectorTmp[3] = cy1;
        connectorTmp[4] = cx2; connectorTmp[5] = cy2;
        connectorTmp[6] = x2; connectorTmp[7] = y2;
        context.record(UiCommandKind.PATH);
        pathDrawApi.drawBezier(context.batches(), drawOpacity(), x1, y1, cx1, cy1, cx2, cy2, x2, y2,
                UiPathStrokeLayer.gradient(t, startArgb, endArgb));
    }

    public void nodeGraphEdge(double x1, double y1, double x2, double y2, double thickness, int argb) {
        double dx = Math.abs(x2 - x1);
        double c = Math.max(24.0, dx * 0.5);
        bezierConnector(x1, y1, x1 + c, y1, x2 - c, y2, x2, y2, thickness, argb);
    }

    public void nodeGraphEdgeGradient(double x1, double y1, double x2, double y2,
                                      double thickness, int startArgb, int endArgb) {
        double dx = Math.abs(x2 - x1);
        double c = Math.max(24.0, dx * 0.5);
        bezierConnectorGradient(x1, y1, x1 + c, y1, x2 - c, y2, x2, y2, thickness, startArgb, endArgb);
    }

    public void spline(double[] points, int pointCount, double thickness, boolean closed, Color color) {
        spline(points, pointCount, thickness, closed, color != null ? color.getRGB() : 0);
    }

    public void spline(double[] points, int pointCount, double thickness, boolean closed, int argb) {
        if (points == null || pointCount < 2) return;
        double t = Math.max(0.0, thickness);
        if (t <= 0.0) return;
        context.record(UiCommandKind.PATH);
        pathDrawApi.draw(context.batches(), drawOpacity(), points, pointCount, UiPathCurve.SPLINE, closed,
                null, null, UiPathStrokeLayer.solid(t, argb));
    }

    public void splineGradient(double[] points, int pointCount, double thickness, boolean closed,
                               int startArgb, int endArgb) {
        if (points == null || pointCount < 2) return;
        double t = Math.max(0.0, thickness);
        if (t <= 0.0) return;
        context.record(UiCommandKind.PATH);
        pathDrawApi.draw(context.batches(), drawOpacity(), points, pointCount, UiPathCurve.SPLINE, closed,
                null, null, UiPathStrokeLayer.gradient(t, startArgb, endArgb));
    }

    public void splineAreaGradient(double[] points, int pointCount, double baseline,
                                   int topStartArgb, int topEndArgb,
                                   int bottomStartArgb, int bottomEndArgb) {
        if (points == null || pointCount < 2) return;
        context.record(UiCommandKind.PATH);
        pathDrawApi.draw(context.batches(), drawOpacity(), points, pointCount, UiPathCurve.SPLINE, false,
                new UiPathAreaFill(baseline, topStartArgb, topEndArgb, bottomStartArgb, bottomEndArgb),
                null, null);
    }

    public void polygon(double[] points, int pointCount, int argb) {
        polygonInternal(points, pointCount, argb, null);
    }

    public void polygonGradient(double[] points, int pointCount,
                                 double x, double y, double width, double height,
                                 int startArgb, int endArgb, float angleDeg, float offsetPx) {
        polygonPaint(points, pointCount, UiRect.of(x, y, width, height),
                UiPaint.linear(startArgb, endArgb, angleDeg, offsetPx));
    }

    public void polygonPaint(double[] points, int pointCount, UiRect bounds, UiPaint paint) {
        UiMeshPaint.requireColorPaint(paint);
        if (paint.isSolid()) {
            polygon(points, pointCount, paint.solidColor());
        } else {
            meshPaint.set(bounds, paint);
            polygonInternal(points, pointCount, 0, meshPaint);
        }
    }

    private void polygonInternal(double[] points, int pointCount, int argb, UiMeshPaint paint) {
        int count = Math.min(pointCount, points != null ? points.length / 2 : 0);
        if (count < 3) return;
        if (count > polygonIndexTmp.length) {
            int capacity = Math.max(count, polygonIndexTmp.length * 2);
            polygonIndexTmp = new int[capacity];
            polygonVertexTmp = new int[capacity];
        }
        context.record(UiCommandKind.PATH);
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = paint != null && paint.gradientStops() != null
                    ? context.batches().getOrCreateGradient(paint.gradientStops())
                    : context.batches().getOrCreate(
                            paint == null ? UiBatchDescriptors.SHAPE : UiBatchDescriptors.PRIMITIVE, null, null);
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = drawOpacity();
            if (paint == null) appendPolygon(mesh, points, count, polygonIndexTmp, polygonVertexTmp, argb);
            else appendPaintedPolygon(mesh, points, count, polygonIndexTmp, polygonVertexTmp, paint);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    public void polygonStroke(double[] points, int pointCount, double thickness, boolean closed, int argb) {
        polyline(points, pointCount, thickness, closed, argb, false);
    }

    public void polyline(double[] points, int pointCount, double thickness, boolean closed, int argb) {
        polyline(points, pointCount, thickness, closed, argb, false);
    }

    public void polyline(double[] points, int pointCount, double thickness, boolean closed, int argb, boolean roundCapsAndJoins) {
        if (points == null || pointCount < 2) return;
        double t = Math.max(0.0, thickness);
        if (t <= 0.0) return;

        UiStroke stroke = roundCapsAndJoins ? UiStroke.of(t).withRoundCapsAndJoins() : UiStroke.of(t);
        context.record(UiCommandKind.PATH);
        pathDrawApi.draw(context.batches(), drawOpacity(), points, pointCount, UiPathCurve.LINEAR, closed,
                null, null, new UiPathStrokeLayer(t, argb, argb, stroke.cap(), stroke.join()));
    }

    private void polylineGradient(double[] points, int pointCount, double thickness, boolean closed,
                                  int startArgb, int endArgb, boolean roundCapsAndJoins) {
        if (points == null || pointCount < 2) return;
        double t = Math.max(0.0, thickness);
        if (t <= 0.0) return;

        UiStroke stroke = roundCapsAndJoins ? UiStroke.of(t).withRoundCapsAndJoins() : UiStroke.of(t);
        context.record(UiCommandKind.PATH);
        pathDrawApi.draw(context.batches(), drawOpacity(), points, pointCount, UiPathCurve.LINEAR, closed,
                null, null, new UiPathStrokeLayer(t, startArgb, endArgb, stroke.cap(), stroke.join()));
    }

    public void polylineLinearGradient(double[] points, int pointCount, double thickness, boolean closed,
                                        double x, double y, double width, double height,
                                        int startArgb, int endArgb, float angleDeg, float offsetPx,
                                        boolean roundCapsAndJoins) {
        if (points == null || pointCount < 2) return;
        double t = Math.max(0.0, thickness);
        if (t <= 0.0) return;

        UiStroke stroke = roundCapsAndJoins ? UiStroke.of(t).withRoundCapsAndJoins() : UiStroke.of(t);
        polylinePaint(points, pointCount, closed, stroke, UiRect.of(x, y, width, height),
                UiPaint.linear(startArgb, endArgb, angleDeg, offsetPx));
    }

    public void polylinePaint(double[] points, int pointCount, boolean closed, UiStroke stroke,
                              UiRect bounds, UiPaint paint) {
        UiMeshPaint.requireColorPaint(paint);
        if (points == null || pointCount < 2 || stroke == null || !stroke.enabled()) return;
        context.record(UiCommandKind.PATH);
        pathDrawApi.drawPaintStroke(context.batches(), drawOpacity(), points, pointCount, closed, stroke, bounds, paint);
    }
}
