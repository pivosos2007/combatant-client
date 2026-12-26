/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import combatant.client.input.InputKeys;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class MainMenuNavigationTest {
    @Test
    void focusWrapsForwardAndBackwardFromAnyState() {
        assertEquals(0, CombatantMainMenuScreen.nextFocusIndex(-1, 1, 7));
        assertEquals(6, CombatantMainMenuScreen.nextFocusIndex(-1, -1, 7));
        assertEquals(1, CombatantMainMenuScreen.nextFocusIndex(0, 1, 7));
        assertEquals(0, CombatantMainMenuScreen.nextFocusIndex(6, 1, 7));
        assertEquals(6, CombatantMainMenuScreen.nextFocusIndex(0, -1, 7));
        assertEquals(0, CombatantMainMenuScreen.nextFocusIndex(0, 1, 1));
        assertEquals(-1, CombatantMainMenuScreen.nextFocusIndex(0, 1, 0));
    }

    @Test
    void digitShortcutsMapOnlyWithinRowCount() {
        assertEquals(0, CombatantMainMenuScreen.shortcutButtonIndex(InputKeys.DIGIT_1, 7));
        assertEquals(4, CombatantMainMenuScreen.shortcutButtonIndex(InputKeys.DIGIT_5, 7));
        assertEquals(6, CombatantMainMenuScreen.shortcutButtonIndex(InputKeys.DIGIT_7, 7));
        assertEquals(-1, CombatantMainMenuScreen.shortcutButtonIndex(InputKeys.DIGIT_7, 6));
        assertEquals(-1, CombatantMainMenuScreen.shortcutButtonIndex(InputKeys.DIGIT_8, 7));
        assertEquals(-1, CombatantMainMenuScreen.shortcutButtonIndex(InputKeys.ENTER, 7));
    }

    @Test
    void hexTrailRenderStrideCapsSubmittedPulseCount() {
        assertEquals(1, MainMenuHexTrail.selectRenderStride(0, MainMenuHexTrail.MAX_RENDERED_PULSES));
        assertEquals(1, MainMenuHexTrail.selectRenderStride(24, MainMenuHexTrail.MAX_RENDERED_PULSES));
        assertEquals(2, MainMenuHexTrail.selectRenderStride(25, MainMenuHexTrail.MAX_RENDERED_PULSES));
        int stride = MainMenuHexTrail.selectRenderStride(768, MainMenuHexTrail.MAX_RENDERED_PULSES);
        assertTrue(768 / stride <= MainMenuHexTrail.MAX_RENDERED_PULSES);
        assertEquals(32, stride);
    }

    @Test
    void backdropWarmAndColdColorsAreDeterministicAndCacheByAccent() {
        int accentA = 0xFF4A90E2;
        int accentB = 0xFFE25A4A;
        int warmA1 = MainMenuBackdrop.warmColor(accentA);
        int warmA2 = MainMenuBackdrop.warmColor(accentA);
        int coldA1 = MainMenuBackdrop.coldColor(accentA);
        int coldA2 = MainMenuBackdrop.coldColor(accentA);
        assertEquals(warmA1, warmA2);
        assertEquals(coldA1, coldA2);
        assertNotEquals(warmA1, MainMenuBackdrop.warmColor(accentB));
        assertNotEquals(coldA1, MainMenuBackdrop.coldColor(accentB));
    }
}
