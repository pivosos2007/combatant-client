/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.GpuFence;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.render.engine.rhi.upload.ReadOnlyTableFenceFixture;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class FramebufferPoolLifecycleTest {
    @Test
    void persistentResizeRetiresPreviousTargetAndTransfersLedgerAccounting() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        FakeTextureTarget small = (FakeTextureTarget) pool.persistent("main", 16, 16, false, "owner");
        assertEquals(16, small.width);
        assertEquals(16, small.height);
        assertEquals(1, pool.persistentCount());
        assertEquals(1, pool.creates());
        assertEquals(1, leaks.liveCount());
        assertEquals(1, pool.memorySnapshot().active().targets());
        assertEquals(1024, pool.memorySnapshot().active().bytes());

        FakeTextureTarget large = (FakeTextureTarget) pool.persistent("main", 32, 16, false, "owner");
        assertNotSame(small, large);
        assertEquals(32, large.width);
        assertEquals(2, pool.creates());
        assertEquals(1, pool.resizes());
        assertEquals(0, small.destroys);
        var afterResize = pool.memorySnapshot();
        assertEquals(1, afterResize.active().targets());
        assertEquals(2048, afterResize.active().bytes());
        assertEquals(1, afterResize.retired().targets());
        assertEquals(1024, afterResize.retired().bytes());
        assertEquals(3072, afterResize.reservedBytes());
        assertEquals(2, leaks.liveCount());
        assertEquals(1, queue.queued());

        var gpu = new TestFence();
        gpu.completed = true;
        Blaze3dFrameFence fence = gpu.wrap();
        queue.seal(fence);
        fence.release();
        queue.drain(16);
        assertEquals(1, small.destroys);
        assertEquals(1, gpu.closes);
        var afterDrain = pool.memorySnapshot();
        assertEquals(1, afterDrain.reservedTargets());
        assertEquals(2048, afterDrain.reservedBytes());
        assertEquals(0, afterDrain.retired().targets());
        assertEquals(1, leaks.liveCount());

        pool.close();
        queue.drainAll();
        assertEquals(1, large.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void invalidationRetiresLiveSealedAndIdleTargetsWithoutRepublishingThem() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var firstDescriptor = new TransientTargetDescriptor("sealed", 8, 8, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "owner");
        var secondDescriptor = new TransientTargetDescriptor("live", 4, 4, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "owner");
        FakeTextureTarget sealed = (FakeTextureTarget) pool.acquireFrameTransient(firstDescriptor);
        var sealedGpu = new TestFence();
        Blaze3dFrameFence sealedFence = sealedGpu.wrap();
        pool.sealFrameTargets(sealedFence);
        sealedFence.release();

        pool.beginFrame();
        FakeTextureTarget live = (FakeTextureTarget) pool.acquireFrameTransient(secondDescriptor);
        assertNotSame(sealed, live);
        pool.invalidate();
        assertEquals(0, pool.temporaryCount());
        assertEquals(2, pool.memorySnapshot().retired().targets());
        assertEquals(0, pool.memorySnapshot().reusable().targets());
        assertEquals(0, pool.memorySnapshot().active().targets());
        assertEquals(0, sealed.destroys);
        assertEquals(0, live.destroys);
        assertEquals(1, sealedGpu.closes);
        assertEquals(2, queue.queued());

        pool.beginFrame();
        FakeTextureTarget replacement = (FakeTextureTarget) pool.acquireFrameTransient(secondDescriptor);
        assertNotSame(live, replacement);
        assertEquals(3, targets.created.size());

        pool.close();
        queue.drainAll();
        assertEquals(1, sealed.destroys);
        assertEquals(1, live.destroys);
        assertEquals(1, replacement.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void idleCompletedFramesAreRetiredByInvalidation() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var descriptor = new TransientTargetDescriptor("idle", 8, 8, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "owner");
        FakeTextureTarget target = (FakeTextureTarget) pool.acquireFrameTransient(descriptor);
        var gpu = new TestFence();
        gpu.completed = true;
        Blaze3dFrameFence fence = gpu.wrap();
        pool.sealFrameTargets(fence);
        fence.release();
        pool.reclaimFrameTransients();
        assertEquals(1, pool.memorySnapshot().reusable().targets());
        assertEquals(256, pool.idleTransientBytes());
        assertEquals(1, gpu.closes);

        pool.invalidate();
        assertEquals(0, pool.memorySnapshot().reusable().targets());
        assertEquals(1, pool.memorySnapshot().retired().targets());
        assertEquals(0, pool.idleTransientBytes());
        assertEquals(0, pool.transientEvictions());
        assertEquals(0, target.destroys);
        pool.close();
        queue.drainAll();
        assertEquals(1, target.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void closeDetachesOutstandingOrdinaryBorrowWithoutDoubleDestroy() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        FakeTextureTarget target = (FakeTextureTarget) pool.borrowTemporary("ordinary", 8, 8, false, "owner");
        assertEquals(1, pool.borrows());
        assertEquals(1, pool.memorySnapshot().active().targets());
        pool.closeTemporary();
        assertEquals(0, pool.temporaryCount());
        assertEquals(1, pool.memorySnapshot().retired().targets());
        assertEquals(0, target.destroys);
        assertEquals(1, queue.queued());
        pool.releaseTemporary(target, "owner");
        assertEquals(0, pool.releases());
        assertEquals(1, queue.queued());
        queue.drainAll();
        assertEquals(1, target.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void destroyFailureStillClearsAccountingAndLeakTrackingOnce() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        FakeTextureTarget target = (FakeTextureTarget) pool.persistent("failing", 8, 8, false, "owner");
        target.failDestroy = new IllegalStateException("injected destroy failure");
        pool.closePersistent();
        assertThrows(IllegalStateException.class, queue::drainAll);
        assertEquals(1, target.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void frameTransientRejectsIncompatibleFormatsAndNonFrameRequests() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var descriptor = new TransientTargetDescriptor("scene", 8, 8, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "owner");
        FakeTextureTarget live = (FakeTextureTarget) pool.acquireFrameTransient(descriptor);
        assertSame(live, pool.acquireFrameTransient(descriptor));
        assertThrows(IllegalStateException.class, () -> pool.acquireFrameTransient(
                new TransientTargetDescriptor("scene", 8, 8, false, GpuFormat.RGBA16_FLOAT, TransientTargetDescriptor.Lifetime.FRAME, "owner")));
        assertThrows(IllegalArgumentException.class, () -> pool.acquireFrameTransient(
                new TransientTargetDescriptor("pass", 8, 8, true, GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.PASS, "owner")));
        assertEquals(1, targets.created.size());
        pool.invalidate();
        pool.invalidate();
        pool.close();
        assertEquals(0, live.destroys);
        queue.drainAll();
        assertEquals(1, live.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void frameTransientResizeAndReuseStayFenceGated() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var descriptor = TransientTargetDescriptor.frame("scene", 8, 8, false, "owner");
        FakeTextureTarget first = (FakeTextureTarget) pool.acquireFrameTransient(descriptor);
        var gpu = new TestFence();
        gpu.completed = true;
        Blaze3dFrameFence fence = gpu.wrap();
        pool.sealFrameTargets(fence);
        fence.release();
        pool.reclaimFrameTransients();
        assertEquals(1, pool.memorySnapshot().reusable().targets());
        pool.beginFrame();
        FakeTextureTarget reused = (FakeTextureTarget) pool.acquireFrameTransient(descriptor);
        assertSame(first, reused);
        assertEquals(1, pool.creates());
        assertEquals(1, pool.transientReuses());
        var resizedGpu = new TestFence();
        resizedGpu.completed = true;
        Blaze3dFrameFence resizedFence = resizedGpu.wrap();
        pool.sealFrameTargets(resizedFence);
        resizedFence.release();
        pool.reclaimFrameTransients();
        pool.beginFrame();
        var resized = new TransientTargetDescriptor("scene", 16, 8, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "owner");
        FakeTextureTarget replacement = (FakeTextureTarget) pool.acquireFrameTransient(resized);
        assertNotSame(first, replacement);
        assertEquals(2, pool.creates());
        pool.close();
        queue.drainAll();
        assertEquals(1, first.destroys);
        assertEquals(1, replacement.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void frameTransientsSeparateOwnersAndShareCompatibilityBuckets() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var ownerA = new TransientTargetDescriptor("shared", 8, 8, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "ownerA");
        var ownerB = new TransientTargetDescriptor("shared", 8, 8, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "ownerB");
        FakeTextureTarget first = (FakeTextureTarget) pool.acquireFrameTransient(ownerA);
        FakeTextureTarget second = (FakeTextureTarget) pool.acquireFrameTransient(ownerB);
        assertNotSame(first, second);
        assertEquals(2, pool.activeFrameTransientCount());
        assertEquals(2, pool.peakFrameTransients());
        assertSame(first, pool.acquireFrameTransient(new TransientTargetDescriptor("shared", 8, 8, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "ownerA")));
        assertEquals(2, pool.transientAcquires());
        assertThrows(IllegalStateException.class, () -> pool.acquireFrameTransient(
                new TransientTargetDescriptor("shared", 8, 8, true,
                        GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "ownerA")));

        var gpu = new TestFence();
        gpu.completed = true;
        Blaze3dFrameFence fence = gpu.wrap();
        pool.sealFrameTargets(fence);
        fence.release();
        pool.reclaimFrameTransients();
        assertEquals(2, pool.memorySnapshot().reusable().targets());

        pool.beginFrame();
        assertEquals(0, pool.activeFrameTransientCount());
        FakeTextureTarget shared = (FakeTextureTarget) pool.acquireFrameTransient(
                new TransientTargetDescriptor("other", 8, 8, false,
                        GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "ownerC"));
        assertTrue(shared == first || shared == second);
        assertEquals(2, pool.creates());
        assertEquals(1, pool.transientReuses());
        FakeTextureTarget differentExtent = (FakeTextureTarget) pool.acquireFrameTransient(
                new TransientTargetDescriptor("extent", 4, 8, false,
                        GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "ownerC"));
        FakeTextureTarget differentDepth = (FakeTextureTarget) pool.acquireFrameTransient(
                new TransientTargetDescriptor("depth", 4, 8, true,
                        GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "ownerC"));
        assertNotSame(shared, differentExtent);
        assertNotSame(differentExtent, differentDepth);
        assertEquals(4, pool.creates());
        assertEquals(3, pool.activeFrameTransientCount());
        assertEquals(4, pool.temporaryCount());

        pool.close();
        queue.drainAll();
        assertEquals(4, targets.created.size());
        for (FakeTextureTarget target : targets.created) assertEquals(1, target.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void transientTrimEvictsOldestTargetAndReusesCompatibilityQueue() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        int count = 65;
        List<FakeTextureTarget> acquired = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            acquired.add((FakeTextureTarget) pool.acquireFrameTransient(
                    TransientTargetDescriptor.frame("t" + index, 8, 8, false, "owner")));
        }
        assertEquals(count, pool.activeFrameTransientCount());
        assertEquals(count, pool.creates());

        var gpu = new TestFence();
        gpu.completed = true;
        Blaze3dFrameFence fence = gpu.wrap();
        pool.sealFrameTargets(fence);
        fence.release();
        pool.reclaimFrameTransients();
        assertEquals(1, pool.transientEvictions());
        assertEquals(count - 1, pool.temporaryCount());
        assertEquals(count - 1, pool.memorySnapshot().reusable().targets());
        assertEquals(1, pool.memorySnapshot().retired().targets());
        assertEquals(1, queue.queued());
        for (FakeTextureTarget target : acquired) assertEquals(0, target.destroys);
        assertEquals((count - 1) * 256L, pool.idleTransientBytes());

        pool.beginFrame();
        FakeTextureTarget reused = (FakeTextureTarget) pool.acquireFrameTransient(
                TransientTargetDescriptor.frame("reused", 8, 8, false, "other"));
        assertTrue(acquired.contains(reused));
        assertEquals(1, pool.transientReuses());
        assertEquals(count, pool.creates());
        assertEquals((count - 2) * 256L, pool.idleTransientBytes());

        pool.close();
        queue.drainAll();
        assertEquals(count, targets.created.size());
        for (FakeTextureTarget target : targets.created) assertEquals(1, target.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void persistentPoolSeparatesOwnerNameFormatDepthAndPersistentVariant() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var base = FramebufferDescriptor.persistent("shared", 8, 8, false, "owner");
        FakeTextureTarget first = (FakeTextureTarget) pool.persistent(base);
        FakeTextureTarget otherOwner = (FakeTextureTarget) pool.persistent(
                FramebufferDescriptor.persistent("shared", 8, 8, false, "owner2"));
        FakeTextureTarget otherName = (FakeTextureTarget) pool.persistent(
                FramebufferDescriptor.persistent("other", 8, 8, false, "owner"));
        FakeTextureTarget depth = (FakeTextureTarget) pool.persistent(
                FramebufferDescriptor.persistent("shared", 8, 8, true, "owner"));
        FakeTextureTarget hdr = (FakeTextureTarget) pool.persistent(
                FramebufferDescriptor.persistent("shared", 8, 8, false, GpuFormat.RGBA16_FLOAT, "owner"));
        FakeTextureTarget temporaryNamed = (FakeTextureTarget) pool.persistent(
                FramebufferDescriptor.temporary("shared", 8, 8, false, "owner"));

        assertNotSame(first, otherOwner);
        assertNotSame(first, otherName);
        assertNotSame(first, depth);
        assertNotSame(first, hdr);
        assertNotSame(first, temporaryNamed);
        assertEquals(6, pool.persistentCount());
        assertEquals(6, pool.creates());
        assertSame(first, pool.persistent(FramebufferDescriptor.persistent("shared", 8, 8, false, "owner")));
        assertEquals(6, pool.persistentCount());
        assertEquals(6, pool.creates());

        FakeTextureTarget resized = (FakeTextureTarget) pool.persistent(
                FramebufferDescriptor.persistent("shared", 16, 8, false, "owner"));
        assertNotSame(first, resized);
        assertEquals(7, pool.creates());
        assertEquals(1, pool.resizes());
        assertEquals(6, pool.persistentCount());
        assertSame(resized, pool.persistent(FramebufferDescriptor.persistent("shared", 16, 8, false, "owner")));
        assertEquals(1, pool.memorySnapshot().retired().targets());
        assertEquals(6, pool.memorySnapshot().active().targets());
        assertEquals(1, queue.queued());

        pool.close();
        queue.drainAll();
        assertEquals(7, targets.created.size());
        for (FakeTextureTarget target : targets.created) assertEquals(1, target.destroys);
        assertEquals(0, pool.persistentCount());
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void primitivePersistentLookupNormalizesAndMatchesDescriptorPaths() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        FakeTextureTarget normalized = (FakeTextureTarget) pool.persistent(" ", 0, -3, false, null);
        assertEquals(1, normalized.width);
        assertEquals(1, normalized.height);
        assertSame(normalized, pool.persistent(FramebufferDescriptor.persistent(null, 1, 1, false, "unknown")));
        FakeTextureTarget hdr = (FakeTextureTarget) pool.persistent("", 1, 1, false,
                GpuFormat.RGBA16_FLOAT, "unknown");
        assertNotSame(normalized, hdr);
        var temporaryNamed = (FakeTextureTarget) pool.persistent(
                FramebufferDescriptor.temporary("combatant-framebuffer", 1, 1, false, "unknown"));
        assertNotSame(normalized, temporaryNamed);
        assertEquals(3, pool.persistentCount());
        assertEquals(3, pool.creates());
        assertThrows(IllegalArgumentException.class,
                () -> pool.persistent("bad", 1, 1, false, GpuFormat.RGBA8_SNORM, "owner"));
        assertEquals(3, pool.creates());
        assertThrows(IllegalArgumentException.class, () -> pool.persistent((FramebufferDescriptor) null));

        FakeTextureTarget resized = (FakeTextureTarget) pool.persistent(" ", 2, 1, false, null);
        assertNotSame(normalized, resized);
        assertEquals(4, pool.creates());
        assertEquals(1, pool.resizes());
        assertEquals(1, pool.memorySnapshot().retired().targets());
        assertEquals(3, pool.persistentCount());

        pool.close();
        queue.drainAll();
        assertEquals(4, targets.created.size());
        for (FakeTextureTarget target : targets.created) assertEquals(1, target.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    private static final Unsafe UNSAFE;

    static {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            UNSAFE = (Unsafe) unsafeField.get(null);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final class TargetList implements FramebufferPool.TargetFactory {
        final List<FakeTextureTarget> created = new ArrayList<>();

        @Override
        public TextureTarget create(String name, int width, int height, GpuFormat colorFormat, GpuFormat depthFormat) {
            try {
                FakeTextureTarget target = (FakeTextureTarget) UNSAFE.allocateInstance(FakeTextureTarget.class);
                target.width = width;
                target.height = height;
                created.add(target);
                return target;
            } catch (InstantiationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
    }

    private static final class FakeTextureTarget extends TextureTarget {
        int destroys;
        RuntimeException failDestroy;

        @SuppressWarnings("unused")
        private FakeTextureTarget() {
            super("unused", 1, 1, GpuFormat.RGBA8_UNORM, null);
        }

        @Override
        public void destroyBuffers() {
            destroys++;
            if (failDestroy != null) throw failDestroy;
        }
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
