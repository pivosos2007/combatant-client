/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StorageBindingTest {
    private static final Std430StructLayout WORD = Std430StructLayout.builder()
            .member("word", Std430Type.UINT).build();

    @Test
    void nonpositiveSizeSelectsRemainingBytes() {
        var buffer = buffer(WORD, 8);
        var whole = new StorageBinding(2, buffer, 0, 0, null);
        assertEquals(2, whole.binding());
        assertSame(buffer, whole.buffer());
        assertEquals(32L, whole.size());
        assertEquals(StorageAccess.READ_ONLY, whole.access());
        assertEquals(20L, new StorageBinding(2, buffer, 12, -1, null).size());
        assertEquals(4L, new StorageBinding(2, buffer, 28, 0, null).size());
    }

    @Test
    void positiveSizeIsCappedWithoutOverflow() {
        var buffer = buffer(WORD, 8);
        var range = new StorageBinding(0, buffer, 12, Long.MAX_VALUE, StorageAccess.READ_ONLY);
        assertEquals(12L, range.offset());
        assertEquals(20L, range.size());
        assertEquals(4L, new StorageBinding(0, buffer, 12, 4, null).size());
    }

    @Test
    void negativeOffsetPreservesExistingNormalization() {
        var buffer = buffer(WORD, 8);
        var range = new StorageBinding(0, buffer, Long.MIN_VALUE, 4, StorageAccess.READ_ONLY);
        assertEquals(0L, range.offset());
        assertEquals(4L, range.size());
    }

    @Test
    void rejectsOffsetsWithNoBindableBytes() {
        var buffer = buffer(WORD, 8);
        for (long offset : new long[]{32L, 33L, Long.MAX_VALUE}) {
            for (long size : new long[]{-1L, 0L, 4L}) {
                assertThrows(IllegalArgumentException.class,
                        () -> new StorageBinding(0, buffer, offset, size, null));
            }
        }
        // The last logical byte is valid here; device alignment is a separate constraint.
        assertEquals(1L, new StorageBinding(0, buffer, 31, 4, null).size());
    }

    @Test
    void rejectsAnEmptyLayoutAndInvalidRequiredArguments() {
        var empty = buffer(Std430StructLayout.builder().build(), 1);
        assertThrows(IllegalArgumentException.class, () -> new StorageBinding(0, empty, 0, 0, null));
        var buffer = buffer(WORD, 8);
        assertThrows(IllegalArgumentException.class, () -> new StorageBinding(-1, buffer, 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageBinding(0, null, 0, 0, null));
    }

    @Test
    void appendOnlyBindingsAcceptDefaultAndExplicitReadOnlyAccess() {
        var buffer = buffer(StorageBufferDescriptor.appendOnly("table", WORD, 8));
        assertEquals(StorageAccess.READ_ONLY, new StorageBinding(0, buffer, 4, 8, null).access());
        var binding = new StorageBinding(0, buffer, 4, 8, StorageAccess.READ_ONLY);
        assertEquals(StorageAccess.READ_ONLY, binding.access());
        assertEquals(4L, binding.offset());
        assertEquals(8L, binding.size());
    }

    @Test
    void appendOnlyBindingsRejectBothWritableAccessModes() {
        var buffer = buffer(StorageBufferDescriptor.appendOnly("table", WORD, 8));
        assertThrows(IllegalArgumentException.class,
                () -> new StorageBinding(0, buffer, 0, 0, StorageAccess.WRITE_ONLY));
        assertThrows(IllegalArgumentException.class,
                () -> new StorageBinding(0, buffer, 4, 4, StorageAccess.READ_WRITE));
    }

    @Test
    void ordinaryBuffersRetainExplicitAccessSelection() {
        var buffer = buffer(WORD, 8);
        assertEquals(StorageAccess.WRITE_ONLY,
                new StorageBinding(0, buffer, 0, 0, StorageAccess.WRITE_ONLY).access());
        assertEquals(StorageAccess.READ_WRITE,
                new StorageBinding(0, buffer, 0, 0, StorageAccess.READ_WRITE).access());
    }

    private static RhiStorageBuffer buffer(Std430StructLayout layout, int capacity) {
        return buffer(new StorageBufferDescriptor("test", layout, capacity, StorageAccess.READ_ONLY, false));
    }

    /** Descriptor-only fixture: constructing a binding must not invoke native operations. */
    private static RhiStorageBuffer buffer(StorageBufferDescriptor descriptor) {
        return new RhiStorageBuffer() {
            @Override public StorageBufferDescriptor descriptor() { return descriptor; }
            @Override public void upload(ByteBuffer source, long destinationOffset) {
                throw new AssertionError("Binding construction must not upload");
            }
            @Override public void close() {
                throw new AssertionError("Binding construction must not close borrowed storage");
            }
        };
    }
}
