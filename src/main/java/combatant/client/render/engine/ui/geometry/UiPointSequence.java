/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

import java.util.Arrays;

public final class UiPointSequence {
    private final double[] points;
    private final UiRect bounds;

    public UiPointSequence(double[] source, int count) {
        int size = Math.max(0, Math.min(count, source != null ? source.length / 2 : 0));
        points = size == 0 ? new double[0] : Arrays.copyOf(source, size * 2);
        if (size == 0) {
            bounds = UiRect.of(0, 0, 0, 0);
        } else {
            double minX = points[0], maxX = minX, minY = points[1], maxY = minY;
            for (int i = 1; i < size; i++) {
                minX = Math.min(minX, x(i)); maxX = Math.max(maxX, x(i));
                minY = Math.min(minY, y(i)); maxY = Math.max(maxY, y(i));
            }
            bounds = UiRect.of(minX, minY, maxX - minX, maxY - minY);
        }
    }

    public int size() { return points.length / 2; }
    public double x(int index) { return points[index * 2]; }
    public double y(int index) { return points[index * 2 + 1]; }
    public UiRect bounds() { return bounds; }
    public void copyTo(double[] destination) {
        if (destination.length < points.length) throw new IllegalArgumentException("Coordinate buffer is too small");
        System.arraycopy(points, 0, destination, 0, points.length);
    }
    public double[] copy() { return points.clone(); }
}
