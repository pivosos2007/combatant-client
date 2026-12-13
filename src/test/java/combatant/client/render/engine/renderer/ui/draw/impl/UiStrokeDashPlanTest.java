/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiStrokedPath;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiStrokeDashPlanTest {
    private static double[] run(UiStrokeDashPlan plan, int index) {
        double[] xy = new double[plan.count(index) * 2];
        plan.copyRunTo(index, xy);
        return xy;
    }

    @Test void immutableOddPatternAndWrappedOffset() {
        double[] input = {2, 3, 5};
        UiStroke stroke = UiStroke.of(4).withMiterLimit(2).withDash(-1, input);
        input[0] = 100;
        assertArrayEquals(new double[]{2, 3, 5, 2, 3, 5}, stroke.dash().lengths());
        assertEquals(19.0, stroke.dash().offset());
        assertEquals(20.0, stroke.dash().period());
        assertEquals(stroke.dash(), stroke.withRoundCapsAndJoins().dash());
        assertEquals(2.0, stroke.withRoundCapsAndJoins().miterLimit());
        assertEquals(stroke.dash(), new UiStroke.Dash(19, 2, 3, 5));
        assertNull(stroke.withDash(0).dash());
        assertThrows(IllegalArgumentException.class, () -> stroke.withMiterLimit(.5));
        assertThrows(IllegalArgumentException.class, () -> stroke.withDash(0, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> stroke.withDash(Double.NaN, 1, 2));
    }

    @Test void phasePreservesAuthoredJoinInsideVisibleInterval() {
        var plan = new UiStrokeDashPlan();
        plan.prepare(new double[]{0, 0, 5, 0, 5, 10}, 3, false,
                new UiStroke.Dash(1, 8, 3), 2048, 1e-5);
        assertEquals(2, plan.runCount());
        assertArrayEquals(new double[]{0, 0, 5, 0, 5, 2}, run(plan, 0), 1e-10);
        assertArrayEquals(new double[]{5, 5, 5, 10}, run(plan, 1), 1e-10);
        assertFalse(plan.closed(0));
    }

    @Test void closedSeamMergesVisibleRunsWithoutDuplicateClosingPoint() {
        var plan = new UiStrokeDashPlan();
        double[] square = {0, 0, 10, 0, 10, 10, 0, 10};
        plan.prepare(square, 4, true, new UiStroke.Dash(0, 8, 5), 2048, 1e-5);
        assertEquals(3, plan.runCount());
        assertArrayEquals(new double[]{0, 1, 0, 0, 8, 0}, run(plan, 0), 1e-10);
        assertFalse(plan.closed(0));
        plan.prepare(square, 4, true, new UiStroke.Dash(0, 50, 5), 2048, 1e-5);
        assertEquals(1, plan.runCount());
        assertTrue(plan.closed(0));
        assertArrayEquals(square, run(plan, 0), 1e-10);
    }

    @Test void entirelyOffAndCapacityFailureLeaveNoVisibleRuns() {
        var plan = new UiStrokeDashPlan();
        plan.prepare(new double[]{0, 0, 3, 0}, 2, false,
                new UiStroke.Dash(5, 5, 10), 2048, 1e-5);
        assertEquals(0, plan.runCount());
        assertThrows(IllegalArgumentException.class, () -> plan.prepare(new double[]{0, 0, 100, 0}, 2,
                false, new UiStroke.Dash(0, 1, 1), 8, 1e-5));
        assertEquals(0, plan.runCount());
    }

    @Test void solidAndMaterialDashesShareTopologyAndPreserveCenterlineScratch() {
        var renderer = new UiPathRenderer();
        var payload = new UiPathCoveragePayload(renderer);
        double[] xy = {0, 0, 10, 0, 10, 15};
        var source = UiShape.polyline(xy, 3, false);
        var stroke = UiStroke.of(2).withRoundCapsAndJoins().withDash(2, 7, 4);
        var paint = new UiMeshPaint();
        var bounds = payload.prepare(new UiStrokedPath(source, stroke));
        assertTrue(payload.hasStrokeCoverage());
        paint.set(bounds, UiPaint.solid(-1));
        var original = renderer.resolvedPoints();
        try (var material = new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES);
             var ordinary = new MeshBuilder(CombatantVertexFormats.POS2_COLOR_PARAMS, PrimitiveTopology.TRIANGLES)) {
            material.beginLocal();
            payload.append(material, paint, 1.0);
            material.end();
            assertSame(original, renderer.resolvedPoints());
            assertArrayEquals(xy, java.util.Arrays.copyOf(original, xy.length));
            renderer.preparePaintStrokeBounds(renderer.resolvedCount(), false, stroke);
            ordinary.beginLocal();
            renderer.appendPreparedSolidStroke(ordinary, -1);
            ordinary.end();
            assertTrue(material.getVertexCount() > 0);
            assertEquals(ordinary.getVertexCount(), material.getVertexCount());
            assertEquals(ordinary.getIndicesCount(), material.getIndicesCount());
            assertFalse(renderer.hasPreparedStrokeCoverage());
        }
        assertEquals(payload.prepare(new UiStrokedPath(source, UiStroke.of(2).withRoundCapsAndJoins())), bounds);
        payload.prepare(new UiStrokedPath(UiShape.polyline(new double[]{0, 0, 3, 0}, 2, false),
                UiStroke.of(2).withDash(5, 5, 10)));
        assertFalse(payload.hasStrokeCoverage());
    }

    @Test void lowerMiterLimitUsesExistingBevelWedge() {
        var renderer = new UiPathRenderer();
        int count = renderer.resolvePolyline(new double[]{0, 0, 20, 0, 20, 20}, 3, false);
        try (var high = new MeshBuilder(CombatantVertexFormats.POS2_COLOR_PARAMS, PrimitiveTopology.TRIANGLES);
             var low = new MeshBuilder(CombatantVertexFormats.POS2_COLOR_PARAMS, PrimitiveTopology.TRIANGLES)) {
            renderer.preparePaintStrokeBounds(count, false, UiStroke.of(4));
            high.beginLocal();
            renderer.appendPreparedSolidStroke(high, -1);
            high.end();
            renderer.preparePaintStrokeBounds(count, false, UiStroke.of(4).withMiterLimit(1));
            low.beginLocal();
            renderer.appendPreparedSolidStroke(low, -1);
            low.end();
            assertTrue(low.getIndicesCount() > high.getIndicesCount());
        }
    }
}
