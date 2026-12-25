/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StorageUploadRangeTest {
    private static StorageBufferDescriptor words(int count) {
        return StorageBufferDescriptor.appendOnly("test-words",
                Std430StructLayout.builder().member("word", Std430Type.UINT).build(), count);
    }

    @Test
    void acceptsWholeBufferAndFinalByte() {
        var descriptor = words(4);
        assertEquals(16L, descriptor.byteSize());
        assertDoesNotThrow(() -> descriptor.checkUploadRange(0, 16));
        assertDoesNotThrow(() -> descriptor.checkUploadRange(15, 1));
    }

    @Test
    void emptyUploadIsValidOnlyWithinOrAtEndOfCapacity() {
        var descriptor = words(4);
        assertDoesNotThrow(() -> descriptor.checkUploadRange(0, 0));
        assertDoesNotThrow(() -> descriptor.checkUploadRange(16, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> descriptor.checkUploadRange(17, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> descriptor.checkUploadRange(Long.MAX_VALUE, 0));
    }

    @Test
    void rejectsRangesThatWouldWrapSignedLongAddition() {
        var descriptor = words(4);
        assertThrows(IndexOutOfBoundsException.class, () -> descriptor.checkUploadRange(Long.MAX_VALUE, 4));
        assertThrows(IndexOutOfBoundsException.class, () -> descriptor.checkUploadRange(8, Long.MAX_VALUE));
        assertThrows(IndexOutOfBoundsException.class, () -> descriptor.checkUploadRange(15, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> descriptor.checkUploadRange(16, 1));
    }

    @Test
    void rejectsNegativeOffsetsAndLengths() {
        var descriptor = words(4);
        assertThrows(IllegalArgumentException.class, () -> descriptor.checkUploadRange(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> descriptor.checkUploadRange(0, -1));
        assertThrows(IllegalArgumentException.class, () -> descriptor.checkUploadRange(Long.MIN_VALUE, 4));
    }

    @Test
    void validatesLongLogicalCapacityWithoutAllocatingNativeStorage() {
        var descriptor = words(Integer.MAX_VALUE);
        long capacity = 4L * Integer.MAX_VALUE;
        assertEquals(capacity, descriptor.byteSize());
        assertDoesNotThrow(() -> descriptor.checkUploadRange(capacity - 4, 4));
        assertThrows(IndexOutOfBoundsException.class, () -> descriptor.checkUploadRange(capacity - 4, 5));
    }
}
