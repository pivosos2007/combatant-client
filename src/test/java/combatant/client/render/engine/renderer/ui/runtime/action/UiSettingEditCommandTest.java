/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.StringValue;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static org.junit.jupiter.api.Assertions.*;

class UiSettingEditCommandTest {
    private static OwnerScope owner() {
        return new OwnerScope(UiSettingEditCommandTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true,
                (phase, failure) -> { throw new AssertionError(phase, failure); });
    }

    @Test void orderedPreviewAndCommitUseTheAuthoritativeModelOnce() throws Exception {
        var model = new NumberValue<>("size", 2, 0, 10);
        var changes = new AtomicInteger();
        try (var owner = owner(); var listener = model.subscribe(rev -> changes.incrementAndGet())) {
            var binding = UiSettingBinding.open(owner, model, Integer.class, () -> true, () -> true);
            var initial = binding.readCommands();
            long id = initial.bindingId();
            assertEquals(0L, initial.acceptedThrough());
            var begin = binding.execute(new Begin(id, 1, initial.value().revision()));
            assertEquals(BEGUN, begin.result());
            assertEquals(1L, begin.editId());
            assertEquals(1L, begin.acceptedThrough());
            assertEquals(OUT_OF_ORDER, binding.execute(new Preview(id, 3, 1, new Int32(9))).result());
            assertEquals(OUT_OF_ORDER, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(1L, binding.readCommands().editId());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new Int32(20))).result());
            assertEquals(2, model.get().intValue());
            assertEquals(20, binding.readCommands().value().display().intValue());
            assertEquals(0, changes.get());
            assertEquals(COMMITTED, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(10, model.get().intValue());
            assertEquals(1, changes.get());
            assertEquals(OUT_OF_ORDER, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(STALE, binding.execute(new Commit(id, 4, 1)).result());
            assertEquals(4L, binding.readCommands().acceptedThrough());
            assertEquals(0L, binding.readCommands().editId());
            assertEquals(1, changes.get());
        }
    }

    @Test void foreignBindingAndSupersededEditCannotCommit() {
        var model = new BooleanValue("toggle", false);
        try (var left = owner(); var right = owner()) {
            var a = UiSettingBinding.open(left, model, Boolean.class, () -> true, () -> true);
            var b = UiSettingBinding.open(right, model, Boolean.class, () -> true, () -> true);
            long x = a.readCommands().bindingId(), y = b.readCommands().bindingId();
            assertNotEquals(x, y);
            assertEquals(BEGUN, a.execute(new Begin(x, 1, 0)).result());
            assertEquals(STALE, b.execute(new Begin(x, 1, 0)).result());
            assertEquals(0L, b.readCommands().acceptedThrough());
            assertEquals(BEGUN, b.execute(new Begin(y, 1, 0)).result());
            assertEquals(BEGUN, a.execute(new Begin(x, 2, 0)).result());
            assertEquals(STALE, a.execute(new Preview(x, 3, 1, new Bool(true))).result());
            assertEquals(2L, a.readCommands().editId());
            assertEquals(PREVIEWED, a.execute(new Preview(x, 4, 2, new Bool(true))).result());
            assertEquals(COMMITTED, a.execute(new Commit(x, 5, 2)).result());
            assertEquals(STALE, b.execute(new Commit(y, 2, 1)).result());
            assertTrue(model.get());
        }
    }

    @Test void wrongKindAndNonFinitePreviewClearThePreviousDraft() {
        var model = new NumberValue<>("scale", 1.0, 0.0, 2.0);
        try (var owner = owner()) {
            var binding = UiSettingBinding.open(owner, model, Double.class, () -> true, () -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new Float64(1.5))).result());
            assertEquals(INVALID, binding.execute(new Preview(id, 3, 1, new Float32(1.5f))).result());
            assertEquals(1.0, binding.readCommands().value().display().doubleValue());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 4, 1, new Float64(1.7))).result());
            assertEquals(INVALID, binding.execute(new Preview(id, 5, 1, new Float64(Double.NaN))).result());
            assertEquals(NO_PREVIEW, binding.execute(new Commit(id, 6, 1)).result());
            assertEquals(0L, model.revision());
            assertEquals(1.0, model.get().doubleValue());
        }
    }

    @Test void exactWideIntegerAndCancelDoNotNeedAnObjectHandle() {
        long original = 9007199254740992L;
        var model = new NumberValue<>("wide", original, Long.MIN_VALUE, Long.MAX_VALUE);
        try (var owner = owner()) {
            var binding = UiSettingBinding.open(owner, model, Long.class, () -> true, () -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new Int64(original + 1))).result());
            assertEquals(CANCELLED, binding.execute(new Cancel(id, 3, 1)).result());
            assertEquals(original, model.get().longValue());
            assertEquals(STALE, binding.execute(new Commit(id, 4, 1)).result());
            assertEquals(BEGUN, binding.execute(new Begin(id, 5, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 6, 5, new Int64(original + 1))).result());
            assertEquals(COMMITTED, binding.execute(new Commit(id, 7, 5)).result());
            assertEquals(original + 1, model.get().longValue());
        }
    }

    @Test void textProposalLimitDoesNotPermitOldDraftCommit() {
        var model = new StringValue("name", "original");
        try (var owner = owner()) {
            var binding = UiSettingBinding.open(owner, model, String.class, () -> true, () -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new Text("draft"))).result());
            assertEquals(INVALID, binding.execute(new Preview(id, 3, 1, new Text("x".repeat(MAX_TEXT_UNITS + 1)))).result());
            assertEquals(NO_PREVIEW, binding.execute(new Commit(id, 4, 1)).result());
            assertEquals("original", model.get());
            assertEquals(0L, model.revision());
        }
    }

    @Test void readOnlySensitiveAndClosedBindingsRejectOrderedWrites() {
        var model = new BooleanValue("toggle", false);
        var writable = new AtomicBoolean(false);
        try (var owner = owner()) {
            var binding = UiSettingBinding.open(owner, model, Boolean.class, () -> true, writable::get);
            long id = binding.readCommands().bindingId();
            assertEquals(READ_ONLY, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(1L, binding.readCommands().acceptedThrough());
            writable.set(true);
            assertEquals(BEGUN, binding.execute(new Begin(id, 2, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 3, 2, new Bool(true))).result());
            model.setSensitive(true);
            assertEquals(UNAVAILABLE, binding.execute(new Commit(id, 4, 2)).result());
            assertNull(binding.readCommands());
            model.setSensitive(false);
            assertFalse(binding.readCommands().value().editing());
            assertFalse(model.get());
            owner.close();
            assertNull(binding.readCommands());
            assertEquals(UNAVAILABLE, binding.execute(new Begin(id, 5, 0)).result());
        }
    }

    @Test void externalAbaRetiresEditEvenWhenTheCommittedValueReturns() {
        var model = new StringValue("name", "original");
        try (var owner = owner()) {
            var binding = UiSettingBinding.open(owner, model, String.class, () -> true, () -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new Text("draft"))).result());
            model.set("external");
            model.set("original");
            assertEquals(STALE, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(STALE, binding.execute(new Begin(id, 4, 0)).result());
            assertEquals(2L, binding.readCommands().value().revision());
            assertEquals(4L, binding.readCommands().acceptedThrough());
            assertEquals(0L, binding.readCommands().editId());
            assertEquals(BEGUN, binding.execute(new Begin(id, 5, 2)).result());
            assertEquals("original", model.get());
        }
    }

    @Test void nativeBeginRetiresCommandIdentityWithoutExposingNativeEdit() {
        var model = new BooleanValue("toggle", false);
        try (var owner = owner()) {
            var binding = UiSettingBinding.open(owner, model, Boolean.class, () -> true, () -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            var nativeEdit = binding.begin(0);
            assertNotNull(nativeEdit);
            assertEquals(0L, binding.readCommands().editId());
            assertEquals(STALE, binding.execute(new Commit(id, 2, 1)).result());
            assertEquals(PREVIEWED, binding.preview(nativeEdit, true));
            assertEquals(COMMITTED, binding.commit(nativeEdit));
            assertTrue(model.get());
        }
    }

    @Test void reentrantModelObserverCannotConsumeAnotherCommand() throws Exception {
        var model = new BooleanValue("toggle", false);
        try (var owner = owner()) {
            var binding = UiSettingBinding.open(owner, model, Boolean.class, () -> true, () -> true);
            long id = binding.readCommands().bindingId();
            binding.execute(new Begin(id, 1, 0));
            binding.execute(new Preview(id, 2, 1, new Bool(true)));
            try (var listener = model.subscribe(rev -> {
                var reply = binding.execute(new Begin(id, 4, rev));
                assertEquals(BUSY, reply.result());
                assertEquals(3L, reply.acceptedThrough());
            })) {
                assertEquals(COMMITTED, binding.execute(new Commit(id, 3, 1)).result());
            }
            assertEquals(BEGUN, binding.execute(new Begin(id, 4, model.revision())).result());
        }
    }

    @Test void semanticDispatchAndAbandonAreBoundToExactCommandIdentity() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.node("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiStyle.DEFAULT));
            var node = runtime.root();
            var identity = node.componentIdentities().get(0);
            var model = new BooleanValue("toggle", false);
            var binding = UiSettingBinding.open(identity.owner(), model, Boolean.class, () -> true, () -> true);
            var replies = new ArrayList<Reply>();
            binding.registerMountedCommands(runtime.actions(), identity, "edit", replies::add);
            var capture = runtime.actions().capture("@mounted.edit", node);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.dispatchMountedCommand(runtime.actions(), capture, node, new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.dispatchMountedCommand(runtime.actions(), capture, node,
                    new Preview(id, 2, 1, new Bool(true))).result());
            binding.abandonCommands(1, 1);
            assertEquals(1L, binding.readCommands().editId());
            binding.abandonCommands(2, 1);
            assertEquals(0L, binding.readCommands().editId());
            assertEquals(2L, binding.readCommands().acceptedThrough());
            assertEquals(STALE, binding.dispatchMountedCommand(runtime.actions(), capture, node, new Commit(id, 3, 1)).result());
            assertFalse(model.get());
            assertEquals(3, replies.size());
            binding.registerMountedCommands(runtime.actions(), identity, "edit", replies::add);
            assertNull(binding.dispatchMountedCommand(runtime.actions(), capture, node, new Begin(id, 4, 0)));
            assertEquals(3L, binding.readCommands().acceptedThrough());
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void mountedCommandsUseExistingCaptureAndRejectReplacedRegistration() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.node("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiStyle.DEFAULT));
            var node = runtime.root();
            var identity = node.componentIdentities().get(0);
            var model = new BooleanValue("toggle", false);
            var binding = UiSettingBinding.open(identity.owner(), model, Boolean.class, () -> true, () -> true);
            var replies = new ArrayList<Reply>();
            binding.registerMountedCommands(runtime.actions(), identity, "edit", replies::add);
            long id = binding.readCommands().bindingId();
            var capture = runtime.actions().capture("@mounted.edit", node);
            assertNotNull(capture);
            assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(node, null, "invalid")));
            assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(node, null, new Begin(id, 1, 0))));
            assertEquals(BEGUN, replies.getLast().result());
            assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(node, null, new Preview(id, 2, 1, new Bool(true)))));
            assertEquals(PREVIEWED, replies.getLast().result());
            binding.registerMountedCommands(runtime.actions(), identity, "edit", replies::add);
            assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(node, null, new Commit(id, 3, 1))));
            assertFalse(model.get());
            assertEquals(2L, binding.readCommands().acceptedThrough());
            var next = runtime.actions().capture("@mounted.edit", node);
            assertNotNull(next);
            assertTrue(runtime.actions().dispatchCaptured(next, new UiActionContext(node, null, new Commit(id, 3, 1))));
            assertEquals(COMMITTED, replies.getLast().result());
            assertTrue(model.get());
            runtime.releaseDocument();
            assertFalse(runtime.actions().dispatchCaptured(next, new UiActionContext(node, null, new Begin(id, 4, 1))));
            assertNull(binding.readCommands());
        } finally {
            runtime.releaseDocument();
        }
    }
}
