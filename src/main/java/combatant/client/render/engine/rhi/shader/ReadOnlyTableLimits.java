/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/** Graphics-stage read-only storage limits; zero storage range selects the sampled fallback. */
public record ReadOnlyTableLimits(long maxStorageRange, int storageOffsetAlignment, int maxTextureDimension) {
    public static final ReadOnlyTableLimits UNSUPPORTED = new ReadOnlyTableLimits(0, 4, 0);

    public ReadOnlyTableLimits {
        if (maxStorageRange < 0 || storageOffsetAlignment < 1 || maxTextureDimension < 0)
            throw new IllegalArgumentException("Invalid graphics table limits");
        // Satisfy both the device offset alignment and uint32 address alignment.
        int wordFactor = storageOffsetAlignment % 4 == 0 ? 1 : storageOffsetAlignment % 2 == 0 ? 2 : 4;
        storageOffsetAlignment = Math.multiplyExact(storageOffsetAlignment, wordFactor);
    }

    public boolean supportsStorage(int bytes) {
        return bytes > 0 && bytes <= maxStorageRange;
    }
}
