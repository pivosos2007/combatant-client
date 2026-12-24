/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ScaffoldPlacementGateTest {
    private static final long START = 10_000_000_000L;

    @ParameterizedTest(name = "{0} blocks/s waits {1} ticks")
    @CsvSource({"20.0,1", "10.0,2", "6.0,4", "5.0,4", "3.8,6", "1.0,20"})
    void cadenceIsTheFewestWholeTicksThatStayUnderTheRate(double blocksPerSecond, long ticks) {
        ScaffoldPlacementGate gate = new ScaffoldPlacementGate();
        gate.recordConsumedInteraction(START);

        assertFalse(gate.isPlacementReady(START + ticks - 1, blocksPerSecond, 0));
        assertTrue(gate.isPlacementReady(START + ticks, blocksPerSecond, 0));
    }

    @Test
    void theFirstPlacementIsNeverHeldBackByCadence() {
        ScaffoldPlacementGate gate = new ScaffoldPlacementGate();
        assertTrue(gate.isPlacementReady(0L, 1.0, 0));
        assertFalse(gate.isPlacementReady(0L, 1.0, 1));
    }

    @Test
    void extraTickDelayAndSpeedGateMustBothBeReady() {
        ScaffoldPlacementGate gate = new ScaffoldPlacementGate();
        gate.recordConsumedInteraction(START);
        assertFalse(gate.isPlacementReady(START + 20, 6.0, 1));
        assertTrue(gate.isPlacementReady(START + 20, 6.0, 0));
    }

    @Test
    void repeatedReadinessChecksDoNotConsumeCadence() {
        ScaffoldPlacementGate gate = new ScaffoldPlacementGate();
        gate.recordConsumedInteraction(START);
        for (int i = 0; i < 10; i++) {
            assertFalse(gate.isPlacementReady(START + 1, 10.0, 0));
            assertTrue(gate.isPlacementReady(START + 2, 10.0, 0));
        }
        gate.recordConsumedInteraction(START + 2);
        assertFalse(gate.isPlacementReady(START + 3, 10.0, 0));
    }

    @Test
    void resetClearsCadence() {
        ScaffoldPlacementGate gate = new ScaffoldPlacementGate();
        gate.recordConsumedInteraction(START);
        gate.reset();
        assertTrue(gate.isPlacementReady(0, 1.0, 0));
    }
}
