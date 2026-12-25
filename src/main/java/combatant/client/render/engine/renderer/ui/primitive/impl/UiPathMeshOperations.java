/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;

public final class UiPathMeshOperations {
    private UiPathMeshOperations() {}

    public record Connector2(double x1, double y1, double x2, double y2, double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().connector(x1, y1, x2, y2, thickness, argb);
        }
    }

    public record ConnectorGradient(double x1, double y1, double x2, double y2,
                                  double thickness, int startArgb, int endArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().connectorGradient(x1, y1, x2, y2, thickness, startArgb, endArgb);
        }
    }

    public record RoundedRectConnector(double x1, double y1, double w1, double h1, double radius1,
                                     double x2, double y2, double w2, double h2, double radius2,
                                     double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().roundedRectConnector(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, thickness, argb);
        }
    }

    public record RoundedRectConnectorGradient(double x1, double y1, double w1, double h1, double radius1,
                                             double x2, double y2, double w2, double h2, double radius2,
                                             double thickness, int startArgb, int endArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().roundedRectConnectorGradient(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, thickness, startArgb, endArgb);
        }
    }

    public record RoundedRectNodeGraphEdge(double x1, double y1, double w1, double h1, double radius1,
                                         double x2, double y2, double w2, double h2, double radius2,
                                         double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().roundedRectNodeGraphEdge(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, thickness, argb);
        }
    }

    public record RoundedRectNodeGraphEdgeGradient(double x1, double y1, double w1, double h1, double radius1,
                                                 double x2, double y2, double w2, double h2, double radius2,
                                                 double thickness, int startArgb, int endArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().roundedRectNodeGraphEdgeGradient(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, thickness, startArgb, endArgb);
        }
    }

    public record RoundedRectOrthogonalConnector2(double x1, double y1, double w1, double h1, double radius1,
                                               double x2, double y2, double w2, double h2, double radius2,
                                               double midX, double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().roundedRectOrthogonalConnector(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, midX, thickness, argb);
        }
    }

    public record RoundedRectOrthogonalConnectorGradient(double x1, double y1, double w1, double h1, double radius1,
                                                       double x2, double y2, double w2, double h2, double radius2,
                                                       double midX, double thickness, int startArgb, int endArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().roundedRectOrthogonalConnectorGradient(x1, y1, w1, h1, radius1, x2, y2, w2, h2, radius2, midX, thickness, startArgb, endArgb);
        }
    }

    public record OrthogonalConnector2(double x1, double y1, double x2, double y2,
                                    double midX, double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().orthogonalConnector(x1, y1, x2, y2, midX, thickness, argb);
        }
    }

    public record OrthogonalConnectorGradient(double x1, double y1, double x2, double y2,
                                            double midX, double thickness, int startArgb, int endArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().orthogonalConnectorGradient(x1, y1, x2, y2, midX, thickness, startArgb, endArgb);
        }
    }

    public record BezierConnector2(double x1, double y1,
                                double cx1, double cy1,
                                double cx2, double cy2,
                                double x2, double y2,
                                int segments,
                                double thickness,
                                int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().bezierConnector(x1, y1, cx1, cy1, cx2, cy2, x2, y2, segments, thickness, argb);
        }
    }

    public record BezierConnectorGradient2(double x1, double y1,
                                        double cx1, double cy1,
                                        double cx2, double cy2,
                                        double x2, double y2,
                                        int segments,
                                        double thickness,
                                        int startArgb,
                                        int endArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().bezierConnectorGradient(x1, y1, cx1, cy1, cx2, cy2, x2, y2, segments, thickness, startArgb, endArgb);
        }
    }

    public record NodeGraphEdge(double x1, double y1, double x2, double y2, double thickness, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().nodeGraphEdge(x1, y1, x2, y2, thickness, argb);
        }
    }

    public record NodeGraphEdgeGradient(double x1, double y1, double x2, double y2,
                                      double thickness, int startArgb, int endArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().nodeGraphEdgeGradient(x1, y1, x2, y2, thickness, startArgb, endArgb);
        }
    }

    public record Spline2(double[] points, int pointCount, double thickness, boolean closed, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().spline(points, pointCount, thickness, closed, argb);
        }
    }

    public record SplineGradient(double[] points, int pointCount, double thickness, boolean closed,
                               int startArgb, int endArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().splineGradient(points, pointCount, thickness, closed, startArgb, endArgb);
        }
    }

    public record SplineAreaGradient(double[] points, int pointCount, double baseline,
                                   int topStartArgb, int topEndArgb,
                                   int bottomStartArgb, int bottomEndArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().splineAreaGradient(points, pointCount, baseline, topStartArgb, topEndArgb, bottomStartArgb, bottomEndArgb);
        }
    }

    public record Polygon(double[] points, int pointCount, int argb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().polygon(points, pointCount, argb);
        }
    }

    public record Cable(double x1, double y1, double x2, double y2,
                        double thickness, int outerArgb, int innerArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().cable(x1, y1, x2, y2, thickness, outerArgb, innerArgb);
        }
    }

    public record CableGradient(double x1, double y1, double x2, double y2,
                                double thickness, int outerStartArgb, int outerEndArgb,
                                int innerStartArgb, int innerEndArgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.pathMesh().cableGradient(x1, y1, x2, y2, thickness, outerStartArgb, outerEndArgb, innerStartArgb, innerEndArgb);
        }
    }
}
