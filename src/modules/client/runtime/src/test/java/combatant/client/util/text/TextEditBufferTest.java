/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextEditBufferTest {
    @Test void graphemeDeletionAndSelectionNeverSplitCombiningSequencesOrSurrogates() {
        var buffer = new TextEditBuffer(40);
        String emoji = "\uD83D\uDE00";
        String accent = "e\u0301";
        buffer.setText("a" + accent + emoji + "z");
        buffer.select(5, 2);
        assertEquals(5, buffer.anchor());
        assertEquals(1, buffer.caret());
        assertEquals(accent + emoji, buffer.selectedText());
        assertTrue(buffer.eraseSelection());
        assertEquals("az", buffer.text());
        assertEquals(1, buffer.caret());
        assertEquals(1, buffer.anchor());
        assertTrue(buffer.insert(accent + emoji));
        assertTrue(buffer.backspace());
        assertEquals("a" + accent + "z", buffer.text());
        assertTrue(buffer.backspace());
        assertEquals("az", buffer.text());
        assertTrue(buffer.delete());
        assertEquals("a", buffer.text());
        assertFalse(buffer.delete());
    }

    @Test void rejectedOrOversizedInsertionDoesNotEraseSelection() {
        var buffer = new TextEditBuffer(3, cp -> cp != 'x');
        buffer.setText("abc");
        buffer.select(2, 1);
        assertFalse(buffer.insert("x"));
        assertFalse(buffer.insert("\uD83D\uDE00"));
        assertEquals("abc", buffer.text());
        assertEquals("b", buffer.selectedText());
        assertTrue(buffer.insert("q\uD83D\uDE00"));
        assertEquals("aqc", buffer.text());
        assertEquals(2, buffer.caret());
    }

    @Test void replacementAndConcatenationKeepBothEndpointsOnGraphemeBoundaries() {
        var buffer = new TextEditBuffer(12);
        buffer.setText("\u0301z");
        buffer.move(0, false);
        assertTrue(buffer.insert("e"));
        assertEquals("e\u0301z", buffer.text());
        assertEquals(2, buffer.caret());
        buffer.selectAll();
        buffer.setText("\uD83D\uDE00");
        assertEquals(0, buffer.anchor());
        assertEquals(2, buffer.caret());
        assertEquals("\uD83D\uDE00", buffer.selectedText());
    }

    @Test void wordNavigationAndFilteredPreviewAreSharedWithoutDraftMutation() {
        var buffer = new TextEditBuffer(40);
        buffer.setText("abc_def  ! xyz");
        assertEquals(9, buffer.wordBoundary(0, 1));
        assertEquals(11, buffer.wordBoundary(9, 1));
        assertEquals(9, buffer.wordBoundary(11, -1));
        assertEquals(0, buffer.wordBoundary(9, -1));
        buffer.move(3, false);
        assertEquals("a b", buffer.filterInput("a\nb\u0000\uD800"));
        assertEquals("abc_def  ! xyz", buffer.text());
        assertEquals(3, buffer.caret());
        assertFalse(buffer.accepts(0xD800));
    }

    @Test void initialTruncationDoesNotLeavePartialGrapheme() {
        var buffer = new TextEditBuffer(2);
        buffer.setText("a" + "e\u0301");
        assertEquals("a", buffer.text());
        buffer.setText("\uD83D\uDE00z");
        assertEquals("\uD83D\uDE00", buffer.text());
    }

    @Test void undoRedoRestoresDirectedSelectionAndGraphemeBoundaries() {
        var buffer = new TextEditBuffer(40, null, 8, 200);
        String emoji = "\uD83D\uDE00", accent = "e\u0301";
        buffer.setText("a" + accent + emoji + "z");
        buffer.select(5, 1);
        assertTrue(buffer.insert("q"));
        assertEquals("aqz", buffer.text());
        buffer.move(0, false);
        assertTrue(buffer.undo());
        assertEquals("a" + accent + emoji + "z", buffer.text());
        assertEquals(5, buffer.anchor());
        assertEquals(1, buffer.caret());
        assertTrue(buffer.redo());
        assertEquals("aqz", buffer.text());
        assertEquals(2, buffer.anchor());
        assertEquals(2, buffer.caret());
        assertFalse(buffer.canRedo());
    }

    @Test void historyBranchChangesOnlyOnActualTextMutation() {
        var buffer = new TextEditBuffer(4, cp -> cp != 'x', 8, 100);
        buffer.setText("abc");
        buffer.move(3, false);
        assertTrue(buffer.insert("d"));
        assertTrue(buffer.undo());
        buffer.select(1, 0);
        assertFalse(buffer.insert("x"));
        assertTrue(buffer.insert("a")); // same text, only selection changes
        assertTrue(buffer.canRedo());
        assertFalse(buffer.canUndo());
        assertTrue(buffer.insert("q"));
        assertFalse(buffer.canRedo());
        assertTrue(buffer.undo());
        assertEquals("abc", buffer.text());
        assertEquals(1, buffer.caret());
    }

    @Test void entryAndUtf16BudgetsEvictOldestWithoutBreakingRemainingChain() {
        var buffer = new TextEditBuffer(30, null, 2, 8);
        assertTrue(buffer.insert("a")); // 1 unit
        assertTrue(buffer.insert("b")); // 3 units
        assertTrue(buffer.insert("c")); // 5 units; first entry evicted
        assertTrue(buffer.undo());
        assertEquals("ab", buffer.text());
        assertTrue(buffer.undo());
        assertEquals("a", buffer.text());
        assertFalse(buffer.undo());
        assertTrue(buffer.redo());
        assertTrue(buffer.redo());
        assertEquals("abc", buffer.text());
        assertTrue(buffer.insert("d")); // 7 units; both old entries evicted
        assertTrue(buffer.undo());
        assertEquals("abc", buffer.text());
        assertFalse(buffer.undo());
    }

    @Test void oversizedEditAndAuthoritativeReplacementAreHistoryBarriers() {
        var buffer = new TextEditBuffer(40, null, 8, 6);
        assertTrue(buffer.insert("a"));
        assertTrue(buffer.insert("bcdef"));
        assertFalse(buffer.canUndo());
        buffer.selectAll();
        assertTrue(buffer.eraseSelection()); // cost 6, fits
        assertTrue(buffer.undo());
        assertEquals("abcdef", buffer.text());
        assertTrue(buffer.canRedo());
        buffer.setText(buffer.text());
        assertFalse(buffer.canUndo());
        assertFalse(buffer.canRedo());
        buffer.selectAll();
        assertTrue(buffer.eraseSelection());
        buffer.discardHistory();
        assertFalse(buffer.undo());
        assertEquals("", buffer.text());
    }

    @Test void wordHitRespectsAffinityAndKeepsWhitespaceSeparate() {
        var buffer = new TextEditBuffer(40);
        buffer.setText("e\u0301lan  мир!");
        assertEquals(new TextEditBuffer.WordRange(0, 5), buffer.wordRangeAt(1, true));
        assertEquals(new TextEditBuffer.WordRange(0, 5), buffer.wordRangeAt(5, false));
        assertEquals(new TextEditBuffer.WordRange(5, 7), buffer.wordRangeAt(5, true));
        assertEquals(new TextEditBuffer.WordRange(7, 10), buffer.wordRangeAt(7, true));
        assertEquals(new TextEditBuffer.WordRange(10, 11), buffer.wordRangeAt(11, true));
        buffer.setText("");
        assertEquals(new TextEditBuffer.WordRange(0, 0), buffer.wordRangeAt(0, true));
    }

    @Test void wordDragReversesAroundOriginalSeedAndDoesNotCreateHistory() {
        var buffer = new TextEditBuffer(40, null, 8, 200);
        buffer.setText("one two three");
        var seed = buffer.wordRangeAt(5, true);
        buffer.selectWordRange(seed, buffer.wordRangeAt(10, true));
        assertEquals(4, buffer.anchor()); assertEquals(13, buffer.caret());
        buffer.selectWordRange(seed, buffer.wordRangeAt(1, true));
        assertEquals(7, buffer.anchor()); assertEquals(0, buffer.caret());
        buffer.selectWordRange(seed, buffer.wordRangeAt(6, true));
        assertEquals(4, buffer.anchor()); assertEquals(7, buffer.caret());
        assertFalse(buffer.canUndo());
        buffer.insert("x");
        assertEquals(new TextEditBuffer.WordRange(4, 5), buffer.wordRangeAt(4, true));
        assertTrue(buffer.undo());
        assertEquals(seed, buffer.wordRangeAt(4, true));
        assertTrue(buffer.redo());
        assertEquals(new TextEditBuffer.WordRange(4, 5), buffer.wordRangeAt(4, true));
    }

    @Test void historyIsDisabledByDefaultAndWordDeleteRestoresOriginalCaret() {
        var disabled = new TextEditBuffer(40);
        assertTrue(disabled.insert("secret"));
        assertFalse(disabled.canUndo());
        assertFalse(disabled.undo());
        assertFalse(disabled.redo());
        assertThrows(IllegalArgumentException.class, () -> new TextEditBuffer(10, null, 1, 0));
        var buffer = new TextEditBuffer(40, null, 8, 100);
        buffer.setText("one two");
        buffer.move(7, false);
        assertTrue(buffer.deleteWord(-1));
        assertEquals("one ", buffer.text());
        assertTrue(buffer.undo());
        assertEquals(7, buffer.anchor());
        assertEquals(7, buffer.caret());
        buffer.select(7, 4);
        assertTrue(buffer.deleteWord(1));
        assertTrue(buffer.undo());
        assertEquals(7, buffer.anchor());
        assertEquals(4, buffer.caret());
    }
}
