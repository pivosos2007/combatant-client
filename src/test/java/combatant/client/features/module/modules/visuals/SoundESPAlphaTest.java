/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class SoundESPAlphaTest {
    @Test
    void alphaFadesInAndOutAroundTheConfiguredLifetime() {
        assertEquals(0.0f, SoundESP.Alpha.compute(0L, 2000), 1.0e-6f);
        assertEquals(0.875f, SoundESP.Alpha.compute(80L, 2000), 1.0e-6f);
        assertEquals(1.0f, SoundESP.Alpha.compute(160L, 2000), 1.0e-6f);
        assertEquals(1.0f, SoundESP.Alpha.compute(1000L, 2000), 1.0e-6f);
        assertEquals(0.875f, SoundESP.Alpha.compute(1820L, 2000), 1.0e-6f);
        assertEquals(0.0f, SoundESP.Alpha.compute(2000L, 2000), 1.0e-6f);
        assertEquals(0.0f, SoundESP.Alpha.compute(5000L, 2000), 1.0e-6f);
    }

    @Test
    void alphaClampsToTheShorterOfFadeInAndRemainingLifetime() {
        assertEquals(0.0f, SoundESP.Alpha.compute(-100L, 2000), 1.0e-6f);
        assertEquals(1.0f, SoundESP.Alpha.compute(1000L, 10000), 1.0e-6f);

        float t = 50.0f / 360.0f;
        float expected = 1.0f - (1.0f - t) * (1.0f - t) * (1.0f - t);
        assertEquals(expected, SoundESP.Alpha.compute(50L, 100), 1.0e-6f);
    }
}
