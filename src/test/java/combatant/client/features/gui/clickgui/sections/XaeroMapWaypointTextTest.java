/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class XaeroMapWaypointTextTest {

    @Test
    void editsAtCaretAndRespectsMaxLength() {
        XaeroMapWaypointText field = new XaeroMapWaypointText(5, "Hello!");
        assertEquals("Hello", field.text());
        assertEquals(5, field.length());
        assertEquals(5, field.caret());

        assertFalse(field.insert('!'));
        field = new XaeroMapWaypointText(6, field.text());
        assertTrue(field.moveLeft());
        assertTrue(field.moveLeft());
        assertEquals(3, field.caret());
        assertTrue(field.insert('X'));
        assertEquals("HelXlo", field.text());
        assertFalse(field.insert('!'));
        assertEquals(4, field.caret());
        assertTrue(field.backspace());
        assertEquals("Hello", field.text());
        assertEquals(3, field.caret());
        assertTrue(field.delete());
        assertEquals("Helo", field.text());
        assertEquals(3, field.caret());
        assertTrue(field.home());
        assertFalse(field.home());
        assertTrue(field.delete());
        assertEquals("elo", field.text());
        assertEquals(0, field.caret());
        assertTrue(field.delete());
        assertEquals("lo", field.text());
        assertEquals(0, field.caret());
        assertTrue(field.end());
        assertFalse(field.end());
        assertTrue(field.moveLeft());
        assertTrue(field.moveRight());
        assertFalse(field.moveRight());
        field.setCaret(99);
        assertEquals(2, field.caret());
        field.setCaret(-10);
        assertEquals(0, field.caret());
        assertFalse(field.backspace());
        field.clear();
        assertTrue(field.isEmpty());
        assertEquals(0, field.caret());
    }

    @Test
    void scrollTracksCaretAndSurrogatePairsAreAtomic() {
        XaeroMapWaypointText field = new XaeroMapWaypointText(5, "a\uD83D\uDE00bc");
        assertEquals(20f, field.revealCaret(50f, 50f, 30f));
        assertEquals(20f, field.revealCaret(30f, 50f, 30f));
        assertEquals(0f, field.revealCaret(0f, 50f, 30f));
        assertEquals(3, XaeroMapWaypointText.caretIndexAt(field.text(), 24f, s -> 10.0 * s.length()));
        field.setCaret(2);
        assertEquals(1, field.caret());
        assertTrue(field.moveRight());
        assertEquals(3, field.caret());
        assertTrue(field.backspace());
        assertEquals("abc", field.text());
        assertTrue(field.insert('\uD83D'));
        assertTrue(field.insert('\uDE00'));
        assertTrue(field.moveLeft());
        assertTrue(field.delete());
        assertEquals("abc", field.text());
    }

    @Test
    void pendingHighSurrogateClearedOnCaretMoveAndDelete() {
        XaeroMapWaypointText field = new XaeroMapWaypointText(10, "ab");
        field.moveLeft();
        assertTrue(field.insert('\uD83D'));
        assertTrue(field.moveRight());
        assertFalse(field.insert('\uDE00'));

        assertTrue(field.insert('\uD83D'));
        assertTrue(field.moveLeft());
        assertFalse(field.insert('\uDE00'));

        assertTrue(field.insert('\uD83D'));
        assertTrue(field.home());
        assertFalse(field.insert('\uDE00'));

        assertTrue(field.insert('\uD83D'));
        assertTrue(field.end());
        assertFalse(field.insert('\uDE00'));

        assertTrue(field.insert('\uD83D'));
        assertTrue(field.backspace());
        assertFalse(field.insert('\uDE00'));

        assertTrue(field.home());
        assertTrue(field.insert('\uD83D'));
        assertTrue(field.delete());
        assertFalse(field.insert('\uDE00'));
    }

    @Test
    void rejectsControlCharactersAndZeroCapacity() {
        XaeroMapWaypointText field = new XaeroMapWaypointText(2, "W");
        assertFalse(field.insert('\n'));
        assertFalse(field.insert('\0'));
        assertTrue(field.insert('a'));
        assertFalse(field.insert('b'));
        assertEquals("Wa", field.text());

        XaeroMapWaypointText empty = new XaeroMapWaypointText(0, "");
        assertFalse(empty.insert('x'));
        assertTrue(empty.isEmpty());
        empty.setText("abc");
        assertTrue(empty.isEmpty());

        field.setText(null);
        assertTrue(field.isEmpty());
        assertEquals(0, field.caret());
    }

    @Test
    void caretIndexAtChoosesNearestCharacterBoundary() {
        java.util.function.ToDoubleFunction<String> mono = value -> value.length() * 10.0;
        assertEquals(0, XaeroMapWaypointText.caretIndexAt("abcdef", 0.0f, mono));
        assertEquals(0, XaeroMapWaypointText.caretIndexAt("abcdef", 5.0f, mono));
        assertEquals(1, XaeroMapWaypointText.caretIndexAt("abcdef", 6.0f, mono));
        assertEquals(1, XaeroMapWaypointText.caretIndexAt("abcdef", 12.0f, mono));
        assertEquals(2, XaeroMapWaypointText.caretIndexAt("abcdef", 25.0f, mono));
        assertEquals(6, XaeroMapWaypointText.caretIndexAt("abcdef", 99.0f, mono));
        assertEquals(0, XaeroMapWaypointText.caretIndexAt("abcdef", -3.0f, mono));
        assertEquals(0, XaeroMapWaypointText.caretIndexAt(null, 10.0f, mono));
        assertEquals(0, XaeroMapWaypointText.caretIndexAt("abcdef", Float.NaN, mono));
        assertEquals(3, XaeroMapWaypointText.caretIndexAt("abc", 10.0f, null));
        assertEquals(0, XaeroMapWaypointText.caretIndexAt("", 10.0f, mono));
    }
}
