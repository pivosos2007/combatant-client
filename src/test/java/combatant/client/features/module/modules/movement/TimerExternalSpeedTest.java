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
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimerExternalSpeedTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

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
    void disconnectClearsModuleSpeedAndChargeBeforeAnotherWorldTicks() throws Exception {
        Timer timer = new Timer();
        var speed = Timer.class.getDeclaredField("tickTimer");
        speed.setAccessible(true);
        var pongs = Timer.class.getDeclaredField("heldPongs");
        pongs.setAccessible(true);
        @SuppressWarnings("unchecked")
        var queued = (java.util.Queue<Integer>) pongs.get(timer);
        try {
            speed.setFloat(null, 2.0f);
            Timer.energy = 0.8f;
            queued.add(42);
            timer.onWorldChange(new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
            assertEquals(1.0f, Timer.getTickTimer());
            assertEquals(0.0f, Timer.energy);
            assertEquals(0, queued.size());
        } finally {
            speed.setFloat(null, 1.0f);
            Timer.energy = 0.0f;
        }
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

    @Test
    void keyedExternalSpeedIsIndependentOfTimerModuleState() {
        Object owner = new Object();
        Timer.setExternalTickTimer(owner, 2.5f);
        assertEquals(2.5f, Timer.getTickTimer());
        Timer.clearExternalTickTimer(Timer.class);
        assertEquals(2.5f, Timer.getTickTimer());
        Timer.clearExternalTickTimer(owner);
        assertEquals(1.0f, Timer.getTickTimer());
    }
}
