/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class UiPreparedGlyphsTest {
    @Test
    void vanillaFeatureAdmissionPreservesOnlyOrdinaryCoverage() {
        assertDoesNotThrow(() -> UiPreparedGlyphs.requireFeatureContract(false, false));
        assertThrows(UnsupportedOperationException.class, () -> UiPreparedGlyphs.requireFeatureContract(true, false));
        assertThrows(UnsupportedOperationException.class, () -> UiPreparedGlyphs.requireFeatureContract(false, true));
        assertThrows(UnsupportedOperationException.class, () -> UiPreparedGlyphs.requireFeatureContract(true, true));
    }
}
