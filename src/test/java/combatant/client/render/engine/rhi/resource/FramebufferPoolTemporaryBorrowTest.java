/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class FramebufferPoolTemporaryBorrowTest {
    @Test
    void ordinaryBorrowReleaseReusesTargetAndRejectsForeignReturns() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var descriptor = FramebufferDescriptor.temporary("temp", 8, 8, false, "owner");

        FakeTextureTarget first = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        assertEquals(1, targets.created.size());
        assertEquals(1, pool.creates());
        assertEquals(1, pool.borrows());
        assertEquals(0, pool.releases());
        assertEquals(1, pool.temporaryCount());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 256), pool.memorySnapshot().active());
        assertEquals(1, leaks.liveCount());

        pool.releaseTemporary(first, "owner");
        assertEquals(1, pool.releases());
        assertEquals(1, pool.temporaryCount());
        assertEquals(new FramebufferMemorySnapshot.Usage(0, 0), pool.memorySnapshot().active());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 256), pool.memorySnapshot().reusable());

        pool.releaseTemporary(first, "owner");
        assertEquals(1, pool.releases());
        assertEquals(1, pool.temporaryCount());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 256), pool.memorySnapshot().reusable());

        FakeTextureTarget reused = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        assertSame(first, reused);
        assertEquals(1, pool.creates());
        assertEquals(2, pool.borrows());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 256), pool.memorySnapshot().active());
        assertEquals(new FramebufferMemorySnapshot.Usage(0, 0), pool.memorySnapshot().reusable());

        FakeTextureTarget foreign = targets.external(8, 8);
        pool.releaseTemporary(foreign, "owner");
        assertEquals(1, pool.releases());
        assertEquals(0, foreign.destroys);
        assertEquals(1, pool.temporaryCount());
        assertEquals(1, targets.created.size());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 256), pool.memorySnapshot().active());

        pool.closeTemporary();
        assertEquals(0, pool.temporaryCount());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 256), pool.memorySnapshot().retired());
        assertEquals(0, first.destroys);
        assertEquals(0, foreign.destroys);
        assertEquals(1, queue.queued());
        pool.releaseTemporary(first, "owner");
        pool.releaseTemporary(foreign, "owner");
        assertEquals(1, pool.releases());
        assertEquals(0, pool.temporaryCount());
        assertEquals(1, queue.queued());

        queue.drainAll();
        assertEquals(1, first.destroys);
        assertEquals(0, foreign.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void secondBorrowOfBusyCompatibleKeyAllocatesDistinctTarget() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var descriptor = FramebufferDescriptor.temporary("busy", 8, 8, false, "owner");

        FakeTextureTarget first = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        FakeTextureTarget second = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        assertNotSame(first, second);
        assertEquals(2, targets.created.size());
        assertEquals(2, pool.creates());
        assertEquals(2, pool.borrows());
        assertEquals(0, pool.releases());
        assertEquals(2, pool.temporaryCount());
        assertEquals(new FramebufferMemorySnapshot.Usage(2, 512), pool.memorySnapshot().active());
        assertEquals(new FramebufferMemorySnapshot.Usage(0, 0), pool.memorySnapshot().reusable());

        pool.releaseTemporary(first, "owner");
        assertEquals(1, pool.memorySnapshot().active().targets());
        assertEquals(1, pool.memorySnapshot().reusable().targets());
        FakeTextureTarget reused = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        assertSame(first, reused);
        assertEquals(3, pool.borrows());
        assertEquals(2, pool.creates());
        assertEquals(2, pool.memorySnapshot().active().targets());
        assertEquals(0, pool.memorySnapshot().reusable().targets());

        pool.releaseTemporary(second, "owner");
        pool.releaseTemporary(reused, "owner");
        assertEquals(3, pool.releases());
        assertEquals(2, pool.memorySnapshot().reusable().targets());
        pool.close();
        queue.drainAll();
        assertEquals(1, first.destroys);
        assertEquals(1, second.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void importedAndCrossPoolTargetsStayOwnedOutsideThePool() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queueA = new FrameResourceRetirementQueue();
        var queueB = new FrameResourceRetirementQueue();
        var poolA = new FramebufferPool(leaks, queueA, targets);
        var poolB = new FramebufferPool(leaks, queueB, targets);
        FakeTextureTarget imported = targets.external(8, 8);
        var descriptor = FramebufferDescriptor.temporary("owned", 8, 8, false, "owner");

        poolA.releaseTemporary(imported, "owner");
        poolB.releaseTemporary(imported, "owner");
        assertEquals(0, poolA.releases());
        assertEquals(0, poolB.releases());
        assertEquals(0, poolA.temporaryCount());
        assertEquals(0, poolB.temporaryCount());
        assertEquals(0, poolA.memorySnapshot().reservedTargets());
        assertEquals(0, poolB.memorySnapshot().reservedTargets());

        FakeTextureTarget ownedByA = (FakeTextureTarget) poolA.borrowTemporary(descriptor);
        poolB.releaseTemporary(ownedByA, "owner");
        assertEquals(0, poolB.releases());
        assertEquals(0, poolB.temporaryCount());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 256), poolA.memorySnapshot().active());

        poolB.close();
        assertEquals(0, queueB.queued());
        assertEquals(0, ownedByA.destroys);
        assertEquals(0, imported.destroys);
        poolA.releaseTemporary(ownedByA, "owner");
        assertEquals(1, poolA.releases());
        assertEquals(1, poolA.temporaryCount());
        poolA.close();
        queueA.drainAll();
        assertEquals(1, ownedByA.destroys);
        assertEquals(0, imported.destroys);
        assertEquals(0, poolA.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void incompatibleKeysAndExtentChangesAllocateDistinctTargets() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        FramebufferDescriptor base = FramebufferDescriptor.temporary("base", 8, 8, false, "owner");

        FakeTextureTarget original = (FakeTextureTarget) pool.borrowTemporary(base);
        pool.releaseTemporary(original, "owner");
        FakeTextureTarget renamed = (FakeTextureTarget) pool.borrowTemporary(
                FramebufferDescriptor.temporary("renamed", 8, 8, false, "owner"));
        assertSame(original, renamed);
        pool.releaseTemporary(renamed, "owner");

        FakeTextureTarget resized = (FakeTextureTarget) pool.borrowTemporary(
                FramebufferDescriptor.temporary("base", 16, 8, false, "owner"));
        assertNotSame(original, resized);
        assertEquals(0, original.destroys);
        assertEquals(1, pool.memorySnapshot().reusable().targets());
        assertEquals(1, pool.memorySnapshot().active().targets());
        FakeTextureTarget originalAgain = (FakeTextureTarget) pool.borrowTemporary(base);
        assertSame(original, originalAgain);
        pool.releaseTemporary(originalAgain, "owner");
        FakeTextureTarget hdr = (FakeTextureTarget) pool.borrowTemporary(
                FramebufferDescriptor.temporary("base", 8, 8, false, GpuFormat.RGBA16_FLOAT, "owner"));
        FakeTextureTarget depth = (FakeTextureTarget) pool.borrowTemporary(
                FramebufferDescriptor.temporary("base", 8, 8, true, "owner"));
        FakeTextureTarget otherOwner = (FakeTextureTarget) pool.borrowTemporary(
                FramebufferDescriptor.temporary("base", 8, 8, false, "other"));
        assertThrows(IllegalArgumentException.class, () -> FramebufferDescriptor.temporary(
                "bad", 8, 8, false, GpuFormat.RGBA8_UINT, "owner"));
        assertNotSame(original, resized);
        assertNotSame(original, hdr);
        assertNotSame(original, depth);
        assertNotSame(original, otherOwner);
        assertEquals(5, targets.created.size());
        assertEquals(5, pool.creates());
        assertEquals(7, pool.borrows());
        assertEquals(3, pool.releases());
        assertEquals(0, pool.resizes());

        pool.releaseTemporary(resized, "owner");
        pool.releaseTemporary(hdr, "owner");
        pool.releaseTemporary(depth, "owner");
        pool.releaseTemporary(otherOwner, "owner");
        assertEquals(7, pool.releases());
        assertEquals(5, pool.temporaryCount());
        assertEquals(5, pool.memorySnapshot().reusable().targets());
        assertEquals(FramebufferMemoryLedger.estimateBytes(8, 8, GpuFormat.RGBA8_UNORM, false)
                        + FramebufferMemoryLedger.estimateBytes(16, 8, GpuFormat.RGBA8_UNORM, false)
                        + FramebufferMemoryLedger.estimateBytes(8, 8, GpuFormat.RGBA16_FLOAT, false)
                        + FramebufferMemoryLedger.estimateBytes(8, 8, GpuFormat.RGBA8_UNORM, true)
                        + FramebufferMemoryLedger.estimateBytes(8, 8, GpuFormat.RGBA8_UNORM, false),
                pool.memorySnapshot().reusable().bytes());
        assertEquals(5, leaks.liveCount());

        pool.invalidate();
        assertEquals(0, pool.temporaryCount());
        assertEquals(5, pool.memorySnapshot().retired().targets());
        queue.drainAll();
        Set<FakeTextureTarget> destroyed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (FakeTextureTarget target : targets.created) {
            assertEquals(1, target.destroys);
            destroyed.add(target);
        }
        assertEquals(5, destroyed.size());
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void allocationFailureLeavesStateAndCountersUnchanged() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);

        targets.failNext = true;
        assertThrows(IllegalStateException.class, () -> pool.borrowTemporary(
                FramebufferDescriptor.temporary("broken", 8, 8, false, "owner")));
        targets.failNext = true;
        assertThrows(IllegalStateException.class, () -> pool.persistent("broken", 8, 8, false, "owner"));
        targets.failNext = true;
        assertThrows(IllegalStateException.class, () -> pool.acquireFrameTransient(
                TransientTargetDescriptor.frame("broken", 8, 8, false, "owner")));
        assertEquals(0, pool.creates());
        assertEquals(0, pool.borrows());
        assertEquals(0, pool.releases());
        assertEquals(0, pool.persistentCount());
        assertEquals(0, pool.temporaryCount());
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
        assertEquals(0, queue.queued());

        targets.returnNullNext = true;
        assertThrows(IllegalStateException.class, () -> pool.borrowTemporary(
                FramebufferDescriptor.temporary("null", 8, 8, false, "owner")));
        targets.returnNullNext = true;
        assertThrows(IllegalStateException.class, () -> pool.persistent("null", 8, 8, false, "owner"));
        targets.returnNullNext = true;
        assertThrows(IllegalStateException.class, () -> pool.acquireFrameTransient(
                TransientTargetDescriptor.frame("null", 8, 8, false, "owner")));
        assertEquals(0, pool.creates());
        assertEquals(0, pool.borrows());
        assertEquals(0, pool.temporaryCount());
        assertEquals(0, leaks.liveCount());

        assertThrows(IllegalArgumentException.class, () -> pool.borrowTemporary((FramebufferDescriptor) null));
        assertThrows(IllegalArgumentException.class, () -> pool.persistent((FramebufferDescriptor) null));
        assertThrows(ArithmeticException.class, () -> pool.borrowTemporary(
                FramebufferDescriptor.temporary("huge", Integer.MAX_VALUE, Integer.MAX_VALUE, false, "owner")));
        assertThrows(ArithmeticException.class, () -> pool.persistent(
                FramebufferDescriptor.persistent("huge", Integer.MAX_VALUE, Integer.MAX_VALUE, false, "owner")));
        assertThrows(ArithmeticException.class, () -> pool.acquireFrameTransient(
                TransientTargetDescriptor.frame("huge", Integer.MAX_VALUE, Integer.MAX_VALUE, false, "owner")));
        assertEquals(0, targets.created.size());
        assertEquals(0, pool.creates());
        assertEquals(0, pool.borrows());
        assertEquals(0, pool.temporaryCount());
        assertEquals(0, pool.persistentCount());

        var failedDescriptor = FramebufferDescriptor.temporary("failed", 4, 4, false, "owner");

        FakeTextureTarget target = (FakeTextureTarget) pool.borrowTemporary(
                FramebufferDescriptor.temporary("works", 8, 8, false, "owner"));
        assertEquals(1, pool.creates());
        assertEquals(1, pool.borrows());
        pool.releaseTemporary(target, "owner");
        assertEquals(1, pool.releases());
        targets.failNext = true;
        assertThrows(IllegalStateException.class, () -> pool.borrowTemporary(failedDescriptor));
        assertEquals(1, pool.creates());
        assertEquals(1, pool.borrows());
        assertEquals(1, pool.releases());
        assertEquals(0, target.destroys);
        assertEquals(1, pool.memorySnapshot().reusable().targets());
        assertEquals(0, pool.memorySnapshot().active().targets());
        assertSame(target, pool.borrowTemporary(FramebufferDescriptor.temporary("works", 8, 8, false, "owner")));
        assertEquals(1, pool.creates());
        assertEquals(2, pool.borrows());
        assertEquals(0, pool.memorySnapshot().reusable().targets());
        assertEquals(1, pool.memorySnapshot().active().targets());
        pool.close();
        queue.drainAll();
        assertEquals(1, target.destroys);
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void invalidationDetachesBorrowedTargetsAndLateReturnsCannotRepool() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var descriptor = FramebufferDescriptor.temporary("gen", 8, 8, false, "owner");
        long generation = pool.temporaryGeneration();

        FakeTextureTarget old = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        pool.invalidate();
        assertEquals(generation + 1, pool.temporaryGeneration());
        assertEquals(1, pool.invalidations());
        assertEquals(0, pool.temporaryCount());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 256), pool.memorySnapshot().retired());
        assertEquals(0, old.destroys);
        assertEquals(1, queue.queued());
        pool.releaseTemporary(old, "owner");
        assertEquals(0, pool.releases());
        assertEquals(0, pool.temporaryCount());
        assertEquals(1, queue.queued());

        FakeTextureTarget newGeneration = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        assertNotSame(old, newGeneration);
        assertEquals(2, targets.created.size());
        assertEquals(2, pool.creates());
        assertEquals(2, pool.borrows());
        assertEquals(0, pool.releases());
        pool.releaseTemporary(newGeneration, "owner");
        assertEquals(1, pool.releases());
        FakeTextureTarget reused = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        assertSame(newGeneration, reused);
        pool.releaseTemporary(reused, "owner");
        assertEquals(2, pool.releases());
        assertEquals(generation + 1, pool.temporaryGeneration());
        pool.close();
        assertEquals(generation + 2, pool.temporaryGeneration());
        assertEquals(3, pool.borrows());
        pool.releaseTemporary(newGeneration, "owner");
        pool.releaseTemporary(old, "owner");
        assertEquals(2, pool.releases());
        queue.drainAll();
        assertEquals(1, old.destroys);
        assertEquals(1, newGeneration.destroys);
        assertEquals(2, queue.queued());
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
    }

    @Test
    void invalidationSizeChangeResetsGenerationAndRetiresTemporaryCache() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        var descriptor = FramebufferDescriptor.temporary("resized", 8, 8, false, "owner");
        FakeTextureTarget first = (FakeTextureTarget) pool.borrowTemporary(descriptor);
        pool.releaseTemporary(first, "owner");
        long generation = pool.temporaryGeneration();

        pool.invalidateSizeDependent();
        assertEquals(generation + 1, pool.temporaryGeneration());
        assertEquals(0, pool.temporaryCount());
        assertEquals(1, pool.memorySnapshot().retired().targets());
        assertEquals(1, pool.invalidations());
        pool.releaseTemporary(first, "owner");
        assertEquals(1, pool.releases());
        assertEquals(0, pool.temporaryCount());
        assertEquals(1, queue.queued());

        FakeTextureTarget replacement = (FakeTextureTarget) pool.borrowTemporary(descriptor);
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
    void destroyFailureStillClearsTemporaryAccountingAndLeakTrackingOnce() {
        var targets = new TargetList();
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, targets);
        FakeTextureTarget target = (FakeTextureTarget) pool.borrowTemporary(
                FramebufferDescriptor.temporary("failing", 8, 8, false, "owner"));
        target.failDestroy = new IllegalStateException("injected destroy failure");
        pool.closeTemporary();
        assertThrows(IllegalStateException.class, queue::drainAll);
        assertEquals(1, target.destroys);
        assertEquals(0, pool.memorySnapshot().reservedTargets());
        assertEquals(0, leaks.liveCount());
        pool.close();
        assertEquals(1, queue.queued());
        pool.releaseTemporary(target, "owner");
        assertEquals(0, pool.releases());
        assertEquals(1, queue.queued());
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
        boolean failNext;
        boolean returnNullNext;

        @Override
        public TextureTarget create(String name, int width, int height, GpuFormat colorFormat, GpuFormat depthFormat) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("injected creation failure");
            }
            if (returnNullNext) {
                returnNullNext = false;
                return null;
            }
            FakeTextureTarget target = allocate(width, height);
            created.add(target);
            return target;
        }

        FakeTextureTarget external(int width, int height) {
            return allocate(width, height);
        }

        private static FakeTextureTarget allocate(int width, int height) {
            try {
                FakeTextureTarget target = (FakeTextureTarget) UNSAFE.allocateInstance(FakeTextureTarget.class);
                target.width = width;
                target.height = height;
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
}
