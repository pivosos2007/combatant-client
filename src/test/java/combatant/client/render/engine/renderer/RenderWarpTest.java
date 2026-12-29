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

    @Test
    void scalarMappingMatchesProjectiveOutputAcrossWarps() {
        RenderWarp[] warps = {
                RenderWarp.IDENTITY,
                RenderWarp.perspective(16f, 42f, 560f, 300f, -35f, 20f, -3f, 2.4f, 1.2f, 0.9f),
                RenderWarp.corners(10f, 20f, 300f, 180f, 12f, -8f, -6f, 4f, 9f, 11f, -5f, -7f, 1.6f)
        };
        double[] mapped = new double[2];
        double[][] samples = {{0, 0}, {16, 42}, {123.5, -37.25}, {700, 500}};
        for (RenderWarp warp : warps) {
            for (double[] sample : samples) {
                warp.map(sample[0], sample[1], mapped);
                assertEquals(mapped[0], warp.mapX(sample[0], sample[1]), 0.0);
                assertEquals(mapped[1], warp.mapY(sample[0], sample[1]), 0.0);
            }
        }
        assertEquals(123.5, RenderWarp.IDENTITY.mapX(123.5, -37.25), 0.0);
        assertEquals(-37.25, RenderWarp.IDENTITY.mapY(123.5, -37.25), 0.0);
    }

    @Test
    void projectedCornersAndStrengthMatchExplicitGeometry() {
        float x = 20f, y = 30f, width = 200f, height = 100f;
        RenderWarp scaled = RenderWarp.angles(x, y, width, height, 0f, 0f, 0f, 3.5f, 1f, 1.5f);
        double[] corner = new double[2];
        double cx = x + width * 0.5, cy = y + height * 0.5;
        scaled.warpedCorner(0, corner);
        assertEquals(cx - width * 0.5 * 1.5, corner[0], 1e-4);
        assertEquals(cy - height * 0.5 * 1.5, corner[1], 1e-4);
        scaled.warpedCorner(2, corner);
        assertEquals(cx + width * 0.5 * 1.5, corner[0], 1e-4);
        assertEquals(cy + height * 0.5 * 1.5, corner[1], 1e-4);

        RenderWarp rotated = RenderWarp.perspective(x, y, width, height,
                25f, -14f, 9f, 2.4f, 1f, 1f);
        RenderWarp doubled = rotated.withStrength(2f);
        double[] origin = new double[2], base = new double[2], strong = new double[2];
        for (int i = 0; i < 4; i++) {
            rotated.originalCorner(i, origin);
            rotated.warpedCorner(i, base);
            doubled.warpedCorner(i, strong);
            assertEquals(origin[0] + (base[0] - origin[0]) * 2.0, strong[0], 1e-5);
            assertEquals(origin[1] + (base[1] - origin[1]) * 2.0, strong[1], 1e-5);
        }

        RenderWarp repeated = RenderWarp.perspective(x, y, width, height,
                25f, -14f, 9f, 2.4f, 1f, 1f);
        double[] expected = new double[2], actual = new double[2];
        for (double[] sample : new double[][]{{x, y}, {x + width, y + height}, {x + 73, y + 41}}) {
            rotated.map(sample[0], sample[1], expected);
            repeated.map(sample[0], sample[1], actual);
            assertEquals(expected[0], actual[0], 0.0);
            assertEquals(expected[1], actual[1], 0.0);
        }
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
