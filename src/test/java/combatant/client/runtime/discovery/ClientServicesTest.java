/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.discovery;

import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

final class ClientServicesTest {
    private static final class ServiceA implements ClientServiceProvider {
        private final Runnable onStart;
        private final Runnable onClose;
        ServiceA(Runnable onStart, Runnable onClose) { this.onStart = onStart; this.onClose = onClose; }
        @Override public void start(OwnerScope owner) {
            onStart.run();
            owner.own(onClose::run);
        }
    }

    private static final class ServiceB implements ClientServiceProvider {
        private final Runnable onStart;
        private final Runnable onClose;
        ServiceB(Runnable onStart, Runnable onClose) { this.onStart = onStart; this.onClose = onClose; }
        @Override public void start(OwnerScope owner) {
            onStart.run();
            owner.own(onClose::run);
        }
    }

    private static final class ServiceC implements ClientServiceProvider {
        private final Runnable onStart;
        ServiceC(Runnable onStart) { this.onStart = onStart; }
        @Override public void start(OwnerScope owner) { onStart.run(); }
    }

    @AfterEach
    void tearDown() {
        ClientServices.stop();
    }

    @Test
    void startsInTopologicalDependencyOrderAndClosesInReverse() {
        List<String> events = new ArrayList<>();
        // ServiceA requires ServiceB; list ServiceA before ServiceB to verify topological sort.
        List<ClientServices.Entry<?>> entries = List.of(
                new ClientServices.Entry<>(ServiceA.class, List.of(ServiceB.class),
                        () -> new ServiceA(() -> events.add("start:A"), () -> events.add("close:A"))),
                new ClientServices.Entry<>(ServiceB.class, List.of(),
                        () -> new ServiceB(() -> events.add("start:B"), () -> events.add("close:B")))
        );

        ClientServices.start(entries);
        assertTrue(ClientServices.isRunning());
        assertEquals(List.of("start:B", "start:A"), events);

        ClientServices.stop();
        assertFalse(ClientServices.isRunning());
        assertEquals(List.of("start:B", "start:A", "close:A", "close:B"), events);
    }

    @Test
    void detectsCyclesMissingDependenciesAndDuplicates() {
        // Cycle: A -> B -> A
        List<ClientServices.Entry<?>> cycle = List.of(
                new ClientServices.Entry<>(ServiceA.class, List.of(ServiceB.class), () -> new ServiceA(() -> { }, () -> { })),
                new ClientServices.Entry<>(ServiceB.class, List.of(ServiceA.class), () -> new ServiceB(() -> { }, () -> { }))
        );
        IllegalStateException cycleEx = assertThrows(IllegalStateException.class, () -> ClientServices.start(cycle));
        assertTrue(cycleEx.getMessage().contains("Service dependency cycle"));
        assertFalse(ClientServices.isRunning());

        // Missing dependency: A -> C (C absent)
        List<ClientServices.Entry<?>> missing = List.of(
                new ClientServices.Entry<>(ServiceA.class, List.of(ServiceC.class), () -> new ServiceA(() -> { }, () -> { }))
        );
        IllegalStateException missingEx = assertThrows(IllegalStateException.class, () -> ClientServices.start(missing));
        assertTrue(missingEx.getMessage().contains("Missing required service"));
        assertFalse(ClientServices.isRunning());

        // Duplicate service
        List<ClientServices.Entry<?>> duplicate = List.of(
                new ClientServices.Entry<>(ServiceA.class, List.of(), () -> new ServiceA(() -> { }, () -> { })),
                new ClientServices.Entry<>(ServiceA.class, List.of(), () -> new ServiceA(() -> { }, () -> { }))
        );
        IllegalStateException dupEx = assertThrows(IllegalStateException.class, () -> ClientServices.start(duplicate));
        assertTrue(dupEx.getMessage().contains("Duplicate service"));
        assertFalse(ClientServices.isRunning());
    }

    @Test
    void rollsBackAlreadyStartedServicesWhenLaterServiceFails() {
        AtomicBoolean aClosed = new AtomicBoolean();
        List<ClientServices.Entry<?>> entries = List.of(
                new ClientServices.Entry<>(ServiceA.class, List.of(),
                        () -> new ServiceA(() -> { }, () -> aClosed.set(true))),
                new ClientServices.Entry<>(ServiceB.class, List.of(ServiceA.class),
                        () -> new ServiceB(() -> { throw new IllegalStateException("B failed"); }, () -> { }))
        );

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> ClientServices.start(entries));
        assertEquals("B failed", ex.getMessage());
        assertTrue(aClosed.get(), "Previously started services must be closed on rollback");
        assertFalse(ClientServices.isRunning());
    }

    @Test
    void wrongThreadStopPreservesRootSoOwnerThreadCanStillStopCleanly() throws Exception {
        AtomicBoolean closed = new AtomicBoolean();
        List<ClientServices.Entry<?>> entries = List.of(
                new ClientServices.Entry<>(ServiceA.class, List.of(),
                        () -> new ServiceA(() -> { }, () -> closed.set(true)))
        );

        ClientServices.start(entries);
        assertTrue(ClientServices.isRunning());

        try (var executor = Executors.newSingleThreadExecutor()) {
            ExecutionException wrongThread = assertThrows(ExecutionException.class,
                    () -> executor.submit(ClientServices::stop).get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalStateException.class, wrongThread.getCause());
        }

        // Root must NOT have been lost; service is still running and owner-thread stop closes it cleanly.
        assertTrue(ClientServices.isRunning());
        assertFalse(closed.get());

        ClientServices.stop();
        assertFalse(ClientServices.isRunning());
        assertTrue(closed.get());
    }
}
