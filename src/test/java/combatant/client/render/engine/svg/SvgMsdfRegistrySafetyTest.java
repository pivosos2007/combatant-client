/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.svg;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class SvgMsdfRegistrySafetyTest {
    @Test
    void sanitizePxRangeRejectsNonFiniteAndNonPositiveValues() {
        assertEquals(4.0f, SvgMsdfRegistry.sanitizePxRange(Float.NaN));
        assertEquals(4.0f, SvgMsdfRegistry.sanitizePxRange(Float.POSITIVE_INFINITY));
        assertEquals(4.0f, SvgMsdfRegistry.sanitizePxRange(Float.NEGATIVE_INFINITY));
        assertEquals(4.0f, SvgMsdfRegistry.sanitizePxRange(0.0f));
        assertEquals(4.0f, SvgMsdfRegistry.sanitizePxRange(-2.5f));
        assertEquals(6.5f, SvgMsdfRegistry.sanitizePxRange(6.5f));
    }

    @Test
    void clearCacheIsIdempotentWhenEmptyOrRepeated() {
        assertDoesNotThrow(() -> {
            SvgMsdfRegistry.clearCache();
            SvgMsdfRegistry.clearCache();
        });
    }
}
