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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldExplosionWavesBatchTest {
    @Test
    void pendingShellsReuseBufferAndKeepFirstSubmittedWaves() {
        var pass = new WorldExplosionWaves();
        ArrayList<WorldExplosionWaves.Shell> submitted = new ArrayList<>();
        for (int index = 0; index < WorldExplosionWaves.MAX_WAVES + 2; index++) {
            submitted.add(shell(index + 1f));
        }
        pass.replaceRequests(submitted, true, 0.5f, 0xFF112233);
        submitted.clear();

        ArrayList<WorldExplosionWaves.Shell> first = pass.takePendingShells();
        assertEquals(WorldExplosionWaves.MAX_WAVES, first.size());
        for (int index = 0; index < WorldExplosionWaves.MAX_WAVES; index++) {
            assertEquals(index + 1f, first.get(index).radius(), 0f);
        }
        first.clear();

        pass.replaceRequests(List.of(shell(99f)), false, 0f, 0);
        ArrayList<WorldExplosionWaves.Shell> second = pass.takePendingShells();
        assertNotSame(first, second);
        assertEquals(1, second.size());
        assertEquals(99f, second.get(0).radius(), 0f);
        second.clear();

        pass.replaceRequests(List.of(), false, 0f, 0);
        ArrayList<WorldExplosionWaves.Shell> third = pass.takePendingShells();
        assertSame(first, third);
        assertTrue(third.isEmpty());

        pass.replaceRequests(List.of(shell(77f)), false, 0f, 0);
        ArrayList<WorldExplosionWaves.Shell> fourth = pass.takePendingShells();
        assertSame(second, fourth);
        assertEquals(1, fourth.size());
        assertEquals(77f, fourth.get(0).radius(), 0f);
    }

    private static WorldExplosionWaves.Shell shell(float radius) {
        return new WorldExplosionWaves.Shell(Vec3.ZERO, radius, 0.2f, 1f, 0.5f, 0f);
    }
}
