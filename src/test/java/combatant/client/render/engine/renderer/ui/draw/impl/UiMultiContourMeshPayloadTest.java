/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.ui.geometry.UiFillRule;
import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.impl.UiMultiContour;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

final class UiMultiContourMeshPayloadTest {
    private static UiPointSequence contour(double... points) {
        return new UiPointSequence(points, points.length / 2);
    }

    private static UiPointSequence rectangle(double x, double y, double w, double h, boolean reverse) {
        return reverse ? contour(x, y, x, y + h, x + w, y + h, x + w, y)
                : contour(x, y, x + w, y, x + w, y + h, x, y + h);
    }

    private static UiMultiContour shape(UiFillRule rule, UiPointSequence... contours) {
        return new UiMultiContour(List.of(contours), rule);
    }

    private static MeshBuilder mesh(UiPolygonMeshPayload payload) {
        var paint = new UiMeshPaint();
        paint.set(payload.bounds(), UiPaint.solid(-1));
        var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES);
        try {
            mesh.beginLocal();
            payload.append(mesh, paint, 1.0);
            mesh.end();
            return mesh;
        } catch (RuntimeException | Error failure) {
            mesh.close();
            throw failure;
        }
    }

    // Position (8), Local (16), Color (4), Rect (16), Params and Params2 (32).
    private static final int EDGE_DISTANCE_OFFSET = 76;

    private static double area(MeshBuilder mesh, boolean includeFringe) {
        var vertices = mesh.vertexBufferView();
        var indices = mesh.indexBufferView();
        double result = 0.0;
        for (int i = 0; i < mesh.getIndicesCount(); i += 3) {
            int a = indices.getInt(i * 4) * mesh.getVertexStride();
            int b = indices.getInt((i + 1) * 4) * mesh.getVertexStride();
            int c = indices.getInt((i + 2) * 4) * mesh.getVertexStride();
            if (!includeFringe && (vertices.getFloat(a + EDGE_DISTANCE_OFFSET) > 0f
                    || vertices.getFloat(b + EDGE_DISTANCE_OFFSET) > 0f
                    || vertices.getFloat(c + EDGE_DISTANCE_OFFSET) > 0f)) continue;
            double ax = vertices.getFloat(a), ay = vertices.getFloat(a + 4);
            double bx = vertices.getFloat(b), by = vertices.getFloat(b + 4);
            double cx = vertices.getFloat(c), cy = vertices.getFloat(c + 4);
            double cross = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
            assertTrue(cross < 0.0, "Every emitted triangle has the primitive winding");
            result -= cross * 0.5;
        }
        return result;
    }

    private static void assertArea(UiMultiContour shape, double expected) {
        var payload = new UiPolygonMeshPayload();
        payload.prepare(shape);
        assertEquals(shape.bounds(), payload.bounds());
        try (var mesh = mesh(payload)) {
            assertEquals(expected, area(mesh, false), 0.0001);
        }
    }

    @Test void fillRulesClassifyNestedContoursIndependentlyOfInputOrder() {
        for (boolean reverse : new boolean[]{false, true}) {
            var outer = rectangle(0, 0, 20, 20, reverse);
            var innerSame = rectangle(5, 5, 10, 10, reverse);
            var innerOpposite = rectangle(5, 5, 10, 10, !reverse);
            var island = rectangle(9, 9, 2, 2, reverse);
            assertArea(shape(UiFillRule.EVEN_ODD, innerSame, island, outer), 304.0);
            assertArea(shape(UiFillRule.NON_ZERO, innerSame, outer, island), 400.0);
            assertArea(shape(UiFillRule.NON_ZERO, island, innerOpposite, outer), 304.0);
        }
    }

    @Test void disjointAndConcaveContoursShareOnePaintReference() {
        var lShape = contour(0, 0, 20, 0, 20, 10, 10, 10, 10, 20, 0, 20);
        var second = rectangle(30, 2, 7, 6, true);
        for (var rule : UiFillRule.values())
            assertArea(shape(rule, lShape, second), 342.0);
    }

    @Test void slantedContoursTriangulateBothCollapsedEnds() {
        var diamond = contour(0, -10, 10, 0, 0, 10, -10, 0);
        var hole = contour(0, -5, -5, 0, 0, 5, 5, 0);
        assertArea(shape(UiFillRule.NON_ZERO, diamond, hole), 150.0);
        assertArea(shape(UiFillRule.EVEN_ODD, diamond, hole), 150.0);
    }

    @Test void sharedEventRowsSplitAtHoleEndpointsWithoutTJunctions() {
        var payload = new UiPolygonMeshPayload();
        payload.prepare(shape(UiFillRule.EVEN_ODD, rectangle(0, 0, 20, 20, false),
                rectangle(5, 5, 10, 10, false)));
        try (var mesh = mesh(payload)) {
            var vertices = mesh.vertexBufferView();
            var indices = mesh.indexBufferView();
            var edges = new HashMap<String, Integer>();
            for (int i = 0; i < mesh.getIndicesCount(); i += 3) {
                boolean ring = false;
                for (int k = 0; k < 3; k++) {
                    int a = indices.getInt((i + k) * 4) * mesh.getVertexStride();
                    ring |= vertices.getFloat(a + EDGE_DISTANCE_OFFSET) > 0f;
                }
                if (ring) continue;
                for (int k = 0; k < 3; k++) {
                    int a = indices.getInt((i + k) * 4) * mesh.getVertexStride();
                    int b = indices.getInt((i + (k + 1) % 3) * 4) * mesh.getVertexStride();
                    if (vertices.getFloat(a + 4) != 5f || vertices.getFloat(b + 4) != 5f) continue;
                    float x0 = vertices.getFloat(a), x1 = vertices.getFloat(b);
                    String key = Math.min(x0, x1) + ":" + Math.max(x0, x1);
                    edges.merge(key, 1, Integer::sum);
                }
            }
            assertEquals(3, edges.size());
            assertEquals(2, edges.get("0.0:5.0").intValue());
            assertEquals(1, edges.get("5.0:15.0").intValue());
            assertEquals(2, edges.get("15.0:20.0").intValue());
        }
    }

    @Test void holeFringePointsInwardAndCancelledNonZeroContourHasNoRing() {
        var payload = new UiPolygonMeshPayload();
        double f = UiMeshPaint.MESH_EDGE_FRINGE;
        for (boolean reverse : new boolean[]{false, true}) {
            var outer = rectangle(0, 0, 20, 20, reverse);
            var same = rectangle(5, 5, 10, 10, reverse);
            var opposite = rectangle(5, 5, 10, 10, !reverse);
            payload.prepare(shape(UiFillRule.NON_ZERO, same, outer));
            assertTrue(payload.hasBoundaryFringe());
            try (var mesh = mesh(payload)) {
                assertEquals((20 + 2*f) * (20 + 2*f), area(mesh, true), 0.001);
            }
            for (var input : List.of(shape(UiFillRule.EVEN_ODD, same, outer),
                    shape(UiFillRule.NON_ZERO, opposite, outer))) {
                payload.prepare(input);
                assertTrue(payload.hasBoundaryFringe());
                assertNull(payload.boundaryFringeRejection());
                try (var mesh = mesh(payload)) {
                    assertEquals(300.0, area(mesh, false), 0.001);
                    assertEquals((20 + 2*f) * (20 + 2*f) - (10 - 2*f) * (10 - 2*f),
                            area(mesh, true), 0.001);
                }
            }
        }
    }

    @Test void slantedAndHorizontalCoreBoundariesShareExactlyTheFringeEdges() {
        var payload = new UiPolygonMeshPayload();
        var diamond = contour(0, -10, 10, 0, 0, 10, -10, 0);
        var hole = rectangle(-2, -2, 4, 4, false);
        payload.prepare(shape(UiFillRule.EVEN_ODD, diamond, hole));
        assertTrue(payload.hasBoundaryFringe());
        try (var mesh = mesh(payload)) {
            var vertices = mesh.vertexBufferView();
            var indices = mesh.indexBufferView();
            var core = new HashMap<String, Integer>();
            var all = new HashMap<String, Integer>();
            for (int i = 0; i < mesh.getIndicesCount(); i += 3) {
                boolean ring = false;
                for (int k = 0; k < 3; k++) {
                    int a = indices.getInt((i + k) * 4) * mesh.getVertexStride();
                    ring |= vertices.getFloat(a + EDGE_DISTANCE_OFFSET) > 0f;
                }
                for (int k = 0; k < 3; k++) {
                    int a = indices.getInt((i + k) * 4) * mesh.getVertexStride();
                    int b = indices.getInt((i + (k + 1) % 3) * 4) * mesh.getVertexStride();
                    String start = pointKey(vertices.getFloat(a), vertices.getFloat(a + 4));
                    String end = pointKey(vertices.getFloat(b), vertices.getFloat(b + 4));
                    String edge = start.compareTo(end) < 0 ? start + ":" + end : end + ":" + start;
                    if (!ring) core.merge(edge, 1, Integer::sum);
                    all.merge(edge, 1, Integer::sum);
                }
            }
            assertFalse(core.isEmpty());
            for (var entry : core.entrySet()) {
                assertTrue(entry.getValue() <= 2);
                assertEquals(2, all.get(entry.getKey()).intValue(), "Unmatched core edge: " + entry.getKey());
            }
            assertTrue(all.values().stream().allMatch(count -> count <= 2));
        }
    }

    private static String pointKey(float x, float y) {
        return (x == 0f ? 0f : x) + "," + (y == 0f ? 0f : y);
    }

    @Test void overlappingRingsFallBackAtomicallyAndScratchRecovers() {
        var payload = new UiPolygonMeshPayload();
        var left = rectangle(0, 0, 10, 10, false);
        payload.prepare(shape(UiFillRule.EVEN_ODD, left, rectangle(11, 0, 10, 10, false)));
        assertFalse(payload.hasBoundaryFringe());
        assertNotNull(payload.boundaryFringeRejection());
        try (var mesh = mesh(payload)) { assertEquals(200.0, area(mesh, true), 0.001); }
        payload.prepare(shape(UiFillRule.EVEN_ODD, left, rectangle(20, 0, 10, 10, true)));
        assertTrue(payload.hasBoundaryFringe());
        assertNull(payload.boundaryFringeRejection());
    }

    @Test void nestedIslandCannotOverlapHoleFringe() {
        var payload = new UiPolygonMeshPayload();
        payload.prepare(shape(UiFillRule.EVEN_ODD, rectangle(0, 0, 20, 20, false),
                rectangle(4, 4, 12, 12, false), rectangle(5, 5, 10, 10, false)));
        assertFalse(payload.hasBoundaryFringe());
        assertNotNull(payload.boundaryFringeRejection());
        try (var mesh = mesh(payload)) { assertEquals(356.0, area(mesh, true), 0.001); }
    }

    @Test void failedTopologyInvalidatesPreviousPreparedMesh() {
        var payload = new UiPolygonMeshPayload();
        var outer = rectangle(0, 0, 20, 20, false);
        payload.prepare(shape(UiFillRule.NON_ZERO, outer, rectangle(5, 5, 10, 10, true)));
        var crossing = rectangle(10, -5, 5, 10, false);
        var touching = rectangle(20, 0, 10, 10, false);
        var selfCrossing = contour(25, 0, 35, 10, 25, 10, 35, 0);
        var collapsed = rectangle(1000000000, 0, 1, 10, false);
        for (var invalid : List.of(crossing, touching, selfCrossing, collapsed)) {
            assertThrows(IllegalArgumentException.class,
                    () -> payload.prepare(shape(UiFillRule.EVEN_ODD, outer, invalid)));
            assertThrows(IllegalStateException.class, payload::bounds);
        }
        // A single contour still follows the prior polygon path, including its boundary fringe.
        payload.prepare(shape(UiFillRule.NON_ZERO, outer));
        assertTrue(payload.hasBoundaryFringe());
        assertNull(payload.boundaryFringeRejection());
    }
}
