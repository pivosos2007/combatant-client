/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.model.MutationResult;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.StringValue;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class UiSettingBindingTest {
    private static OwnerScope owner() {
        return new OwnerScope(UiSettingBindingTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true,
                (phase, failure) -> { throw new AssertionError(phase, failure); });
    }

    @Test void colorProposalPreservesAlphaRainbowAndOneRevision() {
        var model = new RGBAColorValue("color", "RGBA#12345680");
        try (var owner = owner()) {
            var b = UiSettingBinding.openColor(owner, model, () -> true, () -> true);
            long id = b.readCommands().bindingId();
            var initial = b.readScriptCommands(false).value().committed();
            assertEquals(java.util.Map.of("argb", 0x80123456, "rainbow", false, "supportsAlpha", true), initial);
            assertSame(initial, b.readScriptCommands(true).value().display());
            assertEquals(COMMITTED, b.execute(new UiSettingEditCommand.Apply(id, 1, 0,
                    new UiSettingEditCommand.Color(0x80123456, false))).result());
            assertEquals(0L, model.revision());
            assertEquals("RGBA#12345680", model.get());
            assertEquals(BEGUN, b.execute(new UiSettingEditCommand.Begin(id, 2, 0)).result());
            assertEquals(PREVIEWED, b.execute(new UiSettingEditCommand.Preview(id, 3, 2,
                    new UiSettingEditCommand.Color(0x40112233, true))).result());
            assertEquals("RGBA#12345680", model.get());
            assertEquals(java.util.Map.of("argb", 0x40112233, "rainbow", true, "supportsAlpha", true),
                    b.readScriptCommands(true).value().display());
            assertEquals(COMMITTED, b.execute(new UiSettingEditCommand.Commit(id, 4, 2)).result());
            assertEquals("RNB#40112233", model.get());
            assertEquals(1L, model.revision());
            assertEquals(STALE, b.execute(new UiSettingEditCommand.Apply(id, 5, 0,
                    new UiSettingEditCommand.Color(-1, false))).result());
            assertEquals(1L, model.revision());
        }
    }

    @Test void rgbRejectsAlphaTextAndRevokedWritesWithoutPublishing() {
        var model = new RGBColorValue("color", "#123456");
        var writable = new AtomicBoolean(true);
        try (var owner = owner()) {
            var b = UiSettingBinding.openColor(owner, model, () -> true, writable::get);
            long id = b.readCommands().bindingId();
            assertEquals(INVALID, b.execute(new UiSettingEditCommand.Apply(id, 1, 0,
                    new UiSettingEditCommand.Color(0x80123456, false))).result());
            assertEquals(INVALID, b.execute(new UiSettingEditCommand.Apply(id, 2, 0,
                    new UiSettingEditCommand.Text("#FFFFFF"))).result());
            assertEquals(BEGUN, b.execute(new UiSettingEditCommand.Begin(id, 3, 0)).result());
            assertEquals(PREVIEWED, b.execute(new UiSettingEditCommand.Preview(id, 4, 3,
                    new UiSettingEditCommand.Color(-1, true))).result());
            writable.set(false);
            assertEquals(READ_ONLY, b.execute(new UiSettingEditCommand.Commit(id, 5, 3)).result());
            assertEquals("#123456", model.get());
            assertEquals(0L, model.revision());
            assertFalse(b.read().editing());
        }
    }

    @Test void previewCancelAndCommitUseOneAuthoritativeValue() throws Exception {
        var model = new NumberValue<>("size", 2, 0, 10);
        var changes = new AtomicInteger();
        try (var owner = owner(); var listener = model.subscribe(rev -> changes.incrementAndGet())) {
            var binding = UiSettingBinding.open(owner, model, Integer.class, () -> true, () -> true);
            var first = binding.begin(0);
            assertEquals(PREVIEWED, binding.preview(first, 9));
            assertEquals(2, model.get().intValue());
            assertEquals(0L, model.revision());
            assertEquals(9, binding.read().display().intValue());
            assertEquals(CANCELLED, binding.cancel(first));
            assertEquals(2, binding.read().display().intValue());
            assertEquals(0, changes.get());
            var second = binding.begin(0);
            assertEquals(PREVIEWED, binding.preview(second, 20));
            assertEquals(COMMITTED, binding.commit(second));
            assertEquals(10, model.get().intValue()); // H02 clamping, not UI normalization
            assertEquals(1L, binding.read().revision());
            assertEquals(10, binding.read().display().intValue());
            assertFalse(binding.read().editing());
            assertEquals(STALE, binding.commit(second));
            assertEquals(1, changes.get());
        }
    }

    @Test void unchangedCommitDoesNotPublishRevision() {
        var model = new BooleanValue("toggle", true);
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, Boolean.class, () -> true, () -> true);
            var edit = b.begin(0);
            assertEquals(PREVIEWED, b.preview(edit, true));
            assertEquals(COMMITTED, b.commit(edit));
            assertEquals(0L, model.revision());
            assertFalse(b.read().editing());
        }
    }

    @Test void externalChangesIncludingAbaInvalidateAllPriorEdits() {
        var model = new StringValue("name", "original");
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, String.class, () -> true, () -> true);
            var edit = b.begin(0);
            b.preview(edit, "draft");
            model.set("external");
            model.set("original");
            assertEquals(STALE, b.commit(edit));
            assertNull(b.begin(0));
            assertFalse(b.read().editing());
            assertEquals("original", b.read().display());
            assertEquals(2L, b.read().revision());
        }
    }

    @Test void twoControlsNeverOverwriteAConcurrentCommittedEdit() {
        var model = new BooleanValue("toggle", false);
        try (var left = owner(); var right = owner()) {
            var a = UiSettingBinding.open(left, model, Boolean.class, () -> true, () -> true);
            var b = UiSettingBinding.open(right, model, Boolean.class, () -> true, () -> true);
            var ea = a.begin(0);
            var eb = b.begin(0);
            assertEquals(STALE, a.preview(eb, true));
            a.preview(ea, true);
            b.preview(eb, false);
            assertEquals(COMMITTED, a.commit(ea));
            assertEquals(STALE, b.commit(eb));
            assertTrue(b.read().committed());
        }
    }

    @Test void rejectsInvalidProposalWithoutCommittingPreviousDraft() {
        var model = new NumberValue<>("scale", 1.0, 0.0, 2.0);
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, Double.class, () -> true, () -> true);
            var edit = b.begin(0);
            b.preview(edit, 1.5);
            assertEquals(INVALID, b.preview(edit, Double.NaN));
            assertEquals(INVALID, b.preview(edit, Double.POSITIVE_INFINITY));
            assertEquals(INVALID, b.preview(edit, null));
            assertEquals(NO_PREVIEW, b.commit(edit));
            assertEquals(0L, model.revision());
        }
    }

    @Test void wideIntegerProposalRemainsExact() {
        long original = 9007199254740992L;
        var model = new NumberValue<>("wide", original, Long.MIN_VALUE, Long.MAX_VALUE);
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, Long.class, () -> true, () -> true);
            var edit = b.begin(0);
            assertEquals(PREVIEWED, b.preview(edit, original + 1));
            assertEquals(COMMITTED, b.commit(edit));
            assertEquals(original + 1, model.get().longValue());
        }
    }

    @Test void hiddenReadOnlyAndSensitiveValuesRetireDrafts() {
        var model = new StringValue("name", "original");
        var visible = new AtomicBoolean(true);
        var writable = new AtomicBoolean(true);
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, String.class, visible::get, writable::get);
            var first = b.begin(0);
            b.preview(first, "draft");
            writable.set(false);
            assertEquals(READ_ONLY, b.commit(first));
            assertFalse(b.read().writable());
            assertEquals("original", b.read().display());
            assertNull(b.begin(0));
            writable.set(true);
            var second = b.begin(0);
            b.preview(second, "draft2");
            visible.set(false);
            assertNull(b.read());
            visible.set(true);
            assertEquals(STALE, b.commit(second));
            var third = b.begin(0);
            b.preview(third, "draft3");
            model.setSensitive(true);
            assertEquals(UNAVAILABLE, b.commit(third));
            assertNull(b.read());
            model.setSensitive(false);
            assertEquals("original", model.get());
        }
    }

    @Test void replacementAndOwnerCloseInvalidateTokens() {
        var model = new BooleanValue("toggle", false);
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, Boolean.class, () -> true, () -> true);
            var first = b.begin(0);
            var second = b.begin(0);
            assertEquals(STALE, b.preview(first, true));
            b.preview(second, true);
            owner.close();
            assertNull(b.read());
            assertEquals(STALE, b.commit(second));
            model.set(true);
            b.close();
            assertNull(b.begin(1));
        }
    }

    @Test void predicateReentrantMutationCannotCommitOldRevision() {
        var model = new StringValue("name", "original");
        var mutate = new AtomicBoolean(false);
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, String.class, () -> true, () -> {
                if (mutate.getAndSet(false)) model.set("new");
                return true;
            });
            var edit = b.begin(0);
            b.preview(edit, "draft");
            mutate.set(true);
            assertEquals(STALE, b.commit(edit));
            assertEquals("new", model.get());
        }
    }

    @Test void reentrantModelObserverCannotCommitSameEditTwice() throws Exception {
        var model = new BooleanValue("toggle", false);
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, Boolean.class, () -> true, () -> true);
            var edit = b.begin(0);
            b.preview(edit, true);
            try (var listener = model.subscribe(rev -> {
                assertEquals(STALE, b.commit(edit));
                assertNull(b.begin(rev));
                assertTrue(b.read().committed());
            })) {
                assertEquals(COMMITTED, b.commit(edit));
                assertEquals(1L, model.revision());
            }
        }
    }

    @Test void failedSetterIsReportedWithoutRetryOrPretendRollback() {
        var model = new BooleanValue("toggle", false) {
            @Override public MutationResult set(Boolean next) {
                super.set(next);
                throw new IllegalStateException("post-publication failure");
            }
        };
        var failures = new AtomicInteger();
        try (var owner = new OwnerScope(UiSettingBindingTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true,
                (phase, failure) -> {
                    assertEquals("ui-setting-commit", phase);
                    failures.incrementAndGet();
                })) {
            var b = UiSettingBinding.open(owner, model, Boolean.class, () -> true, () -> true);
            var edit = b.begin(0);
            b.preview(edit, true);
            assertEquals(FAILED, b.commit(edit));
            assertEquals(1, failures.get());
            assertTrue(b.read().committed());
            assertEquals(STALE, b.commit(edit));
        }
    }

    @Test void foreignThreadCannotReadOrMutateBinding() throws Exception {
        var model = new BooleanValue("toggle", false);
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, Boolean.class, () -> true, () -> true);
            var edit = b.begin(0);
            var failure = new AtomicReference<Throwable>();
            Thread thread = new Thread(() -> {
                try {
                    assertThrows(IllegalStateException.class, b::read);
                    assertThrows(IllegalStateException.class, () -> b.preview(edit, true));
                    assertThrows(IllegalStateException.class, b::close);
                } catch (Throwable ex) { failure.set(ex); }
            });
            thread.start();
            thread.join(2000);
            assertFalse(thread.isAlive());
            assertNull(failure.get());
            assertEquals(PREVIEWED, b.preview(edit, true));
        }
    }

    private record Proposal(UiSettingBinding.Edit edit, boolean value) { }

    @Test void existingTypedActionRegistryDispatchesBindingWithoutAnotherActionBus() {
        var model = new BooleanValue("toggle", false);
        var actions = new UiActionRegistry();
        try (var owner = owner()) {
            var b = UiSettingBinding.open(owner, model, Boolean.class, () -> true, () -> true);
            var scope = actions.scoped(owner);
            scope.registerTyped("setting.preview", Proposal.class, ref -> ref.argument().isEmpty(),
                    (context, proposal) -> b.preview(proposal.edit(), proposal.value()) == PREVIEWED);
            scope.registerTyped("setting.commit", UiSettingBinding.Edit.class, ref -> ref.argument().isEmpty(),
                    (context, edit) -> b.commit(edit) == COMMITTED);
            var edit = b.begin(0);
            assertTrue(actions.dispatch("setting.preview", new UiActionContext(null, null, new Proposal(edit, true))));
            assertFalse(model.get());
            assertFalse(actions.dispatch("setting.commit", new UiActionContext(null, null, "invalid")));
            assertTrue(actions.dispatch("setting.commit", new UiActionContext(null, null, edit)));
            assertFalse(actions.dispatch("setting.commit", new UiActionContext(null, null, edit)));
            assertTrue(model.get());
            owner.close();
            assertFalse(actions.dispatch("setting.commit", new UiActionContext(null, null, edit)));
        }
    }
}
