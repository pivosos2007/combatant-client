/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.time;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimerControllerTest {
    private static final TimerController CONTROLLER = TimerController.INSTANCE;

    @Test
    void maximumIntervalDoesNotExpireOnTheFirstCallback() {
        withEmptyController(() -> {
            CONTROLLER.request(this, 2.0f, 100, Integer.MAX_VALUE);
            for (int i = 0; i < 3; i++) CONTROLLER.onTick(null);
            assertEquals(2.0f, CONTROLLER.activeTimerSpeed());
        });
    }

    @Test
    void nullProviderCanBeClearedWithoutClearingOtherRequests() {
        withEmptyController(() -> {
            CONTROLLER.request(this, 2.0f, 100, 5);
            TimerController.requestTimerSpeed(3.0f, 200, null, 5);
            assertEquals(3.0f, TimerController.getTimerSpeed());
            TimerController.clear(null);
            assertEquals(2.0f, TimerController.getTimerSpeed());
            CONTROLLER.request(null, 4.0f, 200, 5);
            CONTROLLER.clearProvider(TimerController.class);
            assertEquals(2.0f, CONTROLLER.activeTimerSpeed());
        });
    }

    @Test
    void expiryRetainsExistingCallbackBoundary() {
        withEmptyController(() -> {
            CONTROLLER.request(this, 2.0f, 100, 1);
            CONTROLLER.onTick(null);
            assertEquals(2.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.onTick(null);
            assertEquals(1.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.request(this, 2.0f, 100, Integer.MIN_VALUE);
            assertEquals(2.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.onTick(null);
            assertEquals(1.0f, CONTROLLER.activeTimerSpeed());
        });
    }

    @Test
    void priorityAndLatestEqualPriorityRetainTheirOrdering() {
        withEmptyController(() -> {
            Object other = new Object();
            CONTROLLER.request(this, 2.0f, 100, 10);
            CONTROLLER.request(other, 3.0f, 100, 0);
            assertEquals(3.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.request(this, 4.0f, 100, 10);
            assertEquals(4.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.request(other, 3.0f, 200, 0);
            assertEquals(3.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.onTick(null);
            assertEquals(4.0f, CONTROLLER.activeTimerSpeed());
        });
    }

    @Test
    void speedNormalizationIsUnchanged() {
        withEmptyController(() -> {
            CONTROLLER.request(this, Float.NaN, 0, 0);
            assertEquals(1.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.request(this, Float.POSITIVE_INFINITY, 0, 0);
            assertEquals(1.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.request(this, -1.0f, 0, 0);
            assertEquals(0.1f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.request(this, 30.0f, 0, 0);
            assertEquals(20.0f, CONTROLLER.activeTimerSpeed());
        });
    }

    private static void withEmptyController(Runnable test) {
        synchronized (CONTROLLER) {
            CONTROLLER.reset();
            try {
                test.run();
            } finally {
                CONTROLLER.reset();
            }
        }
    }
}
