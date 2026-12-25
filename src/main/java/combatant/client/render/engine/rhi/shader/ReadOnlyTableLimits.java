/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * Limits relevant to graphics-stage read-only word tables. A zero storage range excludes
 * the storage transport; a zero texture dimension excludes sampled table allocation.
 * Positive limits are necessary, not sufficient, for a successful allocation.
 *
 * @param maxStorageRange maximum shader-visible storage binding size in bytes
 * @param storageOffsetAlignment required storage binding byte alignment, normalized to a multiple of four
 * @param maxTextureDimension maximum sampled-table texture dimension in texels
 */
public record ReadOnlyTableLimits(long maxStorageRange, int storageOffsetAlignment, int maxTextureDimension) {
    /** Limits for an implementation exposing neither table transport. */
    public static final ReadOnlyTableLimits UNSUPPORTED = new ReadOnlyTableLimits(0, 4, 0);

    /**
     * Normalizes the supplied alignment to the least common multiple of the device
     * alignment and the four-byte table word size.
     *
     * @throws IllegalArgumentException if either limit is negative or the alignment is not positive
     * @throws ArithmeticException if the normalized alignment exceeds the signed integer range
     */
    public ReadOnlyTableLimits {
        if (maxStorageRange < 0 || storageOffsetAlignment < 1 || maxTextureDimension < 0)
            throw new IllegalArgumentException("Invalid graphics table limits");
        // Satisfy both the device offset alignment and uint32 address alignment.
        int wordFactor = storageOffsetAlignment % 4 == 0 ? 1 : storageOffsetAlignment % 2 == 0 ? 2 : 4;
        storageOffsetAlignment = Math.multiplyExact(storageOffsetAlignment, wordFactor);
    }

    /**
     * Checks the size against the reported range; does not validate alignment, word
     * encoding, shader binding limits, or allocation availability.
     *
     * @param bytes requested logical table size in bytes
     * @return whether the size is positive and fits the reported storage range
     */
    public boolean supportsStorage(int bytes) {
        return bytes > 0 && bytes <= maxStorageRange;
    }
}
