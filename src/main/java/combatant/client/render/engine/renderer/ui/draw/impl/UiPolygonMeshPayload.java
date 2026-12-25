/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.ui.geometry.UiPolygonMeshCoverage;
import combatant.client.render.engine.ui.geometry.UiMultiContourCoverage;
import combatant.client.render.engine.ui.geometry.UiContourTopology;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.uniform.MeshBuilder;

/** Render-thread scratch for a strictly prepared simple polygon. No GPU work until preparation succeeds. */
public final class UiPolygonMeshPayload {
    private double[] local = new double[0];
    private int[] ears = new int[0], triangles = new int[0], vertices = new int[0];
    private double[] outer = new double[0];
    private int[] outerVertices = new int[0];
    // Lazily allocated only for concave boundary validation, in submitted float positions.
    private double[] boundaryPositions = new double[0];
    private UiRect bounds;
    private UiMultiContourMeshPayload multiContour;
    private boolean multiActive;
    private int count, indexCount;
    private boolean fringe, clockwise;
    private String fringeRejection;
    private static final double FRINGE = UiMeshPaint.MESH_EDGE_FRINGE;
    private static final double MAX_FRINGE_MITER = 4.0;

    public void invalidate() {
        indexCount = count = 0;
        bounds = null;
        multiActive = false;
        if (multiContour != null) multiContour.invalidate();
        fringe = false;
        fringeRejection = null;
    }

    public void prepare(UiPolygonMeshCoverage geometry) {
        invalidate();
        if (!UiPolygonMeshCoverage.supports(geometry))
            throw new IllegalArgumentException("Material mesh requires a simple closed polygon");
        prepareValidated(geometry.coordinates(), geometry.bounds());
    }

    /** A detached flattened contour shares the exact simple polygon validation. */
    public void prepare(UiPointSequence points) {
        invalidate();
        if (points == null || !UiPolygonMeshCoverage.supports(points, points.bounds()))
            throw new IllegalArgumentException("Material mesh requires a simple closed contour");
        prepareValidated(points, points.bounds());
    }

    /** Multiple contours use the same spatial paint ABI but need fill-rule-aware tessellation. */
    public void prepare(UiMultiContourCoverage geometry) {
        invalidate();
        if (geometry == null || geometry.fillRule() == null)
            throw new IllegalArgumentException("Missing multi-contour geometry or fill rule");
        var contours = geometry.contours();
        if (contours == null || contours.isEmpty()) throw new IllegalArgumentException("Missing contours");
        if (contours.size() == 1) {
            UiRect reference = UiMultiContourCoverage.referenceBounds(contours);
            if (!reference.equals(geometry.bounds())) throw new IllegalArgumentException("Invalid multi-contour bounds");
            prepare(contours.getFirst());
            return;
        }
        if (multiContour == null) multiContour = new UiMultiContourMeshPayload();
        multiContour.prepare(geometry);
        bounds = multiContour.bounds();
        fringeRejection = multiContour.boundaryFringeRejection();
        multiActive = true;
    }

    private void prepareValidated(UiPointSequence points, UiRect b) {
        if (!b.equals(points.bounds()) || !Float.isFinite(b.x()) || !Float.isFinite(b.y())
                || !Float.isFinite(b.width()) || !Float.isFinite(b.height()))
            throw new IllegalArgumentException("Invalid polygon reference bounds");
        int n = points.size();
        int words = Math.multiplyExact(n, 2), indices = Math.multiplyExact(n - 2, 3);
        if (local.length < words) local = new double[grow(local.length, words)];
        if (ears.length < n) {
            int capacity = grow(ears.length, n);
            ears = new int[capacity];
            vertices = new int[capacity];
        }
        if (triangles.length < indices) triangles = new int[grow(triangles.length, indices)];
        // The same bounds-local float coordinates as the simple-contour admission test.
        // Keep ear clipping independent of large absolute positions.
        for (int i = 0; i < n; i++) {
            float x = (float) (points.x(i) - b.x()), y = (float) (points.y(i) - b.y());
            if (!Float.isFinite(x) || !Float.isFinite(y)) throw new IllegalArgumentException("Nonfinite polygon coordinate");
            local[i * 2] = x;
            local[i * 2 + 1] = y;
        }
        int prepared = UiMeshGeometry.prepareSimplePolygon(local, n, ears, triangles);
        String rejection = prepareBoundary(n, b, prepared);
        bounds = b;
        count = n;
        indexCount = prepared;
        fringeRejection = rejection;
        fringe = rejection == null;
    }

    public UiRect bounds() {
        if (!multiActive && indexCount == 0) throw new IllegalStateException("Polygon mesh is not prepared");
        return bounds;
    }

    public boolean hasBoundaryFringe() { return multiActive ? multiContour.hasBoundaryFringe() : indexCount != 0 && fringe; }

    public String boundaryFringeRejection() {
        if (!multiActive && indexCount == 0) throw new IllegalStateException("Polygon mesh is not prepared");
        return fringeRejection;
    }

    /** Adjacent edges share their offset intersection. Convex rings retain the direct path;
     * concave rings additionally require a planar embedding and strict enclosure before any
     * fringe is recorded. An unsafe offset retains the core, not overlapping edge quads.
     */
    private String prepareBoundary(int n, UiRect b, int prepared) {
        double area = 0.0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += local[i * 2] * local[j * 2 + 1] - local[i * 2 + 1] * local[j * 2];
        }
        double sign = area > 0.0 ? 1.0 : -1.0;
        clockwise = sign > 0.0;
        boolean concave = false;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n, k = (j + 1) % n;
            double dx = local[j * 2] - local[i * 2], dy = local[j * 2 + 1] - local[i * 2 + 1];
            double ex = local[k * 2] - local[j * 2], ey = local[k * 2 + 1] - local[j * 2 + 1];
            if ((dx * ey - dy * ex) * sign < 0.0) concave = true;
        }
        int words = Math.multiplyExact(n, 2);
        if (outer.length < words) outer = new double[grow(outer.length, words)];
        if (outerVertices.length < n) outerVertices = new int[grow(outerVertices.length, n)];
        for (int i = 0; i < n; i++) {
            int prev = (i + n - 1) % n, next = (i + 1) % n;
            double x = local[i * 2], y = local[i * 2 + 1];
            double dx = x - local[prev * 2], dy = y - local[prev * 2 + 1];
            double ex = local[next * 2] - x, ey = local[next * 2 + 1] - y;
            double l = Math.hypot(dx, dy), r = Math.hypot(ex, ey);
            if (!(l > 0.0) || !(r > 0.0)) return "degenerate boundary edge";
            double nx = sign * dy / l, ny = -sign * dx / l;
            double mx = sign * ey / r, my = -sign * ex / r;
            double denom = 1.0 + nx * mx + ny * my;
            if (!(denom > 1e-8)) return "degenerate offset intersection";
            double ox = FRINGE * (nx + mx) / denom, oy = FRINGE * (ny + my) / denom;
            if (Math.hypot(ox, oy) > FRINGE * MAX_FRINGE_MITER) return "offset miter limit";
            // Validate in the local float representation used for the mesh. A large origin
            // may also erase the fringe when converted to absolute float vertex coordinates.
            float ax = (float) (b.x() + x + ox), ay = (float) (b.y() + y + oy);
            float ix = (float) (b.x() + x), iy = (float) (b.y() + y);
            if (!Float.isFinite(ax) || !Float.isFinite(ay) || !Float.isFinite(ix) || !Float.isFinite(iy))
                return "offset exceeds float position range";
            if (((ax - (double) ix) * nx + (ay - (double) iy) * ny) <= 0.0
                    || ((ax - (double) ix) * mx + (ay - (double) iy) * my) <= 0.0)
                return "offset collapsed in float coordinates";
            outer[i * 2] = x + ox;
            outer[i * 2 + 1] = y + oy;
        }
        // Both triangles in each ring quad must retain the core's exterior winding.
        // Check the actual absolute float geometry as well, not just the offset equations.
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double ax = (float) (b.x() + local[i * 2]), ay = (float) (b.y() + local[i * 2 + 1]);
            double bx = (float) (b.x() + local[j * 2]), by = (float) (b.y() + local[j * 2 + 1]);
            double cx = (float) (b.x() + outer[j * 2]), cy = (float) (b.y() + outer[j * 2 + 1]);
            double dx = (float) (b.x() + outer[i * 2]), dy = (float) (b.y() + outer[i * 2 + 1]);
            if (((bx - ax) * (cy - ay) - (by - ay) * (cx - ax)) * sign >= 0.0
                    || ((cx - ax) * (dy - ay) - (cy - ay) * (dx - ax)) * sign >= 0.0)
                return "offset triangle winding";
        }
        return concave ? validateConcaveRing(n, b, prepared) : null;
    }

    private String validateConcaveRing(int n, UiRect b, int prepared) {
        int words = Math.multiplyExact(n, 4);
        if (boundaryPositions.length < words) boundaryPositions = new double[grow(boundaryPositions.length, words)];
        for (int i = 0; i < n; i++) {
            boundaryPositions[i * 2] = (float) (b.x() + local[i * 2]);
            boundaryPositions[i * 2 + 1] = (float) (b.y() + local[i * 2 + 1]);
            boundaryPositions[(n + i) * 2] = (float) (b.x() + outer[i * 2]);
            boundaryPositions[(n + i) * 2 + 1] = (float) (b.y() + outer[i * 2 + 1]);
        }
        // The core was triangulated in bounds-local coordinates. Ensure rounding to submitted
        // positions has not inverted or collapsed any core triangle before adding the ring.
        for (int i = 0; i < prepared; i += 3) {
            int a = triangles[i], c = triangles[i + 1], d = triangles[i + 2];
            if (!(UiContourTopology.orientation(x(a), y(a), x(c), y(c), x(d), y(d)) < 0.0))
                return "core triangle winding in float coordinates";
        }
        int edgeCount = Math.multiplyExact(n, 3);
        for (int i = 0; i < edgeCount; i++) {
            int a = edgeStart(i, n), c = edgeEnd(i, n);
            if (x(a) == x(c) && y(a) == y(c)) return "offset ring degenerate edge";
            for (int j = i + 1; j < edgeCount; j++) {
                int d = edgeStart(j, n), e = edgeEnd(j, n);
                // The two boundary loops and all corresponding connector edges must form
                // a planar annulus. Shared vertex IDs permit endpoint contact only.
                if (a == d || a == e) {
                    int other = a == d ? e : d;
                    if (UiContourTopology.incidentEdgesOverlap(x(a), y(a), x(c), y(c), x(other), y(other)))
                        return "offset ring intersection";
                } else if (c == d || c == e) {
                    int other = c == d ? e : d;
                    if (UiContourTopology.incidentEdgesOverlap(x(c), y(c), x(a), y(a), x(other), y(other)))
                        return "offset ring intersection";
                } else if (UiContourTopology.intersects(x(a), y(a), x(c), y(c), x(d), y(d), x(e), y(e))) {
                    return "offset ring intersection";
                }
            }
        }
        // With disjoint simple loops, one interior test in each direction determines nesting.
        // Each quad already passed both triangle winding checks, so its diagonal is internal.
        if (!contains(n, n, x(0), y(0)) || contains(0, n, x(n), y(n)))
            return "offset ring enclosure";
        return null;
    }

    private double x(int index) { return boundaryPositions[index * 2]; }
    private double y(int index) { return boundaryPositions[index * 2 + 1]; }

    private static int edgeStart(int edge, int n) { return edge < 2 * n ? edge : edge - 2 * n; }
    private static int edgeEnd(int edge, int n) {
        if (edge < n) return (edge + 1) % n;
        if (edge < 2 * n) return n + (edge - n + 1) % n;
        return edge - n;
    }

    private boolean contains(int first, int n, double px, double py) {
        boolean inside = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            int a = first + i, b = first + j;
            double ay = y(a), by = y(b);
            if ((ay > py) != (by > py)
                    && px < x(a) + (py - ay) * (x(b) - x(a)) / (by - ay)) inside = !inside;
        }
        return inside;
    }

    private static int grow(int old, int required) {
        return (int) Math.max(required, Math.min(Integer.MAX_VALUE, Math.max(16L, (long) old * 2)));
    }

    public void append(MeshBuilder mesh, UiMeshPaint paint, double opacity) {
        appendTranslated(mesh, paint, opacity, 0.0, 0.0);
    }

    /**
     * Emits a prepared mesh at a translated origin, without repeating topology preparation.
     * The caller must configure paint in the translated reference bounds and keep submitted
     * positions representable as floats. A translation does not change AA distances.
     */
    public void appendTranslated(MeshBuilder mesh, UiMeshPaint paint, double opacity, double offsetX, double offsetY) {
        if (multiActive) {
            multiContour.append(mesh, paint, opacity, offsetX, offsetY);
            return;
        }
        if (indexCount == 0) throw new IllegalStateException("Polygon mesh is not prepared");
        mesh.alpha = opacity;
        mesh.ensureCapacity(fringe ? Math.multiplyExact(count, 2) : count,
                fringe ? Math.addExact(indexCount, Math.multiplyExact(count, 6)) : indexCount);
        for (int i = 0; i < count; i++) {
            vertices[i] = paint.appendVertex(mesh, offsetX + bounds.x() + local[i * 2], offsetY + bounds.y() + local[i * 2 + 1],
                    0, fringe ? FRINGE : 0);
        }
        for (int i = 0; i < indexCount; i += 3)
            mesh.triangle(vertices[triangles[i]], vertices[triangles[i + 1]], vertices[triangles[i + 2]]);
        if (!fringe) return;
        for (int i = 0; i < count; i++) {
            outerVertices[i] = paint.appendVertex(mesh, offsetX + bounds.x() + outer[i * 2], offsetY + bounds.y() + outer[i * 2 + 1], FRINGE, FRINGE);
        }
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            if (clockwise) {
                mesh.triangle(vertices[i], vertices[j], outerVertices[j]);
                mesh.triangle(vertices[i], outerVertices[j], outerVertices[i]);
            } else {
                mesh.triangle(vertices[i], outerVertices[j], vertices[j]);
                mesh.triangle(vertices[i], outerVertices[i], outerVertices[j]);
            }
        }
    }
}
