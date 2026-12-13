/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiPolygonMeshPayloadTest {
    private static final double[] CONCAVE = {0, 0, 20, 0, 20, 10, 10, 10, 10, 20, 0, 20};

    @Test void convexContourAddsOneRingWithSharedCoreVertices() {
        for (double[] points : new double[][]{{0, 0, 20, 0, 20, 20, 0, 20},
                {0, 20, 20, 20, 20, 0, 0, 0}}) {
            var polygon = UiShape.polyline(points, 4, true);
            var payload = new UiPolygonMeshPayload();
            payload.prepare(polygon);
            assertTrue(payload.hasBoundaryFringe());
            assertEquals(polygon.bounds(), payload.bounds());
            var paint = new UiMeshPaint();
            paint.set(payload.bounds(), UiPaint.solid(-1));
            try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES)) {
                mesh.beginLocal();
                payload.append(mesh, paint, 1.0);
                mesh.end();
                assertEquals(8, mesh.getVertexCount());
                assertEquals(30, mesh.getIndicesCount());
                var bytes = mesh.vertexBufferView();
                var indices = mesh.indexBufferView();
                double totalArea = 0.0;
                for (int i = 0; i < mesh.getIndicesCount(); i += 3) {
                    int a = indices.getInt(i * 4) * mesh.getVertexStride();
                    int b = indices.getInt((i + 1) * 4) * mesh.getVertexStride();
                    int c = indices.getInt((i + 2) * 4) * mesh.getVertexStride();
                    double ax = bytes.getFloat(a), ay = bytes.getFloat(a + 4);
                    double bx = bytes.getFloat(b), by = bytes.getFloat(b + 4);
                    double cx = bytes.getFloat(c), cy = bytes.getFloat(c + 4);
                    double twiceArea = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
                    assertTrue(twiceArea < 0.0, "Core and fringe use the same winding");
                    totalArea -= twiceArea * 0.5;
                }
                assertEquals(Math.pow(20 + 2 * UiMeshPaint.MESH_EDGE_FRINGE, 2), totalArea, 0.001);
                for (int i = 0; i < 8; i++) {
                    int offset = i * mesh.getVertexStride();
                    assertEquals(i < 4 ? 0f : (float) UiMeshPaint.MESH_EDGE_FRINGE, bytes.getFloat(offset + 76));
                    assertEquals((float) UiMeshPaint.MESH_EDGE_FRINGE, bytes.getFloat(offset + 80));
                }
            }
        }
    }

    @Test void unsafeOffsetsRetainValidCoreWithoutFringe() {
        var payload = new UiPolygonMeshPayload();
        // The C-shaped contour has a narrow opening. Both local quad winding checks pass,
        // but the nonadjacent offset edges cross globally at the opening.
        double[] narrowOpening = {0, 0, 30, 0, 30, 14.5, 25, 14.5, 25, 5, 5, 5,
                5, 25, 25, 25, 25, 15.5, 30, 15.5, 30, 30, 0, 30};
        payload.prepare(UiShape.polyline(narrowOpening, 12, true));
        assertFalse(payload.hasBoundaryFringe());
        assertEquals("offset ring intersection", payload.boundaryFringeRejection());
        var paint = new UiMeshPaint();
        paint.set(payload.bounds(), UiPaint.solid(-1));
        try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES)) {
            mesh.beginLocal();
            payload.append(mesh, paint, 1.0);
            mesh.end();
            assertEquals(12, mesh.getVertexCount());
            assertEquals(30, mesh.getIndicesCount());
        }
        // No stale ring rejection may survive another preparation.
        payload.prepare(UiShape.polyline(CONCAVE, 6, true));
        assertTrue(payload.hasBoundaryFringe());
        assertNull(payload.boundaryFringeRejection());
        payload.prepare(UiShape.polyline(new double[]{0, 0, 100, 0, 0, 1}, 3, true));
        assertFalse(payload.hasBoundaryFringe());
        assertEquals("offset miter limit", payload.boundaryFringeRejection());
    }

    @Test void concavePolygonPreparesExactAreaAndConsistentWinding() {
        for (boolean reverse : new boolean[]{false, true}) {
            double[] points = CONCAVE.clone();
            if (reverse) for (int i = 0; i < 3; i++) {
                int j = 5 - i;
                double x = points[i * 2], y = points[i * 2 + 1];
                points[i * 2] = points[j * 2]; points[i * 2 + 1] = points[j * 2 + 1];
                points[j * 2] = x; points[j * 2 + 1] = y;
            }
            int[] triangles = new int[12];
            assertEquals(12, UiMeshGeometry.prepareSimplePolygon(points, 6, new int[6], triangles));
            double area = 0;
            for (int i = 0; i < triangles.length; i += 3) {
                int a = triangles[i] * 2, b = triangles[i + 1] * 2, c = triangles[i + 2] * 2;
                double cross = (points[b] - points[a]) * (points[c + 1] - points[a + 1])
                        - (points[b + 1] - points[a + 1]) * (points[c] - points[a]);
                assertTrue(cross < 0);
                area -= cross * .5;
            }
            assertEquals(300.0, area);
        }
    }

    @Test void preparedPolygonUsesExistingSpatialPaintVertexLayout() {
        var polygon = UiShape.polyline(CONCAVE, 6, true);
        var payload = new UiPolygonMeshPayload();
        payload.prepare(polygon);
        var paint = new UiMeshPaint();
        paint.set(polygon.bounds(), UiPaint.linear(-1, 0xff000000, 30f, 2f));
        try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES)) {
            mesh.beginLocal();
            payload.append(mesh, paint, 1.0);
            mesh.end();
            assertEquals(12, mesh.getVertexCount());
            assertEquals(48, mesh.getIndicesCount());
            var bytes = mesh.vertexBufferView();
            for (int i = 0; i < 6; i++) {
                int offset = i * mesh.getVertexStride();
                assertEquals(64f, bytes.getFloat(offset + 120));
                assertEquals(0f, bytes.getFloat(offset + 112));
            }
        }
    }

    @Test void concaveRingPreservesAreaAndWindingInBothDirections() {
        for (boolean reverse : new boolean[]{false, true}) {
            double[] points = CONCAVE.clone();
            if (reverse) for (int i = 0; i < 3; i++) {
                int j = 5 - i;
                double x = points[i * 2], y = points[i * 2 + 1];
                points[i * 2] = points[j * 2]; points[i * 2 + 1] = points[j * 2 + 1];
                points[j * 2] = x; points[j * 2 + 1] = y;
            }
            var payload = new UiPolygonMeshPayload();
            payload.prepare(UiShape.polyline(points, 6, true));
            assertTrue(payload.hasBoundaryFringe());
            var paint = new UiMeshPaint();
            paint.set(payload.bounds(), UiPaint.solid(-1));
            try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES)) {
                mesh.beginLocal();
                payload.append(mesh, paint, 1.0);
                mesh.end();
                assertEquals(12, mesh.getVertexCount());
                assertEquals(48, mesh.getIndicesCount());
                var bytes = mesh.vertexBufferView();
                var indices = mesh.indexBufferView();
                double totalArea = 0;
                for (int i = 0; i < mesh.getIndicesCount(); i += 3) {
                    int a = indices.getInt(i * 4) * mesh.getVertexStride();
                    int b = indices.getInt((i + 1) * 4) * mesh.getVertexStride();
                    int c = indices.getInt((i + 2) * 4) * mesh.getVertexStride();
                    double ax = bytes.getFloat(a), ay = bytes.getFloat(a + 4);
                    double bx = bytes.getFloat(b), by = bytes.getFloat(b + 4);
                    double cx = bytes.getFloat(c), cy = bytes.getFloat(c + 4);
                    double twiceArea = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
                    assertTrue(twiceArea < 0.0);
                    totalArea -= twiceArea * 0.5;
                }
                double f = UiMeshPaint.MESH_EDGE_FRINGE;
                assertEquals(300.0 + 80.0 * f + 4.0 * f * f, totalArea, 0.001);
            }
        }
    }

    @Test void strictEarClippingDoesNotFallBackToExteriorFan() {
        double[] small = CONCAVE.clone();
        for (int i = 0; i < small.length; i++) small[i] *= 0.0001;
        // Valid nonconvex contour, below the existing ear-area epsilon. Strict preparation
        // must fail rather than issue the ordinary tessellator's fallback fan.
        assertThrows(IllegalArgumentException.class,
                () -> UiMeshGeometry.prepareSimplePolygon(small, 6, new int[6], new int[12]));
    }

    @Test void failedPreparationCannotReusePreviousGeometry() {
        var payload = new UiPolygonMeshPayload();
        var valid = UiShape.polyline(CONCAVE, 6, true);
        payload.prepare(valid);
        assertThrows(IllegalArgumentException.class, () -> payload.prepare(
                UiShape.polyline(new double[]{0, 0, 20, 20, 0, 20, 20, 0}, 4, true)));
        var paint = new UiMeshPaint();
        paint.set(valid.bounds(), UiPaint.solid(-1));
        try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES)) {
            mesh.beginLocal();
            assertThrows(IllegalStateException.class, () -> payload.append(mesh, paint, 1.0));
            mesh.end();
            assertEquals(0, mesh.getVertexCount());
        }
    }
}
