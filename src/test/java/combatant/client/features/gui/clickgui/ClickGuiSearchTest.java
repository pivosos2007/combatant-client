/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ClickGuiSearchTest {

    @AfterEach
    void cleanup() {
        ClickGuiSearch.deactivate();
    }

    private static void type(String text) {
        for (int i = 0; i < text.length(); i++) {
            ClickGuiSearch.append(text.charAt(i));
        }
    }

    @Test
    void acceptsSupplementaryTextAsOneEdit() {
        ClickGuiSearch.focus();
        ClickGuiSearch.appendCodePoint(0x1F600);
        assertEquals("\uD83D\uDE00", ClickGuiSearch.getText());
        ClickGuiSearch.backspace();
        assertEquals("", ClickGuiSearch.getText());
    }

    @Test
    void ranksExactPrefixContainsAndFuzzySubsequence() {
        ClickGuiSearch.focus();
        type("ka");

        assertEquals(0, ClickGuiSearch.rank("ka"));
        assertEquals(0, ClickGuiSearch.rank("k a"));
        assertEquals(1, ClickGuiSearch.rank("Katana"));
        assertEquals(2, ClickGuiSearch.rank("AutoKarp"));
        assertEquals(3, ClickGuiSearch.rank("KnockBack"));
        assertEquals(Integer.MAX_VALUE, ClickGuiSearch.rank("Scaffold"));

        assertTrue(ClickGuiSearch.matches("KnockBack"));
        assertFalse(ClickGuiSearch.matches("Scaffold"));
    }

    @Test
    void singleCharQueryDoesNotFuzzyMatchAndMatchingAliasBreaksTies() {
        ClickGuiSearch.focus();
        type("z");
        assertTrue(ClickGuiSearch.matches("Zoom"));
        assertFalse(ClickGuiSearch.matches("Sprint"));

        ClickGuiSearch.clearQuery();
        type("fov");
        assertEquals("FOV", ClickGuiSearch.matchingAlias(List.of("FieldOfView", "FOV", "CustomFov")));
    }

    @Test
    void queryVersionChangesOnlyWhenQueryChangesAndFocusPreservesText() {
        long initial = ClickGuiSearch.queryVersion();
        assertEquals(initial, ClickGuiSearch.queryVersion());

        ClickGuiSearch.focus();
        type("esp");
        long afterType = ClickGuiSearch.queryVersion();
        assertTrue(afterType > initial);
        assertEquals(afterType, ClickGuiSearch.queryVersion());

        ClickGuiSearch.focus();
        assertEquals("esp", ClickGuiSearch.getText());
        assertEquals(afterType, ClickGuiSearch.queryVersion());

        ClickGuiSearch.unfocus();
        assertFalse(ClickGuiSearch.isActive());
        assertEquals("esp", ClickGuiSearch.getText());
        assertEquals(afterType, ClickGuiSearch.queryVersion());

        ClickGuiSearch.clearQuery();
        assertTrue(ClickGuiSearch.getText().isEmpty());
        assertTrue(ClickGuiSearch.queryVersion() > afterType);
    }

    @Test
    void filterModeCyclesAndMatchesState() {
        assertEquals(ClickGuiSearch.FilterMode.ALL, ClickGuiSearch.filterMode());
        assertTrue(ClickGuiSearch.matchesState(false, false));

        ClickGuiSearch.cycleFilterMode();
        assertEquals(ClickGuiSearch.FilterMode.ENABLED, ClickGuiSearch.filterMode());
        assertTrue(ClickGuiSearch.matchesState(true, false));
        assertFalse(ClickGuiSearch.matchesState(false, true));
        assertTrue(ClickGuiSearch.hasCriteria());

        ClickGuiSearch.cycleFilterMode();
        assertEquals(ClickGuiSearch.FilterMode.BOUND, ClickGuiSearch.filterMode());
        assertTrue(ClickGuiSearch.matchesState(false, true));
        assertFalse(ClickGuiSearch.matchesState(true, false));

        ClickGuiSearch.deactivate();
        assertEquals(ClickGuiSearch.FilterMode.ALL, ClickGuiSearch.filterMode());
        assertFalse(ClickGuiSearch.hasCriteria());
    }
}
