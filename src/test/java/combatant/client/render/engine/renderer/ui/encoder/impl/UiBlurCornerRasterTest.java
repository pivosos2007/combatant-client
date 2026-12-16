/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.impl.UiProjectedRaster;
import combatant.client.render.engine.ui.geometry.UiRect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiBlurCornerRasterTest {
    @Test
    void capturedSceneUsesPaddedRasterAndKeepsLegacyProfile() {
        UiRect bounds = new UiRect(20, 30, 100, 1);
        UiRect raster = UiProjectedRaster.padded(bounds, RenderWarp.IDENTITY, 1.5, 0f);
        try (var ignored = RenderWarpStack.push(RenderWarp.IDENTITY)) {
            var request = UiBlurEncoder.capturedCornerBackdrop(raster);
            assertEquals(new UiRect(18.5f, 28.5f, 103f, 4f), request.captureBounds());
            assertEquals(UiBackdropRequest.SceneSource.CAPTURED_SCENE, request.sceneSource());
            assertEquals(UiBackdropState.DEFAULT_LIQUID_GLASS_BLUR_QUALITY, request.sceneBlur().quality());
            assertEquals(UiBackdropState.LIQUID_GLASS_KAWASE_OFFSET_PX, request.sceneBlur().offsetPx());
            assertFalse(request.requiresOrderedTargetRead());
        }
    }

    @Test
    void projectedCaptureContainsTheRasterCorners() {
        UiRect bounds = new UiRect(40, 430, 460, 1);
        for (float yaw : new float[]{-35f, 35f}) {
            RenderWarp warp = RenderWarp.perspective(40, 100, 460, 380, yaw, 14f, -8f, 2.4f, 1f, 1.2f);
            UiRect raster = UiProjectedRaster.padded(bounds, warp, 2.0, 0f);
            try (var ignored = RenderWarpStack.push(warp)) {
                UiRect capture = UiBlurEncoder.capturedCornerBackdrop(raster).captureBounds();
                assertNotNull(capture);
                assertEquals(UiProjectedRaster.projected(raster, warp), capture);
                double[] point = new double[2];
                for (int i = 0; i < 4; i++) {
                    warp.map(raster.x() + ((i & 1) != 0 ? raster.width() : 0),
                            raster.y() + ((i & 2) != 0 ? raster.height() : 0), point);
                    assertTrue(point[0] >= capture.x() - .001 && point[0] <= (double) capture.x() + capture.width() + .001);
                    assertTrue(point[1] >= capture.y() - .001 && point[1] <= (double) capture.y() + capture.height() + .001);
                }
            }
        }
    }

    @Test
    void invalidBoundsAreNotRecordedAndUnknownCaptureIsConservative() {
        assertFalse(UiBlurEncoder.validBlurBounds(null));
        assertFalse(UiBlurEncoder.validBlurBounds(new UiRect(Float.NaN, 0, 10, 10)));
        assertFalse(UiBlurEncoder.validBlurBounds(new UiRect(0, 0, -1, 10)));
        assertFalse(UiBlurEncoder.validBlurBounds(new UiRect(Float.MAX_VALUE, 0, Float.MAX_VALUE, 10)));
        assertTrue(UiBlurEncoder.validBlurBounds(new UiRect(-20, -30, 1, 1)));
        try (var ignored = RenderWarpStack.push(RenderWarp.IDENTITY)) {
            assertNull(UiBlurEncoder.capturedCornerBackdrop(new UiRect(Float.NaN, 0, 10, 10)).captureBounds());
        }
    }
}
