/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkStatsUtilTest {
    @Test
    void tickRateObservationRetainsItsOwnValueAndExpiry() {
        var first = new NetworkStatsUtil.TabTps(22f, 1_000L);
        var next = new NetworkStatsUtil.TabTps(12.5f, 3_000L);

        assertEquals(20f, first.value());
        assertEquals(12.5f, next.value());
        assertTrue(first.usableAt(4_000L));
        assertFalse(first.usableAt(4_001L));
        assertTrue(next.usableAt(4_001L));
        assertFalse(new NetworkStatsUtil.TabTps(Float.NaN, 1_000L).usableAt(1_000L));
        assertFalse(new NetworkStatsUtil.TabTps(-1f, 1_000L).usableAt(1_000L));
    }

    @Test
    void zeroLatencyRemainsUsableAtTheInclusiveExpiryBoundary() {
        var observation = new NetworkStatsUtil.TabPing(-10, 1_000L);
        assertEquals(0, observation.value());
        assertTrue(observation.usableAt(4_000L));
        assertFalse(observation.usableAt(4_001L));
    }
}
