/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HitboxHitFlashTest {
    private static final long DURATION_MS = 2000L;

    @Test
    void sweepDropsOnlyExpiredFlashes() {
        Map<Integer, Long> flashes = new ConcurrentHashMap<>();
        flashes.put(1, 7_000L);   // age 3000: expired
        flashes.put(2, 8_000L);   // age 2000: expired at the duration boundary
        flashes.put(3, 8_001L);   // age 1999: still live
        flashes.put(4, 20_000L);  // future timestamp (clock skew): kept

        Hitbox.HitFlash.sweep(flashes, 10_000L, DURATION_MS);

        assertEquals(2, flashes.size());
        assertFalse(flashes.containsKey(1));
        assertFalse(flashes.containsKey(2));
        assertTrue(flashes.containsKey(3));
        assertTrue(flashes.containsKey(4));
    }

    @Test
    void sweepHandlesEmptyMapAndExpiryBoundary() {
        Map<Integer, Long> empty = new ConcurrentHashMap<>();
        Hitbox.HitFlash.sweep(empty, 5_000L, DURATION_MS);
        assertTrue(empty.isEmpty());

        assertFalse(Hitbox.HitFlash.expired(4_999L, 3_000L, DURATION_MS));
        assertTrue(Hitbox.HitFlash.expired(5_000L, 3_000L, DURATION_MS));
        assertFalse(Hitbox.HitFlash.expired(1_000L, 2_000L, DURATION_MS));
    }
}
