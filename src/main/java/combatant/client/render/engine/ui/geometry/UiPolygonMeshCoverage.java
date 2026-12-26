/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** Simple closed contour coverage using the existing tessellator, without holes or curved edges.
 * Coordinates are immutable, absolute logical positions; bounds are their paint reference box.
 */
public interface UiPolygonMeshCoverage extends UiShape {
    UiPointSequence coordinates();
    boolean closed();

    /** A provider may opt out (for example a polygon whose authored rounding must be retained). */
    default boolean providesPolygonMeshCoverage() { return closed(); }

    /** Closed simple polygons with nondegenerate edges; coordinates are checked after local float conversion. */
    static boolean supports(UiPolygonMeshCoverage geometry) {
        if (geometry == null || !geometry.closed() || !geometry.providesPolygonMeshCoverage()) return false;
        return supports(geometry.coordinates(), geometry.bounds());
    }

    static boolean supports(UiPointSequence points, UiRect b) {
        if (points == null || b == null || !b.equals(points.bounds()) || points.size() < 3
                || !Float.isFinite(b.x()) || !Float.isFinite(b.y())
                || !Float.isFinite(b.width()) || !Float.isFinite(b.height())
                || !(b.width() > 0) || !(b.height() > 0)) return false;
        int n = points.size();
        double twiceArea = 0;
        for (int i = 0; i < n; i++) {
            double x = localX(points, b, i), y = localY(points, b, i);
            if (!Double.isFinite(x) || !Double.isFinite(y)) return false;
            int next = (i + 1) % n, after = (i + 2) % n;
            double dx = localX(points, b, next) - x, dy = localY(points, b, next) - y;
            if (dx == 0 && dy == 0) return false;
            double ex = localX(points, b, after) - localX(points, b, next), ey = localY(points, b, after) - localY(points, b, next);
            if (Math.abs(dx * ey - dy * ex) < 1e-8 && dx * ex + dy * ey < 0) return false;
            twiceArea += x * localY(points, b, next) - y * localX(points, b, next);
        }
        if (!Double.isFinite(twiceArea) || Math.abs(twiceArea) < 1e-8) return false;
        for (int i = 0; i < n; i++) {
            int next = (i + 1) % n;
            for (int j = i + 2; j < n; j++) {
                int end = (j + 1) % n;
                if (end != i && intersects(points, b, i, next, j, end)) return false;
            }
        }
        return true;
    }

    private static double localX(UiPointSequence points, UiRect b, int i) { return (float) (points.x(i) - b.x()); }
    private static double localY(UiPointSequence points, UiRect b, int i) { return (float) (points.y(i) - b.y()); }

    private static double orientation(UiPointSequence points, UiRect bounds, int a, int b, int c) {
        return (localX(points, bounds, b) - localX(points, bounds, a)) * (localY(points, bounds, c) - localY(points, bounds, a))
                - (localY(points, bounds, b) - localY(points, bounds, a)) * (localX(points, bounds, c) - localX(points, bounds, a));
    }

    private static boolean intersects(UiPointSequence points, UiRect bounds, int a, int b, int c, int d) {
        return UiContourTopology.intersects(localX(points, bounds, a), localY(points, bounds, a),
                localX(points, bounds, b), localY(points, bounds, b),
                localX(points, bounds, c), localY(points, bounds, c),
                localX(points, bounds, d), localY(points, bounds, d));
    }

    static boolean isConvexQuad(UiPolygonMeshCoverage geometry) {
        if (!geometry.closed() || geometry.coordinates().size() != 4) return false;
        UiPointSequence points = geometry.coordinates();
        UiRect bounds = geometry.bounds();
        double sign = 0;
        for (int i = 0; i < 4; i++) {
            int b = (i + 1) % 4;
            int c = (i + 2) % 4;
            double cross = orientation(points, bounds, i, b, c);
            if (!Double.isFinite(cross) || Math.abs(cross) < 1e-8) return false;
            if (i == 0) sign = Math.signum(cross);
            else if (sign != Math.signum(cross)) return false;
        }
        return true;
    }

}
