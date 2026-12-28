/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CompassTest {
    @Test
    void convertsMinecraftYawToClockwiseBearings() {
        assertEquals(0, Compass.heading(-180));
        assertEquals(90, Compass.heading(-90));
        assertEquals(180, Compass.heading(0));
        assertEquals(270, Compass.heading(90));
        assertEquals(0, Compass.heading(180));
        assertEquals(359.75, Compass.heading(-900.25f));
        assertEquals(0.25, Compass.heading(900.25f));
    }

    @Test
    void labelsWrapAcrossNorthFromEitherSide() {
        assertEquals("NW", Compass.label(-45));
        assertEquals("N", Compass.label(360));
        assertEquals("NE", Compass.label(405));
        assertEquals("E", Compass.label(90));
        assertEquals("S", Compass.label(180));
        assertEquals("W", Compass.label(270));
        assertEquals("0°", Compass.degrees(359.9f));
        assertEquals("359°", Compass.degrees(359.4f));
    }
}
