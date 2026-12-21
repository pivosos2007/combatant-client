/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

import combatant.client.render.engine.ui.geometry.UiShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RenderWarpTest {
    @Test
    void identityRoundTrip() {
        roundTrip(RenderWarp.IDENTITY, 123.5, -37.25);
    }

    @Test
    void perspectiveRoundTripsAcrossViewport() {
        for (float width : new float[]{200f, 560f, 920f}) {
            for (float yaw : new float[]{-35f, 0f, 35f}) {
                for (float pitch : new float[]{-20f, 7f, 20f}) {
                    RenderWarp warp = RenderWarp.perspective(16f, 42f, width, 300f,
                            yaw, pitch, -3f, 2.4f, 1.2f, 0.9f);
                    for (int i = 0; i <= 8; i++) {
                        for (int j = 0; j <= 8; j++) {
                            roundTrip(warp, 16 + width * i / 8.0, 42 + 300 * j / 8.0);
                        }
                    }
                }
            }
        }
    }

    @Test
    void singularAndNonFiniteCoordinatesAreRejected() {
        RenderWarp warp = RenderWarp.corners(0, 0, 100, 100,
                0, 0, -100, 0, -100, -100, 0, -100);
        assertFalse(warp.inverse(0, 0, new double[2]));
        assertFalse(RenderWarp.IDENTITY.inverse(Double.NaN, 0, new double[2]));
        assertFalse(RenderWarp.IDENTITY.inverse(0, 0, new double[1]));
    }

    @Test
    void analyticQuadAcceptsConvexGeometryInEitherWinding() {
        assertTrue(UiShape.polyline(new double[]{0, 0, 100, 10, 90, 80, 5, 100}, 4, true).supportsAnalyticClip());
        assertTrue(UiShape.polyline(new double[]{5, 100, 90, 80, 100, 10, 0, 0}, 4, true).supportsAnalyticClip());
        assertFalse(UiShape.polyline(new double[]{0, 0, 100, 100, 100, 0, 0, 100}, 4, true).supportsAnalyticClip());
        assertFalse(UiShape.polyline(new double[]{0, 0, 100, 10, 90, 80, 5, 100}, 4, false).supportsAnalyticClip());
    }

    private static void roundTrip(RenderWarp warp, double x, double y) {
        double[] mapped = new double[2];
        double[] local = new double[2];
        warp.map(x, y, mapped);
        assertTrue(warp.inverse(mapped[0], mapped[1], local));
        assertEquals(x, local[0], 1e-6);
        assertEquals(y, local[1], 1e-6);
    }
}
