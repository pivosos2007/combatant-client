/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.GpuFence;
import combatant.client.render.engine.rhi.msaa.MsaaTarget;
import combatant.client.render.engine.rhi.msaa.MsaaTargetFactory;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.render.engine.rhi.upload.ReadOnlyTableFenceFixture;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class MsaaFramebufferPoolTest {
    private final ResourceLeakTracker leaks = new ResourceLeakTracker();
    private final FrameResourceRetirementQueue queue = new FrameResourceRetirementQueue();
    private final Factory factory = new Factory();
    private final MsaaFramebufferPool<FakeTarget> pool = new MsaaFramebufferPool<>(leaks, queue, factory);

    @Test
    void rejectedDescriptorsDoNotAllocateOrChangePoolState() {
        assertThrows(IllegalArgumentException.class, () -> pool.acquireFrameTransient(null));
        assertThrows(IllegalArgumentException.class, () -> pool.acquireFrameTransient(
                new TransientTargetDescriptor("pass", 8, 8, true, GpuFormat.RGBA8_UNORM, 4,
                        TransientTargetDescriptor.Lifetime.PASS, "owner")));
        assertThrows(IllegalArgumentException.class, () -> pool.acquireFrameTransient(
                new TransientTargetDescriptor("single", 8, 8, true, GpuFormat.RGBA8_UNORM, 1,
                        TransientTargetDescriptor.Lifetime.FRAME, "owner")));
        assertThrows(IllegalArgumentException.class, () -> pool.acquireFrameTransient(
                new TransientTargetDescriptor("format", 8, 8, true, GpuFormat.RGBA8_UINT, 4,
                        TransientTargetDescriptor.Lifetime.FRAME, "owner")));
        assertTrue(factory.created.isEmpty());
        assertEquals(0, pool.pooledCount());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void incompatibleLiveDescriptorAndFactoryFailureDoNotPublishTargets() {
        var liveDescriptor = descriptor("target", 8, 8, true, 4, "owner");
        FakeTarget live = pool.acquireFrameTransient(liveDescriptor);
        assertThrows(IllegalStateException.class, () -> pool.acquireFrameTransient(
                descriptor("target", 16, 8, true, 4, "owner")));
        assertThrows(IllegalStateException.class, () -> pool.acquireFrameTransient(
                descriptor("target", 8, 8, false, 4, "owner")));
        assertSame(live, pool.acquireFrameTransient(liveDescriptor));
        assertEquals(1, factory.created.size());

        var failing = new Factory();
        failing.failNext = true;
        var failingPool = new MsaaFramebufferPool<FakeTarget>(leaks, queue, failing);
        assertThrows(IllegalStateException.class, () -> failingPool.acquireFrameTransient(
                descriptor("broken", 8, 8, true, 4, "owner")));
        assertEquals(0, failingPool.pooledCount());
        assertEquals(1, leaks.liveCount());
        failingPool.close();
        queue.drainAll();
    }

    @Test
    void frameFenceGatesReuseAcrossExtentAndOwnerChanges() {
        var firstDescriptor = descriptor("first", 8, 8, true, 4, "owner-a");
        FakeTarget first = pool.acquireFrameTransient(firstDescriptor);
        assertSame(first, pool.acquireFrameTransient(firstDescriptor));
        var gpu = new TestFence();
        var fence = gpu.wrap();
        pool.sealFrameTargets(fence);
        fence.release();
        pool.reclaimFrameTransients();
        assertEquals(1, pool.pooledCount());
        assertEquals(2048, pool.idleBytes());
        assertEquals(1, pool.memorySnapshot().reusable().targets());

        pool.beginFrame();
        FakeTarget reused = pool.acquireFrameTransient(descriptor("second", 8, 8, true, 4, "owner-b"));
        assertSame(first, reused);
        assertEquals(1, pool.reuses());
        assertEquals(0, pool.acquireFrameTransient(descriptor("second", 8, 8, true, 4, "owner-b")).destroyCount());
        assertEquals(1, factory.created.size());

        FakeTarget resized = pool.acquireFrameTransient(descriptor("resized", 16, 8, true, 4, "owner-b"));
        assertNotSame(first, resized);
        assertEquals(2, factory.created.size());
        assertSame(resized, pool.acquireFrameTransient(descriptor("resized", 16, 8, true, 4, "owner-b")));
        pool.close();
        queue.drainAll();
        assertEquals(2, first.destroys + resized.destroys);
    }

    @Test
    void invalidationAndCloseRetireLiveSealedAndIdleWithoutDoubleRelease() {
        FakeTarget live = pool.acquireFrameTransient(descriptor("live", 8, 8, true, 4, "owner"));
        var gpu = new TestFence();
        var fence = gpu.wrap();
        pool.sealFrameTargets(fence);
        fence.release();
        pool.reclaimFrameTransients();
        FakeTarget idle = pool.acquireFrameTransient(descriptor("idle", 16, 8, true, 4, "owner"));
        assertEquals(4096, pool.memorySnapshot().active().bytes());
        pool.invalidate();
        pool.invalidate();
        pool.close();
        assertEquals(0, pool.pooledCount());
        assertEquals(0, live.destroys + idle.destroys);
        assertEquals(2, queue.queued());
        queue.drainAll();
        assertEquals(1, live.destroys);
        assertEquals(1, idle.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void accountingUsesActualSampleCountFromAllocatedTarget() {
        var actualFactory = new Factory();
        actualFactory.actualSamples = 4;
        var actualPool = new MsaaFramebufferPool<FakeTarget>(leaks, queue, actualFactory);
        FakeTarget target = actualPool.acquireFrameTransient(descriptor("actual", 8, 8, true, 8, "owner"));
        assertEquals(4, target.getSamples());
        assertEquals(2048, actualPool.memorySnapshot().active().bytes());
        actualPool.close();
        queue.drainAll();
    }

    @Test
    void destroyFailureStillClearsAccountingAndLeakTrackingOnce() {
        FakeTarget target = pool.acquireFrameTransient(descriptor("failing", 8, 8, true, 4, "owner"));
        target.failDestroy = new IllegalStateException("injected destroy failure");
        pool.close();
        assertThrows(IllegalStateException.class, queue::drainAll);
        assertEquals(1, target.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    private static TransientTargetDescriptor descriptor(String name, int width, int height,
                                                        boolean depth, int samples, String owner) {
        return new TransientTargetDescriptor(name, width, height, depth, GpuFormat.RGBA8_UNORM,
                samples, TransientTargetDescriptor.Lifetime.FRAME, owner);
    }

    private static final class Factory implements MsaaTargetFactory<FakeTarget> {
        final ArrayList<FakeTarget> created = new ArrayList<>();
        boolean failNext;
        int actualSamples = -1;

        @Override
        public FakeTarget create(String name, int width, int height, boolean depth, int samples, GpuFormat format) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("injected creation failure");
            }
            var target = new FakeTarget(actualSamples > 0 ? actualSamples : samples);
            created.add(target);
            return target;
        }
    }

    private static final class FakeTarget implements MsaaTarget {
        final int samples;
        int destroys;
        RuntimeException failDestroy;

        FakeTarget(int samples) { this.samples = samples; }

        @Override public int getSamples() { return samples; }

        @Override
        public void destroyBuffers() {
            destroys++;
            if (failDestroy != null) throw failDestroy;
        }

        int destroyCount() { return destroys; }
    }

    private static final class TestFence {
        boolean completed = true;
        int closes;

        Blaze3dFrameFence wrap() {
            GpuFence proxy = (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                    new Class<?>[]{GpuFence.class}, (ignored, method, args) -> switch (method.getName()) {
                        case "awaitCompletion" -> completed;
                        case "close" -> {
                            closes++;
                            yield null;
                        }
                        default -> throw new AssertionError(method);
                    });
            return ReadOnlyTableFenceFixture.wrap(proxy);
        }
    }
}
