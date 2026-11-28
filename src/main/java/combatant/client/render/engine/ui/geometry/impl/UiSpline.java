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

public record UiSpline(UiPointSequence coordinates, boolean closed) implements UiShape {
    public UiSpline(double[] points, int count, boolean closed) {
        this(new UiPointSequence(points, count), closed);
    }

    public UiSpline {
        java.util.Objects.requireNonNull(coordinates, "coordinates");
    }

    @Override public UiRect bounds() { return coordinates.bounds(); }
}
