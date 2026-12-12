/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiTextEditorSessionTest {
    @Test void draftAndHistoryDoNotChangeAuthoritativeBaseline() {
        try (var editor = new UiTextEditorSession("one", 17, 40, 4, 200, () -> true)) {
            assertEquals(new UiTextEditorSession.Snapshot("one", 3, 3, 17, false, false, false), editor.snapshot());
            editor.select(3, 0);
            assertTrue(editor.insert("e\u0301"));
            assertEquals(new UiTextEditorSession.Snapshot("e\u0301", 2, 2, 17, true, true, false), editor.snapshot());
            assertTrue(editor.undo());
            assertEquals(new UiTextEditorSession.Snapshot("one", 3, 0, 17, false, false, true), editor.snapshot());
            assertTrue(editor.redo());
            assertTrue(editor.snapshot().dirty());
        }
    }

    @Test void staleLeaseRetiresSessionAndNeverResumes() {
        var active = new AtomicBoolean(true);
        var editor = new UiTextEditorSession("a", 0, 10, 4, 40, active::get);
        assertTrue(editor.insert("b"));
        active.set(false);
        assertThrows(IllegalStateException.class, editor::snapshot);
        active.set(true);
        assertFalse(editor.isOpen());
        assertThrows(IllegalStateException.class, editor::undo);
        assertThrows(IllegalStateException.class, () -> editor.insert("c"));
        editor.close();
    }

    @Test void cancellationDuringLeaseValidationCannotExposeDraft() {
        var reference = new AtomicReference<UiTextEditorSession>();
        var editor = new UiTextEditorSession("a", 0, 10, 0, 0, () -> {
            reference.get().close();
            return true;
        });
        reference.set(editor);
        assertFalse(editor.isOpen());
        assertThrows(IllegalStateException.class, editor::snapshot);
    }

    @Test void explicitCloseIsIdempotentAndInvalidatesEveryOperation() {
        var editor = new UiTextEditorSession("a", 0, 10, 0, 0, () -> true);
        editor.close();
        editor.close();
        assertFalse(editor.isOpen());
        assertThrows(IllegalStateException.class, editor::backspace);
        assertThrows(IllegalStateException.class, editor::selectAll);
        assertThrows(IllegalStateException.class, editor::snapshot);
    }

    @Test void authoritativeTextMustFitExactlyAndIngressIsBounded() {
        assertThrows(IllegalArgumentException.class, () -> new UiTextEditorSession("abc", 0, 2, 0, 0, () -> true));
        assertThrows(IllegalArgumentException.class, () -> new UiTextEditorSession("a\nb", 0, 10, 0, 0, () -> true));
        assertThrows(IllegalArgumentException.class, () -> new UiTextEditorSession("\uD800", 0, 10, 0, 0, () -> true));
        assertThrows(IllegalArgumentException.class, () -> new UiTextEditorSession("", 0, 0, 0, 0, () -> true));
        try (var editor = new UiTextEditorSession("abc", 1, 3, 0, 0, () -> true)) {
            editor.selectAll();
            assertFalse(editor.insert("a".repeat(UiControlEvent.Text.MAX_UTF16_UNITS + 1)));
            assertEquals(new UiTextEditorSession.Snapshot("abc", 0, 3, 1, false, false, false), editor.snapshot());
        }
    }

    @Test void foreignThreadCannotReadMutateOrCloseOwnerDraft() throws InterruptedException {
        try (var editor = new UiTextEditorSession("a", 0, 10, 0, 0, () -> true)) {
            var failure = new AtomicReference<Throwable>();
            var worker = new Thread(() -> {
                try {
                    assertThrows(IllegalStateException.class, editor::snapshot);
                    assertThrows(IllegalStateException.class, () -> editor.insert("x"));
                    assertThrows(IllegalStateException.class, editor::close);
                } catch (Throwable ex) { failure.set(ex); }
            });
            worker.start(); worker.join();
            assertNull(failure.get());
            assertEquals("a", editor.snapshot().text());
        }
    }

    @Test void geometryAdmissionMayRetireTheDraftBeforeMutation() {
        try (var editor = new UiTextEditorSession("one", 0, 32, 0, 0, () -> true)) {
            var snapshot = editor.snapshot();
            assertNull(editor.moveFromGeometry(snapshot, 0, false, () -> {
                editor.close();
                return true;
            }));
            assertFalse(editor.isOpen());
        }
    }

    @Test void geometryAdmissionCannotMoveAfterLeaseRevocation() {
        var live = new AtomicBoolean(true);
        try (var editor = new UiTextEditorSession("one", 0, 32, 0, 0, live::get)) {
            var snapshot = editor.snapshot();
            assertNull(editor.moveFromGeometry(snapshot, 0, false, () -> {
                live.set(false);
                return true;
            }));
            assertFalse(editor.isOpen());
        }
    }

    @Test void failedLeasePredicateRetiresDraftBeforePropagating() {
        var broken = new AtomicBoolean(false);
        try (var editor = new UiTextEditorSession("one", 0, 32, 0, 0, () -> {
            if (broken.get()) throw new IllegalStateException("test");
            return true;
        })) {
            editor.insert("x");
            broken.set(true);
            assertThrows(IllegalStateException.class, editor::snapshot);
            broken.set(false);
            assertFalse(editor.isOpen());
            assertTrue(editor.retired());
        }
    }
}
