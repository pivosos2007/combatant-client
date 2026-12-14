/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCircle;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;

/** Uniform logical-to-target mapping for the closed geometry admitted by analytic clipping. */
public final class UiShapeProjection {
    private UiShapeProjection() {}

    /** Local coordinates map to origin + coordinate * scale; no fit or UV adjustment is applied. */
    public static UiShape closed(UiShape shape, float x, float y, float scale) {
        if (shape == null || !Float.isFinite(x) || !Float.isFinite(y)
                || !Float.isFinite(scale) || !(scale > 0f))
            throw new IllegalArgumentException("Invalid coverage projection");
        requireArea(shape.bounds());
        UiShape mapped = switch (shape) {
            case UiCircle circle -> UiShape.circle(
                    coordinate(circle.centerX(), x, scale), coordinate(circle.centerY(), y, scale),
                    coordinate(circle.radius(), 0f, scale));
            case UiBoxShape box -> projectBox(box, x, y, scale);
            case UiPolyline polygon -> projectPolygon(polygon, x, y, scale);
            default -> throw new IllegalArgumentException("Unsupported closed coverage geometry");
        };
        requireArea(mapped.bounds());
        return mapped;
    }

    private static UiBoxShape projectBox(UiBoxShape box, float x, float y, float scale) {
        UiRect b = box.bounds();
        var builder = UiBoxShape.rect(coordinate(b.x(), x, scale), coordinate(b.y(), y, scale),
                coordinate(b.width(), 0f, scale), coordinate(b.height(), 0f, scale));
        if (box.isSquircle()) builder.squircle(box.squircleExponent());
        else builder.form(box.form());
        return builder.corners(corner(box.topLeft(), scale), corner(box.topRight(), scale),
                        corner(box.bottomRight(), scale), corner(box.bottomLeft(), scale))
                .edges(edge(box.top(), scale), edge(box.right(), scale),
                        edge(box.bottom(), scale), edge(box.left(), scale)).build();
    }

    private static UiCornerSpec corner(UiCornerSpec c, float scale) {
        return new UiCornerSpec(c.kind(), coordinate(c.radiusX(), 0f, scale),
                coordinate(c.radiusY(), 0f, scale), coordinate(c.cutX(), 0f, scale),
                coordinate(c.cutY(), 0f, scale));
    }

    private static UiEdgeSpec edge(UiEdgeSpec e, float scale) {
        // Negative offset denotes the centered edge feature, not a length.
        if (!Float.isFinite(e.offset())) throw new IllegalArgumentException("Nonfinite coverage edge offset");
        return new UiEdgeSpec(e.kind(), e.offset() < 0f ? e.offset() : coordinate(e.offset(), 0f, scale),
                coordinate(e.size(), 0f, scale), coordinate(e.depth(), 0f, scale));
    }

    private static UiPolyline projectPolygon(UiPolyline polygon, float x, float y, float scale) {
        if (!polygon.supportsAnalyticClip()) throw new IllegalArgumentException("Unsupported coverage contour");
        var points = polygon.coordinates();
        double[] mapped = new double[Math.multiplyExact(points.size(), 2)];
        for (int i = 0; i < points.size(); i++) {
            mapped[2 * i] = coordinate(points.x(i), x, scale);
            mapped[2 * i + 1] = coordinate(points.y(i), y, scale);
        }
        var result = UiShape.polyline(mapped, points.size(), true);
        if (!result.supportsAnalyticClip()) throw new IllegalArgumentException("Collapsed projected coverage contour");
        return result;
    }

    private static float coordinate(double value, float origin, float scale) {
        float result = (float) (origin + value * scale);
        if (!Float.isFinite(result)) throw new IllegalArgumentException("Nonfinite projected coverage coordinate");
        return result;
    }

    private static void requireArea(UiRect bounds) {
        if (bounds == null || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || !Float.isFinite(bounds.x() + bounds.width()) || !Float.isFinite(bounds.y() + bounds.height())
                || !(bounds.width() > 0f) || !(bounds.height() > 0f)
                || !(bounds.x() + bounds.width() > bounds.x()) || !(bounds.y() + bounds.height() > bounds.y()))
            throw new IllegalArgumentException("Invalid coverage extent");
    }
}
