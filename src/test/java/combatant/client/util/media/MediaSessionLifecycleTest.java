/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.media;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class MediaSessionLifecycleTest {
    private static final long TIMEOUT_SECONDS = 5;

    private static final class FakeBackend implements MediaPlayerInfo {
        private final CountDownLatch polled = new CountDownLatch(1);
        private final AtomicInteger polls = new AtomicInteger();
        private final AtomicBoolean closed = new AtomicBoolean();

        @Override
        public List<IMediaSession> getMediaSessions() {
            polls.incrementAndGet();
            polled.countDown();
            return List.of();
        }

        @Override
        public void close() {
            closed.set(true);
        }
    }

    @Test
    void pollingOnlyShutdownClosesOnceOnNativeOwnerBeforeFullShutdown() throws Exception {
        CountDownLatch polled = new CountDownLatch(1);
        AtomicReference<Thread> owner = new AtomicReference<>();
        List<Thread> closed = new CopyOnWriteArrayList<>();
        MediaSessionService service = new MediaSessionService(() -> new MediaPlayerInfo() {
            @Override public List<IMediaSession> getMediaSessions() {
                owner.set(Thread.currentThread());
                polled.countDown();
                return List.of();
            }

            @Override public void close() {
                closed.add(Thread.currentThread());
            }
        });
        service.init();
        assertTrue(polled.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        service.stopPolling();
        assertEquals(List.of(owner.get()), closed);
        service.shutdown();
        assertEquals(1, closed.size());
    }

    @Test
    void shutdownClosesBackendAndReinitCreatesFreshBackend() throws Exception {
        List<FakeBackend> created = new CopyOnWriteArrayList<>();
        MediaSessionService service = new MediaSessionService(() -> {
            FakeBackend backend = new FakeBackend();
            created.add(backend);
            return backend;
        });

        service.init();
        await(created, 1);
        FakeBackend first = created.get(0);
        assertTrue(first.polled.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        service.shutdown();
        assertTrue(first.closed.get(), "shutdown must close the polling backend");
        int firstPolls = first.polls.get();
        Thread.sleep(1200L);
        assertEquals(firstPolls, first.polls.get(), "polling must stop after shutdown");

        service.init();
        await(created, 2);
        FakeBackend second = created.get(1);
        assertTrue(second.polled.await(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                "restart must create a fresh backend instead of reusing the closed one");
        service.shutdown();
        assertTrue(second.closed.get(), "second shutdown must close the replacement backend");
        assertTrue(first.closed.get(), "closing a backend must remain idempotent");
    }

    @Test
    void shutdownWithoutInitDoesNotCreateBackendAndIsRestartable() {
        AtomicInteger factoryCalls = new AtomicInteger();
        AtomicReference<FakeBackend> last = new AtomicReference<>();
        MediaSessionService service = new MediaSessionService(() -> {
            factoryCalls.incrementAndGet();
            FakeBackend backend = new FakeBackend();
            last.set(backend);
            return backend;
        });

        service.shutdown();
        assertEquals(0, factoryCalls.get());
        service.init();
        assertEquals(1, factoryCalls.get());
        assertFalse(last.get().closed.get());
        service.shutdown();
        assertTrue(last.get().closed.get());
    }

    @Test
    void backendPollFailureDoesNotStopPollingAndShutdownStillClosesIt() throws Exception {
        CountDownLatch secondPoll = new CountDownLatch(1);
        AtomicInteger polls = new AtomicInteger();
        AtomicBoolean closed = new AtomicBoolean();
        MediaSessionService service = new MediaSessionService(() -> new MediaPlayerInfo() {
            @Override
            public List<IMediaSession> getMediaSessions() {
                int poll = polls.incrementAndGet();
                if (poll == 1) throw new IllegalStateException("transient native failure");
                secondPoll.countDown();
                return List.of();
            }

            @Override
            public void close() {
                closed.set(true);
            }
        });

        service.init();
        assertTrue(secondPoll.await(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                "a failed native poll must not terminate the polling loop");
        service.shutdown();
        assertTrue(closed.get());
    }

    private static void await(List<FakeBackend> created, int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        while (created.size() < count && System.nanoTime() < deadline) {
            Thread.sleep(5L);
        }
        assertEquals(count, created.size());
    }
}
