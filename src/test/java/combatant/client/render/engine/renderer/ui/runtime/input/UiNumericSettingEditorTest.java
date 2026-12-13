/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class UiNumericSettingEditorTest {
    private static final String ACTION = "@mounted.edit";

    private static final class Fixture<N extends Number> implements AutoCloseable {
        final UiRuntime runtime = new UiRuntime();
        final NumberValue<N> model;
        final UiSettingBinding<N> binding;
        final UiNode origin;
        final UiActionRegistry.CapturedAction capture;
        final AtomicBoolean lease = new AtomicBoolean(true), writable = new AtomicBoolean(true);

        Fixture(Class<N> type, N initial, N min, N max) {
            model = new NumberValue<>("number", initial, min, max);
            runtime.setTree(UiNodeSpec.panel("root", null,
                    new UiNodeSpec("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiProps.EMPTY,
                            null, "", Map.of("click", ACTION), Map.of(), List.of())));
            origin = runtime.root().children().getFirst();
            var identity = origin.componentIdentities().getFirst();
            binding = UiSettingBinding.open(identity.owner(), model, type, () -> true, writable::get);
            binding.registerMountedCommands(runtime.actions(), identity, "edit", ignored -> {});
            capture = runtime.actions().capture(ACTION, origin);
            assertNotNull(capture);
        }

        UiTextEditorSession open() {
            return UiTextEditorSession.openSetting(binding, runtime.actions(), capture, origin, ACTION,
                    256, 8, 2048, lease::get);
        }

        @Override public void close() { runtime.releaseDocument(); }
    }

    private static void replace(UiTextEditorSession editor, String text) {
        editor.selectAll();
        assertTrue(editor.insert(text));
    }

    @Test void incompleteDraftKeepsLeaseAndHistoryWithoutConsumingSequence() {
        try (var f = new Fixture<>(Double.class, 1d, -10d, 10d); var editor = f.open()) {
            replace(editor, "-");
            assertFalse(editor.proposalValid());
            var invalid = editor.commitSetting();
            assertEquals(INVALID, invalid.result());
            assertFalse(invalid.attempted());
            assertTrue(editor.isOpen());
            assertEquals("-", editor.snapshot().text());
            assertEquals(0L, f.binding.readCommands().acceptedThrough());
            assertEquals(1d, f.model.get().doubleValue());
            assertTrue(editor.undo());
            assertTrue(editor.proposalValid());
            assertTrue(editor.redo());
            assertFalse(editor.proposalValid());
            assertTrue(editor.insert("2.5"));
            assertTrue(editor.proposalValid());
            var committed = editor.commitSetting();
            assertEquals(COMMITTED, committed.result());
            assertEquals(new UiTextEditorSession.Accepted("-2.5", 1), committed.accepted());
            assertEquals(-2.5d, f.model.get().doubleValue());
            assertEquals(1L, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void exactLongAndModelRangeNormalizationUseSingleApply() {
        try (var f = new Fixture<>(Long.class, 1L, 0L, Long.MAX_VALUE); var editor = f.open()) {
            replace(editor, "9007199254740993");
            assertEquals(COMMITTED, editor.commitSetting().result());
            assertEquals(9007199254740993L, f.model.get().longValue());
            assertEquals(1L, f.binding.readCommands().acceptedThrough());
        }
        try (var f = new Fixture<>(Integer.class, 2, 0, 10); var editor = f.open()) {
            replace(editor, "20");
            assertTrue(editor.proposalValid()); // model range is not a syntax failure
            var committed = editor.commitSetting();
            assertEquals(COMMITTED, committed.result());
            assertEquals(new UiTextEditorSession.Accepted("10", 1), committed.accepted());
            assertEquals(10, f.model.get().intValue());
            assertEquals(1L, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void unchangedNumericDraftAndStaleOrReadOnlyNeverWrite() {
        try (var f = new Fixture<>(Float.class, 1.25f, -10f, 10f); var editor = f.open()) {
            assertEquals("1.25", editor.snapshot().text());
            var clean = editor.commitSetting();
            assertEquals(COMMITTED, clean.result());
            assertFalse(clean.attempted());
            assertEquals(0L, f.binding.readCommands().acceptedThrough());
            try (var stale = f.open()) {
                replace(stale, "2");
                f.model.set(3f);
                f.model.set(1.25f);
                assertEquals(STALE, stale.commitSetting().result());
                assertFalse(stale.isOpen());
            }
            try (var denied = f.open()) {
                replace(denied, "2");
                f.writable.set(false);
                assertEquals(READ_ONLY, denied.commitSetting().result());
                assertFalse(denied.isOpen());
            }
            assertEquals(1.25f, f.model.get().floatValue());
            assertEquals(0L, f.binding.readCommands().acceptedThrough());
        }
    }
}
