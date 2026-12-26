/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.effect;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StatusEffectViewTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void firstSyncIsAlwaysDue() {
        assertTrue(StatusEffectView.shouldSync(0L, 0L, false));
        assertTrue(StatusEffectView.shouldSync(123L, 999L, false));
    }

    @Test
    void syncIsThrottledUntilIntervalElapses() {
        long last = 1_000_000_000L;
        assertFalse(StatusEffectView.shouldSync(last, last, true));
        assertFalse(StatusEffectView.shouldSync(last + StatusEffectView.SYNC_INTERVAL_NANOS - 1L, last, true));
        assertTrue(StatusEffectView.shouldSync(last + StatusEffectView.SYNC_INTERVAL_NANOS, last, true));
        assertTrue(StatusEffectView.shouldSync(last + StatusEffectView.SYNC_INTERVAL_NANOS + 1L, last, true));
    }

    @Test
    void syncIntervalHandlesNanoTimeWrap() {
        long last = Long.MAX_VALUE - 10L;
        long due = last + StatusEffectView.SYNC_INTERVAL_NANOS;
        assertTrue(due < last, "test relies on signed long wraparound");
        assertFalse(StatusEffectView.shouldSync(last + StatusEffectView.SYNC_INTERVAL_NANOS - 1L, last, true));
        assertTrue(StatusEffectView.shouldSync(due, last, true));
    }
}
