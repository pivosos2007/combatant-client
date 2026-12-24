/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.commands.GpuFence;
import combatant.client.render.engine.rhi.resource.FrameResourceRetirementQueue;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class RetirementFailureTest {
    @Test
    void teardownAttemptsLaterResourcesAndPreservesFailures() {
        var queue = new FrameResourceRetirementQueue();
        var calls = new ArrayList<Integer>();
        var checked = new Exception("checked close");
        var error = new AssertionError("fatal close");
        var fenceFailure = new IllegalStateException("fence close");
        var failFence = new java.util.concurrent.atomic.AtomicBoolean(true);
        queue.retire(() -> { calls.add(1); throw checked; });
        queue.retire(() -> { calls.add(2); throw error; });
        queue.retire(() -> calls.add(3));
        seal(queue, () -> {
            if (failFence.getAndSet(false)) throw fenceFailure;
        });
        queue.retire(() -> {
            calls.add(4);
            queue.retire(() -> calls.add(5));
        });
        assertSame(error, assertThrows(AssertionError.class, queue::drainAll));
        assertEquals(List.of(checked, fenceFailure), List.of(error.getSuppressed()));
        assertEquals(List.of(1, 2, 3, 4, 5), calls);
        assertEquals(5, queue.closed());
        assertEquals(3, queue.successfulCloses());
        assertEquals(2, queue.pressureSnapshot().failedCloseAttempts());
        assertEquals(0, queue.backlog());
        assertEquals(1, queue.pressureSnapshot().sealedBatches());
        queue.drainAll();
        assertEquals(List.of(1, 2, 3, 4, 5), calls);
        assertEquals(0, queue.pressureSnapshot().sealedBatches());
    }

    @Test
    void failedFinalFenceReleaseRetainsEmptyBatchForRetryWithoutPolling() {
        var queue = new FrameResourceRetirementQueue();
        var calls = new ArrayList<Integer>();
        var failure = new IllegalStateException("injected fence close failure");
        var closes = new int[]{0};
        var polls = new int[]{0};
        var gpu = proxyFence(true, () -> {
            closes[0]++;
            if (closes[0] == 1) throw failure;
        }, polls);
        queue.retire(() -> calls.add(1));
        var fence = new Blaze3dFrameFence(gpu);
        queue.seal(fence);
        fence.release();
        assertSame(failure, assertThrows(IllegalStateException.class, () -> queue.drain(16)));
        assertEquals(List.of(1), calls);
        assertEquals(1, queue.closed());
        assertEquals(1, queue.successfulCloses());
        assertEquals(1, queue.pressureSnapshot().sealedBatches());
        assertEquals(0, queue.backlog());
        queue.drain(16);
        assertEquals(List.of(1), calls);
        assertEquals(1, polls[0]);
        assertEquals(2, closes[0]);
        assertEquals(0, queue.pressureSnapshot().sealedBatches());
        assertEquals(1, queue.successfulCloses());
    }

    @Test
    void checkedTeardownFailureIsNotReportedAsSuccess() {
        var queue = new FrameResourceRetirementQueue();
        var checked = new Exception("checked close");
        queue.retire(() -> { throw checked; });
        var reported = assertThrows(IllegalStateException.class, queue::drainAll);
        assertSame(checked, reported.getCause());
        assertEquals(1, queue.closed());
        assertEquals(0, queue.successfulCloses());
        assertEquals(0, queue.backlog());
    }

    @Test
    void fenceReleaseDoesNotReplaceFatalResourceFailure() {
        var queue = new FrameResourceRetirementQueue();
        var error = new AssertionError("resource close");
        var fenceFailure = new IllegalStateException("fence close");
        queue.retire(() -> { throw error; });
        seal(queue, () -> { throw fenceFailure; });
        assertSame(error, assertThrows(AssertionError.class, () -> queue.drain(1)));
        assertEquals(List.of(fenceFailure), List.of(error.getSuppressed()));
        assertEquals(0, queue.backlog());
        assertEquals(0, queue.successfulCloses());
    }

    @Test
    void normalDrainContinuesAfterOrdinaryExceptionButCountsOnlySuccessfulCallbacks() {
        var queue = new FrameResourceRetirementQueue();
        var calls = new ArrayList<Integer>();
        queue.retire(() -> { throw new Exception("close"); });
        queue.retire(() -> calls.add(1));
        seal(queue, () -> {});
        queue.drain(2);
        assertEquals(List.of(1), calls);
        assertEquals(2, queue.closed());
        assertEquals(1, queue.successfulCloses());
        assertEquals(0, queue.backlog());
    }

    @Test
    void interruptionStopsNormalDrainAndPreservesRemainingWork() {
        var queue = new FrameResourceRetirementQueue();
        var calls = new ArrayList<Integer>();
        var interrupted = new InterruptedException("cleanup interrupted");
        queue.retire(() -> { throw interrupted; });
        queue.retire(() -> calls.add(1));
        seal(queue, () -> {});
        try {
            var reported = assertThrows(IllegalStateException.class, () -> queue.drain(2));
            assertSame(interrupted, reported.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(1, queue.backlog());
        } finally {
            Thread.interrupted();
        }
        queue.drain(1);
        assertEquals(List.of(1), calls);
        assertEquals(1, queue.successfulCloses());
    }

    private static void seal(FrameResourceRetirementQueue queue, Runnable close) {
        var fence = new Blaze3dFrameFence(proxyFence(true, close, new int[1]));
        queue.seal(fence);
        fence.release();
    }

    private static GpuFence proxyFence(boolean completed, Runnable close, int[] polls) {
        return (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                new Class<?>[]{GpuFence.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "awaitCompletion" -> {
                        polls[0]++;
                        yield completed;
                    }
                    case "close" -> { close.run(); yield null; }
                    default -> throw new AssertionError(method);
                });
    }
}
