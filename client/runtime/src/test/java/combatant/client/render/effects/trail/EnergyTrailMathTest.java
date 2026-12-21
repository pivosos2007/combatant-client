/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.trail;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EnergyTrailMathTest {
    @Test
    void movementResponseDoesNotDependOnFrameRate() {
        float coarse = EnergyTrailMath.power(0, 0.25f, 0.2);
        float fine = 0;
        for (int i = 0; i < 20; i++) fine = EnergyTrailMath.power(fine, 0.25f, 0.01);
        assertEquals(coarse, fine, 1e-6f);
        assertTrue(EnergyTrailMath.power(coarse, 0, 0.2) < coarse);
    }

    @Test
    void sampleFadesAtBirthAndExpiration() {
        assertEquals(0f, EnergyTrailMath.opacity(0, 0, 0.06f, 1, 1));
        assertTrue(EnergyTrailMath.opacity(0.2f, 0.24f, 0.06f, 1, 1) > 0);
        assertEquals(0f, EnergyTrailMath.opacity(1, 1.2f, 0.06f, 1, 1));
        assertTrue(EnergyTrailMath.opacity(0.8f, 0.96f, 0.06f, 1, 1)
                < EnergyTrailMath.opacity(0.2f, 0.24f, 0.06f, 1, 1));
    }

    @Test
    void shrinkDriftAndSeedsAreBounded() {
        assertEquals(1f, EnergyTrailMath.width(0, 0.35f));
        assertEquals(0.65f, EnergyTrailMath.width(1, 0.35f), 1e-6f);
        assertEquals(0f, EnergyTrailMath.drift(-1));
        assertEquals(1f, EnergyTrailMath.drift(2));
        assertTrue(EnergyTrailMath.drift(0.5f) < 0.5f);
        for (int i = 0; i < 3000; i++) {
            float value = EnergyTrailMath.hash(i, 1);
            assertTrue(value >= 0 && value < 1);
            assertEquals(value, EnergyTrailMath.hash(i, 1));
        }
    }
}
