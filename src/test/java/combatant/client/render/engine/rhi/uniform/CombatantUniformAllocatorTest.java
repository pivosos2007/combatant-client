/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.uniform;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class CombatantUniformAllocatorTest {
    @Test
    void computeInitialCapacityAlignsAndRoundsToPowerOfTwo() {
        int small = CombatantUniformAllocator.computeInitialCapacity(64, 1, 64);
        assertEquals(1024 * 1024, small);

        // Request > DEFAULT_CAPACITY_BYTES (1 MiB) and check alignment + power-of-two growth
        int larger = CombatantUniformAllocator.computeInitialCapacity(256, 5000, 256);
        assertEquals(2 * 1024 * 1024, larger);
    }

    @Test
    void computeGrownCapacityDoublesAndAligns() {
        int grown = CombatantUniformAllocator.computeGrownCapacity(1024 * 1024, 1024 * 1000, 32 * 1024, 256);
        assertEquals(2 * 1024 * 1024, grown);

        int hugeJump = CombatantUniformAllocator.computeGrownCapacity(1024, 0, 5_000_000, 256);
        assertEquals(8 * 1024 * 1024, hugeJump);
    }

    @Test
    void capacityCalculationsRejectIntOverflow() {
        assertThrows(IllegalStateException.class,
                () -> CombatantUniformAllocator.computeInitialCapacity(1 << 20, 2048, 256));
        assertThrows(IllegalStateException.class,
                () -> CombatantUniformAllocator.computeGrownCapacity(
                        CombatantUniformAllocator.MAX_RING_CAPACITY_BYTES,
                        CombatantUniformAllocator.MAX_RING_CAPACITY_BYTES - 128,
                        256,
                        256));
        assertThrows(IllegalStateException.class,
                () -> CombatantUniformAllocator.alignUp(Integer.MAX_VALUE, 256));
    }

    @Test
    void writeAndWriteCachedValidateStd140SizeAndWriter() {
        try (CombatantUniformAllocator allocator = new CombatantUniformAllocator()) {
            assertThrows(IllegalArgumentException.class,
                    () -> allocator.write("bad", 0, 1, buf -> {}));
            assertThrows(IllegalArgumentException.class,
                    () -> allocator.write("bad", -16, 1, buf -> {}));
            assertThrows(IllegalArgumentException.class,
                    () -> allocator.write("bad", 64, 1, null));

            assertThrows(IllegalArgumentException.class,
                    () -> allocator.writeCached("bad", 0, 1, 2, false, buf -> {}));
            assertThrows(IllegalArgumentException.class,
                    () -> allocator.writeCached("bad", 64, 1, 2, false, null));
            assertThrows(IllegalArgumentException.class,
                    () -> allocator.writeCached(" ", 64, 1, 2, false, buf -> {}));
        }
    }

    @Test
    void closeResetsStateAndIsIdempotentWithoutGpuDevice() {
        CombatantUniformAllocator allocator = new CombatantUniformAllocator();
        allocator.beginFrame(42L);
        allocator.close();
        allocator.onFramePresented();
        allocator.close();
        assertEquals(42L, allocator.frameId());
        assertFalse(allocator.hasCurrent("missing"));
        assertEquals(0L, allocator.statsSnapshot().ringCapacityBytes());
    }
}
