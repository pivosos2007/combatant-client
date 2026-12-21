/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.MeshOwnership;
import combatant.client.render.engine.rhi.RhiStats;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class PersistentGpuMeshLifecycleTest {
    @Test
    void closeAttemptsBuffersAndBookkeepingIndependentlyAfterFailure() {
        var calls = new ArrayList<String>();
        var failure = new IllegalStateException("vertex close failed");
        var vertex = new FakeBuffer(64, () -> {
            calls.add("vertex");
            throw failure;
        });
        var index = new FakeBuffer(64, () -> calls.add("index"));
        var mesh = mesh(vertex, index, value -> calls.add("bookkeeping"));
        assertSame(failure, assertThrows(IllegalStateException.class, mesh::close));
        assertEquals(List.of("vertex", "index", "bookkeeping"), calls);
        assertTrue(vertex.closed);
        assertTrue(index.closed);
        assertTrue(mesh.isClosed());
        assertThrows(IllegalStateException.class, mesh::handle);
        mesh.close();
        assertEquals(List.of("vertex", "index", "bookkeeping"), calls,
                "repeat close must not replay cleanup or bookkeeping");
    }

    @Test
    void closeKeepsErrorPrimaryAndSuppressesEarlierAndLaterFailures() {
        var calls = new ArrayList<String>();
        var vertexFailure = new IllegalStateException("vertex close failed");
        var indexFailure = new AssertionError("index close fatal");
        var bookkeepingFailure = new IllegalArgumentException("bookkeeping failed");
        var vertex = new FakeBuffer(64, () -> {
            calls.add("vertex");
            throw vertexFailure;
        });
        var index = new FakeBuffer(64, () -> {
            calls.add("index");
            throw indexFailure;
        });
        var mesh = mesh(vertex, index, value -> {
            calls.add("bookkeeping");
            throw bookkeepingFailure;
        });
        assertSame(indexFailure, assertThrows(AssertionError.class, mesh::close));
        assertEquals(List.of("vertex", "index", "bookkeeping"), calls);
        assertEquals(List.of(vertexFailure, bookkeepingFailure),
                List.of(indexFailure.getSuppressed()));
    }

    @Test
    void backendCloseAttemptsEveryTrackedMeshAndClearsTracking() throws Exception {
        var closed = new ArrayList<String>();
        var firstFailure = new IllegalStateException("first close failed");
        var first = mesh(new FakeBuffer(64, () -> {
            closed.add("first-vertex");
            throw firstFailure;
        }), new FakeBuffer(64, () -> closed.add("first-index")), ignored -> {});
        var second = mesh(new FakeBuffer(64, () -> closed.add("second-vertex")),
                new FakeBuffer(64, () -> closed.add("second-index")), ignored -> {});
        var backend = new Blaze3dPersistentMeshBackend(new RhiStats());
        @SuppressWarnings("unchecked")
        var live = (java.util.Set<PersistentGpuMesh>) liveField().get(backend);
        live.add(first);
        live.add(second);

        assertSame(firstFailure, assertThrows(IllegalStateException.class, backend::close));
        assertEquals(4, closed.size());
        assertTrue(closed.containsAll(List.of("first-vertex", "first-index", "second-vertex", "second-index")));
        assertTrue(closed.indexOf("first-vertex") < closed.indexOf("first-index"));
        assertTrue(closed.indexOf("second-vertex") < closed.indexOf("second-index"));
        assertTrue(first.isClosed());
        assertTrue(second.isClosed());
        assertTrue(live.isEmpty());
        backend.close();
        assertEquals(4, closed.size());
    }

    private static PersistentGpuMesh mesh(GpuBuffer vertex, GpuBuffer index,
                                          java.util.function.Consumer<PersistentGpuMesh> onClose) {
        var handle = new GpuMeshHandle(vertex, index, 0L, 16, 4, 0, 0, 3, 12,
                IndexType.INT, MeshOwnership.PERSISTENT);
        return new PersistentGpuMesh(vertex, index, handle, onClose);
    }

    private static Field liveField() throws Exception {
        Field field = Blaze3dPersistentMeshBackend.class.getDeclaredField("live");
        field.setAccessible(true);
        return field;
    }

    private static final class FakeBuffer implements GpuBuffer {
        private final long size;
        private final Runnable close;
        private boolean closed;

        FakeBuffer(long size, Runnable close) {
            this.size = size;
            this.close = close;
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
            closed = true;
            close.run();
        }
    }
}
