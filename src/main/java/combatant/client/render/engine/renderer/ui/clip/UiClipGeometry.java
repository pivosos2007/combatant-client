/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiAnalyticBoxCoverage;
import combatant.client.render.engine.ui.geometry.UiAnalyticFieldCoverage;
import combatant.client.render.engine.ui.geometry.UiMultiContourCoverage;
import combatant.client.render.engine.ui.geometry.UiPathFillCoverage;
import combatant.client.render.engine.ui.geometry.UiPathStrokeCoverage;
import combatant.client.render.engine.ui.geometry.UiPolygonMeshCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiAnalyticOutline;
import combatant.client.render.engine.ui.geometry.impl.UiBoxPathBuilder;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCircle;
import combatant.client.render.engine.ui.geometry.impl.UiEllipse;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;

/** Lowers closed shape boundaries to clip-table geometry, independently of transport. */
final class UiClipGeometry {
    private UiClipGeometry() {}

    static UiShape lower(UiShape shape) {
        if (shape == null || !validBounds(shape.bounds())) return null;
        if (shape instanceof UiCircle) return shape;
        if (shape instanceof UiEllipse ellipse) {
            UiRect b = ellipse.bounds();
            // Exponent two is the same ellipse distance used by analytic field paint.
            return UiBoxShape.squircle(b.x(), b.y(), b.width(), b.height(), 2.0);
        }
        if (shape instanceof UiPolygonMeshCoverage polygon) {
            if (!UiPolygonMeshCoverage.supports(polygon)) return null;
            return polygon instanceof UiPolyline contour ? contour : new UiPolyline(polygon.coordinates(), true);
        }
        if (shape instanceof UiBoxShape box) {
            if (box.supportsAnalyticClip()) return box;
            // Use the same contour builder as the nonanalytic box fill. A full buffer is
            // retried at a larger size, never submitted as a truncated closed contour.
            int capacity = 16;
            double[] points;
            int count;
            do {
                points = new double[Math.multiplyExact(capacity, 2)];
                count = UiBoxPathBuilder.write(box, points, capacity);
                if (count < capacity) break;
                capacity = Math.multiplyExact(capacity, 2);
            } while (true);
            if (count > 1 && Math.abs(points[(count - 1) * 2] - points[0]) < 0.0001
                    && Math.abs(points[(count - 1) * 2 + 1] - points[1]) < 0.0001) count--;
            UiPolyline contour = UiShape.polyline(points, count, true);
            return contour.supportsAnalyticClip() ? contour : null;
        }
        return null;
    }

    /** Generic clipping retains the bounds-only contract for non-area shapes. */
    static UiShape lower(UiShape shape, boolean allowBoundsFallback) {
        UiShape lowered = lower(shape);
        if (lowered != null || !allowBoundsFallback || shape == null) return lowered;
        // Unsupported area coverage must not expose pixels outside its authored boundary.
        if (shape instanceof UiAnalyticBoxCoverage || shape instanceof UiAnalyticFieldCoverage
                || shape instanceof UiMultiContourCoverage || shape instanceof UiAnalyticOutline
                || shape instanceof UiPathStrokeCoverage
                || shape instanceof UiPolygonMeshCoverage polygon && polygon.closed()
                || shape instanceof UiPathFillCoverage path && path.closed()) return null;
        UiRect bounds = shape.bounds();
        return validBounds(bounds) ? UiShape.rect(bounds.x(), bounds.y(), bounds.width(), bounds.height()) : null;
    }

    private static boolean validBounds(UiRect b) {
        return b != null && Float.isFinite(b.x()) && Float.isFinite(b.y())
                && Float.isFinite(b.width()) && Float.isFinite(b.height())
                && b.width() > 0 && b.height() > 0;
    }
}
