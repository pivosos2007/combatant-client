/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LightOverlayMarkerTest {
    @Test
    void onlyZeroLightGetsACrossAndBothArmsFitInTheCullingBounds() {
        var dark = LightOverlayMarker.at(-2, -30, 4, 0, 0);
        var dim = LightOverlayMarker.at(-2, -30, 4, 1, 1);
        assertNull(dim.cross());
        assertNotNull(dark.cross());
        assertNotEquals(dark.color(), dim.color());
        assertEquals(dark.dash().minX, dark.bounds().minX);
        assertEquals(dark.cross().maxZ, dark.bounds().maxZ);
        assertTrue(dark.bounds().minY > -30 && dark.bounds().maxY < -29.95);
    }

    @Test
    void thresholdIsInclusiveAcrossTheBlockLightRange() {
        for (int threshold = 0; threshold <= 15; threshold++) {
            for (int light = 0; light <= 15; light++) {
                assertEquals(light <= threshold, LightOverlayMarker.at(0, 0, 0, light, threshold) != null);
            }
        }
    }
}
