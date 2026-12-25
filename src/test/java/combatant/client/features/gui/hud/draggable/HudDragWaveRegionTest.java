/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable;

import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.ui.geometry.UiRect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HudDragWaveRegionTest {
    @Test
    void localizesRingAroundDraggedWidget() {
        NativeDrawScissor region = HudDragWaveRegion.resolve(
                UiRect.of(860f, 490f, 200f, 100f), 1920f, 1080f,
                1920, 1080, 0.5f, 0.2f, 0.08f);
        assertNotNull(region);
        assertEquals(706, region.x());
        assertEquals(286, region.y());
        assertEquals(508, region.width());
        assertEquals(508, region.height());
    }

    @Test
    void mapsLogicalCenterToScaledTargetAndClipsEdges() {
        NativeDrawScissor region = HudDragWaveRegion.resolve(
                UiRect.of(200f, 200f, 200f, 100f), 1920f, 1080f,
                960, 540, 0.5f, 0.2f, 0.08f);
        assertNotNull(region);
        assertEquals(22, region.x());
        assertEquals(0, region.y());
        assertEquals(256, region.width());
        assertEquals(253, region.height());
    }

    @Test
    void offscreenRingReturnsEmptyRegion() {
        NativeDrawScissor region = HudDragWaveRegion.resolve(
                UiRect.of(-5000f, -5000f, 10f, 10f), 1920f, 1080f,
                1920, 1080, 0.5f, 0.2f, 0.08f);
        assertNotNull(region);
        assertTrue(region.empty());
    }

    @Test
    void fullTargetCoverageAndInvalidInputsFallBackToFullscreen() {
        assertNull(HudDragWaveRegion.resolve(
                UiRect.of(0f, 0f, 1920f, 1080f), 1920f, 1080f,
                1920, 1080, 1f, 100f, 1f));
        assertNull(HudDragWaveRegion.resolve(null, 1920f, 1080f,
                1920, 1080, 0.5f, 0.2f, 0.08f));
        assertNull(HudDragWaveRegion.resolve(
                UiRect.of(0f, 0f, 100f, 100f), 1920f, 1080f,
                0, 1080, 0.5f, 0.2f, 0.08f));
        assertNull(HudDragWaveRegion.resolve(
                UiRect.of(0f, 0f, 100f, 100f), 1920f, 1080f,
                1920, 1080, Float.NaN, 0.2f, 0.08f));
        assertNull(HudDragWaveRegion.resolve(
                UiRect.of(0f, 0f, 100f, 100f), 1920f, 1080f,
                1920, 1080, 0.5f, 0.2f, Float.POSITIVE_INFINITY));
        assertNull(HudDragWaveRegion.resolve(
                UiRect.of(0f, 0f, -1f, 100f), 1920f, 1080f,
                1920, 1080, 0.5f, 0.2f, 0.08f));
        assertNull(HudDragWaveRegion.resolve(
                UiRect.of(0f, 0f, 100f, 100f), 1920f, 1080f,
                1920, 1080, -0.1f, 0.2f, 0.08f));
    }

    @Test
    void phaseAndWobbleExpandTheConservativeExtent() {
        NativeDrawScissor early = HudDragWaveRegion.resolve(
                UiRect.of(860f, 490f, 200f, 100f), 1920f, 1080f,
                1920, 1080, 0.1f, 0.2f, 0.08f);
        NativeDrawScissor late = HudDragWaveRegion.resolve(
                UiRect.of(860f, 490f, 200f, 100f), 1920f, 1080f,
                1920, 1080, 0.9f, 0.2f, 0.08f);
        assertNotNull(early);
        assertNotNull(late);
        assertTrue(late.width() > early.width());
        assertTrue(late.height() > early.height());
        assertTrue(late.x() < early.x());
        assertTrue(late.y() < early.y());
    }
}
