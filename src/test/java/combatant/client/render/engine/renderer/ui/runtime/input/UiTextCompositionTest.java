/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.event.TextCompositionEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiTextCompositionTest {
    private static UiTextComposition snapshot(String text, int caret, List<String> blocks, int focused) {
        return UiTextComposition.from(new TextCompositionEvent(text, caret, blocks, focused, null));
    }

    @Test void preservesPlatformBlocksAndNormalizesUtf16Caret() {
        var blocks = new ArrayList<>(List.of("a", "\uD83D\uDE00", "b"));
        var result = snapshot("a\uD83D\uDE00b", 2, blocks, 1);
        blocks.clear();
        assertTrue(result.active());
        assertEquals("a\uD83D\uDE00b", result.text());
        assertEquals(1, result.caret());
        assertEquals(List.of("a", "\uD83D\uDE00", "b"), result.blocks());
        assertEquals(1, result.focusedBlock());
        assertThrows(UnsupportedOperationException.class, () -> result.blocks().clear());
        assertEquals(0, snapshot("x", -10, List.of(), 0).caret());
        assertEquals(1, snapshot("x", 100, List.of(), 0).caret());
        assertEquals(-1, snapshot("x", 0, List.of(), 0).focusedBlock());
    }

    @Test void clearsOnEmptyMalformedOrOversizedPreedit() {
        var empty = UiTextComposition.EMPTY;
        assertFalse(empty.active());
        assertSame(empty, UiTextComposition.from(null));
        assertSame(empty, snapshot("", 0, List.of(), -1));
        assertSame(empty, snapshot("\uD800", 0, List.of(), -1));
        assertSame(empty, snapshot("x", 0, List.of("\uDC00"), 0));
        int limit = UiControlEvent.Text.MAX_UTF16_UNITS;
        assertSame(empty, snapshot("x".repeat(limit + 1), 0, List.of(), -1));
        assertSame(empty, snapshot("x", 0, List.of("x".repeat(limit), "y"), 0));
        assertSame(empty, snapshot("x", 0, Collections.nCopies(1025, ""), -1));
        assertTrue(snapshot("x".repeat(limit), limit, List.of(), -1).active());
    }

    @Test void preeditTextIsNotExposedByDefaultObjectDiagnostics() {
        var result = snapshot("private-preedit", 0, List.of(), -1);
        assertFalse(result.toString().contains(result.text()));
    }
}
