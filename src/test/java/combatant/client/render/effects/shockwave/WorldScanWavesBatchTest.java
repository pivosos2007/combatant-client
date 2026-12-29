/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.shockwave;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldScanWavesBatchTest {
    @Test
    void batchBufferIsReusedAndKeepsTheLastWavesInOrder() {
        var pass = new WorldScanWaves();
        ArrayList<WorldScanWaves.Wave> submitted = new ArrayList<>();
        for (int index = 0; index < WorldScanWaves.MAX_WAVES + 2; index++) {
            submitted.add(wave(index + 1f));
        }
        pass.replaceRequests("owner", submitted);
        submitted.clear();

        List<WorldScanWaves.Wave> first = pass.collectBatch();
        assertEquals(WorldScanWaves.MAX_WAVES, first.size());
        for (int index = 0; index < WorldScanWaves.MAX_WAVES; index++) {
            assertEquals(index + 3f, first.get(index).radius(), 0f);
        }

        pass.replaceRequests("next", List.of(wave(99f)));
        List<WorldScanWaves.Wave> second = pass.collectBatch();
        assertSame(first, second);
        assertEquals(1, second.size());
        assertEquals(99f, second.get(0).radius(), 0f);
        second.clear();

        pass.replaceRequests("next", List.of());
        assertTrue(pass.collectBatch().isEmpty());
    }

    private static WorldScanWaves.Wave wave(float radius) {
        return new WorldScanWaves.Wave(Vec3.ZERO, radius, 0.5f, 0.4f, 1f,
                0xFFFFFFFF, 0xFF112233, 0f, 0f, 0f, false);
    }
}
