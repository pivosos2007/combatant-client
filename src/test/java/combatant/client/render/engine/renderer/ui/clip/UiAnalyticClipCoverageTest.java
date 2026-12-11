/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiAnalyticClipCoverageTest {
    @Test
    void simpleConcavePolygonsAndTrianglesStayAnalyticInEitherWinding() {
        double[] points = {0, 0, 80, 0, 80, 80, 42, 30, 0, 80};
        double[] reversed = {0, 80, 42, 30, 80, 80, 80, 0, 0, 0};
        UiClipStack stack = new UiClipStack(250);
        for (double[] vertices : new double[][]{points, reversed, {0, 0, 80, 0, 40, 80}}) {
            UiPolyline shape = UiShape.polyline(vertices, vertices.length / 2, true);
            assertTrue(shape.supportsAnalyticClip());
            assertTrue(stack.canPushAnalytic(shape));
            assertTrue(stack.push(shape).snapshot().usesAnalyticPipeline());
        }
        assertEquals(3, stack.current().primitives().size());
    }

    @Test
    void convexQuadFastPathAndSquircleDoNotPromoteToStencil() {
        UiPolyline quad = UiShape.polyline(new double[]{0, 0, 80, 2, 78, 70, 2, 80}, 4, true);
        assertTrue(quad.isConvexQuad());
        UiBoxShape squircle = UiBoxShape.squircle(0, 0, 100, 50, 5);
        assertTrue(squircle.supportsAnalyticClip());
        UiClipStack stack = new UiClipStack(250);
        assertTrue(stack.push(quad).snapshot().usesAnalyticPipeline());
        assertTrue(stack.push(squircle).snapshot().usesAnalyticPipeline());
    }

    @Test
    void degenerateOpenAndOversizedPolygonsAreNotEncodedAsAnalytic() {
        assertFalse(UiShape.polyline(new double[]{0, 0, 80, 80, 80, 0, 0, 80}, 4, true).supportsAnalyticClip());
        assertFalse(UiShape.polyline(new double[]{0, 0, 80, 0, 80, 0, 0, 80}, 4, true).supportsAnalyticClip());
        assertFalse(UiShape.polyline(new double[]{0, 0, 80, 0, 0, 80}, 3, false).supportsAnalyticClip());
        assertFalse(UiShape.polyline(new double[]{Double.NaN, 0, 80, 0, 0, 80}, 3, true).supportsAnalyticClip());
        double[] oversized = new double[18];
        for (int i = 0; i < 9; i++) {
            oversized[i * 2] = 50 * Math.cos(i * Math.PI * 2 / 9);
            oversized[i * 2 + 1] = 50 * Math.sin(i * Math.PI * 2 / 9);
        }
        assertFalse(UiShape.polyline(oversized, 9, true).supportsAnalyticClip());
    }

    @Test
    void eightNestedShapesRemainAnalyticAndPopRestoresExactSnapshot() {
        UiClipStack stack = new UiClipStack(250);
        UiClipSnapshot[] retained = new UiClipSnapshot[UiClipStack.MAX_ANALYTIC_PRIMITIVES];
        assertEquals(8, retained.length);
        for (int i = 0; i < retained.length; i++) {
            UiShape shape = UiShape.roundedRect(i, i, 100 - 2 * i, 100 - 2 * i, 5);
            assertTrue(stack.canPushAnalytic(shape));
            retained[i] = stack.push(shape).snapshot();
            assertTrue(retained[i].usesAnalyticPipeline());
            assertEquals(i + 1, retained[i].primitives().size());
        }
        UiShape ninth = UiShape.circle(50, 50, 25);
        assertFalse(stack.canPushAnalytic(ninth));
        assertTrue(stack.push(ninth).snapshot().usesMsaaStencil());
        stack.pop();
        for (int i = retained.length - 1; i >= 0; i--) {
            assertSame(retained[i], stack.current());
            stack.pop();
        }
        assertSame(UiClipSnapshot.NONE, stack.current());
    }
}
