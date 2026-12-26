/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class OcclusionSectionTest {
    @Test
    void emptySentinelNeverReportsOpaqueCells() {
        assertTrue(OcclusionSection.EMPTY.isEmpty());
        assertEquals(0, OcclusionSection.EMPTY.opaqueCount());
        assertFalse(OcclusionSection.EMPTY.isOpaque(0, 0, 0));
        assertFalse(OcclusionSection.EMPTY.isOpaque(15, 15, 15));
    }

    @Test
    void factoryTreatsWrongSizedAndZeroBitsetsAsEmpty() {
        assertTrue(OcclusionSection.of(null).isEmpty());
        assertTrue(OcclusionSection.of(new long[2]).isEmpty());
        assertTrue(OcclusionSection.of(new long[64]).isEmpty());
    }

    @Test
    void bitLayoutMatchesDocumentedRowMajorOrder() {
        long[] words = new long[64];
        int bit = OcclusionSection.bitIndex(3, 5, 7);
        assertEquals(3 | (7 << 4) | (5 << 8), bit);
        words[bit >>> 6] |= 1L << (bit & 63);
        OcclusionSection section = OcclusionSection.of(words);

        assertFalse(section.isEmpty());
        assertEquals(1, section.opaqueCount());
        assertTrue(section.isOpaque(3, 5, 7));
        assertFalse(section.isOpaque(7, 5, 3));
        assertFalse(section.isOpaque(-1, 5, 7));
        assertFalse(section.isOpaque(16, 5, 7));
    }

    @Test
    void brickMasksGroupCellsIntoFullAndMixedBricks() {
        long[] words = new long[64];
        for (int y = 4; y < 8; y++) {
            for (int z = 4; z < 8; z++) {
                for (int x = 4; x < 8; x++) {
                    int bit = OcclusionSection.bitIndex(x, y, z);
                    words[bit >>> 6] |= 1L << (bit & 63);
                }
            }
        }
        int extra = OcclusionSection.bitIndex(0, 0, 15);
        words[extra >>> 6] |= 1L << (extra & 63);
        OcclusionSection section = OcclusionSection.of(words);

        // Local brick (1,1,1) is index 1 | 4 | 16 = 21; cell (0,0,15) is brick (0,0,3) = 12,
        // local cell (0,0,3) = bit 12.
        assertEquals(-1L, section.brickMask(21));
        assertEquals(1L << 12, section.brickMask(12));
        assertEquals(0L, section.brickMask(0));
        assertEquals(1L << 21, section.fullBrickMask());
        assertEquals(65, section.opaqueCount());
        assertEquals(0L, OcclusionSection.EMPTY.brickMask(0));
    }

    @Test
    void multipleCellsAcrossWordsAreIndependent() {
        long[] words = new long[64];
        int[] points = {OcclusionSection.bitIndex(0, 0, 0), OcclusionSection.bitIndex(15, 15, 15),
                OcclusionSection.bitIndex(8, 4, 12)};
        for (int bit : points) words[bit >>> 6] |= 1L << (bit & 63);
        OcclusionSection section = OcclusionSection.of(words);
        assertEquals(3, section.opaqueCount());
        assertTrue(section.isOpaque(0, 0, 0));
        assertTrue(section.isOpaque(15, 15, 15));
        assertTrue(section.isOpaque(8, 4, 12));
        assertFalse(section.isOpaque(8, 4, 13));
    }
}
