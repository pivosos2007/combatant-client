/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.light;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

final class ParticleLightQueryPositionTest {
    @Test
    void sameThreadReusesCursorAndFloorsLikeVanilla() {
        double[][] samples = {
                {1.2, 64.0, -0.5},
                {-0.01, -12.9, 7.999},
                {12.5, 0.0, -128.0}
        };
        BlockPos.MutableBlockPos first = ParticleLightQueryPosition.at(
                samples[0][0], samples[0][1], samples[0][2]);
        for (double[] sample : samples) {
            BlockPos.MutableBlockPos cursor = ParticleLightQueryPosition.at(sample[0], sample[1], sample[2]);
            BlockPos expected = BlockPos.containing(sample[0], sample[1], sample[2]);
            assertSame(first, cursor);
            assertEquals(expected.getX(), cursor.getX());
            assertEquals(expected.getY(), cursor.getY());
            assertEquals(expected.getZ(), cursor.getZ());
            assertEquals(expected.asLong(), cursor.asLong());
        }
    }

    @Test
    void cursorOverwritesPreviousCoordinates() {
        BlockPos.MutableBlockPos cursor = ParticleLightQueryPosition.at(10.7, 70.1, -3.2);
        assertEquals(BlockPos.asLong(10, 70, -4), cursor.asLong());
        long firstKey = cursor.asLong();
        BlockPos.MutableBlockPos second = ParticleLightQueryPosition.at(-1.0, 5.5, 2.0);
        assertSame(cursor, second);
        assertNotSame(BlockPos.asLong(10, 70, -4), second.asLong());
        assertEquals(BlockPos.asLong(-1, 5, 2), second.asLong());
        assertEquals(firstKey, BlockPos.asLong(10, 70, -4));
    }

    @Test
    void otherThreadsUseIndependentCursors() throws InterruptedException {
        BlockPos.MutableBlockPos main = ParticleLightQueryPosition.at(1.0, 2.0, 3.0);
        AtomicReference<BlockPos> other = new AtomicReference<>();
        Thread thread = new Thread(() -> other.set(ParticleLightQueryPosition.at(9.0, 8.0, 7.0)),
                "particle-light-query-test");
        thread.start();
        thread.join();
        assertNotSame(main, other.get());
        assertEquals(BlockPos.asLong(1, 2, 3), main.asLong());
        assertEquals(BlockPos.asLong(9, 8, 7), other.get().asLong());
    }
}
