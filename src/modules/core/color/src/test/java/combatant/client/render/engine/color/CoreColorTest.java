/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.color;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class CoreColorTest {
    @Test
    void packedColorClampsChannelsAndPreservesAlpha() {
        var color = new RenderColor(-4, 16, 300, 128);
        assertEquals(0, color.r);
        assertEquals(16, color.g);
        assertEquals(255, color.b);
        assertEquals(128, color.a);
        assertEquals(0x800010FF, color.argb());
        color.setAlpha(512);
        assertEquals(255, color.a);
        assertEquals(0xFFFF0000, new RenderColor(0xFFFF0000).argb());
        assertEquals(0x80204060, new RenderColor(0x80204060).argb());
    }

    @Test
    void colorEffectsKeepRgbDeterministicAndBlendIdsStable() {
        assertEquals(0x80336699, ColorEffects.argb(0x336699, .5f));
        assertEquals(0x00000000, ColorEffects.mixRgb(0x000000, 0xFFFFFF, 0f));
        assertEquals(0xFFFFFF, ColorEffects.mixRgb(0x000000, 0xFFFFFF, 1f));
        assertEquals(0x808080, ColorEffects.mixRgb(0x000000, 0xFFFFFF, .5f));
        assertEquals(ColorBlendMode.SOFT, ColorBlendMode.fromId("soft"));
        assertEquals(ColorBlendMode.ORIGINAL, ColorBlendMode.fromId("unknown"));
    }
}
