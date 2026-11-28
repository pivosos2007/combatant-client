/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.vapor;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

final class VaporTilesTest {
    @Test void allIndicesAndWordsRemainExact() {
        var tiles = new VaporTiles();
        for (int i = 0; i < VaporTiles.CAPACITY; i++) assertTrue(tiles.add(i, .5f, .5f, 1, 1));
        for (int t = 0; t < VaporTiles.COLUMNS * VaporTiles.ROWS; t++) {
            for (int w = 0; w < VaporTiles.WORDS; w++) assertEquals(65535, tiles.word(t, w));
        }
        tiles.clear();
        assertEquals(0, tiles.word(0, 0));
        assertFalse(tiles.add(0, -2, .5f, .1f, .1f));
        assertFalse(tiles.add(0, Float.NaN, .5f, .1f, .1f));
    }

    @Test void coverageDoesNotLoseCandidatesAtTileBoundaries() {
        var tiles = new VaporTiles();
        var random = new Random(47);
        for (int i = 0; i < 10000; i++) {
            tiles.clear();
            int index = random.nextInt(VaporTiles.CAPACITY);
            float x = random.nextFloat(), y = random.nextFloat();
            float ex = .001f + random.nextFloat() * .5f, ey = .001f + random.nextFloat() * .5f;
            assertTrue(tiles.add(index, x, y, ex, ey));
            float u = Math.max(0, Math.min(1, x + (random.nextFloat() * 2 - 1) * ex));
            float v = Math.max(0, Math.min(1, y + (random.nextFloat() * 2 - 1) * ey));
            int column = Math.min(VaporTiles.COLUMNS - 1, (int) (u * VaporTiles.COLUMNS));
            int row = Math.min(VaporTiles.ROWS - 1, (int) (v * VaporTiles.ROWS));
            assertEquals(1 << (index % 16), tiles.word(row * VaporTiles.COLUMNS + column, index / 16));
        }
    }
}
