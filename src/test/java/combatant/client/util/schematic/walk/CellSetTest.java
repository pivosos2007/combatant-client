/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic.walk;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CellSetTest {
    @Test
    void acceptsEverySentinelAndPreservesSetSemantics() {
        CellSet cells = new CellSet();
        for (long key : new long[]{Long.MIN_VALUE, 0, Long.MAX_VALUE, -1}) {
            assertFalse(cells.test(key));
            assertTrue(cells.add(key));
            assertFalse(cells.add(key));
            assertTrue(cells.contains(key));
        }
        assertEquals(4, cells.size());
        cells.clear();
        assertTrue(cells.isEmpty());
        assertFalse(cells.contains(Long.MIN_VALUE));
        assertFalse(cells.contains(0));
        assertTrue(cells.add(Long.MIN_VALUE));
    }

    @Test
    void retainsKeysAcrossGrowthAndSupportsReuse() {
        CellSet cells = new CellSet();
        for (int i = 0; i < 2048; i++) assertTrue(cells.add((long) i << 32));
        assertEquals(2048, cells.size());
        for (int i = 0; i < 2048; i++) assertTrue(cells.contains((long) i << 32));
        cells.clear();
        for (int i = 0; i < 2048; i++) assertFalse(cells.contains((long) i << 32));
        assertTrue(cells.add(0));
        assertEquals(1, cells.size());
    }
}
