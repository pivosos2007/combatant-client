/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.ui.geometry.UiRect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiProjectedRasterTest {
    @Test
    void identityRasterKeepsLogicalShapeAndAddsPixelSupport() {
        UiRect bounds = new UiRect(20, 30, 100, 1);
        UiRect raster = UiProjectedRaster.padded(bounds, RenderWarp.IDENTITY, 1.5, 0f);
        assertEquals(new UiRect(18.5f, 28.5f, 103f, 4f), raster);
        assertEquals(bounds, UiProjectedRaster.projected(bounds, RenderWarp.IDENTITY));
    }

    @Test
    void projectiveRasterContainsPixelFootprintAroundAllFourCorners() {
        UiRect bounds = new UiRect(40, 430, 460, 1);
        for (float yaw : new float[]{-35f, -17f, 17f, 35f}) {
            for (float scale : new float[]{0.7f, 1.0f, 1.2f}) {
                RenderWarp warp = RenderWarp.perspective(40, 100, 460, 380, yaw, 14f, -8f, 2.4f, 1f, scale);
                double pad = 2.0;
                UiRect raster = UiProjectedRaster.padded(bounds, warp, pad, 0f);
                UiRect capture = UiProjectedRaster.projected(raster, warp);
                double[] screen = new double[2];
                double[] local = new double[2];
                for (int i = 0; i < 4; i++) {
                    warp.map(bounds.x() + ((i & 1) != 0 ? bounds.width() : 0),
                            bounds.y() + ((i & 2) != 0 ? bounds.height() : 0), screen);
                    for (int corner = 0; corner < 4; corner++) {
                        double sx = screen[0] + ((corner & 1) != 0 ? pad : -pad);
                        double sy = screen[1] + ((corner & 2) != 0 ? pad : -pad);
                        assertTrue(warp.inverse(sx, sy, local));
                        assertContains(raster, local[0], local[1]);
                        assertContains(capture, sx, sy);
                    }
                }
            }
        }
    }

    @Test
    void captureUnionIncludesEachRegion() {
        UiRect a = new UiRect(15, 20, 100, 2);
        UiRect b = new UiRect(25, 35, 80, 10);
        assertEquals(new UiRect(15, 20, 100, 25), UiProjectedRaster.union(a, b));
        assertEquals(a, UiProjectedRaster.union(null, a));
    }

    private static void assertContains(UiRect bounds, double x, double y) {
        double epsilon = 0.001;
        assertTrue(x >= bounds.x() - epsilon && x <= bounds.x() + bounds.width() + epsilon);
        assertTrue(y >= bounds.y() - epsilon && y <= bounds.y() + bounds.height() + epsilon);
    }
}
