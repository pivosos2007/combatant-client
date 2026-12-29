/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class MediaProgressSliderTest {
    @Test
    void hoverAndPressExpandBarAroundItsBaselineAndRevealThumb() {
        MediaProgressSlider.Metrics idle = MediaProgressSlider.metrics(10, 52, 312, 5, 0.25f, 0, 0, 1);
        assertEquals(5f, idle.drawHeight(), 1e-6f);
        assertEquals(52f, idle.drawY(), 1e-6f);
        assertEquals(2.5f, idle.radius(), 1e-6f);
        assertFalse(idle.thumbVisible());
        assertEquals(88f, idle.thumbX(), 1e-6f);

        MediaProgressSlider.Metrics hovered = MediaProgressSlider.metrics(10, 52, 312, 5, 0.25f, 1, 0, 1);
        assertEquals(6.45f, hovered.drawHeight(), 1e-6f);
        assertEquals(52f - 0.725f, hovered.drawY(), 1e-6f);
        assertEquals(8.45f, hovered.thumbSize(), 1e-6f);
        assertTrue(hovered.thumbVisible());
        assertEquals(88f, hovered.thumbX(), 1e-6f);
        assertEquals(52f + 2.5f, hovered.thumbY(), 1e-6f);
    }

    @Test
    void hitTestAndSeekFractionShareOneGeometryAcrossControls() {
        assertTrue(MediaProgressSlider.hit(10f - 2f, 52f - 5f, 10, 52, 300, 5));
        assertTrue(MediaProgressSlider.hit(310f + 2f, 57f + 5f, 10, 52, 300, 5));
        assertFalse(MediaProgressSlider.hit(10f - 2.1f, 52, 10, 52, 300, 5));
        assertEquals(0.25f, MediaProgressSlider.fraction(85f, 10f, 300f), 1e-6f);
        assertEquals(0f, MediaProgressSlider.fraction(0f, 10f, 0f), 1e-6f);
        assertEquals(30L, MediaProgressSlider.seekSeconds(120L, 0.25f));
        assertEquals(120L, MediaProgressSlider.seekSeconds(120L, 4f));
        assertEquals(0L, MediaProgressSlider.seekSeconds(0L, 0.5f));
        assertEquals(0.5f, MediaProgressSlider.progress(60L, 120L), 1e-6f);
        assertEquals(0f, MediaProgressSlider.progress(60L, 0L), 1e-6f);
    }
}
