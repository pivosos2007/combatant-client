/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.sound;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class SoundThreadBridgeTest {
    private static final long TIMEOUT_SECONDS = 5;

    @Test
    void interruptionBeforeClaimPreventsLaterEffects() throws Exception {
        var bridge = new SoundThreadBridge();
        var queue = new LinkedBlockingQueue<Runnable>();
        bridge.attach(queue::add);
        bridge.opened();
        var ran = new AtomicBoolean();
        var result = new AtomicReference<String>();
        var interrupted = new AtomicBoolean();
        Thread caller = Thread.ofPlatform().daemon().start(() -> {
            result.set(bridge.call(() -> { ran.set(true); return "handle"; }, "rejected"));
            interrupted.set(Thread.currentThread().isInterrupted());
        });
        try {
            Runnable queued = queue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertNotNull(queued);
            caller.interrupt();
            join(caller);
            queued.run();
            assertFalse(ran.get());
            assertEquals("rejected", result.get());
            assertTrue(interrupted.get());
        } finally {
            caller.interrupt();
            bridge.close(() -> {});
        }
    }

    @Test
    void preInterruptedCallerDoesNotSubmit() throws Exception {
        var bridge = new SoundThreadBridge();
        var queue = new LinkedBlockingQueue<Runnable>();
        bridge.attach(queue::add);
        bridge.opened();
        var result = new AtomicReference<String>();
        var interrupted = new AtomicBoolean();
        Thread caller = Thread.ofPlatform().daemon().start(() -> {
            Thread.currentThread().interrupt();
            result.set(bridge.call(() -> "handle", "rejected"));
            interrupted.set(Thread.currentThread().isInterrupted());
        });
        try {
            join(caller);
            assertEquals("rejected", result.get());
            assertTrue(interrupted.get());
            assertTrue(queue.isEmpty());
        } finally {
            caller.interrupt();
            bridge.close(() -> {});
        }
    }

    @Test
    void interruptionAfterClaimPreservesResult() throws Exception {
        verifyClaimedOutcome(false);
    }

    @Test
    void interruptionAfterClaimPreservesFailure() throws Exception {
        verifyClaimedOutcome(true);
    }

    /** The owner holds the action open until the caller has been interrupted. */
    private static void verifyClaimedOutcome(boolean fail) throws Exception {
        var bridge = new SoundThreadBridge();
        var queue = new LinkedBlockingQueue<Runnable>();
        var ready = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var ownerFailure = new AtomicReference<Throwable>();
        var actionFailure = new IllegalStateException("play failed");
        bridge.attach(queue::add);
        Thread owner = Thread.ofPlatform().daemon().start(() -> {
            try {
                bridge.opened();
                ready.countDown();
                Runnable task = queue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                if (task == null) throw new AssertionError("missing queued task");
                task.run();
                bridge.close(() -> {});
            } catch (Throwable failure) {
                ownerFailure.set(failure);
            }
        });
        var outcome = new AtomicReference<Object>();
        var interrupted = new AtomicBoolean();
        Thread caller = Thread.ofPlatform().daemon().unstarted(() -> {
            try {
                outcome.set(bridge.call(() -> {
                    started.countDown();
                    await(release);
                    if (fail) throw actionFailure;
                    return "handle";
                }, "rejected"));
            } catch (Throwable failure) {
                outcome.set(failure);
            } finally {
                interrupted.set(Thread.currentThread().isInterrupted());
            }
        });
        try {
            await(ready);
            caller.start();
            await(started);
            caller.interrupt();
            // Keep the action blocked across the interrupted wait; a fallback must not escape.
            caller.join(100L);
            assertTrue(caller.isAlive());
            caller.interrupt();
            caller.join(100L);
            assertTrue(caller.isAlive());
            release.countDown();
            join(caller);
            join(owner);
            assertNull(ownerFailure.get());
            if (fail) assertSame(actionFailure, outcome.get());
            else assertEquals("handle", outcome.get());
            assertTrue(interrupted.get());
        } finally {
            release.countDown();
            caller.interrupt();
        }
    }

    @Test
    void staleGenerationDoesNotExecuteQueuedAction() throws Exception {
        var bridge = new SoundThreadBridge();
        var queue = new LinkedBlockingQueue<Runnable>();
        bridge.attach(queue::add);
        bridge.opened();
        var ran = new AtomicBoolean();
        var result = new AtomicReference<String>();
        Thread caller = Thread.ofPlatform().daemon().start(() ->
                result.set(bridge.call(() -> { ran.set(true); return "handle"; }, "rejected")));
        try {
            Runnable queued = queue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertNotNull(queued);
            bridge.close(() -> {});
            bridge.opened();
            queued.run();
            join(caller);
            assertFalse(ran.get());
            assertEquals("rejected", result.get());
        } finally {
            caller.interrupt();
            bridge.close(() -> {});
        }
    }

    @Test
    void closeReleasesCallerEvenIfExecutorDiscardsTask() throws Exception {
        var bridge = new SoundThreadBridge();
        var queue = new LinkedBlockingQueue<Runnable>();
        bridge.attach(queue::add);
        bridge.opened();
        var ran = new AtomicBoolean();
        var result = new AtomicReference<String>();
        Thread caller = Thread.ofPlatform().daemon().start(() ->
                result.set(bridge.call(() -> { ran.set(true); return "handle"; }, "fallback")));
        try {
            Runnable discarded = queue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertNotNull(discarded);
            bridge.close(() -> {});
            join(caller); // No executor progress is required after close.
            assertEquals("fallback", result.get());
            bridge.opened();
            discarded.run(); // A late delivery must not enter the replacement context.
            assertFalse(ran.get());
        } finally {
            caller.interrupt();
            if (bridge.isReady()) bridge.close(() -> {});
        }
    }

    @Test
    void closeCompletesPendingCallsBeforeFailingCleanup() throws Exception {
        var bridge = new SoundThreadBridge();
        var queue = new LinkedBlockingQueue<Runnable>();
        bridge.attach(queue::add);
        bridge.opened();
        var result = new AtomicReference<String>();
        Thread caller = Thread.ofPlatform().daemon().start(() ->
                result.set(bridge.call(() -> "unexpected", "fallback")));
        try {
            assertNotNull(queue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            var failure = new IllegalStateException("cleanup failed");
            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> bridge.close(() -> { throw failure; })));
            join(caller);
            assertEquals("fallback", result.get());
            assertFalse(bridge.isReady());
            assertFalse(bridge.isAudioThread());
        } finally {
            caller.interrupt();
            if (bridge.isReady()) bridge.close(() -> {});
        }
    }

    @Test
    void reentrantCloseDoesNotReplaceClaimedActionResult() throws Exception {
        var bridge = new SoundThreadBridge();
        var queue = new LinkedBlockingQueue<Runnable>();
        bridge.attach(queue::add);
        bridge.opened();
        var result = new AtomicReference<String>();
        Thread caller = Thread.ofPlatform().daemon().start(() ->
                result.set(bridge.call(() -> {
                    bridge.close(() -> {});
                    return "completed";
                }, "fallback")));
        try {
            Runnable queued = queue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertNotNull(queued);
            queued.run();
            join(caller);
            assertEquals("completed", result.get());
        } finally {
            caller.interrupt();
            if (bridge.isReady()) bridge.close(() -> {});
        }
    }

    @Test
    void staleAsyncTaskCannotRunInReplacementContext() throws Exception {
        var bridge = new SoundThreadBridge();
        var firstQueue = new LinkedBlockingQueue<Runnable>();
        var nextQueue = new LinkedBlockingQueue<Runnable>();
        var skipped = new AtomicInteger();
        var ran = new AtomicInteger();
        bridge.attach(firstQueue::add);
        bridge.opened();
        Thread caller = Thread.ofPlatform().daemon().start(() ->
                bridge.execute(ran::incrementAndGet, e -> { throw e; }, skipped::incrementAndGet));
        try {
            join(caller);
            Runnable queued = firstQueue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertNotNull(queued);
            bridge.close(() -> {});
            bridge.attach(nextQueue::add);
            bridge.opened();
            queued.run();
            assertEquals(1, skipped.get());
            assertEquals(0, ran.get());
            assertTrue(nextQueue.isEmpty());
            bridge.execute(ran::incrementAndGet, e -> { throw e; }, skipped::incrementAndGet);
            assertEquals(1, ran.get());
            assertEquals(1, skipped.get());
        } finally {
            if (bridge.isReady()) bridge.close(() -> {});
        }
    }

    @Test
    void unavailableAndWrongThreadAsyncTasksNotifySkip() throws Exception {
        var bridge = new SoundThreadBridge();
        var skipped = new AtomicInteger();
        var ran = new AtomicInteger();
        Runnable action = ran::incrementAndGet;
        bridge.execute(action, e -> { throw e; }, skipped::incrementAndGet);
        assertEquals(1, skipped.get());
        bridge.attach(Runnable::run);
        bridge.opened();
        try {
            Thread caller = Thread.ofPlatform().daemon().start(() ->
                    bridge.execute(action, e -> { throw e; }, skipped::incrementAndGet));
            join(caller);
            assertEquals(2, skipped.get());
            assertEquals(0, ran.get());
        } finally {
            bridge.close(() -> {});
        }
    }

    @Test
    void closingRetainsOwnerButRejectsAdmissionAndReentrantTransitions() {
        var bridge = new SoundThreadBridge();
        bridge.attach(Runnable::run);
        bridge.opened();
        var skipped = new AtomicInteger();
        assertThrows(IllegalStateException.class, bridge::opened);
        bridge.close(() -> {
            assertTrue(bridge.isAudioThread());
            assertFalse(bridge.isReady());
            assertThrows(IllegalStateException.class, bridge::opened);
            assertThrows(IllegalStateException.class, () -> bridge.attach(Runnable::run));
            assertThrows(IllegalStateException.class, () -> bridge.close(() -> {}));
            assertEquals("fallback", bridge.call(() -> "unexpected", "fallback"));
            bridge.execute(() -> { throw new AssertionError("ran while closing"); },
                    e -> { throw e; }, skipped::incrementAndGet);
        });
        assertEquals(1, skipped.get());
        assertFalse(bridge.isAudioThread());
        assertFalse(bridge.isReady());
        bridge.opened();
        assertTrue(bridge.isReady());
        bridge.close(() -> {});
    }

    @Test
    void cleanupFailureReleasesOwnershipAndAllowsReopening() {
        var bridge = new SoundThreadBridge();
        bridge.attach(Runnable::run);
        bridge.opened();
        var failure = new IllegalStateException("cleanup failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> bridge.close(() -> { throw failure; })));
        assertFalse(bridge.isReady());
        assertFalse(bridge.isAudioThread());
        bridge.attach(Runnable::run);
        bridge.opened();
        assertEquals("ok", bridge.call(() -> "ok", "fallback"));
        bridge.close(() -> {});
    }

    @Test
    void asyncActionFailureAndSubmissionFailureRemainDistinctFromSkip() throws Exception {
        var bridge = new SoundThreadBridge();
        var skipped = new AtomicInteger();
        var failure = new IllegalStateException("action failed");
        var reported = new AtomicReference<RuntimeException>();
        bridge.attach(task -> { throw new java.util.concurrent.RejectedExecutionException("closed executor"); });
        bridge.opened();
        try {
            bridge.execute(() -> { throw failure; }, reported::set, skipped::incrementAndGet);
            assertSame(failure, reported.get());
            var submission = new AtomicReference<Throwable>();
            Thread caller = Thread.ofPlatform().daemon().start(() -> {
                try {
                    bridge.execute(() -> {}, reported::set, skipped::incrementAndGet);
                } catch (Throwable error) {
                    submission.set(error);
                }
            });
            join(caller);
            assertTrue(submission.get() instanceof java.util.concurrent.RejectedExecutionException);
            assertEquals(0, skipped.get());
            assertSame(failure, reported.get());
        } finally {
            bridge.close(() -> {});
        }
    }

    @Test
    void controlThreadOpensExecutesAndClosesOnExecutorThread() throws Exception {
        var bridge = new SoundThreadBridge();
        var owner = new AtomicReference<Thread>();
        var started = new CountDownLatch(1);
        var executor = java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "test-audio-owner");
            thread.setDaemon(true);
            owner.set(thread);
            return thread;
        });
        try {
            executor.submit(started::countDown);
            await(started);
            bridge.attach(executor, owner::get);
            bridge.opened();
            assertTrue(bridge.isReady());
            assertFalse(bridge.isAudioThread());
            assertNotSame(Thread.currentThread(), owner.get());

            var actionThread = new AtomicReference<Thread>();
            assertEquals("ok", bridge.call(() -> {
                actionThread.set(Thread.currentThread());
                return "ok";
            }, "fallback"));
            assertSame(owner.get(), actionThread.get());

            var cleanupThread = new AtomicReference<Thread>();
            var audioDuringCleanup = new AtomicBoolean();
            bridge.close(() -> {
                cleanupThread.set(Thread.currentThread());
                audioDuringCleanup.set(bridge.isAudioThread());
            });
            assertSame(owner.get(), cleanupThread.get());
            assertTrue(audioDuringCleanup.get());
            assertFalse(bridge.isReady());
            assertFalse(bridge.isAudioThread());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void suspendInvalidatesPendingWorkAndResumePublishesReplacementGeneration() throws Exception {
        var bridge = new SoundThreadBridge();
        try (var executor = new ManualExecutor()) {
            bridge.attach(executor, executor::owner);
            bridge.opened();
            Thread firstOwner = executor.owner();
            assertNotSame(Thread.currentThread(), firstOwner);

            var gateEntered = new CountDownLatch(1);
            var releaseGate = new CountDownLatch(1);
            executor.execute(() -> {
                gateEntered.countDown();
                await(releaseGate);
            });
            await(gateEntered);

            var actionRuns = new AtomicInteger();
            var skips = new AtomicInteger();
            var asyncSubmitter = Thread.ofPlatform().daemon().unstarted(() ->
                    bridge.execute(actionRuns::incrementAndGet, failure -> { throw failure; },
                            skips::incrementAndGet));
            asyncSubmitter.start();
            join(asyncSubmitter);
            awaitQueued(executor, 1);
            Runnable staleAsync = executor.removeFirstQueued();
            assertNotNull(staleAsync);

            var callOutcome = new AtomicReference<Object>();
            var caller = Thread.ofPlatform().daemon().unstarted(() ->
                    callOutcome.set(bridge.call(() -> {
                        actionRuns.incrementAndGet();
                        return "executed";
                    }, "fallback")));
            caller.start();
            awaitQueued(executor, 1);

            var cleanupThread = new AtomicReference<Thread>();
            var readyDuringCleanup = new AtomicBoolean(true);
            var audioDuringCleanup = new AtomicBoolean();
            var suspendFailure = new AtomicReference<Throwable>();
            var suspender = Thread.ofPlatform().daemon().unstarted(() -> {
                try {
                    bridge.suspend(() -> {
                        cleanupThread.set(Thread.currentThread());
                        readyDuringCleanup.set(bridge.isReady());
                        audioDuringCleanup.set(bridge.isAudioThread());
                    });
                } catch (Throwable failure) {
                    suspendFailure.set(failure);
                }
            });
            suspender.start();
            awaitQueued(executor, 2);
            assertFalse(bridge.isReady());
            assertTrue(bridge.isLibraryOpen());
            assertEquals("fallback", bridge.call(() -> "unexpected", "fallback"));

            releaseGate.countDown();
            join(suspender);
            join(caller);
            assertNull(suspendFailure.get());
            assertEquals("fallback", callOutcome.get());
            assertEquals(0, actionRuns.get());
            assertEquals(1, skips.get());
            assertSame(firstOwner, cleanupThread.get());
            assertFalse(readyDuringCleanup.get());
            assertTrue(audioDuringCleanup.get());
            assertFalse(bridge.isAudioThread());

            executor.restart();
            Thread secondOwner = executor.owner();
            assertNotSame(firstOwner, secondOwner);
            bridge.resume();
            assertTrue(bridge.isReady());
            assertTrue(bridge.isLibraryOpen());

            var completed = new CountDownLatch(1);
            executor.execute(staleAsync);
            executor.execute(completed::countDown);
            await(completed);
            assertEquals(0, actionRuns.get());
            assertEquals(1, skips.get());

            var actionThread = new AtomicReference<Thread>();
            assertEquals("ok", bridge.call(() -> {
                actionThread.set(Thread.currentThread());
                return "ok";
            }, "fallback"));
            assertSame(secondOwner, actionThread.get());

            var closedCleanupThread = new AtomicReference<Thread>();
            bridge.close(() -> closedCleanupThread.set(Thread.currentThread()));
            assertSame(secondOwner, closedCleanupThread.get());
            assertFalse(bridge.isLibraryOpen());
        }
    }

    @Test
    void closeAfterSuspendWinsOverResumeAndReopeningUsesTheNextWorker() throws Exception {
        var bridge = new SoundThreadBridge();
        try (var executor = new ManualExecutor()) {
            bridge.attach(executor, executor::owner);
            bridge.opened();
            Thread firstOwner = executor.owner();

            var cleanupThread = new AtomicReference<Thread>();
            bridge.suspend(() -> cleanupThread.set(Thread.currentThread()));
            assertSame(firstOwner, cleanupThread.get());
            assertFalse(bridge.isReady());
            assertTrue(bridge.isLibraryOpen());

            var closedThread = new AtomicReference<Thread>();
            bridge.close(() -> closedThread.set(Thread.currentThread()));
            assertSame(firstOwner, closedThread.get());
            assertFalse(bridge.isLibraryOpen());
            bridge.resume();
            assertFalse(bridge.isReady());

            executor.restart();
            Thread secondOwner = executor.owner();
            bridge.opened();
            assertTrue(bridge.isReady());
            assertEquals(secondOwner, bridge.call(Thread::currentThread, null));
            bridge.close(() -> { });
        }
    }

    @Test
    void closeWhileSuspendedAfterExecutorRestartRunsCleanupOnNewWorker() throws Exception {
        var bridge = new SoundThreadBridge();
        try (var executor = new ManualExecutor()) {
            bridge.attach(executor, executor::owner);
            bridge.opened();
            Thread firstOwner = executor.owner();
            bridge.suspend(() -> { });

            executor.restart();
            Thread secondOwner = executor.owner();
            assertNotSame(firstOwner, secondOwner);
            assertFalse(bridge.isReady());
            assertTrue(bridge.isLibraryOpen());

            var cleanupThread = new AtomicReference<Thread>();
            var audioDuringCleanup = new AtomicBoolean();
            bridge.close(() -> {
                cleanupThread.set(Thread.currentThread());
                audioDuringCleanup.set(bridge.isAudioThread());
            });
            assertSame(secondOwner, cleanupThread.get());
            assertTrue(audioDuringCleanup.get());
            assertFalse(bridge.isLibraryOpen());
            bridge.resume();
            assertFalse(bridge.isReady());
        }
    }

    @Test
    void suspendCleanupFailureKeepsLibrarySuspendedUntilResume() throws Exception {
        var bridge = new SoundThreadBridge();
        try (var executor = new ManualExecutor()) {
            bridge.attach(executor, executor::owner);
            bridge.opened();
            var failure = new IllegalStateException("cleanup failed");
            assertSame(failure, assertThrows(IllegalStateException.class, () -> bridge.suspend(() -> {
                throw failure;
            })));
            assertFalse(bridge.isReady());
            assertTrue(bridge.isLibraryOpen());
            assertEquals("fallback", bridge.call(() -> "unexpected", "fallback"));
            executor.restart();
            bridge.resume();
            assertTrue(bridge.isReady());
            assertEquals("ok", bridge.call(() -> "ok", "fallback"));
            bridge.close(() -> { });
        }
    }

    /** Single worker whose queue can be held, inspected and carried into a restarted worker. */
    private static final class ManualExecutor implements java.util.concurrent.Executor, AutoCloseable {
        private final LinkedBlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
        private final AtomicReference<Thread> owner = new AtomicReference<>();
        private Thread worker;
        private volatile boolean workerRunning;

        ManualExecutor() {
            restart();
        }

        @Override
        public void execute(Runnable command) {
            queue.add(command);
        }

        Thread owner() {
            return owner.get();
        }

        int queued() {
            return queue.size();
        }

        Runnable removeFirstQueued() throws InterruptedException {
            return queue.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }

        synchronized void restart() {
            stopWorker();
            workerRunning = true;
            Thread thread = new Thread(() -> {
                while (workerRunning) {
                    try {
                        queue.take().run();
                    } catch (InterruptedException e) {
                        if (!workerRunning) return;
                    }
                }
            }, "test-audio-worker");
            thread.setDaemon(true);
            worker = thread;
            owner.set(thread);
            thread.start();
        }

        private synchronized void stopWorker() {
            if (worker == null) return;
            workerRunning = false;
            worker.interrupt();
            try {
                worker.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
            if (worker.isAlive()) throw new AssertionError("audio worker did not stop");
            worker = null;
        }

        @Override
        public synchronized void close() {
            stopWorker();
        }
    }

    private static void awaitQueued(ManualExecutor executor, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        while (executor.queued() < expected && System.nanoTime() < deadline) Thread.sleep(2L);
        assertTrue(executor.queued() >= expected, "queued task did not arrive");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) throw new AssertionError("latch timed out");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static void join(Thread thread) throws InterruptedException {
        thread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
        assertFalse(thread.isAlive(), "thread did not complete");
    }
}
