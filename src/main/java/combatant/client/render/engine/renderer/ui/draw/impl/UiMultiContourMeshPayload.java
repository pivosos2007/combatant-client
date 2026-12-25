/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.ui.geometry.UiContourTopology;
import combatant.client.render.engine.ui.geometry.UiFillRule;
import combatant.client.render.engine.ui.geometry.UiMultiContourCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.uniform.MeshBuilder;

import java.util.Arrays;

/** CPU tessellation scratch for mutually disjoint or strictly nested simple contours.
 * Between vertex Y events the ordering of nonhorizontal edges cannot change. Winding
 * transitions therefore bound disjoint convex trapezoids. Shared event-row subdivisions
 * keep adjacent slabs conforming, including at a hole's horizontal extremum.
 */
final class UiMultiContourMeshPayload {
    private double[] points = new double[0], levels = new double[0], middle = new double[0];
    private int[] next = new int[0], active = new int[0];
    private double[] topCuts = new double[0], bottomCuts = new double[0];
    private double[] vertices = new double[0];
    private int[] indices = new int[0], emitted = new int[0];
    private int vertexCount, indexCount;
    private int coreVertices, coreIndices, outerEnd;
    private int[] contourStart = new int[0], orientation = new int[0], direction = new int[0], ringStart = new int[0];
    private int[] outerId = new int[0], innerId = new int[0];
    private int[] edgeA = new int[0], edgeB = new int[0], edgeOrder = new int[0];
    private int edgeCount;
    private String fringeRejection;
    private static final double FRINGE = UiMeshPaint.MESH_EDGE_FRINGE;
    private static final double MAX_FRINGE_MITER = 4.0;
    private UiRect bounds;

    void invalidate() {
        bounds = null;
        vertexCount = indexCount = 0;
        coreVertices = coreIndices = outerEnd = edgeCount = 0;
        fringeRejection = null;
    }

    UiRect bounds() {
        if (bounds == null) throw new IllegalStateException("Multi-contour mesh is not prepared");
        return bounds;
    }

    void prepare(UiMultiContourCoverage geometry) {
        invalidate();
        var contours = geometry.contours();
        UiFillRule rule = geometry.fillRule();
        UiRect reference = UiMultiContourCoverage.referenceBounds(contours);
        if (rule == null || !reference.equals(geometry.bounds()))
            throw new IllegalArgumentException("Invalid multi-contour fill rule or reference box");
        int n = 0;
        for (var contour : contours) n = Math.addExact(n, contour.size());
        reserveInput(n);
        int contourCount = contours.size();
        if (orientation.length < contourCount) {
            int capacity = grow(orientation.length, contourCount);
            orientation = new int[capacity]; direction = new int[capacity];
            contourStart = new int[Math.addExact(capacity, 1)];
            ringStart = new int[contourStart.length];
        }
        int cursor = 0, contourIndex = 0;
        for (var contour : contours) {
            int first = cursor;
            int size = contour.size();
            for (int i = 0; i < size; i++, cursor++) {
                // Match the coordinates submitted to the mesh, including float collapse.
                double x = (float) contour.x(i), y = (float) contour.y(i);
                points[cursor * 2] = x;
                points[cursor * 2 + 1] = y;
                levels[cursor] = y == 0.0 ? 0.0 : y;
                next[cursor] = first + (i + 1) % size;
            }
            double area = 0.0;
            for (int i = first; i < cursor; i++) {
                int j = next[i];
                area += (x(i) - x(first)) * (y(j) - y(first))
                        - (y(i) - y(first)) * (x(j) - x(first));
                if (x(i) == x(j) && y(i) == y(j)) reject("degenerate edge");
            }
            if (!Double.isFinite(area) || area == 0.0) reject("degenerate contour area");
            contourStart[contourIndex] = first;
            orientation[contourIndex++] = area > 0.0 ? 1 : -1;
        }
        contourStart[contourCount] = n;
        validateEdges(n);
        int events = sortUnique(levels, n);
        int topCount = collectCuts(n, levels[0], topCuts);
        for (int level = 1; level < events; level++) {
            double top = levels[level - 1], bottom = levels[level];
            int bottomCount = collectCuts(n, bottom, bottomCuts);
            double mid = top + (bottom - top) * 0.5;
            int count = 0;
            for (int edge = 0; edge < n; edge++) {
                double a = y(edge), b = y(next[edge]);
                if (a == b || mid <= Math.min(a, b) || mid >= Math.max(a, b)) continue;
                middle[edge] = edgeX(edge, mid);
                active[count++] = edge;
            }
            sortActive(count);
            int winding = 0, left = -1;
            for (int i = 0; i < count; i++) {
                int edge = active[i];
                if (i > 0) {
                    int previous = active[i - 1];
                    if (!(middle[previous] < middle[edge])
                            || rowX(previous, top) > rowX(edge, top)
                            || rowX(previous, bottom) > rowX(edge, bottom))
                        reject("ambiguous slab edge ordering");
                }
                boolean wasInside = rule.contains(winding);
                winding += y(next[edge]) > y(edge) ? 1 : -1;
                boolean isInside = rule.contains(winding);
                if (!wasInside && isInside) left = edge;
                else if (wasInside && !isInside) {
                    if (left < 0) reject("unpaired fill transition");
                    appendSpan(left, edge, top, bottom, topCount, bottomCount);
                    left = -1;
                }
            }
            if (winding != 0 || left >= 0) reject("unbalanced contour winding");
            double[] swap = topCuts; topCuts = bottomCuts; bottomCuts = swap;
            topCount = bottomCount;
        }
        if (indexCount == 0) reject("empty fill");
        coreVertices = vertexCount;
        coreIndices = indexCount;
        fringeRejection = prepareFringe(rule, contourCount, n, events);
        if (fringeRejection != null) {
            vertexCount = coreVertices;
            indexCount = coreIndices;
            outerEnd = coreVertices;
        }
        if (emitted.length < vertexCount) emitted = new int[grow(emitted.length, vertexCount)];
        bounds = reference;
    }

    boolean hasBoundaryFringe() { return bounds != null && indexCount > coreIndices; }
    String boundaryFringeRejection() { return fringeRejection; }

    /** Input loops have already been checked for intersections and contacts. Thus a single
     * point of each loop determines its winding ancestry, independent of authored order.
     * direction is the signed outward normal multiplier; zero denotes a cancelled boundary.
     */
    private String prepareFringe(UiFillRule rule, int contours, int n, int events) {
        if (outerId.length < n) {
            outerId = new int[grow(outerId.length, n)];
            innerId = new int[outerId.length];
        }
        for (int c = 0; c < contours; c++) {
            int first = contourStart[c];
            int outside = 0;
            for (int p = 0; p < contours; p++) {
                if (p != c && containsInput(p, x(first), y(first))) outside += orientation[p];
            }
            boolean before = rule.contains(outside), after = rule.contains(outside + orientation[c]);
            direction[c] = before == after ? 0 : after ? orientation[c] : -orientation[c];
            if (direction[c] == 0) continue;
            int end = contourStart[c + 1];
            for (int i = first; i < end; i++) {
                int p = i == first ? end - 1 : i - 1, q = next[i];
                double dx = x(i) - x(p), dy = y(i) - y(p);
                double ex = x(q) - x(i), ey = y(q) - y(i);
                double l = Math.hypot(dx, dy), r = Math.hypot(ex, ey);
                double nx = direction[c] * dy / l, ny = -direction[c] * dx / l;
                double mx = direction[c] * ey / r, my = -direction[c] * ex / r;
                double denom = 1.0 + nx * mx + ny * my;
                if (!(denom > 1e-8)) return "multi-contour degenerate offset intersection";
                double ox = FRINGE * (nx + mx) / denom, oy = FRINGE * (ny + my) / denom;
                if (Math.hypot(ox, oy) > FRINGE * MAX_FRINGE_MITER) return "multi-contour offset miter limit";
                double ax = (float) (x(i) + ox), ay = (float) (y(i) + oy);
                if (!Double.isFinite(ax) || !Double.isFinite(ay)
                        || (ax - x(i)) * nx + (ay - y(i)) * ny <= 0.0
                        || (ax - x(i)) * mx + (ay - y(i)) * my <= 0.0)
                    return "multi-contour offset collapsed in float coordinates";
                outerId[i] = vertexCount;
                vertex(ax, ay);
            }
        }
        outerEnd = vertexCount;
        // Use the identical event coordinates as the core slabs. Inner boundary vertices
        // at horizontal cuts and intermediate Y events must not introduce T-junctions.
        for (int c = 0; c < contours; c++) {
            if (direction[c] == 0) continue;
            for (int i = contourStart[c]; i < contourStart[c + 1]; i++) {
                innerId[i] = vertexCount;
                vertex(x(i), y(i));
            }
        }
        for (int c = 0; c < contours; c++) {
            ringStart[c] = edgeCount;
            int sign = direction[c];
            if (sign == 0) continue;
            for (int i = contourStart[c]; i < contourStart[c + 1]; i++) {
                int j = next[i], a = innerId[i], end = innerId[j], o = outerId[i], q = outerId[j];
                edge(o, q);
                edge(a, o);
                // Fan from the far outer corner to every core boundary subdivision.
                // All triangles retain the ring's exterior winding, even after float rounding.
                if (y(i) == y(j)) {
                    int cuts = collectCuts(n, y(i), topCuts);
                    boolean ascending = x(i) < x(j);
                    for (int k = ascending ? 0 : cuts - 1; k >= 0 && k < cuts; k += ascending ? 1 : -1) {
                        double cut = topCuts[k];
                        if (cut <= Math.min(x(i), x(j)) || cut >= Math.max(x(i), x(j))) continue;
                        int v = vertexCount; vertex(cut, y(i));
                        if (!fringeTriangle(a, v, q, sign)) return "multi-contour split triangle winding";
                        edge(a, v); a = v;
                    }
                } else {
                    boolean ascending = y(i) < y(j);
                    for (int k = ascending ? 0 : events - 1; k >= 0 && k < events; k += ascending ? 1 : -1) {
                        double level = levels[k];
                        if (level <= Math.min(y(i), y(j)) || level >= Math.max(y(i), y(j))) continue;
                        int v = vertexCount; vertex(rowX(i, level), level);
                        if (!fringeTriangle(a, v, q, sign)) return "multi-contour split triangle winding";
                        edge(a, v); a = v;
                    }
                }
                edge(a, end);
                if (!fringeTriangle(a, end, q, sign) || !fringeTriangle(innerId[i], q, o, sign))
                    return "multi-contour offset triangle winding";
            }
        }
        ringStart[contours] = edgeCount;
        // Check the planar embedding of all active boundary loops and connector edges.
        // Cancelled contours are not rendered boundaries and must not prevent a valid fringe.
        sortRingEdges();
        for (int i = 0; i < edgeCount; i++) {
            int firstEdge = edgeOrder[i], a = edgeA[firstEdge], b = edgeB[firstEdge];
            double right = Math.max(vx(a), vx(b));
            for (int j = i + 1; j < edgeCount; j++) {
                int secondEdge = edgeOrder[j];
                if (minEdgeX(secondEdge) > right) break;
                int c = edgeA[secondEdge], d = edgeB[secondEdge];
                if (a == c || a == d) {
                    int other = a == c ? d : c;
                    if (UiContourTopology.incidentEdgesOverlap(vx(a), vy(a), vx(b), vy(b), vx(other), vy(other)))
                        return "multi-contour fringe intersection";
                } else if (b == c || b == d) {
                    int other = b == c ? d : c;
                    if (UiContourTopology.incidentEdgesOverlap(vx(b), vy(b), vx(a), vy(a), vx(other), vy(other)))
                        return "multi-contour fringe intersection";
                } else if (UiContourTopology.intersects(vx(a), vy(a), vx(b), vy(b), vx(c), vy(c), vx(d), vy(d))) {
                    return "multi-contour fringe intersection";
                }
            }
        }
        // Disjoint edges alone do not exclude an entire smaller loop contained in another
        // fringe. Verify each annulus is nested in the expected direction and contains no
        // point of another active loop (inner or outer).
        for (int c = 0; c < contours; c++) {
            if (direction[c] == 0) continue;
            int first = contourStart[c], o = outerId[first];
            boolean outward = direction[c] == orientation[c];
            if (containsOffset(c, x(first), y(first)) != outward
                    || containsActualInner(c, vx(o), vy(o)) == outward)
                return "multi-contour fringe enclosure";
            for (int p = 0; p < contours; p++) {
                if (p == c || direction[p] == 0) continue;
                int k = contourStart[p], q = outerId[k];
                if (inRing(c, x(k), y(k)) || inRing(c, vx(q), vy(q)))
                    return "multi-contour fringe enclosure";
            }
        }
        return null;
    }

    private boolean inRing(int contour, double px, double py) {
        return containsActualInner(contour, px, py) != containsOffset(contour, px, py);
    }

    private boolean containsActualInner(int contour, double px, double py) {
        boolean inside = false;
        for (int i = ringStart[contour]; i < ringStart[contour + 1]; i++) {
            int a = edgeA[i], b = edgeB[i];
            // Core-adjacent split edges only, not the offset loop or spokes.
            if (a < outerEnd || b < outerEnd) continue;
            double ay = vy(a), by = vy(b);
            if ((ay > py) != (by > py) && px < vx(a) + (py - ay) * (vx(b) - vx(a)) / (by - ay)) inside = !inside;
        }
        return inside;
    }

    private boolean containsInput(int contour, double px, double py) {
        boolean inside = false;
        for (int i = contourStart[contour]; i < contourStart[contour + 1]; i++) {
            int j = next[i];
            if ((y(i) > py) != (y(j) > py) && px < edgeX(i, py)) inside = !inside;
        }
        return inside;
    }

    private boolean containsOffset(int contour, double px, double py) {
        boolean inside = false;
        for (int i = contourStart[contour]; i < contourStart[contour + 1]; i++) {
            int a = outerId[i], b = outerId[next[i]];
            double ay = vy(a), by = vy(b);
            if ((ay > py) != (by > py) && px < vx(a) + (py - ay) * (vx(b) - vx(a)) / (by - ay)) inside = !inside;
        }
        return inside;
    }

    private double vx(int i) { return vertices[i * 2]; }
    private double vy(int i) { return vertices[i * 2 + 1]; }

    private void edge(int a, int b) {
        int required = Math.addExact(edgeCount, 1);
        if (edgeA.length < required) {
            edgeA = Arrays.copyOf(edgeA, grow(edgeA.length, required));
            edgeB = Arrays.copyOf(edgeB, edgeA.length);
        }
        edgeA[edgeCount] = a; edgeB[edgeCount++] = b;
    }

    private double minEdgeX(int edge) { return Math.min(vx(edgeA[edge]), vx(edgeB[edge])); }

    private void sortRingEdges() {
        if (edgeOrder.length < edgeCount) edgeOrder = new int[grow(edgeOrder.length, edgeCount)];
        for (int i = 0; i < edgeCount; i++) edgeOrder[i] = i;
        for (int i = edgeCount / 2 - 1; i >= 0; i--) siftRing(i, edgeCount);
        for (int end = edgeCount - 1; end > 0; end--) {
            int swap = edgeOrder[0]; edgeOrder[0] = edgeOrder[end]; edgeOrder[end] = swap;
            siftRing(0, end);
        }
    }

    private void siftRing(int root, int end) {
        while (root < end / 2) {
            int child = root * 2 + 1;
            if (child + 1 < end && minEdgeX(edgeOrder[child]) < minEdgeX(edgeOrder[child + 1])) child++;
            if (minEdgeX(edgeOrder[root]) >= minEdgeX(edgeOrder[child])) break;
            int swap = edgeOrder[root]; edgeOrder[root] = edgeOrder[child]; edgeOrder[child] = swap;
            root = child;
        }
    }

    private boolean fringeTriangle(int a, int b, int c, int sign) {
        if (sign < 0) { int swap = b; b = c; c = swap; }
        if (!(UiContourTopology.orientation(vx(a), vy(a), vx(b), vy(b), vx(c), vy(c)) < 0.0)) return false;
        triangle(a, b, c);
        return true;
    }

    private void reserveInput(int n) {
        int words = Math.multiplyExact(n, 2);
        if (next.length >= n) return;
        int capacity = grow(next.length, n);
        points = new double[Math.multiplyExact(capacity, 2)];
        next = new int[capacity]; active = new int[capacity];
        levels = new double[capacity]; middle = new double[capacity];
        topCuts = new double[Math.max(words, points.length)];
        bottomCuts = new double[topCuts.length];
    }

    private void validateEdges(int n) {
        for (int a = 0; a < n; a++) {
            int b = next[a];
            for (int c = a + 1; c < n; c++) {
                int d = next[c];
                if (b == c) {
                    if (UiContourTopology.incidentEdgesOverlap(x(b), y(b), x(a), y(a), x(d), y(d)))
                        reject("overlapping incident edges");
                } else if (d == a) {
                    if (UiContourTopology.incidentEdgesOverlap(x(a), y(a), x(b), y(b), x(c), y(c)))
                        reject("overlapping incident edges");
                } else if (UiContourTopology.intersects(x(a), y(a), x(b), y(b), x(c), y(c), x(d), y(d))) {
                    reject("crossing or touching contours");
                }
            }
        }
    }

    private double x(int i) { return points[i * 2]; }
    private double y(int i) { return points[i * 2 + 1]; }

    private double edgeX(int edge, double level) {
        int a = edge, b = next[edge];
        if (y(a) > y(b)) { int swap = a; a = b; b = swap; }
        // Evaluate from the same endpoint at every event; adjacent slabs share exact cuts.
        if (level == y(a)) return x(a);
        if (level == y(b)) return x(b);
        return x(a) + (x(b) - x(a)) * ((level - y(a)) / (y(b) - y(a)));
    }

    private double rowX(int edge, double level) {
        float value = (float) edgeX(edge, level);
        return value == 0f ? 0.0 : value;
    }

    private int collectCuts(int n, double level, double[] cuts) {
        int count = 0;
        for (int a = 0; a < n; a++) {
            int b = next[a];
            double ay = y(a), by = y(b);
            if (level < Math.min(ay, by) || level > Math.max(ay, by)) continue;
            if (ay == by) {
                cuts[count++] = x(a) == 0.0 ? 0.0 : x(a);
                cuts[count++] = x(b) == 0.0 ? 0.0 : x(b);
            } else cuts[count++] = rowX(a, level);
        }
        return sortUnique(cuts, count);
    }

    private static int sortUnique(double[] values, int count) {
        Arrays.sort(values, 0, count);
        int size = 0;
        for (int i = 0; i < count; i++)
            if (size == 0 || values[i] != values[size - 1]) values[size++] = values[i];
        return size;
    }

    /** In-place heapsort of primitive edge IDs; no per-slab boxed crossing records. */
    private void sortActive(int count) {
        for (int i = count / 2 - 1; i >= 0; i--) sift(i, count);
        for (int end = count - 1; end > 0; end--) {
            int swap = active[0]; active[0] = active[end]; active[end] = swap;
            sift(0, end);
        }
    }

    private void sift(int root, int end) {
        while (root < end / 2) {
            int child = root * 2 + 1;
            if (child + 1 < end && middle[active[child]] < middle[active[child + 1]]) child++;
            if (middle[active[root]] >= middle[active[child]]) break;
            int swap = active[root]; active[root] = active[child]; active[child] = swap;
            root = child;
        }
    }

    private void appendSpan(int left, int right, double top, double bottom, int topCount, int bottomCount) {
        double tl = rowX(left, top), tr = rowX(right, top);
        double bl = rowX(left, bottom), br = rowX(right, bottom);
        if (tl > tr || bl > br || (tl == tr && bl == br)) reject("collapsed filled trapezoid");
        int topFirst = vertexCount;
        appendRow(tl, tr, top, topCuts, topCount);
        int bottomFirst = vertexCount;
        appendRow(bl, br, bottom, bottomCuts, bottomCount);
        int topLast = bottomFirst - 1;
        // Split along the top-right/bottom-left diagonal. Every event-row edge gets its
        // own triangle, so adjacent slabs cannot have a T-junction at an inactive hole edge.
        for (int i = topFirst; i < topLast; i++) triangle(i, bottomFirst, i + 1);
        for (int i = bottomFirst; i < vertexCount - 1; i++) triangle(topLast, i, i + 1);
    }

    private void appendRow(double left, double right, double level, double[] cuts, int count) {
        vertex(left, level);
        if (left == right) return;
        int start = Arrays.binarySearch(cuts, 0, count, left);
        start = start >= 0 ? start + 1 : -start - 1;
        for (int i = start; i < count && cuts[i] < right; i++) vertex(cuts[i], level);
        vertex(right, level);
    }

    private void vertex(double x, double y) {
        int nextCount = Math.addExact(vertexCount, 1);
        int words = Math.multiplyExact(nextCount, 2);
        if (vertices.length < words) vertices = Arrays.copyOf(vertices, grow(vertices.length, words));
        vertices[vertexCount * 2] = x;
        vertices[vertexCount * 2 + 1] = y;
        vertexCount = nextCount;
    }

    private void triangle(int a, int b, int c) {
        if (!(UiContourTopology.orientation(vertices[a * 2], vertices[a * 2 + 1],
                vertices[b * 2], vertices[b * 2 + 1], vertices[c * 2], vertices[c * 2 + 1]) < 0.0))
            reject("invalid triangle winding");
        int required = Math.addExact(indexCount, 3);
        if (indices.length < required) indices = Arrays.copyOf(indices, grow(indices.length, required));
        indices[indexCount++] = a; indices[indexCount++] = b; indices[indexCount++] = c;
    }

    void append(MeshBuilder mesh, UiMeshPaint paint, double opacity, double offsetX, double offsetY) {
        bounds();
        mesh.alpha = opacity;
        mesh.ensureCapacity(vertexCount, indexCount);
        for (int i = 0; i < vertexCount; i++)
            emitted[i] = paint.appendVertex(mesh, offsetX + vertices[i * 2], offsetY + vertices[i * 2 + 1],
                    i >= coreVertices && i < outerEnd ? FRINGE : 0,
                    i >= coreVertices ? FRINGE : 0);
        for (int i = 0; i < indexCount; i += 3)
            mesh.triangle(emitted[indices[i]], emitted[indices[i + 1]], emitted[indices[i + 2]]);
    }

    private static void reject(String reason) {
        throw new IllegalArgumentException("Multi-contour mesh rejected: " + reason);
    }

    private static int grow(int old, int required) {
        return (int) Math.max(required, Math.min(Integer.MAX_VALUE, Math.max(16L, (long) old * 2)));
    }
}
