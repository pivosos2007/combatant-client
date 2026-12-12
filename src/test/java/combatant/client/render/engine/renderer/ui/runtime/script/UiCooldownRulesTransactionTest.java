/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.ItemCooldownRulesValue.Rule;
import combatant.client.config.values.ItemCooldownRulesValue.Scope;
import combatant.client.config.values.ItemCooldownRulesValue.Trigger;
import combatant.client.config.values.ItemCooldownRulesValue.UseBlockMode;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static org.junit.jupiter.api.Assertions.*;

class UiCooldownRulesTransactionTest {
    private static final String A = "minecraft:golden_apple", B = "minecraft:totem_of_undying",
            C = "minecraft:ender_pearl";
    private static final Rule FIRST = new Rule(true, 30, 2, 10, Scope.PVP_GRACE, Trigger.CONSUME_FINISH, UseBlockMode.NONE);
    private static final Rule SECOND = new Rule(false, 600, 1, 0, Scope.ALWAYS, Trigger.TOTEM_POP, UseBlockMode.COOLDOWN);
    private static final Rule CHANGED = new Rule(true, 3600, 64, 3600, Scope.PVP_ONLY, Trigger.INTERACT_ACCEPT, UseBlockMode.ANY);

    private static OwnerScope owner(OwnerScope.Lifetime lifetime) {
        return new OwnerScope(UiCooldownRulesTransactionTest.class, lifetime, () -> true);
    }

    private static ItemCooldownRulesValue model() {
        var defaults = new LinkedHashMap<String, Rule>();
        defaults.put(A, FIRST);
        defaults.put(B, SECOND);
        return new ItemCooldownRulesValue("rules", defaults);
    }

    private static CooldownRules proposal(CooldownRuleEntry... entries) {
        return new CooldownRules(List.of(entries));
    }

    private static CooldownRules replacement() {
        return proposal(new CooldownRuleEntry(" ENDER_PEARL ", CHANGED), new CooldownRuleEntry(B, SECOND));
    }

    @Test void completeReplacementAndReorderPublishOneImmutableSnapshotEach() throws Exception {
        var model = model();
        var initial = model.get();
        var seen = new ArrayList<Map<String, Rule>>();
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT); var ignored = model.subscribe(rev -> seen.add(model.get()))) {
            var binding = UiSettingBinding.openCooldownRules(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            var projected = binding.readScriptCommands(false).value().committed();
            assertSame(projected, binding.readScriptCommands(true).value().display());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 1, 0, replacement())).result());
            assertEquals(1L, model.revision());
            assertEquals(List.of(C, B), List.copyOf(model.get().keySet()));
            assertEquals(CHANGED, model.getRule(C));
            assertSame(SECOND, model.getRule(B));
            assertNull(model.getRule(A));
            assertSame(model.get(), seen.getFirst());
            assertEquals(List.of(A, B), List.copyOf(initial.keySet()));
            var next = binding.readScriptCommands(true).value().committed();
            assertEquals(COMMITTED, binding.execute(new Apply(id, 2, 1, replacement())).result());
            assertSame(next, binding.readScriptCommands(true).value().display());
            assertEquals(1L, model.revision());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 3, 1,
                    proposal(new CooldownRuleEntry(B, SECOND), new CooldownRuleEntry(C, CHANGED)))).result());
            assertEquals(List.of(B, C), List.copyOf(model.get().keySet()));
            assertEquals(2L, model.revision());
            assertEquals(2, seen.size());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 4, 2, proposal())).result());
            assertTrue(model.get().isEmpty());
            assertEquals(3L, model.revision());
            assertEquals(3, seen.size());
        }
    }

    @Test void previewAndCancelDoNotPublishAndInvalidPreviewClearsDraft() {
        var model = model();
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var binding = UiSettingBinding.openCooldownRules(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, replacement())).result());
            assertEquals(CHANGED, binding.read().display().get(C));
            assertEquals(FIRST, model.getRule(A));
            assertEquals(0L, model.revision());
            assertEquals(CANCELLED, binding.execute(new Cancel(id, 3, 1)).result());
            assertSame(model.get(), binding.read().display());
            assertEquals(BEGUN, binding.execute(new Begin(id, 4, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 5, 4, replacement())).result());
            var invalid = new Rule(true, 3601, 1, 0, Scope.ALWAYS, Trigger.CONSUME_FINISH, UseBlockMode.NONE);
            assertEquals(INVALID, binding.execute(new Preview(id, 6, 4,
                    proposal(new CooldownRuleEntry(A, invalid)))).result());
            assertSame(model.get(), binding.read().display());
            assertEquals(NO_PREVIEW, binding.execute(new Commit(id, 7, 4)).result());
            assertEquals(0L, model.revision());
        }
    }

    @Test void strictIdValidationAndCanonicalCollisionRejectWithoutCallingPolicy() {
        var model = model();
        var original = model.get();
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var binding = UiSettingBinding.openCooldownRules(owner, model, () -> true, () -> true,
                    (before, after) -> fail("Invalid proposal reached authorization"));
            long id = binding.readCommands().bindingId();
            assertEquals(INVALID, binding.execute(new Apply(id, 1, 0, proposal(
                    new CooldownRuleEntry("GOLDEN_APPLE", FIRST), new CooldownRuleEntry(A, SECOND)))).result());
            assertEquals(INVALID, binding.execute(new Apply(id, 2, 0,
                    proposal(new CooldownRuleEntry("bad id", FIRST)))).result());
            assertEquals(INVALID, binding.execute(new Apply(id, 3, 0,
                    proposal(new CooldownRuleEntry("x".repeat(256), FIRST)))).result());
            assertEquals(INVALID, binding.execute(new Apply(id, 4, 0, new StringList(List.of(A)))).result());
            assertSame(original, model.get());
            assertEquals(0L, model.revision());
            assertThrows(IllegalArgumentException.class, () -> proposal(new CooldownRuleEntry(A, FIRST),
                    new CooldownRuleEntry(A, SECOND)));
            assertThrows(IllegalArgumentException.class, () -> proposal(new CooldownRuleEntry(A, null)));
        }
    }

    @Test void policyReceivesDetachedCanonicalOrderedMapsAndIsRecheckedAtCommit() {
        var model = model();
        var allowed = new AtomicBoolean(true);
        var calls = new ArrayList<Map<String, Rule>>();
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var binding = UiSettingBinding.openCooldownRules(owner, model, () -> true, () -> true, (before, after) -> {
                assertEquals(List.of(A, B), List.copyOf(before.keySet()));
                assertEquals(List.of(C, B), List.copyOf(after.keySet()));
                assertThrows(UnsupportedOperationException.class, before::clear);
                assertThrows(UnsupportedOperationException.class, () -> after.put(A, FIRST));
                calls.add(after);
                return allowed.get();
            });
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, replacement())).result());
            allowed.set(false);
            assertEquals(READ_ONLY, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(2, calls.size());
            assertSame(calls.getFirst(), calls.getLast());
            assertFalse(binding.read().editing());
            assertEquals(0L, model.revision());
            allowed.set(true);
            assertEquals(BEGUN, binding.execute(new Begin(id, 4, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 5, 4, replacement())).result());
            assertEquals(COMMITTED, binding.execute(new Commit(id, 6, 4)).result());
            assertEquals(1L, model.revision());
            assertEquals(CHANGED, model.getRule(C));
        }
    }

    @Test void externalMutationInvalidatesOpenDraftAndReentrantPolicyCannotOverwriteModel() {
        var model = model();
        var mutate = new AtomicBoolean(false);
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var binding = UiSettingBinding.openCooldownRules(owner, model, () -> true, () -> true, (before, after) -> {
                if (mutate.get()) model.putRule(A, CHANGED);
                return true;
            });
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, replacement())).result());
            model.removeRule(B);
            assertEquals(STALE, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(STALE, binding.execute(new Apply(id, 4, 0, replacement())).result());
            mutate.set(true);
            assertEquals(STALE, binding.execute(new Apply(id, 5, 1, replacement())).result());
            assertEquals(2L, model.revision());
            assertEquals(Map.of(A, CHANGED), model.get());
            assertNull(model.getRule(C));
        }
    }

    @Test void mountedProjectionIsOrderedStableAndRedactsSensitiveModel() {
        try (var services = owner(OwnerScope.Lifetime.CLIENT); var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(services);
            var model = model();
            var binding = UiSettingBinding.openCooldownRules(owner, model, () -> true, () -> true, (before, after) -> true);
            try (var state = new UiScriptSettingState(owner, binding)) {
                var first = state.view().snapshot();
                assertTrue(first.getBoolean(first.schema().fieldId("available")));
                var committed = first.get("committed");
                assertEquals(List.of(Map.of("id", A, "enabled", true, "seconds", 30, "uses", 2, "windowSeconds", 10,
                                "scope", "pvp_grace", "trigger", "consume_finish", "blockMode", "none"),
                        Map.of("id", B, "enabled", false, "seconds", 600, "uses", 1, "windowSeconds", 0,
                                "scope", "always", "trigger", "totem_pop", "blockMode", "cooldown")), committed);
                long id = binding.readCommands().bindingId();
                state.publishReply(binding.execute(new Begin(id, 1, 0)));
                var begun = state.view().snapshot();
                assertSame(committed, begun.get("committed"));
                assertEquals(first.fieldRevision(first.schema().fieldId("committed")),
                        begun.fieldRevision(begun.schema().fieldId("committed")));
                state.publishReply(binding.execute(new Preview(id, 2, 1, replacement())));
                var preview = state.view().snapshot();
                assertSame(committed, preview.get("committed"));
                assertEquals(C, ((Map<?, ?>) ((List<?>) preview.get("display")).getFirst()).get("id"));
                assertSame(preview, state.view().snapshot());
                model.setSensitive(true);
                var redacted = state.view().snapshot();
                assertFalse(redacted.getBoolean(redacted.schema().fieldId("available")));
                assertFalse(redacted.containsKey("committed"));
                assertFalse(redacted.containsKey("display"));
                assertNull(binding.read());
                assertEquals(0L, model.revision());
            }
        }
    }

    @Test void commandOwnsItsEntriesAndOversizeExistingRulesAreUnavailable() {
        var entries = new ArrayList<CooldownRuleEntry>();
        entries.add(new CooldownRuleEntry(A, FIRST));
        var command = new CooldownRules(entries);
        entries.clear();
        assertEquals(1, command.entries().size());
        assertThrows(UnsupportedOperationException.class, command.entries()::clear);
        var oversized = new LinkedHashMap<String, Rule>();
        for (int i = 0; i <= CooldownRules.MAX_ENTRIES; i++) {
            oversized.put("minecraft:item_" + i, FIRST);
            entries.add(new CooldownRuleEntry("minecraft:item_" + i, FIRST));
        }
        assertThrows(IllegalArgumentException.class, () -> new CooldownRules(entries));
        var model = new ItemCooldownRulesValue("rules", oversized);
        try (var owner = owner(OwnerScope.Lifetime.DOCUMENT)) {
            var binding = UiSettingBinding.openCooldownRules(owner, model, () -> true, () -> true, (before, after) -> true);
            assertNull(binding.readScriptCommands(true));
            assertEquals(0L, model.revision());
            model.removeRule("minecraft:item_0");
            assertEquals(CooldownRules.MAX_ENTRIES, ((List<?>) binding.readScriptCommands(true).value().committed()).size());
        }
    }
}
