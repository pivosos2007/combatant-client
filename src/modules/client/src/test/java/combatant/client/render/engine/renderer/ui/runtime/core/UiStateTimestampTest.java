/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiStateTimestampTest {
    @Test
    void ripplePresenceSurvivesZeroTimestamp() {
        var state = new UiState();
        state.beginRipple(1f, 2f, 0L);
        assertTrue(state.rippleActive());
        assertFalse(state.rippleReleased());
        state.endRipple(5L);
        assertTrue(state.rippleReleased());
        assertEquals(5L, state.rippleReleaseNanos());
        state.endRipple(9L);
        assertEquals(5L, state.rippleReleaseNanos());
    }

    @Test
    void scrollPresenceFlagsDistinguishZeroTimestamps() {
        var state = new UiState();
        assertFalse(state.hasScrollTick());
        assertFalse(state.hasScrollInteraction());
        state.setLastScrollTickNanos(0L);
        assertTrue(state.hasScrollTick());
        assertEquals(0L, state.lastScrollTickNanos());
        state.clearScrollTick();
        assertFalse(state.hasScrollTick());
        assertEquals(0L, state.lastScrollTickNanos());
        state.markScrollInteraction(0L);
        assertTrue(state.hasScrollInteraction());
        assertEquals(0L, state.lastScrollInteractionNanos());
    }
}
