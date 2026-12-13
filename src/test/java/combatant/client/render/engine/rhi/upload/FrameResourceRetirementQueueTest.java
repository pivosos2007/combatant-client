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

final class FrameResourceRetirementQueueTest {
    @Test
    void pendingAndUnsignaledResourcesCannotBeReclaimed() {
        var queue = new FrameResourceRetirementQueue();
        var closed = new ArrayList<Integer>();
        var gpu = new TestFence();
        queue.retire(() -> closed.add(1));
        queue.drain(16);
        assertTrue(queue.hasPendingRetirements());
        assertTrue(closed.isEmpty());
        var fence = gpu.wrap();
        queue.seal(fence);
        fence.release();
        assertFalse(queue.hasPendingRetirements());
        queue.drain(0);
        assertEquals(0, gpu.polls);
        queue.drain(16);
        assertEquals(1, gpu.polls);
        assertEquals(1, queue.backlog());
        assertTrue(closed.isEmpty());
        assertEquals(0, gpu.closes);
        gpu.completed = true;
        queue.drain(16);
        assertEquals(List.of(1), closed);
        assertEquals(0, queue.backlog());
        assertEquals(1, gpu.closes);
        assertEquals(1, queue.queued());
        assertEquals(1, queue.closed());
    }

    @Test
    void oneFenceReferencePerFrameAndBudgetAcrossFrames() {
        var queue = new FrameResourceRetirementQueue();
        var closed = new ArrayList<Integer>();
        var first = new TestFence();
        var second = new TestFence();
        queue.retire(() -> closed.add(1));
        queue.retire(() -> closed.add(2));
        var firstFence = first.wrap();
        queue.seal(firstFence);
        queue.seal(firstFence); // empty pending list must not retain again
        firstFence.release();
        queue.retire(() -> closed.add(3));
        var secondFence = second.wrap();
        queue.seal(secondFence);
        secondFence.release();
        second.completed = true;
        queue.drain(3);
        assertTrue(closed.isEmpty());
        assertEquals(0, second.polls);
        first.completed = true;
        queue.drain(1);
        assertEquals(List.of(1), closed);
        assertEquals(0, first.closes);
        assertEquals(2, queue.backlog());
        queue.drain(2);
        assertEquals(List.of(1, 2, 3), closed);
        assertEquals(1, first.closes);
        assertEquals(1, second.closes);
        assertEquals(0, queue.backlog());
    }

    @Test
    void retirementDuringCleanupRequiresANewSeal() {
        var queue = new FrameResourceRetirementQueue();
        var closed = new ArrayList<Integer>();
        var first = new TestFence();
        queue.retire(() -> {
            closed.add(1);
            queue.retire(() -> closed.add(2));
            throw new IllegalStateException("test close failure");
        });
        var fence = first.wrap();
        queue.seal(fence);
        fence.release();
        first.completed = true;
        queue.drain(16);
        assertEquals(List.of(1), closed);
        assertTrue(queue.hasPendingRetirements());
        assertEquals(1, queue.backlog());
        assertEquals(1, first.closes);
        var second = new TestFence();
        var secondFence = second.wrap();
        queue.seal(secondFence);
        secondFence.release();
        second.completed = true;
        queue.drain(16);
        assertEquals(List.of(1, 2), closed);
        assertEquals(0, queue.backlog());
        assertEquals(1, second.closes);
    }

    @Test
    void teardownReleasesAllOwnedReferencesWithoutPolling() {
        var queue = new FrameResourceRetirementQueue();
        var closed = new ArrayList<Integer>();
        var gpu = new TestFence();
        queue.retire(() -> closed.add(1));
        var fence = gpu.wrap();
        queue.seal(fence);
        fence.release();
        queue.retire(() -> closed.add(2));
        queue.drainAll();
        assertEquals(List.of(1, 2), closed);
        assertEquals(0, gpu.polls);
        assertEquals(1, gpu.closes);
        assertEquals(0, queue.backlog());
        assertFalse(queue.hasPendingRetirements());
        queue.drainAll();
        assertEquals(1, gpu.closes);
    }

    @Test
    void pressureDistinguishesUnsealedFenceBlockedAndBudgetLimitedWork() {
        var queue = new FrameResourceRetirementQueue();
        var gpu = new TestFence();
        queue.retire(() -> {});
        queue.retire(() -> {});
        var initial = queue.pressureSnapshot();
        assertEquals(2, initial.pendingResources());
        assertEquals(0, initial.sealedResources());
        assertEquals(2, initial.peakBacklog());
        var fence = gpu.wrap();
        queue.seal(fence);
        fence.release();
        queue.retire(() -> {});
        var mixed = queue.pressureSnapshot();
        assertEquals(1, mixed.pendingResources());
        assertEquals(2, mixed.sealedResources());
        assertEquals(1, mixed.sealedBatches());
        assertEquals(3, mixed.backlog());
        assertEquals(3, mixed.peakBacklog());
        assertEquals(0, gpu.polls);
        queue.drain(0);
        assertEquals(0, queue.pressureSnapshot().budgetExhaustedDrains());
        queue.drain(1);
        assertEquals(1, queue.pressureSnapshot().fenceBlockedDrains());
        assertEquals(0, queue.pressureSnapshot().budgetExhaustedDrains());
        assertEquals(1, gpu.polls);
        gpu.completed = true;
        queue.drain(1);
        assertEquals(1, queue.pressureSnapshot().budgetExhaustedDrains());
        assertEquals(1, queue.pressureSnapshot().sealedResources());
        queue.drain(1);
        var pendingOnly = queue.pressureSnapshot();
        assertEquals(0, pendingOnly.sealedResources());
        assertEquals(0, pendingOnly.sealedBatches());
        assertEquals(1, pendingOnly.pendingResources());
        assertEquals(1, pendingOnly.budgetExhaustedDrains());
        assertEquals(3, pendingOnly.peakBacklog());
        queue.drainAll();
        assertEquals(0, queue.pressureSnapshot().backlog());
        assertEquals(3, queue.pressureSnapshot().peakBacklog());
    }

    @Test
    void failedCloseAttemptsRemainVisibleAfterDrain() {
        var queue = new FrameResourceRetirementQueue();
        var gpu = new TestFence();
        queue.retire(() -> { throw new Exception("close failed"); });
        queue.retire(() -> { throw new AssertionError("fatal close failure"); });
        queue.retire(() -> {});
        var fence = gpu.wrap();
        queue.seal(fence);
        fence.release();
        gpu.completed = true;
        assertThrows(AssertionError.class, () -> queue.drain(16));
        var pressure = queue.pressureSnapshot();
        assertEquals(2, pressure.failedCloseAttempts());
        assertEquals(1, pressure.sealedResources());
        assertEquals(2, queue.closed());
        queue.drain(16);
        assertEquals(0, queue.pressureSnapshot().backlog());
        assertEquals(2, queue.pressureSnapshot().failedCloseAttempts());
        assertEquals(1, gpu.closes);
    }

    private static final class TestFence {
        private boolean completed;
        private int polls;
        private int closes;

        private Blaze3dFrameFence wrap() {
            GpuFence proxy = (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                    new Class<?>[]{GpuFence.class}, (ignored, method, args) -> switch (method.getName()) {
                        case "awaitCompletion" -> {
                            assertEquals(0L, ((Number) args[0]).longValue());
                            polls++;
                            yield completed;
                        }
                        case "close" -> {
                            closes++;
                            yield null;
                        }
                        default -> throw new AssertionError("Unexpected fence method: " + method);
                    });
            return new Blaze3dFrameFence(proxy);
        }
    }
}
