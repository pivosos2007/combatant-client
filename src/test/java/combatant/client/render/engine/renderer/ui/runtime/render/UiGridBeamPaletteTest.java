/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class UiGridBeamPaletteTest {
    @Test
    void resolvesSourceVariantsAndThemes() {
        assertEquals(0, UiGridBeamPalette.variant(null));
        assertEquals(1, UiGridBeamPalette.variant("mono"));
        assertEquals(2, UiGridBeamPalette.variant(" OCEAN "));
        assertEquals(3, UiGridBeamPalette.variant("sunset"));
        assertEquals(0, UiGridBeamPalette.variant("unknown"));
        assertEquals(true, UiGridBeamPalette.light("light"));
        assertEquals(false, UiGridBeamPalette.light("dark"));
        assertEquals(false, UiGridBeamPalette.light(null));
    }

    @Test
    void packsHorizontalThenVerticalPaletteBands() {
        float[] colorful = UiGridBeamPalette.colors(0, false);
        assertEquals(12, colorful.length);
        assertEquals(0xFF3264, (int) colorful[0]);
        assertEquals(0x28B4DC, (int) colorful[1]);
        assertEquals(0x6446FF, (int) colorful[5]);
        assertEquals(0x288CFF, (int) colorful[6]);
        assertEquals(0x32C850, (int) colorful[11]);

        float[] monoLight = UiGridBeamPalette.colors(1, true);
        assertEquals(0x5A5A5A, (int) monoLight[0]);
        assertEquals(0x646464, (int) monoLight[6]);

        float[] oceanDark = UiGridBeamPalette.colors(2, false);
        assertEquals(0x6450FF, (int) oceanDark[0]);
        assertEquals(0x4682FF, (int) oceanDark[6]);

        float[] sunsetLight = UiGridBeamPalette.colors(3, true);
        assertEquals(0xC8461E, (int) sunsetLight[0]);
        assertEquals(0xD27828, (int) sunsetLight[6]);
    }
}
