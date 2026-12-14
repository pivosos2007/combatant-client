/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.graph;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.RhiResourceOwnershipException;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.rhi.shader.StorageImageDescriptor;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

final class PostProcessStorageAdmissionTest {
    @Test
    void failedHdrExtentDoesNotPoisonSdrResizeOrReplacementBackend() {
        List<GpuFormat> attempts = new ArrayList<>();
        CombatantRhi first = backend(descriptor -> {
            attempts.add(descriptor.format());
            throw new UnsupportedOperationException("allocation rejected");
        });
        CombatantRhi next = backend(descriptor -> {
            attempts.add(descriptor.format());
            throw new UnsupportedOperationException("allocation rejected");
        });
        try (var resources = new PostProcessGraphResources()) {
            assertFalse(resources.tryStoragePingPong(1280, 720, first, GpuFormat.RGBA16_FLOAT));
            assertFalse(resources.tryStoragePingPong(1280, 720, first, GpuFormat.RGBA16_FLOAT));
            assertFalse(resources.tryStoragePingPong(1280, 720, first, GpuFormat.RGBA8_UNORM));
            assertFalse(resources.tryStoragePingPong(1280, 720, first, GpuFormat.RGBA16_FLOAT));
            assertFalse(resources.tryStoragePingPong(1280, 720, first, GpuFormat.RGBA8_UNORM));
            assertEquals(List.of(GpuFormat.RGBA16_FLOAT, GpuFormat.RGBA8_UNORM), attempts);

            assertFalse(resources.tryStoragePingPong(1920, 1080, first, GpuFormat.RGBA16_FLOAT));
            assertFalse(resources.tryStoragePingPong(1280, 720, next, GpuFormat.RGBA8_UNORM));
            assertEquals(4, attempts.size());
            // A late release from the old backend must not clear the new owner's failure cache.
            resources.releaseBackendResources(first);
            assertFalse(resources.tryStoragePingPong(1280, 720, next, GpuFormat.RGBA8_UNORM));
            assertEquals(4, attempts.size());
            resources.releaseBackendResources(next);
            assertFalse(resources.tryStoragePingPong(1280, 720, next, GpuFormat.RGBA8_UNORM));
            assertEquals(5, attempts.size());
            assertNull(resources.currentSourceStorage());
            assertNull(resources.currentDestinationStorage());
        }
    }

    @Test
    void ownershipMismatchDoesNotLatchStorageFailure() {
        AtomicInteger attempts = new AtomicInteger();
        CombatantRhi rhi = backend(descriptor -> {
            attempts.incrementAndGet();
            throw new RhiResourceOwnershipException("stale backend generation");
        });
        try (var resources = new PostProcessGraphResources()) {
            assertFalse(resources.tryStoragePingPong(640, 480, rhi, GpuFormat.RGBA8_UNORM));
            assertFalse(resources.tryStoragePingPong(640, 480, rhi, GpuFormat.RGBA8_UNORM));
            assertEquals(2, attempts.get());
        }
    }

    @Test
    void incompletePairIsClosedAndNotRetriedForSameRequest() {
        AtomicInteger created = new AtomicInteger();
        AtomicInteger closed = new AtomicInteger();
        CombatantRhi rhi = backend(descriptor -> {
            created.incrementAndGet();
            return new RhiStorageImage() {
                @Override public StorageImageDescriptor descriptor() { return descriptor; }
                @Override public GpuTextureView view() { return null; }
                @Override public void close() { closed.incrementAndGet(); }
            };
        });
        try (var resources = new PostProcessGraphResources()) {
            assertFalse(resources.tryStoragePingPong(640, 480, rhi, GpuFormat.RGBA8_UNORM));
            assertFalse(resources.tryStoragePingPong(640, 480, rhi, GpuFormat.RGBA8_UNORM));
            assertEquals(2, created.get());
            assertEquals(2, closed.get());
            assertNull(resources.currentSource());
            assertNull(resources.currentDestinationStorage());
        }
        assertEquals(2, closed.get());
    }

    @Test
    void failedSecondAllocationRetiresFirstImageExactlyOnce() {
        AtomicInteger created = new AtomicInteger();
        AtomicInteger closed = new AtomicInteger();
        CombatantRhi rhi = backend(descriptor -> {
            if (created.incrementAndGet() == 2) throw new UnsupportedOperationException("pong allocation rejected");
            return new RhiStorageImage() {
                @Override public StorageImageDescriptor descriptor() { return descriptor; }
                @Override public GpuTextureView view() { return null; }
                @Override public void close() { closed.incrementAndGet(); }
            };
        });
        try (var resources = new PostProcessGraphResources()) {
            assertFalse(resources.tryStoragePingPong(640, 480, rhi, GpuFormat.RGBA16_FLOAT));
            assertFalse(resources.tryStoragePingPong(640, 480, rhi, GpuFormat.RGBA16_FLOAT));
            assertEquals(2, created.get());
            assertEquals(1, closed.get());
            assertNull(resources.currentSourceStorage());
        }
        assertEquals(1, closed.get());
    }

    private static CombatantRhi backend(Function<StorageImageDescriptor, RhiStorageImage> allocate) {
        AdvancedShaderBackend shaders = (AdvancedShaderBackend) Proxy.newProxyInstance(
                AdvancedShaderBackend.class.getClassLoader(), new Class<?>[]{AdvancedShaderBackend.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("createStorageImage")) {
                        return allocate.apply((StorageImageDescriptor) args[0]);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        return (CombatantRhi) Proxy.newProxyInstance(
                CombatantRhi.class.getClassLoader(), new Class<?>[]{CombatantRhi.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("advancedShaders")) return shaders;
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
