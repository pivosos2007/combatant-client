/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class StorageESPScaleTest {
    @Test
    void scaleAlphaRoundsClampsAndPreservesRgb() {
        assertEquals(0x40112233, StorageESP.Alpha.scale(0x80112233, 0.5f));
        assertEquals(0x02112233, StorageESP.Alpha.scale(0x03112233, 0.5f));
        assertEquals(0x7F112233, StorageESP.Alpha.scale(0x7F112233, 1.0f));
        assertEquals(0xFF112233, StorageESP.Alpha.scale(0xFF112233, 5.0f));
        assertEquals(0x00112233, StorageESP.Alpha.scale(0xFF112233, 0.0f));
        assertEquals(0x00112233, StorageESP.Alpha.scale(0xFF112233, -1.0f));
    }
}
