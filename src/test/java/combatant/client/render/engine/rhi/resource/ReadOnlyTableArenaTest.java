/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.rhi.shader.ReadOnlyTableLimits;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.Std430StructLayout;
import combatant.client.render.engine.rhi.shader.Std430Type;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ReadOnlyTableArenaTest {
    @Test
    void capacityIsDrivenByDemandAndHardwareLimit() {
        assertEquals(65536, ReadOnlyTableArena.grow(32, 65536, 1_000_000));
        assertEquals(524288, ReadOnlyTableArena.grow(300000, 65536, 1_000_000));
        assertEquals(1_000_000, ReadOnlyTableArena.grow(900000, 65536, 1_000_000));
        assertEquals(1024, ReadOnlyTableArena.grow(100, 65536, 1024));
        assertThrows(IllegalArgumentException.class, () -> ReadOnlyTableArena.grow(1025, 65536, 1024));
    }

    @Test
    void hardwareAndWordAlignmentsAreBothPreserved() {
        var limits = new ReadOnlyTableLimits(1000, 6, 4096);
        assertEquals(12, limits.storageOffsetAlignment());
        assertEquals(24, ReadOnlyTableArena.align(20, limits.storageOffsetAlignment()));
        assertEquals(256, ReadOnlyTableArena.align(80, 256));
        assertTrue(limits.supportsStorage(1000));
        assertFalse(limits.supportsStorage(1004));
        assertFalse(ReadOnlyTableLimits.UNSUPPORTED.supportsStorage(4));
    }

    @Test
    void appendOnlyPolicyCannotBeGpuWritableOrIndirect() {
        var layout = Std430StructLayout.builder().member("word", Std430Type.UINT).build();
        var descriptor = StorageBufferDescriptor.appendOnly("table", layout, 12345);
        assertTrue(descriptor.appendOnly());
        assertEquals(StorageAccess.READ_ONLY, descriptor.access());
        assertEquals(12345L * 4, descriptor.byteSize());
        assertFalse(new StorageBufferDescriptor("legacy", layout, 1, StorageAccess.READ_ONLY,
                false, false, false).appendOnly());
        assertThrows(IllegalArgumentException.class, () -> new StorageBufferDescriptor("bad", layout,
                1, StorageAccess.READ_WRITE, false, false, false, true));
        assertThrows(IllegalArgumentException.class, () -> new StorageBufferDescriptor("bad", layout,
                1, StorageAccess.READ_ONLY, true, false, false, true));
    }

    @Test
    void immutableEncodingReusesExactIdentityAndDoesNotPublishFailedWrites() {
        AtomicInteger uploads = new AtomicInteger();
        AtomicInteger encodes = new AtomicInteger();
        AdvancedShaderBackend backend = storageBackend(uploads);
        Object first = new String("same");
        Object second = new String("same");
        ReadOnlyTableArena.TableEncoder<Object> encoder = (key, destination) -> {
            encodes.incrementAndGet();
            destination.putInt(42);
        };
        try (ReadOnlyTableArena arena = new ReadOnlyTableArena()) {
            var a = arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, first, 4, encoder);
            assertSame(a, arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, first, 4, encoder));
            assertEquals(1, encodes.get());
            assertEquals(1, uploads.get());
            assertNotSame(a, arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, second, 4, encoder));
            assertEquals(2, uploads.get());
            assertThrows(IllegalArgumentException.class, () -> arena.uploadImmutable(
                    backend, ReadOnlyTableArena.Preference.AUTO, first, 8, encoder));
            assertThrows(IllegalArgumentException.class, () -> arena.uploadImmutable(
                    storageBackend(new AtomicInteger()), ReadOnlyTableArena.Preference.AUTO, first, 4, encoder));

            AtomicInteger attempts = new AtomicInteger();
            ReadOnlyTableArena.TableEncoder<Object> retry = (key, destination) -> {
                if (attempts.getAndIncrement() != 0) destination.putInt(7);
            };
            assertThrows(IllegalStateException.class, () -> arena.uploadImmutable(
                    backend, ReadOnlyTableArena.Preference.AUTO, first, 4, retry));
            assertEquals(2, uploads.get());
            var retried = arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, first, 4, retry);
            assertNotSame(a, retried);
            assertSame(retried, arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, first, 4, retry));
            assertEquals(3, uploads.get());
        }
    }

    @Test
    void immutableSizeContractAppliesAcrossTransportPreferences() {
        AtomicInteger uploads = new AtomicInteger();
        AtomicInteger encodes = new AtomicInteger();
        AdvancedShaderBackend backend = storageBackend(uploads);
        Object source = new Object();
        ReadOnlyTableArena.TableEncoder<Object> encoder = (key, destination) -> {
            encodes.incrementAndGet();
            destination.putInt(42);
        };
        try (ReadOnlyTableArena arena = new ReadOnlyTableArena()) {
            var storage = arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, source, 4, encoder);
            assertEquals(ReadOnlyTableArena.Transport.STORAGE_BUFFER, storage.transport());
            var mismatch = assertThrows(IllegalArgumentException.class, () -> arena.uploadImmutable(
                    backend, ReadOnlyTableArena.Preference.SAMPLED_TEXTURE, source, 8, encoder));
            assertEquals("Immutable table source changed size within a frame", mismatch.getMessage());
            // A storage slice cannot satisfy a sampled-only consumer, even at the same size.
            var unavailable = assertThrows(IllegalArgumentException.class, () -> arena.uploadImmutable(
                    backend, ReadOnlyTableArena.Preference.SAMPLED_TEXTURE, source, 4, encoder));
            assertEquals("Immutable table exceeds available transport capacity", unavailable.getMessage());
            assertSame(storage, arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, source, 4, encoder));
            assertEquals(1, encodes.get());
            assertEquals(1, uploads.get());
            assertEquals(4L, arena.storageUploadedBytes());
            assertEquals(0L, arena.sampledUploadedBytes());
        }
    }

    @Test
    void memorySnapshotDistinguishesPayloadAlignmentAndAbandonedReservations() {
        AtomicInteger uploads = new AtomicInteger();
        AtomicBoolean failNext = new AtomicBoolean(true);
        AdvancedShaderBackend backend = storageBackend(uploads, failNext);
        Object source = new Object();
        ReadOnlyTableArena.TableEncoder<Object> encoder = (key, destination) -> destination.putInt(42);
        ReadOnlyTableArena arena = new ReadOnlyTableArena();
        try (arena) {
            assertEquals(0, arena.memorySnapshot().reservedGpuBytes());
            assertThrows(IllegalStateException.class, () -> arena.uploadImmutable(
                    backend, ReadOnlyTableArena.Preference.AUTO, source, 4, encoder));
            var failed = arena.memorySnapshot();
            assertEquals(65536, failed.storage().activeReservedBytes());
            assertEquals(0, failed.storage().payloadBytes());
            assertEquals(4, failed.storage().occupiedBytes());
            assertEquals(0, failed.storageUploadedBytes());

            var slice = arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, source, 4, encoder);
            assertSame(slice, arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, source, 4, encoder));
            var live = arena.memorySnapshot();
            assertEquals(65536, live.reservedGpuBytes());
            assertEquals(65536, live.peakReservedGpuBytes());
            assertEquals(65536, live.storage().pinnedBytes());
            assertEquals(4, live.storage().payloadBytes());
            assertEquals(20, live.storage().occupiedBytes());
            assertEquals(0, live.storage().reusableBytes());
            assertEquals(0, live.sampled().reservedBytes());
            assertEquals(256, live.encodingScratchBytes());
            assertEquals(4, live.storageUploadedBytes());
            assertEquals(1, uploads.get());
        }
        var closed = arena.memorySnapshot();
        assertEquals(0, closed.reservedGpuBytes());
        assertEquals(0, closed.encodingScratchBytes());
        assertEquals(65536, closed.peakReservedGpuBytes());
    }

    @Test
    void rejectedEncoderByteOrderDoesNotPoisonNextEncoding() {
        AtomicInteger uploads = new AtomicInteger();
        var backend = storageBackend(uploads);
        try (ReadOnlyTableArena arena = new ReadOnlyTableArena()) {
            assertThrows(IllegalArgumentException.class, () -> arena.uploadImmutable(
                    backend, ReadOnlyTableArena.Preference.AUTO, new Object(), 4,
                    (key, destination) -> destination.order(java.nio.ByteOrder.BIG_ENDIAN).putInt(42)));
            assertEquals(0, uploads.get());
            arena.uploadImmutable(backend, ReadOnlyTableArena.Preference.AUTO, new Object(), 4,
                    (key, destination) -> {
                        assertEquals(java.nio.ByteOrder.LITTLE_ENDIAN, destination.order());
                        destination.putInt(42);
                    });
            assertEquals(1, uploads.get());
        }
    }

    private static AdvancedShaderBackend storageBackend(AtomicInteger uploads) {
        return storageBackend(uploads, new AtomicBoolean());
    }

    private static AdvancedShaderBackend storageBackend(AtomicInteger uploads, AtomicBoolean failNext) {
        return (AdvancedShaderBackend) Proxy.newProxyInstance(AdvancedShaderBackend.class.getClassLoader(),
                new Class<?>[]{AdvancedShaderBackend.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "readOnlyTableLimits" -> new ReadOnlyTableLimits(65536, 16, 0);
                    case "createStorageBuffer" -> new RhiStorageBuffer() {
                        private final StorageBufferDescriptor descriptor = (StorageBufferDescriptor) args[0];
                        @Override public StorageBufferDescriptor descriptor() { return descriptor; }
                        @Override public void upload(ByteBuffer source, long offset) {
                            assertEquals(4, source.remaining());
                            assertEquals(0, offset % 16);
                            if (failNext.getAndSet(false)) throw new IllegalStateException("Upload failed");
                            uploads.incrementAndGet();
                        }
                        @Override public void close() {}
                    };
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

}
