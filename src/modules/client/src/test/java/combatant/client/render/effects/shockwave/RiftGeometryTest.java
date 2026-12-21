/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RiftGeometryTest {
    @Test
    void envelopeAndBranchesRemainFiniteAndBounded() {
        assertEquals(0f, RiftGeometry.envelope(0));
        assertEquals(1f, RiftGeometry.envelope(0.12f), 1e-6f);
        assertEquals(1f, RiftGeometry.envelope(0.92f), 1e-6f);
        assertEquals(0f, RiftGeometry.envelope(1));
        float[] path = new float[32];
        for (float radius : new float[]{0.375f, 0.75f, 2.25f}) {
            for (float chaos : new float[]{0.3f, 1, 2}) {
                for (int step = 0; step <= 100; step++) {
                    float progress = step / 100f;
                    for (int branch = 0; branch < 16; branch++) {
                        RiftGeometry.sample(radius, chaos, 2.7f, branch, 16, progress, progress * 1.95f, path);
                        for (float v : path) assertTrue(Float.isFinite(v));
                        assertTrue(path[26] >= 0.6499f && path[26] <= 1.3501f);
                        assertTrue(path[31] >= 0 && path[31] <= 1);
                        for (int point = 0; point <= RiftGeometry.SEGMENTS; point++) {
                            float x = path[point * 2], z = path[point * 2 + 1];
                            assertTrue(Math.hypot(x - path[28], z - path[29]) <= path[30] + 1e-5);
                            assertTrue(Math.hypot(x, z) <= RiftGeometry.extent(radius, chaos, 0.5f));
                        }
                    }
                }
            }
        }
    }

    @Test
    void branchGeometryIsDeterministicAndContinuousAtTurnaround() {
        float[] a = new float[32], b = new float[32];
        for (int i = 0; i < 16; i++) {
            RiftGeometry.sample(1, 1, 3, i, 16, 0.52f, 1, a);
            RiftGeometry.sample(1, 1, 3, i, 16, 0.52f, 1, b);
            assertArrayEquals(a, b, 0f);
            RiftGeometry.sample(1, 1, 3, i, 16, 0.51999f, 1, b);
            for (int k = 0; k < 26; k++) assertEquals(a[k], b[k], 0.002f);
        }
    }
}
