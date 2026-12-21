/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiBloomTest {
    @Test
    void validatesFiniteParametersAndAbsoluteKnee() {
        assertThrows(IllegalArgumentException.class, () -> new UiBloom(Float.NaN, 0f, 4f, 1f));
        assertThrows(IllegalArgumentException.class, () -> new UiBloom(0.5f, 0.6f, 4f, 1f));
        assertThrows(IllegalArgumentException.class, () -> new UiBloom(258f, 0f, 4f, 1f));
        assertThrows(IllegalArgumentException.class, () -> new UiBloom(0.5f, 0.1f, -1f, 1f));
        assertThrows(IllegalArgumentException.class, () -> new UiBloom(0.5f, 0.1f, 4f, 16.1f));
        assertDoesNotThrow(() -> new UiBloom(0f, 0f, 4f, 16f));
    }

    @Test
    void inactiveBloomDoesNotRequireFiltering() {
        assertFalse(new UiBloom(0.5f, 0.1f, 0f, 1f).active());
        assertFalse(new UiBloom(0.5f, 0.1f, 1000f, 0f).active());
        assertTrue(new UiBloom(0.5f, 0.1f, 0.25f, 1f).active());
    }

    @Test
    void sharesPhysicalGaussianSupportIncludingReducedScale() {
        var bloom = new UiBloom(0.5f, 0.1f, 4.25f, 1f);
        assertEquals(new UiCoverageFilter(4.25f, 0f).resolve(320, 180, 160f, 60f),
                bloom.resolve(320, 180, 160f, 60f));
        assertEquals(new UiCoverageFilter.PixelSupport(8.5f, 12.75f, 0f, 0f),
                bloom.resolve(320, 180, 160f, 60f));
        assertEquals(new UiCoverageFilter.PixelSupport(34f, 12.75f, 0f, 0f),
                bloom.resolve(320, 180, 40f, 60f));
        assertThrows(IllegalArgumentException.class, () -> bloom.resolve(320, 180, 1f, 60f));
    }
}
