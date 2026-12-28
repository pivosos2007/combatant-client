/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HaloTest {
    @Test
    void motionStaysAboveHelmetAndCanBeFrozen() {
        for (int i = 0; i < 200; i++) {
            double t = i + 0.5;
            assertEquals(0.48, Halo.height(t, false));
            assertTrue(Halo.height(t, true) >= 0.45 && Halo.height(t, true) <= 0.51);
        }
        assertNotEquals(Halo.height(0, true), Halo.height(10, true));
    }
}
