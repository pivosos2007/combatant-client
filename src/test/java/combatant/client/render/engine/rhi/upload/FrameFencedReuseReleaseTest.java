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

final class FrameFencedReuseReleaseTest {
    @Test
    void failedFinalReleaseRetainsEmptyBatchWithoutRepollingOrDuplicatingTransfers() {
        var reuse = new FrameFencedReuse<Integer>();
        var available = new ArrayList<Integer>();
        var first = new TestFence(true);
        var second = new TestFence(false);
        seal(reuse, first, 1);
        seal(reuse, second, 2);

        assertSame(first.failure, assertThrows(IllegalStateException.class,
                () -> reuse.reclaim(available::add)));
        assertEquals(List.of(1), available);
        assertEquals(1, reuse.size());
        assertEquals(1, first.polls);
        assertEquals(0, second.polls);

        reuse.reclaim(available::add);
        assertEquals(List.of(1, 2), available);
        assertEquals(0, reuse.size());
        assertEquals(1, first.polls);
        assertEquals(2, first.closes);
        assertEquals(1, second.closes);
    }

    @Test
    void failedDiscardCanResumeWithPendingAllocationsWithoutPolling() {
        var reuse = new FrameFencedReuse<Integer>();
        var retired = new ArrayList<Integer>();
        var gpu = new TestFence(true);
        seal(reuse, gpu, 1);
        reuse.defer(2);

        assertSame(gpu.failure, assertThrows(IllegalStateException.class,
                () -> reuse.discard(retired::add)));
        assertEquals(List.of(1), retired);
        assertTrue(reuse.hasPending());
        assertEquals(1, reuse.size());

        reuse.discard(retired::add);
        assertEquals(List.of(1, 2), retired);
        assertFalse(reuse.hasPending());
        assertEquals(0, reuse.size());
        assertEquals(0, gpu.polls);
        assertEquals(2, gpu.closes);
    }

    @Test
    void zeroAllocationCountStillPermitsFenceCleanup() {
        var reuse = new FrameFencedReuse<Integer>();
        var gpu = new TestFence(true);
        seal(reuse, gpu, 1);
        assertThrows(IllegalStateException.class, () -> reuse.reclaim(value -> {}));
        assertEquals(0, reuse.size());
        assertFalse(reuse.hasPending());

        reuse.discard(value -> fail("Already transferred allocation offered again"));
        reuse.reclaim(value -> fail("Already transferred allocation offered again"));
        assertEquals(2, gpu.closes);
        assertEquals(1, gpu.polls);
    }

    private static void seal(FrameFencedReuse<Integer> reuse, TestFence gpu, int value) {
        var fence = gpu.wrap();
        reuse.defer(value);
        reuse.seal(fence);
        fence.release();
    }

    private static final class TestFence {
        final IllegalStateException failure = new IllegalStateException("injected fence close failure");
        final boolean failFirstClose;
        int polls;
        int closes;

        TestFence(boolean failFirstClose) {
            this.failFirstClose = failFirstClose;
        }

        Blaze3dFrameFence wrap() {
            GpuFence proxy = (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                    new Class<?>[]{GpuFence.class}, (ignored, method, args) -> switch (method.getName()) {
                        case "awaitCompletion" -> {
                            assertEquals(0L, ((Number) args[0]).longValue());
                            polls++;
                            yield true;
                        }
                        case "close" -> {
                            if (++closes == 1 && failFirstClose) throw failure;
                            yield null;
                        }
                        default -> throw new AssertionError(method);
                    });
            return new Blaze3dFrameFence(proxy);
        }
    }
}
