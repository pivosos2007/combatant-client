/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.GpuFence;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.MeshOwnership;
import combatant.client.render.engine.rhi.RhiStats;
import combatant.client.render.engine.rhi.upload.ReadOnlyTableFenceFixture;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class Blaze3dMeshArenaUploadFailureTest {
    @Test
    void vertexUploadFailureClearsPendingIndicesAndRejectsAffectedHandles() {
        var vertexBuffer = new FakeBuffer(256);
        var indexBuffer = new FakeBuffer(256);
        try (var arena = new Blaze3dMeshArena("failure-test", 256, 256, false, false,
                new RhiStats(), vertexBuffer, indexBuffer)) {
            Blaze3dMeshAllocation allocation = arena.allocate(16, 12, 4);
            arena.writeAllocation(allocation.vertexOffsetBytes(), 16, bytes(16, 1),
                    allocation.indexOffsetBytes(), 12, bytes(12, 2));
            GpuMeshHandle handle = GpuMeshHandle.arena(arena.vertexBuffer(), arena.indexBuffer(),
                    allocation.vertexOffsetBytes(), 16, 4, allocation.baseVertex(),
                    allocation.indexOffsetBytes(), 12, 3, MeshOwnership.BACKEND_FRAME, arena.uploadValidity());
            assertDoesNotThrow(() -> handle.validateForDraw("before failure"));
            assertTrue(arena.uploadValidity().isValid());

            var vertexFailure = new IllegalStateException("vertex upload failed");
            List<Integer> indexOffsets = new ArrayList<>();
            var encoder = encoder(slice -> {
                if (slice.buffer() == vertexBuffer) throw vertexFailure;
                indexOffsets.add((int) slice.offset());
            });
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> arena.flushStagedUploads(encoder));
            assertSame(vertexFailure, thrown);
            assertEquals(List.of(0), indexOffsets);
            assertFalse(arena.uploadValidity().isValid());
            IllegalStateException invalid = assertThrows(IllegalStateException.class,
                    () -> handle.validateForDraw("after failure"));
            assertTrue(invalid.getMessage().contains("invalidated"));
            assertFalse(arena.canAllocate(16, 12, 4));
            assertThrows(IllegalStateException.class, () -> arena.allocate(16, 12, 4));
            assertDoesNotThrow(() -> arena.flushStagedUploads(encoder));
            assertEquals(1, indexOffsets.size());

            var gpu = new TestFence();
            gpu.completed = true;
            Blaze3dFrameFence fence = gpu.wrap();
            arena.retire(fence);
            assertTrue(arena.reclaimIfComplete());
            assertEquals(1, gpu.closes);
            assertTrue(arena.uploadValidity().isValid());
            assertDoesNotThrow(() -> arena.allocate(16, 12, 4));
        }
    }

    @Test
    void indexFailureStillClearsVertexStagingAndPreservesFirstFailure() {
        var vertexBuffer = new FakeBuffer(256);
        var indexBuffer = new FakeBuffer(256);
        try (var arena = new Blaze3dMeshArena("failure-test", 256, 256, false, false,
                new RhiStats(), vertexBuffer, indexBuffer)) {
            arena.writeAllocation(0, 16, bytes(16, 1), 0, 12, bytes(12, 2));
            var vertexFailure = new IllegalStateException("vertex failure");
            var indexFailure = new IllegalStateException("index failure");
            var calls = new AtomicInteger();
            var encoder = encoder(slice -> {
                calls.incrementAndGet();
                if (slice.buffer() == vertexBuffer) throw vertexFailure;
                throw indexFailure;
            });
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> arena.flushStagedUploads(encoder));
            assertSame(vertexFailure, thrown);
            assertArrayEquals(new Throwable[]{indexFailure}, thrown.getSuppressed());
            assertEquals(2, calls.get());
            assertFalse(arena.uploadValidity().isValid());
            assertDoesNotThrow(() -> arena.flushStagedUploads(encoder));
            assertEquals(2, calls.get());
        }
    }

    @Test
    void mappingCloseFailureAttemptsBothMappingsAndInvalidatesArena() throws Exception {
        var vertexBuffer = new FakeBuffer(256);
        var indexBuffer = new FakeBuffer(256);
        var arena = new Blaze3dMeshArena("mapping-failure-test", 256, 256, false, true,
                new RhiStats(), vertexBuffer, indexBuffer);
        var vertexClose = new AtomicInteger();
        var indexClose = new AtomicInteger();
        var vertexFailure = new IllegalStateException("vertex mapping close failed");
        var indexFailure = new IllegalStateException("index mapping close failed");
        setField(arena, "vertexMapping", new GpuBufferSlice.MappedView(vertexBuffer.slice(),
                ByteBuffer.allocate(0), () -> {
                    vertexClose.incrementAndGet();
                    throw vertexFailure;
                }));
        setField(arena, "indexMapping", new GpuBufferSlice.MappedView(indexBuffer.slice(),
                ByteBuffer.allocate(0), () -> {
                    indexClose.incrementAndGet();
                    throw indexFailure;
                }));
        IllegalStateException thrown = assertThrows(IllegalStateException.class, arena::closeMappings);
        assertSame(vertexFailure, thrown);
        assertArrayEquals(new Throwable[]{indexFailure}, thrown.getSuppressed());
        assertEquals(1, vertexClose.get());
        assertEquals(1, indexClose.get());
        assertFalse(arena.uploadValidity().isValid());
        assertDoesNotThrow(arena::closeMappings);
        assertEquals(1, vertexClose.get());
        arena.close();
    }

    @Test
    void failedFinalFenceReleaseRetriesCleanupWithoutPollingZeroReferenceWrapper() {
        var vertexBuffer = new FakeBuffer(256);
        var indexBuffer = new FakeBuffer(256);
        try (var arena = new Blaze3dMeshArena("retry-fence-test", 256, 256, false, false,
                new RhiStats(), vertexBuffer, indexBuffer)) {
            arena.allocate(16, 12, 4);
            var gpu = new TestFence();
            gpu.completed = true;
            gpu.failFirstClose = true;
            gpu.failure = new IllegalStateException("injected fence close failure");
            Blaze3dFrameFence fence = gpu.wrap();
            arena.retire(fence);
            assertSame(gpu.failure, assertThrows(IllegalStateException.class, arena::reclaimIfComplete));
            assertEquals(1, gpu.polls);
            assertEquals(1, gpu.closes);
            assertTrue(arena.reclaimIfComplete());
            assertEquals(1, gpu.polls, "retry must not poll a zero-reference fence wrapper");
            assertEquals(2, gpu.closes);
            assertDoesNotThrow(() -> arena.allocate(16, 12, 4));
        }
    }

    @Test
    void closeKeepsFailedFenceForRetryAndStillClosesBuffers() {
        var vertexBuffer = new FakeBuffer(256);
        var indexBuffer = new FakeBuffer(256);
        var arena = new Blaze3dMeshArena("close-fence-test", 256, 256, false, false,
                new RhiStats(), vertexBuffer, indexBuffer);
        arena.allocate(16, 12, 4);
        var gpu = new TestFence();
        gpu.completed = true;
        gpu.failFirstClose = true;
        gpu.failure = new IllegalStateException("injected fence close failure");
        arena.retire(gpu.wrap());
        arena.close();
        assertTrue(vertexBuffer.isClosed());
        assertTrue(indexBuffer.isClosed());
        assertEquals(1, gpu.closes);
        arena.close();
        assertEquals(2, gpu.closes);
        assertEquals(1, vertexBuffer.closes);
        assertEquals(1, indexBuffer.closes);
    }

    private static CommandEncoder encoder(java.util.function.Consumer<GpuBufferSlice> write) {
        return (CommandEncoder) Proxy.newProxyInstance(CommandEncoder.class.getClassLoader(),
                new Class<?>[]{CommandEncoder.class}, (ignored, method, args) -> {
                    if (method.getName().equals("writeToBuffer")) {
                        write.accept((GpuBufferSlice) args[0]);
                        return null;
                    }
                    throw new AssertionError(method);
                });
    }

    private static ByteBuffer bytes(int size, int value) {
        ByteBuffer buffer = ByteBuffer.allocate(size);
        for (int i = 0; i < size; i++) buffer.put((byte) value);
        buffer.flip();
        return buffer;
    }

    private static void setField(Object owner, String name, Object value) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }

    private static final class FakeBuffer implements GpuBuffer {
        private final long size;
        private boolean closed;
        private int closes;

        FakeBuffer(long size) {
            this.size = size;
        }

        @Override public long size() { return size; }
        @Override public int usage() { return 0; }
        @Override public boolean isClosed() { return closed; }

        @Override
        public GpuBufferSlice.MappedView map(long offset, long length, boolean read, boolean write) {
            throw new AssertionError("Unexpected mapping");
        }

        @Override
        public void close() {
            closes++;
            closed = true;
        }
    }

    private static final class TestFence {
        boolean completed;
        int closes;
        int polls;
        boolean failFirstClose;
        IllegalStateException failure;

        Blaze3dFrameFence wrap() {
            GpuFence proxy = (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                    new Class<?>[]{GpuFence.class}, (ignored, method, args) -> switch (method.getName()) {
                        case "awaitCompletion" -> {
                            polls++;
                            yield completed;
                        }
                        case "close" -> {
                            closes++;
                            if (failFirstClose && closes == 1) throw failure;
                            yield null;
                        }
                        default -> throw new AssertionError(method);
                    });
            return ReadOnlyTableFenceFixture.wrap(proxy);
        }
    }
}
