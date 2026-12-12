/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.input.UiTextEditorState;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptTextEditorStateTest {
    private static OwnerScope owner(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(UiScriptTextEditorStateTest.class, lifetime, () -> true);
    }

    private static UiTextEditorState state(long generation, long text, long shape, long composition, int caret) {
        return new UiTextEditorState(generation, true, text, shape, composition, 0,
                0, caret, false, false, false, false, false, null);
    }

    @Test void trackedSubscribersInvalidateOnlyTheirFieldsAndRedactOnTerminal() {
        var sample = new AtomicReference<>(state(1, 1, 1, 1, 3));
        try (var service = owner(OwnerScope.Lifetime.CLIENT);
             var mounted = owner(OwnerScope.Lifetime.DOCUMENT);
             var consumer = owner(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(service);
            try (var source = UiScriptTextEditorState.mount(mounted, sample::get)) {
                var view = source.view();
                var initial = view.snapshot();
                var schema = initial.schema();
                assertFalse(initial.containsKey("text"));
                assertFalse(initial.containsKey("composition"));
                int shapeId = schema.fieldId("shapeRevision"), caretId = schema.fieldId("caret");
                try (var shape = view.subscribe(consumer, initial, shapeId);
                     var caret = view.subscribe(consumer, initial, caretId)) {
                    assertSame(initial, view.snapshot());
                    sample.set(state(1, 1, 1, 1, 2));
                    assertFalse(shape.isDirty());
                    assertTrue(caret.isDirty());
                    var selected = view.snapshot();
                    assertEquals(initial.fieldRevision(shapeId), selected.fieldRevision(shapeId));
                    assertTrue(selected.fieldRevision(caretId) > initial.fieldRevision(caretId));
                    caret.replace(selected, caretId);
                    sample.set(state(1, 2, 2, 1, 2));
                    assertTrue(shape.isDirty());
                    assertFalse(caret.isDirty());
                    shape.replace(view.snapshot(), shapeId);
                    sample.set(new UiTextEditorState(1, false, 0, 0, 0, 0, -1, -1,
                            false, false, false, false, false, UiSettingBinding.Result.CANCELLED));
                    assertTrue(shape.isDirty());
                    assertTrue(caret.isDirty());
                    var terminal = view.snapshot();
                    assertEquals(Boolean.FALSE, terminal.get("editing"));
                    assertEquals("CANCELLED", terminal.get("result"));
                    assertFalse(terminal.containsKey("caret"));
                    assertFalse(terminal.containsKey("shapeRevision"));
                    assertFalse(terminal.containsKey("leadingAffinity"));
                    sample.set(null);
                    var absent = view.snapshot();
                    assertEquals(Boolean.FALSE, absent.get("available"));
                    assertFalse(absent.containsKey("generation"));
                    assertFalse(absent.containsKey("result"));
                    source.close();
                    assertNull(view.snapshot());
                }
            }
        }
    }

    @Test void affinitySubscribersAreIndependentOfShapingAndLogicalOffset() {
        var sample = new AtomicReference<>(state(1, 1, 1, 1, 3));
        try (var service = owner(OwnerScope.Lifetime.CLIENT);
             var mounted = owner(OwnerScope.Lifetime.DOCUMENT);
             var consumer = owner(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(service);
            try (var source = UiScriptTextEditorState.mount(mounted, sample::get)) {
                var view = source.view();
                var first = view.snapshot();
                var schema = first.schema();
                try (var shape = view.subscribe(consumer, first, schema.fieldId("shapeRevision"));
                     var caret = view.subscribe(consumer, first, schema.fieldId("caret"));
                     var affinity = view.subscribe(consumer, first, schema.fieldId("leadingAffinity"))) {
                    sample.set(new UiTextEditorState(1, true, 1, 1, 1, 0, 0, 3,
                            false, false, false, false, true, null));
                    assertTrue(affinity.isDirty());
                    assertFalse(shape.isDirty());
                    assertFalse(caret.isDirty());
                    assertEquals(1, view.snapshot().changedCount());
                }
            }
        }
    }

    @Test void newGenerationInvalidatesOldShapeOnlySubscriberWithoutAnInactiveFrame() {
        var sample = new AtomicReference<>(state(1, 1, 1, 1, 3));
        try (var service = owner(OwnerScope.Lifetime.CLIENT);
             var mounted = owner(OwnerScope.Lifetime.DOCUMENT);
             var consumer = owner(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(service);
            var source = UiScriptTextEditorState.mount(mounted, sample::get);
            var view = source.view();
            var first = view.snapshot();
            try (var subscription = view.subscribe(consumer, first, first.schema().fieldId("shapeRevision"))) {
                sample.set(state(2, 2, 2, 2, 3));
                assertTrue(subscription.isDirty());
                mounted.close();
                assertNull(view.snapshot());
                assertTrue(subscription.isDirty());
            }
        }
    }
}
