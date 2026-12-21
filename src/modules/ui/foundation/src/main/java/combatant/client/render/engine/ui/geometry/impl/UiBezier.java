/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiPathSource;

public record UiBezier(UiPointSequence coordinates) implements UiPathSource {
    public UiBezier(double[] points, int count) {
        this(new UiPointSequence(points, count));
    }

    public UiBezier {
        java.util.Objects.requireNonNull(coordinates, "coordinates");
    }

    @Override public UiRect bounds() { return coordinates.bounds(); }
    @Override public void describePath(Sink sink) { sink.cubicBezier(coordinates); }
}
