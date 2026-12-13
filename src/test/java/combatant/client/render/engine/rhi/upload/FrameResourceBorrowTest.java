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
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class FrameResourceBorrowTest {
    @Test
    void independentPinsShareCleanupBudgetButNotSuccessiveFrameLifetimes() {
        var queue = new FrameResourceRetirementQueue();
        var closed = new AtomicInteger();
        for (int i = 0; i < 64; i++) queue.retainFrameBorrow(closed::incrementAndGet);
        var first = new TestFence();
        var fence = first.wrap();
        assertEquals(1, queue.backlog());
        queue.seal(fence);
        fence.release();
        queue.retainFrameBorrow(closed::incrementAndGet);
        var second = new TestFence();
        var next = second.wrap();
        queue.seal(next);
        next.release();
        assertEquals(2, queue.backlog());
        queue.drain(16);
        assertEquals(0, closed.get());
        first.completed = true;
        queue.drain(1);
        assertEquals(64, closed.get());
        assertEquals(1, first.closes);
        assertEquals(1, queue.backlog());
        queue.drain(16);
        assertEquals(64, closed.get());
        second.completed = true;
        queue.drain(1);
        assertEquals(65, closed.get());
        assertEquals(1, second.closes);
        assertEquals(0, queue.backlog());
    }

    @Test
    void oneFailingReleaseDoesNotStrandOtherPins() {
        var queue = new FrameResourceRetirementQueue();
        var closed = new AtomicInteger();
        queue.retainFrameBorrow(() -> { throw new IllegalStateException("release failed"); });
        queue.retainFrameBorrow(closed::incrementAndGet);
        var gpu = new TestFence();
        var fence = gpu.wrap();
        queue.seal(fence);
        fence.release();
        gpu.completed = true;
        queue.drain(1);
        assertEquals(1, closed.get());
        assertEquals(1, queue.pressureSnapshot().failedCloseAttempts());
        assertEquals(0, queue.backlog());
        assertEquals(1, gpu.closes);
    }

    @Test
    void teardownClearsPendingGroupAndReentrantRetirement() {
        var queue = new FrameResourceRetirementQueue();
        var closed = new AtomicInteger();
        queue.retainFrameBorrow(() -> queue.retire(closed::incrementAndGet));
        queue.retainFrameBorrow(closed::incrementAndGet);
        queue.drainAll();
        assertEquals(2, closed.get());
        assertFalse(queue.hasPendingRetirements());
        queue.retainFrameBorrow(closed::incrementAndGet);
        queue.drainAll();
        assertEquals(3, closed.get());
        assertEquals(0, queue.backlog());
    }

    private static final class TestFence {
        private boolean completed;
        private int closes;

        private Blaze3dFrameFence wrap() {
            GpuFence proxy = (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                    new Class<?>[]{GpuFence.class}, (ignored, method, args) -> switch (method.getName()) {
                        case "awaitCompletion" -> {
                            assertEquals(0L, ((Number) args[0]).longValue());
                            yield completed;
                        }
                        case "close" -> { closes++; yield null; }
                        default -> throw new AssertionError("Unexpected fence method: " + method);
                    });
            return new Blaze3dFrameFence(proxy);
        }
    }
}
