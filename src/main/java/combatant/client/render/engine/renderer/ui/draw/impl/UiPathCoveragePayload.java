/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.ui.geometry.UiPathSource;
import combatant.client.render.engine.ui.geometry.UiPathFillCoverage;
import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiPathStrokeCoverage;
import combatant.client.render.engine.uniform.MeshBuilder;

/** Render-thread path scratch shared by fill and stroke. The source is flattened by the existing
 * UiPathRenderer; a fill snapshots its resolved contour before strict polygon preparation.
 */
public final class UiPathCoveragePayload implements UiPathSource.Sink {
    private final UiPathRenderer renderer;
    private double[] input = new double[0];
    private int count;
    private boolean describing, described, closed;
    private UiRect bounds;

    public UiPathCoveragePayload(UiPathRenderer renderer) {
        this.renderer = java.util.Objects.requireNonNull(renderer, "renderer");
    }

    public UiRect prepare(UiPathStrokeCoverage geometry) {
        bounds = null;
        if (!UiPathStrokeCoverage.supports(geometry)) throw new IllegalArgumentException("Invalid material stroke coverage");
        resolve(geometry.source());
        bounds = renderer.preparePaintStrokeBounds(count, closed, geometry.stroke());
        return bounds;
    }

    /** Strict single-contour fill. No prepared stroke survives another source resolution. */
    public UiRect prepareFill(UiPathFillCoverage geometry, UiPolygonMeshPayload polygon) {
        bounds = null;
        polygon.invalidate();
        if (!UiPathFillCoverage.supports(geometry))
            throw new IllegalArgumentException("Material fill requires a closed path");
        resolve(geometry);
        if (!closed || count < 3) throw new IllegalArgumentException("Expected one nondegenerate closed contour");
        // The compiler owns mutable scratch. The polygon validator receives an immutable snapshot
        // of exactly the resolved range; its triangulation and fringe buffers are reused.
        polygon.prepare(new UiPointSequence(renderer.resolvedPoints(), count));
        return polygon.bounds();
    }

    private void resolve(UiPathSource source) {
        if (describing) throw new IllegalStateException("Recursive path description");
        described = false;
        count = 0;
        describing = true;
        try {
            source.describePath(this);
        } finally {
            describing = false;
        }
        if (!described) throw new IllegalArgumentException("Missing material path description");
    }

    private int requireSource(UiPointSequence points, boolean closed) {
        if (!describing || described) throw new IllegalStateException("Expected exactly one path description");
        described = true;
        this.closed = closed;
        int n = points.size();
        int capacity = renderer.resolvedPoints().length / 2;
        if (n < (closed ? 3 : 2) || n > capacity)
            throw new IllegalArgumentException("Material path source exceeds path compiler capacity or is empty");
        for (int i = 0; i < n; i++) {
            if (!Float.isFinite((float) points.x(i)) || !Float.isFinite((float) points.y(i)))
                throw new IllegalArgumentException("Nonfinite material path source");
        }
        return n;
    }

    private void copy(UiPointSequence points, int n) {
        int words = n * 2;
        if (input.length < words) input = new double[Math.max(words, Math.max(16, input.length * 2))];
        points.copyTo(input);
    }

    @Override public void polyline(UiPointSequence points, boolean closed) {
        int n = requireSource(points, closed);
        copy(points, n);
        count = renderer.resolvePolyline(input, n, closed);
    }

    @Override public void spline(UiPointSequence points, boolean closed) {
        int n = requireSource(points, closed);
        copy(points, n);
        count = renderer.resolveSpline(input, n, closed);
        // Existing spline resolution is bounded. A closed contour can remove one closing point
        // after hitting capacity, so reserve that last slot rather than publish a truncated curve.
        if (count >= renderer.resolvedPoints().length / 2 - (closed ? 1 : 0))
            throw new IllegalArgumentException("Flattened material spline reaches path compiler capacity");
    }

    @Override public void cubicBezier(UiPointSequence points) {
        if (requireSource(points, false) != 4) throw new IllegalArgumentException("A cubic Bezier requires four points");
        count = renderer.resolveBezier(points.x(0), points.y(0), points.x(1), points.y(1),
                points.x(2), points.y(2), points.x(3), points.y(3));
    }

    public boolean hasStrokeCoverage() {
        return bounds != null && renderer.hasPreparedStrokeCoverage();
    }

    public void append(MeshBuilder mesh, UiMeshPaint paint, double opacity) {
        if (bounds == null) throw new IllegalStateException("Material stroke is not prepared");
        bounds = null;
        mesh.alpha = opacity;
        renderer.appendPreparedPaintStroke(mesh, paint);
    }
}
