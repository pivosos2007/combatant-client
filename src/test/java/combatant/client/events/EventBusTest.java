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

    private static class BaseListener {
        final List<String> order;

        BaseListener(List<String> order) {
            this.order = order;
        }

        @EventHandler(priority = 1)
        private void onBase(ChildEvent event) {
            order.add("base");
        }
    }

    private static final class InheritingListener extends BaseListener {
        InheritingListener(List<String> order) {
            super(order);
        }

        @EventHandler(priority = 2)
        private void onChild(ChildEvent event) {
            order.add("child");
        }
    }

    private static class OverriddenListenerBase {
        final List<String> order;

        OverriddenListenerBase(List<String> order) {
            this.order = order;
        }

        @EventHandler
        void onEvent(ChildEvent event) {
            order.add("base");
        }
    }

    private static final class OverridingListener extends OverriddenListenerBase {
        OverridingListener(List<String> order) {
            super(order);
        }

        @Override
        @EventHandler
        void onEvent(ChildEvent event) {
            order.add("override");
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

        bus.register(ownedListener, gateModule, gateModule::isEnabled,
                (phase, cause) -> FailureIsolation.reportModule(gateModule, phase, cause),
                FailureBoundary.ISOLATE);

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
        bus.register(healthyOwned, gateModule, gateModule::isEnabled,
                (phase, cause) -> FailureIsolation.reportModule(gateModule, phase, cause),
                FailureBoundary.ISOLATE);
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

    @Test
    void dispatchesInheritedHandlers() {
        List<String> order = new ArrayList<>();
        bus.register(new InheritingListener(order));

        bus.post(new ChildEvent());

        assertEquals(List.of("child", "base"), order);
    }

    @Test
    void overriddenHandlerIsNotDispatchedTwice() {
        List<String> order = new ArrayList<>();
        bus.register(new OverridingListener(order));

        bus.post(new ChildEvent());

        assertEquals(List.of("override"), order);
    }

    @Test
    void hasListenersReflectsModuleGateState() {
        TestGateModule gateModule = new TestGateModule();
        Object listener = new Object() {
            @EventHandler
            void onEvent(ChildEvent event) {
            }
        };
        bus.register(listener, gateModule, gateModule::isEnabled,
                (phase, cause) -> FailureIsolation.reportModule(gateModule, phase, cause),
                FailureBoundary.ISOLATE);

        gateModule.forcedEnabled = false;
        assertFalse(bus.hasListeners(ChildEvent.class));
        gateModule.forcedEnabled = true;
        assertTrue(bus.hasListeners(ChildEvent.class));
    }

    @Test
    void hasListenersRejectsQuarantinedIsolatedListener() {
        AtomicInteger calls = new AtomicInteger();
        Object listener = new Object() {
            @EventHandler
            void onEvent(ChildEvent event) {
                calls.incrementAndGet();
                throw new IllegalStateException("isolated listener failure");
            }
        };
        bus.register(listener);
        assertTrue(bus.hasListeners(ChildEvent.class));

        bus.post(new ChildEvent());
        assertEquals(1, calls.get());
        assertNotNull(ErrorHandler.failure(listener));
        assertFalse(bus.hasListeners(ChildEvent.class));

        bus.post(new ChildEvent());
        assertEquals(1, calls.get());
    }

    @Test
    void hasListenersIsFalseWhileRuntimeInactive() {
        bus.register(new Object() {
            @EventHandler
            void onEvent(ChildEvent event) {
            }
        });
        assertTrue(bus.hasListeners(ChildEvent.class));

        assertTrue(ClientRuntime.enterSoftPanic("hasListeners test"));
        assertFalse(bus.hasListeners(ChildEvent.class));
    }

    @Test
    void customGateFailureReporterAndOwnerScopeWorkWithoutModuleCoupling() {
        java.util.concurrent.atomic.AtomicBoolean active = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicReference<String> reportedPhase = new java.util.concurrent.atomic.AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();
        Object listener = new Object() {
            @EventHandler
            void onEvent(ChildEvent event) {
                calls.incrementAndGet();
                if (calls.get() == 2) throw new IllegalStateException("custom failure");
            }
        };
        bus.register(listener, listener, active::get, (phase, cause) -> reportedPhase.set(phase), FailureBoundary.ISOLATE);

        assertFalse(bus.hasListeners(ChildEvent.class));
        bus.post(new ChildEvent());
        assertEquals(0, calls.get());

        active.set(true);
        assertTrue(bus.hasListeners(ChildEvent.class));
        bus.post(new ChildEvent());
        assertEquals(1, calls.get());

        bus.post(new ChildEvent());
        assertEquals(2, calls.get());
        assertNotNull(reportedPhase.get());

        // OwnerScope registration stops dispatching after owner.close()
        AtomicInteger scopedCalls = new AtomicInteger();
        combatant.client.runtime.OwnerScope owner = new combatant.client.runtime.OwnerScope(
                EventBusTest.class, combatant.client.runtime.OwnerScope.Lifetime.FEATURE, () -> true);
        Object scopedListener = new Object() {
            @EventHandler
            void onEvent(ChildEvent event) {
                scopedCalls.incrementAndGet();
            }
        };
        bus.register(owner, scopedListener);
        bus.post(new ChildEvent());
        assertEquals(1, scopedCalls.get());

        owner.close();
        bus.post(new ChildEvent());
        assertEquals(1, scopedCalls.get());
    }

    @Test
    void invalidHandlerSignaturesAreRejectedWithoutPartialRegistration() {
        Object mixed = new Object() {
            @EventHandler
            void valid(ChildEvent event) {
            }

            @EventHandler
            void wrongParameter(String value) {
            }
        };
        assertThrows(IllegalArgumentException.class, () -> bus.register(mixed));
        assertFalse(bus.hasListeners(ChildEvent.class));
        assertEquals(0, bus.listenerCount());

        Object missingParameter = new Object() {
            @EventHandler
            void missing() {
            }
        };
        assertThrows(IllegalArgumentException.class, () -> bus.register(missingParameter));

        Object wrongReturn = new Object() {
            @EventHandler
            int returnsInt(ChildEvent event) {
                return 0;
            }
        };
        assertThrows(IllegalArgumentException.class, () -> bus.register(wrongReturn));
        assertFalse(bus.hasListeners(ChildEvent.class));
        assertEquals(0, bus.listenerCount());
    }
}
