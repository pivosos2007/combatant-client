/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.event.TextCompositionEvent;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class UiTextEditorPresentationTest {
    @Test void unchangedReadAndSelectionReuseTextIdentity() {
        try (var editor = new UiTextEditorSession("one", 3, 32, 4, 256, () -> true)) {
            var first = editor.presentation(UiTextComposition.EMPTY, null);
            assertSame(first, editor.presentation(UiTextComposition.EMPTY, null));
            assertSame(first.draft(), editor.snapshot());
            editor.select(3, 0);
            var selection = editor.presentation(UiTextComposition.EMPTY, null);
            assertNotSame(first, selection);
            assertSame(first.draft().text(), selection.draft().text());
            assertEquals(3, selection.draft().anchor());
            assertEquals(0, selection.draft().caret());
            assertSame(selection, editor.presentation(UiTextComposition.EMPTY, null));
            editor.insert("two");
            var changed = editor.presentation(UiTextComposition.EMPTY, null);
            assertEquals("two", changed.draft().text());
            assertTrue(changed.draft().dirty());
            assertTrue(changed.draft().canUndo());
        }
    }

    @Test void compositionAndResultDoNotReplaceDraftSnapshot() {
        try (var editor = new UiTextEditorSession("one", 3, 32, 4, 256, () -> true)) {
            var before = editor.presentation(UiTextComposition.EMPTY, null);
            var preedit = UiTextComposition.from(new TextCompositionEvent("xy", 1, List.of("x", "y"), 0, null));
            var duplicate = UiTextComposition.from(new TextCompositionEvent("xy", 1, List.of("x", "y"), 0, null));
            assertTrue(preedit.sameContent(duplicate));
            assertFalse(preedit.sameContent(UiTextComposition.EMPTY));
            var composed = editor.presentation(preedit, null);
            assertSame(before.draft(), composed.draft());
            assertEquals("one", composed.draft().text());
            assertSame(preedit, composed.composition());
            var rejected = editor.presentation(preedit, UiSettingBinding.Result.INVALID);
            assertSame(composed.draft(), rejected.draft());
            assertSame(composed.composition(), rejected.composition());
            assertEquals(UiSettingBinding.Result.INVALID, rejected.result());
            assertFalse(rejected.toString().contains("one"));
            assertFalse(rejected.draft().toString().contains("one"));
        }
    }

    @Test void retiredLeaseDoesNotReissuePresentation() {
        var live = new AtomicBoolean(true);
        try (var editor = new UiTextEditorSession("one", 1, 32, 4, 256, live::get)) {
            assertNotNull(editor.presentation(UiTextComposition.EMPTY, null));
            live.set(false);
            assertNull(editor.presentation(UiTextComposition.EMPTY, null));
            live.set(true);
            assertTrue(editor.retired());
            assertNull(editor.presentation(UiTextComposition.EMPTY, null));
        }
    }

    @Test void terminalPresentationCannotContainPreedit() {
        var terminal = new UiTextEditorPresentation(null, UiTextComposition.EMPTY, UiSettingBinding.Result.CANCELLED);
        assertFalse(terminal.editing());
        assertNull(terminal.draft());
        var preedit = UiTextComposition.from(new TextCompositionEvent("x", 0, List.of(), -1, null));
        assertThrows(IllegalArgumentException.class, () -> new UiTextEditorPresentation(null, preedit, null));
    }
}
