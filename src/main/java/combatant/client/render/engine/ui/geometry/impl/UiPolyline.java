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

    public boolean supportsAnalyticClip() {
        if (!closed || coordinates.size() != 4) return false;
        double sign = 0;
        for (int i = 0; i < 4; i++) {
            int b = (i + 1) % 4;
            int c = (i + 2) % 4;
            double ax = coordinates.x(b) - coordinates.x(i);
            double ay = coordinates.y(b) - coordinates.y(i);
            double bx = coordinates.x(c) - coordinates.x(b);
            double by = coordinates.y(c) - coordinates.y(b);
            double cross = ax * by - ay * bx;
            if (!Double.isFinite(cross) || Math.abs(cross) < 1e-8) return false;
            if (i == 0) sign = Math.signum(cross);
            else if (sign != Math.signum(cross)) return false;
        }
        return true;
    }

    @Override public UiRect bounds() { return coordinates.bounds(); }
}
