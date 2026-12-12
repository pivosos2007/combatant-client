/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;

public record UiPolyline(UiPointSequence coordinates, boolean closed) implements UiShape {
    public UiPolyline(double[] points, int count, boolean closed) {
        this(new UiPointSequence(points, count), closed);
    }

    public UiPolyline {
        java.util.Objects.requireNonNull(coordinates, "coordinates");
    }

    public static final int INLINE_CLIP_VERTICES = 8;

    /** Closed simple polygons with nondegenerate edges; coordinates are checked after local float conversion. */
    public boolean supportsAnalyticClip() {
        int n = coordinates.size();
        if (!closed || n < 3) return false;
        UiRect b = bounds();
        if (!(b.width() > 0) || !(b.height() > 0)) return false;
        double twiceArea = 0;
        for (int i = 0; i < n; i++) {
            double x = localX(i), y = localY(i);
            if (!Double.isFinite(x) || !Double.isFinite(y)) return false;
            int next = (i + 1) % n, after = (i + 2) % n;
            double dx = localX(next) - x, dy = localY(next) - y;
            if (dx == 0 && dy == 0) return false;
            double ex = localX(after) - localX(next), ey = localY(after) - localY(next);
            if (Math.abs(dx * ey - dy * ex) < 1e-8 && dx * ex + dy * ey < 0) return false;
            twiceArea += x * localY(next) - y * localX(next);
        }
        if (!Double.isFinite(twiceArea) || Math.abs(twiceArea) < 1e-8) return false;
        for (int i = 0; i < n; i++) {
            int next = (i + 1) % n;
            for (int j = i + 2; j < n; j++) {
                int end = (j + 1) % n;
                if (end != i && intersects(i, next, j, end)) return false;
            }
        }
        return true;
    }

    private double localX(int i) { return (float) (coordinates.x(i) - bounds().x()); }
    private double localY(int i) { return (float) (coordinates.y(i) - bounds().y()); }

    private double orientation(int a, int b, int c) {
        return (localX(b) - localX(a)) * (localY(c) - localY(a))
                - (localY(b) - localY(a)) * (localX(c) - localX(a));
    }

    private boolean intersects(int a, int b, int c, int d) {
        double ac = orientation(a, b, c), ad = orientation(a, b, d);
        double ca = orientation(c, d, a), cb = orientation(c, d, b);
        return (ac > 0 && ad < 0 || ac < 0 && ad > 0)
                && (ca > 0 && cb < 0 || ca < 0 && cb > 0)
                || ac == 0 && onSegment(a, b, c)
                || ad == 0 && onSegment(a, b, d)
                || ca == 0 && onSegment(c, d, a)
                || cb == 0 && onSegment(c, d, b);
    }

    private boolean onSegment(int a, int b, int p) {
        double x = localX(p), y = localY(p);
        return x >= Math.min(localX(a), localX(b)) && x <= Math.max(localX(a), localX(b))
                && y >= Math.min(localY(a), localY(b)) && y <= Math.max(localY(a), localY(b));
    }

    public boolean isConvexQuad() {
        if (!closed || coordinates.size() != 4) return false;
        double sign = 0;
        for (int i = 0; i < 4; i++) {
            int b = (i + 1) % 4;
            int c = (i + 2) % 4;
            double cross = orientation(i, b, c);
            if (!Double.isFinite(cross) || Math.abs(cross) < 1e-8) return false;
            if (i == 0) sign = Math.signum(cross);
            else if (sign != Math.signum(cross)) return false;
        }
        return true;
    }

    @Override public UiRect bounds() { return coordinates.bounds(); }
}
