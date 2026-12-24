/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.util.text.TextRenderUtil.Part;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ScoreboardLayoutTest {
    @Test
    void blankScoresStayInTheBodyUnlessTheyFollowTheLastScore() {
        assertEquals(3, ScoreboardLayout.footerStart(List.of("", "", ""), String::isBlank));
        assertEquals(3, ScoreboardLayout.footerStart(List.of("", "7", "8", "", ""), String::isBlank));
        assertEquals(3, ScoreboardLayout.footerStart(List.of("7", "", "8"), String::isBlank));
    }

    @Test
    void fitsStyledTextWithoutSplittingASupplementaryCharacter() {
        var label = new Part("A ", 0xFF32AA55, true, false, false, false, false);
        var name = new Part("🌙Moon", 0xFFEEDD44, false, true, false, false, false);
        var line = List.of(label, name);
        var fitted = ScoreboardLayout.fit(line, 4.0f, ScoreboardLayoutTest::codePointWidth);

        assertEquals(4.0f, fitted.width());
        assertSame(label, fitted.parts().getFirst());
        assertEquals(new Part("🌙", name.color(), false, true, false, false, false), fitted.parts().get(1));
        assertEquals("…", fitted.parts().getLast().text());
    }

    @Test
    void preservesFittingLinesAndLeavesNoOverflowInATinyColumn() {
        var line = List.of(new Part("abc", 0xFFFFFFFF, false, false, false, false, false));
        assertSame(line, ScoreboardLayout.fit(line, 3.0f, ScoreboardLayoutTest::codePointWidth).parts());
        var hidden = ScoreboardLayout.fit(line, 0.5f, ScoreboardLayoutTest::codePointWidth);
        assertEquals(List.of(), hidden.parts());
        assertEquals(0.0f, hidden.width());
    }

    @Test
    void truncationKeepsCombiningMarksAndJoinedEmojiTogether() {
        for (String cluster : List.of("e\u0301", "\uD83D\uDC69\u200D\uD83D\uDCBB")) {
            var part = new Part("A" + cluster + "BC", -1, false, false, false, false, false);
            var fitted = ScoreboardLayout.fit(List.of(part), 3f, ScoreboardLayoutTest::codePointWidth);
            assertEquals("A", fitted.parts().getFirst().text());
            assertEquals("\u2026", fitted.parts().getLast().text());
        }
    }

    private static float codePointWidth(Part part, int index) {
        return part.text().codePointCount(0, part.text().length());
    }
}
