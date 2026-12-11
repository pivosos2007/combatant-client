/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.runtime.task.TaskScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptOwnerDecisionLaneTest {
    @Test
    void saturatedVisualLaneAdmitsBoundedOwnerDecisionsInFifoOrder() throws Exception {
        int lane = UiScriptWorkerPool.selectLane();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(144);
        var order = new ArrayList<Integer>();
        try (var scope = new TaskScope(17)) {
            assertTrue(UiScriptWorkerPool.submit(lane, () -> block(started, release)));
            assertTrue(started.await(3, TimeUnit.SECONDS));
            for (int i = 0; i < 128; i++) {
                int value = i;
                assertTrue(UiScriptWorkerPool.submit(lane, () -> { order.add(value); finished.countDown(); }));
            }
            assertFalse(UiScriptWorkerPool.submit(lane, () -> {}));
            for (int i = 128; i < 144; i++) {
                int value = i;
                assertTrue(UiScriptWorkerPool.submitOwnerDecision(lane, scope,
                        task -> { order.add(value); finished.countDown(); }));
            }
            assertFalse(UiScriptWorkerPool.submitOwnerDecision(lane, scope, task -> {}));
            assertEquals(16, scope.inFlight());
            assertFalse(UiScriptWorkerPool.submit(lane, () -> {}));
            release.countDown();
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            assertEquals(144, order.size());
            for (int i = 0; i < 144; i++) assertEquals(i, order.get(i).intValue());
        } finally {
            release.countDown();
        }
    }

    @Test
    void cancelledOwnerDecisionsReleaseReservedCapacityBeforeNextWork() throws Exception {
        int lane = UiScriptWorkerPool.selectLane();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch checked = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(144);
        AtomicInteger accepted = new AtomicInteger();
        AtomicInteger cancelledRuns = new AtomicInteger();
        try (var stale = new TaskScope(16); var live = new TaskScope(17)) {
            assertTrue(UiScriptWorkerPool.submit(lane, () -> block(started, release)));
            assertTrue(started.await(3, TimeUnit.SECONDS));
            // Marker runs after beforeExecute purges cancelled TaskScope futures.
            assertTrue(UiScriptWorkerPool.submit(lane, () -> {
                for (int i = 0; i < 17; i++) {
                    if (UiScriptWorkerPool.submitOwnerDecision(lane, live, task -> finished.countDown())) {
                        accepted.incrementAndGet();
                    }
                }
                checked.countDown();
            }));
            for (int i = 0; i < 127; i++) assertTrue(UiScriptWorkerPool.submit(lane, finished::countDown));
            for (int i = 0; i < 16; i++) {
                assertTrue(UiScriptWorkerPool.submitOwnerDecision(lane, stale, task -> cancelledRuns.incrementAndGet()));
            }
            stale.close();
            UiScriptWorkerPool.invalidate(lane);
            release.countDown();
            assertTrue(checked.await(5, TimeUnit.SECONDS));
            assertEquals(17, accepted.get());
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            assertEquals(0, cancelledRuns.get());
        } finally {
            release.countDown();
        }
    }

    @Test
    void rejectedOwnerDecisionRetriesWithoutDocumentPump() throws Exception {
        int lane = UiScriptWorkerPool.selectLane();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch delivered = new CountDownLatch(1);
        AtomicBoolean alive = new AtomicBoolean(true);
        AtomicBoolean pending = new AtomicBoolean();
        AtomicInteger preceding = new AtomicInteger();
        AtomicInteger observed = new AtomicInteger(-1);
        try (var filler = new TaskScope(16); var decision = new TaskScope(1)) {
            assertTrue(UiScriptWorkerPool.submit(lane, () -> {
                UiScriptWorkerPool.openInstance(lane, alive::get, () -> {
                    if (!pending.get()) return;
                    if (UiScriptWorkerPool.submitOwnerDecision(lane, decision, task -> {
                        observed.set(preceding.get());
                        delivered.countDown();
                    })) pending.set(false);
                    else UiScriptWorkerPool.requestOwnerDecisionRetry(lane);
                });
                block(started, release);
            }));
            assertTrue(started.await(3, TimeUnit.SECONDS));
            for (int i = 0; i < 128; i++) {
                assertTrue(UiScriptWorkerPool.submit(lane, preceding::incrementAndGet));
            }
            for (int i = 0; i < 16; i++) {
                assertTrue(UiScriptWorkerPool.submitOwnerDecision(lane, filler, task -> preceding.incrementAndGet()));
            }
            assertFalse(UiScriptWorkerPool.submitOwnerDecision(lane, decision, task -> {}));
            pending.set(true);
            UiScriptWorkerPool.requestOwnerDecisionRetry(lane);
            release.countDown();
            assertTrue(delivered.await(5, TimeUnit.SECONDS));
            assertEquals(144, observed.get());
            assertFalse(pending.get());
        } finally {
            alive.set(false);
            release.countDown();
            UiScriptWorkerPool.invalidate(lane);
        }
    }

    @Test
    void retiredInstanceDoesNotRetryDecision() throws Exception {
        int lane = UiScriptWorkerPool.selectLane();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        AtomicBoolean alive = new AtomicBoolean(true);
        AtomicInteger retries = new AtomicInteger();
        try {
            assertTrue(UiScriptWorkerPool.submit(lane, () -> {
                UiScriptWorkerPool.openInstance(lane, alive::get, retries::incrementAndGet);
                block(started, release);
            }));
            assertTrue(started.await(3, TimeUnit.SECONDS));
            alive.set(false);
            UiScriptWorkerPool.requestOwnerDecisionRetry(lane);
            assertTrue(UiScriptWorkerPool.submit(lane, finished::countDown));
            release.countDown();
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            assertEquals(0, retries.get());
        } finally {
            alive.set(false);
            release.countDown();
            UiScriptWorkerPool.invalidate(lane);
        }
    }

    @Test
    void idleLaneRetriesOnlyAfterExplicitRequest() throws Exception {
        int lane = UiScriptWorkerPool.selectLane();
        CountDownLatch opened = new CountDownLatch(1);
        CountDownLatch passed = new CountDownLatch(1);
        CountDownLatch retried = new CountDownLatch(1);
        AtomicBoolean alive = new AtomicBoolean(true);
        AtomicInteger calls = new AtomicInteger();
        try {
            assertTrue(UiScriptWorkerPool.submit(lane, () -> {
                UiScriptWorkerPool.openInstance(lane, alive::get, () -> {
                    calls.incrementAndGet();
                    retried.countDown();
                });
                opened.countDown();
            }));
            assertTrue(opened.await(5, TimeUnit.SECONDS));
            assertTrue(UiScriptWorkerPool.submit(lane, passed::countDown));
            assertTrue(passed.await(5, TimeUnit.SECONDS));
            assertEquals(0, calls.get());
            UiScriptWorkerPool.requestOwnerDecisionRetry(lane);
            assertTrue(retried.await(5, TimeUnit.SECONDS));
            assertEquals(1, calls.get());
        } finally {
            alive.set(false);
            UiScriptWorkerPool.invalidate(lane);
        }
    }

    @Test
    void explicitRetirementClosesOnlyExactInstanceAndRemovesItsRetry() throws Exception {
        int lane = UiScriptWorkerPool.selectLane();
        AtomicBoolean alive = new AtomicBoolean(true);
        AtomicInteger retiredRetries = new AtomicInteger();
        AtomicInteger liveRetries = new AtomicInteger();
        var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        CountDownLatch finished = new CountDownLatch(1);
        CountDownLatch retried = new CountDownLatch(1);
        try {
            assertTrue(UiScriptWorkerPool.submit(lane, () -> {
                try {
                    var retired = UiScriptWorkerPool.openInstance(lane, alive::get, retiredRetries::incrementAndGet);
                    var live = UiScriptWorkerPool.openInstance(lane, alive::get, () -> {
                        liveRetries.incrementAndGet();
                        retried.countDown();
                    });
                    UiScriptWorkerPool.retireInstance(lane, retired);
                    UiScriptWorkerPool.retireInstance(lane, retired);
                    assertThrows(IllegalStateException.class, () -> retired.render(null, null));
                    assertFalse(live.render(null, null).success());
                    UiScriptWorkerPool.requestOwnerDecisionRetry(lane);
                } catch (Throwable error) {
                    failure.set(error);
                } finally {
                    finished.countDown();
                }
            }));
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            assertNull(failure.get());
            assertTrue(retried.await(5, TimeUnit.SECONDS));
            assertEquals(0, retiredRetries.get());
            assertEquals(1, liveRetries.get());
        } finally {
            alive.set(false);
            UiScriptWorkerPool.invalidate(lane);
        }
    }

    private static void block(CountDownLatch started, CountDownLatch release) {
        started.countDown();
        try {
            release.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
