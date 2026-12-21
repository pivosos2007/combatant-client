/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

import combatant.client.render.engine.ui.geometry.impl.UiArc;
import combatant.client.render.engine.ui.geometry.impl.UiBezier;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCircle;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;
import combatant.client.render.engine.ui.geometry.impl.UiSpline;

public interface UiShape {
    UiRect bounds();

    static UiBoxShape rect(double x, double y, double width, double height) {
        return UiBoxShape.square(x, y, width, height);
    }

    static UiBoxShape box(UiBoxShape box) {
        return box != null ? box : UiBoxShape.square(0, 0, 0, 0);
    }

    static UiBoxShape roundedRect(double x, double y, double width, double height, double radius) {
        return UiBoxShape.rounded(x, y, width, height, radius);
    }

    static UiBoxShape roundedRect(double x, double y, double width, double height,
                                  double tl, double tr, double br, double bl) {
        return UiBoxShape.rect(x, y, width, height)
                .topLeft(UiCornerSpec.rounded(tl)).topRight(UiCornerSpec.rounded(tr))
                .bottomRight(UiCornerSpec.rounded(br)).bottomLeft(UiCornerSpec.rounded(bl)).build();
    }

    static UiBoxShape chamferedRect(double x, double y, double width, double height,
                                    double tl, double tr, double br, double bl) {
        return chamferedRectAxes(x, y, width, height, tl, tl, tr, tr, br, br, bl, bl);
    }

    static UiBoxShape chamferedRectAxes(double x, double y, double width, double height,
                                        double tlX, double tlY, double trX, double trY,
                                        double brX, double brY, double blX, double blY) {
        return UiBoxShape.rect(x, y, width, height)
                .topLeft(UiCornerSpec.chamfered(tlX, tlY)).topRight(UiCornerSpec.chamfered(trX, trY))
                .bottomRight(UiCornerSpec.chamfered(brX, brY)).bottomLeft(UiCornerSpec.chamfered(blX, blY)).build();
    }

    static UiCircle circle(double cx, double cy, double radius) {
        return new UiCircle(cx, cy, radius);
    }

    static UiArc arc(double cx, double cy, double radius, double startAngleDeg, double endAngleDeg) {
        return new UiArc(cx, cy, radius, startAngleDeg, endAngleDeg);
    }

    static UiPolyline polyline(double[] points, int pointCount, boolean closed) {
        return new UiPolyline(points, pointCount, closed);
    }

    static UiBezier bezier(double[] points, int pointCount) {
        return new UiBezier(points, pointCount);
    }

    static UiSpline spline(double[] points, int pointCount, boolean closed) {
        return new UiSpline(points, pointCount, closed);
    }
}
