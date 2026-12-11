/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.events;

import combatant.client.runtime.ClientRuntime;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class EventBusDecouplingTest {

    static final class SampleEvent extends Event {
    }

    @BeforeAll
    static void activateRuntime() {
        ClientRuntime.markActive("EventBusDecouplingTest");
    }

    @Test
    void listenerPolicyControlsPrecheckDispatchAndFailureRouting() throws Exception {
        EventBus bus = new EventBus();
        AtomicBoolean precheck = new AtomicBoolean(false);
        AtomicBoolean dispatch = new AtomicBoolean(false);
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> failedPhase = new AtomicReference<>();

        Object listener = new Object() {
            @EventHandler
            void onSample(SampleEvent event) {
                calls.incrementAndGet();
                if (calls.get() == 2) {
                    throw new IllegalStateException("boom");
                }
            }
        };

        EventBus.ListenerPolicy policy = new EventBus.ListenerPolicy(
                precheck::get,
                dispatch::get,
                (phase, cause) -> failedPhase.set(phase)
        );

        AutoCloseable subscription = bus.register(listener, policy);
        assertFalse(bus.hasListeners(SampleEvent.class));
        bus.post(new SampleEvent());
        assertEquals(0, calls.get());

        precheck.set(true);
        dispatch.set(true);
        assertTrue(bus.hasListeners(SampleEvent.class));

        bus.post(new SampleEvent());
        assertEquals(1, calls.get());
        assertNull(failedPhase.get());

        bus.post(new SampleEvent());
        assertEquals(2, calls.get());
        assertNotNull(failedPhase.get());
        assertTrue(failedPhase.get().contains("onSample"));

        subscription.close();
        assertFalse(bus.hasListeners(SampleEvent.class));
        bus.post(new SampleEvent());
        assertEquals(2, calls.get());
    }
}
