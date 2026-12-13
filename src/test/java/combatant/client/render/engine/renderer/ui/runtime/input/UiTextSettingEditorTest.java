/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.config.values.StringValue;
import combatant.client.input.InputKeys;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class UiTextSettingEditorTest {
    private static final String ACTION = "@mounted.edit";

    private static final class Fixture implements AutoCloseable {
        final UiRuntime runtime = new UiRuntime();
        final StringValue model = new StringValue("name", "one");
        final AtomicBoolean lease = new AtomicBoolean(true), writable = new AtomicBoolean(true);
        final UiNode origin;
        final UiSettingBinding<String> binding;
        final UiActionRegistry.CapturedAction capture;

        Fixture() { this(() -> true); }

        Fixture(BooleanSupplier available) {
            runtime.setTree(UiNodeSpec.panel("root", null,
                    new UiNodeSpec("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiProps.EMPTY,
                            null, "", Map.of("click", ACTION), Map.of(), List.of())));
            origin = runtime.root().children().getFirst();
            var identity = origin.componentIdentities().getFirst();
            binding = UiSettingBinding.open(identity.owner(), model, String.class, available, writable::get);
            binding.registerMountedCommands(runtime.actions(), identity, "edit", ignored -> { });
            capture = runtime.actions().capture(ACTION, origin);
            assertNotNull(capture);
        }

        UiTextEditorSession open() {
            return UiTextEditorSession.openSetting(binding, runtime.actions(), capture, origin, ACTION,
                    32, 4, 256, lease::get);
        }

        @Override public void close() { runtime.releaseDocument(); }
    }

    @Test void dirtyCommitUsesOneApplyAndReadsModelBack() throws Exception {
        try (var f = new Fixture(); var editor = f.open()) {
            var revisions = new AtomicInteger();
            try (var listener = f.model.subscribe(ignored -> revisions.incrementAndGet())) {
                editor.selectAll();
                assertTrue(editor.insert("two"));
                assertEquals("one", f.model.get());
                assertEquals(0, f.binding.readCommands().acceptedThrough());
                var result = editor.commitSetting();
                assertEquals(COMMITTED, result.result());
                assertTrue(result.attempted());
                assertEquals(new UiTextEditorSession.Accepted("two", 1), result.accepted());
                assertEquals("two", f.model.get());
                assertEquals(1, revisions.get());
                assertEquals(1, f.binding.readCommands().acceptedThrough());
                assertFalse(editor.isOpen());
                assertEquals(UNAVAILABLE, editor.commitSetting().result());
                assertEquals(1, revisions.get());
            }
        }
    }

    @Test void cleanCommitAndExplicitCancellationNeverConsumeASequence() {
        try (var f = new Fixture(); var editor = f.open()) {
            var result = editor.commitSetting();
            assertEquals(COMMITTED, result.result());
            assertFalse(result.attempted());
            assertEquals(new UiTextEditorSession.Accepted("one", 0), result.accepted());
            try (var cancelled = f.open()) { cancelled.insert("x"); }
            assertEquals("one", f.model.get());
            assertEquals(0, f.model.revision());
            assertEquals(0, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void externalAbaAndPermissionRevocationRejectWithoutOverwrite() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.insert("x");
            f.model.set("other");
            f.model.set("one");
            assertEquals(STALE, editor.commitSetting().result());
            assertEquals("one", f.model.get());
            assertEquals(2, f.model.revision());
            assertEquals(0, f.binding.readCommands().acceptedThrough());
            try (var denied = f.open()) {
                denied.insert("x");
                f.writable.set(false);
                assertEquals(READ_ONLY, denied.commitSetting().result());
                assertFalse(denied.isOpen());
                assertEquals("one", f.model.get());
                assertEquals(2, f.model.revision());
            }
        }
    }

    @Test void foreignActiveEditIsNotSuperseded() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.insert("x");
            long id = f.binding.readCommands().bindingId();
            assertEquals(BEGUN, f.binding.execute(new UiSettingEditCommand.Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, f.binding.execute(new UiSettingEditCommand.Preview(id, 2, 1,
                    new UiSettingEditCommand.Text("foreign"))).result());
            assertEquals(BUSY, editor.commitSetting().result());
            assertTrue(editor.isOpen());
            assertEquals("foreign", f.binding.read().display());
            assertEquals(2, f.binding.readCommands().acceptedThrough());
            assertEquals("one", f.model.get());
        }
    }

    @Test void finalAdmissionRejectsLeaseRevokedByModelPolicy() {
        var policyCalls = new AtomicInteger();
        var armed = new AtomicBoolean();
        var revoked = new AtomicBoolean();
        try (var f = new Fixture(() -> {
            if (armed.get() && policyCalls.incrementAndGet() >= 3) revoked.set(true);
            return true;
        }); var editor = UiTextEditorSession.openSetting(f.binding, f.runtime.actions(), f.capture, f.origin,
                ACTION, 32, 0, 0, () -> !revoked.get())) {
            editor.insert("x");
            armed.set(true);
            var result = editor.commitSetting();
            assertTrue(revoked.get());
            assertEquals(CANCELLED, result.result());
            assertEquals("one", f.model.get());
            assertEquals(0, f.model.revision());
            assertFalse(editor.isOpen());
        }
    }

    @Test void retirementInsideSetterDoesNotPublishToOldLeaseOrReplay() throws Exception {
        try (var f = new Fixture(); var editor = f.open();
                var listener = f.model.subscribe(ignored -> f.lease.set(false))) {
            editor.insert("x");
            var result = editor.commitSetting();
            assertEquals(COMMITTED, result.result());
            assertNull(result.accepted());
            assertFalse(editor.isOpen());
            assertEquals("onex", f.model.get());
            assertEquals(1, f.model.revision());
            assertEquals(UNAVAILABLE, editor.commitSetting().result());
        }
    }

    @Test void enterCommitsOnceAndEscapeCancelsWithoutModelWrite() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.acceptCommittedText("x");
            var enter = new UiKeyboardEvent(InputKeys.ENTER, InputKeys.ENTER, 0, false);
            assertNull(editor.handleKey(enter, true, ignored -> false, () -> ""));
            assertEquals("one", f.model.get());
            assertEquals(COMMITTED, editor.handleKey(enter, false, ignored -> false, () -> ""));
            assertEquals("onex", f.model.get());
            assertEquals(1, f.binding.readCommands().acceptedThrough());
            assertNull(editor.handleKey(new UiKeyboardEvent(InputKeys.ENTER, InputKeys.ENTER, 0, true),
                    false, ignored -> false, () -> ""));
            assertEquals(1, f.binding.readCommands().acceptedThrough());
            try (var next = f.open()) {
                next.acceptCommittedText("y");
                assertEquals(CANCELLED, next.handleKey(new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE, 0),
                        false, ignored -> false, () -> ""));
                assertEquals("onex", f.model.get());
                assertEquals(1, f.binding.readCommands().acceptedThrough());
            }
        }
    }

    @Test void presentationRedactsAfterExternalRevisionAndPermissionChange() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.insert("x");
            assertEquals("onex", editor.presentation(UiTextComposition.EMPTY, null).draft().text());
            f.model.set("other");
            f.model.set("one");
            assertNull(editor.presentation(UiTextComposition.EMPTY, null));
            assertEquals(STALE, editor.terminalResult());
            assertFalse(editor.isOpen());
            try (var denied = f.open()) {
                denied.insert("y");
                f.writable.set(false);
                assertNull(denied.presentation(UiTextComposition.EMPTY, null));
                assertEquals(READ_ONLY, denied.terminalResult());
                assertFalse(denied.isOpen());
            }
            assertEquals("one", f.model.get());
            assertEquals(0, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void presentationCannotReenterDraftDuringModelAdmission() {
        var observed = new java.util.concurrent.atomic.AtomicReference<UiTextEditorSession>();
        var reenter = new AtomicBoolean(false);
        try (var f = new Fixture(() -> {
            if (reenter.get()) {
                var editor = observed.get();
                assertNull(editor.presentation(UiTextComposition.EMPTY, null));
                assertThrows(IllegalStateException.class, () -> editor.insert("late"));
                assertEquals(BUSY, editor.commitSetting().result());
            }
            return true;
        }); var editor = f.open()) {
            observed.set(editor);
            reenter.set(true);
            var view = editor.presentation(UiTextComposition.EMPTY, null);
            assertEquals("one", view.draft().text());
            reenter.set(false);
            assertEquals(0, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void nativeOpenReturnsSemanticRejectionWithoutConsumingACommand() {
        try (var f = new Fixture()) {
            var spec = new UiNativeTextEditorSpec(f.runtime.actions(), f.binding, 32, 4, 256);
            f.writable.set(false);
            var denied = UiTextEditorSession.tryOpenSetting(spec, f.capture, f.origin, ACTION, f.lease::get);
            assertNull(denied.session());
            assertEquals(READ_ONLY, denied.rejection());
            f.writable.set(true);
            var foreignEdit = f.binding.begin(f.model.revision());
            assertNotNull(foreignEdit);
            var busy = UiTextEditorSession.tryOpenSetting(spec, f.capture, f.origin, ACTION, f.lease::get);
            assertNull(busy.session());
            assertEquals(BUSY, busy.rejection());
            assertEquals(CANCELLED, f.binding.cancel(foreignEdit));
            var shortSpec = new UiNativeTextEditorSpec(f.runtime.actions(), f.binding, 2, 0, 0);
            var invalid = UiTextEditorSession.tryOpenSetting(shortSpec, f.capture, f.origin, ACTION, f.lease::get);
            assertNull(invalid.session());
            assertEquals(INVALID, invalid.rejection());
            f.lease.set(false);
            var stale = UiTextEditorSession.tryOpenSetting(spec, f.capture, f.origin, ACTION, f.lease::get);
            assertNull(stale.session());
            assertEquals(STALE, stale.rejection());
            assertEquals(0, f.binding.readCommands().acceptedThrough());
            assertEquals("one", f.model.get());
        }
    }

    @Test void unboundDraftCannotCommitASetting() {
        try (var editor = new UiTextEditorSession("one", 0, 32, 0, 0, () -> true)) {
            editor.insert("x");
            assertThrows(IllegalStateException.class, editor::commitSetting);
            assertTrue(editor.isOpen());
        }
    }

    @Test void directDraftReadAfterRevisionChangeRetiresBeforeDisclosure() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.insert("x");
            f.model.set("other");
            assertThrows(IllegalStateException.class, editor::snapshot);
            assertEquals(STALE, editor.terminalResult());
            assertFalse(editor.isOpen());
            assertEquals("other", f.model.get());
        }
    }

    @Test void clipboardCopyDoesNotDiscloseRevokedDraft() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.selectAll();
            f.writable.set(false);
            editor.handleKey(new UiKeyboardEvent(InputKeys.C, 'c',
                    combatant.client.input.InputModifierMask.SHORTCUT), false,
                    ignored -> fail("Revoked draft must not reach clipboard"), () -> fail("Unexpected paste"));
            assertEquals(READ_ONLY, editor.terminalResult());
            assertFalse(editor.isOpen());
            assertEquals(0, f.model.revision());
        }
    }

    @Test void pasteCallbackCannotApplyAfterModelRevisionChanges() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.handleKey(new UiKeyboardEvent(InputKeys.V, 'v',
                    combatant.client.input.InputModifierMask.SHORTCUT), false, ignored -> false,
                    () -> { f.model.set("external"); return "late"; });
            assertEquals(STALE, editor.terminalResult());
            assertFalse(editor.isOpen());
            assertEquals("external", f.model.get());
            assertEquals(0, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void directCommitAndCloseRetainTerminalOutcomeWithoutDraft() {
        try (var f = new Fixture(); var editor = f.open()) {
            assertEquals(COMMITTED, editor.commitSetting().result());
            editor.close();
            assertEquals(COMMITTED, editor.terminalResult());
            assertThrows(IllegalStateException.class, editor::snapshot);
            try (var next = f.open()) {
                next.close();
                assertEquals(CANCELLED, next.terminalResult());
            }
        }
    }

    @Test void sensitivityChangeWithoutRevisionRedactsDirectReads() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.insert("x");
            long revision = f.model.revision();
            f.model.setSensitive(true);
            assertEquals(revision, f.model.revision());
            assertThrows(IllegalStateException.class, editor::snapshot);
            assertEquals(UNAVAILABLE, editor.terminalResult());
            assertFalse(editor.isOpen());
        }
    }

    @Test void clipboardCopyCallbackRetirementIsObservedWithoutASecondInput() {
        try (var f = new Fixture(); var editor = f.open()) {
            editor.selectAll();
            editor.handleKey(new UiKeyboardEvent(InputKeys.C, 'c',
                    combatant.client.input.InputModifierMask.SHORTCUT), false,
                    text -> { assertEquals("one", text); f.model.setSensitive(true); return true; },
                    () -> fail("Unexpected paste"));
            assertEquals(UNAVAILABLE, editor.terminalResult());
            assertFalse(editor.isOpen());
        }
    }
}
