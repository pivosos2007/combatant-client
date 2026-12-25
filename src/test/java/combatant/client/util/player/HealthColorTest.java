/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class HealthColorTest {
    private static int color(float h, float max, float a) {
        return HealthColor.gradientArgb(HealthColor.sample(h + a, max + a, a, false, max));
    }

    @Test
    void baseHealthAndAbsorptionRemainSeparate() {
        assertEquals(0xFFFF0000, color(0, 20, 0));
        assertEquals(0xFFFF0000, color(1, 20, 0));
        assertEquals(0xFFFFF200, color(10, 20, 0));
        assertEquals(0xFF00FF00, color(20, 20, 0));
        assertEquals(0xFF3AA7FF, color(20, 20, 4));
        assertEquals(0xFF3AA7FF, color(20, 20, 20));
        assertEquals(0xFFFF0000, color(1, 20, 20));
        assertNotEquals(color(20, 20, 0), color(20, 20, 1));
        assertNotEquals(color(10, 20, 0), color(10, 20, 4));
        assertNotEquals(color(16, 20, 0), color(8, 20, 8));
        assertNotEquals(color(20, 20, 0), color(20, 40, 0));
        assertEquals(0xFF00FF00, color(40, 40, 0));
        assertEquals(0xFF00FF00, color(1, 1, 0));
        assertEquals(0xFFFF0000, color(0, 1, 0));
    }

    @Test
    void snapshotAndTabFallback() {
        var entity = HealthColor.sample(16, 28, 8, false, 20);
        assertEquals(8f, entity.health());
        assertEquals(20f, entity.maxHealth());
        assertEquals(8f, entity.absorption());
        assertTrue(entity.absorptionKnown());
        var tab = HealthColor.sample(24, 24, 0, true, 20);
        assertFalse(tab.absorptionKnown());
        assertEquals(20f, tab.maxHealth());
        assertEquals(0xFF00FF00, HealthColor.gradientArgb(tab));
        assertEquals(0xFFFF0000, HealthColor.gradientArgb(HealthColor.sample(Float.NaN, 20, 0, false, 20)));
        assertEquals(0xFFFF0000, HealthColor.gradientArgb(HealthColor.sample(1, 20, 4, false, 20)));
        assertEquals(0xFFFF0000, HealthColor.gradientArgb(HealthColor.sample(1, 0, 0, true, 0)));
    }
}
