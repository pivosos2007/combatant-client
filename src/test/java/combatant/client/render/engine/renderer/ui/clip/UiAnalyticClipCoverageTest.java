/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.geometry.UiEdgeSpec;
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
        UiClipStack stack = new UiClipStack();
        for (double[] vertices : new double[][]{points, reversed, {0, 0, 80, 0, 40, 80}}) {
            UiPolyline shape = UiShape.polyline(vertices, vertices.length / 2, true);
            assertTrue(shape.supportsAnalyticClip());
            assertTrue(stack.canPushAnalytic(shape));
            assertTrue(stack.push(shape).usesAnalyticPipeline());
        }
        assertEquals(3, stack.current().primitives().size());
    }

    @Test
    void convexQuadFastPathAndSquircleStayAnalytic() {
        UiPolyline quad = UiShape.polyline(new double[]{0, 0, 80, 2, 78, 70, 2, 80}, 4, true);
        assertTrue(quad.isConvexQuad());
        UiBoxShape squircle = UiBoxShape.squircle(0, 0, 100, 50, 5);
        assertTrue(squircle.supportsAnalyticClip());
        UiClipStack stack = new UiClipStack();
        assertTrue(stack.push(quad).usesAnalyticPipeline());
        assertTrue(stack.push(squircle).usesAnalyticPipeline());
    }

    @Test
    void invalidContoursAreRejectedButLongPolygonsStayAnalytic() {
        assertFalse(UiShape.polyline(new double[]{0, 0, 80, 80, 80, 0, 0, 80}, 4, true).supportsAnalyticClip());
        assertFalse(UiShape.polyline(new double[]{0, 0, 80, 0, 80, 0, 0, 80}, 4, true).supportsAnalyticClip());
        assertFalse(UiShape.polyline(new double[]{0, 0, 80, 0, 0, 80}, 3, false).supportsAnalyticClip());
        assertFalse(UiShape.polyline(new double[]{Double.NaN, 0, 80, 0, 0, 80}, 3, true).supportsAnalyticClip());
        double[] oversized = new double[18];
        for (int i = 0; i < 9; i++) {
            oversized[i * 2] = 50 * Math.cos(i * Math.PI * 2 / 9);
            oversized[i * 2 + 1] = 50 * Math.sin(i * Math.PI * 2 / 9);
        }
        UiPolyline longPolygon = UiShape.polyline(oversized, 9, true);
        assertTrue(longPolygon.supportsAnalyticClip());
        assertTrue(new UiClipStack().push(longPolygon).usesAnalyticPipeline());
    }

    @Test
    void complexBoxUsesTheSameBoundaryAsBoxFill() {
        UiBoxShape box = UiBoxShape.rect(10, 20, 200, 80)
                .topLeft(UiCornerSpec.rounded(20, 12))
                .topRight(UiCornerSpec.chamfered(8, 12))
                .bottomRight(UiCornerSpec.notched(10, 8))
                .bottom(UiEdgeSpec.protrusionCenter(20, 6)).build();
        assertFalse(box.supportsAnalyticClip());
        UiClipStack stack = new UiClipStack();
        assertTrue(stack.canPushAnalytic(box));
        UiClipSnapshot snapshot = stack.push(box);
        assertTrue(snapshot.usesAnalyticPipeline());
        assertTrue(snapshot.primitives().getFirst() instanceof UiPolyline);
        assertTrue(snapshot.logicalBounds().height() > box.bounds().height());
    }

    @Test
    void strictRejectionDoesNotFlushOrChangeSnapshot() {
        UiClipStack stack = new UiClipStack();
        UiClipSnapshot parent = stack.push(UiShape.rect(0, 0, 100, 100));
        UiPolyline open = UiShape.polyline(new double[]{0, 0, 80, 0, 40, 80}, 3, false);
        assertSame(null, stack.push(open, false, () -> { throw new AssertionError("rejected clip flushed"); }));
        assertSame(parent, stack.current());
        assertTrue(stack.push(open, true, () -> {}).usesAnalyticPipeline());
        assertEquals(2, stack.depth());
    }

    @Test
    void deepNestedShapesRemainAnalyticAndPopRestoresExactSnapshot() {
        UiClipStack stack = new UiClipStack();
        UiClipSnapshot[] retained = new UiClipSnapshot[513];
        for (int i = 0; i < retained.length; i++) {
            UiShape shape = UiShape.roundedRect(i, i, 2048 - 2 * i, 2048 - 2 * i, 5);
            assertTrue(stack.canPushAnalytic(shape));
            retained[i] = stack.push(shape);
            assertTrue(retained[i].usesAnalyticPipeline());
            assertEquals(i + 1, retained[i].primitives().size());
        }
        UiShape extra = UiShape.circle(50, 50, 25);
        assertTrue(stack.canPushAnalytic(extra));
        assertTrue(stack.push(extra).usesAnalyticPipeline());
        stack.pop();
        for (int i = retained.length - 1; i >= 0; i--) {
            assertSame(retained[i], stack.current());
            stack.pop();
        }
        assertSame(UiClipSnapshot.NONE, stack.current());
    }
}
