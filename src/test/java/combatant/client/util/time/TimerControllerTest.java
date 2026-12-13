/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.time;

import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimerControllerTest {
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
}
