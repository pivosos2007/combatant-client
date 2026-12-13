/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.ItemCooldownRulesValue.Rule;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.SetValue;
import combatant.client.config.values.StringValue;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static org.junit.jupiter.api.Assertions.*;

class UiCompositeBindingLifetimeTest {
    private static OwnerScope owner() {
        return new OwnerScope(UiCompositeBindingLifetimeTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static Object committed(UiSettingBinding<?> binding) {
        var commands = binding.readScriptCommands(true);
        assertNotNull(commands);
        return commands.value().committed();
    }

    @Test void redactionDropsCachedProjectionsWithoutChurningOrdinaryReads() {
        var available = new AtomicBoolean(true);
        try (var owner = owner()) {
            var color = new RGBAColorValue("color", "#FF112233");
            var text = new SetValue("text", Set.of("entry"));
            var rules = new ItemCooldownRulesValue("rules", Map.of("minecraft:golden_apple", Rule.DEFAULT));
            var colors = new ColorListValue("colors", Set.of("minecraft:golden_apple"), color);
            List<UiSettingBinding<?>> bindings = List.of(
                    UiSettingBinding.openColor(owner, color, available::get, () -> true),
                    UiSettingBinding.openTextList(owner, text, available::get, () -> true, (before, after) -> true),
                    UiSettingBinding.openColorList(owner, colors, available::get, () -> true, (before, after) -> true),
                    UiSettingBinding.openCooldownRules(owner, rules, available::get, () -> true, (before, after) -> true));
            var initial = bindings.stream().map(UiCompositeBindingLifetimeTest::committed).toList();
            for (int i = 0; i < bindings.size(); i++) assertSame(initial.get(i), committed(bindings.get(i)));
            available.set(false);
            for (var binding : bindings) assertNull(binding.readScriptCommands(true));
            available.set(true);
            for (int i = 0; i < bindings.size(); i++) {
                var refreshed = committed(bindings.get(i));
                assertEquals(initial.get(i), refreshed);
                assertNotSame(initial.get(i), refreshed);
                assertSame(refreshed, committed(bindings.get(i)));
            }
        }
    }

    @Test void sensitiveFallbackRedactsAndInvalidatesDraftEvenWhenListRevisionIsUnchanged() {
        var fallback = new RGBAColorValue("base", "#FF112233");
        var colors = new ColorListValue("colors", Set.of("minecraft:golden_apple"), fallback);
        try (var owner = owner()) {
            var binding = UiSettingBinding.openColorList(owner, colors, () -> true, () -> true, (before, after) -> true);
            var initial = committed(binding);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1,
                    new ColorList(List.of(new ColorListEntry("minecraft:diamond", null))))).result());
            fallback.setSensitive(true);
            assertNull(binding.readScriptCommands(false));
            fallback.setSensitive(false);
            assertEquals(STALE, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(0L, colors.revision());
            assertEquals(initial, committed(binding));
            assertNotSame(initial, committed(binding));
            assertFalse(binding.read().editing());
        }
    }

    @Test void retirementInsideGetterCannotPublishOldValueOrCreateEdit() {
        for (boolean begin : List.of(false, true)) {
            try (var owner = owner()) {
                var armed = new AtomicBoolean(false);
                var model = new StringValue("text", "original") {
                    @Override public String get() {
                        if (armed.get()) owner.close();
                        return super.get();
                    }
                };
                var binding = UiSettingBinding.open(owner, model, String.class, () -> true, () -> true);
                long id = binding.readCommands().bindingId();
                armed.set(true);
                if (begin) assertEquals(STALE, binding.execute(new Begin(id, 1, 0)).result());
                else assertNull(binding.readScriptCommands(false));
                assertNull(binding.readCommands());
                assertEquals(UNAVAILABLE, binding.execute(new Apply(id, 2, 0, new Text("changed"))).result());
                assertEquals(0L, model.revision());
            }
        }
    }

    @Test void modelChangeInsideGetterDoesNotPublishMixedRevision() {
        try (var owner = owner()) {
            var armed = new AtomicBoolean(false);
            var model = new StringValue("text", "old") {
                @Override public String get() {
                    String observed = super.get();
                    if (armed.getAndSet(false)) set("new");
                    return observed;
                }
            };
            var binding = UiSettingBinding.open(owner, model, String.class, () -> true, () -> true);
            armed.set(true);
            assertNull(binding.readScriptCommands(true));
            var current = binding.readCommands();
            assertEquals(1L, current.value().revision());
            assertEquals("new", current.value().committed());
        }
    }

    @Test void scalarApplyRechecksWritePermissionAfterModelSampling() {
        try (var owner = owner()) {
            var armed = new AtomicBoolean(false);
            var writable = new AtomicBoolean(true);
            var model = new StringValue("text", "original") {
                @Override public String get() {
                    if (armed.get()) writable.set(false);
                    return super.get();
                }
            };
            var binding = UiSettingBinding.open(owner, model, String.class, () -> true, writable::get);
            long id = binding.readCommands().bindingId();
            armed.set(true);
            assertEquals(READ_ONLY, binding.execute(new Apply(id, 1, 0, new Text("changed"))).result());
            assertEquals("original", model.get());
            assertEquals(0L, model.revision());
        }
    }

    @Test void retirementInsideSensitivityQueryDoesNotUseClearedAccessPredicates() {
        try (var owner = owner()) {
            var armed = new AtomicBoolean(false);
            var model = new StringValue("text", "original") {
                @Override public boolean isSensitive() {
                    if (armed.get()) owner.close();
                    return false;
                }
            };
            var binding = UiSettingBinding.open(owner, model, String.class, () -> true, () -> true);
            armed.set(true);
            assertNull(binding.readScriptCommands(false));
            assertTrue(owner.isClosed());
            assertEquals(0L, model.revision());
        }
    }

    @Test void retirementInsideWholeProposalPolicyRejectsWriteAndFurtherCommands() {
        try (var owner = owner()) {
            var model = new SetValue("text", Set.of("original"));
            var reference = new AtomicReference<UiSettingBinding<Set<String>>>();
            var binding = UiSettingBinding.openTextList(owner, model, () -> true, () -> true, (before, after) -> {
                reference.get().close();
                return true;
            });
            reference.set(binding);
            long id = binding.readCommands().bindingId();
            assertEquals(STALE, binding.execute(new Apply(id, 1, 0, new StringList(List.of("changed")))).result());
            assertNull(binding.readScriptCommands(true));
            assertEquals(UNAVAILABLE, binding.execute(new Begin(id, 2, 0)).result());
            assertEquals(Set.of("original"), model.get());
            assertEquals(0L, model.revision());
        }
    }

    @Test void reentrantScalarGetterCannotAdmitAnotherCommandOrDirectBegin() {
        try (var owner = owner()) {
            var armed = new AtomicBoolean(false);
            var reference = new AtomicReference<UiSettingBinding<String>>();
            var commandReply = new AtomicReference<UiSettingEditCommand.Reply>();
            var knownId = new java.util.concurrent.atomic.AtomicLong();
            var model = new StringValue("text", "original") {
                @Override public String get() {
                    if (armed.getAndSet(false)) {
                        var binding = reference.get();
                        assertNull(binding.begin(0));
                        assertNull(binding.read());
                        commandReply.set(binding.execute(new Apply(knownId.get(), 1, 0, new Text("nested"))));
                    }
                    return super.get();
                }
            };
            var binding = UiSettingBinding.open(owner, model, String.class, () -> true, () -> true);
            reference.set(binding);
            long id = binding.readCommands().bindingId();
            knownId.set(id);
            armed.set(true);
            var observed = binding.readCommands();
            assertNotNull(observed);
            assertEquals(BUSY, commandReply.get().result());
            assertEquals(0L, observed.acceptedThrough());
            assertFalse(observed.value().editing());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 1, 0, new Text("outer"))).result());
            assertEquals("outer", model.get());
        }
    }

    @Test void getterRevokingReadAccessCannotDiscloseSampleOrBeginDraft() {
        for (boolean begin : List.of(false, true)) {
            try (var owner = owner()) {
                var available = new AtomicBoolean(true);
                var armed = new AtomicBoolean(false);
                var model = new StringValue("text", "original") {
                    @Override public String get() {
                        if (armed.get()) available.set(false);
                        return super.get();
                    }
                };
                var binding = UiSettingBinding.open(owner, model, String.class, available::get, () -> true);
                long id = binding.readCommands().bindingId();
                armed.set(true);
                if (begin) assertEquals(UNAVAILABLE, binding.execute(new Begin(id, 1, 0)).result());
                else assertNull(binding.readScriptCommands(false));
                armed.set(false);
                available.set(true);
                assertFalse(binding.read().editing());
                assertEquals(0L, model.revision());
            }
        }
    }

    @Test void scalarGetterRevokingWriteAccessCannotPublishPreview() {
        try (var owner = owner()) {
            var writable = new AtomicBoolean(true);
            var armed = new AtomicBoolean(false);
            var model = new StringValue("text", "original") {
                @Override public String get() {
                    if (armed.get()) writable.set(false);
                    return super.get();
                }
            };
            var binding = UiSettingBinding.open(owner, model, String.class, () -> true, writable::get);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, new Text("first"))).result());
            armed.set(true);
            assertEquals(READ_ONLY, binding.execute(new Preview(id, 3, 1, new Text("second"))).result());
            armed.set(false);
            writable.set(true);
            assertFalse(binding.read().editing());
            assertEquals(STALE, binding.execute(new Commit(id, 4, 1)).result());
            assertEquals("original", model.get());
            assertEquals(0L, model.revision());
        }
    }

    @Test void directCompositeProposalCannotReenterViaCollectionIterator() {
        try (var owner = owner()) {
            var model = new SetValue("text", Set.of("original"));
            var binding = UiSettingBinding.openTextList(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            var edit = binding.begin(0);
            assertNotNull(edit);
            Set<String> proposal = new java.util.AbstractSet<>() {
                @Override public int size() { return 1; }
                @Override public java.util.Iterator<String> iterator() {
                    assertNull(binding.begin(0));
                    assertEquals(BUSY, binding.execute(new Begin(id, 1, 0)).result());
                    return Set.of("changed").iterator();
                }
            };
            assertEquals(PREVIEWED, binding.preview(edit, proposal));
            assertEquals(COMMITTED, binding.commit(edit));
            assertEquals(Set.of("changed"), model.get());
            assertEquals(1L, model.revision());
            assertEquals(0L, binding.readCommands().acceptedThrough());
        }
    }
}
