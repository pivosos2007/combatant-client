/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.error;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class FailureRegistrySnapshotTest {
    private static final class EqualKey {
        @Override
        public boolean equals(Object other) {
            return other instanceof EqualKey;
        }

        @Override
        public int hashCode() {
            return 1;
        }
    }

    @Test
    void lockFreeReadsPublishEveryMutationAndPreserveIdentitySemantics() {
        FailureRegistry registry = new FailureRegistry();
        EqualKey first = new EqualKey();
        EqualKey second = new EqualKey();

        assertFalse(registry.hasActiveFailures());
        assertNull(registry.snapshot(null));
        assertFalse(registry.blocked(null));
        assertTrue(registry.healthy(null));
        assertFalse(registry.current(null, 1L));
        assertTrue(registry.healthy(first));
        assertFalse(registry.blocked(first));
        assertNull(registry.snapshot(first));

        FailureRegistry.Failure failure = registry.report(first, FailureRegistry.Scope.COMPONENT,
                "owner", "component", "phase", new RuntimeException("boom"));
        assertTrue(registry.hasActiveFailures());
        assertEquals(failure, registry.snapshot(first));
        assertTrue(registry.blocked(first));
        assertFalse(registry.healthy(first));
        assertTrue(registry.current(first, failure.id()));
        assertFalse(registry.current(first, failure.id() + 1));
        assertNull(registry.snapshot(null));
        assertFalse(registry.blocked(null));
        assertTrue(registry.healthy(null));
        assertFalse(registry.current(null, failure.id()));

        // Identity-keyed: an equal-but-distinct key must not resolve to the same failure.
        assertNull(registry.snapshot(second));
        assertTrue(registry.healthy(second));
        assertFalse(registry.blocked(second));
        assertFalse(registry.current(second, failure.id()));

        FailureRegistry.Report repeated = registry.reportDetailed(first, FailureRegistry.Scope.COMPONENT,
                "owner", "component", "phase", new RuntimeException("again"));
        assertFalse(repeated.created());
        assertEquals(2, repeated.failure().occurrences());
        assertEquals(repeated.failure(), registry.snapshot(first));
        assertEquals(failure.id(), repeated.failure().id());

        assertEquals(FailureRegistry.State.QUARANTINED, registry.quarantine(first).state());
        assertEquals(FailureRegistry.State.QUARANTINED, registry.snapshot(first).state());
        assertTrue(registry.blocked(first));
        assertEquals(FailureRegistry.State.RECOVERING, registry.beginRecovery(first).state());
        assertEquals(FailureRegistry.State.RECOVERING, registry.snapshot(first).state());
        assertEquals(FailureRegistry.State.QUARANTINED, registry.recoveryFailed(first).state());
        assertEquals(FailureRegistry.State.QUARANTINED, registry.snapshot(first).state());
        assertNotNull(registry.beginRecovery(first));
        assertTrue(registry.recovered(first));
        assertNull(registry.snapshot(first));
        assertTrue(registry.healthy(first));
        assertFalse(registry.hasActiveFailures());
        assertFalse(registry.recovered(first));

        FailureRegistry.Failure kept = registry.report(first, FailureRegistry.Scope.COMPONENT,
                "owner", "component", "phase", new RuntimeException("kept"));
        FailureRegistry.Failure removed = registry.report(second, FailureRegistry.Scope.COMPONENT,
                "owner", "component", "phase", new RuntimeException("removed"));
        assertEquals(removed, registry.forget(second));
        assertNull(registry.snapshot(second));
        assertEquals(kept, registry.snapshot(first));
        assertTrue(registry.hasActiveFailures());

        registry.clear();
        assertFalse(registry.hasActiveFailures());
        assertNull(registry.snapshot(first));
        assertTrue(registry.history().isEmpty());
    }

    @Test
    void readersObserveStableFailureWhileWriterRepublishesSnapshots() throws Exception {
        FailureRegistry registry = new FailureRegistry();
        Object stable = new Object();
        FailureRegistry.Failure stableFailure = registry.report(stable, FailureRegistry.Scope.COMPONENT,
                "stable", "stable", "phase", new RuntimeException("stable"));

        AtomicBoolean running = new AtomicBoolean(true);
        AtomicReference<Throwable> readerFailure = new AtomicReference<>();
        CountDownLatch started = new CountDownLatch(2);
        Runnable reader = () -> {
            started.countDown();
            try {
                while (running.get()) {
                    FailureRegistry.Failure seen = registry.snapshot(stable);
                    if (seen == null || seen.id() != stableFailure.id()
                            || !registry.blocked(stable) || !registry.hasActiveFailures()) {
                        throw new AssertionError("Published failure state disappeared during concurrent updates");
                    }
                }
            } catch (Throwable failure) {
                readerFailure.compareAndSet(null, failure);
                running.set(false);
            }
        };
        Thread first = new Thread(reader, "failure-registry-reader-1");
        Thread second = new Thread(reader, "failure-registry-reader-2");
        first.start();
        second.start();
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            for (int i = 0; i < 150 && readerFailure.get() == null; i++) {
                Object churn = new Object();
                registry.report(churn, FailureRegistry.Scope.COMPONENT, "churn", "churn", "phase",
                        new RuntimeException("churn-" + i));
                registry.quarantine(churn);
                registry.beginRecovery(churn);
                registry.recovered(churn);
            }
        } finally {
            running.set(false);
            first.join(5000L);
            second.join(5000L);
        }

        assertNull(readerFailure.get());
        assertFalse(first.isAlive());
        assertFalse(second.isAlive());
        assertNotNull(registry.snapshot(stable));
        assertNotNull(registry.forget(stable));
        assertFalse(registry.hasActiveFailures());
        assertNull(registry.snapshot(stable));
        assertTrue(registry.healthy(stable));
        assertFalse(registry.blocked(stable));
    }
}
