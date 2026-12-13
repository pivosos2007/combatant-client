/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiPolygonMeshCoverage;
import combatant.client.render.engine.ui.geometry.UiPathSource;

public record UiPolyline(UiPointSequence coordinates, boolean closed) implements UiPolygonMeshCoverage, UiPathSource {
    public UiPolyline(double[] points, int count, boolean closed) {
        this(new UiPointSequence(points, count), closed);
    }

    public UiPolyline {
        java.util.Objects.requireNonNull(coordinates, "coordinates");
    }

    public static final int INLINE_CLIP_VERTICES = 8;

    public boolean supportsAnalyticClip() { return UiPolygonMeshCoverage.supports(this); }
    public boolean isConvexQuad() { return UiPolygonMeshCoverage.isConvexQuad(this); }

    @Override public UiRect bounds() { return coordinates.bounds(); }
    @Override public void describePath(UiPathSource.Sink sink) { sink.polyline(coordinates, closed); }
}
