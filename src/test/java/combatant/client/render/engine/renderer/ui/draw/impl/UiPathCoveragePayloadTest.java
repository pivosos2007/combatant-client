/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.ui.geometry.UiPathCap;
import combatant.client.render.engine.ui.geometry.UiPathJoin;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiStrokedPath;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiPathCoveragePayloadTest {
    @Test void closedSplineUsesSharedFlatteningAndStrictPolygonPreparation() {
        var renderer = new UiPathRenderer();
        var path = new UiPathCoveragePayload(renderer);
        var polygon = new UiPolygonMeshPayload();
        var spline = UiShape.spline(new double[]{0, 0, 60, 0, 60, 40, 0, 40}, 4, true);
        UiRect bounds = path.prepareFill(spline, polygon);
        assertEquals(new combatant.client.render.engine.ui.geometry.UiPointSequence(
                renderer.resolvedPoints(), renderer.resolvedCount()).bounds(), bounds);
        assertTrue(renderer.resolvedCount() > 4);
        var paint = new UiMeshPaint();
        paint.set(bounds, UiPaint.solid(-1));
        try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES)) {
            mesh.beginLocal();
            polygon.append(mesh, paint, 1.0);
            mesh.end();
            assertTrue(mesh.getIndicesCount() >= (renderer.resolvedCount() - 2) * 3);
        }
    }

    @Test void openFillAndInvalidSourceInvalidateOldContour() {
        var path = new UiPathCoveragePayload(new UiPathRenderer());
        var polygon = new UiPolygonMeshPayload();
        var spline = UiShape.spline(new double[]{0, 0, 60, 0, 60, 40, 0, 40}, 4, true);
        path.prepareFill(spline, polygon);
        assertThrows(IllegalArgumentException.class, () -> path.prepareFill(
                UiShape.spline(new double[]{0, 0, 60, 0, 60, 40, 0, 40}, 4, false), polygon));
        assertThrows(IllegalStateException.class, polygon::bounds);
        assertFalse(polygon.hasBoundaryFringe());
        assertThrows(IllegalArgumentException.class, () -> path.prepareFill(
                UiShape.spline(new double[]{0, 0, 0, 0, 0, 0}, 3, true), polygon));
        assertThrows(IllegalStateException.class, polygon::bounds);
    }

    @Test void horizontalStrokeHasNondegeneratePaintBoxWithoutFringe() {
        var path = UiShape.polyline(new double[]{0, 0, 20, 0}, 2, false);
        var payload = new UiPathCoveragePayload(new UiPathRenderer());
        assertEquals(UiRect.of(0, -2, 20, 4), payload.prepare(new UiStrokedPath(path, UiStroke.of(4))));
        for (UiPathCap cap : new UiPathCap[]{UiPathCap.SQUARE, UiPathCap.ROUND}) {
            assertEquals(UiRect.of(-2, -2, 24, 4),
                    payload.prepare(new UiStrokedPath(path, new UiStroke(4f, cap, UiPathJoin.MITER))));
        }
    }

    @Test void materialStrokeRetainsExistingCapJoinAndFringeTopology() {
        double[] xy = {12, 24, 50, 25, 72, 43};
        var path = UiShape.polyline(xy, 3, false);
        var stroke = UiStroke.of(4).withRoundCapsAndJoins();
        var payload = new UiPathCoveragePayload(new UiPathRenderer());
        var paint = new UiMeshPaint();
        paint.set(payload.prepare(new UiStrokedPath(path, stroke)), UiPaint.linear(-1, 0xff000000, 30f, 0f));
        var ordinaryRenderer = new UiPathRenderer();
        int count = ordinaryRenderer.resolvePolyline(xy, 3, false);
        try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES);
             var ordinary = new MeshBuilder(CombatantVertexFormats.POS2_COLOR_PARAMS, PrimitiveTopology.TRIANGLES)) {
            mesh.beginLocal();
            payload.append(mesh, paint, 1.0);
            mesh.end();
            ordinary.beginLocal();
            ordinaryRenderer.appendStroke(ordinary, count, false, 4, stroke.cap(), stroke.join(), -1, -1);
            ordinary.end();
            assertTrue(mesh.getIndicesCount() > 0);
            assertEquals(ordinary.getIndicesCount(), mesh.getIndicesCount());
            assertEquals(ordinary.getVertexCount(), mesh.getVertexCount());
            var bytes = mesh.vertexBufferView();
            boolean hasFringe = false;
            for (int i = 0; i < mesh.getVertexCount(); i++) {
                int p = i * mesh.getVertexStride();
                assertEquals(64f, bytes.getFloat(p + 120));
                assertEquals(0f, bytes.getFloat(p + 112));
                hasFringe |= bytes.getFloat(p + 76) > 0f && bytes.getFloat(p + 80) > 0f;
            }
            assertTrue(hasFringe);
            assertThrows(IllegalStateException.class, () -> payload.append(mesh, paint, 1.0));
        }
    }

    @Test void cubicAndSplineUseExistingCurveResolution() {
        var payload = new UiPathCoveragePayload(new UiPathRenderer());
        for (var path : java.util.List.of(
                UiShape.bezier(new double[]{0, 0, 10, 30, 30, -10, 40, 0}, 4),
                UiShape.spline(new double[]{0, 0, 15, 20, 30, -5, 40, 10}, 4, false))) {
            var paint = new UiMeshPaint();
            UiRect b = payload.prepare(new UiStrokedPath(path, UiStroke.of(3)));
            assertTrue(b.width() > 0f && b.height() > 0f);
            paint.set(b, UiPaint.solid(-1));
            try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES)) {
                mesh.beginLocal();
                payload.append(mesh, paint, 1.0);
                mesh.end();
                assertTrue(mesh.getIndicesCount() > 0);
            }
        }
    }

    @Test void ordinaryResolveInvalidatesPreparedMaterialGeometry() {
        var renderer = new UiPathRenderer();
        var payload = new UiPathCoveragePayload(renderer);
        var paint = new UiMeshPaint();
        paint.set(payload.prepare(new UiStrokedPath(UiShape.polyline(new double[]{0, 0, 20, 0}, 2, false),
                UiStroke.of(4))), UiPaint.solid(-1));
        renderer.resolvePolyline(new double[]{10, 10, 30, 30}, 2, false);
        try (var mesh = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES)) {
            mesh.beginLocal();
            assertThrows(IllegalStateException.class, () -> payload.append(mesh, paint, 1.0));
            assertEquals(0, mesh.getVertexCount());
            assertEquals(0, mesh.getIndicesCount());
        }
    }

    @Test void invalidSourceNeverReusesPreviousPreparedStroke() {
        var payload = new UiPathCoveragePayload(new UiPathRenderer());
        var stroke = UiStroke.of(3);
        payload.prepare(new UiStrokedPath(UiShape.polyline(new double[]{0, 0, 20, 0}, 2, false), stroke));
        assertThrows(IllegalArgumentException.class, () -> payload.prepare(new UiStrokedPath(
                UiShape.polyline(new double[]{1, 1, 1, 1}, 2, false), stroke)));
        assertThrows(IllegalStateException.class, () -> payload.append(null, null, 1.0));
        assertThrows(IllegalArgumentException.class, () -> payload.prepare(new UiStrokedPath(
                UiShape.bezier(new double[]{0, 0, 10, 10, 20, 20}, 3), stroke)));
        assertThrows(IllegalArgumentException.class, () -> payload.prepare(new UiStrokedPath(
                UiShape.polyline(new double[4098], 2049, false), stroke)));
    }
}
