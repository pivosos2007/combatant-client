/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.NumberValue;
import combatant.client.config.values.StringValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptSettingStateTest {
    private static final String ACTION = "@mounted.edit";

    private static OwnerScope scope(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(UiScriptSettingStateTest.class, lifetime, () -> true);
    }

    private static UiRuntime editor() {
        var runtime = new UiRuntime();
        runtime.setTree(UiNodeSpec.node("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiStyle.DEFAULT));
        return runtime;
    }

    @Test void mountedNativeCommandPublishesNormalizedModelAndReceiptWithoutAnotherGesture() {
        try (var services = scope(OwnerScope.Lifetime.CLIENT);
             var consumer = scope(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(services);
            var runtime = editor();
            try {
                var node = runtime.root();
                var identity = node.componentIdentities().getFirst();
                var model = new NumberValue<>("size", 2, 0, 10);
                var binding = UiSettingBinding.open(identity.owner(), model, Integer.class, () -> true, () -> true);
                var snapshots = new ArrayList<UiScriptDataStore.Snapshot>();
                var projection = identity.owner().own(new UiScriptSettingState(identity.owner(), binding));
                var view = projection.view();
                binding.registerMountedCommands(runtime.actions(), identity, "edit", reply -> {
                    projection.publishReply(reply);
                    snapshots.add(view.snapshot());
                });
                var initial = view.snapshot();
                assertSame(initial, view.snapshot());
                assertEquals(true, initial.get("available"));
                assertEquals(2, initial.get("committed"));
                assertFalse(initial.containsKey("receiptResult"));
                int committed = initial.schema().fieldId("committed"), display = initial.schema().fieldId("display");
                int result = initial.schema().fieldId("receiptResult");
                var committedSub = view.subscribe(consumer, initial, committed);
                var displaySub = view.subscribe(consumer, initial, display);
                var receiptSub = view.subscribe(consumer, initial, result);
                long id = (Long) initial.get("bindingId");
                var capture = runtime.actions().capture(ACTION, node);
                assertNotNull(capture);
                assertEquals(UiSettingBinding.Result.BEGUN, binding.dispatchMountedCommand(runtime.actions(), capture,
                        node, new Begin(id, 1, 0)).result());
                assertTrue(receiptSub.isDirty());
                assertFalse(committedSub.isDirty());
                assertFalse(displaySub.isDirty());
                assertEquals("BEGUN", snapshots.getLast().get("receiptResult"));
                assertEquals(1L, snapshots.getLast().get("receiptEditId"));
                assertEquals(UiSettingBinding.Result.PREVIEWED, binding.dispatchMountedCommand(runtime.actions(), capture,
                        node, new Preview(id, 2, 1, new Int32(20))).result());
                var preview = snapshots.getLast();
                assertSame(preview, view.snapshot());
                assertEquals(20, preview.get("display"));
                assertEquals(2, preview.get("committed"));
                assertEquals(0L, preview.get("revision"));
                assertTrue(displaySub.isDirty());
                assertFalse(committedSub.isDirty());
                assertEquals(UiSettingBinding.Result.COMMITTED, binding.dispatchMountedCommand(runtime.actions(), capture,
                        node, new Commit(id, 3, 1)).result());
                var normalized = snapshots.getLast();
                assertEquals(10, normalized.get("display"));
                assertEquals(10, normalized.get("committed"));
                assertEquals(1L, normalized.get("revision"));
                assertEquals(3L, normalized.get("receiptSequence"));
                assertEquals("COMMITTED", normalized.get("receiptResult"));
                assertEquals(false, normalized.get("editing"));
                assertTrue(committedSub.isDirty());
                assertSame(normalized, view.snapshot());
                assertEquals(UiSettingBinding.Result.OUT_OF_ORDER, binding.dispatchMountedCommand(runtime.actions(), capture,
                        node, new Commit(id, 3, 1)).result());
                assertSame(normalized, view.snapshot());
                assertEquals(1L, model.revision());
                assertEquals(2, initial.get("committed"));
                assertEquals(20, preview.get("display"));
                runtime.releaseDocument();
                assertNull(view.snapshot());
                assertNull(projection.view());
                assertTrue(committedSub.isDirty());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void permissionsExternalChangesAndExactWideValuesUseTheSameTypedSource() {
        try (var services = scope(OwnerScope.Lifetime.CLIENT);
             var owner = scope(OwnerScope.Lifetime.DOCUMENT);
             var consumer = scope(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(services);
            var writable = new AtomicBoolean(true);
            var available = new AtomicBoolean(true);
            long original = 9007199254740993L;
            var model = new NumberValue<>("wide", original, Long.MIN_VALUE, Long.MAX_VALUE);
            var binding = UiSettingBinding.open(owner, model, Long.class, available::get, writable::get);
            try (var projection = new UiScriptSettingState(owner, binding)) {
                var view = projection.view();
                var first = view.snapshot();
                var sub = view.subscribe(consumer, first, first.schema().fieldId("committed"));
                assertEquals(original, first.getLong(first.schema().fieldId("committed")));
                long id = (Long) first.get("bindingId");
                projection.publishReply(binding.execute(new Begin(id, 1, 0)));
                projection.publishReply(binding.execute(new Preview(id, 2, 1, new Int64(original + 1))));
                assertEquals(original + 1, view.snapshot().get("display"));
                assertFalse(sub.isDirty());
                writable.set(false);
                var readOnly = view.snapshot();
                assertEquals(true, readOnly.get("available"));
                assertEquals(false, readOnly.get("writable"));
                assertEquals(false, readOnly.get("editing"));
                assertEquals(original, readOnly.get("display"));
                model.set(original + 2);
                assertTrue(sub.isDirty());
                assertEquals(original + 2, view.snapshot().get("committed"));
                model.setSensitive(true);
                var redacted = view.snapshot();
                assertEquals(false, redacted.get("available"));
                assertEquals(3, redacted.size());
                assertFalse(redacted.containsKey("bindingId"));
                assertFalse(redacted.containsKey("committed"));
                assertFalse(redacted.containsKey("receiptResult"));
                model.setSensitive(false);
                writable.set(true);
                var restored = view.snapshot();
                assertEquals(original + 2, restored.get("committed"));
                assertFalse(restored.containsKey("receiptResult"));
                available.set(false);
                assertEquals(false, view.snapshot().get("available"));
                available.set(true);
                assertEquals(true, view.snapshot().get("available"));
                owner.close();
                assertNull(view.snapshot());
                assertTrue(sub.isDirty());
            }
        }
    }

    @Test void oversizedModelValueRedactsProjectionRatherThanPublishingStaleData() {
        try (var services = scope(OwnerScope.Lifetime.CLIENT);
             var owner = scope(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(services);
            var model = new StringValue("label", "ok");
            var binding = UiSettingBinding.open(owner, model, String.class, () -> true, () -> true);
            try (var projection = new UiScriptSettingState(owner, binding)) {
                var view = projection.view();
                assertEquals("ok", view.snapshot().get("committed"));
                model.set("x".repeat(MAX_TEXT_UNITS + 1));
                var redacted = view.snapshot();
                assertEquals(false, redacted.get("available"));
                assertFalse(redacted.containsKey("committed"));
                model.set("short");
                assertEquals("short", view.snapshot().get("committed"));
            }
        }
    }
}
