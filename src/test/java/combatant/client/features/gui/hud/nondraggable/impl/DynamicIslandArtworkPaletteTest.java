/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.hud.nondraggable.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class DynamicIslandArtworkPaletteTest {
    @Test
    void averagesNinePixelsIntoThreeArtworkColors() {
        int[] pixels = {
                0xFFFF0000, 0xFF00FF00, 0xFF0000FF,
                0xFFFF0000, 0xFF00FF00, 0xFF0000FF,
                0xFFFF0000, 0xFF00FF00, 0xFF0000FF,
        };
        int[] palette = DynamicIslandArtworkPalette.averageColumns(pixels,
                DynamicIslandArtworkPalette.fallback(0xFF111111, 0xFF222222, 0xFF333333));
        assertArrayEquals(new int[]{0xFFFF0000, 0xFF00FF00, 0xFF0000FF}, palette);
    }

    @Test
    void transparentColumnsUseFallbackAndAlphaWeightsColor() {
        int[] pixels = {
                0x00000000, 0x80FF0000, 0x00000000,
                0x00000000, 0x80FF0000, 0x00000000,
                0x00000000, 0x8000FF00, 0x00000000,
        };
        int[] fallback = DynamicIslandArtworkPalette.fallback(0xFF102030, 0xFF405060, 0xFF708090);
        int[] palette = DynamicIslandArtworkPalette.averageColumns(pixels, fallback);
        assertEquals(0xFF102030, palette[0]);
        assertEquals(0xFF708090, palette[2]);
        int middleRed = (palette[1] >>> 16) & 0xFF;
        int middleGreen = (palette[1] >>> 8) & 0xFF;
        assertEquals(170, middleRed);
        assertEquals(85, middleGreen);
        assertEquals(0xFF, palette[1] >>> 24);
    }

    @Test
    void invalidArtworkFallsBackToAccentColors() {
        int[] palette = DynamicIslandArtworkPalette.sample(
                new byte[]{1, 2, 3}, 0xFF112233, 0xFF445566, 0xFF778899);
        assertArrayEquals(new int[]{0xFF112233, 0xFF445566, 0xFF778899}, palette);
        assertArrayEquals(new int[]{0xFF112233, 0xFF445566, 0xFF778899},
                DynamicIslandArtworkPalette.sample(null, 0xFF112233, 0xFF445566, 0xFF778899));
    }
}
