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

import static org.junit.jupiter.api.Assertions.*;

class UiTextEditorStateTest {
    @Test void selectionAndCompositionCaretDoNotInvalidateShaping() {
        var tracker = new UiTextEditorState.Tracker();
        try (var editor = new UiTextEditorSession("one", 3, 32, 4, 256, () -> true)) {
            var first = tracker.sample(editor.presentation(UiTextComposition.EMPTY, null), false);
            assertSame(first, tracker.sample(editor.presentation(UiTextComposition.EMPTY, null), false));
            editor.select(3, 1);
            var selected = tracker.sample(editor.presentation(UiTextComposition.EMPTY, null), false);
            assertEquals(first.textRevision(), selected.textRevision());
            assertEquals(first.shapeRevision(), selected.shapeRevision());
            assertEquals(1, selected.caret());
            var preedit = UiTextComposition.from(new TextCompositionEvent("xy", 0, List.of("x", "y"), 0, null));
            var composing = tracker.sample(editor.presentation(preedit, null), false);
            assertEquals(selected.textRevision(), composing.textRevision());
            assertTrue(composing.shapeRevision() > selected.shapeRevision());
            assertTrue(composing.compositionRevision() > selected.compositionRevision());
            var cursor = UiTextComposition.from(new TextCompositionEvent("xy", 1, List.of("x", "y"), 1, null));
            var moved = tracker.sample(editor.presentation(cursor, null), false);
            assertEquals(composing.shapeRevision(), moved.shapeRevision());
            assertTrue(moved.compositionRevision() > composing.compositionRevision());
            editor.select(2, 1);
            var range = tracker.sample(editor.presentation(cursor, null), false);
            assertTrue(range.shapeRevision() > moved.shapeRevision());
            assertEquals(moved.textRevision(), range.textRevision());
            editor.insert("z");
            var changed = tracker.sample(editor.presentation(UiTextComposition.EMPTY, null), false);
            assertTrue(changed.textRevision() > range.textRevision());
            assertTrue(changed.shapeRevision() > range.shapeRevision());
            assertTrue(changed.canUndo());
        }
    }

    @Test void terminalAndReopenNeverReuseAStampEvenWithEqualText() {
        var tracker = new UiTextEditorState.Tracker();
        try (var editor = new UiTextEditorSession("one", 3, 32, 4, 256, () -> true)) {
            var initial = tracker.sample(editor.presentation(UiTextComposition.EMPTY, null), false);
            editor.close();
            tracker.forgetDraft();
            var terminal = tracker.sample(new UiTextEditorPresentation(null, UiTextComposition.EMPTY,
                    UiSettingBinding.Result.CANCELLED), false);
            assertEquals(initial.generation(), terminal.generation());
            assertFalse(terminal.editing());
            assertEquals(0, terminal.textRevision());
            assertEquals(-1, terminal.caret());
            tracker.reset();
            try (var reopened = new UiTextEditorSession("one", 3, 32, 4, 256, () -> true)) {
                var next = tracker.sample(reopened.presentation(UiTextComposition.EMPTY, null), false);
                assertTrue(next.generation() > initial.generation());
                assertTrue(next.textRevision() > initial.textRevision());
                assertTrue(next.shapeRevision() > initial.shapeRevision());
                assertTrue(next.compositionRevision() > initial.compositionRevision());
            }
        }
    }

    @Test void transientAbsentSampleDoesNotBecomeAReplacementLease() {
        var tracker = new UiTextEditorState.Tracker();
        try (var editor = new UiTextEditorSession("one", 3, 32, 4, 256, () -> true)) {
            var presentation = editor.presentation(UiTextComposition.EMPTY, null);
            var before = tracker.sample(presentation, false);
            assertNull(tracker.sample(null, false));
            assertSame(before, tracker.sample(presentation, false));
            assertFalse(before.toString().contains("one"));
        }
    }
    @Test void affinityOnlyChangeDoesNotInvalidateTextOrShaping() {
        var tracker = new UiTextEditorState.Tracker();
        try (var editor = new UiTextEditorSession("abcאב", 0, 32, 4, 256, () -> true)) {
            var presentation = editor.presentation(UiTextComposition.EMPTY, null);
            var trailing = tracker.sample(presentation, false);
            var leading = tracker.sample(presentation, true);
            assertFalse(trailing.leadingAffinity());
            assertTrue(leading.leadingAffinity());
            assertEquals(trailing.caret(), leading.caret());
            assertEquals(trailing.textRevision(), leading.textRevision());
            assertEquals(trailing.shapeRevision(), leading.shapeRevision());
            assertEquals(trailing.compositionRevision(), leading.compositionRevision());
            assertSame(leading, tracker.sample(presentation, true));
        }
    }
}
