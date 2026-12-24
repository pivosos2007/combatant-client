/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiCoverageFilterTest {
    @Test
    void scalesSupportPerAxisWithoutChangingSignedSpread() {
        var resolved = new UiCoverageFilter(4.5f, -1.25f).resolve(800, 600, 400f, 400f);
        assertEquals(9f, resolved.radiusX(), 0.00001f);
        assertEquals(6.75f, resolved.radiusY(), 0.00001f);
        assertEquals(-2.5f, resolved.spreadX(), 0.00001f);
        assertEquals(-1.875f, resolved.spreadY(), 0.00001f);
        assertFalse(resolved.identity());
    }

    @Test
    void zeroSupportSkipsExtractionAndSpatialPasses() {
        assertTrue(new UiCoverageFilter(0f, -0f).resolve(1920, 1080, 960f, 540f).identity());
        assertFalse(new UiCoverageFilter(0f, 0.01f).resolve(1920, 1080, 960f, 540f).identity());
    }

    @Test
    void supportsWideGaussianAndMorphologyWithoutClamping() {
        assertEquals(new UiCoverageFilter.PixelSupport(80f, 60f, -66f, -49.5f),
                new UiCoverageFilter(40f, -33f).resolve(200, 150, 100f, 100f));
        assertDoesNotThrow(() -> new UiCoverageFilter.PixelSupport(1024f, 0f, -256f, 256f));
        assertThrows(IllegalArgumentException.class,
                () -> new UiCoverageFilter(512.01f, 0f).resolve(200, 200, 100f, 100f));
        assertThrows(IllegalArgumentException.class,
                () -> new UiCoverageFilter(0f, -129f).resolve(200, 200, 100f, 100f));
        assertThrows(IllegalArgumentException.class,
                () -> new UiCoverageFilter.PixelSupport(0f, 0f, 0f, 257f));
    }

    @Test
    void invalidExtentOrParameterIsRejectedBeforeGpuWork() {
        assertThrows(IllegalArgumentException.class, () -> new UiCoverageFilter(-1f, 0f));
        assertThrows(IllegalArgumentException.class, () -> new UiCoverageFilter(Float.NaN, 0f));
        assertThrows(IllegalArgumentException.class, () -> new UiCoverageFilter(0f, Float.POSITIVE_INFINITY));
        var filter = new UiCoverageFilter(1f, 1f);
        assertThrows(IllegalArgumentException.class, () -> filter.resolve(0, 100, 100f, 100f));
        assertThrows(IllegalArgumentException.class, () -> filter.resolve(100, 100, 100f, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> filter.resolve(100, 100, Float.MIN_VALUE, 100f));
    }
}
