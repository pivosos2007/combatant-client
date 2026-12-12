/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.commands.GpuFence;
import combatant.client.render.engine.rhi.RhiStats;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class SharedFrameRecoveryTest {
    @Test
    void skippedResourceOnlyFrameSealsBeforeNextFrameAndReclaimsOnlyAfterSignal() {
        var fences = new ArrayList<TestFence>();
        var destroyed = new AtomicInteger();
        try (var resources = new RenderResourceManager();
             var meshes = new Blaze3dDynamicMeshBackend(new RhiStats(), resources, () -> {
                 var gpu = new TestFence();
                 fences.add(gpu);
                 return gpu.wrap();
             })) {
            meshes.beginFrame(1);
            resources.beginFrame();
            resources.retire(() -> { destroyed.incrementAndGet(); });

            // No mesh upload and no framePresented for frame 1.
            meshes.beginFrame(2);
            assertEquals(1, fences.size());
            assertEquals(0, resources.statsSnapshot().retirementPressure().pendingResources());
            assertEquals(1, resources.statsSnapshot().retirementPressure().sealedResources());
            resources.beginFrame();
            assertEquals(0, destroyed.get());

            meshes.framePresented();
            resources.onFramePresented();
            assertEquals(1, fences.size());
            assertEquals(0, destroyed.get());
            fences.getFirst().completed = true;

            meshes.beginFrame(3);
            resources.beginFrame();
            meshes.framePresented();
            resources.onFramePresented();
            assertEquals(1, fences.size());
            assertEquals(1, destroyed.get());
            assertEquals(1, fences.getFirst().closes);
            assertEquals(0, resources.statsSnapshot().retirementPressure().backlog());
        }
    }

    @Test
    void emptySkippedFramesDoNotCreateFences() {
        try (var resources = new RenderResourceManager();
             var meshes = new Blaze3dDynamicMeshBackend(new RhiStats(), resources, () -> {
                 throw new AssertionError("Empty frame must not create a fence");
             })) {
            meshes.beginFrame(1);
            resources.beginFrame();
            meshes.beginFrame(2);
            resources.beginFrame();
            meshes.framePresented();
            resources.onFramePresented();
        }
    }

    @Test
    void failedRecoveryFenceDoesNotForgetTheUnpresentedFrame() {
        var attempts = new AtomicInteger();
        var destroyed = new AtomicInteger();
        var gpu = new TestFence();
        try (var resources = new RenderResourceManager();
             var meshes = new Blaze3dDynamicMeshBackend(new RhiStats(), resources, () -> {
                 if (attempts.incrementAndGet() == 1) throw new IllegalStateException("fence unavailable");
                 return gpu.wrap();
             })) {
            meshes.beginFrame(1);
            resources.beginFrame();
            resources.retire(() -> { destroyed.incrementAndGet(); });
            assertThrows(IllegalStateException.class, () -> meshes.beginFrame(2));
            assertEquals(1, resources.statsSnapshot().retirementPressure().pendingResources());
            assertEquals(0, destroyed.get());
            assertEquals(1, meshes.frameId());

            meshes.beginFrame(2);
            resources.beginFrame();
            assertEquals(2, attempts.get());
            assertEquals(0, resources.statsSnapshot().retirementPressure().pendingResources());
            assertEquals(1, resources.statsSnapshot().retirementPressure().sealedResources());
            gpu.completed = true;
            meshes.framePresented();
            resources.onFramePresented();
            assertEquals(1, destroyed.get());
            assertEquals(1, gpu.closes);
        }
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
