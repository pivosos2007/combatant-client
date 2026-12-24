/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReconnectScheduleTest {
    @Test void waitsTheFullDelayAndEnforcesAttemptLimitUntilJoined() {
        var schedule = new ReconnectSchedule();
        assertFalse(schedule.disconnected(2, 2));
        assertFalse(schedule.disconnected(2, 2));
        assertTrue(schedule.disconnected(2, 2));
        assertFalse(schedule.disconnected(2, 2));
        assertFalse(schedule.disconnected(2, 2));
        assertTrue(schedule.disconnected(2, 2));
        for (int i = 0; i < 100; i++) assertFalse(schedule.disconnected(2, 2));
        schedule.reset();
        assertFalse(schedule.disconnected(1, 1));
        assertTrue(schedule.disconnected(1, 1));
    }

    @Test void cancellingDiscardsPartialCountdown() {
        var schedule = new ReconnectSchedule();
        assertFalse(schedule.disconnected(1, 1));
        schedule.reset();
        assertFalse(schedule.disconnected(1, 1));
        assertTrue(schedule.disconnected(1, 1));
    }
}
