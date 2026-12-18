/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.commands.GpuFence;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableLimits;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.render.engine.rhi.upload.ReadOnlyTableFenceFixture;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class ReadOnlyTableArenaReclaimTest {
    private static final int PAGE_BYTES = 64 * 1024;
    private static final int LARGE_BYTES = 8 * 1024 * 1024 + 4;

    @Test
    void failedFenceReleaseKeepsPageAndDoesNotPollReleasedReference() {
        var storage = new Storage();
        var gpu = new TestFence(true, true);
        var next = new TestFence(false, false);
        try (var arena = new ReadOnlyTableArena()) {
            arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4));
            seal(arena, gpu);
            assertSame(gpu.failure, assertThrows(IllegalStateException.class, () -> arena.reclaim(1)));
            assertEquals(1, arena.retiredPages());
            assertEquals(PAGE_BYTES, arena.memorySnapshot().storage().retiredReservedBytes());
            assertEquals(0, arena.idleBytes());
            assertEquals(1, gpu.polls);
            assertEquals(1, gpu.closes);

            arena.reclaim(1);
            assertEquals(0, arena.retiredPages());
            assertEquals(PAGE_BYTES, arena.idleBytes());
            assertEquals(1, gpu.polls);
            assertEquals(2, gpu.closes);

            arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4));
            assertEquals(1, storage.allocations);
            seal(arena, next);
            // Reusing a page must not reuse the previous submission's completion observation.
            arena.reclaim(1);
            assertEquals(1, arena.retiredPages());
            assertEquals(1, next.polls);
            assertEquals(0, next.closes);
            next.completed = true;
            arena.reclaim(1);
            assertEquals(0, arena.retiredPages());
            assertEquals(2, next.polls);
            assertEquals(1, next.closes);
        }
        assertEquals(1, storage.closes);
    }

    @Test
    void failedEvictionRemainsChargedAndNativeDestructionIsNotRetried() {
        var storage = new Storage();
        storage.failClose = true;
        var gpu = new TestFence(true, false);
        var arena = new ReadOnlyTableArena();
        arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(LARGE_BYTES));
        long reserved = arena.memorySnapshot().reservedGpuBytes();
        seal(arena, gpu);
        assertSame(storage.failure, assertThrows(IllegalStateException.class, () -> arena.reclaim(1)));
        assertEquals(1, arena.retiredPages());
        assertEquals(reserved, arena.memorySnapshot().storage().retiredReservedBytes());
        assertEquals(0, arena.idleBytes());
        assertEquals(1, storage.closes);
        assertEquals(1, gpu.closes);
        assertSame(storage.failure, assertThrows(IllegalStateException.class, () -> arena.reclaim(1)).getCause());
        assertEquals(1, storage.closes);
        assertEquals(1, gpu.polls);
        assertSame(storage.failure, assertThrows(IllegalStateException.class, arena::close).getCause());
        assertEquals(1, storage.closes);
        assertEquals(0, arena.memorySnapshot().reservedGpuBytes());
    }

    @Test
    void terminalClosePreservesResourceFailureAndSuppressesFenceFailure() {
        var storage = new Storage();
        storage.failClose = true;
        var gpu = new TestFence(true, true);
        var arena = new ReadOnlyTableArena();
        arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4));
        seal(arena, gpu);
        var failure = assertThrows(IllegalStateException.class, arena::close);
        assertSame(storage.failure, failure);
        assertArrayEquals(new Throwable[]{gpu.failure}, failure.getSuppressed());
        assertEquals(1, storage.closes);
        assertEquals(1, gpu.closes);
        assertEquals(0, gpu.polls);
        assertEquals(0, arena.memorySnapshot().reservedGpuBytes());
    }

    @Test
    void unsupportedFenceCleanupDoesNotDisableStorageTransport() {
        var storage = new Storage();
        var gpu = new TestFence(true, true);
        gpu.failure = new UnsupportedOperationException("injected fence cleanup failure");
        try (var arena = new ReadOnlyTableArena()) {
            arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4));
            seal(arena, gpu);
            assertSame(gpu.failure, assertThrows(UnsupportedOperationException.class,
                    () -> arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4))));
            assertEquals(1, arena.retiredPages());
            assertEquals(1, storage.allocations);

            var slice = arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4));
            assertEquals(ReadOnlyTableArena.Transport.STORAGE_BUFFER, slice.transport());
            assertEquals(1, storage.allocations);
            assertEquals(0, arena.retiredPages());
            assertEquals(1, gpu.polls);
            assertEquals(2, gpu.closes);
        }
    }

    @Test
    void unsupportedEvictionIsNotMisreportedAsMissingStorageCapability() {
        var storage = new Storage();
        storage.failClose = true;
        storage.failure = new UnsupportedOperationException("injected storage eviction failure");
        var gpu = new TestFence(true, false);
        var arena = new ReadOnlyTableArena();
        arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(LARGE_BYTES));
        seal(arena, gpu);
        assertSame(storage.failure, assertThrows(UnsupportedOperationException.class,
                () -> arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4))));
        assertEquals(1, arena.retiredPages());
        assertEquals(1, storage.allocations);
        assertSame(storage.failure, assertThrows(IllegalStateException.class,
                () -> arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4))).getCause());
        assertSame(storage.failure, assertThrows(IllegalStateException.class, arena::close).getCause());
        assertEquals(1, storage.closes);
    }

    @Test
    void unsupportedStorageCreationStillDisablesFurtherCreationAttempts() {
        var storage = new Storage();
        storage.creationFailure = new UnsupportedOperationException("injected missing storage capability");
        try (var arena = new ReadOnlyTableArena()) {
            // The fake backend advertises no sampled extent; fallback must fail at that boundary.
            for (int i = 0; i < 2; i++) {
                var failure = assertThrows(IllegalArgumentException.class,
                        () -> arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(4)));
                assertEquals("Runtime table exceeds available sampled texture extent: 1 words", failure.getMessage());
            }
            assertEquals(1, storage.allocations);
            assertEquals(0, arena.activePages());
            assertEquals(0, arena.memorySnapshot().reservedGpuBytes());
        }
    }

    @Test
    void textureRollbackClosesViewBeforeTexture() {
        var calls = new ArrayList<String>();
        var failure = new IllegalStateException("injected sampler setup failure");
        var view = closeProbe(GpuTextureView.class, () -> calls.add("view"));
        var texture = closeProbe(GpuTexture.class, () -> calls.add("texture"));

        ReadOnlyTableArena.rollbackTexture(texture, view, failure);

        assertEquals(List.of("view", "texture"), calls);
        assertEquals(0, failure.getSuppressed().length);
    }

    @Test
    void textureRollbackPreservesBothCleanupFailuresInOrder() {
        var calls = new ArrayList<String>();
        var failure = new IllegalStateException("injected sampler setup failure");
        var viewFailure = new AssertionError("injected view close failure");
        var textureFailure = new UnsupportedOperationException("injected texture close failure");
        var view = closeProbe(GpuTextureView.class, () -> {
            calls.add("view");
            throw viewFailure;
        });
        var texture = closeProbe(GpuTexture.class, () -> {
            calls.add("texture");
            throw textureFailure;
        });

        ReadOnlyTableArena.rollbackTexture(texture, view, failure);

        assertEquals(List.of("view", "texture"), calls);
        assertArrayEquals(new Throwable[]{viewFailure, textureFailure}, failure.getSuppressed());
    }

    @Test
    void textureRollbackWithoutViewPreservesCreationFailure() {
        var failure = new IllegalStateException("injected view creation failure");
        var cleanupFailure = new IllegalStateException("injected texture close failure");
        var calls = new ArrayList<String>();
        var texture = closeProbe(GpuTexture.class, () -> {
            calls.add("texture");
            throw cleanupFailure;
        });

        ReadOnlyTableArena.rollbackTexture(texture, null, failure);

        assertEquals(List.of("texture"), calls);
        assertArrayEquals(new Throwable[]{cleanupFailure}, failure.getSuppressed());
    }

    @Test
    void textureRollbackDoesNotSelfSuppressOrSkipTextureClose() {
        var failure = new IllegalStateException("shared failure instance");
        var calls = new ArrayList<String>();
        var view = closeProbe(GpuTextureView.class, () -> {
            calls.add("view");
            throw failure;
        });
        var texture = closeProbe(GpuTexture.class, () -> calls.add("texture"));

        ReadOnlyTableArena.rollbackTexture(texture, view, failure);

        assertEquals(List.of("view", "texture"), calls);
        assertEquals(0, failure.getSuppressed().length);
    }

    @Test
    void closedFenceDoesNotPublishPagesOrInvalidateSlices() {
        var storage = new Storage();
        var gpu = new TestFence(true, false);
        var closed = gpu.wrap();
        closed.release();
        try (var arena = new ReadOnlyTableArena()) {
            var first = arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(PAGE_BYTES));
            var second = arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(PAGE_BYTES));
            // Each full allocation consumes one page; the same GPU submission covers both.
            assertEquals(2, arena.activePages());
            assertThrows(IllegalStateException.class, () -> arena.seal(closed));
            assertEquals(2, arena.activePages());
            assertEquals(0, arena.retiredPages());
            first.requireBackend(storage.backend);
            second.requireBackend(storage.backend);
            var valid = new TestFence(true, false);
            seal(arena, valid);
            assertEquals(0, arena.activePages());
            assertEquals(2, arena.retiredPages());
            assertThrows(IllegalStateException.class, () -> first.requireBackend(storage.backend));
            assertThrows(IllegalStateException.class, () -> second.requireBackend(storage.backend));
            arena.reclaim(2);
            assertEquals(0, arena.retiredPages());
            assertEquals(2L * PAGE_BYTES, arena.idleBytes());
            assertEquals(1, valid.polls);
            assertEquals(1, valid.closes);
        }
        assertEquals(2, storage.closes);
    }

    @Test
    void insufficientFenceReferenceCapacityCannotPartiallyRetireFrame() {
        var storage = new Storage();
        var gpu = new TestFence(true, false);
        var saturated = gpu.wrap();
        // Model a nearly exhausted count using a pure Java fake; no native handle is allocated.
        saturated.retain(Integer.MAX_VALUE - 2);
        try (var arena = new ReadOnlyTableArena()) {
            var first = arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(PAGE_BYTES));
            var second = arena.upload(storage.backend, ReadOnlyTableArena.Preference.AUTO, words(PAGE_BYTES));
            assertEquals(2, arena.activePages());
            assertThrows(ArithmeticException.class, () -> arena.seal(saturated));
            assertEquals(2, arena.activePages());
            assertEquals(0, arena.retiredPages());
            assertEquals(2L * PAGE_BYTES, arena.memorySnapshot().storage().activeReservedBytes());
            first.requireBackend(storage.backend);
            second.requireBackend(storage.backend);
            // The one remaining reference can still be acquired; overflow did not mutate the count.
            assertSame(saturated, saturated.retain());
            assertThrows(ArithmeticException.class, saturated::retain);
            saturated.release();
            var valid = new TestFence(true, false);
            seal(arena, valid);
            arena.reclaim(2);
            assertEquals(0, arena.activePages());
            assertEquals(0, arena.retiredPages());
            assertEquals(2L * PAGE_BYTES, arena.idleBytes());
            assertEquals(1, valid.closes);
        }
        assertEquals(2, storage.closes);
    }

    @Test
    void invalidBulkRetainDoesNotChangeExclusiveOwnership() {
        var gpu = new TestFence(true, false);
        var fence = gpu.wrap();
        assertThrows(IllegalArgumentException.class, () -> fence.retain(0));
        assertThrows(IllegalArgumentException.class, () -> fence.retain(-1));
        assertThrows(ArithmeticException.class, () -> fence.retain(Integer.MAX_VALUE));
        fence.close();
        assertEquals(1, gpu.closes);
    }

    private static <T> T closeProbe(Class<T> type, Runnable close) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    if (!method.getName().equals("close")) throw new AssertionError(method);
                    close.run();
                    return null;
                }));
    }

    private static ByteBuffer words(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void seal(ReadOnlyTableArena arena, TestFence gpu) {
        var fence = gpu.wrap();
        arena.seal(fence);
        fence.release();
    }

    private static final class Storage {
        RuntimeException failure = new IllegalStateException("injected storage close failure");
        UnsupportedOperationException creationFailure;
        int allocations;
        int closes;
        boolean failClose;
        final AdvancedShaderBackend backend = (AdvancedShaderBackend) Proxy.newProxyInstance(
                AdvancedShaderBackend.class.getClassLoader(), new Class<?>[]{AdvancedShaderBackend.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "readOnlyTableLimits" -> new ReadOnlyTableLimits(16 * 1024 * 1024, 16, 0);
                    case "createStorageBuffer" -> {
                        allocations++;
                        if (creationFailure != null) throw creationFailure;
                        var descriptor = (StorageBufferDescriptor) args[0];
                        yield new RhiStorageBuffer() {
                            @Override public StorageBufferDescriptor descriptor() { return descriptor; }
                            @Override public void upload(ByteBuffer source, long offset) {}
                            @Override public void close() {
                                closes++;
                                if (failClose) throw failure;
                            }
                        };
                    }
                    default -> throw new AssertionError(method);
                });
    }

    private static final class TestFence {
        RuntimeException failure = new IllegalStateException("injected fence close failure");
        final boolean failFirstClose;
        boolean completed;
        int polls;
        int closes;

        TestFence(boolean completed, boolean failFirstClose) {
            this.completed = completed;
            this.failFirstClose = failFirstClose;
        }

        Blaze3dFrameFence wrap() {
            GpuFence proxy = (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                    new Class<?>[]{GpuFence.class}, (ignored, method, args) -> switch (method.getName()) {
                        case "awaitCompletion" -> {
                            assertEquals(0L, ((Number) args[0]).longValue());
                            polls++;
                            yield completed;
                        }
                        case "close" -> {
                            if (++closes == 1 && failFirstClose) throw failure;
                            yield null;
                        }
                        default -> throw new AssertionError(method);
                    });
            return ReadOnlyTableFenceFixture.wrap(proxy);
        }
    }
}
