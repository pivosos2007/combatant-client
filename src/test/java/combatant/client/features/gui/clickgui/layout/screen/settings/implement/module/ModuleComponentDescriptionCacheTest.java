/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.module;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModuleComponentDescriptionCacheTest {

    private static String trimToWidth(String text, float maxWidth) {
        if (text.length() <= maxWidth) return text;
        if (maxWidth <= 1f) return "…";
        return text.substring(0, Math.max(1, (int) maxWidth - 1)) + "…";
    }

    @Test
    void wrapsWithoutRegexAndEllipsizesOverflow() {
        assertEquals(List.of(), ModuleComponent.wrapDescriptionLines("   ", 100f, 2, String::length, t -> trimToWidth(t, 100f)));

        // maxWidth floor in wrapDescriptionLines is 48 chars here.
        List<String> single = ModuleComponent.wrapDescriptionLines(
                "Short   description", 60f, 2, String::length, t -> trimToWidth(t, 60f));
        assertEquals(List.of("Short description"), single);

        String longText = "One two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen";
        List<String> wrapped = ModuleComponent.wrapDescriptionLines(
                longText, 48f, 2, String::length, t -> trimToWidth(t, 48f));
        assertEquals(2, wrapped.size());
        assertTrue(wrapped.get(1).endsWith("…"));
    }

    @Test
    void stripsTrailingPeriodsBeforeEllipsisAndFitsLongWord() {
        String trailing = "AlphaBetaGammaDeltaEpsilonZetaEtaThetaIotaKappa. AlphaBetaGammaDeltaEpsilonZetaEtaThetaIota. Extra";
        List<String> wrapped = ModuleComponent.wrapDescriptionLines(
                trailing, 48f, 2, String::length, t -> trimToWidth(t, 48f));
        assertEquals(2, wrapped.size());
        assertFalse(wrapped.get(1).endsWith(".…"));
        assertTrue(wrapped.get(1).endsWith("…"));
    }

    @Test
    void doesNotAddFalseEllipsisWhenWhitespaceIsCollapsedAcrossLines() {
        String spaced = "AlphaBetaGammaDeltaEpsilonZetaEtaThetaIota      SecondLine";
        List<String> wrapped = ModuleComponent.wrapDescriptionLines(
                spaced, 48f, 2, String::length, t -> trimToWidth(t, 48f));
        assertEquals(List.of("AlphaBetaGammaDeltaEpsilonZetaEtaThetaIota", "SecondLine"), wrapped);
    }
}
