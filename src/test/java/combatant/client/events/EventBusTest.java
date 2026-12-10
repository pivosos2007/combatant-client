/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.events;

import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.runtime.error.FailureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class EventBusTest {
    private static class BaseEvent extends Event { }
    private static final class ChildEvent extends BaseEvent { }

    @ModuleInfo(id = "test_gate_module", displayName = "Test Gate", category = ModuleCategory.MISC)
    private static final class TestGateModule extends Module {
        private volatile boolean forcedEnabled = true;

        @Override
        public boolean isEnabled() {
            return forcedEnabled;
        }
    }

    private static final class StaticHandlerListener {
        private static final AtomicInteger STATIC_CALLS = new AtomicInteger();

        @EventHandler
        private static void onStaticEvent(ChildEvent event) {
            STATIC_CALLS.incrementAndGet();
        }
    }

    private EventBus bus;

    @BeforeEach
    void setUp() {
        bus = new EventBus();
        ClientRuntime.markActive("EventBusTest setup");
        FailureIsolation.clearSession();
        StaticHandlerListener.STATIC_CALLS.set(0);
    }

    @AfterEach
    void tearDown() {
        bus.clear();
        FailureIsolation.clearSession();
        ClientRuntime.markActive("EventBusTest cleanup");
    }

    @Test
    void dispatchesConcreteBeforeSuperclassAndDescendingPriority() {
        List<String> order = new ArrayList<>();

        Object baseLow = new Object() {
            @EventHandler(priority = -5)
            void onBase(BaseEvent event) {
                order.add("base-low");
            }
        };
        Object baseHigh = new Object() {
            @EventHandler(priority = 10)
            void onBase(BaseEvent event) {
                order.add("base-high");
            }
        };
        Object childLow = new Object() {
            @EventHandler(priority = 1)
            void onChild(ChildEvent event) {
                order.add("child-low");
            }
        };
        Object childHigh = new Object() {
            @EventHandler(priority = 50)
            void onChild(ChildEvent event) {
                order.add("child-high");
            }
        };

        bus.register(baseLow);
        bus.register(baseHigh);
        bus.register(childLow);
        bus.register(childHigh);

        bus.post(new ChildEvent());

        assertEquals(List.of("child-high", "child-low", "base-high", "base-low"), order);
    }

    @Test
    void reentrantUnregisterPreventsLaterSubscriberFromRunning() {
        List<String> order = new ArrayList<>();
        Object second = new Object() {
            @EventHandler(priority = 0)
            void onEvent(ChildEvent event) {
                order.add("second");
            }
        };
        Object first = new Object() {
            @EventHandler(priority = 10)
            void onEvent(ChildEvent event) {
                order.add("first");
                bus.unregister(second);
            }
        };

        bus.register(first);
        bus.register(second);

        bus.post(new ChildEvent());

        assertEquals(List.of("first"), order);
        assertEquals(1, bus.listenerCount());
    }

    @Test
    void reentrantClearPreventsRemainingSubscribersFromRunning() {
        List<String> order = new ArrayList<>();
        Object second = new Object() {
            @EventHandler(priority = 0)
            void onEvent(ChildEvent event) {
                order.add("second");
            }
        };
        Object first = new Object() {
            @EventHandler(priority = 10)
            void onEvent(ChildEvent event) {
                order.add("first");
                bus.clear();
            }
        };

        bus.register(first);
        bus.register(second);

        bus.post(new ChildEvent());

        assertEquals(List.of("first"), order);
        assertEquals(0, bus.listenerCount());
        assertFalse(bus.hasListeners(ChildEvent.class));
    }

    @Test
    void midDispatchRuntimeTransitionOutOfActiveStopsRemainingSubscribers() {
        List<String> order = new ArrayList<>();
        Object second = new Object() {
            @EventHandler(priority = 0)
            void onEvent(ChildEvent event) {
                order.add("second");
            }
        };
        Object first = new Object() {
            @EventHandler(priority = 10)
            void onEvent(ChildEvent event) {
                order.add("first");
                assertTrue(ClientRuntime.enterSoftPanic("mid-dispatch test"));
            }
        };

        bus.register(first);
        bus.register(second);

        bus.post(new ChildEvent());

        assertEquals(List.of("first"), order);
    }

    @Test
    void registerOwnedUsesGateModuleAsIsolationKey() {
        TestGateModule gateModule = new TestGateModule();
        AtomicInteger invocations = new AtomicInteger();

        Object ownedListener = new Object() {
            @EventHandler
            void onEvent(ChildEvent event) {
                invocations.incrementAndGet();
                throw new IllegalStateException("owned listener boom");
            }
        };

        bus.registerOwned(gateModule, ownedListener);

        // First dispatch fails and reports failure under gateModule, not ownedListener.
        bus.post(new ChildEvent());
        assertEquals(1, invocations.get());
        assertNotNull(ErrorHandler.failure(gateModule));
        assertNull(ErrorHandler.failure(ownedListener));

        // Even though gateModule.isEnabled() is forced true (simulating before async cleanup),
        // EventBus checks ErrorHandler.canRun(gateModule) and immediately blocks re-entry.
        bus.post(new ChildEvent());
        assertEquals(1, invocations.get());

        // Also verify pre-existing failure on gateModule blocks an otherwise healthy owned listener.
        FailureIsolation.clearSession();
        AtomicInteger secondInvocations = new AtomicInteger();
        Object healthyOwned = new Object() {
            @EventHandler
            void onEvent(ChildEvent event) {
                secondInvocations.incrementAndGet();
            }
        };
        bus.registerOwned(gateModule, healthyOwned);
        ErrorHandler.report(gateModule, FailureRegistry.Scope.MODULE, gateModule.name(),
                gateModule.name(), "test", new RuntimeException("failed"), FailureBoundary.ISOLATE);

        bus.post(new ChildEvent());
        assertEquals(0, secondInvocations.get());
    }

    @Test
    void staticEventHandlerDispatchesCleanly() {
        StaticHandlerListener listener = new StaticHandlerListener();
        bus.register(listener);
        assertTrue(bus.hasListeners(ChildEvent.class));

        bus.post(new ChildEvent());
        bus.post(new ChildEvent());

        assertEquals(2, StaticHandlerListener.STATIC_CALLS.get());
    }
}
