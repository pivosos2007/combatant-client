/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiMaterialInteractionStateTest {
    @Test
    void zeroTimestampFirstSampleIsNotRepeated() {
        var state = new UiMaterialInteractionState();
        var first = state.sample(0.5f, 0.5f, false, 0, 0, 100, 100, 0.5f, 1f, 0L);
        assertEquals(0.85f, first.open(), 0.0001f);
        var second = state.sample(0.5f, 0.5f, false, 0, 0, 100, 100, 0.5f, 1f, 16_000_000L);
        assertTrue(second.open() < 0.84f);
    }
}
