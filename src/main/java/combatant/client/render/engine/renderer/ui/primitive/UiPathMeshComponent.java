/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiPathMeshOperations;
import java.awt.Color;

public final class UiPathMeshComponent {
    private UiPathMeshComponent() {}

    public static UiDrawOperation connector(double x1, double y1, double x2, double y2, double thickness, Color color) {
        return connector(x1, y1, x2, y2, thickness, color != null ? color.getRGB() : 0);
    }

    public static UiDrawOperation connector(double x1, double y1, double x2, double y2, double thickness, int argb) {
        return new UiPathMeshOperations.Connector2(x1, y1, x2, y2, thickness, argb);
    }

    public static UiDrawOperation connectorGradient(double x1, double y1, double x2, double y2,
                                  double thickness, int startArgb, int endArgb) {
        return new UiPathMeshOperations.ConnectorGradient(x1, y1, x2, y2, thickness, startArgb, endArgb);
    }

    public static UiDrawOperation cable(double x1, double y1, double x2, double y2,
                      double thickness, int outerArgb, int innerArgb) {
        return new UiPathMeshOperations.Cable(x1, y1, x2, y2, thickness, outerArgb, innerArgb);
    }

    public static UiDrawOperation cableGradient(double x1, double y1, double x2, double y2,
                              double thickness, int outerStartArgb, int outerEndArgb,
                              int innerStartArgb, int innerEndArgb) {
        return new UiPathMeshOperations.CableGradient(x1, y1, x2, y2, thickness, outerStartArgb, outerEndArgb, innerStartArgb, innerEndArgb);
    }

    public static UiDrawOperation roundedRectConnector(double x1, double y1, double w1, double h1, double radius1,
                                     double x2, double y2, double w2, double h2, double radius2,
                                     double thickness, int argb) {
        return new UiPathMeshOperations.RoundedRectConnector(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, thickness, argb);
    }

    public static UiDrawOperation roundedRectConnectorGradient(double x1, double y1, double w1, double h1, double radius1,
                                             double x2, double y2, double w2, double h2, double radius2,
                                             double thickness, int startArgb, int endArgb) {
        return new UiPathMeshOperations.RoundedRectConnectorGradient(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, thickness, startArgb, endArgb);
    }

    public static UiDrawOperation roundedRectNodeGraphEdge(double x1, double y1, double w1, double h1, double radius1,
                                         double x2, double y2, double w2, double h2, double radius2,
                                         double thickness, int argb) {
        return new UiPathMeshOperations.RoundedRectNodeGraphEdge(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, thickness, argb);
    }

    public static UiDrawOperation roundedRectNodeGraphEdgeGradient(double x1, double y1, double w1, double h1, double radius1,
                                                 double x2, double y2, double w2, double h2, double radius2,
                                                 double thickness, int startArgb, int endArgb) {
        return new UiPathMeshOperations.RoundedRectNodeGraphEdgeGradient(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, thickness, startArgb, endArgb);
    }

    public static UiDrawOperation roundedRectOrthogonalConnector(double x1, double y1, double w1, double h1, double radius1,
                                               double x2, double y2, double w2, double h2, double radius2,
                                               double thickness, int argb) {
        return roundedRectOrthogonalConnector(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2,
                (x1 + w1 * 0.5 + x2 + w2 * 0.5) * 0.5, thickness, argb);
    }

    public static UiDrawOperation roundedRectOrthogonalConnector(double x1, double y1, double w1, double h1, double radius1,
                                               double x2, double y2, double w2, double h2, double radius2,
                                               double midX, double thickness, int argb) {
        return new UiPathMeshOperations.RoundedRectOrthogonalConnector2(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, midX, thickness, argb);
    }

    public static UiDrawOperation roundedRectOrthogonalConnectorGradient(double x1, double y1, double w1, double h1, double radius1,
                                                       double x2, double y2, double w2, double h2, double radius2,
                                                       double midX, double thickness, int startArgb, int endArgb) {
        return new UiPathMeshOperations.RoundedRectOrthogonalConnectorGradient(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, midX, thickness, startArgb, endArgb);
    }

    public static UiDrawOperation orthogonalConnector(double x1, double y1, double x2, double y2,
                                    double thickness, int argb) {
        return orthogonalConnector(x1, y1, x2, y2, (x1 + x2) * 0.5, thickness, argb);
    }

    public static UiDrawOperation orthogonalConnector(double x1, double y1, double x2, double y2,
                                    double midX, double thickness, int argb) {
        return new UiPathMeshOperations.OrthogonalConnector2(x1, y1, x2, y2, midX, thickness, argb);
    }

    public static UiDrawOperation orthogonalConnectorGradient(double x1, double y1, double x2, double y2,
                                            double midX, double thickness, int startArgb, int endArgb) {
        return new UiPathMeshOperations.OrthogonalConnectorGradient(x1, y1, x2, y2, midX, thickness, startArgb, endArgb);
    }

    public static UiDrawOperation bezierConnector(double x1, double y1,
                                double cx1, double cy1,
                                double cx2, double cy2,
                                double x2, double y2,
                                double thickness,
                                int argb) {
        return bezierConnector(x1, y1, cx1, cy1, cx2, cy2, x2, y2, 20, thickness, argb);
    }

    public static UiDrawOperation bezierConnector(double x1, double y1,
                                double cx1, double cy1,
                                double cx2, double cy2,
                                double x2, double y2,
                                int segments,
                                double thickness,
                                int argb) {
        return new UiPathMeshOperations.BezierConnector2(x1, y1, cx1, cy1, cx2, cy2, x2, y2, segments, thickness, argb);
    }

    public static UiDrawOperation bezierConnectorGradient(double x1, double y1,
                                        double cx1, double cy1,
                                        double cx2, double cy2,
                                        double x2, double y2,
                                        double thickness,
                                        int startArgb,
                                        int endArgb) {
        return bezierConnectorGradient(x1, y1, cx1, cy1, cx2, cy2, x2, y2, 0, thickness, startArgb, endArgb);
    }

    public static UiDrawOperation bezierConnectorGradient(double x1, double y1,
                                        double cx1, double cy1,
                                        double cx2, double cy2,
                                        double x2, double y2,
                                        int segments,
                                        double thickness,
                                        int startArgb,
                                        int endArgb) {
        return new UiPathMeshOperations.BezierConnectorGradient2(x1, y1, cx1, cy1, cx2, cy2, x2, y2, segments, thickness, startArgb, endArgb);
    }

    public static UiDrawOperation nodeGraphEdge(double x1, double y1, double x2, double y2, double thickness, int argb) {
        return new UiPathMeshOperations.NodeGraphEdge(x1, y1, x2, y2, thickness, argb);
    }

    public static UiDrawOperation nodeGraphEdgeGradient(double x1, double y1, double x2, double y2,
                                      double thickness, int startArgb, int endArgb) {
        return new UiPathMeshOperations.NodeGraphEdgeGradient(x1, y1, x2, y2, thickness, startArgb, endArgb);
    }

    public static UiDrawOperation spline(double[] points, int pointCount, double thickness, boolean closed, Color color) {
        return spline(points, pointCount, thickness, closed, color != null ? color.getRGB() : 0);
    }

    public static UiDrawOperation spline(double[] points, int pointCount, double thickness, boolean closed, int argb) {
        return new UiPathMeshOperations.Spline2(points, pointCount, thickness, closed, argb);
    }

    public static UiDrawOperation splineGradient(double[] points, int pointCount, double thickness, boolean closed,
                               int startArgb, int endArgb) {
        return new UiPathMeshOperations.SplineGradient(points, pointCount, thickness, closed, startArgb, endArgb);
    }

    public static UiDrawOperation splineAreaGradient(double[] points, int pointCount, double baseline,
                                   int topStartArgb, int topEndArgb,
                                   int bottomStartArgb, int bottomEndArgb) {
        return new UiPathMeshOperations.SplineAreaGradient(points, pointCount, baseline, topStartArgb, topEndArgb, bottomStartArgb, bottomEndArgb);
    }

    public static UiDrawOperation polygon(double[] points, int pointCount, int argb) {
        return new UiPathMeshOperations.Polygon(points, pointCount, argb);
    }

}
