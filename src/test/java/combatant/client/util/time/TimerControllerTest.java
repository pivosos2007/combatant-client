/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.time;

import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimerControllerTest {
    private static final TimerController CONTROLLER = TimerController.INSTANCE;
    private TimerController controller;

    @BeforeEach
    void setUp() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("TimerControllerTest setup");
        controller = TimerController.INSTANCE;
        controller.reset();
    }

    @AfterEach
    void tearDown() {
        controller.reset();
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void sanitizesNonFiniteSpeedsAndClampsRange() {
        controller.request("provider", Float.NaN, TimerController.NORMAL, 100);
        assertEquals(1.0f, controller.activeTimerSpeed());
        controller.request("provider", Float.POSITIVE_INFINITY, TimerController.NORMAL, 100);
        assertEquals(1.0f, controller.activeTimerSpeed());
        controller.request("provider", 100.0f, TimerController.NORMAL, 100);
        assertEquals(20.0f, controller.activeTimerSpeed());
        controller.request("provider", 0.0f, TimerController.NORMAL, 100);
        assertEquals(0.1f, controller.activeTimerSpeed());
    }

    @Test
    void highestPriorityWinsAndNewestBreaksTie() {
        controller.request("a", 2.0f, TimerController.NORMAL, 100);
        controller.request("b", 3.0f, TimerController.NORMAL, 100);
        assertEquals(3.0f, controller.activeTimerSpeed());
        controller.request("c", 4.0f, 50, 100);
        assertEquals(3.0f, controller.activeTimerSpeed());
        controller.request("d", 5.0f, TimerController.IMPORTANT_FOR_USAGE_1, 100);
        assertEquals(5.0f, controller.activeTimerSpeed());
    }

    @Test
    void requestExpiresAfterItsTickBudget() {
        controller.request("short", 2.0f, TimerController.NORMAL, 0);
        assertEquals(2.0f, controller.activeTimerSpeed());
        controller.tick();
        assertEquals(1.0f, controller.activeTimerSpeed());

        controller.request("longer", 3.0f, TimerController.NORMAL, 2);
        controller.tick();
        controller.tick();
        assertEquals(3.0f, controller.activeTimerSpeed());
        controller.tick();
        assertEquals(1.0f, controller.activeTimerSpeed());
    }

    @Test
    void maxTickBudgetDoesNotOverflow() {
        controller.request("forever", 2.0f, TimerController.NORMAL, Integer.MAX_VALUE);
        controller.tick();
        controller.tick();
        controller.tick();
        assertEquals(2.0f, controller.activeTimerSpeed());
        controller.clearProvider("forever");
        assertEquals(1.0f, controller.activeTimerSpeed());
    }

    @Test
    void clearProviderRemovesOnlyThatProvider() {
        controller.request("strong", 2.0f, TimerController.IMPORTANT_FOR_USAGE_1, 100);
        controller.request("weak", 3.0f, TimerController.NORMAL, 100);
        assertEquals(2.0f, controller.activeTimerSpeed());
        controller.clearProvider("strong");
        assertEquals(3.0f, controller.activeTimerSpeed());
    }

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
    void worldChangeClearsRequestsWithoutResettingSequence() {
        withEmptyController(() -> {
            CONTROLLER.request("provider", 4.0f, TimerController.IMPORTANT_FOR_USAGE_1, 100);
            assertEquals(4.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.onWorldChange(new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
            assertEquals(1.0f, CONTROLLER.activeTimerSpeed());
            CONTROLLER.request("provider", 2.0f, TimerController.NORMAL, 100);
            CONTROLLER.onWorldChange(new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));
            assertEquals(1.0f, CONTROLLER.activeTimerSpeed());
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
