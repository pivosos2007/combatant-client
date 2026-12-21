/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndexedIndirectRangeTest {
    private static final Std430StructLayout WORD = Std430StructLayout.builder()
            .member("word", Std430Type.UINT).build();

    private static StorageBufferDescriptor buffer(int words, boolean indirect) {
        return new StorageBufferDescriptor("test", WORD, words, StorageAccess.READ_ONLY, indirect);
    }

    @Test
    void finalRecordNeedsNoTrailingStridePadding() {
        var descriptor = buffer(15, true); // 60 bytes
        assertTrue(IndexedIndirectRange.fits(descriptor, 0, 2, 40));
        assertFalse(IndexedIndirectRange.fits(descriptor, 4, 2, 40));
        assertTrue(IndexedIndirectRange.fits(descriptor, 40, 1, 64));
        assertFalse(IndexedIndirectRange.fits(descriptor, 44, 1, 20));
    }

    @Test
    void rejectsMissingUsageAndInvalidShape() {
        assertFalse(IndexedIndirectRange.fits(buffer(15, false), 0, 1, 20));
        var descriptor = buffer(15, true);
        assertFalse(IndexedIndirectRange.fits(descriptor, -4, 1, 20));
        assertFalse(IndexedIndirectRange.fits(descriptor, 2, 1, 20));
        assertFalse(IndexedIndirectRange.fits(descriptor, 0, 0, 20));
        assertFalse(IndexedIndirectRange.fits(descriptor, 0, 1, 16));
        assertFalse(IndexedIndirectRange.fits(descriptor, 0, 1, 22));
        assertFalse(IndexedIndirectRange.fits(buffer(4, true), 0, 1, 20));
    }

    @Test
    void rejectsOverflowAndOversizedRanges() {
        var descriptor = buffer(15, true);
        assertFalse(IndexedIndirectRange.fits(descriptor, Long.MAX_VALUE - 3, 2, 20));
        assertFalse(IndexedIndirectRange.fits(descriptor, 0, Integer.MAX_VALUE, Integer.MAX_VALUE - 3));
        assertFalse(IndexedIndirectRange.fits(descriptor, Long.MAX_VALUE - 3, 1, 20));
    }
}
