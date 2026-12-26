/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.editor;

import combatant.client.features.gui.clickgui.settings.TextEditorOwner;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ClickGuiTextEditorStateLineCacheTest {

    @Test
    void movementAndDeletionRespectSupplementaryCharactersAcrossLines() {
        class Owner implements TextEditorOwner {
            String text;
            public void applyEditorText(String rawText) { text = rawText; }
            public String getEditorText() { return text; }
            public boolean isSingleLine() { return false; }
        }
        Owner owner = new Owner();
        var editor = new ClickGuiTextEditorState(owner, "Edit", "a\uD83D\uDE00z\nab", 0, 0, 100);
        editor.moveCaretVertical(-1, false);
        editor.backspace();
        editor.save();
        assertEquals("az\nab", owner.text);
        editor.insertCodePoint(0x1F600);
        editor.moveCaret(-1, false);
        editor.deleteForward();
        editor.save();
        assertEquals("az\nab", owner.text);
        editor.insertCodePoint(0x1F600);
        editor.moveCaret(-1, true);
        editor.insertChar('X');
        editor.save();
        assertEquals("aXz\nab", owner.text);
    }

    @Test
    void splitLinesFastMatchesRegexSplitPreservingTrailingEmptyLines() {
        String[] samples = {
                "",
                "single",
                "\n",
                "\n\n",
                "a\n",
                "\na",
                "line1\nline2\nline3",
                "a\n\nb\n"
        };
        for (String sample : samples) {
            assertArrayEquals(sample.split("\n", -1), ClickGuiTextEditorState.splitLinesFast(sample),
                    () -> "Mismatch for sample: [" + sample.replace("\n", "\\n") + "]");
        }
    }
}
