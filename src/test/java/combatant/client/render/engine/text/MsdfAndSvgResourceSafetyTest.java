/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import combatant.client.render.engine.svg.SvgMsdfRegistry;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class MsdfAndSvgResourceSafetyTest {
    @Test
    void checkedRgbaBufferBytesValidatesDimensionsAndOverflow() {
        assertEquals(4 * 64 * 32, MsdfFont.checkedRgbaBufferBytes(64, 32));
        assertThrows(IllegalArgumentException.class, () -> MsdfFont.checkedRgbaBufferBytes(0, 32));
        assertThrows(IllegalArgumentException.class, () -> MsdfFont.checkedRgbaBufferBytes(64, -1));
        assertThrows(IllegalArgumentException.class, () -> MsdfFont.checkedRgbaBufferBytes(1 << 16, 1 << 16));
    }

    @Test
    void svgClearCacheIsIdempotentWhenEmptyOrRepeated() {
        assertDoesNotThrow(() -> {
            SvgMsdfRegistry.clearCache();
            SvgMsdfRegistry.clearCache();
        });
    }
}
