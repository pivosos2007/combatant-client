/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class NameTagHealthLayoutTest {
    @Test
    void referenceProportionsAndFixedHeartColor() {
        for (double s : new double[]{0.75, 1.0, 1.25, 2.0}) {
            var layout = NameTagHealthLayout.measure(7 * s, 6.0 / 7.0 * s, 12 * s, 6 * s, 6 * s);
            assertTrue(layout.hasHeart());
            assertEquals(3 * s, layout.nameGap(), 1e-8);
            assertEquals(8 * s, layout.numberX(), 1e-8);
            assertEquals(20 * s, layout.width(), 1e-8);
            assertEquals(0.5 * s, layout.numberY(), 1e-8);
            assertEquals(layout.numberY(), layout.heartY(), 1e-8);
            assertEquals(0xFFFF5A6E, NameTagHealthLayout.HEART_COLOR);
        }
    }

    @Test
    void missingHeartAndInvalidMetrics() {
        var layout = NameTagHealthLayout.measure(7, 1, 12, 6, 0);
        assertFalse(layout.hasHeart());
        assertEquals(12, layout.width(), 1e-8);
        assertEquals(0, layout.numberX(), 1e-8);
        assertEquals(NameTagHealthLayout.EMPTY, NameTagHealthLayout.measure(7, 1, Double.NaN, 6, 6));
        assertFalse(NameTagHealthLayout.measure(7, 1, 12, 6, Double.POSITIVE_INFINITY).hasHeart());
    }
}
