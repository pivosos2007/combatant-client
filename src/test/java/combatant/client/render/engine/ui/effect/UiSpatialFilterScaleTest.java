/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiSpatialFilterScaleTest {
    @Test
    void preservesDirectPathThroughThreshold() {
        assertEquals(1919, UiSpatialFilterScale.reducedExtent(1919, 0f));
        assertEquals(1919, UiSpatialFilterScale.reducedExtent(1919, 32f));
        assertEquals(960, UiSpatialFilterScale.reducedExtent(1919, 32.01f));
    }

    @Test
    void oddExtentsUseActualDensity() {
        int extent = UiSpatialFilterScale.reducedExtent(101, 128f);
        assertEquals(13, extent); // 101 -> 51 -> 26 -> 13; 26 still exceeds 32 texels.
        float support = UiSpatialFilterScale.scaledSupport(101, extent, 128f);
        assertEquals(128f, support * 101f / extent, 0.00002f);
        assertTrue(support <= 32f);
    }

    @Test
    void axesRemainIndependent() {
        assertEquals(480, UiSpatialFilterScale.reducedExtent(1920, 120f));
        assertEquals(1080, UiSpatialFilterScale.reducedExtent(1080, 24f));
    }

    @Test
    void narrowAxisRetainsBoundedDirectNormalization() {
        assertEquals(1, UiSpatialFilterScale.reducedExtent(1, 1024f));
        assertEquals(1024f, UiSpatialFilterScale.scaledSupport(1, 1, 1024f));
        assertEquals(1, UiSpatialFilterScale.reducedExtent(3, 1024f));
        assertEquals(Integer.MAX_VALUE / 2 + 1, UiSpatialFilterScale.halfExtent(Integer.MAX_VALUE));
    }

    @Test
    void invalidExtentOrSupportFailsBeforeAllocation() {
        assertThrows(IllegalArgumentException.class, () -> UiSpatialFilterScale.reducedExtent(0, 32f));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialFilterScale.reducedExtent(100, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialFilterScale.reducedExtent(100, 1025f));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialFilterScale.scaledSupport(100, 101, 32f));
    }
}
