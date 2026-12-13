/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.commands.GpuFence;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class FrameFencedReuseTest {
    @Test
    void skippedPresentationCannotPublishUnsealedTargets() {
        var reuse = new FrameFencedReuse<Integer>();
        var available = new ArrayList<Integer>();
        reuse.defer(1);
        reuse.reclaim(available::add);
        reuse.defer(2);
        reuse.reclaim(available::add);
        assertTrue(reuse.hasPending());
        assertEquals(2, reuse.size());
        assertTrue(available.isEmpty());
        var gpu = new TestFence();
        var fence = gpu.wrap();
        reuse.seal(fence);
        reuse.seal(fence);
        fence.release();
        assertFalse(reuse.hasPending());
        reuse.reclaim(available::add);
        assertTrue(available.isEmpty());
        assertEquals(0, gpu.closes);
        gpu.completed = true;
        reuse.reclaim(available::add);
        assertEquals(List.of(1, 2), available);
        assertEquals(0, reuse.size());
        assertEquals(1, gpu.closes);
    }

    @Test
    void oldestIncompleteFrameBlocksReuseAndReferencesAreShared() {
        var firstPool = new FrameFencedReuse<Integer>();
        var secondPool = new FrameFencedReuse<Integer>();
        var available = new ArrayList<Integer>();
        var first = new TestFence();
        var second = new TestFence();
        var f1 = first.wrap();
        firstPool.defer(1);
        secondPool.defer(2);
        firstPool.seal(f1);
        secondPool.seal(f1);
        f1.release();
        var f2 = second.wrap();
        firstPool.defer(3);
        firstPool.seal(f2);
        f2.release();
        second.completed = true;
        firstPool.reclaim(available::add);
        assertTrue(available.isEmpty());
        assertEquals(0, second.polls);
        first.completed = true;
        firstPool.reclaim(available::add);
        assertEquals(List.of(1, 3), available);
        assertEquals(0, first.closes);
        assertEquals(1, second.closes);
        secondPool.reclaim(available::add);
        assertEquals(List.of(1, 3, 2), available);
        assertEquals(1, first.closes);
    }

    @Test
    void invalidationTransfersAllOwnershipWithoutPublishingOrPolling() {
        var reuse = new FrameFencedReuse<Integer>();
        var retired = new ArrayList<Integer>();
        var gpu = new TestFence();
        var fence = gpu.wrap();
        reuse.defer(1);
        reuse.seal(fence);
        fence.release();
        reuse.defer(2);
        reuse.discard(retired::add);
        assertEquals(List.of(1, 2), retired);
        assertEquals(0, gpu.polls);
        assertEquals(1, gpu.closes);
        assertEquals(0, reuse.size());
        assertFalse(reuse.hasPending());
        reuse.reclaim(value -> fail("Invalidated target was reused"));
    }

    @Test
    void failedTransferRetainsUnacceptedAllocationAndFence() {
        var reuse = new FrameFencedReuse<Integer>();
        var gpu = new TestFence();
        var fence = gpu.wrap();
        reuse.defer(1);
        reuse.defer(2);
        reuse.seal(fence);
        fence.release();
        gpu.completed = true;
        var accepted = new ArrayList<Integer>();
        assertThrows(IllegalStateException.class, () -> reuse.reclaim(value -> {
            if (value == 2) throw new IllegalStateException("test");
            accepted.add(value);
        }));
        assertEquals(List.of(1), accepted);
        assertEquals(1, reuse.size());
        assertEquals(0, gpu.closes);
        reuse.reclaim(accepted::add);
        assertEquals(List.of(1, 2), accepted);
        assertEquals(1, gpu.closes);
    }

    private static final class TestFence {
        boolean completed;
        int polls;
        int closes;

        Blaze3dFrameFence wrap() {
            GpuFence proxy = (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                    new Class<?>[]{GpuFence.class}, (ignored, method, args) -> switch (method.getName()) {
                        case "awaitCompletion" -> {
                            assertEquals(0L, ((Number) args[0]).longValue());
                            polls++;
                            yield completed;
                        }
                        case "close" -> { closes++; yield null; }
                        default -> throw new AssertionError(method);
                    });
            return new Blaze3dFrameFence(proxy);
        }
    }
}
