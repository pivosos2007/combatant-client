/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.gl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class GlDispatchStateScratchTest {
    @Test
    void appendUniqueUnitPreservesFirstSeenOrderAndDeduplicates() {
        int[] units = new int[6];
        int count = 0;
        count = GlAdvancedShaderBackend.DispatchScratch.appendUniqueUnit(units, count, 4);
        count = GlAdvancedShaderBackend.DispatchScratch.appendUniqueUnit(units, count, 2);
        count = GlAdvancedShaderBackend.DispatchScratch.appendUniqueUnit(units, count, 4);
        count = GlAdvancedShaderBackend.DispatchScratch.appendUniqueUnit(units, count, 7);
        count = GlAdvancedShaderBackend.DispatchScratch.appendUniqueUnit(units, count, 2);
        assertEquals(3, count);
        assertArrayEquals(new int[]{4, 2, 7, 0, 0, 0}, units);
    }
}
