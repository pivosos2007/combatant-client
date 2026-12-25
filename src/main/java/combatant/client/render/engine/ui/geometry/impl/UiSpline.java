/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiPathFillCoverage;

public record UiSpline(UiPointSequence coordinates, boolean closed) implements UiPathFillCoverage {
    public UiSpline(double[] points, int count, boolean closed) {
        this(new UiPointSequence(points, count), closed);
    }

    public UiSpline {
        java.util.Objects.requireNonNull(coordinates, "coordinates");
    }

    @Override public UiRect bounds() { return coordinates.bounds(); }
    @Override public void describePath(Sink sink) { sink.spline(coordinates, closed); }

    @Override public UiRect centerlineEnvelope() {
        // Uniform Catmull-Rom uses cubic controls displaced by at most one sixth of
        // the control hull's axis span. The curve remains in that expanded hull.
        UiRect b = bounds();
        double dx = b.width() / 6.0, dy = b.height() / 6.0;
        return UiRect.of(b.x() - dx, b.y() - dy, b.width() + 2 * dx, b.height() + 2 * dy);
    }
}
