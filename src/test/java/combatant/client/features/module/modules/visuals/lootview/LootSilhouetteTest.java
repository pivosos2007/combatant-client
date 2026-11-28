/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.lootview;

import org.junit.jupiter.api.Test;
import java.util.BitSet;

import static org.junit.jupiter.api.Assertions.*;

class LootSilhouetteTest {
    @Test
    void samplesOnlyOpaqueCellsWithoutDuplicates() {
        BitSet mask = new BitSet();
        for (int y = 3; y < 24; y++) mask.set(y * LootSilhouette.GRID + 11);
        for (int density : new int[]{7, 11, 15}) {
            LootSilhouette shape = LootSilhouette.fromMask(mask, density);
            assertEquals(density, shape.size());
            BitSet sampled = new BitSet();
            for (int i = 0; i < shape.size(); i++) {
                var point = shape.point(i);
                int x = (int) Math.floor(point.x() * LootSilhouette.GRID / 0.5 + LootSilhouette.GRID / 2.0);
                int y = (int) Math.floor(LootSilhouette.GRID / 2.0 - point.z() * LootSilhouette.GRID / 0.5);
                int cell = y * LootSilhouette.GRID + x;
                assertTrue(mask.get(cell));
                assertFalse(sampled.get(cell));
                sampled.set(cell);
                assertTrue(point.height() >= 0.78f && point.height() <= 1.22f);
            }
        }
    }

    @Test
    void emptyOrSparseMasksDoNotInventGeometry() {
        BitSet mask = new BitSet();
        assertEquals(0, LootSilhouette.fromMask(mask, 15).size());
        mask.set(0);
        mask.set(100);
        assertEquals(2, LootSilhouette.fromMask(mask, 15).size());
    }

    @Test
    void easingAndNoiseRemainBoundedAndDeterministic() {
        assertEquals(0f, LootSilhouette.pulse(0f));
        assertEquals(1f, LootSilhouette.pulse(0.5f));
        assertEquals(0f, LootSilhouette.pulse(1f));
        assertEquals(0f, LootSilhouette.appearance(0f));
        assertEquals(1f, LootSilhouette.appearance(12f));
        assertEquals(1f, LootSilhouette.appearance(100f));
        for (int i = 0; i < 100; i++) {
            float n = LootSilhouette.noise(123, i, 42);
            assertEquals(n, LootSilhouette.noise(123, i, 42));
            assertTrue(n >= 0f && n < 1f);
        }
    }
}
