/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import net.minecraft.world.phys.HitResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RangeFinderReadoutTest {
    @Test
    void excludesMissesAndFiltersEachHitTypeIndependently() {
        assertFalse(RangeFinderReadout.accepts(HitResult.Type.MISS, true, true));
        assertTrue(RangeFinderReadout.accepts(HitResult.Type.BLOCK, true, false));
        assertFalse(RangeFinderReadout.accepts(HitResult.Type.BLOCK, false, true));
        assertTrue(RangeFinderReadout.accepts(HitResult.Type.ENTITY, false, true));
        assertFalse(RangeFinderReadout.accepts(HitResult.Type.ENTITY, true, false));
    }

    @Test
    void reusesStationaryLabelUntilPrecisionOrDistanceChanges() {
        RangeFinderReadout readout = new RangeFinderReadout();
        String label = readout.label(2.75, 1);
        assertEquals("2.8 m", label);
        assertSame(label, readout.label(2.75, 1));
        assertEquals("3 m", readout.label(2.75, 0));
        assertEquals("2.75 m", readout.label(2.75, 2));
        assertEquals("0.00 m", readout.label(0, 2));
    }
}
