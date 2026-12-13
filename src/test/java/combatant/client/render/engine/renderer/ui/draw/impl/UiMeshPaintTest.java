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
import combatant.client.render.engine.ui.geometry.UiStrokeAlignment;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiMeshPaintTest {
    private static final int COLOR = 24, RECT = 28, PARAMS = 44, PARAMS2 = 60,
            PARAMS3 = 76, PARAMS4 = 92, PARAMS5 = 108;
    private static final UiRect BOX = UiRect.of(10, 20, 100, 40);

    private static MeshBuilder mesh() {
        return new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES);
    }

    @Test
    void outlineAlignmentUsesExistingSpatialLayoutAndRetainsReference() {
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.solid(-1));
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            for (var alignment : UiStrokeAlignment.values()) {
                paint.appendAnalyticQuad(mesh, UiRect.of(4, 14, 112, 52), UiMeshPaint.CIRCULAR_BOX,
                        0f, 6f, false, alignment, 4, 4, 4, 4, 0, 0, 0, 0);
            }
            mesh.end();
            var data = mesh.vertexBufferView();
            int stride = mesh.getVertexStride();
            int[] flags = {64, 66, 68};
            for (int i = 0; i < 12; i++) {
                assertEquals((float) flags[i / 4], data.getFloat(i * stride + PARAMS5 + 12));
                assertEquals(6f, data.getFloat(i * stride + PARAMS5 + 8));
                assertEquals(BOX.x(), data.getFloat(i * stride + RECT));
                assertEquals(BOX.width(), data.getFloat(i * stride + RECT + 8));
            }
            assertEquals(18, mesh.getIndicesCount());
        }
    }

    @Test
    void fullAnalyticPrimitiveRetainsAllEightCoordinatePairs() {
        float[] geometry = new float[16];
        for (int i = 0; i < geometry.length; i++) geometry[i] = i + .25f;
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            UiMeshPaint.appendPrimitiveVertex(mesh, BOX.x(), BOX.y(), -1, BOX, geometry, 8, 2f, 3f, 2f);
            mesh.end();
            var data = mesh.vertexBufferView();
            for (int i = 0; i < geometry.length; i++) assertEquals(geometry[i], data.getFloat(PARAMS + i * 4));
            assertEquals(8f, data.getFloat(PARAMS5));
            assertEquals(2f, data.getFloat(PARAMS5 + 4));
            assertEquals(3f, data.getFloat(PARAMS5 + 8));
            assertEquals(2f, data.getFloat(PARAMS5 + 12));
        }
    }

    @Test
    void variablePaintPayloadKeepsStopsOutOfVertices() {
        var stops = combatant.client.render.engine.ui.material.UiGradientStops.of(
                new float[]{0f, .5f, 1f}, new int[]{0xff000000, 0xffff0000, -1},
                combatant.client.render.engine.ui.material.UiGradientStops.Spread.PAD,
                combatant.client.render.engine.ui.material.UiGradientStops.Interpolation.PREMULTIPLIED_SRGB);
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.gradient(new combatant.client.render.engine.ui.material.UiGradient(
                new combatant.client.render.engine.ui.material.UiGradient.Radial(.5f, .5f, .5f, .5f), stops)));
        assertSame(stops, paint.gradientStops());
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            paint.appendVertex(mesh, 4, 17, .5, .85);
            mesh.end();
            var data = mesh.vertexBufferView();
            assertEquals(50f, data.getFloat(PARAMS2));
            assertEquals(20f, data.getFloat(PARAMS2 + 4));
            assertEquals(.02f, data.getFloat(PARAMS2 + 8));
            assertEquals(.05f, data.getFloat(PARAMS2 + 12));
            assertEquals(.5f, data.getFloat(PARAMS3));
            assertEquals(3f, data.getFloat(PARAMS5));
        }
        paint.set(BOX, UiPaint.solid(-1));
        assertNull(paint.gradientStops());
    }

    @Test
    void linearPayloadKeepsSourceDomainSeparateFromFringeAndOpacity() {
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.linear(0x40ff0000, 0xc00000ff, 0, -25));
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            mesh.alpha = 0.5;
            paint.appendVertex(mesh, 4, 17, 0.5, 0.85);
            mesh.end();
            var data = mesh.vertexBufferView();
            assertEquals(127, Byte.toUnsignedInt(data.get(COLOR + 3)));
            assertEquals(10f, data.getFloat(RECT));
            assertEquals(100f, data.getFloat(RECT + 8));
            assertEquals(65280f, data.getFloat(PARAMS));
            assertEquals(64f, data.getFloat(PARAMS + 4));
            assertEquals(0f, data.getFloat(PARAMS + 8));
            assertEquals(65472f, data.getFloat(PARAMS + 12));
            assertEquals(1f, data.getFloat(PARAMS2));
            assertEquals(-0.25f, data.getFloat(PARAMS2 + 8));
            assertEquals(0.01f, data.getFloat(PARAMS2 + 12));
            assertEquals(0.5f, data.getFloat(PARAMS3));
            assertEquals(0.85f, data.getFloat(PARAMS3 + 4));
            assertEquals(1f, data.getFloat(PARAMS5));
            assertEquals(0f, data.getFloat(PARAMS5 + 4));
            assertEquals(0f, data.getFloat(PARAMS5 + 8));
            assertEquals(64f, data.getFloat(PARAMS5 + 12));
        }
    }

    @Test
    void cornerPayloadRetainsAllFourIndependentColors() {
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.corners(0xffff0000, 0x8000ff00, 0x400000ff, 0x20ffffff));
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            paint.appendVertex(mesh, 45, 37, 0, 0);
            mesh.end();
            var data = mesh.vertexBufferView();
            assertEquals(65280f, data.getFloat(PARAMS));
            assertEquals(255f, data.getFloat(PARAMS + 4));
            assertEquals(255f, data.getFloat(PARAMS + 8));
            assertEquals(128f, data.getFloat(PARAMS + 12));
            assertEquals(0f, data.getFloat(PARAMS2));
            assertEquals(65344f, data.getFloat(PARAMS2 + 4));
            assertEquals(65535f, data.getFloat(PARAMS2 + 8));
            assertEquals(65312f, data.getFloat(PARAMS2 + 12));
            assertEquals(0f, data.getFloat(PARAMS5));
            assertEquals(0f, data.getFloat(PARAMS5 + 8));
            assertEquals(64f, data.getFloat(PARAMS5 + 12));
        }
    }

    @Test
    void paintedPolygonRetainsLongClosedContour() {
        int n = 96;
        double[] xy = new double[(n + 1) * 2];
        for (int i = 0; i < n; i++) {
            double angle = 2 * Math.PI * i / n;
            xy[i * 2] = 60 + 40 * Math.cos(angle);
            xy[i * 2 + 1] = 40 + 18 * Math.sin(angle);
        }
        xy[n * 2] = xy[0]; xy[n * 2 + 1] = xy[1];
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.linear(0xff000000, 0xffffffff, 25, 0));
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            UiMeshGeometry.appendPaintedPolygon(mesh, xy, n + 1, new int[n + 1], new int[n + 1], paint);
            mesh.end();
            assertEquals(n, mesh.getVertexCount());
            assertEquals((n - 2) * 3, mesh.getIndicesCount());
        }
    }

    @Test
    void paintedStrokeReusesCoverageTopologyAndRestoresOrdinaryVertexLayout() {
        var paths = new UiPathRenderer();
        int count = paths.resolvePolyline(new double[]{12, 24, 50, 25, 72, 43}, 3, false);
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.linear(0xff000000, 0xffffffff, 90, 0));
        try (MeshBuilder painted = mesh();
             MeshBuilder ordinary = new MeshBuilder(CombatantVertexFormats.POS2_COLOR_PARAMS, PrimitiveTopology.TRIANGLES)) {
            painted.beginLocal();
            paths.appendPaintStroke(painted, count, false, 4, UiPathCap.ROUND, UiPathJoin.ROUND, paint);
            painted.end();
            ordinary.beginLocal();
            paths.appendStroke(ordinary, count, false, 4, UiPathCap.ROUND, UiPathJoin.ROUND, -1, -1);
            ordinary.end();
            assertTrue(painted.getIndicesCount() > 0);
            assertEquals(ordinary.getVertexCount(), painted.getVertexCount());
            assertEquals(ordinary.getIndicesCount(), painted.getIndicesCount());
            assertEquals(64f, painted.vertexBufferView().getFloat(PARAMS5 + 12));
            assertEquals(ordinary.getVertexStride() * ordinary.getVertexCount(), ordinary.vertexBufferView().remaining());
        }
    }

    @Test
    void analyticChamferUsesSamePaintAsMeshAndIndependentCoveragePayload() {
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.corners(0x12345678, 0xffabcdef, 0x01020304, 0xfedcba98));
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            paint.appendVertex(mesh, 10, 20, 0, 0);
            paint.appendAnalyticQuad(mesh, UiRect.of(5, 15, 110, 50), UiMeshPaint.CHAMFER_BOX,
                    0.5f, 4f, false, true, 6, 8, 10, 12, 3, 4, 5, 6);
            mesh.end();
            assertEquals(5, mesh.getVertexCount());
            assertEquals(6, mesh.getIndicesCount());
            var data = mesh.vertexBufferView();
            int stride = mesh.getVertexStride();
            for (int i = 1; i < 5; i++) {
                int p = stride * i;
                for (int q = RECT; q < PARAMS3; q += 4) assertEquals(data.getFloat(q), data.getFloat(p + q));
                assertEquals(6f, data.getFloat(p + PARAMS3));
                assertEquals(12f, data.getFloat(p + PARAMS3 + 12));
                assertEquals(3f, data.getFloat(p + PARAMS4));
                assertEquals(6f, data.getFloat(p + PARAMS4 + 12));
                assertEquals(132f, data.getFloat(p + PARAMS5 + 4)); // 8 softness steps << 4 | 4
                assertEquals(4f, data.getFloat(p + PARAMS5 + 8));
                assertEquals(66f, data.getFloat(p + PARAMS5 + 12));
            }
            assertEquals(5f, data.getFloat(stride));
            assertEquals(10f, data.getFloat(stride + RECT));
        }
    }

    @Test
    void analyticRoundedAndSquircleKeepSameLinearDomainAndDifferentCoverage() {
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.linear(0x00112233, 0xffeeddcc, 0, 25));
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            paint.appendAnalyticQuad(mesh, BOX, UiMeshPaint.CIRCULAR_BOX, 0f, 0f, true, true,
                    12, 8, 6, 4, 0, 0, 0, 0);
            paint.appendAnalyticQuad(mesh, BOX, UiMeshPaint.SQUIRCLE, 0f, 3f, false, false,
                    5, 0, 0, 0, 0, 0, 0, 0);
            mesh.end();
            var data = mesh.vertexBufferView();
            int second = 4 * mesh.getVertexStride();
            for (int q = RECT; q < PARAMS3; q += 4) assertEquals(data.getFloat(q), data.getFloat(second + q));
            assertEquals(0.25f, data.getFloat(PARAMS2 + 8));
            assertEquals(3f, data.getFloat(PARAMS5 + 4));
            assertEquals(65f, data.getFloat(PARAMS5 + 12));
            assertEquals(2f, data.getFloat(second + PARAMS5 + 4));
            assertEquals(3f, data.getFloat(second + PARAMS5 + 8));
            assertEquals(64f, data.getFloat(second + PARAMS5 + 12));
        }
    }

    @Test
    void sharedBoxCoveragePreservesResolvedAxesAndClearsPreviousPayload() {
        var chamfer = UiBoxShape.rect(10, 20, 100, 40)
                .corners(UiCornerSpec.chamfered(8, 3), UiCornerSpec.chamfered(9, 4),
                        UiCornerSpec.chamfered(10, 5), UiCornerSpec.chamfered(11, 6)).build();
        float[] payload = new float[8];
        assertEquals(UiMeshPaint.CHAMFER_BOX, UiMeshPaint.writeBoxCoverage(chamfer, payload));
        assertArrayEquals(new float[]{8, 9, 10, 11, 3, 4, 5, 6}, payload);
        var squircle = UiBoxShape.squircle(10, 20, 100, 40, 4);
        assertEquals(UiMeshPaint.SQUIRCLE, UiMeshPaint.writeBoxCoverage(squircle, payload));
        assertArrayEquals(new float[]{squircle.squircleExponent(), 0, 0, 0, 0, 0, 0, 0}, payload);
        var rounded = UiBoxShape.rounded(10, 20, 100, 40, 6);
        assertEquals(UiMeshPaint.CIRCULAR_BOX, UiMeshPaint.writeBoxCoverage(rounded, payload));
        assertArrayEquals(new float[]{6, 6, 6, 6, 0, 0, 0, 0}, payload);
    }

    @Test
    void fullPrimitiveInlineColorsShareExistingInterpolationAndGeometryPayload() {
        var linear = UiPaint.linear(0x80ff0000, 0x400000ff, 0, 0);
        int[] colors = new int[4];
        UiMeshPaint.resolvePrimitiveColors(BOX, linear, colors);
        assertArrayEquals(new int[]{0x80ff0000, 0x400000ff, 0x400000ff, 0x80ff0000}, colors);
        var corners = UiPaint.corners(0xff112233, 0xff445566, 0xff778899, 0xffaabbcc);
        UiMeshPaint.resolvePrimitiveColors(BOX, corners, colors);
        assertArrayEquals(new int[]{0xff112233, 0xff445566, 0xff778899, 0xffaabbcc}, colors);
        float[] geometry = new float[16];
        for (int i = 0; i < geometry.length; i++) geometry[i] = i + .5f;
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            UiMeshPaint.appendPrimitiveQuad(mesh, 1.0, BOX, colors, geometry, 8, 0f, 0f, 1f, 2.0);
            mesh.end();
            var data = mesh.vertexBufferView();
            int[] vertexColors = {colors[0], colors[3], colors[2], colors[1]};
            for (int i = 0; i < 4; i++) {
                int offset = i * mesh.getVertexStride();
                assertEquals((vertexColors[i] >>> 16) & 255, Byte.toUnsignedInt(data.get(offset + COLOR)));
                assertEquals((vertexColors[i] >>> 8) & 255, Byte.toUnsignedInt(data.get(offset + COLOR + 1)));
                assertEquals(vertexColors[i] & 255, Byte.toUnsignedInt(data.get(offset + COLOR + 2)));
                assertEquals(255, Byte.toUnsignedInt(data.get(offset + COLOR + 3)));
                for (int j = 0; j < geometry.length; j++) assertEquals(geometry[j], data.getFloat(offset + PARAMS + j * 4));
            }
        }
    }

    @Test
    void invalidAnalyticCoverageDoesNotEmitVertices() {
        var paint = new UiMeshPaint();
        paint.set(BOX, UiPaint.solid(-1));
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            assertThrows(IllegalArgumentException.class, () -> paint.appendAnalyticQuad(mesh, BOX,
                    15, 0, 0, true, true, 0, 0, 0, 0, 0, 0, 0, 0));
            assertThrows(IllegalArgumentException.class, () -> paint.appendAnalyticQuad(mesh, BOX,
                    UiMeshPaint.CIRCULAR_BOX, 0, 0, false, true, 0, 0, 0, 0, 0, 0, 0, 0));
            mesh.end();
            assertEquals(0, mesh.getVertexCount());
        }
    }

    @Test
    void rejectsTextureAndNonfiniteLinearParameters() {
        var paint = new UiMeshPaint();
        assertThrows(IllegalArgumentException.class, () -> paint.set(BOX,
                new UiPaint(UiPaintKind.TEXTURE, 0, 0, 0, 0, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> paint.set(BOX,
                UiPaint.linear(0, -1, Float.NaN, 0)));
        assertThrows(IllegalArgumentException.class, () -> paint.set(UiRect.of(0, 0, -1, 1), UiPaint.solid(-1)));
    }
}
