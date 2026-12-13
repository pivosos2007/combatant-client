/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class UiTextEditorKeyboardTest {
    private static UiTextEditorSession editor(String text) {
        return new UiTextEditorSession(text, 0, 32, 8, 512, () -> true);
    }
    private static UiKeyboardEvent key(int physical, int modifiers, boolean repeat) {
        return new UiKeyboardEvent(physical, physical, modifiers, repeat);
    }
    private static UiKeyboardEvent shortcut(int physical, int shortcut, int modifiers, boolean repeat) {
        return new UiKeyboardEvent(physical, shortcut, InputModifierMask.SHORTCUT | modifiers, repeat);
    }
    private static UiSettingBinding.Result dispatch(UiTextEditorSession editor, UiKeyboardEvent event) {
        return editor.handleKey(event, false, ignored -> fail("Unexpected copy"), () -> fail("Unexpected paste"));
    }
    @Test void physicalLetterDoesNotInsertAndCommittedTextDoes() {
        try (var editor = editor("a")) {
            dispatch(editor, key(InputKeys.B, 0, false));
            assertEquals("a", editor.snapshot().text());
            editor.acceptCommittedText("\uD83D\uDE00");
            assertEquals("a\uD83D\uDE00", editor.snapshot().text());
            dispatch(editor, key(InputKeys.BACKSPACE, 0, false));
            assertEquals("a", editor.snapshot().text());
            dispatch(editor, key(InputKeys.BACKSPACE, 0, true));
            assertEquals("", editor.snapshot().text());
        }
    }
    @Test void selectionAndWordNavigationUseSharedGraphemeBoundaries() {
        try (var editor = editor("one e\u0301")) {
            dispatch(editor, key(InputKeys.LEFT, InputModifierMask.SHIFT, false));
            assertEquals(6, editor.snapshot().anchor());
            assertEquals(4, editor.snapshot().caret());
            dispatch(editor, key(InputKeys.LEFT, 0, false));
            assertEquals(4, editor.snapshot().caret());
            dispatch(editor, shortcut(InputKeys.LEFT, InputKeys.LEFT, 0, false));
            assertEquals(0, editor.snapshot().caret());
            dispatch(editor, key(InputKeys.END, 0, false));
            dispatch(editor, shortcut(InputKeys.BACKSPACE, InputKeys.BACKSPACE, 0, false));
            assertEquals("one ", editor.snapshot().text());
        }
    }
    @Test void clipboardCutRequiresSuccessfulCopyAndPasteIsBounded() {
        try (var editor = editor("one")) {
            dispatch(editor, shortcut(InputKeys.A, 'a', 0, false));
            var cut = shortcut(InputKeys.X, 'x', 0, false);
            editor.handleKey(cut, false, text -> { assertEquals("one", text); return false; }, () -> "");
            assertEquals("one", editor.snapshot().text());
            var clipboard = new AtomicReference<String>();
            editor.handleKey(cut, false, text -> { clipboard.set(text); return true; }, () -> "");
            assertEquals("one", clipboard.get());
            assertEquals("", editor.snapshot().text());
            var paste = shortcut(InputKeys.V, 'v', 0, false);
            editor.handleKey(paste, false, ignored -> false, () -> "x".repeat(UiControlEvent.Text.MAX_UTF16_UNITS + 1));
            assertEquals("", editor.snapshot().text());
            editor.handleKey(paste, false, ignored -> false, clipboard::get);
            assertEquals("one", editor.snapshot().text());
            editor.handleKey(shortcut(InputKeys.V, 'v', 0, true), false, ignored -> false, () -> fail("Repeated paste"));
        }
    }
    @Test void undoAndRedoRestoreSelection() {
        try (var editor = editor("one")) {
            editor.select(3, 0);
            editor.acceptCommittedText("two");
            dispatch(editor, shortcut(InputKeys.Z, 'z', 0, false));
            assertEquals("one", editor.snapshot().text());
            assertEquals(3, editor.snapshot().anchor());
            assertEquals(0, editor.snapshot().caret());
            dispatch(editor, shortcut(InputKeys.Z, 'z', InputModifierMask.SHIFT, false));
            assertEquals("two", editor.snapshot().text());
        }
    }
    @Test void compositionDoesNotApplyPhysicalKeysOrCancelDraft() {
        try (var editor = editor("one")) {
            for (int physical : new int[]{InputKeys.BACKSPACE, InputKeys.ENTER, InputKeys.ESCAPE, InputKeys.LEFT}) {
                assertNull(editor.handleKey(key(physical, 0, false), true, ignored -> false, () -> ""));
            }
            assertTrue(editor.isOpen());
            assertEquals("one", editor.snapshot().text());
            editor.acceptCommittedText("x");
            assertEquals("onex", editor.snapshot().text());
            assertNull(dispatch(editor, key(InputKeys.ESCAPE, 0, true)));
            assertEquals(UiSettingBinding.Result.CANCELLED, dispatch(editor, key(InputKeys.ESCAPE, 0, false)));
            assertFalse(editor.isOpen());
            editor.acceptCommittedText("late");
            assertFalse(editor.isOpen());
        }
    }
    @Test void clipboardCallbackRetirementCannotMutateOldDraft() {
        var live = new AtomicBoolean(true);
        try (var editor = new UiTextEditorSession("one", 0, 32, 0, 0, live::get)) {
            editor.selectAll();
            editor.handleKey(shortcut(InputKeys.X, 'x', 0, false), false,
                    text -> { live.set(false); return true; }, () -> "");
            assertFalse(editor.isOpen());
        }
    }
    @Test void retiredSessionNeverAcceptsLateInput() {
        try (var previous = editor("old"); var next = editor("new")) {
            previous.close();
            dispatch(previous, key(InputKeys.BACKSPACE, 0, true));
            previous.acceptCommittedText("late");
            assertFalse(previous.isOpen());
            assertEquals("new", next.snapshot().text());
        }
    }
}
