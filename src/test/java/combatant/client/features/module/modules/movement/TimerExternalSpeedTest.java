/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.time.TimerController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimerExternalSpeedTest {
    @BeforeEach
    void setUp() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("TimerExternalSpeedTest setup");
        TimerController.INSTANCE.reset();
    }

    @AfterEach
    void tearDown() {
        TimerController.INSTANCE.reset();
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void externalSpeedExpiresWithItsControllerRequest() {
        Timer.setExternalTickTimer(3.0f);
        assertEquals(3.0f, Timer.getTickTimer());
        TimerController.INSTANCE.onTick(null);
        assertEquals(3.0f, Timer.getTickTimer());
        TimerController.INSTANCE.onTick(null);
        assertEquals(1.0f, Timer.getTickTimer());
    }

    @Test
    void externalSpeedIsClampedAndNonFiniteInputClearsIt() {
        Timer.setExternalTickTimer(50.0f);
        assertEquals(10.0f, Timer.getTickTimer());
        Timer.setExternalTickTimer(Float.NaN);
        assertEquals(1.0f, Timer.getTickTimer());
        Timer.setExternalTickTimer(2.5f);
        assertEquals(2.5f, Timer.getTickTimer());
        Timer.setExternalTickTimer(Float.POSITIVE_INFINITY);
        assertEquals(1.0f, Timer.getTickTimer());
    }

    @Test
    void worldChangeClearsExternalSpeed() {
        Timer.setExternalTickTimer(4.0f);
        assertEquals(4.0f, Timer.getTickTimer());
        TimerController.INSTANCE.onWorldChange(new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
        assertEquals(1.0f, Timer.getTickTimer());
        Timer.setExternalTickTimer(2.0f);
        TimerController.INSTANCE.onWorldChange(new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));
        assertEquals(1.0f, Timer.getTickTimer());
    }
}
