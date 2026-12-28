/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

final class OcclusionWorldTest {
    @Test
    void missingSectionsAreUnknownAndEmptySectionsAreTransparent() {
        Long2ObjectOpenHashMap<OcclusionSection> sections = new Long2ObjectOpenHashMap<>();
        sections.put(OcclusionWorld.sectionKey(0, 0, 0), OcclusionSection.EMPTY);
        OcclusionWorld world = new OcclusionWorld(7L, sections);

        assertEquals(7L, world.generation());
        assertEquals(1, world.sectionCount());
        assertSame(OcclusionSection.EMPTY, world.section(0, 0, 0));
        assertNull(world.section(1, 0, 0));
        assertEquals(OcclusionWorld.CellState.TRANSPARENT, world.stateAt(4, 5, 6));
        assertEquals(OcclusionWorld.CellState.UNKNOWN, world.stateAt(16, 5, 6));
    }

    @Test
    void negativeWorldCoordinatesMapToSignedSectionsAndLocalCells() {
        long[] words = new long[64];
        int bit = OcclusionSection.bitIndex(15, 15, 15);
        words[bit >>> 6] |= 1L << (bit & 63);
        Long2ObjectOpenHashMap<OcclusionSection> sections = new Long2ObjectOpenHashMap<>();
        sections.put(OcclusionWorld.sectionKey(-1, -1, -1), OcclusionSection.of(words));
        OcclusionWorld world = new OcclusionWorld(1L, sections);

        assertEquals(OcclusionWorld.CellState.OPAQUE, world.stateAt(-1, -1, -1));
        assertEquals(OcclusionWorld.CellState.TRANSPARENT, world.stateAt(-16, -16, -16));
        assertEquals(OcclusionWorld.CellState.UNKNOWN, world.stateAt(0, 0, 0));
    }

    @Test
    void brickQueriesMapSectionLocalBricksAndMissingSections() {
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
        Long2ObjectOpenHashMap<OcclusionSection> sections = new Long2ObjectOpenHashMap<>();
        long[] negativeWords = new long[64];
        negativeWords[63] = Long.MIN_VALUE;
        sections.put(OcclusionWorld.sectionKey(0, 0, 0), OcclusionSection.of(words));
        sections.put(OcclusionWorld.sectionKey(-1, -1, -1), OcclusionSection.of(negativeWords));
        OcclusionWorld world = new OcclusionWorld(3L, sections);

        assertEquals(OcclusionWorld.BrickState.FULL, world.brickState(1, 1, 1));
        assertEquals(OcclusionWorld.BrickState.MIXED, world.brickState(0, 0, 3));
        assertEquals(1L << 12, world.brickMask(0, 0, 3));
        assertEquals(OcclusionWorld.BrickState.EMPTY, world.brickState(2, 0, 0));
        assertEquals(0L, world.brickMask(2, 0, 0));
        assertEquals(OcclusionWorld.BrickState.UNKNOWN, world.brickState(4, 0, 0));
        assertEquals(0L, world.brickMask(4, 0, 0));

        // World block (-1,-1,-1) is the last cell of brick (-1,-1,-1).
        assertEquals(OcclusionWorld.BrickState.MIXED, world.brickState(-1, -1, -1));
        assertEquals(Long.MIN_VALUE, world.brickMask(-1, -1, -1));
    }

    @Test
    void sectionKeysStayDistinctAcrossNegativeAndPositiveCoordinates() {
        assertEquals(OcclusionWorld.sectionKey(2, 3, 4), OcclusionWorld.sectionKey(2, 3, 4));
        assertEquals(false, OcclusionWorld.sectionKey(2, 3, 4) == OcclusionWorld.sectionKey(-2, 3, 4));
        assertEquals(false, OcclusionWorld.sectionKey(2, 3, 4) == OcclusionWorld.sectionKey(2, -3, 4));
        assertEquals(false, OcclusionWorld.sectionKey(2, 3, 4) == OcclusionWorld.sectionKey(2, 3, -4));
    }
}
