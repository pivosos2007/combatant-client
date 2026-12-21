/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiPathCurve;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.util.Objects;

public final class UiStreamPath implements UiShape {
    private double[] points = new double[0];
    private int count;
    private UiPathCurve curve = UiPathCurve.LINEAR;
    private boolean closed;
    private UiRect bounds;

    public UiStreamPath bind(double[] points, int count, UiPathCurve curve, boolean closed) {
        Objects.requireNonNull(points, "points");
        if (count < 0 || count > points.length / 2) throw new IllegalArgumentException("Path point count exceeds storage");
        this.points = points;
        this.count = count;
        this.curve = Objects.requireNonNull(curve, "curve");
        this.closed = closed;
        bounds = null;
        return this;
    }

    public double[] coordinates() { return points; }
    public int count() { return count; }
    public UiPathCurve curve() { return curve; }
    public boolean closed() { return closed; }

    @Override public UiRect bounds() {
        if (bounds != null) return bounds;
        if (count == 0) return bounds = UiRect.of(0, 0, 0, 0);
        double minX = points[0], maxX = minX, minY = points[1], maxY = minY;
        for (int i = 1; i < count; i++) {
            minX = Math.min(minX, points[i * 2]); maxX = Math.max(maxX, points[i * 2]);
            minY = Math.min(minY, points[i * 2 + 1]); maxY = Math.max(maxY, points[i * 2 + 1]);
        }
        return bounds = UiRect.of(minX, minY, maxX - minX, maxY - minY);
    }
}
