/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.renderer.ui.UiBatchPlan;
import combatant.client.render.engine.renderer.ui.UiPassExecutor;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.RhiStats;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class UiPassExecutorTemporaryTargetTest {
    @Test
    void skippedPassAfterTemporaryTargetAcquisitionDoesNotRunOrAcquireMoreTargets() throws Exception {
        var leaks = new ResourceLeakTracker();
        var queue = new FrameResourceRetirementQueue();
        var pool = new FramebufferPool(leaks, queue, (name, width, height, colorFormat, depthFormat) ->
                allocateTarget(width, height));
        var resources = new RenderResourceManager();
        Field poolField = RenderResourceManager.class.getDeclaredField("framebufferPool");
        poolField.setAccessible(true);
        poolField.set(resources, pool);
        var stats = new RhiStats();
        var submitted = new ArrayList<List<RhiGraphicsCommand>>();
        var work = new ArrayList<String>();
        var rhi = (CombatantRhi) Proxy.newProxyInstance(CombatantRhi.class.getClassLoader(),
                new Class<?>[]{CombatantRhi.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "resources" -> resources;
                    case "stats" -> stats;
                    case "drawMeshes" -> {
                        @SuppressWarnings("unchecked")
                        List<RhiGraphicsCommand> commands = List.copyOf((List<RhiGraphicsCommand>) args[0]);
                        submitted.add(commands);
                        yield null;
                    }
                    default -> throw new AssertionError(method);
                });

        var passA = TransientTargetDescriptor.frame("pass-a-target", 8, 8, false, "executor-test");
        var passB = TransientTargetDescriptor.frame("pass-b-target", 8, 8, false, "executor-test");
        var passC = TransientTargetDescriptor.frame("pass-c-target", 8, 8, false, "executor-test");
        var failure = new IllegalStateException("pass b failed");
        var plan = new UiBatchPlan(List.of(
                new UiBatchPlan.Pass("pass-a", 1, List.of(), List.of(passA),
                        UiBatchPlan.TargetAcquisition.EAGER, (frame, backend) -> work.add("a")),
                new UiBatchPlan.Pass("pass-b", 1, List.of(), List.of(passB),
                        UiBatchPlan.TargetAcquisition.EAGER, (frame, backend) -> {
                            work.add("b");
                            throw failure;
                        }),
                new UiBatchPlan.Pass("pass-c", 1, List.of(), List.of(passC),
                        UiBatchPlan.TargetAcquisition.EAGER, (frame, backend) -> work.add("c"))
        ), 0, 0, 0, 0, 0, 0, 3, 0, 0);
        UiPassExecutor executor = new UiPassExecutor();
        try {
            assertSame(failure, assertThrows(IllegalStateException.class, () -> executor.execute(plan, null, rhi)));
            assertEquals(List.of("a", "b"), work);
            assertTrue(submitted.isEmpty());
            assertEquals(2, pool.creates());
            assertEquals(2, pool.activeFrameTransientCount());
            // The skipped pass never acquired its declared temporary target.
            assertEquals(2, pool.transientAcquires());
            assertSame(plan, executor.lastPlan());
            assertTrue(plan.passes().isEmpty());
            assertEquals(0, plan.rhiDrawCommandCount());
        } finally {
            pool.close();
            queue.drainAll();
        }
        assertEquals(0, leaks.liveCount());
    }

    private static final Unsafe UNSAFE;

    static {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            UNSAFE = (Unsafe) field.get(null);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static TextureTarget allocateTarget(int width, int height) {
        try {
            FakeTextureTarget target = (FakeTextureTarget) UNSAFE.allocateInstance(FakeTextureTarget.class);
            target.width = width;
            target.height = height;
            return target;
        } catch (InstantiationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final class FakeTextureTarget extends TextureTarget {
        int destroys;

        @SuppressWarnings("unused")
        private FakeTextureTarget() {
            super("unused", 1, 1, GpuFormat.RGBA8_UNORM, null);
        }

        @Override
        public void destroyBuffers() {
            destroys++;
        }
    }
}
