/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** Shared segment predicates for finite, resolved contour coordinates. Touches count as intersections. */
public final class UiContourTopology {
    private UiContourTopology() {}

    public static double orientation(double ax, double ay, double bx, double by, double cx, double cy) {
        return (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
    }

    public static boolean intersects(double ax, double ay, double bx, double by,
                                     double cx, double cy, double dx, double dy) {
        if (Math.max(ax, bx) < Math.min(cx, dx) || Math.max(cx, dx) < Math.min(ax, bx)
                || Math.max(ay, by) < Math.min(cy, dy) || Math.max(cy, dy) < Math.min(ay, by)) return false;
        double ac = orientation(ax, ay, bx, by, cx, cy), ad = orientation(ax, ay, bx, by, dx, dy);
        double ca = orientation(cx, cy, dx, dy, ax, ay), cb = orientation(cx, cy, dx, dy, bx, by);
        return (ac > 0 && ad < 0 || ac < 0 && ad > 0)
                && (ca > 0 && cb < 0 || ca < 0 && cb > 0)
                || ac == 0 && onSegment(ax, ay, bx, by, cx, cy)
                || ad == 0 && onSegment(ax, ay, bx, by, dx, dy)
                || ca == 0 && onSegment(cx, cy, dx, dy, ax, ay)
                || cb == 0 && onSegment(cx, cy, dx, dy, bx, by);
    }

    /** Two nondegenerate edges incident to one vertex may touch there but may not overlap. */
    public static boolean incidentEdgesOverlap(double ax, double ay, double bx, double by, double cx, double cy) {
        return orientation(ax, ay, bx, by, cx, cy) == 0.0
                && (bx - ax) * (cx - ax) + (by - ay) * (cy - ay) > 0.0;
    }

    private static boolean onSegment(double ax, double ay, double bx, double by, double px, double py) {
        return px >= Math.min(ax, bx) && px <= Math.max(ax, bx)
                && py >= Math.min(ay, by) && py <= Math.max(ay, by);
    }
}
