/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.notification;

import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

final class NotificationCollectorTest {
    private static final Class<ClientNotificationChannel> CHANNEL = ClientNotificationChannel.class;
    private enum Key { PROGRESS }
    private static final class OtherSource { }

    private static NotificationChannelDefinition timed(int capacity) {
        return new NotificationChannelDefinition(capacity, new NotificationChannelDefinition.Timed(Duration.ofSeconds(2)));
    }

    private static NotificationChannelDefinition persistent(NotificationChannelDefinition.Persistent retention) {
        return new NotificationChannelDefinition(8, retention);
    }

    private static NotificationMessage message(String text) {
        return NotificationMessage.message(NotificationCollectorTest.class, NotificationMessage.Severity.INFO, text);
    }

    private static NotificationMessage active(String text) {
        return NotificationMessage.persistentMessage(NotificationCollectorTest.class, NotificationMessage.Severity.INFO, text);
    }

    private static OwnerScope owner(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(NotificationCollectorTest.class, lifetime, () -> true);
    }

    @Test
    void independentInstancesRejectForeignHandlesAndKeepReadStateLocal() {
        try (var first = new NotificationCollector(timed(8), () -> 0L); var second = new NotificationCollector(timed(8), () -> 0L)) {
            var a = first.publish(message("first"));
            var b = second.publish(message("first"));
            assertNotEquals(a.handle(), b.handle());
            assertFalse(second.dismiss(a.handle(), a.revision()));
            assertTrue(first.markRead(a.handle(), a.revision()));
            assertTrue(first.snapshot().entries().getFirst().read());
            assertFalse(second.snapshot().entries().getFirst().read());
            assertFalse(first.dismiss(a.handle(), a.revision()));
        }
    }

    @Test
    void upsertUsesSourceAndTypedKeyAndRejectsStaleUpdates() {
        try (var collector = new NotificationCollector(timed(8), () -> 0L)) {
            var a = collector.upsert(Key.PROGRESS, active("start"));
            var b = collector.upsert(Key.PROGRESS, active("progress"));
            assertEquals(a.handle(), b.handle());
            assertEquals(a.revision() + 1, b.revision());
            assertNull(collector.update(a.handle(), a.revision(), message("stale")));
            collector.upsert(Key.PROGRESS, NotificationMessage.message(OtherSource.class,
                    NotificationMessage.Severity.INFO, "independent"));
            assertEquals(2, collector.snapshot().entries().size());
            assertTrue(collector.remove(NotificationCollectorTest.class, Key.PROGRESS));
            assertEquals(OtherSource.class, collector.snapshot().entries().getFirst().message().source());
            var replacement = collector.upsert(Key.PROGRESS, active("new"));
            assertNotEquals(a.handle(), replacement.handle());
            assertFalse(collector.dismiss(b.handle(), b.revision()));
        }
    }

    @Test
    void timedRetentionUsesLastContentUpdateAndNeverExpiresActiveEntries() {
        AtomicLong clock = new AtomicLong();
        try (var collector = new NotificationCollector(timed(8), clock::get)) {
            var entry = collector.upsert(Key.PROGRESS, message("first"));
            clock.set(TimeUnit.SECONDS.toNanos(1));
            var updated = collector.update(entry.handle(), entry.revision(), message("updated"));
            assertNotNull(updated);
            assertTrue(collector.markRead(updated.handle(), updated.revision()));
            clock.set(TimeUnit.SECONDS.toNanos(2));
            assertEquals(1, collector.snapshot().entries().size());
            clock.set(TimeUnit.SECONDS.toNanos(3));
            assertTrue(collector.snapshot().entries().isEmpty());
            assertEquals(1, collector.snapshot().expired());
            collector.upsert(Key.PROGRESS, active("working"));
            clock.set(TimeUnit.SECONDS.toNanos(100));
            assertEquals(1, collector.snapshot().entries().size());
            collector.upsert(Key.PROGRESS, message("done"));
            clock.set(TimeUnit.SECONDS.toNanos(102));
            assertTrue(collector.snapshot().entries().isEmpty());
            assertEquals(2, collector.snapshot().expired());
        }
    }

    @Test
    void readAndDismissPoliciesRemainIndependentOfActiveLifetime() {
        try (var unread = new NotificationCollector(persistent(NotificationChannelDefinition.Persistent.UNTIL_READ));
             var history = new NotificationCollector(persistent(NotificationChannelDefinition.Persistent.UNTIL_DISMISSED))) {
            var a = unread.publish(message("notice"));
            var b = history.publish(message("notice"));
            assertTrue(unread.markRead(a.handle(), a.revision()));
            assertTrue(unread.snapshot().entries().isEmpty());
            assertTrue(history.markRead(b.handle(), b.revision()));
            var read = history.snapshot().entries().getFirst();
            assertTrue(read.read());
            assertTrue(history.dismiss(read.handle(), read.revision()));
            assertTrue(history.snapshot().entries().isEmpty());
            assertThrows(IllegalArgumentException.class, () -> unread.publish(active("unkeyed")));
            var active = unread.upsert(Key.PROGRESS, active("working"));
            assertTrue(unread.markRead(active.handle(), active.revision()));
            assertEquals(1, unread.snapshot().entries().size());
            assertTrue(unread.remove(NotificationCollectorTest.class, Key.PROGRESS));
        }
    }

    @Test
    void capacityIsBoundedAndSnapshotsAreImmutableAndReused() {
        try (var collector = new NotificationCollector(timed(2), () -> 0L)) {
            var first = collector.publish(message("one"));
            collector.publish(message("two"));
            var before = collector.snapshot();
            assertSame(before, collector.snapshot());
            assertThrows(UnsupportedOperationException.class, () -> before.entries().clear());
            collector.publish(message("three"));
            var after = collector.snapshot();
            assertEquals(2, after.entries().size());
            assertEquals(1, after.evicted());
            assertEquals(first, before.entries().getFirst());
            assertFalse(after.entries().contains(first));
            assertNotSame(before, after);
        }
    }

    @Test
    void subscriptionsCoalesceAndDispatchOnlyOnTheirOwnerThread() throws Exception {
        try (var collector = new NotificationCollector(timed(8), () -> 0L); var executor = Executors.newSingleThreadExecutor()) {
            var deliveries = new AtomicInteger();
            try (var subscription = collector.subscribe(snapshot -> deliveries.incrementAndGet())) {
                assertTrue(subscription.dispatch());
                assertFalse(subscription.dispatch());
                executor.submit(() -> { collector.publish(message("one")); collector.publish(message("two")); }).get(5, TimeUnit.SECONDS);
                assertEquals(1, deliveries.get());
                var error = assertThrows(ExecutionException.class,
                        () -> executor.submit((java.util.concurrent.Callable<Boolean>) subscription::dispatch).get(5, TimeUnit.SECONDS));
                assertInstanceOf(IllegalStateException.class, error.getCause());
                assertTrue(subscription.dispatch());
                assertEquals(2, deliveries.get());
                assertFalse(subscription.dispatch());
            }
        }
    }

    @Test
    void failedPresenterDoesNotPreventDeliveryToAnotherPresenter() {
        try (var collector = new NotificationCollector(timed(8), () -> 0L);
             var failed = collector.subscribe(snapshot -> { throw new IllegalStateException("presenter"); })) {
            var deliveries = new AtomicInteger();
            try (var healthy = collector.subscribe(snapshot -> deliveries.incrementAndGet())) {
                collector.publish(message("notice"));
                assertThrows(IllegalStateException.class, failed::dispatch);
                assertFalse(failed.dispatch());
                assertTrue(healthy.dispatch());
                assertEquals(1, deliveries.get());
            }
        }
    }

    @Test
    void routingDeliversToEveryLiveInstanceAndNeverSharesReadState() {
        try (var registry = new NotificationRegistry();
             var hudOwner = owner(OwnerScope.Lifetime.FEATURE);
             var guiOwner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var registration = registry.register(CHANNEL, NotificationChannelDefinition.Scope.CLIENT);
            assertThrows(IllegalArgumentException.class, () -> registry.register(CHANNEL, NotificationChannelDefinition.Scope.CLIENT));
            assertFalse(registry.publish(CHANNEL, null, message("no subscribers")));
            var hud = registration.create(hudOwner, persistent(NotificationChannelDefinition.Persistent.UNTIL_READ));
            var gui = registry.create(CHANNEL, guiOwner, persistent(NotificationChannelDefinition.Persistent.UNTIL_DISMISSED));
            assertTrue(registry.publish(CHANNEL, Key.PROGRESS, active("working")));
            var a = hud.snapshot().entries().getFirst();
            var b = gui.snapshot().entries().getFirst();
            assertNotEquals(a.handle(), b.handle());
            assertTrue(gui.markRead(b.handle(), b.revision()));
            assertFalse(hud.snapshot().entries().getFirst().read());
            hudOwner.close();
            assertTrue(hud.snapshot().closed());
            assertTrue(registry.remove(CHANNEL, NotificationCollectorTest.class, Key.PROGRESS));
            assertTrue(gui.snapshot().entries().isEmpty());
            registration.close();
            assertTrue(gui.snapshot().closed());
            assertThrows(IllegalArgumentException.class, () -> registry.create(CHANNEL, guiOwner, timed(8)));
        }
    }

    @Test
    void resetInvalidatesInstancesButKeepsChannelRegistration() {
        try (var registry = new NotificationRegistry(); var owner = owner(OwnerScope.Lifetime.WORLD)) {
            registry.register(CHANNEL, NotificationChannelDefinition.Scope.WORLD);
            var first = registry.create(CHANNEL, owner, persistent(NotificationChannelDefinition.Persistent.UNTIL_DISMISSED));
            var entry = first.publish(message("old"));
            registry.reset(NotificationChannelDefinition.Scope.WORLD);
            assertTrue(first.snapshot().closed());
            assertThrows(IllegalStateException.class, () -> first.publish(message("late")));
            var next = registry.create(CHANNEL, owner, persistent(NotificationChannelDefinition.Persistent.UNTIL_DISMISSED));
            assertNotEquals(first.snapshot().instanceId(), next.snapshot().instanceId());
            assertFalse(next.dismiss(entry.handle(), entry.revision()));
            assertTrue(next.snapshot().entries().isEmpty());
        }
    }

    @Test
    void concurrentProducersAreBoundedAndDoNotInvokePresenters() throws Exception {
        try (var collector = new NotificationCollector(new NotificationChannelDefinition(512, NotificationChannelDefinition.Persistent.UNTIL_DISMISSED)); var executor = Executors.newFixedThreadPool(4)) {
            AtomicInteger deliveries = new AtomicInteger();
            try (var subscription = collector.subscribe(snapshot -> deliveries.incrementAndGet())) {
                var jobs = new java.util.ArrayList<java.util.concurrent.Future<?>>();
                for (int i = 0; i < 4; i++) {
                    jobs.add(executor.submit(() -> {
                        for (int j = 0; j < 256; j++) collector.publish(message("event"));
                    }));
                }
                for (var job : jobs) job.get(5, TimeUnit.SECONDS);
                assertEquals(0, deliveries.get());
                var snapshot = collector.snapshot();
                assertEquals(512, snapshot.entries().size());
                assertEquals(512, snapshot.evicted());
                assertEquals(512L, snapshot.entries().stream().map(NotificationEntry::handle).distinct().count());
                assertTrue(subscription.dispatch());
                assertEquals(1, deliveries.get());
            }
        }
    }

    @Test
    void closedRegistryPublishAndRemoveReturnFalseWithoutThrowing() {
        var registry = new NotificationRegistry();
        try (var owner = owner(OwnerScope.Lifetime.FEATURE)) {
            registry.register(CHANNEL, NotificationChannelDefinition.Scope.CLIENT);
            registry.create(CHANNEL, owner, persistent(NotificationChannelDefinition.Persistent.UNTIL_DISMISSED));
            registry.close();

            assertFalse(registry.publish(CHANNEL, null, message("after close")));
            assertFalse(registry.publish(CHANNEL, Key.PROGRESS, active("persistent after close")));
            assertFalse(registry.remove(CHANNEL, NotificationCollectorTest.class, Key.PROGRESS));
        }
    }

    @Test
    void removeAndResetRejectNullArgumentsEvenWithZeroCollectors() {
        try (var registry = new NotificationRegistry()) {
            registry.register(CHANNEL, NotificationChannelDefinition.Scope.CLIENT);
            assertThrows(NullPointerException.class, () -> registry.remove(null, NotificationCollectorTest.class, Key.PROGRESS));
            assertThrows(NullPointerException.class, () -> registry.remove(CHANNEL, null, Key.PROGRESS));
            assertThrows(NullPointerException.class, () -> registry.reset(null));
        }
    }

    @Test
    void concurrentPublishRemoveResetAndCloseCompleteWithoutDeadlockOrException() throws Exception {
        var registry = new NotificationRegistry();
        try (var owner = owner(OwnerScope.Lifetime.WORLD); var executor = Executors.newFixedThreadPool(4)) {
            registry.register(CHANNEL, NotificationChannelDefinition.Scope.WORLD);
            registry.create(CHANNEL, owner, persistent(NotificationChannelDefinition.Persistent.UNTIL_DISMISSED));

            var failures = new java.util.concurrent.CopyOnWriteArrayList<Throwable>();
            var jobs = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 2; i++) {
                jobs.add(executor.submit(() -> {
                    try {
                        for (int j = 0; j < 200; j++) {
                            registry.publish(CHANNEL, Key.PROGRESS, active("msg-" + j));
                            registry.remove(CHANNEL, NotificationCollectorTest.class, Key.PROGRESS);
                        }
                    } catch (Throwable t) {
                        failures.add(t);
                    }
                }));
            }
            jobs.add(executor.submit(() -> {
                try {
                    for (int j = 0; j < 50; j++) {
                        registry.reset(NotificationChannelDefinition.Scope.WORLD);
                    }
                } catch (Throwable t) {
                    failures.add(t);
                }
            }));
            jobs.add(executor.submit(() -> {
                try {
                    Thread.sleep(2);
                    registry.close();
                } catch (Throwable t) {
                    failures.add(t);
                }
            }));

            for (var job : jobs) job.get(5, TimeUnit.SECONDS);
            assertTrue(failures.isEmpty(), "Unexpected concurrent failures: " + failures);
        } finally {
            registry.close();
        }
    }
}
