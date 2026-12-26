/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/** Logical byte-range contract for native indexed indirect command records. */
final class IndexedIndirectRange {
    private static final int RECORD_BYTES = 20;

    private IndexedIndirectRange() {}

    /**
     * Checks indirect usage, four-byte alignment and the range through the last complete
     * record. No padding after the last record is required. Multiplication is safe for
     * positive int count and stride; the final addition is guarded against overflow.
     * No native resource or command payload is inspected.
     *
     * @param descriptor non-null storage-buffer descriptor
     * @param offset first record byte offset
     * @param count number of records
     * @param stride byte distance between records
     * @return whether the logical range is valid
     * @throws IllegalStateException if a valid-shaped range uses a runtime-sized layout
     */
    static boolean fits(StorageBufferDescriptor descriptor, long offset, int count, int stride) {
        if (!descriptor.indirectSource() || offset < 0L || (offset & 3L) != 0L
                || count < 1 || stride < RECORD_BYTES || (stride & 3) != 0) {
            return false;
        }
        long lastRecordDelta = (long) (count - 1) * stride;
        return lastRecordDelta <= Long.MAX_VALUE - offset
                && offset + lastRecordDelta <= descriptor.byteSize() - RECORD_BYTES;
    }
}
